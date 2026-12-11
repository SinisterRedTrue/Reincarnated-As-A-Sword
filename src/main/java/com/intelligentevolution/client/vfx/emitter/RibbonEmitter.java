package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxMaterial;
import com.intelligentevolution.client.vfx.VfxRenderContext;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Trail strip built from a history of edge pairs (a, b), e.g. a blade's inner point and tip. Samples come from an
 * anchor function sampled every tick, or are pushed by a driver ({@link #push}). While attached, the newest edge is
 * evaluated live every frame so the trail never lags its source. The strip is smoothed with Catmull-Rom splines and
 * subdivided to the quality's segment budget. Each sample fades over {@link #sampleLife} ticks. Layers draw the strip
 * between fractions v0..v1 of the edge, each with its own material, colour/width along the length and emission.
 * <p>
 * A layer with {@code faceCamera > 0} is instead a camera-facing stroke of that width (blocks) along the path of the
 * point at the middle of v0..v1. Use it alongside a plane layer: a swept plane seen edge-on collapses to a line,
 * the stroke keeps the arc readable from any angle.
 */
public final class RibbonEmitter implements VfxEmitter {
    public record Sample(Vec3 a, Vec3 b, float time, float intensity) {}

    public record Layer(VfxMaterial material, float v0, float v1, Curve<Vector4f> colorAlong, Curve<Float> widthAlong,
                        float emission, float faceCamera) {
        public Layer(VfxMaterial material, float v0, float v1, Curve<Vector4f> colorAlong, Curve<Float> widthAlong, float emission) {
            this(material, v0, v1, colorAlong, widthAlong, emission, 0f);
        }
    }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private final List<Layer> layers = new ArrayList<>();
    private final float sampleLife;
    private BiFunction<VfxEffect, Float, Vec3[]> anchor;
    private boolean attached = true;
    private float liveIntensity = 1f;

    public RibbonEmitter(float sampleLifeTicks) {
        this.sampleLife = sampleLifeTicks;
    }

    /** Edge source evaluated at a partial tick: returns {a, b} in world space. */
    public RibbonEmitter anchor(BiFunction<VfxEffect, Float, Vec3[]> anchor) {
        this.anchor = anchor;
        return this;
    }

    public RibbonEmitter layer(Layer layer) {
        layers.add(layer);
        return this;
    }

    public void push(Vec3 a, Vec3 b, float time, float intensity) {
        Sample last = samples.peekLast();
        if (last != null && time <= last.time) return;
        samples.addLast(new Sample(a, b, time, intensity));
        while (samples.size() > 256) samples.removeFirst();
    }

    /** Stops following the source; the trail fades out from where it is. */
    public void detach() {
        attached = false;
    }

    public void liveIntensity(float i) {
        liveIntensity = i;
    }

    public int sampleCount() {
        return samples.size();
    }

    @Override
    public void tick(VfxEffect fx) {
        float now = fx.time(0f);
        if (anchor != null && attached && fx.emitting()) {
            Vec3[] e = anchor.apply(fx, 1f);
            push(e[0], e[1], now, liveIntensity);
        }
        while (!samples.isEmpty() && now - samples.peekFirst().time > sampleLife) samples.removeFirst();
    }

    @Override
    public boolean finished(VfxEffect fx) {
        return samples.isEmpty() && (!attached || !fx.emitting());
    }

    @Override
    public void render(VfxEffect fx, VfxRenderContext ctx) {
        float now = fx.time(ctx.partial);
        List<Sample> pts = new ArrayList<>(samples.size() + 1);
        for (Sample s : samples) if (now - s.time < sampleLife) pts.add(s);
        if (attached && anchor != null && fx.emitting()) {
            Vec3[] e = anchor.apply(fx, ctx.partial);
            Sample last = pts.isEmpty() ? null : pts.get(pts.size() - 1);
            if (last == null || now > last.time + 1.0e-3f) pts.add(new Sample(e[0], e[1], now, liveIntensity));
        }
        if (pts.size() < 2) return;

        // Smooth + subdivide (newest first so u = 0 at the head).
        int spans = pts.size() - 1;
        int sub = Math.max(1, Math.min(6, ctx.quality.ribbonSegments() / spans));
        List<Sample> path = new ArrayList<>(spans * sub + 1);
        for (int i = spans; i >= 1; i--) {
            Sample p0 = pts.get(Math.min(pts.size() - 1, i + 1)), p1 = pts.get(i), p2 = pts.get(i - 1), p3 = pts.get(Math.max(0, i - 2));
            for (int k = 0; k < sub; k++) {
                float t = (float) k / sub;
                path.add(new Sample(catmull(p0.a, p1.a, p2.a, p3.a, t), catmull(p0.b, p1.b, p2.b, p3.b, t),
                        p1.time + (p2.time - p1.time) * t, p1.intensity + (p2.intensity - p1.intensity) * t));
            }
        }
        path.add(pts.get(0));

        int n = path.size();
        float[] along = new float[n];
        float total = 0f;
        for (int i = 1; i < n; i++) {
            total += (float) mid(path.get(i)).distanceTo(mid(path.get(i - 1)));
            along[i] = total;
        }
        if (total < 1.0e-4f) return;

        for (Layer layer : layers) {
            if (layer.material == VfxMaterial.DISTORTION && !ctx.quality.distortion()) continue;
            float light = layer.material.additive() ? 1f : fx.light;
            ctx.shade(layer.emission, layer.material == VfxMaterial.DISTORTION ? layer.emission : 0f, fx.seed, now, light);
            VertexConsumer vc = ctx.buffer(layer.material);
            Vec3 pa = null, pb = null;
            Vector4f ca = null;
            float ua = 0f;
            for (int i = 0; i < n; i++) {
                Sample s = path.get(i);
                float l = along[i] / total;
                float ageFade = 1f - Math.min(1f, (now - s.time) / sampleLife);
                float w = layer.widthAlong.at(l);
                Vec3 qa, qb;
                if (layer.faceCamera > 0f) {
                    float vm = (layer.v0 + layer.v1) * 0.5f;
                    Vec3 m = s.a.lerp(s.b, vm);
                    Sample prev = path.get(Math.max(0, i - 1)), next = path.get(Math.min(n - 1, i + 1));
                    Vec3 tangent = next.a.lerp(next.b, vm).subtract(prev.a.lerp(prev.b, vm));
                    Vec3 side = tangent.cross(ctx.toCamera(m));
                    double sl = side.length();
                    side = sl < 1.0e-6 ? Vec3.ZERO : side.scale(layer.faceCamera * w * 0.5 / sl);
                    qa = m.subtract(side);
                    qb = m.add(side);
                } else {
                    Vec3 e0 = s.a.lerp(s.b, layer.v0), e1 = s.a.lerp(s.b, layer.v1);
                    Vec3 m = e0.lerp(e1, 0.5);
                    qa = m.add(e0.subtract(m).scale(w));
                    qb = m.add(e1.subtract(m).scale(w));
                }
                Vector4f c = new Vector4f(layer.colorAlong.at(l));
                c.w *= ageFade * (float) Math.sqrt(ageFade) * Math.min(1f, s.intensity);
                float u = along[i];
                if (pa != null) {
                    Vec3 side = qb.subtract(qa), fwd = pa.subtract(qa);
                    Vec3 nn = side.cross(fwd);
                    double len = nn.length();
                    Vector3f normal = len < 1.0e-6 ? new Vector3f(0, 1, 0) : new Vector3f((float) (nn.x / len), (float) (nn.y / len), (float) (nn.z / len));
                    ctx.vertex(vc, pa, ca, ua, 0f, normal);
                    ctx.vertex(vc, pb, ca, ua, 1f, normal);
                    ctx.vertex(vc, qb, c, u, 1f, normal);
                    ctx.vertex(vc, qa, c, u, 0f, normal);
                    ctx.countQuads(1);
                }
                pa = qa; pb = qb; ca = c; ua = u;
            }
        }
    }

    private static Vec3 mid(Sample s) {
        return s.a.lerp(s.b, 0.5);
    }

    private static Vec3 catmull(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return p1.scale(2)
                .add(p2.subtract(p0).scale(t))
                .add(p0.scale(2).subtract(p1.scale(5)).add(p2.scale(4)).subtract(p3).scale(t2))
                .add(p1.scale(3).subtract(p0).subtract(p2.scale(3)).add(p3).scale(t3))
                .scale(0.5);
    }
}
