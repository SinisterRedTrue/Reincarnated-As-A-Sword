package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.client.vfx.emitter.BillboardEmitter;
import com.intelligentevolution.client.vfx.emitter.LightEmitter;
import com.intelligentevolution.client.vfx.emitter.MeshEmitter;
import com.intelligentevolution.client.vfx.emitter.VfxEmitter;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.client.vfx.geom.VfxMesh;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.client.vfx.timeline.Ease;
import com.intelligentevolution.vfx.VfxIds;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import static com.intelligentevolution.client.vfx.VfxLibrary.fade;
import static com.intelligentevolution.client.vfx.VfxLibrary.rgba;

/**
 * Magic crystal visuals. A resting crystal is a faceted shell (dissolve material: swirling, rim-lit, slightly see
 * through) around a glowing core. A hit fractures the shell in place, sends physical shards away from the contact,
 * then draws the released energy into the real sword's core.
 * The finale (a flash on the sword's core) is the separate {@link VfxIds#CRYSTAL_ABSORBED} event.
 */
public final class CrystalVfx {
    /** Model point of the sword's core gem (the geo model's {@code fx_core} bone), pixels. */
    public static final float CORE_MODEL_Z = 3.7f;

    /** What the visuals need to know about one crystal, read every frame. */
    public interface View {
        Vec3 centre(float partial);

        int color();

        int rarity();

        /** 0..1 through the absorption, 0 when nobody absorbs it. */
        float absorb(float partial);

        /** The absorbing sword's core gem, or null. */
        @Nullable Vec3 core(float partial);

        /** False once the crystal is gone (absorbed, expired, out of range). */
        boolean present();

        default boolean drawIdleCore() { return true; }
    }

    public static Vec3 swordCore(Player player, float partial) {
        return BladeFrames.get(player, partial).point(0f, CORE_MODEL_Z);
    }

    static VfxEffect contact(VfxLibrary.Params p) {
        int color = p.colorOr(0xB59CFF);
        boolean rare = p.a() >= 2;
        Vec3 d = p.dir();
        VfxEffect fx = new VfxEffect(VfxIds.CRYSTAL_CONTACT, 13, p.seed()).at(p.pos()).cull(2f);
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, rare ? 20 : 10).frames(0, 0, false).burst(rare ? 16 : 7)
                .cone((float) d.x, 0.35f, (float) d.z, 42).speed(0.08f, 0.22f).life(5, 10)
                .gravity(-0.02f).stretch(2.5f).size(0.025f, 0.045f).emission(1.8f)
                .colorOverLife(Curve.color(1, 0.96f, 0.87f, 1f).key(0.37f, rgba(color, 0.84f)).key(1f, rgba(color, 0))));
        if (rare && VfxQuality.current().lights()
                && VfxManager.count(active -> active.id.equals(VfxIds.CRYSTAL_CONTACT) && active.tag.equals("fracture_light")) < 3) {
            fx.tag = "fracture_light";
            fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(1.7f).key(1f, 0f, Ease.QUAD_IN))
                    .radius(Curve.f(4f)).color(Curve.of(Curve.COLOR, rgba(color, 1f))));
        }
        return fx;
    }

    /** The long-lived effect of one crystal; it fades out by itself once {@link View#present()} turns false. */
    public static VfxEffect crystal(View view, int seed) {
        float size = com.intelligentevolution.crystal.CrystalRarity.byId(view.rarity()).size;
        VfxEffect fx = new VfxEffect(VfxIds.CRYSTAL, 1.0e6f, seed).following(view::centre).cull(5f);
        fx.add(new CrystalEmitter(view, size));
        return fx;
    }

    /** {@code /ie vfx play crystal}: a crystal standing for 5 s (a = rarity 0..2). */
    static VfxEffect preview(VfxLibrary.Params p) {
        int color = p.colorOr(0xB59CFF);
        int rarity = Mth.clamp(Math.round(p.a()), 0, 2);
        VfxEffect[] self = new VfxEffect[1];
        Vec3 pos = p.pos().add(0, 0.6, 0);
        self[0] = crystal(new View() {
            public Vec3 centre(float partial) { return pos; }
            public int color() { return color; }
            public int rarity() { return rarity; }
            public float absorb(float partial) { return 0f; }
            public @Nullable Vec3 core(float partial) { return null; }
            public boolean present() { return self[0] == null || self[0].time(0f) < 100f; }
        }, p.seed());
        return self[0];
    }

    /** Core flash on the sword when a crystal has been absorbed. scale = rarity size, colour = crystal colour. */
    static VfxEffect absorbed(VfxLibrary.Params p) {
        int color = p.colorOr(0xB59CFF);
        VfxEffect fx = new VfxEffect(VfxIds.CRYSTAL_ABSORBED, 20, p.seed()).scale(Mth.clamp(p.scale(), 0.6f, 1.5f)).cull(4);
        Player owner = AbilityVfx.owner(p);
        if (owner != null) fx.following(partial -> swordCore(owner, partial));
        else fx.at(p.pos());
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(2.5f).key(0.25f, 1.5f).key(1f, 0f, Ease.QUAD_IN)).radius(Curve.f(6f))
                .color(Curve.of(Curve.COLOR, rgba(color, 1))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 2).frames(1, 1, false).burst(1).speed(0, 0).life(5, 5)
                .size(0.55f, 0.6f).spin(8).emission(1.8f).sizeOverLife(Curve.f(0.3f).key(0.25f, 1f, Ease.QUAD_OUT).key(1f, 0.1f))
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.4f, rgba(color, 1f)).key(1f, rgba(color, 0f))));
        fx.add(new MeshEmitter(Meshes.sphere(14, 9), VfxMaterial.ENERGY_CORE).uniformScale(Curve.f(0.06f).key(0.5f, 0.24f, Ease.EXPO_OUT))
                .window(0f, 0.45f).color(fade(color, 0.6f, 0.1f)).emission(Curve.f(1.4f)));
        fx.add(new MeshEmitter(Meshes.ring(AbilityVfx.segments(), 0.18f, 0f), VfxMaterial.ENERGY_CORE)
                .uniformScale(Curve.f(0.15f).key(1f, 1.1f, Ease.EXPO_OUT)).window(0f, 0.55f).color(fade(color, 0.7f, 0f))
                .rotation(Curve.v(new Vec3(0, 0, 0)).key(1f, new Vec3(0, 40, 0))).emission(Curve.f(2f)));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 40).frames(0, 0, false).burst(22).cone(0, 1, 0, 180)
                .speed(0.06f, 0.22f).life(8, 16).size(0.03f, 0.06f).gravity(-0.002f).drag(0.08f).stretch(1.6f).emission(2.2f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.35f, rgba(color, 1)).key(1f, rgba(color, 0))));
        return fx;
    }

    // ------------------------------------------------------------------------------------------------ the emitter

    private static final int FRAGMENTS = 13, MOTES = 48;
    private static final VfxMesh[] SHELLS = {Meshes.crystal(0, false), Meshes.crystal(1, false), Meshes.crystal(2, false)};
    private static final VfxMesh[] CORES = {Meshes.crystal(0, true), Meshes.crystal(1, true), Meshes.crystal(2, true)};
    private static final VfxMesh[] SPLINTERS = new VfxMesh[FRAGMENTS];

    static {
        RandomSource random = RandomSource.create(4829L);
        for (int i = 0; i < SPLINTERS.length; i++) SPLINTERS[i] = Meshes.crystalFragment(random.nextFloat(), random.nextFloat());
    }

    /** Shell, core, fragments, strands and motes of one crystal, all driven by its {@link View}. */
    static final class CrystalEmitter implements VfxEmitter {
        private final View view;
        private final float size;
        private final VfxMesh shell, inner;
        private @Nullable Fracture fracture;
        private float lastAbsorb;
        private int goneTicks = -1;
        private float spin;
        private final float breakPoint;

        CrystalEmitter(View view, float size) {
            this.view = view;
            this.size = size;
            this.shell = SHELLS[view.rarity()];
            this.inner = CORES[view.rarity()];
            breakPoint = (view.rarity() == 2 ? CrystalService.RARE_BREAK_TICK : CrystalService.COMMON_BREAK_TICK)
                    / (float) CrystalService.ABSORB_TICKS;
        }

        private static final class Fracture {
            final Vector3f[] fragDir = new Vector3f[FRAGMENTS], fragSpin = new Vector3f[FRAGMENTS];
            final Vec3[] moteStart = new Vec3[MOTES], moteCtrl = new Vec3[MOTES];
            final float[] moteAge = new float[MOTES], moteLife = new float[MOTES];
            int motes;

            Fracture(RandomSource r) {
            for (int i = 0; i < FRAGMENTS; i++) {
                float a = Mth.TWO_PI * i / FRAGMENTS + r.nextFloat() * 0.5f;
                float y = r.nextFloat() * 1.2f - 0.4f;
                fragDir[i] = new Vector3f(Mth.sin(a), y, Mth.cos(a)).normalize();
                fragSpin[i] = new Vector3f(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f).normalize();
            }
            }
        }

        @Override
        public void tick(VfxEffect fx) {
            float a = view.absorb(1f);
            lastAbsorb = a;
            if (a == 0f) spin += 1.5f;
            if (goneTicks >= 0) goneTicks++;
            else if (!view.present()) {
                goneTicks = 0;
                fx.stop();
            }
            if (a > 0f && fracture == null) fracture = new Fracture(fx.random);
            Fracture f = fracture;
            if (f == null) return;
            for (int i = 0; i < f.motes; i++) {
                if (++f.moteAge[i] >= f.moteLife[i]) {
                    int last = --f.motes;
                    f.moteStart[i] = f.moteStart[last];
                    f.moteCtrl[i] = f.moteCtrl[last];
                    f.moteAge[i] = f.moteAge[last];
                    f.moteLife[i] = f.moteLife[last];
                    i--;
                }
            }
            if (a > breakPoint && a < 0.74f && view.core(1f) != null && goneTicks < 0) {
                int n = Math.max(1, Math.round((view.rarity() == 2 ? 4 : 2) * VfxQuality.current().emissionScale()));
                Vec3 c = shellCentre(fx, 1f, a);
                for (int k = 0; k < n && f.motes < MOTES; k++) {
                    Vec3 d = new Vec3(fx.random.nextGaussian(), fx.random.nextGaussian(), fx.random.nextGaussian()).normalize();
                    f.moteStart[f.motes] = c.add(d.scale(0.16 * size));
                    f.moteCtrl[f.motes] = c.add(d.scale(0.6 + fx.random.nextFloat() * 0.4)).add(0, 0.25, 0);
                    f.moteAge[f.motes] = 0;
                    f.moteLife[f.motes] = 9 + fx.random.nextInt(6);
                    f.motes++;
                }
            }
        }

        @Override
        public boolean finished(VfxEffect fx) {
            return goneTicks > 8 && (fracture == null || fracture.motes == 0);
        }

        private Vec3 shellCentre(VfxEffect fx, float partial, float a) {
            double bob = Mth.sin(fx.time(partial) * 0.08f) * 0.04 * (1f - Math.min(1f, a * 16f));
            double recoil = Mth.sin(Math.min(1f, a * 11f) * Mth.PI) * 0.032;
            return fx.origin(partial).add(0, bob + recoil, 0);
        }

        @Override
        public void render(VfxEffect fx, VfxRenderContext ctx) {
            float partial = ctx.partial;
            boolean gone = goneTicks >= 0;
            float a = gone ? lastAbsorb : view.absorb(partial);
            Vec3 centre = shellCentre(fx, partial, a);
            @Nullable Vec3 core = gone ? null : view.core(partial);
            float time = fx.time(partial);
            int color = view.color();

            float yaw = (spin + (a == 0f ? 1.5f * partial : 0f)) * Mth.DEG_TO_RAD;
            Quaternionf rot = new Quaternionf().rotateY(yaw).rotateZ(Mth.sin(time * 0.05f) * 0.08f);

            // shell
            if (a < breakPoint) {
                float fade = gone ? Math.max(0, 1f - (goneTicks + partial) / 8f) : 1f;
                drawMesh(ctx, fx, shell, VfxMaterial.CRYSTAL_SHELL, centre, rot, size, rgba(color, 0.9f * fade),
                        1.4f, a / breakPoint, 0);
            }
            float collapse = Mth.clamp((a - breakPoint) / (1f - breakPoint), 0, 1);
            float coreScale = size * (gone ? Math.max(0f, 1f - (goneTicks + partial) / 6f) : 1f)
                    * (1f + 0.15f * Mth.sin(a * Mth.PI) - 0.85f * collapse) * (0.92f + 0.08f * Mth.sin(time * 0.3f));
            Vec3 corePos = core != null && collapse > 0f ? centre.lerp(core, 0.45 * Ease.QUAD_IN.apply(collapse)) : centre;
            if ((a > 0f || view.drawIdleCore()) && coreScale > 0.01f) {
                drawMesh(ctx, fx, inner, VfxMaterial.ENERGY_CORE, corePos, rot, coreScale, rgba(color, 1f), 1.4f + 1.2f * a, 0f, 7);
            }
            if (!gone && collapse > 0f) {
                renderFragments(ctx, fx, centre, collapse, color);
                if (core != null) renderStrands(ctx, fx, centre, core, collapse, color, time);
            }
            renderMotes(ctx, fx, core, color);
        }

        private void renderFragments(VfxRenderContext ctx, VfxEffect fx, Vec3 centre, float f, int color) {
            if (f >= 0.88f || fracture == null) return;
            int count = Math.max(3, Math.round((view.rarity() == 2 ? FRAGMENTS : 6 + view.rarity() * 2) * ctx.quality.emissionScale()));
            for (int i = 0; i < count; i++) {
                Vector3f d = fracture.fragDir[i];
                float throwDist = (0.10f + 0.78f * Ease.QUAD_OUT.apply(f)) * size;
                Vec3 pos = centre.add(d.x * throwDist, d.y * throwDist + 0.72f * f - 1.35f * f * f, d.z * throwDist);
                Vector3f spinAxis = fracture.fragSpin[i];
                Quaternionf r = new Quaternionf().rotateAxis(f * 9f + i, spinAxis.x, spinAxis.y, spinAxis.z);
                float alpha = 1f - Mth.clamp((f - 0.45f) / 0.43f, 0f, 1f);
                drawMesh(ctx, fx, SPLINTERS[i], VfxMaterial.CRYSTAL_SHELL, pos, r, size, rgba(color, alpha), 1.3f, 0.75f, 13 + i);
            }
        }

        private void renderStrands(VfxRenderContext ctx, VfxEffect fx, Vec3 from, Vec3 to, float a, int color, float time) {
            float alpha = Math.min(1f, a / 0.12f) * (a > 0.92f ? Math.max(0f, (1f - a) / 0.08f) : 1f);
            if (alpha <= 0.01f) return;
            Vec3 d = to.subtract(from);
            double len = d.length();
            if (len < 0.05) return;
            Vec3 dn = d.scale(1.0 / len);
            Vec3 side = dn.cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1.0e-4) side = new Vec3(1, 0, 0);
            side = side.normalize();
            Vec3 up = side.cross(dn).normalize();
            ctx.shade(2.2f, 0f, fx.seed + 21, time, 1f);
            VertexConsumer vc = ctx.buffer(VfxMaterial.ENERGY_CORE);
            Vector4f col = rgba(color, 0.9f * alpha);
            Vector3f n = new Vector3f(0, 1, 0);
            int segments = Math.min(14, ctx.quality.ribbonSegments());
            int strands = Math.max(1, Math.round(3 * ctx.quality.emissionScale()));
            for (int k = 0; k < strands; k++) {
                double phi = time * 0.15 + k * 2.094;
                Vec3 bend = side.scale(Math.cos(phi)).add(up.scale(Math.sin(phi))).scale(len * 0.22);
                Vec3 ctrl = from.add(d.scale(0.5)).add(bend);
                Vec3 prev = null, prevW = null;
                float prevS = 0f;
                for (int i = 0; i <= segments; i++) {
                    float s = (float) i / segments;
                    Vec3 p = bezier(from, ctrl, to, s);
                    double wobble = Mth.sin(time * 0.9f + k * 3f + s * 11f) * 0.035 * Mth.sin(s * Mth.PI);
                    p = p.add(up.scale(wobble));
                    Vec3 next = bezier(from, ctrl, to, Math.min(1f, s + 0.02f));
                    Vec3 tangent = next.subtract(p);
                    if (tangent.lengthSqr() < 1.0e-8) tangent = dn;
                    Vec3 w = tangent.cross(ctx.toCamera(p));
                    w = w.lengthSqr() < 1.0e-8 ? side : w.normalize();
                    w = w.scale(0.03 * (0.6 + 0.4 * Mth.sin(s * Mth.PI)) * (0.85 + 0.15 * Mth.sin(time * 1.7f + k)));
                    if (prev != null) {
                        ctx.quad(vc, prev.subtract(prevW), prev.add(prevW), p.add(w), p.subtract(w), col, prevS, 0f, s, 1f, n);
                    }
                    prev = p;
                    prevW = w;
                    prevS = s;
                }
            }
        }

        private void renderMotes(VfxRenderContext ctx, VfxEffect fx, @Nullable Vec3 core, int color) {
            Fracture f = fracture;
            if (f == null || f.motes == 0) return;
            ctx.shade(2.4f, 0f, fx.seed, fx.time(ctx.partial), 1f);
            VertexConsumer vc = ctx.buffer(VfxMaterial.SPRITE_ADD);
            float cell = 1f / VfxMaterial.SHEET_SIZE;
            Vector3f n = new Vector3f(0, 1, 0);
            for (int i = 0; i < f.motes; i++) {
                Vec3 target = core != null ? core : f.moteCtrl[i];
                float t = Math.min(1f, (f.moteAge[i] + ctx.partial) / f.moteLife[i]);
                Vec3 p = bezier(f.moteStart[i], f.moteCtrl[i], target, (float) Math.pow(t, 1.5));
                Vec3 q = bezier(f.moteStart[i], f.moteCtrl[i], target, (float) Math.pow(Math.max(0f, t - 0.07f), 1.5));
                Vec3 along = p.subtract(q);
                Vec3 w = along.cross(ctx.toCamera(p));
                w = w.lengthSqr() < 1.0e-8 ? new Vec3(ctx.left.x(), ctx.left.y(), ctx.left.z()) : w.normalize();
                w = w.scale(0.025);
                Vec3 head = p.add(along.normalize().scale(0.02));
                Vector4f col = t < 0.5f ? new Vector4f(1, 1, 1, 1) : rgba(color, 1f - (t - 0.5f) * 1.6f);
                ctx.quad(vc, q.subtract(w), q.add(w), head.add(w), head.subtract(w), col, 0f, 0f, cell, cell, n);
            }
        }

        private static Vec3 bezier(Vec3 a, Vec3 b, Vec3 c, float t) {
            float u = 1f - t;
            return a.scale(u * u).add(b.scale(2 * u * t)).add(c.scale(t * t));
        }

        /** Draws {@code mesh} at {@code pos}, rotated and uniformly scaled, with one material and colour. */
        private static void drawMesh(VfxRenderContext ctx, VfxEffect fx, VfxMesh mesh, VfxMaterial material, Vec3 pos,
                                     Quaternionf rot, float scale, Vector4f color, float emission, float param, int seedOffset) {
            if (color.w <= 0.003f) return;
            ctx.shade(emission, param, fx.seed + seedOffset, fx.time(ctx.partial), material.additive() ? 1f : Math.max(fx.light, 0.55f));
            VertexConsumer vc = ctx.buffer(material);
            Vector3f p = new Vector3f(), nrm = new Vector3f();
            Vector4f c = new Vector4f();
            int count = mesh.vertexCount();
            for (int i = 0; i < count; i++) {
                rot.transform(p.set(mesh.get(i, 0), mesh.get(i, 1), mesh.get(i, 2)).mul(scale));
                rot.transform(nrm.set(mesh.get(i, 5), mesh.get(i, 6), mesh.get(i, 7)));
                c.set(color.x, color.y, color.z, color.w * mesh.get(i, 8));
                ctx.vertex(vc, pos.x + p.x, pos.y + p.y, pos.z + p.z, c, mesh.get(i, 3), mesh.get(i, 4), nrm.x, nrm.y, nrm.z);
            }
            ctx.countQuads(count / 4);
        }
    }

    private CrystalVfx() {}
}
