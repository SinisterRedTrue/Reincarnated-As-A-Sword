package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.dev.TestCubeEntity;
import com.intelligentevolution.registry.IEEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Server-side tests. Run headless with {@code gradlew runGameTestServer} (dedicated-server dist, so this also proves
 * no client-only class is touched by common code), or in-game with {@code /test runall}.
 */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class SmokeGameTests {

    /** GeckoLib animatable entity registers, spawns and ticks on a server without client classes. */
    @GameTest(template = "empty")
    public static void testCubeSpawnsAndTicks(GameTestHelper helper) {
        TestCubeEntity cube = helper.spawn(IEEntities.TEST_CUBE.get(), new BlockPos(1, 1, 1));
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(cube.isAlive(), "test cube should still be alive after 10 ticks");
            helper.assertTrue(cube.getAnimatableInstanceCache() != null, "GeckoLib instance cache missing");
            helper.succeed();
        });
    }

    private SmokeGameTests() {}
}
