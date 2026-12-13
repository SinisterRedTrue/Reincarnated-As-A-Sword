package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.vfx.emitter.VfxEmitter;
import com.intelligentevolution.client.vfx.timeline.Timeline;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * A live effect: a local frame (origin, orientation, scale), a timeline, and emitters. Local axes: +Z forward (the
 * effect's direction), +Y up, +X left-handed right. {@link #timeScale} slows or freezes the effect (hit-stop).
 */
public final class VfxEffect {
    public final ResourceLocation id;
    public final Timeline timeline;
    public final RandomSource random;
    public final int seed;
    private final List<VfxEmitter> emitters = new ArrayList<>();
    private Function<Float, Vec3> anchor;
    private final Quaternionf orientation = new Quaternionf();
    private float scale = 1f;
    public float timeScale = 1f;
    /** Radius (before scale) used for distance and frustum culling. */
    public float cullRadius = 4f;
    /** World brightness at the origin, 0..1 (sky darkening and block light), updated every tick. */
    public float light = 1f;
    /** Entity whose hit-stop clock drives {@link #timeScale} (-1 = none). Set by whoever spawns the effect. */
    public int owner = -1;
    /** Free-form tag (the stress test marks its effects). */
    public String tag = "";
    private boolean stopped;
    private boolean disposed;
    int age;

    public VfxEffect(ResourceLocation id, float durationTicks, int seed) {
        this.id = id;
        this.timeline = new Timeline(durationTicks);
        this.seed = seed;
        this.random = RandomSource.create(seed);
    }

    public VfxEffect at(Vec3 pos) {
        this.anchor = p -> pos;
        return this;
    }

    /** Follows a moving point (an entity, a projectile); the function receives the partial tick. */
    public VfxEffect following(Function<Float, Vec3> anchor) {
        this.anchor = anchor;
        return this;
    }

    /** Points local +Z along {@code dir}, then rolls around it by {@code rollDeg}. */
    public VfxEffect facing(Vec3 dir, float rollDeg) {
        Vec3 d = dir.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : dir.normalize();
        float yaw = (float) Math.atan2(d.x, d.z);
        float pitch = (float) -Math.asin(Mth.clamp(d.y, -1.0, 1.0));
        orientation.identity().rotateY(yaw).rotateX(pitch).rotateZ(rollDeg * Mth.DEG_TO_RAD);
        return this;
    }

    public VfxEffect scale(float scale) {
        this.scale = scale;
        return this;
    }

    public VfxEffect cull(float radius) {
        this.cullRadius = radius;
        return this;
    }

    public VfxEffect add(VfxEmitter emitter) {
        emitters.add(emitter);
        return this;
    }

    public float scale() {
        return scale;
    }

    public Quaternionf orientation() {
        return orientation;
    }

    public Vec3 origin(float partial) {
        return anchor == null ? Vec3.ZERO : anchor.apply(partial);
    }

    /** Effect clock in ticks at this frame. */
    public float time(float partial) {
        return timeline.time() + partial * timeScale;
    }

    /** 0..1 through the timeline at this frame. */
    public float progress(float partial) {
        float d = timeline.duration();
        return d <= 0 ? 1f : Mth.clamp(time(partial) / d, 0f, 1f);
    }

    /** True while the timeline runs and the effect was not stopped: emitters may spawn. */
    public boolean emitting() {
        return !stopped && !timeline.finished();
    }

    /** Stops emitting; what is already out (particles, trail samples) plays out. */
    public void stop() {
        stopped = true;
    }

    /** Local point (blocks, before scale) → world. */
    public Vec3 toWorld(float lx, float ly, float lz, float partial) {
        Vector3f v = orientation.transform(new Vector3f(lx * scale, ly * scale, lz * scale));
        Vec3 o = origin(partial);
        return new Vec3(o.x + v.x, o.y + v.y, o.z + v.z);
    }

    /** Local direction → world (unit length kept). */
    public Vector3f dirToWorld(float lx, float ly, float lz) {
        return orientation.transform(new Vector3f(lx, ly, lz));
    }

    /** Advances the effect. Returns false when it is finished and can be removed. */
    boolean tick(ClientLevel level) {
        age++;
        timeline.advance(timeScale);
        if (age % 5 == 1) light = sampleLight(level, origin(1f));
        boolean alive = emitting();
        for (VfxEmitter e : emitters) {
            e.tick(this);
            if (!e.finished(this)) alive = true;
        }
        return alive;
    }

    void render(VfxRenderContext ctx) {
        for (VfxEmitter e : emitters) e.render(this, ctx);
    }

    void dispose() {
        disposed = true;
        for (VfxEmitter e : emitters) e.dispose();
    }

    public boolean disposed() {
        return disposed;
    }

    /** Brightness the world gives a non-glowing surface at {@code pos}: block light or darkened sky light. */
    public static float sampleLight(ClientLevel level, Vec3 pos) {
        int packed = LevelRenderer.getLightColor(level, BlockPos.containing(pos));
        float block = LightTexture.block(packed) / 15f;
        float sky = LightTexture.sky(packed) / 15f * level.getSkyDarken(1f);
        return Mth.clamp(Math.max(block, sky), 0.18f, 1f);
    }
}
