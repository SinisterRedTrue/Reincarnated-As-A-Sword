package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxMaterial;
import com.intelligentevolution.client.vfx.VfxRenderContext;
import com.intelligentevolution.client.vfx.geom.LightningBolt;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.function.BiFunction;

/**
 * Branching lightning between two world points (re-evaluated every frame so it can follow moving ends), re-seeded
 * every {@code reseedTicks}. Each segment is a camera-facing quad with the lightning material.
 */
public final class BoltEmitter implements VfxEmitter {
    private final BiFunction<VfxEffect, Float, Vec3[]> ends;
    private int generations = 5;
    private double displacement = 1.2;
    private float branchChance = 0.25f;
    private int reseedTicks = 2;
    private Curve<Float> width = Curve.f(0.25f);
    private Curve<Vector4f> color = Curve.color(0.7f, 0.85f, 1f, 1f);
    private Curve<Float> emission = Curve.f(2f);
    private List<LightningBolt.Segment> segments = List.of();
    private Vec3 builtFrom = Vec3.ZERO, builtTo = Vec3.ZERO;
    private int ticks;

    public BoltEmitter(BiFunction<VfxEffect, Float, Vec3[]> ends) {
        this.ends = ends;
    }

    public BoltEmitter shape(int generations, double displacement, float branchChance, int reseedTicks) {
        this.generations = generations;
        this.displacement = displacement;
        this.branchChance = branchChance;
        this.reseedTicks = reseedTicks;
        return this;
    }

    public BoltEmitter width(Curve<Float> c) { width = c; return this; }
    public BoltEmitter color(Curve<Vector4f> c) { color = c; return this; }
    public BoltEmitter emission(Curve<Float> c) { emission = c; return this; }

    public int segmentCount() {
        return segments.size();
    }

    @Override
    public void tick(VfxEffect fx) {
        if (fx.emitting() && ticks++ % Math.max(1, reseedTicks) == 0) rebuild(fx);
    }

    private void rebuild(VfxEffect fx) {
        Vec3[] e = ends.apply(fx, 1f);
        builtFrom = e[0];
        builtTo = e[1];
        int gens = Math.max(2, generations - (com.intelligentevolution.client.vfx.VfxQuality.current() == com.intelligentevolution.client.vfx.VfxQuality.LOW ? 2 : 0));
        segments = LightningBolt.generate(e[0], e[1], fx.random, gens, displacement * fx.scale(), branchChance);
    }

    @Override
    public void render(VfxEffect fx, VfxRenderContext ctx) {
        if (!fx.emitting() || segments.isEmpty()) return;
        float p = fx.progress(ctx.partial);
        Vector4f c = color.at(p);
        if (c.w <= 0.003f) return;
        // Follow moving ends by shifting the cached shape.
        Vec3[] e = ends.apply(fx, ctx.partial);
        Vec3 shiftA = e[0].subtract(builtFrom), shiftB = e[1].subtract(builtTo);
        double len = builtTo.distanceTo(builtFrom);
        float w = width.at(p) * fx.scale();
        ctx.shade(emission.at(p), 0f, fx.seed, fx.time(ctx.partial), 1f);
        VertexConsumer vc = ctx.buffer(VfxMaterial.LIGHTNING);
        Vector4f sc = new Vector4f();
        for (LightningBolt.Segment s : segments) {
            Vec3 a = shift(s.a(), builtFrom, len, shiftA, shiftB), b = shift(s.b(), builtFrom, len, shiftA, shiftB);
            Vec3 dir = b.subtract(a);
            Vec3 mid = a.lerp(b, 0.5);
            Vec3 side = dir.cross(ctx.toCamera(mid));
            double sl = side.length();
            if (sl < 1.0e-6) continue;
            side = side.scale(w * s.width() * 0.5 / sl);
            // extend slightly so joints overlap
            Vec3 ext = dir.scale(0.08);
            Vec3 a2 = a.subtract(ext), b2 = b.add(ext);
            sc.set(c.x, c.y, c.z, c.w * (0.5f + 0.5f * s.width()));
            Vec3 toCam = ctx.toCamera(mid);
            ctx.quad(vc, a2.subtract(side), a2.add(side), b2.add(side), b2.subtract(side), sc, 0, 0, 1, 1,
                    new Vector3f((float) toCam.x, (float) toCam.y, (float) toCam.z));
        }
    }

    private static Vec3 shift(Vec3 p, Vec3 from, double len, Vec3 shiftA, Vec3 shiftB) {
        double f = len < 1.0e-6 ? 0 : Math.min(1.0, p.distanceTo(from) / len);
        return p.add(shiftA.lerp(shiftB, f));
    }
}
