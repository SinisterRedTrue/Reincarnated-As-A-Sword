package com.intelligentevolution.client.dev;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.SwordFormClient;
import com.intelligentevolution.client.combat.CombatDebugRenderer;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.TrainingDummyEntity;
import com.intelligentevolution.evolution.TreeDiagnostics;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.resonance.HeldBladeMotion;
import com.intelligentevolution.resonance.ResonanceInput;
import com.intelligentevolution.resonance.ResonanceService;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.net.InetAddress;

/** Two actual Minecraft clients verify the same held Stage II cut over a local TCP connection. */
final class HeldBladeNetworkCapture {
    private static final String ROLE = System.getProperty("intelligent_evolution.heldBladeNetworkCapture", "");
    static final boolean WIELDER = ROLE.equals("wielder");
    private static final boolean SWORD = ROLE.equals("sword");
    private static final String OBSERVER = "BladeObserver";
    private static final Vec3 MARK = new Vec3(12.5, 65, 12.5);
    private static final int STAGE = 2;
    private static volatile boolean paired;
    private static int pairedAge, viewerTicks, firstPersonDrawsBefore;
    private static long earliestCut;
    private static boolean verified;
    private static AbstractClientPlayer watched;
    private static HeldBladeProbe.Samples leftContact;
    private static TrainingDummyEntity contactTarget, farTarget;

    static void register(IEventBus bus) {
        if (!WIELDER && !SWORD) return;
        HeldBladeProbe.register(bus);
        if (SWORD) bus.addListener(HeldBladeNetworkCapture::onSwordTick);
    }

    static void wielder(Minecraft mc, LocalPlayer local, int tick) {
        if (tick == 6) {
            mc.getTutorial().setStep(TutorialSteps.NONE);
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                try {
                    server.setUsesAuthentication(false);
                    server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"), 25872);
                    IntelligentEvolution.LOGGER.info("Held blade loopback ready on 127.0.0.1");
                } catch (IOException e) {
                    AutoCapture.check("loopback server opened (" + e.getMessage() + ")", false);
                    mc.execute(() -> AutoCapture.finish(mc));
                }
            });
        }
        if (!paired) {
            if (tick % 8 == 0) AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                ServerPlayer observer = server.getPlayerList().getPlayerByName(OBSERVER);
                if (observer != null) prepare(player, observer);
            });
            if (tick == 1540) {
                AutoCapture.check("second Minecraft client joined over loopback", false);
                AutoCapture.finish(mc);
            }
            return;
        }

        pairedAge++;
        if (pairedAge == 5) send(ResonanceInput.Action.GRIP);
        if (pairedAge == 18) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            AutoCapture.look(local, 10f, 4f);
            CombatDebugRenderer.enabled = true;
            HeldBladeProbe.watch(local);
            earliestCut = local.level().getGameTime();
            AutoCapture.check("Wielder client sees the mounted Stage II Sword", mounted(local));
        }
        if (pairedAge == 26) send(ResonanceInput.Action.CUT);
        if (pairedAge == 39) AutoCapture.onServer(mc, local.getUUID(), (server, player) -> placeTargets(player));
        if (pairedAge == 42) {
            var right = HeldBladeProbe.contact(HeldBladeMotion.RIGHT, STAGE, earliestCut);
            AutoCapture.check("the server confirmed a Stage II right cut before the left cut", right != null && right.aligned());
            send(ResonanceInput.Action.CUT);
        }
        if (pairedAge < 78) capture(mc, "wielder_stage_ii_left_contact");
        if (pairedAge == 61) {
            report("Wielder front view");
            AutoCapture.onServer(mc, local.getUUID(), (server, player) -> {
                AutoCapture.check("the server confirmed damage on the Stage II left cut's contact target",
                        contactTarget != null && contactTarget.lastDamage() > 0);
                AutoCapture.check("the server left the nearby target outside the swept blade untouched",
                        farTarget != null && farTarget.lastDamage() == 0f);
            });
        }
        if (pairedAge == 78) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            CombatDebugRenderer.enabled = false;
            HeldBladeProbe.watch(local);
            earliestCut = local.level().getGameTime();
            leftContact = null;
            firstPersonDrawsBefore = HeldSwordLayer.firstPersonDraws;
        }
        if (pairedAge == 83) send(ResonanceInput.Action.CUT);
        if (pairedAge == 99) send(ResonanceInput.Action.CUT);
        if (pairedAge >= 78) capture(mc, "wielder_stage_ii_left_first_person");
        if (pairedAge == 117) {
            AutoCapture.check("PAL rendered the held Sword in the Wielder's first-person pass",
                    HeldSwordLayer.firstPersonDraws > firstPersonDrawsBefore);
            report("Wielder first-person view");
        }
        if (pairedAge == 142) AutoCapture.finish(mc);
    }

    private static void prepare(ServerPlayer wielder, ServerPlayer observer) {
        if (paired) return;
        for (int x = 1; x <= 25; x++) for (int z = 1; z <= 28; z++) {
            var block = (x + z) % 6 == 0 ? Blocks.POLISHED_ANDESITE : Blocks.DEEPSLATE_TILES;
            wielder.serverLevel().setBlock(new BlockPos(x, 64, z), block.defaultBlockState(), 3);
        }
        var arena = AABB.ofSize(MARK, 26, 10, 28);
        wielder.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), e -> arena.contains(e.position())).forEach(e -> e.discard());
        wielder.setGameMode(GameType.CREATIVE);
        observer.setGameMode(GameType.SURVIVAL);
        SwordFormService.revert(wielder);
        ResonanceService.setWielder(wielder, true);
        SwordFormService.reincarnate(observer);
        move(wielder, MARK);
        move(observer, MARK.add(0, 0.4, 1.8));
        TreeDiagnostics.setStage(observer, STAGE);
        paired = ResonanceService.invite(wielder, observer) && ResonanceService.accept(observer, wielder);
        AutoCapture.check("two real connections paired, with the Sword on TCP",
                paired && wielder.connection.getConnection().isMemoryConnection()
                        && !observer.connection.getConnection().isMemoryConnection());
    }

    private static void onSwordTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (verified) {
            if (mc.level == null) mc.stop();
            return;
        }
        if (++viewerTicks > 1800) {
            verified = true;
            AutoCapture.check("second client completed the held-blade capture", false);
            AutoCapture.finish(mc);
            return;
        }
        mc.options.pauseOnLostFocus = false;
        LocalPlayer sword = mc.player;
        if (sword == null || !(sword.getVehicle() instanceof AbstractClientPlayer carrier)) return;
        if (watched != carrier) {
            watched = carrier;
            mc.getTutorial().setStep(TutorialSteps.NONE);
            SwordFormClient.debugChaseDistance = 3.7f;
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            AutoCapture.look(sword, 104f, 10f);
            CombatDebugRenderer.enabled = true;
            HeldBladeProbe.watch(carrier);
            earliestCut = sword.level().getGameTime() - 3;
            AutoCapture.check("Sword client is mounted at Stage II over TCP",
                    SwordFormService.form(sword).stage() == STAGE && mc.getConnection() != null
                            && !mc.getConnection().getConnection().isMemoryConnection());
        }
        capture(mc, "sword_observer_stage_ii_left_contact");
        if (leftContact != null && sword.level().getGameTime() > leftContact.start + HeldBladeMotion.LAST_HIT_TICK + 1) {
            report("Sword observing the remote Wielder");
            verified = true;
            AutoCapture.writeResults(mc);
        }
    }

    private static void capture(Minecraft mc, String name) {
        if (leftContact != null) return;
        HeldBladeProbe.Samples left = HeldBladeProbe.contact(HeldBladeMotion.LEFT, STAGE, earliestCut);
        if (left != null && left.frames >= 2) {
            AutoCapture.shot(mc, name);
            leftContact = left;
        }
    }

    private static void report(String camera) {
        var left = leftContact;
        AutoCapture.check(camera + " aligned Stage II left contact (" + (left == null ? "no contact frames" : left.report()) + ")",
                left != null && left.aligned());
    }

    private static void placeTargets(ServerPlayer wielder) {
        BladePose pose = HeldBladeMotion.LEFT.pose(wielder.position(), wielder.getEyeHeight(), wielder.getYRot(), wielder.getXRot(),
                wielder.getMainArm() == HumanoidArm.LEFT, 8.6f);
        Vec3 tip = pose.point(Vec3.ZERO, BladePose.FX_TIP_Z);
        contactTarget = dummy(wielder, tip.add(0, -0.8, 0));
        farTarget = dummy(wielder, tip.add(-3.1, -0.8, 0));
    }

    private static TrainingDummyEntity dummy(ServerPlayer player, Vec3 pos) {
        TrainingDummyEntity dummy = IEEntities.TRAINING_DUMMY.get().create(player.serverLevel());
        if (dummy == null) return null;
        dummy.setPos(pos);
        dummy.setNoGravity(true);
        player.serverLevel().addFreshEntity(dummy);
        return dummy;
    }

    private static boolean mounted(LocalPlayer wielder) {
        var sword = HeldSwordLayer.heldSword(wielder);
        return sword != null && SwordFormService.form(sword).stage() == STAGE;
    }

    private static void move(ServerPlayer player, Vec3 pos) {
        FlightGuard.allowTeleport(player);
        player.connection.teleport(pos.x, pos.y, pos.z, 0f, 4f);
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static void send(ResonanceInput.Action action) {
        PacketDistributor.sendToServer(new ResonanceInput(action.ordinal(), 0, 0, 0));
    }

    private HeldBladeNetworkCapture() {}
}
