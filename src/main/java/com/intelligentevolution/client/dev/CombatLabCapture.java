package com.intelligentevolution.client.dev;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.ResonanceClient;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.combat.CombatDebugRenderer;
import com.intelligentevolution.client.crystal.CrystalClient;
import com.intelligentevolution.client.flight.FlightController;
import com.intelligentevolution.client.fx.HitFeedback;
import com.intelligentevolution.client.fx.ImpactFrame;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.client.screen.SwordScreen;
import com.intelligentevolution.client.vfx.VfxLibrary;
import com.intelligentevolution.client.vfx.VfxManager;
import com.intelligentevolution.client.vfx.VfxQuality;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.command.LabSnapshot;
import com.intelligentevolution.config.IEClientConfig.ParticleQuality;
import com.intelligentevolution.crystal.CrystalRarity;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.crystal.CrystalSource;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.intelligentevolution.evolution.TreeDiagnostics;
import com.intelligentevolution.network.UseAbilityPayload;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.resonance.ResonanceInput;
import com.intelligentevolution.resonance.HeldBladeMotion;
import com.intelligentevolution.resonance.ResonanceService;
import com.intelligentevolution.resonance.SoloPartner;
import com.intelligentevolution.skill.ComboService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import com.intelligentevolution.vfx.ImpactLibrary;
import com.intelligentevolution.vfx.VfxIds;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Reproducible client capture with a private flat world and the actual server combat entry points. */
final class CombatLabCapture {
    static final boolean ENABLED = Boolean.getBoolean("intelligent_evolution.combatLabCapture");
    private static final Vec3 MARK = new Vec3(20.5, 65.12, 20.5);
    private static final int[] CRYSTAL_COUNTS = {0, 1, 10, 25, 50};
    private static final int BENCH_START = 36, BENCH_LENGTH = 72;
    private static final int BENCH_END = BENCH_START + 10 * BENCH_LENGTH;
    private static final int SOLOS_START = BENCH_END + 315, SOLO_LENGTH = 42;
    private static int heldStart;
    private static final int HELD_LENGTH = 46;
    private static final CameraType[] CAMERA = {CameraType.THIRD_PERSON_BACK, CameraType.THIRD_PERSON_FRONT};
    private static final int[][] CUT_INPUTS = {{0, 0}, {0, 0}, {-1, 0}, {1, 0}, {0, 1}};
    private static final String[] HELD_NAMES = {"horizontal_right", "horizontal_left", "overhead", "rising", "thrust"};
    private static final HeldBladeMotion[] HELD_MOTIONS = {HeldBladeMotion.RIGHT, HeldBladeMotion.LEFT,
            HeldBladeMotion.OVERHEAD, HeldBladeMotion.RISING, HeldBladeMotion.THRUST};
    private static final List<ResourceLocation> MOTIONS = List.of(IEAttacks.SLASH_RIGHT, IEAttacks.SLASH_LEFT,
            IEAttacks.SLASH_OVERHEAD, IEAttacks.RISING, IEAttacks.THRUST, IEAttacks.SPIN, IEAttacks.LUNGE,
            IntelligentEvolution.id("air_slash_horizontal"), IntelligentEvolution.id("air_slash_diagonal"),
            IntelligentEvolution.id("thunder_acceleration"), ComboService.TEMPEST_MOTION, ComboService.SEVERANCE_MOTION,
            ComboService.PLASMA_MOTION);
    private static final List<MagicCrystalEntity> STONES = new ArrayList<>();
    private static final List<String> PERF = new ArrayList<>();
    private static final ConcurrentLinkedQueue<Double> CLIENT_MS = new ConcurrentLinkedQueue<>();
    private static final ConcurrentLinkedQueue<Double> SERVER_MS = new ConcurrentLinkedQueue<>();
    private static volatile boolean sampling;
    private static volatile int stoneCount;
    private static long lastFrame, tickBegan;
    private static double spawnMs;
    private static float landingStart;
    private static int vfxBefore;
    private static volatile boolean heldReady;
    private static long heldSceneStart, heldCutStart;
    private static boolean heldShot;
    private static int oldHeldDraws;
    private static int frameVariant = -1;

    static void register(IEventBus events) {
        HeldBladeProbe.register(events);
        events.addListener((RenderLevelStageEvent e) -> {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !sampling) return;
            long now = System.nanoTime();
            if (lastFrame != 0 && CLIENT_MS.size() < 600) CLIENT_MS.add((now - lastFrame) / 1e6);
            lastFrame = now;
        });
        events.addListener((LevelTickEvent.Pre e) -> {
            if (sampling && e.getLevel() instanceof ServerLevel level && level.dimension() == net.minecraft.world.level.Level.OVERWORLD)
                tickBegan = System.nanoTime();
        });
        events.addListener((LevelTickEvent.Post e) -> {
            if (sampling && tickBegan != 0 && e.getLevel() instanceof ServerLevel level
                    && level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
                SERVER_MS.add((System.nanoTime() - tickBegan) / 1e6);
                tickBegan = 0;
            }
        });
    }

    static void run(Minecraft mc, LocalPlayer local, int tick) {
        if (tick == 6) setup(mc, local);
        if (tick >= BENCH_START && tick < BENCH_END) {
            benchmark(mc, local, (tick - BENCH_START) / BENCH_LENGTH, (tick - BENCH_START) % BENCH_LENGTH);
            return;
        }
        if (tick >= BENCH_END && tick < SOLOS_START) {
            systems(mc, local, tick - BENCH_END);
            return;
        }
        heldStart = SOLOS_START + 6 * MOTIONS.size() * SOLO_LENGTH;
        if (tick >= SOLOS_START && tick < heldStart) {
            soloMotion(mc, local, tick - SOLOS_START);
            return;
        }
        int showcaseStart = heldStart + 66 + 30 * HELD_LENGTH;
        if (tick >= heldStart && tick < showcaseStart) {
            heldMotion(mc, local, tick - heldStart);
            return;
        }
        if (tick >= showcaseStart) impacts(mc, local, tick - showcaseStart);
    }

    private static void setup(Minecraft mc, LocalPlayer local) {
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.framerateLimit().set(120);
        mc.options.enableVsync().set(false);
        mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        AutoCapture.look(local, 0, 12);
        AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
            player.setGameMode(GameType.CREATIVE);
            SwordFormService.reincarnate(player);
            SwordFormService.data(player).refill();
            SwordResources.sendNow(player);
            server.setDifficulty(Difficulty.PEACEFUL, true);
            clearTargets(player.serverLevel());
            for (int x = 1; x <= 40; x++) for (int z = 5; z <= 47; z++) {
                var block = (x + z) % 7 == 0 ? Blocks.POLISHED_ANDESITE : Blocks.DEEPSLATE_TILES;
                player.serverLevel().setBlock(new BlockPos(x, 64, z), block.defaultBlockState(), 3);
            }
            move(player, MARK);
        });
        PERF.add("quality,crystals,client_samples,client_p50_ms,client_p95_ms,server_samples,server_p50_ms,server_p95_ms,spawn_ms,visible_shells,vfx_quads");
    }

    private static void benchmark(Minecraft mc, LocalPlayer local, int scene, int age) {
        int count = CRYSTAL_COUNTS[scene % CRYSTAL_COUNTS.length];
        ParticleQuality quality = scene < 5 ? ParticleQuality.LOW : ParticleQuality.HIGH;
        String label = quality.name().toLowerCase(Locale.ROOT) + "_" + count;
        if (age == 0) {
            VfxQuality.override = quality;
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                clearCrystals();
                long begin = System.nanoTime();
                for (int i = 0; i < count; i++) {
                    Vec3 pos = MARK.add((i % 8 - 3.5) * 0.79, 0.18 + i / 8 * 0.04, 2.4 + i / 8 * 1.06);
                    STONES.add(crystal(player, pos, i % 9 == 0 ? CrystalRarity.RARE
                            : i % 3 == 0 ? CrystalRarity.UNCOMMON : CrystalRarity.COMMON));
                }
                stoneCount = STONES.size();
                spawnMs = (System.nanoTime() - begin) / 1e6;
            });
        }
        if (age == 24) {
            CLIENT_MS.clear();
            SERVER_MS.clear();
            lastFrame = 0;
            sampling = true;
        }
        if (age == 60) {
            sampling = false;
            var client = CLIENT_MS.stream().sorted().toList();
            var server = SERVER_MS.stream().sorted().toList();
            PERF.add(String.format(Locale.ROOT, "%s,%d,%d,%.3f,%.3f,%d,%.3f,%.3f,%.3f,%d,%d",
                    quality, count, client.size(), percentile(client, .50), percentile(client, .95),
                    server.size(), percentile(server, .50), percentile(server, .95), spawnMs, CrystalClient.effects(), VfxManager.lastQuads));
            AutoCapture.check("bench " + label + " spawned " + count + ", sampled frames and level ticks",
                    stoneCount == count && client.size() > 5 && server.size() > 10);
            local.displayClientMessage(Component.literal(quality + "   " + count + " crystals"), true);
        }
        if (age == 64) AutoCapture.shot(mc, "crystal_bench_" + label);
    }

    private static void systems(Minecraft mc, LocalPlayer local, int age) {
        if (age == 0) {
            try {
                Files.createDirectories(mc.gameDirectory.toPath().resolve("autocapture"));
                Files.write(mc.gameDirectory.toPath().resolve("autocapture/crystal-benchmark.csv"), PERF);
            } catch (IOException e) {
                AutoCapture.check("write the crystal benchmark " + e.getMessage(), false);
            }
            VfxQuality.override = ParticleQuality.HIGH;
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                clearCrystals();
                player.setGameMode(GameType.SURVIVAL);
                move(player, MARK.add(0, 4.2, 0));
                SwordFormService.data(player).setTelekinesis(0.42f);
                SwordResources.sendNow(player);
            });
        }
        if (age == 11) landingStart = (float) local.getY();
        if (age == 22) {
            AutoCapture.check("limited flight shows the depleted state", FlightController.exhausted());
            AutoCapture.shot(mc, "flight_depleted_glide");
        }
        if (age == 86) {
            AutoCapture.check("depleted Sword settled over the floor and recharged", local.getY() < landingStart - 2
                    && local.getY() < MARK.y + .3 && !FlightController.exhausted()
                    && SwordFormService.data(local).telekinesis() >= 15);
            AutoCapture.shot(mc, "flight_support_recharge");
        }
        for (int recipe = 0; recipe < 3; recipe++) {
            int begin = 100 + recipe * 62;
            ResourceLocation[] slots = switch (recipe) {
                case 0 -> new ResourceLocation[]{IESkills.AIR_SLASH, IESkills.FLAME_BLADE};
                case 1 -> new ResourceLocation[]{IESkills.AIR_SLASH, IESkills.THUNDER_ACCELERATION};
                default -> new ResourceLocation[]{IESkills.FLAME_BLADE, IESkills.THUNDER_ACCELERATION};
            };
            ResourceLocation effect = switch (recipe) {
                case 0 -> VfxIds.INFERNAL_TEMPEST;
                case 1 -> VfxIds.THUNDER_SEVERANCE;
                default -> VfxIds.PLASMA_EDGE;
            };
            if (age == begin) {
                vfxBefore = VfxLibrary.plays(effect);
                AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                    player.setGameMode(GameType.CREATIVE);
                    move(player, MARK);
                    player.setYRot(0);
                    var data = SwordFormService.data(player);
                    data.clearCooldowns();
                    data.refill();
                    data.learn(slots[0], false);
                    data.learn(slots[1], false);
                    data.equip(0, slots[0]);
                    data.equip(1, slots[1]);
                    SwordFormService.syncData(player);
                    if (effect.equals(VfxIds.PLASMA_EDGE)) spawnTarget(player, MARK.add(0.38, -0.07, 1.45));
                });
            }
            if (age == begin + 6) PacketDistributor.sendToServer(new UseAbilityPayload(0, 0, 0, true));
            if (age == begin + 9) AutoCapture.shot(mc, "combo_ready_" + effect.getPath());
            if (age == begin + 11) PacketDistributor.sendToServer(new UseAbilityPayload(1, 0, 0, true));
            if (age == begin + (recipe == 0 ? 26 : recipe == 1 ? 21 : 18))
                AutoCapture.shot(mc, "combo_cast_" + effect.getPath());
            if (recipe == 2 && age == begin + 30) {
                frameVariant = VfxLibrary.plays(VfxIds.PLASMA_DISCHARGE);
                AutoCapture.onServer(mc, local.getUUID(), (server, player) ->
                        SwordCombat.onInput(player, com.intelligentevolution.combat.AttackKind.LIGHT, 0f, 0f));
            }
            if (recipe == 2 && age == begin + 42) AutoCapture.shot(mc, "combo_contact_plasma_discharge");
            if (age == begin + 51) {
                AutoCapture.check(effect + " reached clients through two real ability input packets", VfxLibrary.plays(effect) > vfxBefore);
                if (recipe == 2) AutoCapture.check("Plasma discharged on blade contact", VfxLibrary.plays(VfxIds.PLASMA_DISCHARGE) > frameVariant);
            }
        }
        if (age == 290) {
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                TreeDiagnostics.unlockAll(player);
                TreeDiagnostics.setStage(player, 1);
            });
            command(mc, "ie debug skilltree overlay true");
        }
        if (age == 296) {
            SwordScreen tree = new SwordScreen(SwordScreen.Tab.TREE);
            mc.setScreen(tree);
            tree.debugHover(IntelligentEvolution.id("mana_infused"));
        }
        if (age == 306) {
            AutoCapture.shot(mc, "skill_tree_debug_overlay");
            mc.setScreen(null);
        }
    }

    private static void soloMotion(Minecraft mc, LocalPlayer local, int tick) {
        int index = tick / SOLO_LENGTH, age = tick % SOLO_LENGTH;
        int stage = index / (MOTIONS.size() * 2) + 1, angle = index % 2;
        ResourceLocation motion = MOTIONS.get(index / 2 % MOTIONS.size());
        var attack = IEAttacks.get(local.registryAccess(), motion);
        if (age == 0) {
            CombatDebugRenderer.enabled = true;
            mc.options.setCameraType(CAMERA[angle]);
            AutoCapture.look(local, angle == 0 ? 39f : -28f, 17f);
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                if (index == 0) clearTargets(player.serverLevel());
                TreeDiagnostics.setStage(player, stage);
                move(player, MARK.add(0, 0.42, 0));
            });
        }
        if (age == 6) AutoCapture.onServer(mc, local.getUUID(), (server, player) -> SwordCombat.startPreview(player, motion, false, 0, 0));
        if (attack == null) return;
        int contact = 7 + attack.phases().hitStart();
        String name = "stage_" + stage + "_solo_" + motion.getPath() + "_" + angle;
        if (age >= contact - 1 && age <= contact + 3 && (age == contact + 1 || index % 6 == 0)) {
            AutoCapture.shot(mc, name + "_frame_" + (age - contact + 1));
            var view = ClientCombat.view(local, 0);
            if (age == contact + 1)
                AutoCapture.check(name + " synced stage and motion", view != null && motion.equals(view.id())
                        && SwordFormService.form(local).stage() == stage);
        }
    }

    private static void heldMotion(Minecraft mc, LocalPlayer local, int tick) {
        if (tick == 0) {
            CombatDebugRenderer.enabled = false;
            oldHeldDraws = HeldSwordLayer.worldDraws;
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                move(player, MARK);
                AutoCapture.check("solo partner spawned through the real lab", SoloPartner.spawn(player, true));
            });
        }
        if (tick == 8) command(mc, "ie debug partner hold");
        if (tick == 18) {
            AutoCapture.shot(mc, "solo_lab_held_partner");
            AutoCapture.check("simulated Sword draws in the Wielder's hand", HeldSwordLayer.worldDraws > oldHeldDraws);
            command(mc, "ie debug skilltree unlock_all");
        }
        if (tick == 22) command(mc, "ie debug partner switch");
        if (tick == 36) {
            AutoCapture.shot(mc, "solo_lab_control_switched");
            AutoCapture.check("switch returns the Sword's actual skills", SwordFormService.isSword(local)
                    && SwordFormService.data(local).knows(IESkills.AIR_SLASH));
            command(mc, "ie debug partner switch");
        }
        if (tick == 49) command(mc, "ie debug resonance overdrive");
        if (tick == 54) AutoCapture.shot(mc, "solo_lab_resonance_overdrive");
        if (tick == 63) {
            heldReady = HeldSwordLayer.heldSword(local) != null;
            AutoCapture.check("held training bond survives both role switches", heldReady);
        }
        if (tick < 66 || !heldReady) return;
        int index = (tick - 66) / HELD_LENGTH, age = (tick - 66) % HELD_LENGTH;
        int stage = index / 10 + 1, kind = index / 2 % 5, angle = index % 2;
        int[] input = CUT_INPUTS[kind];
        if (age == 0) {
            ImpactFrame.reset();
            CombatDebugRenderer.enabled = true;
            mc.options.setCameraType(CAMERA[angle]);
            AutoCapture.look(local, angle == 0 ? 26f : -28f, 10f);
            HeldBladeProbe.watch(local);
            heldSceneStart = local.level().getGameTime();
            heldCutStart = heldSceneStart;
            heldShot = false;
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                ServerPlayer sword = SoloPartner.partner(player);
                if (sword != null) TreeDiagnostics.setStage(sword, stage);
            });
        }
        String name = "stage_" + stage + "_held_" + HELD_NAMES[kind] + "_" + angle;
        if (age == 5) {
            PacketDistributor.sendToServer(new ResonanceInput(ResonanceInput.Action.CUT.ordinal(), 0, input[0], input[1]));
        }
        if (kind == 1 && age == 20) {
            var primer = HeldBladeProbe.contact(HeldBladeMotion.RIGHT, stage, heldSceneStart);
            AutoCapture.check(name + " confirmed the priming right cut", primer != null && primer.aligned());
            heldCutStart = local.level().getGameTime() - 1;
            PacketDistributor.sendToServer(new ResonanceInput(ResonanceInput.Action.CUT.ordinal(), 0, 0, 0));
        }
        var sample = HeldBladeProbe.contact(HELD_MOTIONS[kind], stage, heldCutStart);
        if (!heldShot && sample != null && sample.frames >= 2) {
            AutoCapture.shot(mc, name + "_contact");
            heldShot = true;
        }
        if (age == HELD_LENGTH - 1) {
            AutoCapture.check(name + " matches the confirmed " + HELD_MOTIONS[kind] + " contact pose ("
                    + (sample == null ? "no matching rendered contact" : sample.report()) + ")",
                    heldShot && sample != null && sample.aligned());
        }
    }

    private static void impacts(Minecraft mc, LocalPlayer local, int age) {
        if (age == 0) {
            HeldBladeProbe.watch(null);
            CombatDebugRenderer.enabled = false;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            AutoCapture.look(local, 0f, 10f);
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                LabSnapshot.close(player);
                move(player, MARK);
                spawnTarget(player, MARK.add(0.25, 0, 2.35));
            });
        }
        int i = age / 22;
        if (i > ImpactLibrary.OVERDRIVE) {
            ImpactFrame.reset();
            AutoCapture.finish(mc);
            return;
        }
        ResourceLocation style = ImpactLibrary.preset(i);
        if (age % 22 == 8) {
            AutoCapture.check("loaded impact " + style, HitFeedback.previewImpact(style, SwordCombat.TIER_HEAVY));
            ImpactFrame.debugHold = true;
        }
        if (age % 22 == 13) {
            AutoCapture.check("Veil rendered impact " + style, ImpactFrame.current() != null
                    && style.equals(ImpactFrame.current().style()) && ImpactFrame.renderedFrames() > 0 && ImpactFrame.lastStrength > 0);
            AutoCapture.shot(mc, "impact_" + style.getPath());
            ImpactFrame.reset();
        }
    }

    private static void command(Minecraft mc, String command) {
        if (mc.getConnection() != null) mc.getConnection().sendCommand(command);
    }

    private static void move(ServerPlayer player, Vec3 pos) {
        FlightGuard.allowTeleport(player);
        player.connection.teleport(pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static MagicCrystalEntity crystal(ServerPlayer owner, Vec3 pos, CrystalRarity rarity) {
        var type = ResourceLocation.withDefaultNamespace("blaze");
        var source = new CrystalSource(Either.right(type), Optional.empty(), rarity,
                rarity == CrystalRarity.RARE ? "lightning" : rarity == CrystalRarity.COMMON ? "wind" : "fire", 12, List.of());
        return CrystalService.spawn(owner.serverLevel(), pos, IntelligentEvolution.id("lab_visual_crystal"), type,
                source, 1f, owner.getUUID());
    }

    private static void clearCrystals() {
        for (MagicCrystalEntity stone : STONES) stone.discard();
        STONES.clear();
    }

    private static void spawnTarget(ServerPlayer owner, Vec3 pos) {
        var target = IEEntities.TRAINING_DUMMY.get().create(owner.serverLevel());
        if (target == null) return;
        target.setPos(pos);
        target.setNoGravity(true);
        owner.serverLevel().addFreshEntity(target);
    }

    private static void clearTargets(ServerLevel level) {
        var arena = net.minecraft.world.phys.AABB.ofSize(MARK, 40, 16, 55);
        level.getEntities(IEEntities.TRAINING_DUMMY.get(), e -> arena.contains(e.position())).forEach(e -> e.discard());
    }

    private static double percentile(List<Double> samples, double quantile) {
        if (samples.isEmpty()) return 0;
        return samples.get((int) Math.min(samples.size() - 1, Math.ceil(samples.size() * quantile) - 1));
    }

    private CombatLabCapture() {}
}
