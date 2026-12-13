package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.IEDamageTypes;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.resonance.BladeClash;
import com.intelligentevolution.resonance.ResonanceInput;
import com.intelligentevolution.resonance.ResonanceInput.Action;
import com.intelligentevolution.resonance.ResonanceService;
import com.intelligentevolution.resonance.ResonanceStatus;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.skill.SlashProjectile;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class ResonanceGameTests {
    @GameTest(template = "arena")
    public static void consentCarryCastReleaseAndLogout(GameTestHelper h) {
        ServerPlayer wielder = player(h, new Vec3(4.5, 2, 5), false);
        ServerPlayer sword = player(h, new Vec3(4.5, 2, 7), true);
        ResonanceService.setWielder(wielder, true);
        h.assertFalse(ResonanceService.accept(sword, wielder), "an unsolicited acceptance must fail");
        h.assertTrue(ResonanceService.invite(wielder, sword), "wielder can invite a nearby sword");
        h.assertTrue(ResonanceService.accept(sword, wielder), "sword can accept the invitation");
        h.assertTrue(ResonanceService.bonded(wielder, sword), "bond is shared");
        SwordFormService.data(sword).learn(IESkills.FLAME_BLADE);
        press(wielder, Action.GRIP, 0);
        h.runAfterDelay(9, () -> {
            ResonanceService.tick(wielder);
            h.assertTrue(sword.getVehicle() == wielder && ResonanceService.status(sword).has(ResonanceStatus.HELD),
                    "recall should make the Sword player a passenger");
            h.assertTrue(AbilityService.use(sword, 0, 0, 0) == AbilityService.Result.OK,
                    "the held Sword can cast its own equipped magic");
            press(sword, Action.RELEASE, 0);
            h.assertFalse(sword.isPassenger(), "the Sword can release without the Wielder");
            h.assertTrue(SwordFormService.data(sword).knows(IESkills.FLAME_BLADE), "casting and release preserve progression");
            sword.serverLevel().getServer().getPlayerList().remove(sword);
            h.assertFalse(ResonanceService.bonded(wielder, sword), "logout clears both ends of a live bond");
            h.succeed();
        });
    }

    @GameTest(template = "arena", timeoutTicks = 140)
    public static void infusionCounterOverdriveAndDeath(GameTestHelper h) {
        ServerPlayer wielder = player(h, new Vec3(4.5, 2, 5), false);
        ServerPlayer sword = player(h, new Vec3(5.5, 2, 5), true);
        h.assertTrue(bond(wielder, sword), "test partnership");
        SwordFormService.data(sword).learn(IESkills.AIR_SLASH);
        Husk attacker = h.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(4.5, 2, 8));
        attacker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(160);
        attacker.setHealth(160);
        press(sword, Action.INFUSE, 0);
        h.assertTrue(ResonanceService.status(wielder).has(ResonanceStatus.INFUSED), "learned Air Slash can be shared");
        attacker.hurt(wielder.damageSources().playerAttack(wielder), 2f);
        h.assertTrue(attacker.getHealth() < 158f, "a landed infused strike gets bonus damage");
        h.assertFalse(ResonanceService.status(wielder).has(ResonanceStatus.INFUSED), "a successful strike consumes infusion");
        h.assertTrue(ResonanceService.status(sword).meter() > 0, "infusion advances the shared meter");
        var assist = new SwordCombat.HitSpec(1f, IEDamageTypes.SWORD_MAGIC, 0, 0, 0, SwordCombat.TIER_NONE, 0, false, -1);
        for (int i = 1; i <= 20; i++) {
            h.runAfterDelay(60 + i, () -> SwordCombat.applyHit(sword, attacker, assist, new Vec3(0, 0, 1)));
        }
        h.runAfterDelay(71, () -> {
            h.assertTrue(ResonanceService.status(wielder).meter() >= 50, "partner assists unlock Synchronized");
            Vec3 launch = wielder.position().add(0.5, 0.6, 1.0);
            sword.moveTo(launch.x, launch.y, launch.z, 0, 0);
            com.intelligentevolution.sword.flight.FlightGuard.allowTeleport(sword);
            attacker.setPos(wielder.position().add(0, 0, 2.8));
            press(wielder, Action.PARRY, 0);
            float health = wielder.getHealth();
            wielder.hurt(attacker.damageSources().mobAttack(attacker), 5f);
            h.assertTrue(wielder.getHealth() == health, "front-facing parry deflects incoming damage");
            ResonanceStatus prompt = ResonanceService.status(sword);
            h.assertTrue(prompt.prompt() == ResonanceStatus.COUNTER, "successful parry prompts the Sword");
            h.assertTrue(sword.hasLineOfSight(attacker), "counter fixture keeps the parried target in line of sight");
            press(sword, Action.COUNTER, prompt.token());
            h.assertTrue(AbilityService.projectiles(h.getLevel()).stream().anyMatch(p -> p.kind() == SlashProjectile.Kind.RESONANT),
                    "Sword response launches the cooperative crescent");
        });
        h.runAfterDelay(84, () -> {
            h.assertTrue(ResonanceService.status(wielder).meter() == 100, "cooperation caps meter at 100");
            press(wielder, Action.OVERDRIVE, 0);
            h.assertFalse(ResonanceService.overdrive(wielder), "one confirmation cannot activate Overdrive");
            press(sword, Action.OVERDRIVE, 0);
            h.assertTrue(ResonanceService.overdrive(wielder) && ResonanceService.overdrive(sword), "Overdrive activates for both");
            wielder.kill();
            h.assertFalse(ResonanceService.bonded(wielder, sword), "death removes carry and shared effects");
            h.assertFalse(ResonanceService.overdrive(sword), "death ends the partner's Overdrive");
            h.assertTrue(SwordFormService.data(sword).knows(IESkills.AIR_SLASH), "bond cleanup preserves Sword progression");
            ServerPlayer respawned = h.getLevel().getServer().getPlayerList().respawn(
                    wielder, false, Entity.RemovalReason.KILLED);
            h.assertTrue(ResonanceService.isWielder(respawned), "Wielder selection survives respawn");
            h.assertTrue(ResonanceService.status(respawned).partner().isEmpty(), "respawn has no stale bond");
            h.succeed();
        });
    }

    @GameTest(template = "arena")
    public static void bladeContactChoicesAndCooldown(GameTestHelper h) {
        ServerPlayer a = player(h, new Vec3(5, 2, 8), true);
        ServerPlayer b = player(h, new Vec3(5, 2, 16), true);
        var server = h.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        AttackDefinition def = IEAttacks.get(h.getLevel().registryAccess(), IEAttacks.THRUST);
        int hit = def.phases().hitStart() + 1;
        SwordCombat.state(a).machine().force(IEAttacks.THRUST, def, -90, 0, hit);
        SwordCombat.state(b).machine().force(IEAttacks.THRUST, def, 90, 0, hit);
        h.assertFalse(BladeClash.tryContact(a), "active but separated blades do not clash");
        Vec3 centreA = BladePose.of(def, hit, -90, 0).hitbox(a.position()).centre();
        Vec3 centreB = BladePose.of(def, hit, 90, 0).hitbox(Vec3.ZERO).centre();
        Vec3 bp = centreA.subtract(centreB);
        b.moveTo(bp.x, bp.y, bp.z, 90, 0);
        h.assertTrue(BladeClash.tryContact(a), "actual oriented blade contact starts a clash");
        ResonanceStatus prompt = ResonanceService.status(a);
        h.assertTrue(prompt.prompt() == ResonanceStatus.CLASH && ResonanceService.status(b).token() == prompt.token(),
                "both players receive the same input window");
        h.assertTrue(BladeClash.outcome(Action.FORCE, Action.FEINT) == 1
                && BladeClash.outcome(Action.DUEL_COUNTER, Action.FORCE) == 1
                && BladeClash.outcome(Action.FEINT, Action.DUEL_COUNTER) == 1, "all three response matchups");
        press(a, Action.FORCE, prompt.token());
        press(b, Action.DUEL_COUNTER, prompt.token());
        h.runAfterDelay(15, () -> {
            try {
                ResonanceService.tick(a);
                h.assertTrue(ResonanceService.status(a).prompt() == ResonanceStatus.NONE, "clash resolves without another input");
                h.assertTrue(ResonanceService.locked(a) && !ResonanceService.locked(b), "Counter beats Force and staggers the loser");
                SwordCombat.state(a).machine().force(IEAttacks.THRUST, def, -90, 0, hit);
                SwordCombat.state(b).machine().force(IEAttacks.THRUST, def, 90, 0, hit);
                h.assertFalse(BladeClash.tryContact(a), "same fighters cannot immediately trigger another clash");
                h.succeed();
            } finally {
                server.setPvpAllowed(pvp);
            }
        });
    }

    @GameTest(template = "arena")
    public static void wielderStepAndRushSpendStamina(GameTestHelper h) {
        ServerPlayer p = player(h, new Vec3(5, 2, 6), false);
        ResonanceService.setWielder(p, true);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        press(p, Action.STEP, 0);
        int afterStep = ResonanceService.status(p).stamina();
        h.assertTrue(afterStep < 100, "Phantom Step spends stamina");
        press(p, Action.RUSH, 0);
        h.assertTrue(ResonanceService.status(p).stamina() == afterStep, "cannot stack rush onto the same step");
        h.runAfterDelay(16, () -> {
            int beforeRush = ResonanceService.status(p).stamina();
            press(p, Action.RUSH, 0);
            h.assertTrue(ResonanceService.status(p).stamina() < beforeRush, "Blade Rush starts after step recovery");
            h.succeed();
        });
    }

    private static boolean bond(ServerPlayer wielder, ServerPlayer sword) {
        ResonanceService.setWielder(wielder, true);
        return ResonanceService.invite(wielder, sword) && ResonanceService.accept(sword, wielder);
    }

    @GameTest(template = "arena", timeoutTicks = 140)
    public static void sharingWardAndConsensualLaunchUseTheOwnersResources(GameTestHelper h) {
        ServerPlayer wielder = player(h, new Vec3(4.5, 2, 5), false);
        ServerPlayer sword = player(h, new Vec3(4.5, 2, 6), true);
        h.assertTrue(bond(wielder, sword), "paired, ready to recall");
        var data = SwordFormService.data(sword);
        data.learn(IESkills.AIR_SLASH);
        press(wielder, Action.GRIP, 0);
        h.runAfterDelay(63, () -> {
            ResonanceService.tick(wielder);
            h.assertTrue(ResonanceService.heldSword(wielder) == sword, "the participants are held");
            h.assertFalse(ResonanceService.share(wielder, 0), "the Wielder cannot grant themselves magic");
            h.assertTrue(ResonanceService.share(sword, 0), "Sword grants its own equipped learned skill");
            float mana = data.mana();
            press(wielder, Action.SHARED_1, 0);
            h.assertTrue(data.mana() < mana, "the Wielder pays only from Sword's mana");
            h.assertTrue(AbilityService.use(sword, 0, 0, 0) == AbilityService.Result.COOLDOWN,
                    "the same spell shares a single cooldown");
            press(sword, Action.WARD, 0);
            h.assertTrue(ResonanceService.status(wielder).has(ResonanceStatus.WARDED), "barrier active");
            Husk attacker = h.spawnWithNoFreeWill(EntityType.HUSK, new Vec3(4.5, 2, 7));
            float health = wielder.getHealth();
            wielder.hurt(wielder.damageSources().mobAttack(attacker), 3f);
            h.assertTrue(wielder.getHealth() == health, "ward intercepts a hit without a parry");
            attacker.discard();
        });
        h.runAfterDelay(67, () -> {
            press(wielder, Action.LAUNCH, 0);
            h.assertTrue(ResonanceService.status(sword).prompt() == ResonanceStatus.LAUNCH, "Sword receives launch invitation");
            press(sword, Action.ACCEPT_LAUNCH, -1);
            h.assertTrue(sword.getVehicle() == wielder, "wrong or stale consent leaves Sword in hand");
        });
        h.runAfterDelay(69, () -> {
            float focus = data.telekinesis();
            press(sword, Action.ACCEPT_LAUNCH, ResonanceService.status(sword).token());
            h.assertFalse(sword.isPassenger(), "correct consent releases Sword");
            h.assertTrue(data.telekinesis() < focus && sword.getDeltaMovement().length() > 0.9, "launch pays for real momentum");
            h.assertTrue(ResonanceService.status(wielder).shared().isEmpty(), "shared slots expire immediately");
            h.assertTrue(data.knows(IESkills.AIR_SLASH), "learned spell stays on the Sword");
            h.succeed();
        });
    }

    private static void press(ServerPlayer p, Action action, int token) {
        ResonanceService.input(p, new ResonanceInput(action.ordinal(), token, 1, 0));
    }

    private static ServerPlayer player(GameTestHelper h, Vec3 relative, boolean sword) {
        ServerPlayer p = h.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        if (sword) {
            SwordFormService.reincarnate(p);
            SwordFormRules.reconcile(p);
        }
        Vec3 at = h.absoluteVec(relative);
        p.moveTo(at.x, at.y, at.z, 0, 0);
        return p;
    }
}
