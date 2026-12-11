package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.fx.FlashLimit;
import com.intelligentevolution.client.fx.HitStopClock;
import com.intelligentevolution.client.fx.ImpactArbiter;
import com.intelligentevolution.client.fx.Spring;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.network.HitConfirmedPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Phase 8: the logic behind hit feedback (tier upgrades, hit-stop clocks, camera springs, the impact-frame arbiter,
 * the hit payload). Drawing is checked by the capture run.
 */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class FxGameTests {

    @GameTest(template = "empty")
    public static void poiseBreakAndKillAreMajor(GameTestHelper helper) {
        helper.assertTrue(SwordCombat.effectiveTier(1, false, false) == 1, "light hit stays light");
        helper.assertTrue(SwordCombat.effectiveTier(2, false, false) == 2, "heavy hit stays heavy");
        helper.assertTrue(SwordCombat.effectiveTier(1, true, false) == 3, "poise break is major");
        helper.assertTrue(SwordCombat.effectiveTier(2, false, true) == 3, "kill is major");
        helper.assertTrue(SwordCombat.effectiveTier(0, false, false) == 0, "tier 0 gives no feedback");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hitStopFreezesThenCatchesUpContinuously(GameTestHelper helper) {
        HitStopClock c = new HitStopClock();
        c.freeze(2f);
        float lastEnd = Float.NaN;
        boolean sawCatchUp = false;
        for (int tick = 0; tick < 12; tick++) {
            c.tick();
            float start = c.visual(tick, 0f);
            if (!Float.isNaN(lastEnd)) {
                helper.assertTrue(Math.abs(start - lastEnd) < 1.0e-4f, "visual time continuous at tick " + tick
                        + " (" + lastEnd + " -> " + start + ")");
            }
            if (tick < 2) helper.assertTrue(c.scale() == 0f, "frozen during the first two intervals (" + c.scale() + ")");
            if (c.scale() > 1f) sawCatchUp = true;
            helper.assertTrue(c.scale() <= 1f + HitStopClock.MAX_CATCHUP + 1.0e-5f, "catch-up speed is capped");
            lastEnd = c.visual(tick, 1f);
        }
        helper.assertTrue(sawCatchUp, "the clock catches up after the freeze");
        helper.assertTrue(c.lag() == 0f && c.idle(), "lag gone and clock idle after catching up (lag " + c.lag() + ")");
        helper.assertTrue(Math.abs(c.visual(20, 0.5f) - 20.5f) < 1.0e-5f, "back in step with gameplay time");

        HitStopClock partial = new HitStopClock();
        partial.freeze(2f / 3f); // 2 frames at 60 fps
        partial.tick();
        helper.assertTrue(Math.abs(partial.scale() - 1f / 3f) < 1.0e-4f, "a 2-frame stop slows one interval to a third");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void cameraSpringKicksOvershootsAndSettles(GameTestHelper helper) {
        Spring s = new Spring(4.5f, 0.45f);
        s.kick(2f);
        float max = 0f, min = 0f;
        for (int frame = 0; frame < 120; frame++) { // 2 s at 60 fps
            s.update(1f / 60f);
            max = Math.max(max, s.value());
            min = Math.min(min, s.value());
        }
        helper.assertTrue(max > 1.6f && max < 2.4f, "first peak near the requested 2 deg (" + max + ")");
        helper.assertTrue(min < -0.1f, "slight counter-motion after the peak (" + min + ")");
        helper.assertTrue(-min < max * 0.5f, "counter-motion smaller than the kick (" + min + ")");
        helper.assertTrue(s.atRest(), "settled within 2 s (" + s.value() + ")");

        Spring coarse = new Spring(4.5f, 0.45f), fine = new Spring(4.5f, 0.45f);
        coarse.kick(1f);
        fine.kick(1f);
        for (int i = 0; i < 6; i++) coarse.update(1f / 30f);
        for (int i = 0; i < 24; i++) fine.update(1f / 120f);
        helper.assertTrue(Math.abs(coarse.value() - fine.value()) < 1.0e-3f, "frame-rate independent");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void impactFramesNeverStackAndMajorWins(GameTestHelper helper) {
        ImpactArbiter a = new ImpactArbiter();
        helper.assertTrue(a.poll(0, false) == null, "nothing requested, nothing plays");
        a.offer(req(2));
        a.offer(req(3));
        a.offer(req(1));
        ImpactArbiter.Request first = a.poll(1000, false);
        helper.assertTrue(first != null && first.tier() == 3, "highest tier wins among same-frame requests");
        a.offer(req(3));
        helper.assertTrue(a.poll(1100, true) == null, "no second frame while one is active");
        a.offer(req(3));
        helper.assertTrue(a.poll(1300, false) == null, "no frame within 400 ms of the last");
        helper.assertTrue(a.poll(1500, false) == null, "a dropped request does not play late");
        a.offer(req(3));
        helper.assertTrue(a.poll(1400, false) != null, "plays again once 400 ms have passed");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void hitPayloadRoundTrip(GameTestHelper helper) {
        HitConfirmedPayload p = new HitConfirmedPayload(12, 345, 3, new Vec3(1.25, -60.5, 8.75), new Vec3(0, 0.5, 0.75),
                HitConfirmedPayload.STAGGER | HitConfirmedPayload.KILL);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        HitConfirmedPayload.STREAM_CODEC.encode(buf, p);
        HitConfirmedPayload q = HitConfirmedPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(p.equals(q), "payload survives encode/decode: " + q);
        helper.assertTrue(q.has(HitConfirmedPayload.STAGGER) && q.has(HitConfirmedPayload.KILL)
                && !q.has(HitConfirmedPayload.CRIT), "flags");
        helper.succeed();
    }

    private static ImpactArbiter.Request req(int tier) {
        return new ImpactArbiter.Request(tier, 0, 1, 2, 0, 0, 0, 1, 0, 0);
    }

    private FxGameTests() {}

    @GameTest(template = "empty")
    public static void reducedFlashingCompressesOnlyBrightPeaks(GameTestHelper helper) {
        helper.assertTrue(FlashLimit.soften(4f, false) == 4f, "off: untouched");
        helper.assertTrue(FlashLimit.soften(0.8f, true) == 0.8f, "ordinary glow untouched");
        helper.assertTrue(FlashLimit.soften(1f, true) == 1f, "knee untouched");
        float lightning = FlashLimit.soften(4f, true);
        helper.assertTrue(Math.abs(lightning - 2.05f) < 1e-4, "lightning peak 4 -> 2.05, got " + lightning);
        helper.assertTrue(FlashLimit.soften(3f, true) < FlashLimit.soften(4f, true), "order kept (brighter stays brighter)");
        helper.succeed();
    }
}
