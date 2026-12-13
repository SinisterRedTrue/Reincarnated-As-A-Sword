package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.vfx.emitter.BillboardEmitter;
import com.intelligentevolution.client.vfx.emitter.LightEmitter;
import com.intelligentevolution.client.vfx.emitter.MeshEmitter;
import com.intelligentevolution.client.vfx.emitter.RibbonEmitter;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.client.vfx.geom.VfxMesh;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.client.vfx.timeline.Ease;
import com.intelligentevolution.client.render.BladeFrames;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.intelligentevolution.client.vfx.VfxLibrary.fade;
import static com.intelligentevolution.client.vfx.VfxLibrary.rgba;

final class ResonanceVfx {
    private static final int CYAN = 0x66D5FF, PALE = 0xD6F4FF, GOLD = 0xFFD692, DUST = 0xB99B7E;

    static VfxEffect step(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_STEP, 12, p.seed()).at(p.pos()).facing(p.dir(), 0).cull(4);
        int count = VfxQuality.current().ribbonSegments() <= 8 ? 2 : 3;
        VfxMesh silhouette = strideSilhouette();
        for (int i = 0; i < count; i++) {
            float start = i * 0.105f;
            fx.add(new MeshEmitter(silhouette, VfxMaterial.WIND_BODY)
                    .offset(Curve.v(new Vec3(0, 0, i * 0.57f))).rotation(Curve.v(new Vec3(0, -16, -14)))
                    .color(fade(CYAN, 0.32f - i * 0.055f, 0.12f)).window(start, start + 0.57f));
        }
        fx.add(new MeshEmitter(Meshes.crescent(segments(), 1.2f, 94, 0.18f, 0.9f, 0.85f), VfxMaterial.WIND_BODY)
                .offset(Curve.v(new Vec3(0, 0.29, -0.55)).key(1, new Vec3(0, 0.16, -1.35)))
                .rotation(Curve.v(new Vec3(2, 180, 13))).color(fade(PALE, 0.43f, 0.17f)));
        if (p.a() > 0) fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ALPHA, 30).frames(12, 12, false).burst(12)
                .spawnOffset(0, 0.06f, 0).cone(0, 0.22f, -1, 58).speed(0.06f, 0.25f)
                .life(8, 15).size(0.14f, 0.36f).drag(0.13f).colorOverLife(fade(DUST, 0.46f, 0.16f)));
        return fx;
    }

    static VfxEffect pulse(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_PULSE, 13, p.seed()).at(p.pos()).facing(p.dir(), 0).cull(3);
        ring(fx, p.colorOr(CYAN), 0.14f, 1.55f, new Vec3(0, 0.12, 0), Vec3.ZERO, 0);
        ring(fx, GOLD, 0.27f, 0.82f, new Vec3(0, 0.84, 0), new Vec3(90, 0, 0), 0.13f);
        sparks(fx, p.colorOr(CYAN), 12, 0.07f, 0.34f);
        return fx;
    }

    static VfxEffect rush(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_RUSH, 12, p.seed()).at(p.pos()).facing(p.dir(), -18).cull(4);
        VfxMesh arc = Meshes.crescent(segments(), 1.68f, 139, 0.27f, 0.66f, 0.75f);
        Curve<Vec3> sweep = Curve.v(new Vec3(0, -55, 0)).key(0.44f, new Vec3(0, 37, 0), Ease.QUAD_OUT)
                .key(1, new Vec3(0, 54, 0));
        fx.add(new MeshEmitter(arc, VfxMaterial.WIND_BODY).rotation(sweep).offset(Curve.v(new Vec3(0, 0, 0.91)))
                .color(fade(CYAN, 0.72f, 0.22f)).param(Curve.f(0.45f)));
        fx.add(new MeshEmitter(arc, VfxMaterial.ENERGY_CORE).rotation(sweep).offset(Curve.v(new Vec3(0, 0, 0.93)))
                .scale(Curve.v(new Vec3(1, 0.33, 1))).emission(Curve.f(1.58f)).color(fade(PALE, 0.95f, 0.15f)));
        sparks(fx, CYAN, 17, 0.16f, 0.45f);
        return fx;
    }

    static VfxEffect handoff(VfxLibrary.Params p) {
        Vec3 start = p.pos(), direction = p.dir().normalize();
        float length = Mth.clamp(p.a(), 0, 32);
        float duration = Mth.clamp(p.b(), 5, 8);
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_HANDOFF, duration, p.seed()).facing(direction, 0).cull(3);
        fx.following(partial -> {
            double t = Mth.clamp(fx.time(partial) / duration, 0, 1);
            return start.add(direction.scale(length * t * t * (3 - 2 * t))).add(0, Math.sin(Math.PI * t) * 0.42, 0);
        });
        threads(fx, CYAN, 0.18f, 0.59f);
        fx.add(new MeshEmitter(Meshes.swordSilhouette(-0.57f, 0.13f, 0.38f, 0.065f, 0.19f), VfxMaterial.ENERGY_CORE)
                .color(fade(PALE, 0.82f, 0.56f)).rotation(Curve.v(new Vec3(0, 180, 23)).key(1, new Vec3(-52, 180, 0))));
        return fx;
    }

    static VfxEffect overdrive(VfxLibrary.Params p) {
        int tint = p.colorOr(CYAN);
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_OVERDRIVE, 21, p.seed()).at(p.pos()).facing(p.dir(), 0).cull(4);
        fx.following(partial -> {
            if (Minecraft.getInstance().level != null
                    && Minecraft.getInstance().level.getEntity(p.ownerId()) instanceof net.minecraft.world.entity.player.Player owner) {
                if (SwordFormService.isSword(owner))
                    return BladeFrames.get(owner, partial).centre().subtract(0, 0.52, 0);
                return owner.getPosition(partial);
            }
            return p.pos();
        });
        ring(fx, tint, 0.65f, 1.7f, new Vec3(0, 0.12, 0), new Vec3(11, 0, 6), 0);
        ring(fx, GOLD, 0.48f, 1.23f, new Vec3(0, 0.90, 0), new Vec3(16, 0, -21), 0.22f);
        crest(fx);
        threads(fx, tint, 0.63f, 0.95f);
        fx.add(new LightEmitter(0, 0.52f, 0).color(Curve.of(Curve.COLOR, rgba(tint, 1)))
                .brightness(Curve.f(0.4f).key(0.16f, 0.84f).key(1, 0f)).radius(Curve.f(4f).key(1, 0.4f)));
        return fx;
    }

    static VfxEffect clash(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_CLASH, 13, p.seed()).at(p.pos()).facing(p.dir(), 0).cull(3);
        ring(fx, p.colorOr(GOLD), 0.14f, 1.45f, Vec3.ZERO, new Vec3(90, 0, -19), 0);
        sparks(fx, p.colorOr(GOLD), 22, 0.20f, 0.56f);
        return fx;
    }

    static VfxEffect counter(VfxLibrary.Params p) {
        VfxEffect fx = AbilityVfx.airSlash(VfxIds.RESONANCE_COUNTER, new VfxLibrary.Params(
                p.pos(), p.dir(), p.scale(), CYAN, p.ownerId(), p.seed(), p.a(), p.b(), p.c()));
        sparks(fx, GOLD, 18, 0.15f, 0.46f);
        ring(fx, CYAN, 0.45f, 1.5f, Vec3.ZERO, new Vec3(90, 0, 0), 0);
        return fx;
    }

    static VfxEffect reinforce(VfxLibrary.Params p) {
        int tint = p.colorOr(GOLD);
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_REINFORCE, 10, p.seed()).at(p.pos()).facing(p.dir(), -12).cull(3);
        VfxMesh edge = Meshes.crescent(segments(), 1.15f, 106, 0.19f, 0.76f, 0.9f);
        Curve<Vec3> path = Curve.v(new Vec3(0, 0, -0.25)).key(1, new Vec3(0, 0, 1.02), Ease.QUAD_OUT);
        fx.add(new MeshEmitter(edge, VfxMaterial.WIND_BODY).offset(path).color(fade(tint, 0.76f, 0.1f)));
        fx.add(new MeshEmitter(edge, VfxMaterial.ENERGY_CORE).offset(path).emission(Curve.f(1.7f))
                .scale(Curve.v(new Vec3(1f, 0.6f, 1f))).color(fade(PALE, 0.85f, 0.15f)));
        fx.add(new MeshEmitter(edge, VfxMaterial.DISTORTION).offset(path).emission(Curve.f(0.25f * VfxLibrary.distortion()))
                .color(fade(0xFFFFFF, 0.35f, 0.13f)));
        sparks(fx, tint, 9, 0.16f, 0.42f);
        return fx;
    }

    static VfxEffect parry(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_PARRY, 9, p.seed()).at(p.pos()).facing(p.dir(), 0).cull(2);
        ring(fx, PALE, 0.1f, 0.85f, Vec3.ZERO, new Vec3(90, 0, -14), 0);
        sparks(fx, 0xFFEACD, 13, 0.12f, 0.49f);
        return fx;
    }

    static VfxEffect ward(VfxLibrary.Params p) {
        VfxEffect fx = new VfxEffect(VfxIds.RESONANCE_WARD, 16, p.seed()).at(p.pos()).facing(p.dir(), 0).cull(2);
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(p.ownerId()) instanceof net.minecraft.world.entity.player.Player owner)
            fx.following(partial -> owner.getPosition(partial).add(0, 0.85, 0));
        VfxMesh rib = Meshes.crescent(segments(), 0.61f, 83, 0.055f, 0.74f, 1f);
        for (int i = 0; i < 3; i++) {
            fx.add(new MeshEmitter(rib, VfxMaterial.ENERGY_CORE).rotation(Curve.v(new Vec3(73, i * 120, 0)))
                    .color(fade(i == 1 ? GOLD : CYAN, 0.62f, 0.5f)).emission(Curve.f(1.16f)));
        }
        return fx;
    }

    private static int segments() { return VfxQuality.current().meshSegments(); }

    private static void sparks(VfxEffect fx, int tint, int count, float slow, float fast) {
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 36).frames(0, 0, false).burst(count)
                .cone(0, 0.15f, 1, 68).speed(slow, fast).life(5, 13).size(0.035f, 0.095f).drag(0.17f)
                .stretch(3.2f).colorOverLife(fade(tint, 0.88f, 0.12f)));
    }

    private static void ring(VfxEffect fx, int tint, float initial, float end, Vec3 offset, Vec3 rot, float delay) {
        fx.add(new MeshEmitter(Meshes.ring(segments(), 0.105f, 0.028f), VfxMaterial.ENERGY_CORE)
                .rotation(Curve.v(rot)).offset(Curve.v(offset)).color(fade(tint, 0.65f, 0.2f))
                .uniformScale(Curve.f(initial).key(1, end, Ease.QUAD_OUT)).window(delay, 1));
    }

    private static void threads(VfxEffect fx, int tint, float radius, float height) {
        for (int index = 0; index < 2; index++) {
            double phase = index * Math.PI;
            fx.add(new RibbonEmitter(5f).anchor((e, partial) -> {
                double theta = e.progress(partial) * Math.PI * 3.2 + phase;
                float x = (float) Math.cos(theta) * radius, z = (float) Math.sin(theta) * radius;
                float y = height + 0.26f * (float) Math.sin(theta * 0.6);
                return new Vec3[]{e.toWorld(x, y, z, partial), e.toWorld(x * 1.07f, y + 0.055f, z * 1.07f, partial)};
            }).layer(new RibbonEmitter.Layer(VfxMaterial.ENERGY_CORE, 0, 1,
                    fade(tint, 0.64f, 0.17f), Curve.f(1f).key(1, 0.15f), 1.3f)));
        }
    }

    private static void crest(VfxEffect fx) {
        VfxMesh mesh = new VfxMesh();
        limb(mesh, 0, -0.30f, 0, 0.36f, 0.06f);
        limb(mesh, -0.23f, 0.03f, 0.23f, 0.03f, 0.042f);
        limb(mesh, 0, 0.26f, 0.14f, 0.05f, 0.025f);
        limb(mesh, 0.14f, 0.05f, 0, -0.20f, 0.025f);
        limb(mesh, 0, -0.20f, -0.14f, 0.05f, 0.025f);
        limb(mesh, -0.14f, 0.05f, 0, 0.26f, 0.025f);
        fx.add(new MeshEmitter(mesh, VfxMaterial.ENERGY_CORE)
                .offset(Curve.v(new Vec3(0, 2.00, 0.12)).key(1, new Vec3(0, 2.46, 0.12)))
                .uniformScale(Curve.f(0.44f).key(0.24f, 1.1f).key(1, 0.93f))
                .color(fade(GOLD, 0.8f, 0.42f)));
    }

    private static VfxMesh strideSilhouette() {
        VfxMesh mesh = new VfxMesh();
        limb(mesh, 0, 1.57f, 0, 1.82f, 0.17f);
        limb(mesh, 0, 0.87f, 0, 1.56f, 0.245f);
        limb(mesh, -0.28f, 1.41f, -0.51f, 1.02f, 0.088f);
        limb(mesh, 0.27f, 1.43f, 0.46f, 1.18f, 0.091f);
        limb(mesh, -0.108f, 0.92f, -0.38f, 0.12f, 0.105f);
        limb(mesh, 0.11f, 0.92f, 0.28f, 0.44f, 0.105f);
        limb(mesh, 0.28f, 0.44f, 0.46f, 0.09f, 0.079f);
        return mesh;
    }

    private static void limb(VfxMesh mesh, float x, float y, float tx, float ty, float width) {
        float length = (float) Math.hypot(tx - x, ty - y);
        float nx = -(ty - y) * width / length, ny = (tx - x) * width / length;
        mesh.vertex(x + nx, y + ny, 0, 0, 0.2f, 0, 0, 1, 0.85f);
        mesh.vertex(x - nx, y - ny, 0, 0, 0.8f, 0, 0, 1, 0.85f);
        mesh.vertex(tx - nx * 0.82f, ty - ny * 0.82f, 0, 1, 0.8f, 0, 0, 1, 0.92f);
        mesh.vertex(tx + nx * 0.82f, ty + ny * 0.82f, 0, 1, 0.2f, 0, 0, 1, 0.92f);
    }

    private ResonanceVfx() {}
}
