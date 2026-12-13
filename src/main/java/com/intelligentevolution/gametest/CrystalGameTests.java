package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.crystal.CrystalLedger;
import com.intelligentevolution.crystal.CrystalRarity;
import com.intelligentevolution.crystal.CrystalRewards;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.crystal.CrystalSource;
import com.intelligentevolution.crystal.CrystalSources;
import com.intelligentevolution.crystal.FarmGuard;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SkillProgress;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.datafixers.util.Either;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/** Phase 10: crystal data, reward rolls, farm guard, drops, absorption and the duplicate guard. */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class CrystalGameTests {
    private static final ResourceLocation TEST_SOURCE = IntelligentEvolution.id("test_flame");

    /** A source that always teaches Flame Blade: 25 evolution XP, +0.5 magic power. */
    private static CrystalSource sureFlame() {
        return new CrystalSource(Either.right(ResourceLocation.withDefaultNamespace("blaze")), Optional.empty(), CrystalRarity.UNCOMMON,
                "fire", 25, List.of(
                new CrystalSource.Roll(Optional.of(IESkills.FLAME_BLADE), Optional.empty(), 1f, 0f, 40),
                new CrystalSource.Roll(Optional.empty(), Optional.of("magic_power"), 1f, 0.5f, 0)));
    }

    @GameTest(template = "empty")
    public static void crystalSourcesLoadAndMatch(GameTestHelper helper) {
        helper.assertTrue(CrystalSources.all().size() >= 7, "datapack crystal sources loaded: " + CrystalSources.all().size());
        helper.assertTrue(IntelligentEvolution.id("blaze").equals(CrystalSources.match(EntityType.BLAZE, false)), "blaze");
        helper.assertTrue(IntelligentEvolution.id("breeze").equals(CrystalSources.match(EntityType.BREEZE, false)), "breeze");
        helper.assertTrue(IntelligentEvolution.id("creeper").equals(CrystalSources.match(EntityType.CREEPER, false)), "plain creeper");
        helper.assertTrue(IntelligentEvolution.id("charged_creeper").equals(CrystalSources.match(EntityType.CREEPER, true)),
                "a charged creeper picks the more specific source");
        helper.assertTrue(IntelligentEvolution.id("zombie").equals(CrystalSources.match(EntityType.HUSK, false)), "husk via #minecraft:zombies");
        helper.assertTrue(IntelligentEvolution.id("skeleton").equals(CrystalSources.match(EntityType.STRAY, false)), "stray via #minecraft:skeletons");
        helper.assertTrue(CrystalSources.match(EntityType.PIG, false) == null, "pigs give nothing");
        CrystalSource blaze = CrystalSources.get(IntelligentEvolution.id("blaze"));
        helper.assertTrue(blaze.rarity() == CrystalRarity.UNCOMMON && blaze.evolutionXp() == 25
                && blaze.rolls().get(0).skill().orElseThrow().equals(IESkills.FLAME_BLADE) && blaze.rolls().get(0).chance() == 0.35f,
                "blaze file as in the plan");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void rewardRollsAreReproducibleWithASeed(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        CrystalSource blaze = CrystalSources.get(IntelligentEvolution.id("blaze"));
        int learned = 0;
        RandomSource seeds = RandomSource.create(20261210L); // spread seeds: Java's LCG gives similar first floats for 0, 1, 2...
        for (int n = 0; n < 200; n++) {
            long seed = seeds.nextLong();
            SwordData a = new SwordData(), b = new SwordData();
            List<CrystalRewards.Outcome> ra = CrystalRewards.apply(blaze, 1f, a, access, RandomSource.create(seed));
            List<CrystalRewards.Outcome> rb = CrystalRewards.apply(blaze, 1f, b, access, RandomSource.create(seed));
            helper.assertTrue(ra.equals(rb), "same seed, same rewards (seed " + seed + ")");
            if (a.knows(IESkills.FLAME_BLADE)) learned++;
        }
        helper.assertTrue(learned > 40 && learned < 100, "about 35% of 200 blaze crystals teach Flame Blade, got " + learned);

        SwordData d = new SwordData();
        float magic = d.stats().magicPower();
        List<CrystalRewards.Outcome> first = CrystalRewards.apply(sureFlame(), 1f, d, access, RandomSource.create(1));
        helper.assertTrue(d.knows(IESkills.FLAME_BLADE) && IESkills.FLAME_BLADE.equals(d.equipped(0)), "learned and auto-equipped in slot 1");
        helper.assertTrue(Math.abs(d.stats().magicPower() - magic - 0.5f) < 1e-5, "stat roll +0.5 magic power");
        helper.assertTrue(d.evolutionXp() == 25, "25 evolution XP, got " + d.evolutionXp());
        helper.assertTrue(first.stream().anyMatch(o -> o.kind() == CrystalRewards.Kind.LEARNED), "outcome lists the new skill");
        CrystalRewards.apply(sureFlame(), 1f, d, access, RandomSource.create(2));
        helper.assertTrue(d.progress(IESkills.FLAME_BLADE).xp() == 40, "a known skill gets skill XP instead");
        CrystalRewards.apply(sureFlame(), 0.5f, d, access, RandomSource.create(3));
        helper.assertTrue(d.progress(IESkills.FLAME_BLADE).xp() == 60, "half potency, half skill XP (40 + 20)");

        CrystalSource poison = new CrystalSource(Either.right(ResourceLocation.withDefaultNamespace("spider")), Optional.empty(),
                CrystalRarity.COMMON, "poison", 0, List.of(new CrystalSource.Roll(Optional.of(IESkills.POISON_RESISTANCE), Optional.empty(), 1f, 0f, 25)));
        SwordData p = new SwordData();
        CrystalRewards.apply(poison, 1f, p, access, RandomSource.create(4));
        helper.assertTrue(p.knows(IESkills.POISON_RESISTANCE) && p.equipped(0) == null, "a passive is learned without taking a slot");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void skillAndSwordLevels(GameTestHelper helper) {
        SkillProgress s = SkillProgress.NEW.addXp(250);
        helper.assertTrue(s.level() == 2 && s.xp() == 150, "100 to level 2, then 150 of 200: " + s);
        s = s.addXp(10_000);
        helper.assertTrue(s.level() == SkillProgress.MAX_LEVEL && s.xp() == 0, "capped at level 5: " + s);
        SwordData d = new SwordData();
        helper.assertTrue(d.gainEvolutionXp(99) == 0 && d.level() == 1, "99 is not enough");
        helper.assertTrue(d.gainEvolutionXp(1 + 200) == 2 && d.level() == 3 && d.evolutionXp() == 0, "100 + 200 → level 3");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void farmGuardHalvesRepeatedKills(GameTestHelper helper) {
        helper.assertTrue(FarmGuard.potency(0, 8) == 1f && FarmGuard.potency(7, 8) == 1f, "full value for the first 8");
        helper.assertTrue(FarmGuard.potency(8, 8) == 0.5f && FarmGuard.potency(9, 8) == 0.25f, "then halving");
        helper.assertTrue(FarmGuard.potency(11, 8) < FarmGuard.MIN_POTENCY, "soon nothing at all");
        FarmGuard.History h = new FarmGuard.History();
        ResourceLocation zombie = ResourceLocation.withDefaultNamespace("zombie");
        for (int i = 0; i < 5; i++) h.record(zombie, 1000 + i);
        helper.assertTrue(h.recent(zombie, 1100, 600) == 5, "all inside the window");
        helper.assertTrue(h.recent(zombie, 1602, 600) == 2, "older ones roll out of the window");
        helper.succeed();
    }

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
        for (ServerPlayer p : players) helper.getLevel().getServer().getPlayerList().remove(p);
    }

    private static List<MagicCrystalEntity> crystalsNear(GameTestHelper helper, Vec3 rel, double r) {
        Vec3 c = helper.absoluteVec(rel);
        return helper.getLevel().getEntities(IEEntities.MAGIC_CRYSTAL.get(), new AABB(c, c).inflate(r), e -> !e.isRemoved());
    }

    private static Zombie zombie(GameTestHelper helper, Vec3 rel, MobSpawnType how) {
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, rel);
        z.setPos(helper.absoluteVec(rel));
        EventHooks.finalizeMobSpawn(z, helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(z.blockPosition()), how, null);
        return z;
    }

    @GameTest(template = "arena")
    public static void killsBySwordDropCrystalsButFarmedMobsDoNot(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        Zombie wild = zombie(helper, new Vec3(3.5, 2, 4.5), MobSpawnType.NATURAL);
        Zombie caged = zombie(helper, new Vec3(8.5, 2, 4.5), MobSpawnType.SPAWNER);
        Zombie trial = zombie(helper, new Vec3(8.5, 2, 12.5), MobSpawnType.TRIAL_SPAWNER);
        wild.hurt(player.damageSources().playerAttack(player), 1000f);
        caged.hurt(player.damageSources().playerAttack(player), 1000f);
        trial.hurt(player.damageSources().playerAttack(player), 1000f);
        helper.assertTrue(wild.isDeadOrDying() && caged.isDeadOrDying() && trial.isDeadOrDying(), "all three killed");
        List<MagicCrystalEntity> drops = crystalsNear(helper, new Vec3(3.5, 2.5, 4.5), 1.5);
        helper.assertTrue(drops.size() == 1, "the natural zombie dropped one crystal, got " + drops.size());
        MagicCrystalEntity c = drops.get(0);
        helper.assertTrue(c.claimant().orElseThrow().equals(player.getUUID()) && c.potency() == 1f, "claimed by the killer, full potency");
        helper.assertTrue(IntelligentEvolution.id("zombie").equals(c.sourceId()), "zombie source");
        helper.assertTrue(crystalsNear(helper, new Vec3(8.5, 2.5, 4.5), 1.5).isEmpty(), "spawner zombie gives nothing");
        helper.assertTrue(crystalsNear(helper, new Vec3(8.5, 2.5, 12.5), 1.5).isEmpty(), "trial spawner zombie gives nothing");

        // bred: the child is marked
        Pig a = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(1.5, 2, 12.5));
        Pig b = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(2.5, 2, 12.5));
        Pig child = EntityType.PIG.create(helper.getLevel());
        NeoForge.EVENT_BUS.post(new BabyEntitySpawnEvent(a, b, child));
        helper.assertTrue(FarmGuard.noCrystal(child), "a bred child is marked: never a crystal");

        // a human (not a sword) killing gets nothing
        ServerPlayer human = helper.makeMockServerPlayerInLevel();
        Zombie other = zombie(helper, new Vec3(3.5, 2, 16.5), MobSpawnType.NATURAL);
        other.hurt(human.damageSources().playerAttack(human), 1000f);
        helper.assertTrue(crystalsNear(helper, new Vec3(3.5, 2.5, 16.5), 1.5).isEmpty(), "only swords make crystals");
        remove(helper, player, human);
        helper.succeed();
    }

    private static MagicCrystalEntity testCrystal(GameTestHelper helper, Vec3 rel, ServerPlayer claimant) {
        CrystalSources.putForTest(TEST_SOURCE, sureFlame());
        MagicCrystalEntity c = CrystalService.spawn(helper.getLevel(), helper.absoluteVec(rel), TEST_SOURCE,
                ResourceLocation.withDefaultNamespace("blaze"), sureFlame(), 1f, claimant.getUUID());
        c.setDeltaMovement(Vec3.ZERO);
        c.setNoGravity(true);
        return c;
    }

    @GameTest(template = "arena", timeoutTicks = 100)
    public static void cuttingTeachesTheSkillOnce(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(2.5, 2, 2.5));
        ServerPlayer rival = sword(helper, new Vec3(2.5, 2, 2.5));
        MagicCrystalEntity crystal = testCrystal(helper, new Vec3(2.5, 2, 4.0), player);
        MagicCrystalEntity far = testCrystal(helper, new Vec3(2.5, 2, 12.0), player);
        thrust(rival);
        helper.assertTrue(crystal.absorbStart() == 0, "the killer's claim protects against a rival's blade");
        thrust(player);
        helper.assertTrue(far.absorbStart() == 0, "a blade sweep cannot reach a distant stone");
        helper.assertTrue(crystal.absorber() == player.getId(), "a physical blade strike starts fracture");
        SwordData data = SwordFormService.data(player);
        int before = CrystalService.absorbed;
        helper.runAfterDelay(CrystalService.ABSORB_TICKS - 5, () ->
                helper.assertFalse(data.knows(IESkills.FLAME_BLADE), "nothing before the fracture and transfer finish"));
        helper.runAfterDelay(CrystalService.ABSORB_TICKS + 3, () -> {
            helper.assertTrue(crystal.isRemoved(), "the crystal is gone");
            helper.assertTrue(CrystalService.absorbed >= before + 1, "absorbed (counter is shared with parallel tests)");
            helper.assertTrue(data.knows(IESkills.FLAME_BLADE) && IESkills.FLAME_BLADE.equals(data.equipped(0)), "Flame Blade learned, slot 1");
            helper.assertTrue(data.evolutionXp() == 25, "evolution XP");
            helper.assertTrue(data.absorbedCount(ResourceLocation.withDefaultNamespace("blaze")) == 1, "absorption recorded per mob type");
            helper.assertTrue(CrystalLedger.get(helper.getLevel().getServer()).isConsumed(crystal.getUUID()), "UUID in the ledger");
            thrust(player);
            helper.assertTrue(data.evolutionXp() == 25, "repeating the strike cannot award the same stone twice");
            far.discard();
            remove(helper, player, rival);
            helper.succeed();
        });
    }

    @GameTest(template = "arena", timeoutTicks = 60)
    public static void progressionSurvivesFlyingAwayFromShards(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(2.5, 2, 2.5));
        MagicCrystalEntity crystal = testCrystal(helper, new Vec3(2.5, 2, 4.0), player);
        thrust(player);
        helper.assertTrue(crystal.absorber() == player.getId(), "the blade struck the stone");
        helper.runAfterDelay(10, () -> {
            Vec3 away = helper.absoluteVec(new Vec3(2.5, 2, 12.5));
            player.teleportTo(away.x, away.y, away.z);
        });
        helper.runAfterDelay(CrystalService.ABSORB_TICKS + 3, () -> {
            helper.assertTrue(crystal.isRemoved(), "shards do not re-form if the Sword flies away");
            helper.assertTrue(SwordFormService.data(player).knows(IESkills.FLAME_BLADE), "energy reaches the Sword");
            remove(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "arena", timeoutTicks = 100)
    public static void absorbedCrystalsCannotComeBack(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(2.5, 2, 2.5));
        MagicCrystalEntity crystal = testCrystal(helper, new Vec3(2.5, 2, 4.0), player);
        CompoundTag saved = new CompoundTag();
        crystal.save(saved); // a stale chunk copy
        thrust(player);
        helper.assertTrue(crystal.absorber() == player.getId(), "the blade struck the stone");
        helper.runAfterDelay(CrystalService.ABSORB_TICKS + 3, () -> {
            helper.assertTrue(crystal.isRemoved(), "absorbed");
            var copy = EntityType.create(saved, helper.getLevel()).orElseThrow();
            helper.assertTrue(copy.getUUID().equals(crystal.getUUID()), "the copy has the same UUID");
            boolean added = helper.getLevel().addFreshEntity(copy);
            helper.assertFalse(added && !copy.isRemoved() && helper.getLevel().getEntity(copy.getUUID()) != null,
                    "the ledger refuses the old copy");
            int xp = SwordFormService.data(player).evolutionXp();
            helper.assertTrue(xp == 25, "rewarded once, xp " + xp);
            remove(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "arena", timeoutTicks = 100)
    public static void struckCrystalKeepsItsRecipientAcrossReload(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(2.5, 2, 2.5));
        MagicCrystalEntity crystal = testCrystal(helper, new Vec3(2.5, 2, 4), player);
        thrust(player);
        helper.assertTrue(crystal.absorber() == player.getId(), "the Sword earns pending credit on blade contact");
        CompoundTag pending = new CompoundTag();
        crystal.save(pending);
        crystal.discard();
        helper.runAfterDelay(3, () -> {
            var restored = (MagicCrystalEntity) EntityType.create(pending, helper.getLevel()).orElseThrow();
            helper.assertTrue(restored.absorbStart() == crystal.absorbStart(), "the fracture timestamp survives serialization");
            helper.assertTrue(helper.getLevel().addFreshEntity(restored), "the pending stone is loaded");
        });
        helper.runAfterDelay(CrystalService.ABSORB_TICKS + 4, () -> {
            SwordData data = SwordFormService.data(player);
            helper.assertTrue(data.evolutionXp() == 25 && data.knows(IESkills.FLAME_BLADE),
                    "the restored stone awards its original recipient exactly once");
            helper.assertTrue(CrystalLedger.get(helper.getLevel().getServer()).isConsumed(crystal.getUUID()),
                    "the restored stone reaches the same persistent duplicate guard");
            remove(helper, player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void poisonResistanceIsPassive(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5));
        helper.assertTrue(player.addEffect(new MobEffectInstance(MobEffects.POISON, 100)), "poison works on an untrained sword");
        player.removeAllEffects();
        SwordData data = SwordFormService.data(player);
        data.learn(IESkills.POISON_RESISTANCE, false);
        helper.assertFalse(player.addEffect(new MobEffectInstance(MobEffects.POISON, 100)), "Poison Resistance blocks it");
        helper.assertFalse(player.hasEffect(MobEffects.POISON), "not poisoned");
        helper.assertTrue(player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100)), "other effects still apply");
        data.equip(0, IESkills.POISON_RESISTANCE);
        helper.assertTrue(com.intelligentevolution.skill.AbilityService.use(player, 0, 0f, 0f)
                == com.intelligentevolution.skill.AbilityService.Result.PASSIVE, "a passive cannot be cast");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void crystalCuePayloadRoundTrip(GameTestHelper helper) {
        HitConfirmedPayload p = new HitConfirmedPayload(123456, 25, 2, new Vec3(2, 3, 4), new Vec3(0, 0, 1),
                HitConfirmedPayload.CRYSTAL);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HitConfirmedPayload.STREAM_CODEC.encode(buf, p);
        helper.assertTrue(HitConfirmedPayload.STREAM_CODEC.decode(buf).equals(p), "retain the rare-crystal flag");
        buf.release();
        helper.succeed();
    }

    private static void thrust(ServerPlayer player) {
        SwordCombat.cancelAttack(player);
        SwordCombat.onInput(player, AttackKind.HEAVY, 0, 0);
        for (int i = 0; i < 24; i++) SwordCombat.tick(player);
    }

    private CrystalGameTests() {}
}
