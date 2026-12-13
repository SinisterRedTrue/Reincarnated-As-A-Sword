package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.evolution.TreeDiagnostics;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.ComboService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.skill.SlashProjectile;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.ImpactLibrary;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class CombatSystemsGameTests {
    @GameTest(template = "arena")
    public static void combosRequireBothLearnedAndConsumeOnce(GameTestHelper helper) {
        ServerPlayer p = sword(helper);
        SwordData data = SwordFormService.data(p);
        data.learn(IESkills.AIR_SLASH);
        data.equip(1, IESkills.FLAME_BLADE);
        helper.assertTrue(ComboService.press(p, p, IESkills.AIR_SLASH, 0, 0) == ComboService.Result.INCOMPATIBLE,
                "an equipped but unlearned skill cannot prime a recipe");
        data.learn(IESkills.FLAME_BLADE);
        float before = data.mana();
        helper.assertTrue(ComboService.press(p, p, IESkills.AIR_SLASH, 0, 0) == ComboService.Result.PRIMED,
                "wind primes a recipe");
        helper.assertTrue(before == data.mana() && !SwordCombat.state(p).machine().active(), "prime does not pay or cast");
        helper.assertTrue(ComboService.press(p, p, IESkills.FLAME_BLADE, 0, 0) == ComboService.Result.COMBINED,
                "fire commits Infernal Tempest");
        helper.assertTrue(Math.abs(data.mana() - (before - 34)) < 0.001f, "charges the recipe once");
        helper.assertTrue(ComboService.press(p, p, IESkills.AIR_SLASH, 0, 0) == ComboService.Result.COOLDOWN,
                "both components share the cooldown");
        tickUntilRelease(helper, p, ComboService.TEMPEST_MOTION, SlashProjectile.Kind.TEMPEST);
        remove(helper, p);
    }

    @GameTest(template = "arena")
    public static void thunderSeveranceLaunchesChargedBlade(GameTestHelper helper) {
        ServerPlayer p = sword(helper);
        SwordData data = SwordFormService.data(p);
        data.learn(IESkills.THUNDER_ACCELERATION);
        data.learn(IESkills.AIR_SLASH);
        helper.assertTrue(ComboService.press(p, p, IESkills.THUNDER_ACCELERATION, 0, 0) == ComboService.Result.PRIMED,
                "electric primer is order independent");
        helper.assertTrue(ComboService.press(p, p, IESkills.AIR_SLASH, 0, 0) == ComboService.Result.COMBINED, "wind triggers Severance");
        helper.assertTrue(Math.abs(data.telekinesis() - (data.stats().maxTelekinesis() - 18)) < 0.001f, "pays the dash once");
        tickUntilRelease(helper, p, ComboService.SEVERANCE_MOTION, SlashProjectile.Kind.SEVERANCE);
        remove(helper, p);
    }

    @GameTest(template = "arena")
    public static void plasmaArmsARealSingleBladeHit(GameTestHelper helper) {
        ServerPlayer p = sword(helper);
        SwordData data = SwordFormService.data(p);
        data.learn(IESkills.THUNDER_ACCELERATION);
        data.learn(IESkills.FLAME_BLADE);
        helper.assertTrue(ComboService.press(p, p, IESkills.FLAME_BLADE, 0, 0) == ComboService.Result.PRIMED, "flame primer");
        helper.assertTrue(ComboService.press(p, p, IESkills.THUNDER_ACCELERATION, 0, 0) == ComboService.Result.COMBINED, "plasma armed");
        helper.assertTrue(ComboService.plasmaDamage(p) > 0, "arming provides a real damage bonus");
        var target = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, 2, 2, 2);
        target.setNoAi(true);
        ComboService.onBladeHit(p, p, target, new Vec3(0, 0, 1));
        helper.assertTrue(ComboService.plasmaDamage(p) == 0, "discharge consumes its charge");
        target.discard();
        remove(helper, p);
    }

    @GameTest(template = "empty")
    public static void contactRollStaysOnTheEdgeAcrossAllPlanes(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        for (ResourceLocation id : List.of(IEAttacks.SLASH_RIGHT, IEAttacks.SLASH_LEFT, IEAttacks.SLASH_OVERHEAD,
                IEAttacks.RISING, IEAttacks.SPIN, ComboService.TEMPEST_MOTION, ComboService.SEVERANCE_MOTION)) {
            AttackDefinition attack = IEAttacks.get(access, id);
            helper.assertTrue(attack != null, "defined " + id);
            for (float yaw : new float[]{0f, 90f, -135f}) for (float pitch : new float[]{-45f, 0f, 35f}) {
                for (float tick = attack.phases().hitStart() + 0.1f; tick < attack.phases().hitEnd(); tick += 0.21f) {
                    BladePose pose = BladePose.of(attack, tick, yaw, pitch);
                    Vec3 v = BladePose.tipVelocity(attack, tick, yaw, pitch);
                    Vec3 projected = v.subtract(pose.tipDirection().scale(v.dot(pose.tipDirection()))).normalize();
                    if (projected.lengthSqr() < 0.5) continue;
                    Vec3 edge = pose.point(Vec3.ZERO, BladePose.leadingEdge(attack), BladePose.EDGE_MID_Z)
                            .subtract(pose.point(Vec3.ZERO, BladePose.EDGE_MID_Z)).normalize();
                    helper.assertTrue(edge.dot(projected) > 0.995, id + " sharp edge leads at " + tick + " yaw " + yaw + " pitch " + pitch);
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "arena")
    public static void treeDebugAppliesAndReversesRealStats(GameTestHelper helper) {
        ServerPlayer p = sword(helper);
        SwordData data = SwordFormService.data(p);
        var initial = data.stats();
        helper.assertTrue(TreeDiagnostics.problems(p.registryAccess()).isEmpty(), "bundled tree validates");
        helper.assertTrue(TreeDiagnostics.unlockAll(p), "all nodes unlock");
        helper.assertTrue(data.stage() == 3 && SwordFormService.form(p).stage() == 3, "public model follows stage");
        helper.assertTrue(data.stats().maxTelekinesis() > initial.maxTelekinesis(), "endurance node modifies actual flight pool");
        helper.assertTrue(data.knows(IESkills.AIR_SLASH) && data.knows(IESkills.FLAME_BLADE), "abilities are actually learned");
        TreeDiagnostics.reset(p);
        helper.assertTrue(data.stage() == 1 && data.unlockedNodes().isEmpty(), "stage and passives reset together");
        helper.assertTrue(Math.abs(data.stats().maxTelekinesis() - initial.maxTelekinesis()) < 0.001f, "bonuses do not accumulate");
        remove(helper, p);
    }

    @GameTest(template = "empty")
    public static void everyImpactProfileLoadsFromTheDatapack(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        for (int i = 0; i <= ImpactLibrary.OVERDRIVE; i++) {
            var profile = ImpactLibrary.profile(access, ImpactLibrary.preset(i));
            helper.assertTrue(profile != null && profile.pattern() == i && profile.reducedStrength() < 0.8f,
                    "profile " + i + " loads with accessibility settings");
        }
        helper.succeed();
    }

    private static void tickUntilRelease(GameTestHelper helper, ServerPlayer p, ResourceLocation attack, SlashProjectile.Kind kind) {
        var phases = IEAttacks.get(p.registryAccess(), attack).phases();
        for (int i = 0; i <= phases.hitStart() + 2; i++) SwordCombat.tick(p);
        helper.assertTrue(AbilityService.projectiles(helper.getLevel()).stream().filter(projectile -> projectile.owner() == p
                && projectile.kind() == kind).count() == 1, "one distinct server projectile at the contact key");
    }

    private static ServerPlayer sword(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 pos = helper.absoluteVec(new Vec3(2.5, 2, 1.5));
        player.setPos(pos);
        SwordFormService.reincarnate(player);
        return player;
    }

    private static void remove(GameTestHelper helper, ServerPlayer player) {
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    private CombatSystemsGameTests() {}
}
