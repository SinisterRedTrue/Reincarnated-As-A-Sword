package com.intelligentevolution.client.dev;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.ResonanceClient;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.fx.ImpactFrame;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.client.vfx.VfxLibrary;
import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.crystal.CrystalSources;
import com.intelligentevolution.network.AttackInputPayload;
import com.intelligentevolution.network.UseAbilityPayload;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.resonance.ResonanceInput;
import com.intelligentevolution.resonance.ResonanceInput.Action;
import com.intelligentevolution.resonance.ResonanceService;
import com.intelligentevolution.resonance.ResonanceStatus;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import com.intelligentevolution.vfx.VfxIds;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;

/** Theatre for the real client renderer and, when requested, a second client on the loopback interface. */
final class WeaponCapture {
    private static final String PARTNER_NAME = "WeaponPartner";
    private static final boolean HOST = Boolean.getBoolean("intelligent_evolution.weaponmultiplayer");
    private static final boolean MOTION = Boolean.getBoolean("intelligent_evolution.weaponmotion");
    private static final Vec3 SOLO = new Vec3(0.5, -59.55, 59.5);
    private static final Vec3 DUO = new Vec3(0.5, -60, 74.5);
    private static int expectedFrame;
    private static String frameName;
    private static boolean impactCaptured;
    private static int lastRemoteAssist, lastRemoteLaunch, heldAge, launchedAge;
    private static boolean remoteCast, remoteShot, peerSeen;
    private static volatile boolean ready;
    private static volatile boolean parked;
    private static volatile int partnerCasts;
    private static int firstDraws, worldDraws;
    private static Path motionPath;

    static void openLoopback(Minecraft mc, LocalPlayer player) {
        if (!HOST) return;
        AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
            try {
                server.setUsesAuthentication(false);
                server.getConnection().startTcpServerListener(InetAddress.getByName("127.0.0.1"),
                        Integer.getInteger("intelligent_evolution.weaponport", 25871));
                IntelligentEvolution.LOGGER.info("Weapon capture loopback ready");
            } catch (IOException e) {
                AutoCapture.check("loopback server starts (" + e.getMessage() + ")", false);
            }
        });
    }

    static void registerPartner(IEventBus bus) {
        if (Boolean.getBoolean("intelligent_evolution.weaponpartner")) bus.addListener(WeaponCapture::partner);
    }

    static void parkPeer(Minecraft mc, LocalPlayer player, int tick) {
        if (!HOST || parked || tick < 140 || tick % 40 != 0) return;
        AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
            ServerPlayer peer = server.getPlayerList().getPlayerByName(PARTNER_NAME);
            if (peer == null) return;
            peer.setGameMode(GameType.SPECTATOR);
            position(peer, new Vec3(128, -54, 135), 0);
            parked = true;
        });
    }

    private static void partner(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        LocalPlayer sword = mc.player;
        if (sword == null || mc.level == null) {
            if (peerSeen) AutoCapture.finish(mc);
            return;
        }
        peerSeen = true;
        ResonanceStatus state = ResonanceClient.statusForCapture();
        if (sword.getVehicle() instanceof AbstractClientPlayer carrier) {
            heldAge++;
            if (heldAge <= 10) {
                mc.options.hideGui = true;
                AutoCapture.look(sword, 142, 1);
            }
            if (!remoteShot && heldAge >= 10 && HeldSwordLayer.worldDraws > 0) {
                AutoCapture.shot(mc, "remote_view_of_animated_held_sword");
                AutoCapture.check("second client drew the remote Wielder's moving Sword in hand", true);
                remoteShot = true;
            }
            if (state.prompt() == ResonanceStatus.ASSIST && state.token() != lastRemoteAssist && !remoteCast) {
                lastRemoteAssist = state.token();
                send(Action.ASSIST, state.token());
                // This is the Sword's own aim while held. It crosses the carrier's forward swing in the camera.
                AutoCapture.look(sword, -35, -5);
                PacketDistributor.sendToServer(new UseAbilityPayload(0, -35, -5));
                remoteCast = true;
            }
            if (state.prompt() == ResonanceStatus.LAUNCH && state.token() != lastRemoteLaunch) {
                lastRemoteLaunch = state.token();
                send(Action.ACCEPT_LAUNCH, state.token());
            }
        } else if (lastRemoteLaunch != 0 && !state.partner().isEmpty()) {
            if (++launchedAge <= 3) AutoCapture.look(sword, -24, 0);
            if (launchedAge == 5) attack(AttackKind.RISING, -24, 0);
            if (launchedAge == 13) AutoCapture.shot(mc, "sword_controls_the_launch");
        }
    }

    static void run(Minecraft mc, LocalPlayer player, int tick) {
        recordMotion(mc, tick);
        observeImpact(mc);
        switch (tick) {
            case 1690 -> {
                mc.options.hideGui = true;
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    server.setDifficulty(Difficulty.EASY, true);
                    server.overworld().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                    clearRange(sp);
                    SwordFormService.reincarnate(sp);
                    SwordFormService.data(sp).refill();
                    SwordResources.sendNow(sp);
                    position(sp, SOLO, 0);
                    var peer = server.getPlayerList().getPlayerByName(PARTNER_NAME);
                    if (peer != null) {
                        peer.setGameMode(GameType.SPECTATOR);
                        position(peer, SOLO.add(7, 4, -5), 0);
                    }
                });
            }
            case 1700 -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                AutoCapture.look(player, 20, 9);
            }
            case 1704 -> attack(AttackKind.LIGHT, 0, 0);
            case 1709 -> moveShot(mc, IEAttacks.SLASH_RIGHT, "blade_01_right_prepare", false);
            case 1713 -> moveShot(mc, IEAttacks.SLASH_RIGHT, "blade_02_right_contact", true);
            case 1715 -> moveShot(mc, IEAttacks.SLASH_RIGHT, "blade_03_right_follow", false);
            case 1719 -> attack(AttackKind.LIGHT, 0, 0);
            case 1727 -> moveShot(mc, IEAttacks.SLASH_LEFT, "blade_04_left_contact", true);
            case 1730 -> moveShot(mc, IEAttacks.SLASH_LEFT, "blade_05_left_follow", false);
            case 1733 -> {
                arm(ImpactFrame.SEVERANCE, "impact_01_severance");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> dummy(sp, SOLO.add(0, -0.45, 1.77)));
            }
            case 1735 -> attack(AttackKind.LIGHT, 0, 0);
            case 1744 -> moveShot(mc, IEAttacks.SLASH_OVERHEAD, "blade_06_descending_contact", true);
            case 1748 -> moveShot(mc, IEAttacks.SLASH_OVERHEAD, "blade_07_descending_follow", false);
            case 1762 -> requireImpact("Severance from a confirmed descending cut");
            case 1764 -> attack(AttackKind.RISING, 6, 0);
            case 1773 -> moveShot(mc, IEAttacks.RISING, "blade_08_rising_contact", true);
            case 1776 -> moveShot(mc, IEAttacks.RISING, "blade_09_rising_follow", false);
            case 1790 -> attack(AttackKind.HEAVY, 8, 0);
            case 1799 -> moveShot(mc, IEAttacks.THRUST, "blade_10_thrust_extension", true);
            case 1803 -> moveShot(mc, IEAttacks.THRUST, "blade_11_thrust_follow", false);
            case 1816 -> {
                arm(ImpactFrame.TELEKINETIC, "impact_02_telekinetic");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    clearRange(sp);
                    dummy(sp, SOLO.add(0, -0.45, 1.69));
                });
            }
            case 1820 -> attack(AttackKind.SPIN, 0, 0);
            case 1828 -> moveShot(mc, IEAttacks.SPIN, "blade_12_spin_first_quadrant", true);
            case 1832 -> moveShot(mc, IEAttacks.SPIN, "blade_13_spin_rear_quadrant", true);
            case 1845 -> requireImpact("Telekinetic Impact from a confirmed spin");
            case 1850 -> {
                AutoCapture.look(player, 20, 10);
                arm(ImpactFrame.CRYSTAL, "impact_05_rare_crystal");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    clearRange(sp);
                    stone(sp, SOLO.add(0, -0.23, 1.95), "charged_creeper", "creeper", sp);
                });
            }
            case 1856 -> attack(AttackKind.HEAVY, 0, 9);
            case 1868 -> AutoCapture.shot(mc, "rare_stone_fracture");
            case 1878 -> AutoCapture.shot(mc, "rare_stone_shards_and_energy");
            case 1890 -> requireImpact("Crystal Fracture from the shattered rare stone");
            case 1900 -> AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                clearRange(sp);
                SwordFormService.revert(sp);
                ResonanceService.setWielder(sp, true);
                position(sp, DUO, 0);
                sp.setItemInHand(InteractionHand.MAIN_HAND, HOST ? ItemStack.EMPTY : new ItemStack(Items.IRON_SWORD));
                ServerPlayer sword = server.getPlayerList().getPlayerByName(PARTNER_NAME);
                if (sword == null) return;
                sword.setGameMode(GameType.SURVIVAL);
                if (!SwordFormService.isSword(sword)) SwordFormService.reincarnate(sword);
                position(sword, DUO.add(0.4, 0.55, 1.8), 0);
                SwordFormService.data(sword).learn(IESkills.AIR_SLASH);
                SwordFormService.data(sword).equip(0, IESkills.AIR_SLASH);
                SwordFormService.data(sword).refill();
                SwordFormService.syncData(sword);
                ready = ResonanceService.invite(sp, sword) && ResonanceService.accept(sword, sp);
                partnerCasts = AbilityService.state(sword).casts();
            });
            case 1910 -> {
                if (HOST) AutoCapture.check("second real client joined the loopback world and paired", ready);
                AutoCapture.look(player, 0, 2);
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                worldDraws = HeldSwordLayer.worldDraws;
                if (ready) send(Action.GRIP, 0);
            }
            case 1928 -> {
                if (!ready) break;
                AutoCapture.check("third-person hand layer drew the actual mounted player", HeldSwordLayer.worldDraws > worldDraws);
                AutoCapture.shot(mc, "wielder_third_person_held");
                firstDraws = HeldSwordLayer.firstPersonDraws;
                AutoCapture.look(player, 0, 0);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
            case 1937 -> {
                if (!ready) break;
                AutoCapture.check("first-person animated hand layer drew the actual mounted player",
                        HeldSwordLayer.firstPersonDraws > firstDraws);
                AutoCapture.shot(mc, "wielder_first_person_held");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    var partner = ResonanceService.heldSword(sp);
                    if (partner == null) return;
                    AutoCapture.check("held Sword can voluntarily grant equipped Air Slash", ResonanceService.share(partner, 0));
                    dummy(sp, sp.position().add(0.35, 0, 3.13));
                });
            }
            case 1946 -> {
                if (!ready) break;
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                AutoCapture.look(player, 0, 7);
                arm(ImpactFrame.TELEKINETIC, "impact_02b_reinforced_held_cut");
                send(Action.CUT, 0);
            }
            case 1955 -> { if (ready) AutoCapture.shot(mc, "wielder_and_sword_strike_in_parallel"); }
            case 1963 -> {
                if (!ready) break;
                requireImpact("confirmed reinforcement turned the held cut into Telekinetic Impact");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    var partner = ResonanceService.heldSword(sp);
                    AutoCapture.check("Sword successfully cast in parallel over its own client connection",
                            partner != null && AbilityService.state(partner).casts() == partnerCasts + 1);
                    AutoCapture.check("shared slot sees the very same cooldown",
                            ResonanceService.status(sp).shared().stream().anyMatch(grant -> grant.seconds() > 0));
                    clearRange(sp);
                    if (partner != null) stone(sp, sp.position().add(0, 0.06, 1.26), "zombie", "zombie", partner);
                });
            }
            case 1967 -> {
                if (!ready) break;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                AutoCapture.look(player, 0, 22);
                send(Action.CUT, 0);
            }
            case 1978 -> {
                if (!ready) break;
                AutoCapture.shot(mc, "wielder_shatters_a_stone_with_the_held_sword");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    ServerPlayer sword = ResonanceService.heldSword(sp);
                    AutoCapture.check("held blade contact routes crystal progression to the Sword",
                            sword != null && sp.serverLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(),
                                    c -> c.absorber() == sword.getId()).size() == 1);
                });
            }
            case 2004 -> {
                if (!ready) break;
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                AutoCapture.look(player, 0, 0);
                send(Action.LAUNCH, 0);
            }
            case 2020 -> {
                if (!ready) break;
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    ServerPlayer sword = server.getPlayerList().getPlayerByName(PARTNER_NAME);
                    AutoCapture.check("consent released the Sword, cleared shared access and moved the remote pilot",
                            sword != null && !sword.isPassenger() && ResonanceService.status(sp).shared().isEmpty()
                                    && sword.distanceTo(sp) > 3 && sword.distanceTo(sp) < 19);
                });
            }
            case 2028 -> {
                AutoCapture.look(player, 0, 8);
                arm(ImpactFrame.PARRY, "impact_04_perfect_parry");
                send(Action.PARRY, 0);
            }
            case 2030 -> AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                var target = dummy(sp, sp.position().add(0, 0, 1.1));
                sp.hurt(sp.damageSources().mobAttack(target), 4f);
            });
            case 2046 -> requireImpact("Perfect Parry from a server-confirmed deflection");
            case 2054 -> {
                arm(ImpactFrame.RESONANT, "impact_03_resonant");
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> {
                    clearRange(sp);
                    Vec3 origin = sp.position().add(0.04, 0.85, 0.35);
                    dummy(sp, sp.position().add(0, 0, 2));
                    AbilityService.launchResonantCounter(sp, origin, new Vec3(0, 0, 1), 9);
                });
            }
            case 2072 -> requireImpact("Resonant Impact from the cooperative projectile hitting its target");
            case 2076 -> {
                if (!ready) break;
                send(Action.GRIP, 0);
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            case 2093 -> {
                if (!ready) break;
                AutoCapture.check("the Sword returned to the hand after the launch and release grace",
                        HeldSwordLayer.heldSword(player) != null);
                AutoCapture.shot(mc, "wielder_recalls_the_sword_after_launch");
            }
            case 2105 -> {
                AutoCapture.onServer(mc, player.getUUID(), (server, sp) -> ResonanceService.setWielder(sp, false));
                AutoCapture.finish(mc);
            }
        }
    }

    private static void recordMotion(Minecraft mc, int tick) {
        if (!MOTION) return;
        boolean sequence = tick >= 1704 && tick <= 1842 || tick >= 1856 && tick <= 1885
                || ready && tick >= 1925 && tick <= 1985;
        if (!sequence) return;
        if (motionPath == null) {
            try {
                motionPath = Files.createDirectories(mc.gameDirectory.toPath().resolve("autocapture/motion"));
            } catch (IOException e) {
                throw new IllegalStateException("Could not create the motion capture directory", e);
            }
        }
        NativeImage frame = new NativeImage(720, 405, false);
        try (NativeImage full = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), frame);
        }
        Path output = motionPath.resolve(tick + ".png");
        Util.ioPool().execute(() -> {
            try (frame) {
                frame.writeToFile(output);
            } catch (IOException e) {
                IntelligentEvolution.LOGGER.error("Could not write motion frame {}", output, e);
            }
        });
    }

    private static void arm(int style, String name) {
        ImpactFrame.reset();
        expectedFrame = style;
        frameName = name;
        impactCaptured = false;
        ImpactFrame.debugHold = true;
    }

    private static void observeImpact(Minecraft mc) {
        var current = ImpactFrame.current();
        if (expectedFrame == 0 || current == null || ImpactFrame.renderedFrames() < 3) return;
        if (current.variant() != expectedFrame) {
            ImpactFrame.reset();
            ImpactFrame.debugHold = true;
            return;
        }
        AutoCapture.shot(mc, frameName);
        impactCaptured = true;
        expectedFrame = 0;
        ImpactFrame.reset();
    }

    private static void requireImpact(String check) {
        AutoCapture.check(check, impactCaptured);
        expectedFrame = 0;
        ImpactFrame.reset();
    }

    private static void moveShot(Minecraft mc, ResourceLocation id, String label, boolean check) {
        var view = ClientCombat.view(mc.player, 1f);
        if (check) AutoCapture.check("rendered attack track " + id.getPath() + " for " + label, view != null && id.equals(view.id()));
        AutoCapture.shot(mc, label);
    }

    private static void send(Action key, int token) {
        PacketDistributor.sendToServer(new ResonanceInput(key.ordinal(), token, 0, 0));
    }

    private static void attack(AttackKind kind, float yaw, float pitch) {
        PacketDistributor.sendToServer(new AttackInputPayload(kind, yaw, pitch));
    }

    private static void position(ServerPlayer sp, Vec3 pos, float yaw) {
        sp.teleportTo(pos.x, pos.y, pos.z);
        sp.setYRot(yaw);
        sp.setXRot(0);
        sp.setDeltaMovement(Vec3.ZERO);
        FlightGuard.allowTeleport(sp);
    }

    private static com.intelligentevolution.combat.TrainingDummyEntity dummy(ServerPlayer sp, Vec3 pos) {
        var target = IEEntities.TRAINING_DUMMY.get().create(sp.serverLevel());
        target.moveTo(pos.x, pos.y, pos.z, 180f, 0);
        sp.serverLevel().addFreshEntity(target);
        return target;
    }

    private static void stone(ServerPlayer sp, Vec3 pos, String id, String mob, ServerPlayer recipient) {
        ResourceLocation key = IntelligentEvolution.id(id);
        var stone = CrystalService.spawn(sp.serverLevel(), pos, key, ResourceLocation.withDefaultNamespace(mob),
                CrystalSources.get(key), 1f, recipient.getUUID());
        stone.setDeltaMovement(Vec3.ZERO);
    }

    private static void clearRange(ServerPlayer player) {
        player.serverLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(), e -> true).forEach(e -> e.discard());
        player.serverLevel().getEntities(IEEntities.TRAINING_DUMMY.get(), e -> true).forEach(e -> e.discard());
    }

    private WeaponCapture() {}
}
