package com.intelligentevolution.client.ability;

import com.intelligentevolution.client.combat.LockOn;
import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxLibrary;
import com.intelligentevolution.client.vfx.VfxManager;
import com.intelligentevolution.network.UseAbilityPayload;
import com.intelligentevolution.network.VfxEventPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.skill.AbilityVisuals;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Client half of the abilities.
 * <ul>
 *   <li>Input: in sword form the hotbar keys 1–3 use the abilities in slots 1–3 (the sword has no hotbar), aimed like
 *       attacks (look, or the locked-on target). The server decides; failures come back as an action-bar message.</li>
 *   <li>Flame Blade: keeps a flame aura on every sword whose public {@link AbilityVisuals} says it burns.</li>
 *   <li>Thunder Acceleration: when a dash event arrives, leaves afterimages along the owner's path each tick of the
 *       dash and an arrival flash at its end.</li>
 * </ul>
 */
public final class AbilityClient {
    private record Dash(int ownerId, int ticks, int[] age) {}

    private static final Map<Integer, VfxEffect> AURAS = new HashMap<>();
    private static final List<Dash> DASHES = new ArrayList<>();
    /** Ability uses sent since launch (capture checks). */
    public static int usesSent;

    public static void registerGameEvents(IEventBus bus) {
        bus.addListener(AbilityClient::onTickPre);
        bus.addListener(AbilityClient::onTickPost);
    }

    private static void onTickPre(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null || !SwordFormService.isSword(player) || !player.isAlive()) return;
        for (int i = 0; i < 3; i++) {
            boolean pressed = false;
            while (mc.options.keyHotbarSlots[i].consumeClick()) pressed = true;
            if (pressed) use(i);
        }
    }

    /** Asks the server to use slot {@code slot} (0-based) along the current aim. */
    public static void use(int slot) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        float[] aim = LockOn.aim(player);
        PacketDistributor.sendToServer(new UseAbilityPayload(slot, aim[0], aim[1]));
        usesSent++;
    }

    private static void onTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            AURAS.clear();
            DASHES.clear();
            BladeFrames.clear();
            return;
        }
        if (mc.isPaused()) return;
        updateAuras(mc);
        updateDashes(mc);
    }

    private static void updateAuras(Minecraft mc) {
        for (Player player : mc.level.players()) {
            AbilityVisuals v = player.getData(IEAttachments.ABILITY_VISUALS);
            boolean on = SwordFormService.isSword(player) && v.flameActive(mc.level);
            VfxEffect aura = AURAS.get(player.getId());
            if (on && (aura == null || !VfxManager.live().contains(aura))) {
                VfxEffect fx = VfxLibrary.play(VfxIds.FLAME_AURA, new VfxLibrary.Params(player.position(), new Vec3(0, 1, 0), 1f, -1,
                        player.getId(), player.getId() * 977 + (int) v.flameUntil(), v.flameLeft(mc.level) + 4, 0f, 0f));
                if (fx != null) AURAS.put(player.getId(), fx);
            } else if (!on && aura != null) {
                aura.stop();
                AURAS.remove(player.getId());
            }
        }
        AURAS.entrySet().removeIf(e -> mc.level.getEntity(e.getKey()) == null);
    }

    private static void updateDashes(Minecraft mc) {
        Iterator<Dash> it = DASHES.iterator();
        while (it.hasNext()) {
            Dash d = it.next();
            int age = ++d.age()[0];
            Entity e = mc.level.getEntity(d.ownerId());
            if (!(e instanceof Player owner)) {
                it.remove();
                continue;
            }
            if (age <= d.ticks()) {
                BladeFrames.Frame f = BladeFrames.get(owner, 1f);
                VfxManager.play(com.intelligentevolution.client.vfx.VfxLibrary.afterimage(f.centre(), f.rotation(), owner.getId() * 31 + age));
            } else {
                VfxLibrary.play(VfxIds.THUNDER_ARRIVE, new VfxLibrary.Params(BladeFrames.get(owner, 1f).centre(), new Vec3(0, 1, 0),
                        1f, -1, owner.getId(), owner.getId() * 13 + age));
                it.remove();
            }
        }
    }

    /** Called for every effect event before it plays. */
    public static void onVfxEvent(VfxEventPayload payload) {
        if (VfxIds.THUNDER_DASH.equals(payload.id()) && payload.ownerId() >= 0) {
            DASHES.add(new Dash(payload.ownerId(), Math.max(1, Math.round(payload.a())), new int[]{0}));
        }
    }

    /** Is {@code player}'s sword burning (Flame Blade)? */
    public static boolean flameActive(Player player) {
        return player.level() != null && player.getData(IEAttachments.ABILITY_VISUALS).flameActive(player.level());
    }

    public static int auras() {
        return AURAS.size();
    }

    private AbilityClient() {}
}
