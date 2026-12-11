package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.vfx.geom.LightningBolt;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.client.vfx.geom.VfxMesh;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.client.vfx.timeline.Ease;
import com.intelligentevolution.client.vfx.timeline.Timeline;
import com.intelligentevolution.network.VfxEventPayload;
import com.intelligentevolution.vfx.VfxIds;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Phase 7: the pure-logic parts of the VFX framework (easing, curves, timeline cues, procedural geometry, the effect
 * event payload). These classes only use common Minecraft/JOML types, so they run on the GameTest server; drawing is
 * checked by the capture run.
 */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class VfxGameTests {

    @GameTest(template = "empty")
    public static void easingEndpointsAndBezier(GameTestHelper helper) {
        List<Ease> all = List.of(Ease.LINEAR, Ease.QUAD_IN, Ease.QUAD_OUT, Ease.QUAD_IN_OUT, Ease.CUBIC_IN, Ease.CUBIC_OUT,
                Ease.CUBIC_IN_OUT, Ease.EXPO_IN, Ease.EXPO_OUT, Ease.EXPO_IN_OUT, Ease.BACK_OUT, Ease.ELASTIC_OUT,
                Ease.bezier(0.25f, 0.1f, 0.25f, 1f));
        for (int i = 0; i < all.size(); i++) {
            helper.assertTrue(Math.abs(all.get(i).apply(0f)) < 1.0e-3f, "ease " + i + " starts at 0");
            helper.assertTrue(Math.abs(all.get(i).apply(1f) - 1f) < 1.0e-3f, "ease " + i + " ends at 1");
        }
        // CSS "ease" curve reaches about 0.80 at half time.
        float half = Ease.bezier(0.25f, 0.1f, 0.25f, 1f).apply(0.5f);
        helper.assertTrue(Math.abs(half - 0.802f) < 0.01f, "bezier(ease) at 0.5 = " + half);
        helper.assertTrue(Ease.BACK_OUT.apply(0.6f) > 1f, "back-out overshoots");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void curvesInterpolateAndClamp(GameTestHelper helper) {
        Curve<Float> c = Curve.f(0f).key(1f, 10f);
        helper.assertTrue(Math.abs(c.at(0.5f) - 5f) < 1.0e-4f, "linear midpoint");
        helper.assertTrue(c.at(-1f) == 0f && c.at(2f) == 10f, "clamped outside the keys");
        Curve<Float> eased = Curve.f(0f).key(1f, 10f, Ease.QUAD_IN);
        helper.assertTrue(Math.abs(eased.at(0.5f) - 2.5f) < 1.0e-4f, "ease shapes the segment ending at its key");
        Curve<Float> multi = Curve.f(0f).key(0.25f, 4f).key(1f, 1f);
        helper.assertTrue(Math.abs(multi.at(0.25f) - 4f) < 1.0e-4f && Math.abs(multi.at(0.625f) - 2.5f) < 1.0e-4f, "multi-key");
        Vec3 v = Curve.v(Vec3.ZERO).key(1f, new Vec3(2, 4, 6)).at(0.5f);
        helper.assertTrue(v.distanceTo(new Vec3(1, 2, 3)) < 1.0e-6, "vec3 track");
        helper.assertTrue(Math.abs(Curve.color(0xFF0000, 1f).key(1f, new org.joml.Vector4f(0, 0, 1, 0)).at(0.5f).x - 0.5f) < 1.0e-4f, "colour track");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void timelineCuesFireOnceInOrder(GameTestHelper helper) {
        List<String> fired = new ArrayList<>();
        Timeline t = new Timeline(10).cue(5, () -> fired.add("b")).cue(2, () -> fired.add("a")).cue(10, () -> fired.add("c"));
        for (int i = 0; i < 4; i++) t.advance(1);
        helper.assertTrue(fired.equals(List.of("a")), "after 4 ticks: " + fired);
        t.advance(0f); // hit-stop: no time passes, nothing fires
        helper.assertTrue(fired.size() == 1, "a frozen timeline fires nothing");
        for (int i = 0; i < 8; i++) t.advance(1);
        helper.assertTrue(fired.equals(List.of("a", "b", "c")), "all once, in order: " + fired);
        helper.assertTrue(t.finished() && t.progress(0f) == 1f, "finished, progress clamps at 1");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void proceduralMeshes(GameTestHelper helper) {
        int seg = 24;
        VfxMesh crescent = Meshes.crescent(seg, 2f, 110f, 0.3f, 0.8f, 0.8f);
        helper.assertTrue(crescent.vertexCount() == seg * 2 * 4, "crescent: two quads per segment");
        float maxH = 0f, tipH = 0f, frontZ = -9f, tipZ = 9f;
        for (int i = 0; i < crescent.vertexCount(); i++) {
            float u = crescent.get(i, 3), y = Math.abs(crescent.get(i, 1)), z = crescent.get(i, 2);
            maxH = Math.max(maxH, y);
            if (u == 0f || u == 1f) { tipH = Math.max(tipH, y); tipZ = Math.min(tipZ, z); }
            if (Math.abs(u - 0.5f) < 1.0e-4f && crescent.get(i, 4) == 0.5f) frontZ = Math.max(frontZ, z);
        }
        helper.assertTrue(Math.abs(maxH - 0.3f) < 0.01f, "half-height peaks mid-arc: " + maxH);
        helper.assertTrue(tipH < 1.0e-3f, "tapers to points at the tips: " + tipH);
        helper.assertTrue(frontZ > tipZ + 0.5f, "bowed forward: centre z " + frontZ + " vs tip z " + tipZ);
        VfxMesh ring = Meshes.ring(32, 0.2f, 0f);
        helper.assertTrue(ring.vertexCount() == 32 * 4, "ring quads");
        for (int i = 0; i < ring.vertexCount(); i++) {
            float r = (float) Math.hypot(ring.get(i, 0), ring.get(i, 2));
            helper.assertTrue(r > 0.79f && r < 1.001f, "ring vertex within the band: " + r);
        }
        VfxMesh sphere = Meshes.sphere(16, 8);
        helper.assertTrue(sphere.vertexCount() == 16 * 8 * 4, "sphere quads");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lightningIsConnectedAndBranches(GameTestHelper helper) {
        Vec3 from = new Vec3(0, 20, 0), to = Vec3.ZERO;
        List<LightningBolt.Segment> segs = LightningBolt.generate(from, to, RandomSource.create(42), 5, 2.0, 0.3f);
        List<LightningBolt.Segment> main = segs.stream().filter(s -> s.width() == 1f).toList();
        helper.assertTrue(main.size() == 32, "main channel: 2^5 segments, got " + main.size());
        // The main channel is a connected chain from the sky to the ground.
        Vec3 at = from;
        int steps = 0;
        while (at.distanceTo(to) > 1.0e-6 && steps++ < 64) {
            Vec3 cur = at;
            LightningBolt.Segment next = main.stream().filter(s -> s.a().distanceTo(cur) < 1.0e-9).findFirst().orElse(null);
            helper.assertTrue(next != null, "chain broken at step " + steps);
            at = next.b();
        }
        helper.assertTrue(steps == 32, "walked the whole channel");
        helper.assertTrue(segs.size() > main.size(), "has branches");
        double maxOff = segs.stream().mapToDouble(s -> Math.hypot(s.a().x, s.a().z)).max().orElse(0);
        helper.assertTrue(maxOff > 0.2 && maxOff < 12, "displaced but bounded: " + maxOff);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void vfxEventPayloadRoundTrip(GameTestHelper helper) {
        VfxEventPayload p = new VfxEventPayload(VfxIds.LIGHTNING_STRIKE, new Vec3(1.5, -60.25, 1e6), new Vec3(0, 0.5, 0.75), // direction travels as floats: use float-exact values
                1.25f, 0xFF7A1F, -1, 123456789, 35f, 14.5f, 1.6f);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        VfxEventPayload.STREAM_CODEC.encode(buf, p);
        VfxEventPayload back = VfxEventPayload.STREAM_CODEC.decode(buf);
        helper.assertTrue(back.equals(p), "round trip: " + back);
        helper.succeed();
    }
}
