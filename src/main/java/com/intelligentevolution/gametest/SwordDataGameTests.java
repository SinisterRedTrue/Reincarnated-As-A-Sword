package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SkillProgress;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.serialization.JsonOps;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Phase 1: persistence, death survival and the /ie command skeleton. */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class SwordDataGameTests {
    private static final ResourceLocation TEST_SKILL = IntelligentEvolution.id("air_slash");
    private static final ResourceLocation BLAZE = ResourceLocation.withDefaultNamespace("blaze");

    /** Fills a player's sword data with recognisable non-default values. */
    private static void populate(ServerPlayer player, long gameTime) {
        SwordFormService.reincarnate(player);
        SwordData data = SwordFormService.data(player);
        data.setLevel(7);
        data.addEvolutionXp(321);
        data.learn(TEST_SKILL);
        data.setSkillProgress(TEST_SKILL, new SkillProgress(3, 45));
        data.setMana(42.5f);
        data.startCooldown(TEST_SKILL, gameTime, 200);
        data.recordAbsorption(BLAZE);
        data.recordAbsorption(BLAZE);
    }

    private static void assertPopulated(GameTestHelper helper, ServerPlayer player, String when) {
        SwordData data = SwordFormService.data(player);
        helper.assertTrue(SwordFormService.isSword(player), when + ": should still be a sword");
        helper.assertTrue(data.level() == 7, when + ": level 7 expected, got " + data.level());
        helper.assertTrue(data.evolutionXp() == 321, when + ": evolution xp 321 expected");
        helper.assertTrue(data.knows(TEST_SKILL), when + ": skill missing");
        SkillProgress progress = data.progress(TEST_SKILL);
        helper.assertTrue(progress != null && progress.level() == 3 && progress.xp() == 45, when + ": skill progress wrong");
        helper.assertTrue(TEST_SKILL.equals(data.equipped(0)), when + ": skill should be auto-equipped in slot 0");
        helper.assertTrue(Math.abs(data.mana() - 42.5f) < 0.001f, when + ": mana 42.5 expected, got " + data.mana());
        helper.assertTrue(data.absorbedCount(BLAZE) == 2, when + ": absorbed blaze count 2 expected");
    }

    @GameTest(template = "empty")
    public static void swordDataSurvivesSaveAndLoad(GameTestHelper helper) {
        ServerPlayer original = helper.makeMockServerPlayerInLevel();
        populate(original, helper.getLevel().getGameTime());
        CompoundTag saved = original.saveWithoutId(new CompoundTag());

        ServerPlayer reloaded = helper.makeMockServerPlayerInLevel();
        reloaded.load(saved);
        assertPopulated(helper, reloaded, "after save/load");
        helper.assertTrue(SwordFormService.data(reloaded).isOnCooldown(TEST_SKILL, helper.getLevel().getGameTime()),
                "cooldown should survive save/load");

        helper.getLevel().getServer().getPlayerList().remove(original);
        helper.getLevel().getServer().getPlayerList().remove(reloaded);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void swordDataSurvivesDeath(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        populate(player, helper.getLevel().getGameTime());

        ServerPlayer respawned = helper.getLevel().getServer().getPlayerList()
                .respawn(player, false, Entity.RemovalReason.KILLED);
        helper.assertTrue(respawned != player, "respawn should create a new player entity");
        assertPopulated(helper, respawned, "after death");

        helper.getLevel().getServer().getPlayerList().remove(respawned);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void commandsReincarnateRevertReset(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        var commands = helper.getLevel().getServer().getCommands();
        var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();

        commands.performPrefixedCommand(source, "ie reincarnate");
        helper.assertTrue(SwordFormService.isSword(player), "/ie reincarnate should make the player a sword");

        SwordFormService.data(player).setLevel(5);
        commands.performPrefixedCommand(source, "ie revert");
        helper.assertFalse(SwordFormService.isSword(player), "/ie revert should restore human form");
        helper.assertTrue(SwordFormService.data(player).level() == 5, "revert must keep progression");

        commands.performPrefixedCommand(source, "ie data dump");
        commands.performPrefixedCommand(source, "ie data reset");
        helper.assertTrue(SwordFormService.data(player).level() == 1, "/ie data reset should wipe progression");

        helper.getLevel().getServer().getPlayerList().remove(player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void oldOrPartialSaveDataLoadsWithDefaults(GameTestHelper helper) {
        // A save from a future-trimmed or older layout: only a level field. Everything else must default sanely.
        var json = com.google.gson.JsonParser.parseString("{\"level\": 4, \"equipped\": [\"intelligent_evolution:air_slash\"]}");
        SwordData data = SwordData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        helper.assertTrue(data.level() == 4, "level should load");
        helper.assertTrue(data.mana() == data.stats().maxMana(), "missing mana should default to full");
        helper.assertTrue(data.equipped(1) == null && data.equipped(2) == null, "short equip list should pad to 3 empty slots");
        helper.succeed();
    }

    private SwordDataGameTests() {}
}
