package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 2: what sword form does to a player. Mock players are not ticked by a connection, so tests call
 * {@link SwordFormRules#reconcile} where the game would call it every tick.
 */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class SwordFormGameTests {

    private static ServerPlayer survivalPlayer(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void done(GameTestHelper helper, ServerPlayer... players) {
        for (ServerPlayer p : players) helper.getLevel().getServer().getPlayerList().remove(p);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void swordFormResizesAndGrantsFlight(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        helper.assertTrue(!player.mayFly(), "survival player should not fly before reincarnating");

        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        helper.assertTrue(Math.abs(player.getBbHeight() - SwordFormRules.HEIGHT) < 1e-3, "sword height expected, got " + player.getBbHeight());
        helper.assertTrue(Math.abs(player.getBbWidth() - SwordFormRules.WIDTH) < 1e-3, "sword width expected, got " + player.getBbWidth());
        helper.assertTrue(player.mayFly() && player.getAbilities().flying, "sword should be flying");

        SwordFormService.revert(player);
        SwordFormRules.reconcile(player);
        helper.assertTrue(Math.abs(player.getBbHeight() - 1.8f) < 1e-3, "human height expected after revert, got " + player.getBbHeight());
        helper.assertTrue(!player.mayFly() && !player.getAbilities().flying, "flight should be removed after revert");
        done(helper, player);
    }

    @GameTest(template = "empty")
    public static void midAirRevertGivesSlowFalling(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        player.setOnGround(false);
        SwordFormService.revert(player);
        SwordFormRules.reconcile(player);
        helper.assertTrue(player.hasEffect(MobEffects.SLOW_FALLING), "mid-air revert should apply slow falling");
        done(helper, player);
    }

    @GameTest(template = "empty")
    public static void creativeFlightSurvivesRevert(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);
        SwordFormService.revert(player);
        SwordFormRules.reconcile(player);
        helper.assertTrue(player.mayFly(), "creative players keep their own flight after revert");
        done(helper, player);
    }

    @GameTest(template = "empty")
    public static void swordCannotBreakBlocks(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, Blocks.DIRT);
        BlockPos abs = helper.absolutePos(rel);

        SwordFormService.reincarnate(player);
        boolean broken = player.gameMode.destroyBlock(abs);
        helper.assertFalse(broken, "a sword should not break blocks");
        helper.assertBlockPresent(Blocks.DIRT, rel);

        SwordFormService.revert(player);
        helper.assertTrue(player.gameMode.destroyBlock(abs), "a human should break blocks again");
        done(helper, player);
    }

    @GameTest(template = "empty")
    public static void swordCannotDropItems(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        player.moveTo(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5)));
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));

        SwordFormService.reincarnate(player);
        player.drop(true);

        int held = player.getInventory().countItem(Items.DIAMOND);
        helper.assertTrue(held == 5, "all 5 diamonds should stay in the inventory, found " + held);
        AABB area = new AABB(player.blockPosition()).inflate(4);
        helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "no item entity should be dropped");
        done(helper, player);
    }

    @GameTest(template = "empty")
    public static void respawnedSwordIsResized(GameTestHelper helper) {
        ServerPlayer player = survivalPlayer(helper);
        SwordFormService.reincarnate(player);
        SwordFormRules.reconcile(player);

        ServerPlayer respawned = helper.getLevel().getServer().getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        SwordFormRules.reconcile(respawned);
        helper.assertTrue(SwordFormService.isSword(respawned), "should respawn as a sword");
        helper.assertTrue(Math.abs(respawned.getBbHeight() - SwordFormRules.HEIGHT) < 1e-3, "respawned sword should be resized, got " + respawned.getBbHeight());
        helper.assertTrue(respawned.mayFly(), "respawned sword should fly");
        done(helper, respawned);
    }
}
