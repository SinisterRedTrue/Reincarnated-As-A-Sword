package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.ResourceRules;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 5: resource regen/drain rules, boost paid with telekinesis, hunger and air frozen. */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class ResourceGameTests {
    private static final double CRUISE = 0.6, BOOST = 1.4;

    @GameTest(template = "empty")
    public static void resourceRulesDrainAndRegen(GameTestHelper helper) {
        SwordData d = new SwordData();
        d.refill();
        int boostTicks = 0;
        while (d.telekinesis() > 0 && boostTicks < 1000) { ResourceRules.tick(d, BOOST, true, false); boostTicks++; }
        helper.assertTrue(boostTicks >= 100 && boostTicks <= 160, "a full tank should boost 5-8 s, lasted " + boostTicks + " ticks");

        int hover = 0;
        while (d.telekinesis() < d.stats().maxTelekinesis() && hover < 2000) { ResourceRules.tick(d, 0, false, false); hover++; }
        d.setTelekinesis(0);
        int moving = 0;
        while (d.telekinesis() < d.stats().maxTelekinesis() && moving < 2000) { ResourceRules.tick(d, CRUISE, false, false); moving++; }
        helper.assertTrue(hover < moving, "hovering must regenerate telekinesis faster (" + hover + " vs " + moving + " ticks)");

        d.setMana(0);
        for (int i = 0; i < 40; i++) ResourceRules.tick(d, 0, false, true);
        helper.assertTrue(d.mana() == 0f, "mana must not regenerate while paused after a cast");
        for (int i = 0; i < 20; i++) ResourceRules.tick(d, 0, false, false);
        helper.assertTrue(Math.abs(d.mana() - d.stats().manaRegenPerSecond()) < 1e-3, "one second of mana regen, got " + d.mana());

        helper.assertFalse(ResourceRules.canBoost(5f, false), "a nearly empty tank must not start a boost");
        helper.assertTrue(ResourceRules.canBoost(5f, true), "a running boost continues until empty");
        helper.assertFalse(ResourceRules.canBoost(0f, true), "an empty tank stops the boost");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void boostDrainsTelekinesisAndServerCapsSpeedWhenEmpty(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        Vec3 start = helper.absoluteVec(new Vec3(1.5, 3, 1.5));
        player.teleportTo(start.x, start.y, start.z);
        FlightGuard.allowTeleport(player);
        SwordData data = SwordFormService.data(player);

        // Boost until the server corrects (the same order as SwordServerTick).
        int ticks = 0;
        float lowest = data.telekinesis();
        while (FlightGuard.corrections(player) == 0 && ticks < 400) {
            player.setPos(player.position().add(0, 0, BOOST));
            FlightGuard.check(player);
            SwordResources.tick(player);
            lowest = Math.min(lowest, data.telekinesis());
            ticks++;
        }
        helper.assertTrue(lowest == 0f, "boosting must drain telekinesis to 0, lowest " + lowest);
        helper.assertTrue(FlightGuard.corrections(player) > 0, "boost speed with an empty tank must be corrected");
        helper.assertTrue(ticks > 120, "a boost with a full tank must not be corrected early (tick " + ticks + ")");

        // Cruise is always allowed, and telekinesis comes back.
        int before = FlightGuard.corrections(player);
        FlightGuard.allowTeleport(player);
        for (int i = 0; i < 100; i++) {
            player.setPos(player.position().add(0, 0, CRUISE));
            FlightGuard.check(player);
            SwordResources.tick(player);
        }
        helper.assertTrue(FlightGuard.corrections(player) == before, "cruise flight must never be corrected");
        helper.assertTrue(data.telekinesis() > 30f, "telekinesis must regenerate while cruising, got " + data.telekinesis());
        helper.assertFalse(SwordResources.isBoosting(player), "cruise must not count as boosting");

        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void swordFormFreezesHungerAndAir(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        SwordFormService.reincarnate(player);
        player.getFoodData().setFoodLevel(10);
        player.getFoodData().addExhaustion(3.9f);
        player.setAirSupply(5);
        SwordFormRules.reconcile(player);
        helper.assertTrue(player.getFoodData().getExhaustionLevel() == 0f, "exhaustion must not build up in sword form");
        helper.assertTrue(player.getFoodData().getFoodLevel() == 10, "hunger is frozen, not refilled");
        helper.assertTrue(player.getAirSupply() == player.getMaxAirSupply(), "a sword does not drown");
        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }
}
