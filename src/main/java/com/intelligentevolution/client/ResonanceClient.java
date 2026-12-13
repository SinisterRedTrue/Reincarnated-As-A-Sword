package com.intelligentevolution.client;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.resonance.ResonanceInput;
import com.intelligentevolution.resonance.ResonanceInput.Action;
import com.intelligentevolution.resonance.ResonanceStatus;
import com.intelligentevolution.resonance.HeldBladeMotion;
import com.intelligentevolution.combat.BladePose;
import com.mojang.blaze3d.platform.InputConstants;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonConfiguration;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class ResonanceClient {
    public static final ResourceLocation LAYER = IntelligentEvolution.id("resonance_combat");
    private static final ResourceLocation HOLD_LAYER = IntelligentEvolution.id("resonance_hold_layer");
    private static final ResourceLocation HOLD_CLIP = IntelligentEvolution.id("resonance_hold");
    private static final ResourceLocation FIRST_PERSON_HOLD = IntelligentEvolution.id("resonance_hold_first_person");
    private static final EnumMap<Action, KeyMapping> KEYS = new EnumMap<>(Action.class);
    private static ResonanceStatus status = ResonanceStatus.EMPTY;
    private static int inputToken;
    private static long receivedAt;
    private static final Map<AbstractClientPlayer, Long> PARRY_PAUSES = new WeakHashMap<>();
    private static final Map<AbstractClientPlayer, HeldSwing> HELD_SWINGS = new WeakHashMap<>();
    private static final Map<AbstractClientPlayer, ResourceLocation> GRIP_POSES = new WeakHashMap<>();

    static {
        bind(Action.STEP, "step", GLFW.GLFW_KEY_G);
        bind(Action.PARRY, "parry", GLFW.GLFW_KEY_V);
        bind(Action.RUSH, "rush", GLFW.GLFW_KEY_X);
        bind(Action.GRIP, "grip", GLFW.GLFW_KEY_H);
        bind(Action.INFUSE, "infuse", GLFW.GLFW_KEY_B);
        bind(Action.OVERDRIVE, "overdrive", GLFW.GLFW_KEY_I);
        bind(Action.COUNTER, "respond", GLFW.GLFW_KEY_J);
        bind(Action.FORCE, "force", GLFW.GLFW_KEY_N);
        bind(Action.DUEL_COUNTER, "duel_counter", GLFW.GLFW_KEY_M);
        bind(Action.FEINT, "feint", GLFW.GLFW_KEY_COMMA);
        bind(Action.ASSIST, "assist", GLFW.GLFW_KEY_Y);
        bind(Action.WARD, "ward", GLFW.GLFW_KEY_O);
        bind(Action.LAUNCH, "launch", GLFW.GLFW_KEY_R);
        bind(Action.SHARED_1, "shared_1", GLFW.GLFW_KEY_LEFT_BRACKET);
        bind(Action.SHARED_2, "shared_2", GLFW.GLFW_KEY_RIGHT_BRACKET);
        bind(Action.SHARED_3, "shared_3", GLFW.GLFW_KEY_BACKSLASH);
    }

    private static void bind(Action action, String name, int key) {
        KEYS.put(action, new KeyMapping("key.intelligent_evolution.resonance." + name, InputConstants.Type.KEYSYM,
                key, "key.categories.intelligent_evolution.resonance"));
    }

    static void register(IEventBus mod, IEventBus game) {
        mod.addListener((RegisterKeyMappingsEvent e) -> KEYS.values().forEach(e::register));
        mod.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(LAYER, ResonanceClient::render));
        game.addListener(ResonanceClient::tick);
        game.addListener(ResonanceClient::cutClick);
        game.addListener(ResonanceClient::suppressVanillaCut);
        game.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> receive(ResonanceStatus.EMPTY));
        game.addListener((ClientPlayerNetworkEvent.Clone e) -> receive(ResonanceStatus.EMPTY));
    }

    static void setup() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(HOLD_LAYER, 1490, ResonanceClient::controller);
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, 1500, ResonanceClient::controller);
    }

    private static PlayerAnimationController controller(AbstractClientPlayer player) {
        var controller = new PlayerAnimationController(player, (self, state, setter) -> PlayState.STOP);
        controller.setFirstPersonModeHandler(self -> HeldSwordLayer.heldSword(player) == null
                ? FirstPersonMode.NONE : FirstPersonMode.THIRD_PERSON_MODEL);
        controller.setFirstPersonConfiguration(new FirstPersonConfiguration(true, true, true, true));
        controller.setFirstPersonFollowsCamera(true);
        var mirror = new MirrorModifier();
        mirror.enabled = player.getMainArm() == HumanoidArm.LEFT;
        controller.addModifierBefore(mirror);
        return controller;
    }

    public static void play(AbstractClientPlayer player, ResourceLocation clip) {
        play(player, clip, player.level().getGameTime(), player.getYRot(), player.getXRot(), player.getEyeHeight());
    }

    public static void play(AbstractClientPlayer player, ResourceLocation clip, long startTick, float yaw, float pitch, float eyeHeight) {
        if (PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER) instanceof PlayerAnimationController controller) {
            HeldBladeMotion motion = HeldBladeMotion.fromClip(clip.getPath());
            long now = player.level().getGameTime();
            if (motion != null && now - startTick > HeldBladeMotion.LAST_HIT_TICK + 2) return;
            // PAL and the contact pose both advance from the server's attack tick.
            if (controller.triggerAnimation(clip, motion == null ? 0f : now - startTick)) {
                if (motion == null) HELD_SWINGS.remove(player);
                else HELD_SWINGS.put(player, new HeldSwing(motion, startTick, yaw, pitch, eyeHeight));
            }
        }
    }

    public record HeldSwing(HeldBladeMotion motion, long start, float yaw, float pitch, float eyeHeight) {
        public float age(AbstractClientPlayer carrier, float partial) {
            return carrier.level().getGameTime() - start + partial;
        }

        public BladePose pose(AbstractClientPlayer carrier, float partial) {
            return motion.pose(carrier.getPosition(partial), eyeHeight, yaw, pitch,
                    carrier.getMainArm() == HumanoidArm.LEFT, age(carrier, partial));
        }
    }

    public static HeldSwing heldSwing(AbstractClientPlayer carrier) {
        return HELD_SWINGS.get(carrier);
    }

    public static float heldSwingAge(AbstractClientPlayer carrier, float partial) {
        HeldSwing swing = heldSwing(carrier);
        return swing == null ? -1 : swing.age(carrier, partial);
    }

    public static void parryPause(int entityId) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(entityId) instanceof AbstractClientPlayer p
                && PlayerAnimationAccess.getPlayerAnimationLayer(p, LAYER) instanceof PlayerAnimationController controller) {
            controller.pause();
            PARRY_PAUSES.put(p, level.getGameTime() + 1);
        }
    }

    public static void receive(ResonanceStatus update) {
        if (update.token() != status.token()) inputToken = 0;
        receivedAt = net.minecraft.Util.getMillis();
        status = update;
    }

    public static boolean overdrive() { return status.has(ResonanceStatus.DRIVE); }
    public static boolean combatLocked() { return status.has(ResonanceStatus.LOCKED); }
    public static ResonanceStatus statusForCapture() { return status; }

    private static boolean holding() {
        return status.has(ResonanceStatus.HELD) && status.has(ResonanceStatus.WIELDER);
    }

    private static void cutClick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (!holding() || mc.player == null || mc.screen != null || mc.getConnection() == null) return;
        if (!mc.options.keyAttack.consumeClick()) return;
        while (mc.options.keyAttack.consumeClick()) { }
        if (mc.getConnection().hasChannel(ResonanceInput.TYPE)) {
            int cut = mc.options.keyShift.isDown() ? -1 : mc.options.keyJump.isDown() ? 1 : 0;
            PacketDistributor.sendToServer(new ResonanceInput(Action.CUT.ordinal(), 0, cut, mc.options.keySprint.isDown() ? 1 : 0));
        }
    }

    private static void suppressVanillaCut(InputEvent.InteractionKeyMappingTriggered event) {
        if (holding() && event.isAttack()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    private static void updateGripPoses(Minecraft mc) {
        if (mc.level == null) return;
        PARRY_PAUSES.entrySet().removeIf(entry -> {
            if (entry.getKey().level() == mc.level && entry.getValue() > mc.level.getGameTime()) return false;
            if (PlayerAnimationAccess.getPlayerAnimationLayer(entry.getKey(), LAYER) instanceof PlayerAnimationController controller)
                controller.unpause();
            return true;
        });
        for (AbstractClientPlayer p : mc.level.players()) {
            if (!(PlayerAnimationAccess.getPlayerAnimationLayer(p, HOLD_LAYER) instanceof PlayerAnimationController pose)) continue;
            boolean holding = HeldSwordLayer.heldSword(p) != null;
            if (!holding) {
                if (pose.isActive()) pose.stop();
                GRIP_POSES.remove(p);
                continue;
            }
            boolean mirror = p.getMainArm() == HumanoidArm.LEFT;
            if (pose.getModifier(0) instanceof MirrorModifier modifier) modifier.enabled = mirror;
            if (PlayerAnimationAccess.getPlayerAnimationLayer(p, LAYER) instanceof PlayerAnimationController action
                    && action.getModifier(0) instanceof MirrorModifier modifier) modifier.enabled = mirror;
            boolean firstPerson = mc.getCameraEntity() == p && mc.options.getCameraType().isFirstPerson();
            ResourceLocation clip = firstPerson ? FIRST_PERSON_HOLD : HOLD_CLIP;
            if (!clip.equals(GRIP_POSES.put(p, clip)) || !pose.isActive()) pose.triggerAnimation(clip);
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        updateGripPoses(mc);
        if (mc.player == null || mc.screen != null || mc.getConnection() == null) return;
        var options = mc.options;
        int forward = (options.keyUp.isDown() ? 1 : 0) - (options.keyDown.isDown() ? 1 : 0);
        int strafe = (options.keyLeft.isDown() ? 1 : 0) - (options.keyRight.isDown() ? 1 : 0);
        for (var entry : KEYS.entrySet()) {
            if (!entry.getValue().consumeClick()) continue;
            while (entry.getValue().consumeClick()) { /* drain repeated key events */ }
            Action action = entry.getKey();
            if (!usable(action)) continue;
            if (action == Action.GRIP && !status.has(ResonanceStatus.WIELDER)) action = Action.RELEASE;
            if (action == Action.COUNTER && status.prompt() == ResonanceStatus.REINFORCE) action = Action.REINFORCE;
            if (action == Action.LAUNCH && !status.has(ResonanceStatus.WIELDER)) action = Action.ACCEPT_LAUNCH;
            int token = switch (action) {
                case FORCE, DUEL_COUNTER, FEINT, COUNTER, REINFORCE, ASSIST, ACCEPT_LAUNCH -> status.token();
                case SHARED_1, SHARED_2, SHARED_3 -> net.minecraft.client.gui.screens.Screen.hasAltDown() ? -1 : 0;
                default -> 0;
            };
            if (token > 0 && (inputToken == token || status.ticks() <= 0)) continue;
            if (!mc.getConnection().hasChannel(ResonanceInput.TYPE)) continue;
            PacketDistributor.sendToServer(new ResonanceInput(action.ordinal(), token, forward, strafe));
            if (token > 0 && action != Action.COUNTER) inputToken = token;
            break;
        }
    }

    private static boolean usable(Action action) {
        boolean wielder = status.has(ResonanceStatus.WIELDER);
        return switch (action) {
            case STEP, PARRY, RUSH -> wielder;
            case GRIP, OVERDRIVE -> !status.partner().isEmpty();
            case INFUSE -> !wielder && !status.partner().isEmpty();
            case COUNTER -> status.prompt() == ResonanceStatus.COUNTER || status.prompt() == ResonanceStatus.REINFORCE;
            case FORCE, DUEL_COUNTER, FEINT -> status.prompt() == ResonanceStatus.CLASH;
            case ASSIST -> status.prompt() == ResonanceStatus.ASSIST;
            case WARD -> !wielder && status.has(ResonanceStatus.HELD);
            case LAUNCH -> holding() || status.prompt() == ResonanceStatus.LAUNCH;
            case SHARED_1, SHARED_2, SHARED_3 -> holding() && status.shared().stream()
                    .anyMatch(entry -> entry.slot() == action.ordinal() - Action.SHARED_1.ordinal());
            default -> false;
        };
    }

    private static String key(Action action) { return KEYS.get(action).getTranslatedKeyMessage().getString(); }

    private static void render(GuiGraphics gui, DeltaTracker time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.options.hideGui) return;
        var combo = com.intelligentevolution.client.ability.AbilityClient.comboHud(mc.player);
        if (combo != null) {
            gui.drawCenteredString(mc.font, combo, gui.guiWidth() / 2, gui.guiHeight() - 69, 0xFFF2CD87);
        }
        int x = 9, y = 9;
        if (status.has(ResonanceStatus.WIELDER)) {
            bar(gui, x, y, 108, status.stamina() / 100f, 0xFF80D6A4, "Stamina  " + status.stamina());
            y += 24;
        }
        if (!status.partner().isEmpty()) {
            String phase = status.has(ResonanceStatus.DRIVE) ? "Overdrive" : status.meter() >= 50 ? "Synchronized" : "Linked";
            int color = status.has(ResonanceStatus.DRIVE) ? 0xFFEAC478 : 0xFF57CAF4;
            int width = Math.max(108, mc.font.width(phase + "  " + status.meter()) + 8);
            bar(gui, x, y, width, status.meter() / 100f, color, phase + "  " + status.meter());
            String partner = status.partner() + (status.has(ResonanceStatus.HELD) ? " · Held" : "");
            gui.drawString(mc.font, partner, x + 3, y + 18, 0xFFB8DBF3);
            if (status.has(ResonanceStatus.INFUSED)) gui.drawString(mc.font, "Air Slash infused", x + 3, y + 28, color);
            if (status.has(ResonanceStatus.READY)) {
                gui.drawString(mc.font, status.has(ResonanceStatus.VOTED) ? "Awaiting partner"
                        : "[" + key(Action.OVERDRIVE) + "] Confirm Overdrive", x + 3, y + 39, 0xFFEAC478);
            }
            if (status.has(ResonanceStatus.WARDED)) gui.drawString(mc.font, "Barrier", x + 3, y + 50, color);
            int row = y + 61;
            for (var entry : status.shared()) {
                Action slot = Action.values()[Action.SHARED_1.ordinal() + entry.slot()];
                var skill = entry.skill();
                Component name = Component.translatable("skill." + skill.getNamespace() + "." + skill.getPath());
                String label = "[" + key(slot) + "] " + name.getString();
                if (entry.seconds() > 0) label += " · " + entry.seconds() + "s";
                gui.drawString(mc.font, label, x + 3, row, entry.seconds() > 0 ? 0xFF96A4B5 : 0xFFEAC478);
                row += 11;
            }
        }
        if (status.prompt() == ResonanceStatus.NONE || status.duration() < 1) return;
        String cue = switch (status.prompt()) {
            case ResonanceStatus.COUNTER -> "[" + key(Action.COUNTER) + "] Resonant Counter";
            case ResonanceStatus.REINFORCE -> "[" + key(Action.COUNTER) + "] Reinforce clash";
            case ResonanceStatus.ASSIST -> "[" + key(Action.ASSIST) + "] Accelerate blade";
            case ResonanceStatus.LAUNCH -> "[" + key(Action.LAUNCH) + "] Consent to launch";
            default -> "[" + key(Action.FORCE) + "] Force   [" + key(Action.DUEL_COUNTER)
                    + "] Counter   [" + key(Action.FEINT) + "] Feint";
        };
        if (status.token() == inputToken) cue = "Response sent";
        float elapsed = (net.minecraft.Util.getMillis() - receivedAt) / 50f;
        float remaining = Math.max(0, status.ticks() - elapsed);
        if (status.prompt() == ResonanceStatus.CLASH && inputToken != status.token()) {
            cue = String.format(java.util.Locale.ROOT, "%.2fs  %s", remaining / 20f, cue);
        }
        int width = Math.max(145, mc.font.width(cue) + 10);
        bar(gui, (gui.guiWidth() - width) / 2, gui.guiHeight() / 2 + 23, width,
                remaining / status.duration(), 0xFF64D5FF, cue);
    }

    private static void bar(GuiGraphics gui, int x, int y, int width, float level, int color, String label) {
        gui.fill(x, y, x + width, y + 16, 0xD91A2436);
        gui.fill(x + 2, y + 13, x + width - 2, y + 15, 0xFF314058);
        gui.fill(x + 2, y + 13, x + 2 + Math.round((width - 4) * level), y + 15, color);
        gui.drawString(Minecraft.getInstance().font, label, x + 4, y + 3, 0xFFF0F7FE);
    }

    private ResonanceClient() {}
}
