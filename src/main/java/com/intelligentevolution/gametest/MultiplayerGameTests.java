package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.crystal.CrystalRarity;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.crystal.CrystalSource;
import com.intelligentevolution.crystal.CrystalSources;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.intelligentevolution.network.IENet;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.skill.SlashProjectile;
import com.intelligentevolution.skill.ThunderAcceleration;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.SwordInterrupts;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import com.mojang.datafixers.util.Either;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Phase 11: multiplayer edge cases (teleport / dimension change mid-dash, revert and logout mid-ability, death
 * during absorption, restart), who receives events, input flood limits, motion previews and the packet budget.
 */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class MultiplayerGameTests {

    private static ServerPlayer sword(GameTestHelper helper, Vec3 relPos) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        Vec3 p = helper.absoluteVec(relPos);
        player.moveTo(p.x, p.y, p.z, 0f, 0f);
        return player;
    }

    private static void remove(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer p : players) if (!p.isRemoved()) helper.getLevel().getServer().getPlayerList().remove(p);
    }

    /** The per-player server systems in the order {@code SwordServerTick} runs them (mock players are not ticked). */
    private static void tick(GameTestHelper helper, ServerPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) {
            FlightGuard.check(player);
            SwordCombat.tick(player);
            AbilityService.tick(player);
            AbilityService.tickProjectiles(helper.getLevel());
        }
    }

    private static Husk husk(GameTestHelper helper, Vec3 rel) {
        Husk h = helper.spawnWithNoFreeWill(EntityType.HUSK, rel);
        h.setPos(helper.absoluteVec(rel));
        return h;
    }

    /** Starts Thunder Acceleration and flies the first two dash ticks (3 blocks each, as the client would). */
    private static ThunderAcceleration.Cast dashHalfway(GameTestHelper helper, ServerPlayer player) {
        helper.assertTrue(AbilityService.cast(player, IESkills.THUNDER_ACCELERATION, 0f, 0f, true) == AbilityService.Result.OK, "cast");
        ThunderAcceleration.Cast cast = AbilityService.state(player).thunder();
        tick(helper, player, 10); // charge
        Vec3 dir = ThunderAcceleration.dashDirection(0f, 0f);
        for (int i = 0; i < 2; i++) {
            player.setPos(player.position().add(dir.scale(3.0)));
            tick(helper, player, 1);
        }
        return cast;
    }

    @GameTest(template = "arena")
    public static void teleportMidDashEndsTheCastWithoutDischarge(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        Husk beyond = husk(helper, new Vec3(9.5, 2, 18.5));
        float full = beyond.getHealth();
        ThunderAcceleration.Cast cast = dashHalfway(helper, player);
        // Moved 15 blocks in one tick by something else (no teleport event): the guard ends the cast.
        player.setPos(helper.absoluteVec(new Vec3(9.5, 2, 18.5)));
        tick(helper, player, 12);
        helper.assertTrue(AbilityService.state(player).thunder() == null, "cast ended");
        helper.assertTrue(cast.dischargedFrom == null, "no discharge along a path that never happened");
        helper.assertTrue(beyond.getHealth() == full, "nothing at the destination was hit by the jump");

        // With a teleport event (commands, pearls): attack, ability and trail stop at once.
        ServerPlayer other = sword(helper, new Vec3(1.5, 2, 3.5));
        dashHalfway(helper, other);
        helper.assertTrue(SwordCombat.state(other).machine().active(), "dash motion running");
        NeoForge.EVENT_BUS.post(new EntityTeleportEvent.TeleportCommand(other, other.getX(), other.getY() + 2, other.getZ()));
        helper.assertTrue(AbilityService.state(other).thunder() == null, "teleport event ends the cast");
        helper.assertFalse(SwordCombat.state(other).machine().active(), "and the motion");
        remove(helper, player, other);
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void dimensionChangeMidDashStopsEverything(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        helper.assertTrue(AbilityService.cast(player, IESkills.FLAME_BLADE, 0f, 0f, true) == AbilityService.Result.OK, "flame");
        tick(helper, player, 20);
        ThunderAcceleration.Cast cast = dashHalfway(helper, player);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "nether exists");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2, 7.5));
        player.teleportTo(nether, at.x / 8, 100, at.z / 8, 0f, 0f);
        helper.assertTrue(player.level() == nether, "changed dimension");
        tick(helper, player, 12);
        helper.assertTrue(AbilityService.state(player).thunder() == null && cast.dischargedFrom == null,
                "the dash does not continue (or discharge) in the nether");
        helper.assertTrue(AbilityService.state(player).fireTrailSize() == 0, "no burning trail left at old coordinates");
        helper.assertTrue(SwordFormService.isSword(player), "still a sword");
        helper.assertTrue(AbilityService.flameActive(player), "Flame Blade (a buff) keeps going");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void revertMidAttackAndMidDash(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        SwordCombat.onInput(player, AttackKind.LIGHT, 0f, 0f);
        tick(helper, player, 2);
        helper.assertTrue(SwordCombat.state(player).machine().active(), "attack running");
        SwordFormService.revert(player);
        tick(helper, player, 1);
        helper.assertFalse(SwordCombat.state(player).machine().active(), "revert cancels the attack");
        SwordFormService.reincarnate(player);
        ThunderAcceleration.Cast cast = dashHalfway(helper, player);
        SwordFormService.revert(player);
        tick(helper, player, 12);
        helper.assertTrue(AbilityService.state(player).thunder() == null && cast.dischargedFrom == null, "revert ends the dash, no discharge");
        SwordCombat.onInput(player, AttackKind.LIGHT, 0f, 0f);
        tick(helper, player, 2);
        helper.assertFalse(SwordCombat.state(player).machine().active(), "a human cannot start sword attacks");
        helper.assertTrue(AbilityService.cast(player, IESkills.AIR_SLASH, 0f, 0f, true) == AbilityService.Result.NOT_SWORD, "nor abilities");
        remove(helper, player);
        helper.succeed();
    }

    private static CrystalSource sureFlame() {
        return new CrystalSource(Either.right(ResourceLocation.withDefaultNamespace("blaze")), Optional.empty(), CrystalRarity.UNCOMMON,
                "fire", 25, List.of(new CrystalSource.Roll(Optional.of(IESkills.FLAME_BLADE), Optional.empty(), 1f, 0f, 40)));
    }

    private static MagicCrystalEntity crystal(GameTestHelper helper, Vec3 rel, ServerPlayer claimant) {
        ResourceLocation id = IntelligentEvolution.id("test_mp_flame");
        CrystalSources.putForTest(id, sureFlame());
        MagicCrystalEntity c = CrystalService.spawn(helper.getLevel(), helper.absoluteVec(rel), id,
                ResourceLocation.withDefaultNamespace("blaze"), sureFlame(), 1f, claimant.getUUID());
        c.setDeltaMovement(Vec3.ZERO);
        c.setNoGravity(true);
        return c;
    }

    private static boolean strikeCrystal(ServerPlayer player, MagicCrystalEntity crystal) {
        var box = new com.intelligentevolution.combat.OrientedBox(crystal.centre(),
                new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1), 0.1, 0.1, 0.3);
        return CrystalService.strike(player, player, new SwordCombat.BladeSweep(List.of(box), box.bounds()));
    }

    @GameTest(template = "arena", timeoutTicks = 80)
    public static void logoutMidAbilityAndMidAbsorption(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        MagicCrystalEntity c = crystal(helper, new Vec3(1.5, 2, 3.0), player);
        helper.assertTrue(strikeCrystal(player, c), "a blade confirms the fracture");
        helper.assertTrue(AbilityService.cast(player, IESkills.AIR_SLASH, 0f, 0f, true) == AbilityService.Result.OK, "air slash");
        tick(helper, player, 12); // the crescent launches on the swing's hit frame
        List<SlashProjectile> mine = AbilityService.projectiles(helper.getLevel()).stream().filter(p -> p.owner() == player).toList();
        helper.assertTrue(!mine.isEmpty(), "crescent in flight");
        remove(helper, player); // disconnect
        AbilityService.tickProjectiles(helper.getLevel());
        helper.assertTrue(AbilityService.projectiles(helper.getLevel()).stream().noneMatch(p -> p.owner() == player),
                "a disconnected owner's crescent stops");
        helper.runAfterDelay(CrystalService_ABSORB + 5, () -> {
            helper.assertTrue(c.absorber() == -1 && !c.isRemoved(), "the pending fracture stays for its owner");
            c.discard();
            helper.succeed();
        });
    }

    private static final int CrystalService_ABSORB = CrystalService.ABSORB_TICKS;

    @GameTest(template = "arena", timeoutTicks = 80)
    public static void deathDuringAbsorptionKeepsTheCrystal(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        MagicCrystalEntity c = crystal(helper, new Vec3(1.5, 2, 3.0), player);
        helper.assertTrue(strikeCrystal(player, c), "a blade confirms the fracture");
        helper.runAfterDelay(10, () -> player.hurt(player.damageSources().genericKill(), Float.MAX_VALUE));
        helper.runAfterDelay(CrystalService.ABSORB_TICKS + 5, () -> {
            helper.assertTrue(player.isDeadOrDying(), "dead");
            helper.assertTrue(c.absorber() == -1 && !c.isRemoved(), "credit waits on the broken crystal");
            helper.assertFalse(SwordFormService.data(player).knows(IESkills.FLAME_BLADE), "nothing learned by a dead sword");
            c.discard();
            remove(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void restartKeepsSwordProgressAndFreesCrystals(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        SwordData data = SwordFormService.data(player);
        data.learn(IESkills.AIR_SLASH);
        data.gainEvolutionXp(150);
        data.setMana(42f);
        com.intelligentevolution.crystal.FarmGuard.recordKill(player, ResourceLocation.withDefaultNamespace("zombie"));
        MagicCrystalEntity c = crystal(helper, new Vec3(1.5, 2, 3.0), player);
        helper.assertTrue(strikeCrystal(player, c), "a blade confirms the fracture");
        // "Server stops": player and crystal are written out mid-absorption.
        CompoundTag saved = player.saveWithoutId(new CompoundTag());
        CompoundTag crystalTag = new CompoundTag();
        c.save(crystalTag);
        c.discard();

        ServerPlayer back = helper.makeMockServerPlayerInLevel();
        back.load(saved);
        helper.assertTrue(SwordFormService.isSword(back), "still a sword after the restart");
        SwordData d = SwordFormService.data(back);
        helper.assertTrue(d.knows(IESkills.AIR_SLASH) && IESkills.AIR_SLASH.equals(d.equipped(0)), "skills and slots kept");
        helper.assertTrue(d.level() == 2 && d.evolutionXp() == 50, "level and XP kept: " + d.level() + " / " + d.evolutionXp());
        helper.assertTrue(Math.abs(d.mana() - 42f) < 1e-3, "mana kept");
        helper.assertTrue(back.getData(IEAttachments.CRYSTAL_HISTORY).recent(ResourceLocation.withDefaultNamespace("zombie"),
                helper.getLevel().getGameTime(), 600) == 1, "farm history kept");
        SwordFormRules.reconcile(back);
        helper.assertTrue(back.getAbilities().mayfly || back.mayFly(), "flight comes back on the first tick");

        MagicCrystalEntity reloaded = (MagicCrystalEntity) EntityType.create(crystalTag, helper.getLevel()).orElseThrow();
        helper.assertTrue(reloaded.absorber() == -1 && reloaded.absorbStart() == c.absorbStart(),
                "fracture time survives reload and the recipient resolves on tick");
        helper.assertTrue(reloaded.age() >= 0 && reloaded.claimant().isPresent(), "age and claim are saved");
        remove(helper, player, back);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void eventsGoOnlyToPlayersWhoCanSeeThem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 here = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
        ChunkPos chunk = new ChunkPos(net.minecraft.core.BlockPos.containing(here));
        ChunkTrackingView view = ChunkTrackingView.of(chunk, 4);
        helper.assertTrue(IENet.inView(view, here), "own chunk is loaded");
        helper.assertTrue(IENet.inView(view, here.add(16 * 3, 0, 0)), "3 chunks away is loaded at view distance 4");
        helper.assertFalse(IENet.inView(view, here.add(16 * 8, 0, 0)), "8 chunks away is not");
        helper.assertFalse(IENet.inView(ChunkTrackingView.EMPTY, here), "a client with nothing loaded sees nothing");

        ServerPlayer near = helper.makeMockServerPlayerInLevel();
        near.moveTo(here.x, here.y, here.z);
        near.setChunkTrackingView(view);
        boolean prev = IENet.ignoreChunkView;
        IENet.ignoreChunkView = false;
        try {
            helper.assertTrue(IENet.sees(near, level, here.add(8, 0, 0), 96), "in range and loaded");
            helper.assertFalse(IENet.sees(near, level, here.add(16 * 8, 0, 0), 200), "in range but not loaded");
            helper.assertFalse(IENet.sees(near, level, here.add(100, 0, 0), 96), "beyond the range");
            ServerLevel nether = level.getServer().getLevel(Level.NETHER);
            helper.assertFalse(IENet.sees(near, nether, here, 96), "another dimension");
        } finally {
            IENet.ignoreChunkView = prev;
        }
        helper.assertTrue(IENet.viewRange(level) == Math.max(2, level.getServer().getPlayerList().getViewDistance()) * 16.0, "view range in blocks");
        remove(helper, near);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void inputFloodsAreDropped(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        int allowed = 0;
        for (int i = 0; i < 100; i++) if (IENet.allowInput(player, IENet.Input.ABILITY)) allowed++;
        helper.assertTrue(allowed == 6, "a burst of 6 ability presses, then nothing: " + allowed);
        int attacks = 0;
        for (int i = 0; i < 100; i++) if (IENet.allowInput(player, IENet.Input.ATTACK)) attacks++;
        helper.assertTrue(attacks == 8, "attack budget is separate: " + attacks);
        helper.assertTrue(player.getData(IEAttachments.INPUT_BUDGET).dropped() == 94 + 92, "drops counted");
        helper.runAfterDelay(20, () -> {
            int later = 0;
            for (int i = 0; i < 100; i++) if (IENet.allowInput(player, IENet.Input.ATTACK)) later++;
            helper.assertTrue(later >= 8, "refilled after a second: " + later);
            remove(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void animPreviewPlaysWithoutHurting(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        Husk husk = husk(helper, new Vec3(1.5, 2, 2.8));
        float full = husk.getHealth();
        helper.assertTrue(SwordCombat.startPreview(player, IEAttacks.SLASH_RIGHT, true), "preview starts");
        helper.assertFalse(SwordCombat.startPreview(player, IntelligentEvolution.id("no_such_motion"), false), "unknown motion refused");
        helper.assertTrue(SwordCombat.startPreview(player, IEAttacks.SLASH_RIGHT, true), "restart");
        tick(helper, player, 60);
        helper.assertTrue(husk.getHealth() == full, "a preview never hits");
        helper.assertTrue(SwordCombat.state(player).machine().active(), "looping");
        SwordCombat.stopPreview(player);
        tick(helper, player, 1);
        helper.assertFalse(SwordCombat.state(player).machine().active(), "stopped");
        SwordCombat.onInput(player, AttackKind.LIGHT, 0f, 0f);
        tick(helper, player, 20);
        helper.assertTrue(husk.getHealth() < full, "a real attack still hits");
        remove(helper, player);
        helper.succeed();
    }

    /**
     * Ten swords fight training targets for 10 s: everyone light-attacks about 1.7 times a second and casts Air Slash
     * every 4 s; two of them also dash and burn. Bytes this mod would send to each player are counted (payloads and
     * SwordData syncs, uncompressed, every player in view of every event).
     */
    @GameTest(template = "arena", timeoutTicks = 300, batch = "net_budget")
    public static void packetBudgetForATenPlayerFight(GameTestHelper helper) {
        List<ServerPlayer> swords = new ArrayList<>();
        List<LivingEntity> targets = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            double x = 1.5 + (i % 2) * 8, z = 1.5 + (i / 2) * 4;
            ServerPlayer p = sword(helper, new Vec3(x, 2, z));
            swords.add(p);
            var dummy = IEEntities.TRAINING_DUMMY.get().create(helper.getLevel());
            Vec3 at = helper.absoluteVec(new Vec3(x, 2, z + 1.4));
            dummy.moveTo(at.x, at.y, at.z, 180f, 0f);
            helper.getLevel().addFreshEntity(dummy);
            targets.add(dummy);
        }
        IENet.resetStats();
        IENet.ignoreChunkView = true;
        IENet.accounting = true;
        final int seconds = 10;
        int[] t = {0};
        helper.onEachTick(() -> {
            if (t[0] >= seconds * 20) return;
            int tick = t[0]++;
            for (int i = 0; i < swords.size(); i++) {
                ServerPlayer p = swords.get(i);
                if ((tick + i) % 12 == 0) SwordCombat.onInput(p, AttackKind.LIGHT, 0f, 0f);
                if ((tick + i * 8) % 80 == 0) AbilityService.cast(p, IESkills.AIR_SLASH, 0f, 0f, true);
                if (i < 2 && tick == 40 + i * 60) AbilityService.cast(p, i == 0 ? IESkills.THUNDER_ACCELERATION : IESkills.FLAME_BLADE, 0f, 0f, true);
                FlightGuard.check(p);
                SwordCombat.tick(p);
                AbilityService.tick(p);
                SwordResources.tick(p);
            }
        });
        helper.runAfterDelay(seconds * 20 + 2, () -> {
            IENet.accounting = false;
            IENet.ignoreChunkView = false;
            long max = 0, sum = 0;
            StringBuilder sb = new StringBuilder();
            for (ServerPlayer p : swords) {
                IENet.Totals tot = IENet.totals(p.getUUID());
                long bytes = tot == null ? 0 : tot.bytes;
                max = Math.max(max, bytes);
                sum += bytes;
                if (p == swords.get(0) && tot != null) {
                    tot.byType.forEach((k, v) -> sb.append(String.format(java.util.Locale.ROOT, " %s=%dx/%dB", k, v[1], v[0])));
                }
            }
            double maxPerSecond = max / (double) seconds, avg = sum / (double) swords.size() / seconds;
            IntelligentEvolution.LOGGER.info("PACKET BUDGET 10 swords, {} s: avg {} B/s, max {} B/s per player; player 1:{}",
                    seconds, Math.round(avg), Math.round(maxPerSecond), sb);
            int hits = swords.stream().mapToInt(p -> SwordCombat.state(p).hitsByAny()).sum();
            helper.assertTrue(hits > 50, "it was a real fight: " + hits + " hits");
            helper.assertTrue(maxPerSecond < 8000, "under 8 KB/s per player: " + Math.round(maxPerSecond));
            targets.forEach(e -> e.discard());
            remove(helper, swords.toArray(ServerPlayer[]::new));
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void interruptIsSafeWithoutState(GameTestHelper helper) {
        ServerPlayer human = helper.makeMockServerPlayerInLevel();
        SwordInterrupts.interrupt(human); // never a sword, no attachments yet: must not throw or create state
        helper.assertFalse(human.hasData(IEAttachments.COMBAT) || human.hasData(IEAttachments.ABILITY_STATE), "no state created");
        remove(helper, human);
        helper.succeed();
    }

    private MultiplayerGameTests() {}
}
