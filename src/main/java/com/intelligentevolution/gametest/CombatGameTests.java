package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.AttackStateMachine;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.combat.Poise;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.registry.IEEffects;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Phase 6: blade geometry, attack data, buffering/combos, contact-frame damage, whiffs, shared targets, poise. */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class CombatGameTests {

    @GameTest(template = "empty")
    public static void orientedBoxSeparatingAxis(GameTestHelper helper) {
        double s = Math.sqrt(0.5);
        // A 2-block long, thin box along the +X+Z diagonal.
        OrientedBox diag = new OrientedBox(Vec3.ZERO, new Vec3(s, 0, s), new Vec3(0, 1, 0), new Vec3(-s, 0, s), 1.0, 0.1, 0.1);
        helper.assertTrue(diag.intersects(new AABB(0.65, -0.1, 0.65, 0.85, 0.1, 0.85)), "box on the diagonal must hit");
        helper.assertFalse(diag.intersects(new AABB(0.65, -0.1, -0.85, 0.85, 0.1, -0.65)), "box on the other diagonal must miss");
        // Inside the axis-aligned bounds but outside the rotated box: only the oriented test can tell.
        helper.assertTrue(diag.bounds().intersects(new AABB(0.55, -0.1, -0.05, 0.65, 0.1, 0.05)), "AABB broad phase overlaps");
        helper.assertFalse(diag.intersects(new AABB(0.55, -0.1, -0.05, 0.65, 0.1, 0.05)), "oriented test rejects it");
        helper.assertFalse(diag.intersects(new AABB(-0.1, 0.3, -0.1, 0.1, 0.5, 0.1)), "box above must miss");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void attackDefinitionsLoadAndChain(GameTestHelper helper) {
        RegistryAccess access = helper.getLevel().registryAccess();
        for (ResourceLocation id : List.of(IEAttacks.SLASH_RIGHT, IEAttacks.SLASH_LEFT, IEAttacks.SLASH_OVERHEAD, IEAttacks.THRUST, IEAttacks.LUNGE)) {
            AttackDefinition def = IEAttacks.get(access, id);
            helper.assertTrue(def != null, "attack " + id + " must load from the datapack registry");
            helper.assertTrue(def.phases().hitStart() > 2, id + ": hit window must not open at the start");
            helper.assertTrue(def.phases().hitEnd() < def.totalTicks(), id + ": recovery must follow the hit window");
        }
        helper.assertTrue(IEAttacks.get(access, IEAttacks.SLASH_RIGHT).next().orElseThrow().equals(IEAttacks.SLASH_LEFT), "right → left");
        helper.assertTrue(IEAttacks.get(access, IEAttacks.SLASH_LEFT).next().orElseThrow().equals(IEAttacks.SLASH_OVERHEAD), "left → overhead");
        helper.assertTrue(IEAttacks.get(access, IEAttacks.SLASH_OVERHEAD).next().isEmpty(), "overhead ends the chain");
        helper.assertTrue(IEAttacks.get(access, IEAttacks.LUNGE).telekinesisCost() > 0, "the lunge costs telekinesis");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void edgeAlignmentAcrossTheNewCuts(GameTestHelper helper) {
        RegistryAccess access = helper.getLevel().registryAccess();
        for (ResourceLocation id : List.of(IEAttacks.SLASH_RIGHT, IEAttacks.SLASH_LEFT, IEAttacks.RISING,
                IEAttacks.SLASH_OVERHEAD, IEAttacks.SPIN)) {
            AttackDefinition attack = IEAttacks.get(access, id);
            float start = attack.phases().hitStart();
            float end = attack.phases().hitEnd();
            for (float tick = start + 0.3f; tick < end - 0.2f; tick += 0.4f) {
                BladePose blade = BladePose.of(attack, tick, 0, 0);
                Vec3 velocity = BladePose.of(attack, tick + 0.10f, 0, 0).point(Vec3.ZERO, BladePose.TIP_Z)
                        .subtract(BladePose.of(attack, tick - 0.10f, 0, 0).point(Vec3.ZERO, BladePose.TIP_Z)).normalize();
                Vec3 edge = blade.hitbox(Vec3.ZERO).axisX().scale(Math.signum(BladePose.leadingEdge(attack)));
                helper.assertTrue(velocity.dot(edge) > 0.86, id + " leads with its cutting edge at tick " + tick);
                if (id.equals(IEAttacks.SLASH_RIGHT) || id.equals(IEAttacks.SLASH_LEFT))
                    helper.assertTrue(Math.abs(velocity.y) < 0.001, id + " travels on a horizontal plane");
            }
            double change = BladePose.of(attack, end, 0, 0).offset().y - BladePose.of(attack, start, 0, 0).offset().y;
            if (id.equals(IEAttacks.RISING)) helper.assertTrue(change > 1, "rising slash climbs");
            if (id.equals(IEAttacks.SLASH_OVERHEAD)) helper.assertTrue(change < -1, "descending slash drops");
            if (id.equals(IEAttacks.SPIN))
                helper.assertTrue(attack.sample(end).angle() - attack.sample(start).angle() >= 360, "a full powered rotation");
        }
        helper.succeed();
    }

    private static AttackStateMachine.Rules rules(RegistryAccess access) {
        return new AttackStateMachine.Rules() {
            @Override
            public @Nullable AttackDefinition get(ResourceLocation id) {
                return IEAttacks.get(access, id);
            }

            @Override
            public boolean canStart(ResourceLocation id, AttackDefinition def) {
                return true;
            }
        };
    }

    /** Ticks the machine until something starts (or the limit), returning the started id or null. */
    private static @Nullable ResourceLocation runUntilStart(AttackStateMachine m, AttackStateMachine.Rules rules, int limit) {
        for (int i = 0; i < limit; i++) {
            AttackStateMachine.Started s = m.tick(rules);
            if (s != null) return s.id();
        }
        return null;
    }

    @GameTest(template = "empty")
    public static void inputBufferAndComboChain(GameTestHelper helper) {
        AttackStateMachine.Rules rules = rules(helper.getLevel().registryAccess());
        AttackStateMachine m = new AttackStateMachine();
        AttackDefinition right = rules.get(IEAttacks.SLASH_RIGHT);

        m.queue(AttackKind.LIGHT, 0, 0);
        helper.assertTrue(IEAttacks.SLASH_RIGHT.equals(runUntilStart(m, rules, 1)), "first light is the right slash, on the next tick");

        // Mashing early is not buffered beyond 4 ticks: an input at tick 3 is gone by the cancel point.
        for (int i = 0; i < 3; i++) m.tick(rules);
        m.queue(AttackKind.LIGHT, 0, 0);
        int expire = right.cancelAfter() - m.tickInAttack();
        helper.assertTrue(runUntilStart(m, rules, expire) == null, "an early input must expire, not chain");

        // A press shortly before the cancel point is buffered and fires exactly at it.
        while (m.tickInAttack() < right.cancelAfter() - 3) m.tick(rules);
        m.queue(AttackKind.LIGHT, 0, 0);
        helper.assertTrue(IEAttacks.SLASH_LEFT.equals(runUntilStart(m, rules, 3)), "buffered input chains into the left slash");

        // Let the left slash end, wait inside its combo window, then continue to the overhead.
        while (m.active()) m.tick(rules);
        for (int i = 0; i < 3; i++) m.tick(rules);
        m.queue(AttackKind.LIGHT, 0, 0);
        helper.assertTrue(IEAttacks.SLASH_OVERHEAD.equals(runUntilStart(m, rules, 1)), "inside the combo window the chain continues");

        // Overhead ends the chain; waiting out the window also restarts it.
        while (m.active()) m.tick(rules);
        m.queue(AttackKind.LIGHT, 0, 0);
        helper.assertTrue(IEAttacks.SLASH_RIGHT.equals(runUntilStart(m, rules, 1)), "after the overhead the chain restarts");
        while (m.active()) m.tick(rules);
        for (int i = 0; i < 30; i++) m.tick(rules);
        m.queue(AttackKind.LIGHT, 0, 0);
        helper.assertTrue(IEAttacks.SLASH_RIGHT.equals(runUntilStart(m, rules, 1)), "after the combo window the chain restarts");

        while (m.tickInAttack() < right.cancelAfter() - 2) m.tick(rules);
        m.queue(AttackKind.HEAVY, 0, 0);
        helper.assertTrue(IEAttacks.THRUST.equals(runUntilStart(m, rules, 3)), "heavy input cancels the slash's recovery into the thrust");
        helper.succeed();
    }

    private static ServerPlayer sword(GameTestHelper helper, Vec3 relPos, float yaw) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        Vec3 p = helper.absoluteVec(relPos);
        player.moveTo(p.x, p.y, p.z, yaw, 0);
        return player;
    }

    private static Husk target(GameTestHelper helper, Vec3 relPos) {
        Husk husk = helper.spawnWithNoFreeWill(EntityType.HUSK, relPos);
        husk.setPos(helper.absoluteVec(relPos));
        return husk;
    }

    private static void remove(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer p : players) helper.getLevel().getServer().getPlayerList().remove(p);
    }

    @GameTest(template = "empty")
    public static void slashDamagesOnContactNotAtStart(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f); // yaw 0 faces +Z
        Husk husk = target(helper, new Vec3(1.5, 2, 3.3));
        AttackDefinition def = IEAttacks.get(helper.getLevel().registryAccess(), IEAttacks.SLASH_RIGHT);
        float full = husk.getHealth();

        SwordCombat.onInput(player, AttackKind.LIGHT, 0f, 0f);
        int damagedAt = -1;
        for (int i = 0; i < def.totalTicks() + 2 && damagedAt < 0; i++) {
            SwordCombat.tick(player);
            if (husk.getHealth() < full) damagedAt = SwordCombat.state(player).machine().tickInAttack();
        }
        helper.assertTrue(damagedAt > 0, "the slash must hit a husk 1.8 blocks ahead");
        helper.assertTrue(def.inHitWindow(damagedAt), "damage must land inside the hit window, landed at tick " + damagedAt
                + " (window " + (def.phases().hitStart() + 1) + ".." + def.phases().hitEnd() + ")");
        helper.assertTrue(full - husk.getHealth() >= def.damage() * 0.9f, "full slash damage (less the husk's armour) expected, got " + (full - husk.getHealth()));

        // Each swing hits a target once.
        float after = husk.getHealth();
        while (SwordCombat.state(player).machine().active()) SwordCombat.tick(player);
        helper.assertTrue(husk.getHealth() == after, "one swing must hit a target only once");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void missWhiffsCleanly(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 3.5), 0f);
        Husk behind = target(helper, new Vec3(1.5, 2, 1.2));   // 2.3 blocks behind
        Husk farAhead = target(helper, new Vec3(1.5, 2, 7.0)); // 3.5 blocks ahead, out of reach
        SwordCombat.onInput(player, AttackKind.LIGHT, 0f, 0f);
        for (int i = 0; i < 30; i++) SwordCombat.tick(player);
        helper.assertTrue(behind.getHealth() == behind.getMaxHealth(), "a target behind the sword must not be hit");
        helper.assertTrue(farAhead.getHealth() == farAhead.getMaxHealth(), "a target out of reach must not be hit");
        helper.assertTrue(SwordCombat.state(player).hitsLanded() == 0, "no hits counted on a whiff");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoSwordsHitTheSameMobInTheSameTick(GameTestHelper helper) {
        Husk husk = target(helper, new Vec3(2.5, 2, 2.5));
        ServerPlayer a = sword(helper, new Vec3(2.5, 2, 0.7), 0f);     // south of it, facing +Z
        ServerPlayer b = sword(helper, new Vec3(2.5, 2, 4.3), 180f);   // north of it, facing -Z
        float full = husk.getHealth();
        SwordCombat.onInput(a, AttackKind.LIGHT, 0f, 0f);
        SwordCombat.onInput(b, AttackKind.LIGHT, 180f, 0f);
        for (int i = 0; i < 25; i++) {
            SwordCombat.tick(a);
            SwordCombat.tick(b);
        }
        helper.assertTrue(SwordCombat.state(a).hitsLanded() == 1 && SwordCombat.state(b).hitsLanded() == 1,
                "both swords must register their hit (" + SwordCombat.state(a).hitsLanded() + ", " + SwordCombat.state(b).hitsLanded() + ")");
        helper.assertTrue(full - husk.getHealth() >= 9f, "both hits must deal damage despite vanilla hurt cooldown, took " + (full - husk.getHealth()));
        remove(helper, a, b);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void brokenPoiseStaggersAndDisarms(GameTestHelper helper) {
        Husk husk = target(helper, new Vec3(1.5, 2, 1.5));
        ServerPlayer player = sword(helper, new Vec3(3.5, 2, 1.5), 90f);
        float max = Poise.max(husk);
        int hits = 0;
        while (!husk.hasEffect(IEEffects.STAGGERED) && hits < 20) {
            Poise.damage(husk, 6f, new Vec3(1, 0, 0));
            hits++;
        }
        helper.assertTrue(husk.hasEffect(IEEffects.STAGGERED), "poise damage must eventually stagger");
        helper.assertTrue(hits == (int) Math.ceil(max / 6f), "stagger after poise " + max + " is used up, took " + hits + " hits");
        helper.assertTrue(Poise.current(husk) == max, "poise refills after a stagger");
        float before = player.getHealth();
        boolean hurt = player.hurt(helper.getLevel().damageSources().mobAttack(husk), 3f);
        helper.assertFalse(hurt || player.getHealth() < before, "a staggered mob must not deal damage");
        remove(helper, player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lungeNeedsAndSpendsTelekinesis(GameTestHelper helper) {
        ServerPlayer player = sword(helper, new Vec3(1.5, 2, 1.5), 0f);
        AttackDefinition lunge = IEAttacks.get(helper.getLevel().registryAccess(), IEAttacks.LUNGE);
        SwordFormService.data(player).setTelekinesis(lunge.telekinesisCost() - 1);
        SwordCombat.onInput(player, AttackKind.LUNGE, 0f, 0f);
        SwordCombat.tick(player);
        helper.assertFalse(SwordCombat.state(player).machine().active(), "a lunge without enough telekinesis must not start");

        SwordFormService.data(player).setTelekinesis(100f);
        SwordCombat.onInput(player, AttackKind.LUNGE, 0f, 0f);
        SwordCombat.tick(player);
        helper.assertTrue(IEAttacks.LUNGE.equals(SwordCombat.state(player).machine().currentId()), "the lunge starts with telekinesis");
        helper.assertTrue(SwordFormService.data(player).telekinesis() == 100f - lunge.telekinesisCost(), "the lunge spends its cost");
        remove(helper, player);
        helper.succeed();
    }
}
