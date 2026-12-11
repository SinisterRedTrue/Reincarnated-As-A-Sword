package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.client.vfx.emitter.BillboardEmitter;
import com.intelligentevolution.client.vfx.emitter.BoltEmitter;
import com.intelligentevolution.client.vfx.emitter.DecalEmitter;
import com.intelligentevolution.client.vfx.emitter.LightEmitter;
import com.intelligentevolution.client.vfx.emitter.MeshEmitter;
import com.intelligentevolution.client.vfx.emitter.RibbonEmitter;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.client.vfx.geom.VfxMesh;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.client.vfx.timeline.Ease;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector4f;

import static com.intelligentevolution.client.vfx.VfxLibrary.AIR;
import static com.intelligentevolution.client.vfx.VfxLibrary.FIRE;
import static com.intelligentevolution.client.vfx.VfxLibrary.THUNDER;
import static com.intelligentevolution.client.vfx.VfxLibrary.distortion;
import static com.intelligentevolution.client.vfx.VfxLibrary.fade;
import static com.intelligentevolution.client.vfx.VfxLibrary.rgba;

/**
 * Phase 9 ability effects. Blade-hugging effects follow {@link BladeFrames} (the pose the sword was drawn with this
 * frame) and take its rotation, so local coordinates are the sword model's frame in blocks: blade toward -Z
 * (guard +0.155, tip -0.578), edges ±X (±0.062), flat faces ±Y.
 */
final class AbilityVfx {
    /** Sword-model frame, blocks (see {@link com.intelligentevolution.combat.BladePose}). */
    static final float GUARD = 0.155f, BLADE_START = 0.13f, TIP = -0.578f, EDGE = 0.062f, EDGE_MID_X = 0.058f, EDGE_MID_Z = -0.113f;
    static final int WHITE_HOT = 0xFFF2D0, THUNDER_CORE = 0xEAF4FF;

    // ------------------------------------------------------------------ helpers

    static @Nullable Player owner(VfxLibrary.Params p) {
        if (p.ownerId() < 0 || Minecraft.getInstance().level == null) return null;
        Entity e = Minecraft.getInstance().level.getEntity(p.ownerId());
        return e instanceof Player player ? player : null;
    }

    /** Makes {@code fx} ride on {@code player}'s drawn blade (position and rotation), or stay at {@code fallback}. */
    static VfxEffect onBlade(VfxEffect fx, @Nullable Player player, Vec3 fallback) {
        if (player == null) return fx.at(fallback);
        return fx.following(partial -> {
            BladeFrames.Frame f = BladeFrames.get(player, partial);
            fx.orientation().set(f.rotation());
            return f.centre();
        });
    }

    /** Alpha envelope: fade in by {@code in}, hold until {@code hold}, fade out at 1. */
    static Curve<Vector4f> envelope(int rgb, float a, float in, float hold) {
        return Curve.of(Curve.COLOR, rgba(rgb, 0f)).key(in, rgba(rgb, a)).key(hold, rgba(rgb, a)).key(1f, rgba(rgb, 0f), Ease.QUAD_IN);
    }

    static int segments() {
        return VfxQuality.current().meshSegments();
    }

    /** A crescent flying at constant speed for {@code dist} blocks, then fading where it stopped. */
    private static VfxEffect flyingCrescent(net.minecraft.resources.ResourceLocation id, VfxLibrary.Params p, float defaultSpeed, float fadeTicks) {
        float dist = Math.max(0.5f, p.b());
        float speed = p.c() > 0f ? p.c() : defaultSpeed;
        float travel = dist / speed;
        VfxEffect fx = new VfxEffect(id, travel + fadeTicks, p.seed()).facing(p.dir(), p.a()).scale(p.scale())
                .cull(2.2f + 2f);
        Vec3 start = p.pos(), dir = p.dir().normalize();
        fx.following(partial -> start.add(dir.scale(Math.min(fx.time(partial) * speed, dist))));
        return fx;
    }

    // ------------------------------------------------------------------ Air Slash

    /**
     * Air Slash crescent: bright narrow core edge, wider translucent wind body, turbulent outer fringe, two wind
     * ribbons off the tips, a short distortion strip, wisps shed behind, a launch puff and a travelling light.
     * Params: a = roll, b = distance, c = speed.
     */
    static VfxEffect airSlash(VfxLibrary.Params p) {
        int tint = p.colorOr(AIR);
        float fadeTicks = 5f;
        VfxEffect fx = flyingCrescent(VfxIds.AIR_SLASH, p, 1.6f, fadeTicks);
        float arrive = 1f - fadeTicks / fx.timeline.duration();
        float radius = 2.2f, arcDeg = 110f;
        VfxMesh crescent = Meshes.crescent(segments(), radius, arcDeg, 0.3f, 0.8f, 0.8f);
        VfxMesh fringe = Meshes.crescent(segments(), radius * 1.06f, arcDeg * 1.08f, 0.42f, 1.1f, 0.6f);
        fx.add(new MeshEmitter(fringe, VfxMaterial.WIND_BODY).scale(Curve.v(new Vec3(1.1, 2.4, 1.1)).key(1f, new Vec3(1.2, 3.0, 1.2)))
                .rotation(Curve.v(Vec3.ZERO).key(0.5f, new Vec3(0, 0, 4)).key(1f, new Vec3(0, 0, -3)))
                .color(envelope(tint, 0.22f, 0.06f, arrive)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.WIND_BODY).scale(Curve.v(new Vec3(1.04, 1.8, 1.04)))
                .color(envelope(tint, 0.55f, 0.06f, arrive)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.ENERGY_CORE).scale(Curve.v(new Vec3(1, 0.4, 1)))
                .color(envelope(0xFFFFFF, 1f, 0.03f, arrive)).emission(Curve.f(2.6f).key(1f, 1.4f)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.DISTORTION).scale(Curve.v(new Vec3(1.06, 1.6, 0.9)))
                .color(envelope(0xFFFFFF, 1f, 0.05f, arrive)).param(Curve.f(0.7f * distortion())));
        float tipX = radius * Mth.sin(arcDeg * 0.5f * Mth.DEG_TO_RAD);
        float tipZ = radius * Mth.cos(arcDeg * 0.5f * Mth.DEG_TO_RAD) - radius;
        for (int side = -1; side <= 1; side += 2) {
            float sx = side * tipX * 0.92f;
            fx.add(new RibbonEmitter(6f).anchor((e, partial) -> new Vec3[]{e.toWorld(sx, -0.1f, tipZ, partial), e.toWorld(sx, 0.1f, tipZ, partial)})
                    .layer(new RibbonEmitter.Layer(VfxMaterial.WIND_BODY, 0f, 1f,
                            Curve.of(Curve.COLOR, rgba(tint, 0.65f)).key(1f, rgba(tint, 0f)), Curve.f(1f).key(1f, 2.4f), 0.4f))
                    .layer(new RibbonEmitter.Layer(VfxMaterial.ENERGY_CORE, 0.4f, 0.6f,
                            Curve.of(Curve.COLOR, rgba(0xFFFFFF, 0.8f)).key(1f, rgba(tint, 0f)), Curve.f(1f), 1.4f, 0.06f)));
        }
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 64).frames(8, 11, false)
                .rate(Curve.f(3f).key(arrive, 3f).key(Math.min(1f, arrive + 0.02f), 0f))
                .spawnRadius(1.5f).cone(0, 0, -1, 40).speed(0.02f, 0.06f).life(8, 14).size(0.5f, 0.9f).spin(6)
                .colorOverLife(Curve.of(Curve.COLOR, rgba(tint, 0.55f)).key(1f, rgba(tint, 0f))));
        // Launch puff where it leaves the sword.
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 16).frames(12, 12, false).burst(10).spawnRadius(0.3f)
                .cone(0, 0, -1, 80).speed(0.05f, 0.15f).life(8, 14).size(0.4f, 0.8f).drag(0.15f).spin(4)
                .colorOverLife(Curve.of(Curve.COLOR, rgba(0xF4FAFF, 0.5f)).key(1f, rgba(0xF4FAFF, 0f))));
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(0f).key(0.06f, 1.4f).key(arrive, 1.2f).key(1f, 0f)).radius(Curve.f(6f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        return fx;
    }

    /** Air Slash breaking up: directional wisps, sparks, a ring; on terrain (a = 1) also a dust mark and dust puffs. */
    static VfxEffect airSlashHit(VfxLibrary.Params p) {
        int tint = p.colorOr(AIR);
        VfxEffect fx = new VfxEffect(VfxIds.AIR_SLASH_HIT, 40, p.seed()).at(p.pos()).facing(p.dir(), 0).scale(p.scale()).cull(3);
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 32).frames(8, 11, false).burst(14).cone(0, 0, 1, 55)
                .speed(0.12f, 0.32f).life(8, 16).size(0.4f, 0.8f).drag(0.12f).spin(6)
                .colorOverLife(Curve.of(Curve.COLOR, rgba(tint, 0.65f)).key(1f, rgba(tint, 0f))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 24).frames(0, 0, false).burst(10).cone(0, 0, 1, 70)
                .speed(0.2f, 0.5f).life(4, 8).size(0.04f, 0.07f).drag(0.15f).stretch(2.2f).emission(2f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.4f, rgba(tint, 1f)).key(1f, rgba(tint, 0f))));
        fx.add(new MeshEmitter(Meshes.ring(Math.max(12, segments() / 2), 0.3f, 0f), VfxMaterial.WIND_BODY)
                .rotation(Curve.v(new Vec3(90, 0, 0))).uniformScale(Curve.f(0.3f).key(1f, 1.6f, Ease.EXPO_OUT)).window(0f, 0.3f)
                .color(fade(tint, 0.6f, 0f)));
        if (p.a() > 0.5f) {
            fx.add(new DecalEmitter(DecalEmitter.SCORCH, 2.5f).radius(Curve.f(1.3f))
                    .color(Curve.color(0.55f, 0.52f, 0.47f, 0f).key(0.1f, new Vector4f(0.55f, 0.52f, 0.47f, 0.55f))
                            .key(0.7f, new Vector4f(0.55f, 0.52f, 0.47f, 0.55f)).key(1f, new Vector4f(0.55f, 0.52f, 0.47f, 0f)))
                    .emission(Curve.f(0f)));
            fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 24).frames(12, 12, false).burst(12).spawnRadius(0.5f)
                    .cone(0, 1, 0, 70).speed(0.05f, 0.14f).life(16, 28).size(0.4f, 0.8f).drag(0.08f).gravity(0.004f).spin(3)
                    .colorOverLife(Curve.color(0.62f, 0.58f, 0.52f, 0.55f).key(1f, new Vector4f(0.62f, 0.58f, 0.52f, 0f))));
        }
        return fx;
    }

    // ------------------------------------------------------------------ Flame Blade

    /** Flame Blade's heavy-attack crescent: a band of fire with a white-hot core, embers and an orange light. */
    static VfxEffect flameCrescent(VfxLibrary.Params p) {
        int tint = p.colorOr(FIRE);
        float fadeTicks = 6f;
        VfxEffect fx = flyingCrescent(VfxIds.FLAME_CRESCENT, p, 1.2f, fadeTicks);
        float arrive = 1f - fadeTicks / fx.timeline.duration();
        VfxMesh crescent = Meshes.crescent(segments(), 2.2f, 110f, 0.3f, 0.8f, 0.8f);
        fx.add(new MeshEmitter(crescent, VfxMaterial.FLAME).scale(Curve.v(new Vec3(1.05, 2.6, 1.05)))
                .color(envelope(tint, 1f, 0.05f, arrive)).emission(Curve.f(1.3f)).param(Curve.f(0.15f).key(1f, -0.3f)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.ENERGY_CORE).scale(Curve.v(new Vec3(1, 0.35, 1)))
                .color(envelope(WHITE_HOT, 1f, 0.03f, arrive)).emission(Curve.f(2.2f)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.DISTORTION).scale(Curve.v(new Vec3(1.1, 2.6, 1.1)))
                .color(envelope(0xFFFFFF, 1f, 0.05f, arrive)).param(Curve.f(0.6f * distortion())));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 64).frames(2, 2, false).rate(Curve.f(5f).key(arrive, 5f).key(Math.min(1f, arrive + 0.02f), 0f))
                .spawnRadius(1.2f).cone(0, 0, -1, 50).speed(0.03f, 0.1f).life(10, 20).size(0.04f, 0.07f).gravity(-0.004f)
                .emission(2f).colorOverLife(Curve.color(1f, 0.95f, 0.6f, 1f).key(0.5f, rgba(tint, 1f)).key(1f, rgba(tint, 0f))));
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(0f).key(0.06f, 2f).key(arrive, 1.6f).key(1f, 0f)).radius(Curve.f(7f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        return fx;
    }

    /**
     * Flame Blade aura on the owner's blade for {@code a} ticks: flame sheets hugging the blade (it stays readable
     * between them), a flame streak that stretches back as the sword moves, heat distortion behind it, sparks from
     * both edge midpoints and a warm point light.
     */
    static VfxEffect flameAura(VfxLibrary.Params p) {
        int tint = p.colorOr(FIRE);
        float ticks = p.a() > 0f ? p.a() : 60f;
        Player player = owner(p);
        VfxEffect fx = new VfxEffect(VfxIds.FLAME_AURA, ticks, p.seed()).cull(2.5f);
        onBlade(fx, player, p.pos());
        float in = Math.min(0.2f, 4f / ticks), out = 1f - Math.min(0.2f, 6f / ticks);
        VfxMesh sheets = Meshes.bladeFlame(8, BLADE_START, TIP, EDGE, 0.015f, 0.17f);
        fx.add(new MeshEmitter(sheets, VfxMaterial.FLAME).color(envelope(tint, 1f, in, out)).emission(Curve.f(1.3f))
                .param(Curve.f(0.08f)));
        fx.add(new MeshEmitter(sheets, VfxMaterial.FLAME).scale(Curve.v(new Vec3(0.6, 0.6, 1.02))).seedOffset(17)
                .color(envelope(0xFFD27A, 0.9f, in, out)).emission(Curve.f(1.6f)).param(Curve.f(0.2f)));
        if (player != null) {
            fx.add(new RibbonEmitter(5f).anchor((e, partial) -> {
                        BladeFrames.Frame f = BladeFrames.get(player, partial);
                        return new Vec3[]{f.point(0, -3f), f.point(0, -36f)};
                    })
                    .layer(new RibbonEmitter.Layer(VfxMaterial.FLAME, 0f, 1f,
                            Curve.of(Curve.COLOR, rgba(tint, 0.95f)).key(1f, rgba(tint, 0f)), Curve.f(1f).key(1f, 0.6f), 1.2f))
                    .layer(new RibbonEmitter.Layer(VfxMaterial.DISTORTION, 0.1f, 1f,
                            Curve.of(Curve.COLOR, new Vector4f(1, 1, 1, 1)).key(1f, new Vector4f(1, 1, 1, 0)), Curve.f(1.3f),
                            0.35f * distortion())));
        }
        for (int side = -1; side <= 1; side += 2) {
            fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 40).frames(0, 0, false).rate(Curve.f(0.9f).key(out, 0.9f).key(1f, 0f))
                    .spawnOffset(side * EDGE_MID_X, 0, EDGE_MID_Z).spawnRadius(0.05f).cone(side, 0, 0, 60).speed(0.02f, 0.07f)
                    .life(6, 12).size(0.03f, 0.05f).gravity(-0.004f).drag(0.05f).stretch(1.5f).emission(2f)
                    .colorOverLife(Curve.color(1f, 0.95f, 0.6f, 1f).key(0.5f, rgba(tint, 1f)).key(1f, rgba(tint, 0f))));
        }
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 32).frames(2, 2, false).rate(Curve.f(0.6f).key(out, 0.6f).key(1f, 0f))
                .spawnOffset(0, 0, -0.2f).spawnRadius(0.25f).speed(0.005f, 0.02f).life(14, 24).size(0.03f, 0.05f)
                .gravity(-0.006f).emission(2f).colorOverLife(Curve.color(1f, 0.9f, 0.5f, 1f).key(1f, rgba(tint, 0f))));
        fx.add(new LightEmitter(0, 0, -0.2f).brightness(Curve.f(0f).key(in, 1.5f).key(out, 1.5f).key(1f, 0f)).radius(Curve.f(6f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        return fx;
    }

    // ------------------------------------------------------------------ Thunder Acceleration

    /** Charge: branching arcs jumping between five nodes around the blade (re-seeded every 2 ticks), sparks, a flicker. */
    static VfxEffect thunderCharge(VfxLibrary.Params p) {
        float ticks = p.a() > 0f ? p.a() : 10f;
        Player player = owner(p);
        VfxEffect fx = new VfxEffect(VfxIds.THUNDER_CHARGE, ticks + 1f, p.seed()).cull(2f);
        onBlade(fx, player, p.pos());
        int nodes = 5;
        float[][] node = new float[nodes][];
        for (int k = 0; k < nodes; k++) {
            float ang = k * Mth.TWO_PI / nodes + 0.4f;
            float r = 0.16f + 0.08f * (k % 2);
            node[k] = new float[]{Mth.cos(ang) * r, Mth.sin(ang) * r, Mth.lerp(k / (float) (nodes - 1), GUARD, TIP * 0.9f)};
        }
        Curve<Vector4f> arcColor = Curve.of(Curve.COLOR, rgba(THUNDER, 0.6f)).key(0.7f, rgba(THUNDER_CORE, 1f)).key(1f, rgba(THUNDER_CORE, 0f));
        for (int k = 0; k < nodes; k++) {
            float[] a = node[k], b = node[(k + 2) % nodes];
            fx.add(new BoltEmitter((e, partial) -> new Vec3[]{e.toWorld(a[0], a[1], a[2], partial), e.toWorld(b[0], b[1], b[2], partial)})
                    .shape(3, 0.1, 0.25f, 2).width(Curve.f(0.03f).key(1f, 0.06f)).color(arcColor).emission(Curve.f(2.6f)));
        }
        fx.add(new BoltEmitter((e, partial) -> new Vec3[]{e.toWorld(0, 0, GUARD, partial), e.toWorld(0, 0, TIP, partial)})
                .shape(3, 0.06, 0f, 1).width(Curve.f(0.02f).key(1f, 0.05f)).color(arcColor).emission(Curve.f(3f)));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 32).frames(0, 0, false).rate(Curve.f(1f).key(1f, 4f))
                .spawnOffset(0, 0, -0.2f).spawnRadius(0.3f).speed(0.02f, 0.08f).life(3, 6).size(0.03f, 0.05f).stretch(1.5f)
                .emission(2.4f).colorOverLife(Curve.color(1, 1, 1, 1).key(1f, rgba(THUNDER, 0f))));
        fx.add(new LightEmitter(0, 0, -0.2f).brightness(Curve.f(0.3f).key(0.5f, 0.9f).key(0.6f, 0.5f).key(1f, 1.8f)).radius(Curve.f(4f))
                .color(Curve.of(Curve.COLOR, rgba(THUNDER, 1))));
        return fx;
    }

    /** The dash: a blue-white streak behind the blade for the dash ticks ({@code a}), then it detaches and fades. */
    static VfxEffect thunderDash(VfxLibrary.Params p) {
        float ticks = p.a() > 0f ? p.a() : 4f;
        Player player = owner(p);
        VfxEffect fx = new VfxEffect(VfxIds.THUNDER_DASH, ticks + 3f, p.seed()).cull(Math.max(4f, p.b()));
        onBlade(fx, player, p.pos());
        RibbonEmitter streak = new RibbonEmitter(9f)
                .layer(new RibbonEmitter.Layer(VfxMaterial.WIND_BODY, 0f, 1f,
                        Curve.of(Curve.COLOR, rgba(THUNDER, 0.55f)).key(1f, rgba(THUNDER, 0f)), Curve.f(1.4f).key(1f, 2.2f), 0.6f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.ENERGY_CORE, 0.3f, 0.7f,
                        Curve.of(Curve.COLOR, rgba(THUNDER_CORE, 1f)).key(0.6f, rgba(THUNDER, 0.7f)).key(1f, rgba(THUNDER, 0f)),
                        Curve.f(1f).key(1f, 0.4f), 2.4f, 0.22f))
                .layer(new RibbonEmitter.Layer(VfxMaterial.DISTORTION, 0f, 1f,
                        Curve.of(Curve.COLOR, new Vector4f(1, 1, 1, 1)).key(1f, new Vector4f(1, 1, 1, 0)), Curve.f(1.5f),
                        0.5f * distortion(), 0.8f));
        if (player != null) {
            streak.anchor((e, partial) -> {
                BladeFrames.Frame f = BladeFrames.get(player, partial);
                return new Vec3[]{f.point(0, 0f), f.point(0, -36f)};
            });
        } else {
            streak.anchor((e, partial) -> new Vec3[]{e.toWorld(0, 0, GUARD, partial), e.toWorld(0, 0, TIP, partial)});
        }
        fx.add(streak);
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 48).frames(0, 0, false).rate(Curve.f(6f))
                .spawnRadius(0.4f).speed(0.02f, 0.1f).life(4, 9).size(0.03f, 0.06f).stretch(1.8f).emission(2.4f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.4f, rgba(THUNDER, 1f)).key(1f, rgba(THUNDER, 0f))));
        return fx;
    }

    /** Arrival: a bright flash of light, an expanding energy ring and sparks thrown off the surface. */
    static VfxEffect thunderArrive(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.THUNDER_ARRIVE, 16, p.seed()).at(p.pos()).scale(p.scale()).cull(6);
        fx.add(new LightEmitter(0, 0.3f, 0).brightness(Curve.f(4f).key(0.15f, 2.5f).key(0.25f, 3.5f).key(0.6f, 0f)).radius(Curve.f(12f))
                .color(Curve.of(Curve.COLOR, rgba(THUNDER_CORE, 1))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 2).frames(1, 1, false).burst(1).speed(0, 0).life(4, 4)
                .size(1.4f, 1.6f).spin(10).emission(2f).sizeOverLife(Curve.f(0.6f).key(0.3f, 1f, Ease.QUAD_OUT).key(1f, 0.2f))
                .colorOverLife(fade(THUNDER_CORE, 1f, 0.2f)));
        fx.add(new MeshEmitter(Meshes.ring(segments(), 0.25f, 0.1f), VfxMaterial.ENERGY_CORE).offset(Curve.v(new Vec3(0, -0.3, 0)))
                .uniformScale(Curve.f(0.3f).key(1f, 2.6f, Ease.EXPO_OUT)).window(0f, 0.5f).color(fade(THUNDER, 0.9f, 0f))
                .emission(Curve.f(2.2f)));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 48).frames(0, 0, false).burst(26).cone(0, 1, 0, 80)
                .speed(0.18f, 0.5f).life(5, 12).size(0.04f, 0.07f).gravity(0.04f).drag(0.06f).stretch(2f).emission(2.4f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.3f, rgba(THUNDER, 1)).key(1f, rgba(THUNDER, 0))));
        return fx;
    }

    /**
     * Delayed discharge: a branching bolt runs from the end of the dash back to its start ({@code dir} × {@code b}
     * blocks over 6 ticks) with a light and sparks at its head, then flickers out.
     */
    static VfxEffect thunderDischarge(VfxLibrary.Params p) {
        float len = Math.max(0.5f, p.b());
        float runTicks = 6f;
        VfxEffect fx = new VfxEffect(VfxIds.THUNDER_DISCHARGE, 18, p.seed()).cull(len + 2f);
        Vec3 from = p.pos(), d = p.dir().normalize();
        fx.following(partial -> from.add(d.scale(len * Mth.clamp(fx.time(partial) / runTicks, 0f, 1f))));
        float runFrac = runTicks / 18f;
        Curve<Vector4f> boltColor = Curve.of(Curve.COLOR, rgba(THUNDER_CORE, 1f)).key(runFrac + 0.1f, rgba(THUNDER_CORE, 1f))
                .key(runFrac + 0.2f, rgba(THUNDER, 0.6f)).key(runFrac + 0.24f, rgba(THUNDER_CORE, 1f)).key(1f, rgba(THUNDER, 0f), Ease.QUAD_IN);
        fx.add(new BoltEmitter((e, partial) -> new Vec3[]{from, e.origin(partial)})
                .shape(5, 0.5 + len * 0.04, 0.35f, 1).width(Curve.f(0.2f)).color(boltColor).emission(Curve.f(3f)));
        fx.add(new BoltEmitter((e, partial) -> new Vec3[]{from, e.origin(partial)})
                .shape(5, 0.9 + len * 0.06, 0.25f, 2).width(Curve.f(0.08f)).color(boltColor).emission(Curve.f(2.2f)));
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(3f).key(runFrac, 3f).key(1f, 0f)).radius(Curve.f(9f))
                .color(Curve.of(Curve.COLOR, rgba(THUNDER, 1))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 64).frames(0, 0, false).rate(Curve.f(6f).key(runFrac, 6f).key(runFrac + 0.02f, 0f))
                .spawnRadius(0.3f).speed(0.1f, 0.35f).life(4, 9).size(0.04f, 0.07f).gravity(0.03f).stretch(2f).emission(2.4f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.3f, rgba(THUNDER, 1)).key(1f, rgba(THUNDER, 0))));
        return fx;
    }

    /** One afterimage of the sword left along the dash: a blade silhouette that dissolves away. */
    static VfxEffect thunderAfterimage(VfxLibrary.Params p) {
        Quaternionf rotation = com.intelligentevolution.skill.AbilityGeometry.frame(p.dir().reverse(), p.a());
        return afterimage(p.pos(), rotation, p.seed());
    }

    static VfxEffect afterimage(Vec3 centre, Quaternionf rotation, int seed) {
        VfxEffect fx = new VfxEffect(VfxIds.THUNDER_AFTERIMAGE, 14, seed).at(centre).cull(1.5f);
        fx.orientation().set(rotation);
        VfxMesh blade = Meshes.swordSilhouette(TIP, GUARD, 0.575f, EDGE * 1.1f, 0.25f);
        fx.add(new MeshEmitter(blade, VfxMaterial.DISSOLVE).color(Curve.of(Curve.COLOR, rgba(0x6F9CFF, 0.9f)))
                .emission(Curve.f(2.4f)).param(Curve.f(0.12f).key(1f, 1f, Ease.QUAD_IN)));
        fx.add(new MeshEmitter(blade, VfxMaterial.ENERGY_CORE).scale(Curve.v(new Vec3(0.55, 1, 0.97))).window(0f, 0.45f)
                .color(fade(THUNDER_CORE, 0.8f, 0f)).emission(Curve.f(2f)));
        return fx;
    }

    private AbilityVfx() {}
}
