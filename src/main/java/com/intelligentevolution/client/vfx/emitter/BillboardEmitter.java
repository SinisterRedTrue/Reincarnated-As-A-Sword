package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxMaterial;
import com.intelligentevolution.client.vfx.VfxRenderContext;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Camera-facing quads with simple physics. Uses either a frame of the sprite sheet (sprite materials) or the whole
 * 0..1 uv square (procedural materials such as flame). Velocity-stretched quads align their u axis with the motion,
 * for sparks and flame tongues. Spawn counts are scaled by the quality's emission scale.
 */
public final class BillboardEmitter implements VfxEmitter {
    private final VfxMaterial material;
    private final int capacity;
    // particle state (struct of arrays)
    private final double[] x, y, z, px, py, pz;
    private final float[] vx, vy, vz, age, life, size, rot, spin;
    private final int[] frame;
    private int count;

    private Curve<Float> rate = Curve.f(0f);
    private int burst;
    private boolean burstDone;
    private float lifeMin = 10, lifeMax = 20, speedMin = 0.05f, speedMax = 0.15f, sizeMin = 0.1f, sizeMax = 0.2f;
    private float spawnRadius = 0f, coneDeg = 180f, gravity = 0f, drag = 0.04f, spinMax = 0f, emission = 1f, param = 0f;
    private Vector3f dir = new Vector3f(0, 0, 1), spawnOffset = new Vector3f();
    private Curve<Float> sizeOverLife = Curve.f(1f);
    private Curve<Vector4f> colorOverLife = Curve.color(1, 1, 1, 1);
    private boolean stretch;
    private float stretchFactor = 1f;
    private int frameFrom = -1, frameTo = -1;
    private boolean animateFrames;
    private float accumulator;

    public BillboardEmitter(VfxMaterial material, int capacity) {
        this.material = material;
        this.capacity = capacity;
        x = new double[capacity]; y = new double[capacity]; z = new double[capacity];
        px = new double[capacity]; py = new double[capacity]; pz = new double[capacity];
        vx = new float[capacity]; vy = new float[capacity]; vz = new float[capacity];
        age = new float[capacity]; life = new float[capacity]; size = new float[capacity];
        rot = new float[capacity]; spin = new float[capacity];
        frame = new int[capacity];
    }

    /** Particles per tick over the effect's progress. */
    public BillboardEmitter rate(Curve<Float> c) { rate = c; return this; }
    public BillboardEmitter burst(int n) { burst = n; return this; }
    public BillboardEmitter life(float min, float max) { lifeMin = min; lifeMax = max; return this; }
    public BillboardEmitter speed(float min, float max) { speedMin = min; speedMax = max; return this; }
    public BillboardEmitter size(float min, float max) { sizeMin = min; sizeMax = max; return this; }
    /** Spawn inside a sphere of this radius (local blocks, scaled with the effect). */
    public BillboardEmitter spawnRadius(float r) { spawnRadius = r; return this; }
    public BillboardEmitter spawnOffset(float lx, float ly, float lz) { spawnOffset = new Vector3f(lx, ly, lz); return this; }
    /** Emission cone around a local direction; 180 = all directions. */
    public BillboardEmitter cone(float lx, float ly, float lz, float deg) { dir = new Vector3f(lx, ly, lz).normalize(); coneDeg = deg; return this; }
    public BillboardEmitter gravity(float g) { gravity = g; return this; }
    public BillboardEmitter drag(float d) { drag = d; return this; }
    public BillboardEmitter spin(float maxDegPerTick) { spinMax = maxDegPerTick; return this; }
    public BillboardEmitter sizeOverLife(Curve<Float> c) { sizeOverLife = c; return this; }
    public BillboardEmitter colorOverLife(Curve<Vector4f> c) { colorOverLife = c; return this; }
    public BillboardEmitter emission(float e) { emission = e; return this; }
    public BillboardEmitter param(float p) { param = p; return this; }
    public BillboardEmitter stretch(float factor) { stretch = true; stretchFactor = factor; return this; }
    /** Sprite sheet frames (inclusive); animated = play them over each particle's life, else pick one at random. */
    public BillboardEmitter frames(int from, int to, boolean animated) { frameFrom = from; frameTo = to; animateFrames = animated; return this; }

    public int liveCount() {
        return count;
    }

    @Override
    public void tick(VfxEffect fx) {
        float q = com.intelligentevolution.client.vfx.VfxQuality.current().emissionScale();
        if (fx.emitting()) {
            if (!burstDone) {
                burstDone = true;
                for (int i = Math.max(burst > 0 ? 1 : 0, Math.round(burst * q)); i > 0; i--) spawn(fx);
            }
            accumulator += rate.at(fx.progress(0f)) * q * fx.timeScale;
            while (accumulator >= 1f) {
                accumulator -= 1f;
                spawn(fx);
            }
        }
        float ts = fx.timeScale;
        if (ts <= 0f) return;
        for (int i = 0; i < count; i++) {
            age[i] += ts;
            if (age[i] >= life[i]) {
                kill(i--);
                continue;
            }
            px[i] = x[i]; py[i] = y[i]; pz[i] = z[i];
            vy[i] -= gravity * ts;
            float d = (float) Math.pow(1f - drag, ts);
            vx[i] *= d; vy[i] *= d; vz[i] *= d;
            x[i] += vx[i] * ts; y[i] += vy[i] * ts; z[i] += vz[i] * ts;
            rot[i] += spin[i] * ts;
        }
    }

    private void spawn(VfxEffect fx) {
        if (count >= capacity) return;
        var r = fx.random;
        int i = count++;
        Vector3f local = new Vector3f(spawnOffset);
        if (spawnRadius > 0) {
            Vector3f s = randomUnit(r).mul(spawnRadius * (float) Math.cbrt(r.nextFloat()));
            local.add(s);
        }
        Vec3 p = fx.toWorld(local.x, local.y, local.z, 1f);
        x[i] = px[i] = p.x; y[i] = py[i] = p.y; z[i] = pz[i] = p.z;
        Vector3f d = coneDirection(r);
        fx.orientation().transform(d);
        float speed = Mth.lerp(r.nextFloat(), speedMin, speedMax) * fx.scale();
        vx[i] = d.x * speed; vy[i] = d.y * speed; vz[i] = d.z * speed;
        age[i] = 0;
        life[i] = Mth.lerp(r.nextFloat(), lifeMin, lifeMax);
        size[i] = Mth.lerp(r.nextFloat(), sizeMin, sizeMax) * fx.scale();
        rot[i] = r.nextFloat() * 360f;
        spin[i] = (r.nextFloat() * 2 - 1) * spinMax;
        frame[i] = frameFrom < 0 ? -1 : frameFrom + r.nextInt(frameTo - frameFrom + 1);
    }

    private Vector3f coneDirection(net.minecraft.util.RandomSource r) {
        if (coneDeg >= 179f) return randomUnit(r);
        float cosMax = Mth.cos(coneDeg * Mth.DEG_TO_RAD);
        float cos = Mth.lerp(r.nextFloat(), cosMax, 1f);
        float sin = Mth.sqrt(1 - cos * cos);
        float phi = r.nextFloat() * Mth.TWO_PI;
        Vector3f v = new Vector3f(sin * Mth.cos(phi), sin * Mth.sin(phi), cos);
        // rotate +Z to dir
        return new org.joml.Quaternionf().rotationTo(new Vector3f(0, 0, 1), dir).transform(v);
    }

    private static Vector3f randomUnit(net.minecraft.util.RandomSource r) {
        float zz = r.nextFloat() * 2 - 1, phi = r.nextFloat() * Mth.TWO_PI, s = Mth.sqrt(1 - zz * zz);
        return new Vector3f(s * Mth.cos(phi), s * Mth.sin(phi), zz);
    }

    private void kill(int i) {
        int last = --count;
        x[i] = x[last]; y[i] = y[last]; z[i] = z[last];
        px[i] = px[last]; py[i] = py[last]; pz[i] = pz[last];
        vx[i] = vx[last]; vy[i] = vy[last]; vz[i] = vz[last];
        age[i] = age[last]; life[i] = life[last]; size[i] = size[last];
        rot[i] = rot[last]; spin[i] = spin[last]; frame[i] = frame[last];
    }

    @Override
    public boolean finished(VfxEffect fx) {
        return count == 0 && !fx.emitting();
    }

    @Override
    public void render(VfxEffect fx, VfxRenderContext ctx) {
        if (count == 0) return;
        if (material == VfxMaterial.DISTORTION && !ctx.quality.distortion()) return;
        float partial = ctx.partial * fx.timeScale;
        float light = material.additive() ? 1f : fx.light;
        ctx.shade(emission, param, fx.seed, fx.time(ctx.partial), light);
        VertexConsumer vc = ctx.buffer(material);
        Vector4f col = new Vector4f();
        float cell = 1f / VfxMaterial.SHEET_SIZE;
        for (int i = 0; i < count; i++) {
            float t = Mth.clamp((age[i] + partial) / life[i], 0f, 1f);
            col.set(colorOverLife.at(t));
            if (col.w <= 0.003f) continue;
            float s = size[i] * sizeOverLife.at(t);
            Vec3 c = new Vec3(Mth.lerp(partial, px[i], x[i]), Mth.lerp(partial, py[i], y[i]), Mth.lerp(partial, pz[i], z[i]));
            float u0 = 0, v0 = 0, u1 = 1, v1 = 1;
            if (frame[i] >= 0) {
                int f = animateFrames ? frameFrom + Math.min(frameTo - frameFrom, (int) (t * (frameTo - frameFrom + 1))) : frame[i];
                u0 = (f % VfxMaterial.SHEET_SIZE) * cell; v0 = (f / VfxMaterial.SHEET_SIZE) * cell;
                u1 = u0 + cell; v1 = v0 + cell;
            }
            Vec3 toCam = ctx.toCamera(c);
            Vector3f n = new Vector3f((float) toCam.x, (float) toCam.y, (float) toCam.z);
            if (stretch) {
                Vec3 vel = new Vec3(vx[i], vy[i], vz[i]);
                double speed = vel.length();
                Vec3 axis = speed < 1.0e-5 ? new Vec3(ctx.up.x, ctx.up.y, ctx.up.z) : vel.scale(1.0 / speed);
                Vec3 side = axis.cross(toCam);
                double sl = side.length();
                if (sl < 1.0e-5) continue;
                side = side.scale(s * 0.5 / sl);
                double len = s + speed * stretchFactor;
                Vec3 head = c.add(axis.scale(len * 0.5)), tail = c.subtract(axis.scale(len * 0.5));
                // u = 0 at the head (front of the motion), v across
                ctx.quad(vc, head.subtract(side), head.add(side), tail.add(side), tail.subtract(side), col, u0, v0, u1, v1, n);
            } else {
                float cr = Mth.cos(rot[i] * Mth.DEG_TO_RAD) * s * 0.5f, sr = Mth.sin(rot[i] * Mth.DEG_TO_RAD) * s * 0.5f;
                Vec3 ax = new Vec3(ctx.left.x * cr + ctx.up.x * sr, ctx.left.y * cr + ctx.up.y * sr, ctx.left.z * cr + ctx.up.z * sr);
                Vec3 ay = new Vec3(-ctx.left.x * sr + ctx.up.x * cr, -ctx.left.y * sr + ctx.up.y * cr, -ctx.left.z * sr + ctx.up.z * cr);
                ctx.quad(vc, c.add(ax).add(ay), c.add(ax).subtract(ay), c.subtract(ax).subtract(ay), c.subtract(ax).add(ay),
                        col, u0, v0, u1, v1, n);
            }
        }
    }
}
