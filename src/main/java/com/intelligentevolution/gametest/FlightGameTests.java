package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.flight.FlightModel;
import com.intelligentevolution.sword.flight.SpeedBudget;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 4: flight physics and the server speed guard. */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class FlightGameTests {
    private static final double CRUISE = 0.6, BOOST = 1.4;
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);

    @GameTest(template = "empty")
    public static void flightModelAcceleratesGlidesAndBoosts(GameTestHelper helper) {
        Vec3 v = Vec3.ZERO;
        int ticks = 0;
        while (v.length() < CRUISE - 1e-9 && ticks < 100) { v = FlightModel.step(v, FORWARD, false, CRUISE, BOOST); ticks++; }
        helper.assertTrue(ticks >= 8 && ticks <= 12, "cruise should take ~10 ticks to reach, took " + ticks);
        for (int i = 0; i < 20; i++) v = FlightModel.step(v, FORWARD, false, CRUISE, BOOST);
        helper.assertTrue(Math.abs(v.length() - CRUISE) < 1e-9, "cruise speed should hold at the cap, got " + v.length());

        for (int i = 0; i < 30; i++) v = FlightModel.step(v, FORWARD, true, CRUISE, BOOST);
        helper.assertTrue(Math.abs(v.length() - BOOST) < 1e-9, "boost should reach the boost cap, got " + v.length());

        int glide = 0;
        while (v.lengthSqr() > 0 && glide < 200) { v = FlightModel.step(v, Vec3.ZERO, false, CRUISE, BOOST); glide++; }
        helper.assertTrue(glide > 20 && glide < 60, "releasing input should glide to a stop in 1-3 s, took " + glide + " ticks");

        // Momentum: reversing at cruise passes through a slowdown instead of flipping instantly.
        v = FORWARD.scale(CRUISE);
        v = FlightModel.step(v, FORWARD.reverse(), false, CRUISE, BOOST);
        helper.assertTrue(v.z > 0.5, "one tick after reversing the sword should still move forward, z=" + v.z);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void speedBudgetAllowsJitterButNotSustainedSpeed(GameTestHelper helper) {
        double allowed = BOOST * 1.35;
        SpeedBudget budget = new SpeedBudget();
        for (int i = 0; i < 200; i++) helper.assertTrue(budget.consume(BOOST, allowed), "steady boost must pass (tick " + i + ")");

        budget.reset();
        // Jitter: nothing for 3 ticks, then 4 ticks of movement arrive at once.
        for (int i = 0; i < 3; i++) budget.consume(0, allowed);
        helper.assertTrue(budget.consume(BOOST * 4, allowed), "a burst of delayed packets must pass");

        budget.reset();
        int caught = -1;
        for (int i = 0; i < 100 && caught < 0; i++) if (!budget.consume(BOOST * 2, allowed)) caught = i;
        helper.assertTrue(caught >= 0 && caught < 30, "sustained 2x boost must be caught within 1.5 s, caught at " + caught);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void guardMovesSpeederBackAndIgnoresLegitFlight(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        Vec3 start = helper.absoluteVec(new Vec3(1.5, 3, 1.5));
        player.teleportTo(start.x, start.y, start.z);
        FlightGuard.allowTeleport(player);

        // Legit: 40 ticks at boost speed.
        Vec3 pos = start;
        for (int i = 0; i < 40; i++) {
            pos = pos.add(0, 0, BOOST);
            player.setPos(pos);
            FlightGuard.check(player);
        }
        helper.assertTrue(FlightGuard.corrections(player) == 0, "legit boost flight must not be corrected");

        // Cheat: 3x boost until caught.
        Vec3 lastLegit = pos;
        boolean caught = false;
        for (int i = 0; i < 40 && !caught; i++) {
            Vec3 before = player.position();
            player.setPos(before.add(0, 0, BOOST * 3));
            FlightGuard.check(player);
            caught = FlightGuard.corrections(player) > 0;
        }
        helper.assertTrue(caught, "3x boost must be corrected");
        helper.assertTrue(player.position().z < lastLegit.z + BOOST * 3 * 40, "corrected player must be moved back");

        // A teleport (event or allowTeleport) is not punished.
        int before = FlightGuard.corrections(player);
        FlightGuard.allowTeleport(player);
        player.setPos(player.position().add(500, 0, 0));
        FlightGuard.check(player);
        FlightGuard.check(player);
        helper.assertTrue(FlightGuard.corrections(player) == before, "teleports must not count as speeding");

        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void swordFlightZeroesVanillaFlyingSpeed(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        helper.assertTrue(player.getAbilities().getFlyingSpeed() == 0f, "vanilla flying speed must be 0 in sword form");
        SwordFormService.revert(player);
        SwordFormRules.reconcile(player);
        helper.assertTrue(player.getAbilities().getFlyingSpeed() == SwordFormRules.VANILLA_FLYING_SPEED,
                "vanilla flying speed must be restored, got " + player.getAbilities().getFlyingSpeed());
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }
}
