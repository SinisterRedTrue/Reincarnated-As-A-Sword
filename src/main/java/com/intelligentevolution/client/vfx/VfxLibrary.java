package com.intelligentevolution.client.vfx;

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
import com.intelligentevolution.config.IEClientConfig;
import com.intelligentevolution.network.VfxEventPayload;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Named effects built from emitters (Java builders for fast iteration; data files come later). Each factory takes
 * {@link Params} and returns an effect ready for {@link VfxManager#play}.
 */
public final class VfxLibrary {
    public record Params(Vec3 pos, Vec3 dir, float scale, int color, int ownerId, int seed, float a, float b, float c) {
        public Params(Vec3 pos, Vec3 dir, float scale, int color, int ownerId, int seed) {
            this(pos, dir, scale, color, ownerId, seed, 0f, 0f, 0f);
        }

        public int colorOr(int fallback) {
            return color == -1 ? fallback : color;
        }
    }

    private static final Map<ResourceLocation, Function<Params, VfxEffect>> FACTORIES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Integer> PLAYS = new java.util.HashMap<>();

    static {
        FACTORIES.put(VfxIds.IMPACT_SPARK, VfxLibrary::impactSpark);
        FACTORIES.put(VfxIds.CRESCENT_SLASH, VfxLibrary::crescentSlash);
        FACTORIES.put(VfxIds.LIGHTNING_STRIKE, VfxLibrary::lightningStrike);
        FACTORIES.put(VfxIds.FLAME_BURST, VfxLibrary::flameBurst);
        FACTORIES.put(VfxIds.PRESSURE_RING, VfxLibrary::pressureRing);
        FACTORIES.put(VfxIds.DISSOLVE_ORB, VfxLibrary::dissolveOrb);
        FACTORIES.put(VfxIds.GROUND_SCORCH, VfxLibrary::groundScorch);
        FACTORIES.put(VfxIds.AIR_SLASH, AbilityVfx::airSlash);
        FACTORIES.put(VfxIds.AIR_SLASH_HIT, AbilityVfx::airSlashHit);
        FACTORIES.put(VfxIds.FLAME_CRESCENT, AbilityVfx::flameCrescent);
        FACTORIES.put(VfxIds.FLAME_AURA, AbilityVfx::flameAura);
        FACTORIES.put(VfxIds.THUNDER_CHARGE, AbilityVfx::thunderCharge);
        FACTORIES.put(VfxIds.THUNDER_DASH, AbilityVfx::thunderDash);
        FACTORIES.put(VfxIds.THUNDER_ARRIVE, AbilityVfx::thunderArrive);
        FACTORIES.put(VfxIds.THUNDER_DISCHARGE, AbilityVfx::thunderDischarge);
        FACTORIES.put(VfxIds.THUNDER_AFTERIMAGE, AbilityVfx::thunderAfterimage);
        FACTORIES.put(VfxIds.CRYSTAL, CrystalVfx::preview);
        FACTORIES.put(VfxIds.CRYSTAL_CONTACT, CrystalVfx::contact);
        FACTORIES.put(VfxIds.CRYSTAL_ABSORBED, CrystalVfx::absorbed);
        FACTORIES.put(VfxIds.EVOLUTION, EvolutionVfx::evolution);
        FACTORIES.put(VfxIds.RESONANCE_STEP, ResonanceVfx::step);
        FACTORIES.put(VfxIds.RESONANCE_PULSE, ResonanceVfx::pulse);
        FACTORIES.put(VfxIds.RESONANCE_RUSH, ResonanceVfx::rush);
        FACTORIES.put(VfxIds.RESONANCE_HANDOFF, ResonanceVfx::handoff);
        FACTORIES.put(VfxIds.RESONANCE_OVERDRIVE, ResonanceVfx::overdrive);
        FACTORIES.put(VfxIds.RESONANCE_COUNTER, ResonanceVfx::counter);
        FACTORIES.put(VfxIds.RESONANCE_CLASH, ResonanceVfx::clash);
        FACTORIES.put(VfxIds.RESONANCE_REINFORCE, ResonanceVfx::reinforce);
        FACTORIES.put(VfxIds.RESONANCE_PARRY, ResonanceVfx::parry);
        FACTORIES.put(VfxIds.RESONANCE_WARD, ResonanceVfx::ward);
        FACTORIES.put(VfxIds.INFERNAL_TEMPEST, CombinationVfx::tempest);
        FACTORIES.put(VfxIds.THUNDER_SEVERANCE, CombinationVfx::severance);
        FACTORIES.put(VfxIds.PLASMA_EDGE, CombinationVfx::plasma);
        FACTORIES.put(VfxIds.PLASMA_DISCHARGE, CombinationVfx::plasmaContact);
        FACTORIES.put(VfxIds.COMBO_WINDUP, CombinationVfx::windup);
        FACTORIES.put(VfxIds.TEMPEST_CONTACT, CombinationVfx::tempestContact);
        FACTORIES.put(VfxIds.SEVERANCE_CONTACT, CombinationVfx::severanceContact);
    }

    public static void play(VfxEventPayload p) {
        play(p.id(), new Params(p.pos(), p.dir(), p.scale(), p.color(), p.ownerId(), p.seed(), p.a(), p.b(), p.c()));
    }

    public static @Nullable VfxEffect play(ResourceLocation id, Params params) {
        Function<Params, VfxEffect> f = FACTORIES.get(id);
        if (f == null) return null;
        PLAYS.merge(id, 1, Integer::sum);
        VfxEffect fx = f.apply(params);
        fx.owner = params.ownerId();
        return VfxManager.play(fx);
    }

    /** A Thunder Acceleration afterimage of a blade drawn at {@code centre} with {@code rotation}. */
    public static VfxEffect afterimage(Vec3 centre, org.joml.Quaternionf rotation, int seed) {
        PLAYS.merge(VfxIds.THUNDER_AFTERIMAGE, 1, Integer::sum);
        return AbilityVfx.afterimage(centre, rotation, seed);
    }

    /** How many times an effect was played since launch (capture checks). */
    public static int plays(ResourceLocation id) {
        return PLAYS.getOrDefault(id, 0);
    }

    public static @Nullable VfxEffect create(ResourceLocation id, Params params) {
        Function<Params, VfxEffect> f = FACTORIES.get(id);
        return f == null ? null : f.apply(params);
    }

    // ---- palette ----
    static final int MANA = 0x9FE6FF, AIR = 0xD8F4FF, FIRE = 0xFF7A1F, THUNDER = 0x9CC8FF, PRESSURE = 0xE8F0FF;

    static Vector4f rgba(int rgb, float a) {
        return new Vector4f(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, a);
    }

    static Curve<Vector4f> fade(int rgb, float a, float holdUntil) {
        return Curve.of(Curve.COLOR, rgba(rgb, a)).key(holdUntil, rgba(rgb, a)).key(1f, rgba(rgb, 0f), Ease.QUAD_IN);
    }

    static float distortion() {
        return IEClientConfig.DISTORTION.get().floatValue();
    }

    private static int segments() {
        return VfxQuality.current().meshSegments();
    }

    // ---- effects ----

    /** Hit spark: velocity-stretched sparks along the hit direction, a flash, a shock ring, a short light. */
    static VfxEffect impactSpark(Params p) {
        int tint = p.colorOr(MANA);
        VfxEffect fx = new VfxEffect(VfxIds.IMPACT_SPARK, 10, p.seed()).at(p.pos()).facing(p.dir(), 0).scale(p.scale()).cull(2);
        VfxMesh ring = Meshes.ring(Math.max(12, segments() / 2), 0.35f, 0f);
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 48).frames(0, 0, false).burst(16).cone(0, 0.2f, 1, 70)
                .speed(0.25f, 0.65f).life(4, 9).size(0.05f, 0.09f).gravity(0.03f).drag(0.18f).stretch(2.5f).emission(2f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.3f, rgba(tint, 1f)).key(1f, rgba(tint, 0f))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 2).frames(1, 1, false).burst(1).speed(0, 0).life(4, 4)
                .size(0.9f, 1.1f).spin(8).emission(1.6f).sizeOverLife(Curve.f(0.6f).key(0.3f, 1f, Ease.QUAD_OUT).key(1f, 0.2f))
                .colorOverLife(fade(0xFFFFFF, 1f, 0.2f)));
        fx.add(new MeshEmitter(ring, VfxMaterial.ENERGY_CORE).rotation(Curve.v(new Vec3(90, 0, 0)))
                .uniformScale(Curve.f(0.15f).key(1f, 1.1f, Ease.EXPO_OUT)).window(0f, 0.6f)
                .color(fade(tint, 0.9f, 0f)).emission(Curve.f(2.5f)));
        fx.add(new MeshEmitter(ring, VfxMaterial.DISTORTION).rotation(Curve.v(new Vec3(90, 0, 0)))
                .uniformScale(Curve.f(0.2f).key(1f, 1.3f, Ease.EXPO_OUT)).window(0f, 0.6f)
                .color(fade(0xFFFFFF, 1f, 0f)).param(Curve.f(0.5f * distortion())));
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(2f).key(0.5f, 0f, Ease.QUAD_OUT)).radius(Curve.f(4f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        return fx;
    }

    /**
     * Flying crescent wave (base of Air Slash): bright energy core inside a translucent wind body, refraction around it,
     * wind ribbons off both tips, wisps shed behind, a travelling light.
     */
    static VfxEffect crescentSlash(Params p) {
        int tint = p.colorOr(AIR);
        float travel = 14f, radius = 2.2f, arcDeg = 110f;
        VfxEffect fx = new VfxEffect(VfxIds.CRESCENT_SLASH, 22, p.seed()).facing(p.dir(), 0).scale(p.scale()).cull(radius + 2);
        Vec3 start = p.pos(), dir = p.dir().normalize();
        float scale = p.scale();
        fx.following(partial -> start.add(dir.scale(travel * scale * Ease.QUAD_OUT.apply(fx.progress(partial)))));
        VfxMesh crescent = Meshes.crescent(segments(), radius, arcDeg, 0.3f, 0.8f, 0.8f);
        Curve<Vector4f> life = Curve.of(Curve.COLOR, rgba(tint, 0f)).key(0.08f, rgba(tint, 1f)).key(0.7f, rgba(tint, 1f))
                .key(1f, rgba(tint, 0f), Ease.QUAD_IN);
        fx.add(new MeshEmitter(crescent, VfxMaterial.WIND_BODY).scale(Curve.v(new Vec3(1.04, 1.8, 1.04)))
                .color(Curve.of(Curve.COLOR, rgba(tint, 0f)).key(0.1f, rgba(tint, 0.55f)).key(0.7f, rgba(tint, 0.45f)).key(1f, rgba(tint, 0f))));
        fx.add(new MeshEmitter(crescent, VfxMaterial.ENERGY_CORE).scale(Curve.v(new Vec3(1, 0.55, 1)))
                .color(life).emission(Curve.f(2.4f).key(1f, 1.2f)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.DISTORTION).scale(Curve.v(new Vec3(1.08, 2.2, 1.08)))
                .color(life).param(Curve.f(0.8f * distortion())));
        float tipX = radius * Mth.sin(arcDeg * 0.5f * Mth.DEG_TO_RAD);
        float tipZ = radius * Mth.cos(arcDeg * 0.5f * Mth.DEG_TO_RAD) - radius;
        for (int side = -1; side <= 1; side += 2) {
            float sx = side * tipX;
            fx.add(new RibbonEmitter(7f).anchor((e, partial) -> new Vec3[]{e.toWorld(sx, -0.12f, tipZ, partial), e.toWorld(sx, 0.12f, tipZ, partial)})
                    .layer(new RibbonEmitter.Layer(VfxMaterial.WIND_BODY, 0f, 1f,
                            Curve.of(Curve.COLOR, rgba(tint, 0.7f)).key(1f, rgba(tint, 0f)), Curve.f(1f).key(1f, 2.2f), 0.4f)));
        }
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 64).frames(8, 11, false).rate(Curve.f(3f).key(0.75f, 3f).key(0.8f, 0f))
                .spawnRadius(1.4f).cone(0, 0, -1, 40).speed(0.02f, 0.06f).life(8, 14).size(0.5f, 0.9f).spin(6)
                .colorOverLife(Curve.of(Curve.COLOR, rgba(tint, 0.6f)).key(1f, rgba(tint, 0f))));
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(0f).key(0.1f, 1.4f).key(0.8f, 1.2f).key(1f, 0f)).radius(Curve.f(6f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        return fx;
    }

    /** Lightning from the sky: two re-seeded branching bolts, a flash light, a pressure ring, sparks, a scorch mark. */
    static VfxEffect lightningStrike(Params p) {
        int tint = p.colorOr(THUNDER);
        VfxEffect fx = new VfxEffect(VfxIds.LIGHTNING_STRIKE, 60, p.seed()).at(p.pos()).scale(p.scale()).cull(24);
        float ox = (fx.random.nextFloat() - 0.5f) * 6f, oz = (fx.random.nextFloat() - 0.5f) * 6f;
        Curve<Vector4f> boltColor = Curve.of(Curve.COLOR, rgba(tint, 1f)).key(0.12f, rgba(tint, 1f)).key(0.2f, rgba(tint, 0f));
        for (int i = 0; i < 2; i++) {
            float w = i == 0 ? 0.45f : 0.22f;
            fx.add(new BoltEmitter((e, partial) -> new Vec3[]{e.toWorld(ox, 22, oz, partial), e.origin(partial)})
                    .shape(6, 2.4, 0.3f, 2).width(Curve.f(w)).color(boltColor).emission(Curve.f(i == 0 ? 3f : 2f)));
        }
        fx.add(new LightEmitter(0, 1.5f, 0).brightness(Curve.f(4f).key(0.06f, 2f).key(0.1f, 4f).key(0.25f, 0f)).radius(Curve.f(14f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        fx.add(new MeshEmitter(Meshes.ring(segments(), 0.3f, 0.15f), VfxMaterial.ENERGY_CORE).offset(Curve.v(new Vec3(0, 0.05, 0)))
                .uniformScale(Curve.f(0.3f).key(1f, 4f, Ease.EXPO_OUT)).window(0f, 0.25f).color(fade(tint, 0.9f, 0f))
                .emission(Curve.f(2f)));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 48).frames(0, 0, false).burst(24).cone(0, 1, 0, 75)
                .speed(0.2f, 0.55f).life(6, 14).size(0.05f, 0.08f).gravity(0.04f).drag(0.08f).stretch(2f).emission(2.2f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.3f, rgba(tint, 1)).key(1f, rgba(tint, 0))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 24).frames(4, 7, false).rate(Curve.f(3f).key(0.12f, 3f).key(0.15f, 0f))
                .spawnRadius(0.8f).cone(0, 1, 0, 60).speed(0.02f, 0.05f).life(25, 40).size(0.8f, 1.4f).spin(2).drag(0.02f)
                .sizeOverLife(Curve.f(0.6f).key(1f, 1.3f)).colorOverLife(Curve.color(0.35f, 0.35f, 0.38f, 0.55f).key(1f, new Vector4f(0.35f, 0.35f, 0.38f, 0f))));
        fx.add(new DecalEmitter(DecalEmitter.SCORCH, 3f).radius(Curve.f(1.7f))
                .color(Curve.color(0.06f, 0.06f, 0.08f, 0.85f).key(0.7f, new Vector4f(0.06f, 0.06f, 0.08f, 0.85f)).key(1f, new Vector4f(0.06f, 0.06f, 0.08f, 0f)))
                .emission(Curve.f(1.2f).key(0.3f, 0f)));
        return fx;
    }

    /** Burst of flame tongues rising, embers, smoke, an orange light and a scorch mark. */
    static VfxEffect flameBurst(Params p) {
        int tint = p.colorOr(FIRE);
        VfxEffect fx = new VfxEffect(VfxIds.FLAME_BURST, 34, p.seed()).at(p.pos()).scale(p.scale()).cull(4);
        fx.add(new BillboardEmitter(VfxMaterial.FLAME, 128).burst(14).rate(Curve.f(8f).key(0.55f, 5f).key(0.6f, 0f))
                .spawnRadius(0.55f).cone(0, 1, 0, 25).speed(0.06f, 0.14f).life(9, 16).size(0.22f, 0.42f)
                .gravity(-0.005f).drag(0.05f).stretch(5f).emission(1.25f)
                .sizeOverLife(Curve.f(0.6f).key(0.3f, 1f).key(1f, 0.3f))
                .colorOverLife(Curve.of(Curve.COLOR, rgba(tint, 1f)).key(0.6f, rgba(tint, 0.8f)).key(1f, rgba(tint, 0f))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 48).frames(2, 2, false).rate(Curve.f(2f).key(0.6f, 2f).key(0.65f, 0f))
                .spawnRadius(0.4f).cone(0, 1, 0, 50).speed(0.08f, 0.22f).life(15, 30).size(0.05f, 0.08f).gravity(-0.003f).drag(0.04f)
                .emission(2f).colorOverLife(Curve.color(1f, 0.95f, 0.6f, 1f).key(0.5f, rgba(tint, 1f)).key(1f, rgba(tint, 0f))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 32).frames(4, 7, false).rate(Curve.f(1.5f).key(0.7f, 1f).key(0.75f, 0f))
                .spawnOffset(0, 1f, 0).spawnRadius(0.4f).cone(0, 1, 0, 25).speed(0.03f, 0.06f).life(25, 40).size(0.6f, 1.2f).spin(2)
                .sizeOverLife(Curve.f(0.5f).key(1f, 1.4f)).colorOverLife(Curve.color(0.2f, 0.18f, 0.17f, 0f).key(0.15f, new Vector4f(0.2f, 0.18f, 0.17f, 0.5f)).key(1f, new Vector4f(0.2f, 0.18f, 0.17f, 0f))));
        fx.add(new LightEmitter(0, 0.8f, 0).brightness(Curve.f(0f).key(0.08f, 2.2f).key(0.6f, 1.8f).key(1f, 0f)).radius(Curve.f(8f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        fx.add(new DecalEmitter(DecalEmitter.SCORCH, 2f).radius(Curve.f(1.1f))
                .color(Curve.color(0.08f, 0.05f, 0.04f, 0f).key(0.2f, new Vector4f(0.08f, 0.05f, 0.04f, 0.7f)).key(0.8f, new Vector4f(0.08f, 0.05f, 0.04f, 0.7f)).key(1f, new Vector4f(0.08f, 0.05f, 0.04f, 0f)))
                .emission(Curve.f(0f).key(0.2f, 1f).key(0.7f, 0f)));
        return fx;
    }

    /** Expanding pressure ring along the ground: energy band, wind band, refraction, ground ring and dust. */
    static VfxEffect pressureRing(Params p) {
        int tint = p.colorOr(PRESSURE);
        VfxEffect fx = new VfxEffect(VfxIds.PRESSURE_RING, 18, p.seed()).at(p.pos()).scale(p.scale()).cull(8);
        Curve<Float> grow = Curve.f(0.5f).key(1f, 7f, Ease.EXPO_OUT);
        fx.add(new MeshEmitter(Meshes.ring(segments(), 0.18f, 0.1f), VfxMaterial.ENERGY_CORE).offset(Curve.v(new Vec3(0, 0.1, 0)))
                .uniformScale(grow).color(fade(tint, 0.9f, 0.2f)).emission(Curve.f(1.6f)));
        fx.add(new MeshEmitter(Meshes.ring(segments(), 0.35f, 0.45f), VfxMaterial.WIND_BODY).offset(Curve.v(new Vec3(0, 0.05, 0)))
                .uniformScale(Curve.f(0.6f).key(1f, 7.4f, Ease.EXPO_OUT)).color(fade(tint, 0.5f, 0.2f)));
        fx.add(new MeshEmitter(Meshes.ring(segments(), 0.3f, 0.5f), VfxMaterial.DISTORTION)
                .uniformScale(Curve.f(0.6f).key(1f, 7.4f, Ease.EXPO_OUT)).color(fade(0xFFFFFF, 1f, 0f)).param(Curve.f(1f * distortion())));
        fx.add(new DecalEmitter(DecalEmitter.RING, 2f).radius(Curve.f(0.5f).key(1f, 6.5f, Ease.EXPO_OUT))
                .color(fade(tint, 0.6f, 0.3f)).emission(Curve.f(0.6f)));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 48).frames(12, 12, false).burst(30).spawnRadius(0.6f)
                .cone(0, 1, 0, 85).speed(0.15f, 0.3f).life(14, 24).size(0.3f, 0.6f).drag(0.12f).gravity(0.01f).spin(4)
                .colorOverLife(Curve.color(0.62f, 0.58f, 0.52f, 0.6f).key(1f, new Vector4f(0.62f, 0.58f, 0.52f, 0f))));
        return fx;
    }

    /** Glowing orb that dissolves away from noise, leaving a bright eroding edge. */
    static VfxEffect dissolveOrb(Params p) {
        int tint = p.colorOr(MANA);
        VfxEffect fx = new VfxEffect(VfxIds.DISSOLVE_ORB, 44, p.seed()).at(p.pos()).scale(p.scale()).cull(2);
        VfxMesh sphere = Meshes.sphere(Math.max(12, segments() / 2), Math.max(8, segments() / 4));
        fx.add(new MeshEmitter(sphere, VfxMaterial.DISSOLVE).uniformScale(Curve.f(0.9f))
                .rotation(Curve.v(Vec3.ZERO).key(1f, new Vec3(0, 120, 0)))
                .color(Curve.of(Curve.COLOR, rgba(0x4A6A8A, 1f))).emission(Curve.f(2.5f))
                .param(Curve.f(0f).key(0.3f, 0f).key(1f, 1f, Ease.QUAD_IN)));
        fx.add(new MeshEmitter(sphere, VfxMaterial.ENERGY_CORE).uniformScale(Curve.f(0.55f).key(1f, 0.2f))
                .color(fade(tint, 1f, 0.4f)).emission(Curve.f(1.5f)));
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(1.2f).key(1f, 0f)).radius(Curve.f(5f))
                .color(Curve.of(Curve.COLOR, rgba(tint, 1))));
        return fx;
    }

    /** Scorch mark with lingering smoke. */
    static VfxEffect groundScorch(Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.GROUND_SCORCH, 80, p.seed()).at(p.pos()).scale(p.scale()).cull(3);
        fx.add(new DecalEmitter(DecalEmitter.SCORCH, 3f).radius(Curve.f(1.8f))
                .color(Curve.color(0.05f, 0.04f, 0.04f, 0.9f).key(0.75f, new Vector4f(0.05f, 0.04f, 0.04f, 0.9f)).key(1f, new Vector4f(0.05f, 0.04f, 0.04f, 0f)))
                .emission(Curve.f(0.8f).key(0.4f, 0f)));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 32).frames(4, 7, false).rate(Curve.f(0.8f).key(0.6f, 0.4f).key(0.7f, 0f))
                .spawnRadius(1f).cone(0, 1, 0, 20).speed(0.02f, 0.04f).life(30, 45).size(0.7f, 1.2f).spin(1.5f)
                .sizeOverLife(Curve.f(0.5f).key(1f, 1.5f)).colorOverLife(Curve.color(0.25f, 0.24f, 0.24f, 0f).key(0.2f, new Vector4f(0.25f, 0.24f, 0.24f, 0.45f)).key(1f, new Vector4f(0.25f, 0.24f, 0.24f, 0f))));
        return fx;
    }

    private VfxLibrary() {}
}
