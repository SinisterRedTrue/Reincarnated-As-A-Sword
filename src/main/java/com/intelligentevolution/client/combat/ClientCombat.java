package com.intelligentevolution.client.combat;

import com.intelligentevolution.client.flight.FlightController;
import com.intelligentevolution.client.fx.HitStop;
import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.AttackStateMachine;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.network.AttackInputPayload;
import com.intelligentevolution.network.AttackStatePayload;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;

/**
 * Client half of sword combat.
 * <ul>
 *   <li>Input: attack key = light (or the lunge while boosting), use key away from interactable blocks = heavy thrust.
 *       Clicks are taken before vanilla sees them, so no vanilla swing or block breaking happens in sword form.</li>
 *   <li>The local player runs the same {@link AttackStateMachine} as the server (prediction: the swing starts on the
 *       press, not a round trip later). The server's {@link AttackStatePayload} corrects it if they disagree.</li>
 *   <li>Other players animate from the server's payload.</li>
 * </ul>
 */
public final class ClientCombat {
    /** What the renderer needs to draw an attack: the definition, how far in (ticks, fractional) and its frame. */
    public record AttackView(ResourceLocation id, AttackDefinition def, float t, float yaw, float pitch) {}

    private record Remote(ResourceLocation id, AttackDefinition def, long startTick, float yaw, float pitch) {}

    private static final AttackStateMachine local = new AttackStateMachine();
    private static final Map<Integer, Remote> remote = new HashMap<>();
    private static long clientTicks;
    private static final KeyMapping RISING = new KeyMapping("key.intelligent_evolution.rising_cut",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, "key.categories.intelligent_evolution.resonance");
    private static final KeyMapping SPIN = new KeyMapping("key.intelligent_evolution.spin_cut",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, "key.categories.intelligent_evolution.resonance");

    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(RISING);
        event.register(SPIN);
    }

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(ClientCombat::onClientTickPre);
        gameBus.addListener(ClientCombat::onClientTickPost);
        gameBus.addListener(ClientCombat::onInteraction);
    }

    private static @Nullable LocalPlayer swordPlayer() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && SwordFormService.isSword(p) && p.isAlive() && !p.isSpectator() ? p : null;
    }

    /** Before vanilla handles key presses: turn attack/use clicks into sword attacks. */
    private static void onClientTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = swordPlayer();
        if (player == null || mc.screen != null) return;
        boolean attackClicked = false;
        while (mc.options.keyAttack.consumeClick()) attackClicked = true;
        if (attackClicked) attack(FlightController.isBoosting() ? AttackKind.LUNGE : AttackKind.LIGHT);
        if (RISING.consumeClick()) attack(AttackKind.RISING);
        if (SPIN.consumeClick()) attack(AttackKind.SPIN);
        if (!aimsAtInteractable(mc)) {
            boolean useClicked = false;
            while (mc.options.keyUse.consumeClick()) useClicked = true;
            if (useClicked) attack(AttackKind.HEAVY);
        }
    }

    private static void onClientTickPost(ClientTickEvent.Post event) {
        clientTicks++;
        remote.values().removeIf(r -> clientTicks - r.startTick > r.def.totalTicks());
        if (Minecraft.getInstance().level == null) remote.clear();
        if (swordPlayer() == null) local.cancel();
    }

    /** Held keys reach vanilla through these events (block breaking, repeated use); swallow them in sword form. */
    private static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (swordPlayer() == null) return;
        if (event.isUseItem() && aimsAtInteractable(Minecraft.getInstance())) return; // doors, levers... (server allows them)
        if (event.isAttack() || event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private static boolean aimsAtInteractable(Minecraft mc) {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && mc.level != null
                && mc.level.getBlockState(hit.getBlockPos()).is(SwordFormRules.TELEKINETIC_INTERACTABLE);
    }

    /** Queues an attack locally (prediction) and sends the intent to the server. */
    public static void attack(AttackKind kind) {
        LocalPlayer player = swordPlayer();
        if (player == null || player.isPassenger() || com.intelligentevolution.client.ResonanceClient.combatLocked()) return;
        float[] aim = LockOn.aim(player);
        local.queue(kind, aim[0], aim[1]);
        PacketDistributor.sendToServer(new AttackInputPayload(kind, aim[0], aim[1]));
    }

    /** Advances the local prediction; called by the flight controller at the start of the local player's tick. */
    public static void tickLocal(LocalPlayer player) {
        if (!SwordFormService.isSword(player) || !player.isAlive()) {
            local.cancel();
            return;
        }
        local.tick(rules(player));
        AttackDefinition def = local.current();
        if (def != null && local.tickInAttack() == def.phases().anticipation() + def.phases().windup()) {
            player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 0.8f, 1.1f + player.getRandom().nextFloat() * 0.2f, false);
        }
    }

    public static AttackStateMachine local() {
        return local;
    }

    private static AttackStateMachine.Rules rules(Player player) {
        return new AttackStateMachine.Rules() {
            @Override
            public @Nullable AttackDefinition get(ResourceLocation id) {
                return IEAttacks.get(player.level().registryAccess(), id);
            }

            @Override
            public boolean canStart(ResourceLocation id, AttackDefinition def) {
                return SwordFormService.data(player).telekinesis() >= def.telekinesisCost();
            }
        };
    }

    public static void handleState(AttackStatePayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        AttackDefinition def = payload.attack().map(id -> IEAttacks.get(mc.level.registryAccess(), id)).orElse(null);
        if (mc.player != null && payload.entityId() == mc.player.getId()) {
            if (def == null) {
                local.cancel();
            } else if (!payload.attack().get().equals(local.currentId())) {
                local.force(payload.attack().get(), def, payload.yaw(), payload.pitch(), 1); // prediction missed it
            }
            return;
        }
        if (def == null) remote.remove(payload.entityId());
        else remote.put(payload.entityId(), new Remote(payload.attack().get(), def, clientTicks, payload.yaw(), payload.pitch()));
    }

    /** The attack to draw for {@code player} this frame, or null. */
    public static @Nullable AttackView view(Player player, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player) {
            AttackDefinition def = local.current();
            if (def == null) return null;
            float t = HitStop.visual(player.getId(), local.tickInAttack(), partialTick);
            return new AttackView(local.currentId(), def, Mth.clamp(t, 0f, def.totalTicks()), local.yaw(), local.pitch());
        }
        Remote r = remote.get(player.getId());
        if (r == null) return null;
        float t = HitStop.visual(player.getId(), clientTicks - r.startTick, partialTick);
        return t > r.def.totalTicks() ? null : new AttackView(r.id, r.def, Math.max(0f, t), r.yaw, r.pitch);
    }

    /** Direction from the sword's centre toward {@code target}. */
    static float[] aimAt(Player player, Vec3 target) {
        Vec3 from = player.position().add(0, SwordFormRules.HEIGHT * 0.5, 0);
        Vec3 d = target.subtract(from);
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, horizontal) * Mth.RAD_TO_DEG);
        return new float[]{Mth.wrapDegrees(yaw), pitch};
    }

    /** Exposed for the dev capture script. */
    public static float[] aimAtForTest(Player player, Vec3 target) {
        return aimAt(player, target);
    }

    private ClientCombat() {}
}
