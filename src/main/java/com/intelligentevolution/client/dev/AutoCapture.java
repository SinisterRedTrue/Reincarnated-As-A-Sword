package com.intelligentevolution.client.dev;

import com.intelligentevolution.client.screen.SwordScreen;
import com.intelligentevolution.client.fx.CameraEffects;
import com.intelligentevolution.client.fx.HitFeedback;
import com.intelligentevolution.client.fx.HitStop;
import com.intelligentevolution.client.fx.ImpactArbiter;
import com.intelligentevolution.client.fx.ImpactFrame;
import com.intelligentevolution.network.FxDebugPayload;
import com.intelligentevolution.client.vfx.SwordTrails;
import com.intelligentevolution.client.vfx.VfxDebug;
import com.intelligentevolution.client.vfx.VfxLibrary;
import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxManager;
import com.intelligentevolution.client.vfx.VfxQuality;
import com.intelligentevolution.config.IEClientConfig;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.SwordFormClient;
import com.intelligentevolution.client.flight.FlightController;
import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.combat.CombatDebugRenderer;
import com.intelligentevolution.client.combat.LockOn;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.command.SwordDevCommands;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.network.NotifyPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.network.chat.Component;
import net.minecraft.client.KeyMapping;
import net.minecraft.world.phys.Vec3;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Dev-only scripted capture run, so visual changes can be checked without a person at the keyboard.
 * Active only when the JVM property {@code intelligent_evolution.autocapture=true} is set (the {@code captureClient}
 * Gradle run sets it, with its own game directory {@code run-capture/}). Never active in a normal game.
 * <p>
 * Script: create or open a flat world, reincarnate, screenshot from several angles, revert, screenshot, write
 * {@code run-capture/autocapture/results.txt} with PASS/FAIL checks, then quit.
 */
public final class AutoCapture {
    private static int evolutionPlays;
    private static final String WORLD = "ie_capture";
    private static final boolean ENABLED = Boolean.getBoolean("intelligent_evolution.autocapture");
    private static final int TIMEOUT_TICKS = 20 * (CombatLabCapture.ENABLED ? 420 : 180);

    private static boolean worldRequested;
    private static int titleTicks;
    private static int tick = -1; // ticks since the local player is in the world
    private static int totalTicks;
    private static final List<String> results = new ArrayList<>();

    public static void registerGameEvents(IEventBus gameBus) {
        WeaponCapture.registerPartner(gameBus);
        HeldBladeNetworkCapture.register(gameBus);
        if (!ENABLED) return;
        if (CombatLabCapture.ENABLED) CombatLabCapture.register(gameBus);
        IntelligentEvolution.LOGGER.warn("AutoCapture enabled: this client will create a world, take screenshots and quit");
        gameBus.addListener(AutoCapture::onClientTick);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (++totalTicks > TIMEOUT_TICKS) {
            results.add("FAIL timeout after " + TIMEOUT_TICKS + " ticks (stage tick=" + tick + ")");
            finish(mc);
            return;
        }

        if (mc.player == null || mc.level == null) {
            if (!worldRequested && mc.screen instanceof TitleScreen && ++titleTicks > 20) openWorld(mc);
            return;
        }
        if (mc.isPaused()) return;
        tick++;
        runScript(mc, mc.player);
    }

    private static void openWorld(Minecraft mc) {
        worldRequested = true;
        mc.options.pauseOnLostFocus = false;
        if (mc.getLevelSource().levelExists(WORLD)) {
            mc.createWorldOpenFlows().openWorld(WORLD, () -> mc.setScreen(new TitleScreen()));
        } else {
            LevelSettings settings = new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                    new GameRules(), WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(20261210L, false, false),
                    registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                            .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    new TitleScreen());
        }
    }

    // ---- flight measurement (Phase 4)
    private static Vec3 lastPos;
    private static final double[] recentSpeeds = new double[5];
    private static final Set<KeyMapping> held = new HashSet<>();
    private static double climbStartY;

    private static double avgSpeed() {
        double sum = 0;
        for (double v : recentSpeeds) sum += v;
        return sum / recentSpeeds.length;
    }

    private static void hold(KeyMapping key, boolean down) {
        if (down) held.add(key); else { held.remove(key); key.setDown(false); }
    }

    private static void runScript(Minecraft mc, LocalPlayer player) {
        if (HeldBladeNetworkCapture.WIELDER) {
            HeldBladeNetworkCapture.wielder(mc, player, tick);
            return;
        }
        if (CombatLabCapture.ENABLED) {
            CombatLabCapture.run(mc, player, tick);
            return;
        }
        if (tick >= 1940) {
            WeaponCapture.run(mc, player, tick - 250);
            return;
        }
        WeaponCapture.parkPeer(mc, player, tick);
        Vec3 pos = player.position();
        if (lastPos != null) recentSpeeds[tick % recentSpeeds.length] = pos.distanceTo(lastPos);
        lastPos = pos;
        for (KeyMapping key : held) key.setDown(true); // re-assert simulated key presses every tick

        if (tracking) {
            maxLag = Math.max(maxLag, HitStop.lag(player.getId()));
            maxCamera = Math.max(maxCamera, Math.abs(CameraEffects.yaw()) + Math.abs(CameraEffects.pitch()));
            for (VfxEffect fx : VfxManager.live()) {
                if (fx.id.equals(VfxIds.IMPACT_SPARK)) minSparkScale = Math.min(minSparkScale, fx.timeScale);
            }
        }

        double cruise = IEConfig.CRUISE_SPEED.get();
        double boost = IEConfig.BOOST_SPEED.get();
        switch (tick) {
            // The capture world is reused: start human even if the last run quit while a sword.
            case 30 -> onServer(mc, player.getUUID(), (server, sp) -> {
                if (SwordFormService.isSword(sp)) SwordFormService.revert(sp);
            });
            case 40 -> {
                mc.options.hideGui = true;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    server.overworld().setDayTime(6000);
                    server.overworld().setWeatherParameters(6000, 0, false, false);
                    sp.teleportTo(0.5, -55.0, 0.5);
                    SwordFormService.reincarnate(sp);
                });
            }
            case 50 -> look(player, 30f, 0f);
            case 70 -> {
                check("client sees sword form", SwordFormService.isSword(player));
                check("client hitbox is " + SwordFormRules.HEIGHT + " tall (was " + player.getBbHeight() + ")", Math.abs(player.getBbHeight() - SwordFormRules.HEIGHT) < 1e-3);
                check("camera switched to third person", mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK);
                check("client is flying", player.getAbilities().flying);
                check("client vanilla flying speed is 0", player.getAbilities().getFlyingSpeed() == 0f);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    check("server hitbox is " + SwordFormRules.HEIGHT + " tall", Math.abs(sp.getBbHeight() - SwordFormRules.HEIGHT) < 1e-3);
                    check("server grants flight", sp.mayFly() && sp.getAbilities().flying);
                });
                check("hovering sword is still (speed " + fmt(avgSpeed()) + ")", avgSpeed() < 0.005);
                shot(mc, "p4_0_hover_back");
            }
            // ---- regression shots of the Stage I look
            case 72 -> SwordFormClient.debugChaseDistance = 1.7f;
            case 80 -> shot(mc, "p4_0b_close_back");
            case 81 -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            case 90 -> shot(mc, "p4_0c_close_front");
            case 91 -> {
                SwordFormClient.debugChaseDistance = null;
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                look(player, 0f, 0f);
            }
            case 120 -> WeaponCapture.openLoopback(mc, player);
            // ---- flight: cruise, boost, glide, banked turn, climb
            case 100 -> hold(mc.options.keyUp, true);
            case 125 -> {
                double v = avgSpeed();
                check("cruise speed reached: " + fmt(v) + " vs cap " + fmt(cruise), v > cruise * 0.95 && v < cruise * 1.02);
                shot(mc, "p4_1_cruise");
            }
            case 126 -> hold(mc.options.keySprint, true);
            case 150 -> {
                double v = avgSpeed();
                check("boost speed reached: " + fmt(v) + " vs cap " + fmt(boost), v > boost * 0.95 && v < boost * 1.02);
                check("FOV widened at boost (" + fmt(FlightController.speedFraction(1f)) + " of boost)", FlightController.speedFraction(1f) > 0.8f);
                shot(mc, "p4_2_boost");
            }
            case 151 -> { hold(mc.options.keyUp, false); hold(mc.options.keySprint, false); }
            case 158 -> shot(mc, "p4_3_gliding");
            case 200 -> {
                check("glided to a stop after release (speed " + fmt(avgSpeed()) + ")", avgSpeed() < 0.005);
                onServer(mc, player.getUUID(), (server, sp) ->
                        check("legit flight was never corrected (" + FlightGuard.corrections(sp) + ")", FlightGuard.corrections(sp) == 0));
                hold(mc.options.keyUp, true);
            }
            case 230 -> shot(mc, "p4_4_banked_turn");
            case 236 -> {
                hold(mc.options.keyUp, false);
                look(player, player.getYRot(), -35f);
            }
            case 250 -> {
                climbStartY = player.getY();
                hold(mc.options.keyUp, true);
            }
            case 270 -> {
                check("looking up and flying forward climbs (+" + fmt(player.getY() - climbStartY) + " blocks)", player.getY() - climbStartY > 4);
                shot(mc, "p4_5_climb");
                hold(mc.options.keyUp, false);
                look(player, player.getYRot(), 0f);
            }
            // ---- cheat test: a client flying at 3x the allowed speed must be moved back by the server
            case 300 -> {
                FlightController.debugSpeedMultiplier = 3.0;
                hold(mc.options.keyUp, true);
                hold(mc.options.keySprint, true);
            }
            case 340 -> {
                hold(mc.options.keyUp, false);
                hold(mc.options.keySprint, false);
                FlightController.debugSpeedMultiplier = 1.0;
                onServer(mc, player.getUUID(), (server, sp) ->
                        check("server corrected the 3x speed cheat (" + FlightGuard.corrections(sp) + " corrections)", FlightGuard.corrections(sp) > 0));
            }
            // ---- Phase 5: HUD at every GUI scale, delta sync, boost running dry
            case 345 -> {
                mc.options.hideGui = false;
                onServer(mc, player.getUUID(), (server, sp) -> {
                    SwordData d = SwordFormService.data(sp);
                    for (String id : List.of("air_slash", "flame_blade", "thunder_acceleration")) d.learn(IntelligentEvolution.id(id));
                    long now = sp.level().getGameTime();
                    d.startCooldown(IntelligentEvolution.id("flame_blade"), now, 200);
                    d.startCooldown(IntelligentEvolution.id("thunder_acceleration"), now, 70);
                    d.setMana(15f);
                    d.setTelekinesis(60f);
                    sp.setHealth(14f);
                    SwordFormService.syncData(sp);
                    SwordResources.sendNow(sp);
                    NotifyPayload.send(sp, Component.translatable("notify.intelligent_evolution.skill_acquired",
                            Component.translatable("skill.intelligent_evolution.air_slash")));
                });
            }
            case 352 -> {
                SwordData client = SwordFormService.data(player);
                float cm = client.mana(), ct = client.telekinesis();
                onServer(mc, player.getUUID(), (server, sp) -> {
                    SwordData d = SwordFormService.data(sp);
                    check("client mana matches server (" + fmt(cm) + " vs " + fmt(d.mana()) + ")", Math.abs(cm - d.mana()) < 0.5);
                    check("client telekinesis matches server (" + fmt(ct) + " vs " + fmt(d.telekinesis()) + ")", Math.abs(ct - d.telekinesis()) < 1.5);
                });
                check("client sees 3 equipped skills", client.equipped(0) != null && client.equipped(1) != null && client.equipped(2) != null);
            }
            case 355 -> setGuiScale(mc, 1);
            case 358 -> shot(mc, "p5_1_hud_scale1");
            case 360 -> setGuiScale(mc, 2);
            case 363 -> shot(mc, "p5_2_hud_scale2");
            case 365 -> setGuiScale(mc, 3);
            case 368 -> shot(mc, "p5_3_hud_scale3");
            case 370 -> setGuiScale(mc, 4);
            case 373 -> shot(mc, "p5_4_hud_scale4");
            case 375 -> {
                check("GUI scale 4 is available at this window size (" + mc.getWindow().getGuiScale() + ")", mc.getWindow().getGuiScale() == 4);
                setGuiScale(mc, 2);
                SwordData d = SwordFormService.data(player);
                check("cooldown visible on the client", d.cooldownRemaining(IntelligentEvolution.id("flame_blade"), player.level().getGameTime()) > 0);
            }
            case 390 -> onServer(mc, player.getUUID(), (server, sp) -> {
                SwordFormService.data(sp).setTelekinesis(20f);
                SwordFormService.data(sp).setMana(SwordFormService.data(sp).stats().maxMana());
                SwordResources.sendNow(sp);
                correctionsBefore = FlightGuard.corrections(sp);
            });
            case 395 -> { hold(mc.options.keyUp, true); hold(mc.options.keySprint, true); }
            case 408 -> {
                check("boosting while telekinesis lasts", FlightController.isBoosting());
                shot(mc, "p5_5_boost_draining");
            }
            case 480 -> {
                double v = avgSpeed();
                check("boost stops when telekinesis is empty", !FlightController.isBoosting());
                check("speed falls back to cruise (" + fmt(v) + " vs " + fmt(cruise) + ")", v > cruise * 0.95 && v < cruise * 1.05);
                shot(mc, "p5_6_telekinesis_empty");
                onServer(mc, player.getUUID(), (server, sp) -> check("running out of telekinesis was not rubber-banded ("
                        + (FlightGuard.corrections(sp) - correctionsBefore) + " corrections)", FlightGuard.corrections(sp) == correctionsBefore));
            }
            case 481 -> { hold(mc.options.keyUp, false); hold(mc.options.keySprint, false); }
            // ---- Phase 6: combo against a training dummy (hitboxes drawn), thrust, lock-on, lunge
            case 500 -> {
                CombatDebugRenderer.enabled = true;
                look(player, 0f, 0f);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    sp.teleportTo(0.5, -56.0, 0.5);
                    sp.setYRot(0f);
                    sp.setXRot(0f);
                    FlightGuard.allowTeleport(sp);
                    SwordFormService.data(sp).refill();
                    SwordResources.sendNow(sp);
                    // the capture world is reused between runs: clear dummies left by earlier runs first
                    sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), d -> true).forEach(d -> d.discard());
                    SwordDevCommands.spawnDummy(sp.serverLevel(), new Vec3(0.5, -56.0, 2.7), 180f);
                });
            }
            case 505 -> look(player, 0f, 0f);
            case 510 -> click(mc.options.keyAttack);
            case 515 -> check("light attack starts the right slash", IEAttacks.SLASH_RIGHT.equals(ClientCombat.local().currentId()));
            case 519 -> shot(mc, "p6_1_slash_right_hitbox");
            case 521 -> click(mc.options.keyAttack);
            case 527 -> check("buffered press chains into the left slash", IEAttacks.SLASH_LEFT.equals(ClientCombat.local().currentId()));
            case 531 -> shot(mc, "p6_2_slash_left_hitbox");
            case 533 -> click(mc.options.keyAttack);
            case 540 -> check("third press chains into the overhead", IEAttacks.SLASH_OVERHEAD.equals(ClientCombat.local().currentId()));
            case 545 -> shot(mc, "p6_3_overhead_hitbox");
            case 565 -> onServer(mc, player.getUUID(), (server, sp) -> {
                int hits = SwordCombat.state(sp).hitsLanded();
                check("server landed all 3 combo hits on the dummy (" + hits + ")", hits == 3);
                hitsBefore = hits;
            });
            case 570 -> click(mc.options.keyUse);
            case 575 -> check("use key starts the thrust", IEAttacks.THRUST.equals(ClientCombat.local().currentId()));
            case 582 -> shot(mc, "p6_4_thrust_hitbox");
            case 598 -> onServer(mc, player.getUUID(), (server, sp) ->
                    check("thrust hit the dummy", SwordCombat.state(sp).hitsLanded() == hitsBefore + 1));
            case 600 -> {
                look(player, 25f, -10f);
                CombatDebugRenderer.enabled = false;
            }
            case 602 -> click(LockOn.KEY);
            case 630 -> {
                LivingEntity t = LockOn.target();
                check("lock-on picked the dummy", t instanceof com.intelligentevolution.combat.TrainingDummyEntity);
                float wantYaw = t == null ? 0f : ClientCombat.aimAtForTest(player, t.getBoundingBox().getCenter())[0];
                check("camera turned to frame the target (yaw off by " + fmt(Mth.wrapDegrees(player.getYRot() - wantYaw)) + ")",
                        Math.abs(Mth.wrapDegrees(player.getYRot() - wantYaw)) < 12f);
                shot(mc, "p6_5_lock_on");
            }
            case 635 -> onServer(mc, player.getUUID(), (server, sp) -> {
                sp.teleportTo(0.5, -56.0, -5.5);
                FlightGuard.allowTeleport(sp);
                SwordFormService.data(sp).refill();
                SwordResources.sendNow(sp);
                hitsBefore = SwordCombat.state(sp).hitsLanded();
                correctionsBefore = FlightGuard.corrections(sp);
            });
            case 645 -> { hold(mc.options.keyUp, true); hold(mc.options.keySprint, true); }
            case 654 -> {
                check("boosting before the lunge", FlightController.isBoosting());
                click(mc.options.keyAttack);
            }
            case 656 -> {
                hold(mc.options.keyUp, false);
                hold(mc.options.keySprint, false);
                check("attack while boosting is the Telekinetic Lunge", IEAttacks.LUNGE.equals(ClientCombat.local().currentId()));
            }
            case 661 -> shot(mc, "p6_6_lunge");
            case 700 -> {
                click(LockOn.KEY);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    check("lunge hit the dummy", SwordCombat.state(sp).hitsLanded() > hitsBefore);
                    check("lunge movement was not rubber-banded (" + (FlightGuard.corrections(sp) - correctionsBefore) + ")",
                            FlightGuard.corrections(sp) == correctionsBefore);
                    check("lunge spent telekinesis", SwordFormService.data(sp).telekinesis() < SwordFormService.data(sp).stats().maxTelekinesis());
                });
            }
            case 705 -> check("lock-on released", LockOn.target() == null);
            // ---- Phase 7: VFX framework ----
            case 710 -> {
                CombatDebugRenderer.enabled = false;
                VfxQuality.override = IEClientConfig.ParticleQuality.HIGH;
                VfxDebug.stats = true;
                groundY = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
                trailsBefore = SwordTrails.started;
                sparksBefore = VfxLibrary.plays(VfxIds.IMPACT_SPARK);
                look(player, 0f, 0f);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    sp.serverLevel().setDayTime(6000);
                    sp.teleportTo(0.5, -56.0, 0.5);
                    sp.setYRot(0f);
                    sp.setXRot(0f);
                    FlightGuard.allowTeleport(sp);
                    SwordFormService.data(sp).refill();
                    SwordResources.sendNow(sp);
                    sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), d -> true).forEach(d -> d.discard());
                    SwordDevCommands.spawnDummy(sp.serverLevel(), new Vec3(0.5, -56.0, 2.7), 180f);
                });
            }
            case 715 -> look(player, 0f, 0f);
            case 720 -> click(mc.options.keyAttack);
            case 727 -> check("slash starts a blade trail driven by the attack keyframes",
                    SwordTrails.started > trailsBefore && VfxManager.count(fx -> fx.id.equals(SwordTrails.ID)) >= 1);
            case 728 -> shot(mc, "p7_1_slash_trail");
            case 731 -> shot(mc, "p7_2_hit_spark");
            case 736 -> check("confirmed hit played the server's impact spark", VfxLibrary.plays(VfxIds.IMPACT_SPARK) > sparksBefore);
            case 740 -> {
                look(player, 0f, 15f);
                vfx(VfxIds.CRESCENT_SLASH, 0.5, -55.8, 1.5);
            }
            case 744 -> {
                check("crescent slash drew geometry (" + VfxManager.lastQuads + " quads)", VfxManager.lastQuads > 0);
                check("high quality draws distortion", VfxManager.lastDistortion);
                shot(mc, "p7_3_crescent_slash");
            }
            case 750 -> { look(player, 0f, 20f); vfx(VfxIds.LIGHTNING_STRIKE, 0.5, groundY, 9); }
            case 752 -> shot(mc, "p7_4_lightning");
            case 770 -> { vfx(VfxIds.FLAME_BURST, -1.5, groundY, 6); vfx(VfxIds.GROUND_SCORCH, 2.5, groundY, 6); }
            case 780 -> shot(mc, "p7_5_flame_scorch");
            case 790 -> vfx(VfxIds.PRESSURE_RING, 0.5, groundY, 6);
            case 794 -> shot(mc, "p7_6_pressure_ring");
            case 800 -> { look(player, 0f, 5f); vfx(VfxIds.DISSOLVE_ORB, 0.5, -55.5, 4.5); }
            case 828 -> shot(mc, "p7_7_dissolve");
            case 831 -> onServer(mc, player.getUUID(), (server, sp) -> sp.serverLevel().setDayTime(18000));
            case 835 -> {
                look(player, 0f, 20f);
                vfx(VfxIds.LIGHTNING_STRIKE, 2.5, groundY, 10);
                vfx(VfxIds.FLAME_BURST, -2.0, groundY, 7);
                vfx(VfxIds.CRESCENT_SLASH, 0.5, -55.8, 1.5);
            }
            case 839 -> shot(mc, "p7_8_night");
            case 845 -> onServer(mc, player.getUUID(), (server, sp) -> sp.serverLevel().setDayTime(6000));
            case 860 -> qualityScene(IEClientConfig.ParticleQuality.LOW);
            case 864 -> { check("low quality: no distortion", !VfxManager.lastDistortion); shot(mc, "p7_9_quality_low"); }
            case 880 -> qualityScene(IEClientConfig.ParticleQuality.MEDIUM);
            case 884 -> { check("medium quality: no distortion", !VfxManager.lastDistortion); shot(mc, "p7_10_quality_medium"); }
            case 900 -> qualityScene(IEClientConfig.ParticleQuality.HIGH);
            case 904 -> { check("high quality: distortion on", VfxManager.lastDistortion); shot(mc, "p7_11_quality_high"); }
            // A pool dug into the ground (three deep, contained by dirt) so the water cannot spread; restored below.
            case 910 -> onServer(mc, player.getUUID(), (server, sp) -> fillBox(sp, -3, 4, 4, 11, groundY - 3, groundY - 1, Blocks.WATER.defaultBlockState()));
            case 915 -> {
                look(player, 0f, 35f);
                vfx(VfxIds.LIGHTNING_STRIKE, 0.5, groundY - 3, 8);
                vfx(VfxIds.PRESSURE_RING, 0.5, groundY - 3, 7);
                vfx(VfxIds.CRESCENT_SLASH, 0.5, groundY - 1.5, 4.5);
            }
            case 918 -> shot(mc, "p7_12_through_water");
            case 930 -> onServer(mc, player.getUUID(), (server, sp) -> {
                sp.teleportTo(0.5, groundY - 1.6, 7.5);
                FlightGuard.allowTeleport(sp);
            });
            case 936 -> look(player, 0f, 5f);
            case 938 -> {
                vfx(VfxIds.LIGHTNING_STRIKE, 0.5, groundY - 3, 10.5);
                vfx(VfxIds.FLAME_BURST, -2.0, groundY - 3, 10);
                vfx(VfxIds.IMPACT_SPARK, 1.5, groundY - 1.6, 9.5);
                vfx(VfxIds.DISSOLVE_ORB, 2.5, groundY - 1.6, 10.5);
            }
            case 941 -> {
                check("camera is underwater for the underwater shot", player.isUnderWater());
                shot(mc, "p7_13_underwater");
            }
            case 950 -> onServer(mc, player.getUUID(), (server, sp) -> {
                fillBox(sp, -3, 4, 4, 11, groundY - 3, groundY - 2, Blocks.DIRT.defaultBlockState());
                fillBox(sp, -3, 4, 4, 11, groundY - 1, groundY - 1, Blocks.GRASS_BLOCK.defaultBlockState());
                fillBox(sp, -5, 6, 4, 4, groundY, groundY + 6, Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
                sp.teleportTo(0.5, -56.0, 0.5);
                FlightGuard.allowTeleport(sp);
            });
            case 958 -> look(player, 0f, 15f);
            case 960 -> {
                vfx(VfxIds.CRESCENT_SLASH, 0.5, -55.8, 1.5);
                vfx(VfxIds.FLAME_BURST, -3.5, groundY, 7);
                vfx(VfxIds.LIGHTNING_STRIKE, 3.5, groundY, 8);
            }
            case 964 -> shot(mc, "p7_14_behind_glass");
            case 975 -> onServer(mc, player.getUUID(), (server, sp) -> fillBox(sp, -5, 6, 4, 4, groundY, groundY + 6, Blocks.AIR.defaultBlockState()));
            case 1050 -> check("every effect finished and was removed (" + VfxManager.count() + " left"
                    + VfxManager.live().stream().map(fx -> " " + fx.id.getPath() + " t=" + fmt(fx.time(0f)) + "/"
                            + fmt(fx.timeline.duration()) + " owner=" + fx.owner + " ts=" + fmt(fx.timeScale) + " emitting=" + fx.emitting())
                    .collect(java.util.stream.Collectors.joining()) + ")", VfxManager.count() == 0);
            case 1052 -> results.add("INFO baseline with no effects: " + mc.getFps() + " fps");
            case 1055 -> { look(player, 0f, 12f); VfxDebug.stressCount = 30; }
            case 1120 -> {
                int alive = VfxManager.count(fx -> VfxDebug.STRESS_TAG.equals(fx.tag));
                results.add("INFO stress: " + alive + " effects alive, " + VfxManager.lastQuads + " quads, " + mc.getFps() + " fps");
                check("stress test keeps 30 effects alive (" + alive + ")", alive >= 30);
                check("30 simultaneous effects stay at or above 60 fps (" + mc.getFps() + ")", mc.getFps() >= 60);
                shot(mc, "p7_15_stress30");
            }
            case 1125 -> {
                VfxDebug.stressCount = 0;
                VfxManager.clear();
                VfxDebug.stats = false;
                VfxQuality.override = null;
                check("clear removes all effects", VfxManager.count() == 0);
            }
            // ---- Phase 8: hit feedback. Light hit (hit-stop + camera, no impact frame), miss (nothing),
            // poise break (major: impact frame), full-flash and fire variants, frames off in config.
            case 1130 -> {
                look(player, 0f, 0f);
                HitFeedback.clear();
                onServer(mc, player.getUUID(), (server, sp) -> {
                    sp.teleportTo(0.5, -56.0, 0.5);
                    sp.setYRot(0f);
                    sp.setXRot(0f);
                    FlightGuard.allowTeleport(sp);
                    SwordFormService.data(sp).refill();
                    SwordResources.sendNow(sp);
                    sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), d -> true).forEach(d -> d.discard());
                    SwordDevCommands.spawnDummy(sp.serverLevel(), new Vec3(0.5, -56.0, 2.7), 180f);
                });
            }
            case 1136 -> {
                hitsBefore8 = HitFeedback.hitsReceived;
                framesBefore = ImpactFrame.started;
                maxLag = 0f;
                maxCamera = 0f;
                minSparkScale = 1f;
                tracking = true;
                click(mc.options.keyAttack);
            }
            case 1150 -> {
                check("light hit confirmed by the server (" + (HitFeedback.hitsReceived - hitsBefore8) + ")",
                        HitFeedback.hitsReceived == hitsBefore8 + 1);
                check("light hit froze the sword's attack clock (max lag " + fmt(maxLag) + " ticks)", maxLag > 0.3f);
                check("light hit kicked the camera (" + fmt(maxCamera) + " deg)", maxCamera > 0.2f);
                check("light hit froze the owner's impact spark (timeScale " + fmt(minSparkScale) + ")", minSparkScale < 1f);
                check("light hit plays no impact frame", ImpactFrame.started == framesBefore);
                look(player, 180f, 0f);
            }
            case 1155 -> { hitsBefore8 = HitFeedback.hitsReceived; click(mc.options.keyAttack); }
            case 1185 -> {
                check("a miss sends no hit event", HitFeedback.hitsReceived == hitsBefore8);
                check("a miss plays no impact frame", ImpactFrame.started == framesBefore);
                check("camera springs settled after the miss", CameraEffects.atRest());
                check("hit-stop clocks released", HitStop.active() == 0);
                look(player, 0f, 0f);
                primePoise(mc, player);
                ImpactFrame.debugHold = true; // keep the real frame on screen until the screenshot
            }
            case 1190 -> click(mc.options.keyAttack);
            case 1202 -> {
                ImpactArbiter.Request r = ImpactFrame.current();
                check("poise break upgraded the hit to major and started an impact frame",
                        ImpactFrame.started == framesBefore + 1 && r != null && r.tier() == 3);
                check("impact frame masks the attacker and the dummy", r != null && r.attackerId() == player.getId()
                        && mc.level.getEntity(r.targetId()) instanceof com.intelligentevolution.combat.TrainingDummyEntity);
                check("impact frame honors reduced flashing at peak (" + fmt(ImpactFrame.lastStrength) + ")",
                        Math.abs(ImpactFrame.lastStrength - 0.62f) < 0.01f);
                shot(mc, "p8_1_major_hit_reduced_flashing");
            }
            case 1206 -> {
                ImpactFrame.debugHold = false;
                tracking = false;
            }
            case 1215 -> check("impact frame ended on its own after the hold (active " + ImpactFrame.active() + ")", !ImpactFrame.active());
            case 1220 -> {
                IEClientConfig.REDUCED_FLASHING.set(false);
                HitFeedback.onDebug(new FxDebugPayload(FxDebugPayload.IMPACT, 0, 3));
                ImpactFrame.debugHold = true;
            }
            case 1224 -> shot(mc, "p8_2_monochrome_full_flash");
            case 1226 -> {
                HitFeedback.onDebug(new FxDebugPayload(FxDebugPayload.IMPACT, 1, 3));
                ImpactFrame.debugHold = true;
            }
            case 1230 -> shot(mc, "p8_3_fire_variant");
            case 1232 -> {
                ImpactFrame.reset();
                IEClientConfig.REDUCED_FLASHING.set(true);
                IEClientConfig.IMPACT_FRAMES.set(false);
                framesBefore = ImpactFrame.started;
                hitsBefore8 = HitFeedback.hitsReceived;
                primePoise(mc, player);
            }
            case 1236 -> click(mc.options.keyAttack);
            case 1252 -> {
                check("major hit still confirmed with impact frames off", HitFeedback.hitsReceived == hitsBefore8 + 1);
                check("impact frames off in config: none played", ImpactFrame.started == framesBefore && !ImpactFrame.active());
                IEClientConfig.IMPACT_FRAMES.set(true);
                HitFeedback.clear();
                HitFeedback.onDebug(new FxDebugPayload(FxDebugPayload.CAMERA, 3f, 0f));
            }
            case 1254 -> check("camera impulse command turns the view (yaw " + fmt(CameraEffects.yaw()) + ")", CameraEffects.yaw() > 0.5f);
            case 1290 -> check("camera impulse decays to rest", CameraEffects.atRest());

            // ---------------------------------------------------------------- P9: abilities
            case 1300 -> {
                look(player, 0f, 0f);
                HitFeedback.clear();
                onServer(mc, player.getUUID(), (server, sp) -> {
                    sp.teleportTo(0.5, -56.0, 0.5);
                    sp.setYRot(0f);
                    sp.setXRot(0f);
                    FlightGuard.allowTeleport(sp);
                    com.intelligentevolution.sword.SwordData d = SwordFormService.data(sp);
                    for (var id : com.intelligentevolution.skill.IESkills.PROTOTYPE) d.learn(id);
                    d.equip(0, com.intelligentevolution.skill.IESkills.AIR_SLASH);
                    d.equip(1, com.intelligentevolution.skill.IESkills.FLAME_BLADE);
                    d.equip(2, com.intelligentevolution.skill.IESkills.THUNDER_ACCELERATION);
                    d.clearCooldowns();
                    d.refill();
                    SwordFormService.syncData(sp);
                    SwordResources.sendNow(sp);
                    sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), e -> true).forEach(e -> e.discard());
                    for (double z : new double[]{2.7, 5.5, 8.5, 11.5}) SwordDevCommands.spawnDummy(sp.serverLevel(), new Vec3(0.5, -56.0, z), 180f);
                    hitsBefore = SwordCombat.state(sp).hitsByAny();
                    castsBefore = com.intelligentevolution.skill.AbilityService.state(sp).casts();
                    correctionsBefore = FlightGuard.corrections(sp);
                });
            }
            case 1306 -> {
                usesBefore = com.intelligentevolution.client.ability.AbilityClient.usesSent;
                playsBefore = VfxLibrary.plays(VfxIds.AIR_SLASH);
                click(mc.options.keyHotbarSlots[0]);
            }
            case 1310 -> {
                check("key 1 sends the slot-1 ability", com.intelligentevolution.client.ability.AbilityClient.usesSent == usesBefore + 1);
                check("Air Slash plays its sword motion (" + ClientCombat.local().currentId() + ")",
                        String.valueOf(ClientCombat.local().currentId()).contains("air_slash"));
            }
            case 1315 -> shot(mc, "p9_1_air_slash");
            case 1330 -> {
                check("Air Slash crescent drawn", VfxLibrary.plays(VfxIds.AIR_SLASH) == playsBefore + 1);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    com.intelligentevolution.sword.SwordData d = SwordFormService.data(sp);
                    int hits = SwordCombat.state(sp).hitsByAny() - hitsBefore;
                    check("Air Slash pierced exactly three of four dummies (" + hits + ")", hits == 3);
                    check("Air Slash spent mana (" + fmt(d.mana()) + ")", d.mana() <= d.stats().maxMana() - 19f);
                    check("Air Slash cooldown running", d.isOnCooldown(com.intelligentevolution.skill.IESkills.AIR_SLASH, sp.level().getGameTime()));
                });
                click(mc.options.keyHotbarSlots[0]);
            }
            case 1336 -> onServer(mc, player.getUUID(), (server, sp) -> check("a second Air Slash during the cooldown is refused",
                    com.intelligentevolution.skill.AbilityService.state(sp).casts() == castsBefore + 1));
            case 1340 -> click(mc.options.keyHotbarSlots[1]);
            case 1346 -> {
                check("Flame Blade: the sword burns for every client (synced visuals)",
                        com.intelligentevolution.client.ability.AbilityClient.flameActive(player));
                check("Flame Blade aura on the blade", com.intelligentevolution.client.ability.AbilityClient.auras() == 1);
            }
            case 1348 -> shot(mc, "p9_2_flame_blade");
            case 1350 -> {
                onServer(mc, player.getUUID(), (server, sp) -> hitsBefore = SwordCombat.state(sp).hitsByAny());
                click(mc.options.keyAttack);
            }
            case 1356 -> shot(mc, "p9_3_flame_slash");
            case 1364 -> onServer(mc, player.getUUID(), (server, sp) -> {
                check("burning slash hit the dummy", SwordCombat.state(sp).hitsByAny() > hitsBefore);
                boolean burning = sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), e -> e.distanceToSqr(sp) < 9).stream()
                        .anyMatch(e -> e.getRemainingFireTicks() > 0);
                check("the burning slash set the dummy on fire", burning);
            });
            case 1368 -> {
                playsBefore = VfxLibrary.plays(VfxIds.FLAME_CRESCENT);
                click(mc.options.keyUse);
            }
            case 1381 -> {
                check("heavy attack under Flame Blade releases a flame crescent (" + (VfxLibrary.plays(VfxIds.FLAME_CRESCENT) - playsBefore)
                        + " event)", VfxLibrary.plays(VfxIds.FLAME_CRESCENT) == playsBefore + 1);
                shot(mc, "p9_4_flame_crescent");
            }
            case 1384 -> onServer(mc, player.getUUID(), (server, sp) -> {
                sp.teleportTo(0.5, -56.0, -7.5);
                sp.setYRot(0f);
                sp.setXRot(0f);
                FlightGuard.allowTeleport(sp);
                SwordFormService.data(sp).refill();
                SwordResources.sendNow(sp);
                // Fresh, unburnt dummies early on the dash path, so the follow camera ends up clear of them.
                sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), e -> true).forEach(e -> e.discard());
                for (double z : new double[]{-4.0, -1.0}) SwordDevCommands.spawnDummy(sp.serverLevel(), new Vec3(0.5, -56.0, z), 180f);
                hitsBefore = SwordCombat.state(sp).hitsByAny();
                correctionsBefore = FlightGuard.corrections(sp);
            });
            case 1388 -> {
                look(player, 0f, 0f);
                framesBefore = ImpactFrame.started;
                playsBefore = VfxLibrary.plays(VfxIds.THUNDER_AFTERIMAGE);
                dischargesBefore = VfxLibrary.plays(VfxIds.THUNDER_DISCHARGE);
                chargesBefore = VfxLibrary.plays(VfxIds.THUNDER_CHARGE);
                click(mc.options.keyHotbarSlots[2]);
            }
            case 1393 -> shot(mc, "p9_5_thunder_charge");
            case 1401 -> shot(mc, "p9_6_thunder_dash");
            case 1408 -> shot(mc, "p9_7_thunder_discharge");
            case 1420 -> {
                check("Thunder Acceleration charge arcs drawn", VfxLibrary.plays(VfxIds.THUNDER_CHARGE) == chargesBefore + 1);
                check("dash left afterimages (" + (VfxLibrary.plays(VfxIds.THUNDER_AFTERIMAGE) - playsBefore) + ")",
                        VfxLibrary.plays(VfxIds.THUNDER_AFTERIMAGE) - playsBefore >= 3);
                check("delayed discharge drawn", VfxLibrary.plays(VfxIds.THUNDER_DISCHARGE) == dischargesBefore + 1);
                check("first enemy hit by the dash is major: impact frame", ImpactFrame.started > framesBefore);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    check("dashed about 12 blocks along the aim and stopped (from z -7.5 to " + fmt(sp.getZ()) + ")",
                            sp.getZ() > 1.5 && sp.getZ() < 7.5);
                    check("dash not rubber-banded (" + (FlightGuard.corrections(sp) - correctionsBefore) + ")",
                            FlightGuard.corrections(sp) == correctionsBefore);
                    check("dash and discharge hit the dummies (" + (SwordCombat.state(sp).hitsByAny() - hitsBefore) + ")",
                            SwordCombat.state(sp).hitsByAny() - hitsBefore >= 2);
                    com.intelligentevolution.skill.AbilityService.state(sp); // keep loaded
                });
            }
            case 1430 -> shot(mc, "p9_8_hud_cooldowns");

            // ---------------------------------------------------------------- P10: crystals
            case 1440 -> {
                look(player, 0f, 0f);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    server.setDifficulty(Difficulty.EASY, true); // peaceful removes the husk at once
                    sp.teleportTo(0.5, -59.4, 40.5); // the superflat ground is at -60: hover low over it
                    sp.setYRot(0f);
                    sp.setXRot(0f);
                    FlightGuard.allowTeleport(sp);
                    var level = sp.serverLevel();
                    level.getEntities(IEEntities.MAGIC_CRYSTAL.get(), e -> true).forEach(e -> e.discard());
                    level.getEntities(IEEntities.TRAINING_DUMMY.get(), e -> true).forEach(e -> e.discard());
                    SwordFormService.data(sp).forget(com.intelligentevolution.skill.IESkills.FLAME_BLADE);
                    SwordFormService.data(sp).refill();
                    SwordFormService.syncData(sp);
                    SwordResources.sendNow(sp);
                    net.minecraft.world.entity.monster.Husk z = net.minecraft.world.entity.EntityType.HUSK.create(level); // husks do not burn in daylight
                    z.setNoAi(true);
                    z.moveTo(0.5, -60.0, 42.7, 180f, 0f);
                    z.setHealth(1f);
                    level.addFreshEntity(z);
                });
            }
            case 1446 -> click(mc.options.keyAttack);
            case 1462 -> onServer(mc, player.getUUID(), (server, sp) -> {
                var drops = sp.serverLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(), e -> true);
                check("killing a husk in sword form dropped a claimed crystal (" + drops.size() + ")",
                        drops.size() == 1 && drops.get(0).claimant().map(sp.getUUID()::equals).orElse(false));
                drops.forEach(e -> e.discard());
                var id = com.intelligentevolution.IntelligentEvolution.id("capture_flame");
                var flame = new com.intelligentevolution.crystal.CrystalSource(
                        com.mojang.datafixers.util.Either.right(net.minecraft.resources.ResourceLocation.withDefaultNamespace("blaze")),
                        java.util.Optional.empty(), com.intelligentevolution.crystal.CrystalRarity.UNCOMMON, "fire", 25, java.util.List.of(
                        new com.intelligentevolution.crystal.CrystalSource.Roll(java.util.Optional.of(com.intelligentevolution.skill.IESkills.FLAME_BLADE),
                                java.util.Optional.empty(), 1f, 0f, 40)));
                com.intelligentevolution.crystal.CrystalSources.putForTest(id, flame);
                var level = sp.serverLevel();
                var zombieId = com.intelligentevolution.IntelligentEvolution.id("zombie");
                var chargedId = com.intelligentevolution.IntelligentEvolution.id("charged_creeper");
                com.intelligentevolution.crystal.CrystalService.spawn(level, new Vec3(0.5, -59.6, 43.0), id,
                        net.minecraft.resources.ResourceLocation.withDefaultNamespace("blaze"), flame, 1f, sp.getUUID());
                com.intelligentevolution.crystal.CrystalService.spawn(level, new Vec3(-2.6, -59.6, 44.6), zombieId,
                        net.minecraft.resources.ResourceLocation.withDefaultNamespace("zombie"),
                        com.intelligentevolution.crystal.CrystalSources.get(zombieId), 1f, sp.getUUID());
                com.intelligentevolution.crystal.CrystalService.spawn(level, new Vec3(3.6, -59.6, 44.6), chargedId,
                        net.minecraft.resources.ResourceLocation.withDefaultNamespace("creeper"),
                        com.intelligentevolution.crystal.CrystalSources.get(chargedId), 1f, sp.getUUID());
            });
            case 1480 -> {
                check("every crystal in view has its effect (" + com.intelligentevolution.client.crystal.CrystalClient.effects() + ")",
                        com.intelligentevolution.client.crystal.CrystalClient.effects() == 3);
                check("the nearest crystal shows the strike hint", com.intelligentevolution.client.crystal.CrystalClient.strikeHint());
                shot(mc, "p10_1_crystals_and_prompt");
            }
            case 1486 -> {
                playsBefore = VfxLibrary.plays(VfxIds.CRYSTAL_ABSORBED);
                crystalContactsBefore = VfxLibrary.plays(VfxIds.CRYSTAL_CONTACT);
                look(player, 0, 10);
                click(mc.options.keyUse);
            }
            case 1499 -> {
                check("thrust contacts exactly one crystal", VfxLibrary.plays(VfxIds.CRYSTAL_CONTACT) == crystalContactsBefore + 1);
                onServer(mc, player.getUUID(), (server, sp) -> check("the contacted stone names this Sword as recipient",
                        sp.serverLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(), stone -> stone.absorber() == sp.getId()).size() == 1));
                shot(mc, "crystal_shell_fractures");
            }
            case 1502 -> {
                check("the special crystal interaction still uses the real thrust", IEAttacks.THRUST.equals(ClientCombat.local().currentId()));
                shot(mc, "crystal_shards_separate");
            }
            case 1511 -> shot(mc, "crystal_energy_transfers");
            case 1521 -> shot(mc, "crystal_core_receives_energy");
            case 1530 -> {
                check("absorption finished: core flash played", VfxLibrary.plays(VfxIds.CRYSTAL_ABSORBED) == playsBefore + 1);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    var d = SwordFormService.data(sp);
                    check("the crystal taught Flame Blade", d.knows(com.intelligentevolution.skill.IESkills.FLAME_BLADE));
                    check("the absorbed crystal is gone, the other two remain",
                            sp.serverLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(), e -> true).size() == 2);
                    sp.serverLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(), e -> true).forEach(e -> e.discard());
                });
            }
            case 1540 -> onServer(mc, player.getUUID(), (server, sp) -> {
                server.setDifficulty(Difficulty.PEACEFUL, true);
                SwordFormService.revert(sp);
            });
            case 1565 -> {
                check("client back to human", !SwordFormService.isSword(player));
                check("client hitbox restored to 1.8 (was " + player.getBbHeight() + ")", Math.abs(player.getBbHeight() - 1.8f) < 1e-3);
                check("camera restored to first person", mc.options.getCameraType() == CameraType.FIRST_PERSON);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    check("server removed flight", !sp.mayFly() && !sp.getAbilities().flying);
                    check("vanilla flying speed restored", sp.getAbilities().getFlyingSpeed() == SwordFormRules.VANILLA_FLYING_SPEED);
                    check("slow falling after mid-air revert", sp.hasEffect(MobEffects.SLOW_FALLING));
                });
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            case 1575 -> shot(mc, "p4_6_reverted_front_with_vanilla_hud");
            case 1580 -> mc.options.setCameraType(CameraType.FIRST_PERSON);
            // ---- P12: first-launch photosensitivity notice and settings screen
            case 1600 -> mc.setScreen(com.intelligentevolution.client.PhotosensitivityNotice.create(null));
            case 1606 -> {
                check("photosensitivity notice opens", mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen);
                shot(mc, "p12_1_photosensitivity_notice");
            }
            case 1612 -> {
                if (mc.screen != null) mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check("Escape on the notice continues (no settings screen)", mc.screen == null);
                check("notice remembered as shown", IEClientConfig.PHOTOSENSITIVITY_WARNING_SHOWN.get());
            }
            case 1616 -> mc.setScreen(com.intelligentevolution.client.IEClient.configScreen(
                    net.neoforged.fml.ModList.get().getModContainerById(IntelligentEvolution.MODID).orElseThrow(), null));
            case 1622 -> {
                check("settings screen opens", mc.screen instanceof net.neoforged.neoforge.client.gui.ConfigurationScreen);
                shot(mc, "p12_2_settings");
                mc.setScreen(null);
            }
            // ---- Evolution + skill tree: open the tree, unlock a node, evolve from the Evolution tab, see the new models
            case 1640 -> onServer(mc, player.getUUID(), (server, sp) -> {
                // the capture world is reused: start this scene from fresh sword data so the counts are exact
                SwordFormService.reset(sp);
                SwordFormService.reincarnate(sp);
                var d = SwordFormService.data(sp);
                d.learn(com.intelligentevolution.skill.IESkills.FLAME_BLADE);
                d.gainEvolutionXp(1_000_000, com.intelligentevolution.evolution.IEEvolution.maxLevel(sp.registryAccess(), d.stage()));
                for (String mob : new String[]{"zombie", "skeleton", "spider"}) {
                    d.recordAbsorption(net.minecraft.resources.ResourceLocation.withDefaultNamespace(mob));
                }
                SwordFormService.syncData(sp);
            });
            case 1650 -> {
                check("ready to evolve after reaching the stage I cap",
                        com.intelligentevolution.evolution.IEEvolution.canEvolve(player.registryAccess(), SwordFormService.data(player)));
                check("one growth point per level (" + SwordFormService.data(player).growthPoints() + " at level "
                        + SwordFormService.data(player).level() + ", expected 9 at 10)", SwordFormService.data(player).growthPoints() == 9);
                mc.setScreen(new SwordScreen(SwordScreen.Tab.TREE));
            }
            case 1656 -> {
                check("the Sword screen opens on the skill tree", mc.screen instanceof SwordScreen s && s.tab() == SwordScreen.Tab.TREE);
                shot(mc, "p13_1_skill_tree");
                if (mc.screen instanceof SwordScreen s) s.debugHover(IntelligentEvolution.id("flame_blade"));
            }
            case 1660 -> shot(mc, "p13_2_skill_tooltip");
            case 1662 -> {
                if (mc.screen instanceof SwordScreen s) {
                    s.debugHover(IntelligentEvolution.id("fire_attunement"));
                    check("an available passive can be requested", s.requestUnlock(IntelligentEvolution.id("fire_attunement")));
                }
            }
            case 1672 -> {
                check("the server unlocked Fire Attunement and spent the point (" + SwordFormService.data(player).growthPoints() + " left)",
                        SwordFormService.data(player).hasNode(IntelligentEvolution.id("fire_attunement"))
                                && SwordFormService.data(player).growthPoints() == 8);
                shot(mc, "p13_3_unlocked_tooltip");
                if (mc.screen instanceof SwordScreen s) {
                    s.debugHover(null);
                    s.setSearch("fire");
                }
            }
            case 1676 -> shot(mc, "p13_4_search_fire");
            case 1678 -> {
                if (mc.screen instanceof SwordScreen s) {
                    s.setSearch("");
                    s.setTab(SwordScreen.Tab.EVOLUTION);
                }
            }
            case 1684 -> shot(mc, "p13_5_evolution_tab");
            case 1686 -> {
                if (mc.screen instanceof SwordScreen s) s.togglePreview();
            }
            case 1692 -> shot(mc, "p13_6_preview_stage2");
            case 1694 -> {
                evolutionPlays = VfxLibrary.plays(VfxIds.EVOLUTION);
                if (mc.screen instanceof SwordScreen s) {
                    s.togglePreview();
                    check("the Evolve button is enabled and pressed", s.pressEvolve());
                }
            }
            case 1704 -> {
                check("the sword evolved to stage II (data)", SwordFormService.data(player).stage() == 2);
                check("the public form shows stage II", SwordFormService.form(player).stage() == 2);
                check("the evolution burst played", VfxLibrary.plays(VfxIds.EVOLUTION) == evolutionPlays + 1);
                check("evolving granted 2 growth points (" + SwordFormService.data(player).growthPoints() + ", expected 10)",
                        SwordFormService.data(player).growthPoints() == 10);
                shot(mc, "p13_7_evolved_tab");
                mc.setScreen(null);
            }
            case 1712 -> {
                check("closing the screen marked active nodes seen",
                        SwordFormService.data(player).hasSeen(IntelligentEvolution.id("mana_infused")));
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            case 1730 -> shot(mc, "p13_8_stage2_world");
            case 1734 -> onServer(mc, player.getUUID(), (server, sp) ->
                    check("forced evolution to stage III", com.intelligentevolution.evolution.EvolutionService.evolve(sp, true)));
            case 1740 -> shot(mc, "p13_9_evolution_burst");
            case 1810 -> {
                check("the public form shows stage III", SwordFormService.form(player).stage() == 3);
                shot(mc, "p13_10_stage3_world");
                mc.setScreen(new SwordScreen(SwordScreen.Tab.EVOLUTION));
            }
            case 1818 -> shot(mc, "p13_11_stage3_tab");
            case 1822 -> {
                mc.setScreen(null);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                // leave the reused world with a fresh stage I sword so the next run's earlier scenes look as before
                onServer(mc, player.getUUID(), (server, sp) -> SwordFormService.reset(sp));
            }
            case 1840 -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                onServer(mc, player.getUUID(), (server, sp) -> {
                    com.intelligentevolution.resonance.ResonanceService.setWielder(sp, true);
                    sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
                });
            }
            case 1852 -> {
                resonanceStepBefore = VfxLibrary.plays(VfxIds.RESONANCE_STEP);
                sendResonanceInput(com.intelligentevolution.resonance.ResonanceInput.Action.STEP);
            }
            case 1856 -> shot(mc, "resonance_phantom_step");
            case 1867 -> {
                check("Phantom Step sends a server-confirmed VFX cue",
                        VfxLibrary.plays(VfxIds.RESONANCE_STEP) == resonanceStepBefore + 1);
                resonanceRushBefore = VfxLibrary.plays(VfxIds.RESONANCE_RUSH);
                sendResonanceInput(com.intelligentevolution.resonance.ResonanceInput.Action.RUSH);
            }
            case 1876 -> shot(mc, "resonance_blade_rush");
            case 1890 -> {
                check("Blade Rush sends a server-confirmed VFX cue",
                        VfxLibrary.plays(VfxIds.RESONANCE_RUSH) == resonanceRushBefore + 1);
                var heading = Vec3.directionFromRotation(0, player.getYRot());
                VfxLibrary.play(VfxIds.RESONANCE_OVERDRIVE, new VfxLibrary.Params(
                        player.position(), heading, 1, 0x66D5FF, player.getId(), 42));
                com.intelligentevolution.client.ResonanceClient.play(player, IntelligentEvolution.id("resonance_overdrive"));
            }
            case 1895 -> shot(mc, "resonance_overdrive_preview");
            case 1920 -> {
                onServer(mc, player.getUUID(), (server, sp) ->
                        com.intelligentevolution.resonance.ResonanceService.setWielder(sp, false));
            }
            default -> {
                if (tick > 200 && tick < 230) turn(player, 4f);
            }
        }
    }

    private static volatile int correctionsBefore, hitsBefore;
    private static int hitsBefore8, framesBefore;
    private static volatile int castsBefore;
    private static int usesBefore, playsBefore, dischargesBefore, chargesBefore;
    private static int resonanceStepBefore, resonanceRushBefore, crystalContactsBefore;
    private static float maxLag, maxCamera, minSparkScale = 1f;
    private static boolean tracking;

    private static void sendResonanceInput(com.intelligentevolution.resonance.ResonanceInput.Action action) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.intelligentevolution.resonance.ResonanceInput(action.ordinal(), 0, 1, 0));
    }

    /** Leaves the dummy one point of poise, so the next slash breaks it (a major hit). */
    private static void primePoise(Minecraft mc, LocalPlayer player) {
        onServer(mc, player.getUUID(), (server, sp) -> sp.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), d -> true)
                .forEach(d -> com.intelligentevolution.combat.Poise.damage(d, com.intelligentevolution.combat.Poise.current(d) - 1f,
                        new Vec3(0, 0, 1))));
    }
    private static int groundY, trailsBefore, sparksBefore;

    private static void vfx(net.minecraft.resources.ResourceLocation id, double x, double y, double z) {
        VfxLibrary.play(id, new VfxLibrary.Params(new Vec3(x, y, z), new Vec3(0, 0, 1), 1f, -1, -1, (int) (x * 31 + z * 17 + y)));
    }

    /** Same three effects at the current quality. */
    private static void qualityScene(IEClientConfig.ParticleQuality quality) {
        VfxQuality.override = quality;
        vfx(VfxIds.CRESCENT_SLASH, 0.5, -55.8, 1.5);
        vfx(VfxIds.FLAME_BURST, -2.0, groundY, 7);
        vfx(VfxIds.PRESSURE_RING, 1.5, groundY, 8);
    }

    private static void fillBox(ServerPlayer sp, int x0, int x1, int z0, int z1, int y0, int y1, net.minecraft.world.level.block.state.BlockState state) {
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++)
                for (int y = y0; y <= y1; y++)
                    sp.serverLevel().setBlockAndUpdate(new net.minecraft.core.BlockPos(x, y, z), state);
    }

    /** Simulates one press of a key mapping (consumed by the next tick's input handling). */
    private static void click(KeyMapping key) {
        KeyMapping.click(key.getKey());
    }

    private static void setGuiScale(Minecraft mc, int scale) {
        mc.options.guiScale().set(scale);
        mc.resizeDisplay();
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.3f", v);
    }

    /** Turns smoothly over the coming tick (keeps yRotO), so the renderer sees a real yaw rate. */
    private static void turn(LocalPlayer player, float degrees) {
        float from = player.getYRot();
        player.yRotO = from;
        player.setYRot(from + degrees);
        player.setYHeadRot(from + degrees);
        player.yBodyRot = from + degrees;
    }

    static void look(LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.yRotO = yaw;
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
        player.yBodyRot = yaw;
    }

    interface ServerAction { void run(MinecraftServer server, ServerPlayer player); }

    static void onServer(Minecraft mc, UUID id, ServerAction action) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) { results.add("FAIL no integrated server"); return; }
        server.execute(() -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(id);
            if (sp == null) { results.add("FAIL server player missing"); return; }
            action.run(server, sp);
        });
    }

    static synchronized void check(String what, boolean ok) {
        results.add((ok ? "PASS " : "FAIL ") + what);
    }

    static synchronized void note(String what) {
        results.add("INFO " + what);
    }

    static void shot(Minecraft mc, String name) {
        if (mc.player != null) {
            ClientCombat.AttackView v = ClientCombat.view(mc.player, 1f);
            results.add("INFO " + name + " camera " + mc.gameRenderer.getMainCamera().getPosition() + " player " + mc.player.position()
                    + (v == null ? "" : " attack " + v.id() + " t=" + v.t() + " hitbox " + com.intelligentevolution.combat.BladePose.of(v.def(), v.t(), v.yaw(), v.pitch()).hitbox(mc.player.position()).centre()));
        }
        Consumer<net.minecraft.network.chat.Component> log = msg -> IntelligentEvolution.LOGGER.info("AutoCapture: {}", msg.getString());
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), log);
        results.add("SHOT screenshots/" + name + ".png");
    }

    static void writeResults(Minecraft mc) {
        Path out = mc.gameDirectory.toPath().resolve("autocapture/results.txt");
        try {
            Files.createDirectories(out.getParent());
            synchronized (AutoCapture.class) {
                Files.write(out, results);
            }
            IntelligentEvolution.LOGGER.info("AutoCapture finished, results in {}", out.toAbsolutePath());
        } catch (IOException e) {
            IntelligentEvolution.LOGGER.error("AutoCapture could not write results", e);
        }
    }

    static void finish(Minecraft mc) {
        writeResults(mc);
        mc.stop();
    }

    private AutoCapture() {}
}
