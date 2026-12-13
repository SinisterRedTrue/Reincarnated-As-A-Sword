package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.vfx.emitter.BillboardEmitter;
import com.intelligentevolution.client.vfx.emitter.BoltEmitter;
import com.intelligentevolution.client.vfx.emitter.LightEmitter;
import com.intelligentevolution.client.vfx.emitter.MeshEmitter;
import com.intelligentevolution.client.vfx.emitter.RibbonEmitter;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.client.vfx.timeline.Ease;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.world.phys.Vec3;

import static com.intelligentevolution.client.vfx.AbilityVfx.envelope;
import static com.intelligentevolution.client.vfx.VfxLibrary.fade;
import static com.intelligentevolution.client.vfx.VfxLibrary.rgba;

/** Separate silhouettes and motion for the three recipes. Anchors use the authoritative projectile or rendered blade. */
final class CombinationVfx {
    private static final int PLASMA_HOT = 0xFFF9F1;

    static VfxEffect tempest(VfxLibrary.Params p) {
        int color = p.colorOr(0xFF9140);
        VfxEffect fx = travel(p, false);
        var crescent = Meshes.crescent(AbilityVfx.segments(), 2.2f, 110f, 0.38f, 0.85f, 0.76f);
        fx.add(new MeshEmitter(crescent, VfxMaterial.FLAME).scale(Curve.v(new Vec3(1.02, 2.3, 1)))
                .color(envelope(color, 0.85f, 0.07f, 0.77f)).param(Curve.f(0.12f)).emission(Curve.f(0.84f)));
        fx.add(new MeshEmitter(crescent, VfxMaterial.ENERGY_CORE).scale(Curve.v(new Vec3(0.98, 0.43, 1)))
                .color(envelope(0xFFBD6A, 0.68f, 0.04f, 0.7f)).emission(Curve.f(1.35f)));
        for (int sign : new int[]{-1, 1}) {
            float tip = sign * 1.65f;
            fx.add(new RibbonEmitter(10).anchor((effect, pt) -> new Vec3[]{
                            effect.toWorld(tip, -0.07f, -0.9f, pt), effect.toWorld(tip, 0.09f, -0.9f, pt)})
                    .layer(new RibbonEmitter.Layer(VfxMaterial.FLAME, 0f, 1f,
                            Curve.of(Curve.COLOR, rgba(color, 0.72f)).key(1f, rgba(0xA43224, 0f)),
                            Curve.f(0.55f).key(0.6f, 3.2f).key(1f, 5f), 1.3f)));
        }
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 27).frames(0, 0, false).rate(Curve.f(1.5f).key(1f, 0f))
                .cone(0, 0.4f, -1, 45).speed(0.04f, 0.2f).life(5, 12).size(0.03f, 0.075f)
                .colorOverLife(fade(color, 0.95f, 0.6f)).gravity(-0.012f).stretch(2f));
        return fx;
    }

    static VfxEffect severance(VfxLibrary.Params p) {
        int color = p.colorOr(0x9CD8FF);
        VfxEffect fx = travel(p, true);
        var blade = Meshes.crescent(AbilityVfx.segments(), 2.2f, 110f, 0.25f, 0.8f, 0.85f);
        fx.add(new MeshEmitter(blade, VfxMaterial.WIND_BODY).scale(Curve.v(new Vec3(1.06, 1.7, 1.3)))
                .color(envelope(color, 0.55f, 0.03f, 0.65f)));
        fx.add(new MeshEmitter(blade, VfxMaterial.ENERGY_CORE).scale(Curve.v(new Vec3(1, 0.22, 1)))
                .color(envelope(0xEDF8FF, 0.96f, 0.03f, 0.68f)).emission(Curve.f(2.7f)));
        fx.add(new MeshEmitter(blade, VfxMaterial.DISTORTION).scale(Curve.v(new Vec3(1.1, 2.6, 1)))
                .color(envelope(0xFFFFFF, 1f, 0.03f, 0.7f)).param(Curve.f(1.25f * VfxLibrary.distortion())));
        for (int side : new int[]{-1, 1}) {
            fx.add(new BoltEmitter((effect, pt) -> new Vec3[]{effect.toWorld(side * 1.25f, 0, -0.43f, pt),
                    effect.toWorld(side * 0.72f, side * 0.23f, -2.4f, pt)}).shape(4, 0.32, 0.52f, 2)
                    .width(Curve.f(0.045f).key(1f, 0.009f)).color(fade(color, 0.96f, 0.5f)));
        }
        return fx;
    }

    static VfxEffect plasma(VfxLibrary.Params p) {
        VfxEffect fx = bladeEffect(VfxIds.PLASMA_EDGE, p, Math.max(1f, p.a()));
        var skin = Meshes.bladeFlame(12, 0.13f, AbilityVfx.TIP, 0.081f, 0.032f, 0.075f);
        fx.add(new MeshEmitter(skin, VfxMaterial.ENERGY_CORE)
                .color(envelope(PLASMA_HOT, 0.76f, 0.055f, 0.88f)).emission(Curve.f(1.85f).key(1f, 0.9f)));
        fx.add(new MeshEmitter(skin, VfxMaterial.FLAME).scale(Curve.v(new Vec3(1.16, 1.28, 1)))
                .color(envelope(p.colorOr(0xFFC5F5), 0.54f, 0.04f, 0.88f)).param(Curve.f(0.18f)));
        for (int side : new int[]{-1, 1}) {
            fx.add(new BoltEmitter((effect, pt) -> new Vec3[]{effect.toWorld(side * 0.057f, 0, 0.09f, pt),
                    effect.toWorld(0, 0, AbilityVfx.TIP, pt)}).shape(3, 0.032, 0.15f, 2)
                    .width(Curve.f(0.031f).key(1f, 0.007f)).color(envelope(0xFFC4FA, 0.93f, 0.025f, 0.9f)));
        }
        fx.add(new LightEmitter(0, 0, -0.25f).brightness(Curve.f(0.75f).key(1f, 0f)).radius(Curve.f(2.7f))
                .color(Curve.of(Curve.COLOR, rgba(p.colorOr(0xFFBADF), 1f))));
        return fx;
    }

    static VfxEffect windup(VfxLibrary.Params p) {
        int tint = p.colorOr(0xEAD3FF);
        VfxEffect fx = bladeEffect(VfxIds.COMBO_WINDUP, p, 10);
        fx.add(new MeshEmitter(Meshes.ring(16, 0.21f, 0), VfxMaterial.ENERGY_CORE)
                .uniformScale(Curve.f(0.58f).key(0.8f, 0.08f, Ease.QUAD_IN))
                .color(envelope(tint, 0.55f, 0.1f, 0.65f)).emission(Curve.f(1.8f)));
        fx.add(new BoltEmitter((effect, pt) -> new Vec3[]{effect.toWorld(0, 0, 0.14f, pt), effect.toWorld(0, 0, -0.51f, pt)})
                .shape(3, p.a() == 0 ? 0.047 : 0.15, 0.27f, 2).color(fade(tint, 0.8f, 0.7f)));
        return fx;
    }

    static VfxEffect plasmaContact(VfxLibrary.Params p) { return contact(VfxIds.PLASMA_DISCHARGE, p, 2); }
    static VfxEffect tempestContact(VfxLibrary.Params p) { return contact(VfxIds.TEMPEST_CONTACT, p, 0); }
    static VfxEffect severanceContact(VfxLibrary.Params p) { return contact(VfxIds.SEVERANCE_CONTACT, p, 1); }

    private static VfxEffect contact(net.minecraft.resources.ResourceLocation id, VfxLibrary.Params p, int type) {
        int color = p.colorOr(0xF5DCFF);
        VfxEffect fx = new VfxEffect(id, type == 0 ? 20 : 13, p.seed()).at(p.pos()).facing(p.dir(), type == 0 ? 25 : 0).cull(4);
        var core = Meshes.ring(20, 0.17f, 0f);
        fx.add(new MeshEmitter(core, type == 0 ? VfxMaterial.FLAME : VfxMaterial.ENERGY_CORE)
                .uniformScale(Curve.f(0.09f).key(0.8f, type == 2 ? 0.87f : 1.45f, Ease.EXPO_OUT))
                .rotation(Curve.v(new Vec3(type == 0 ? 36 : 90, 0, 0))).color(fade(color, 0.85f, 0.25f)));
        if (type != 0) {
            for (int side : new int[]{-1, 1}) {
                fx.add(new BoltEmitter((effect, pt) -> new Vec3[]{p.pos(),
                                effect.toWorld(side * (type == 2 ? 0.19f : 0.60f), side * 0.19f, type == 2 ? 1.3f : 0.78f, pt)})
                        .shape(4, type == 2 ? 0.1 : 0.35, 0.52f, 2).width(Curve.f(0.055f).key(1f, 0.004f))
                        .color(fade(color, 0.95f, 0.45f)));
            }
        }
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 17).frames(0, 0, false).burst(type == 0 ? 12 : 7)
                .cone(0, 0, 1, type == 2 ? 21 : 68).speed(0.1f, 0.36f).life(6, 11).size(0.022f, 0.06f)
                .stretch(3f).colorOverLife(fade(color, 1f, 0.42f)));
        return fx;
    }

    private static VfxEffect travel(VfxLibrary.Params p, boolean fast) {
        float speed = Math.max(0.2f, p.c());
        float distance = Math.max(0.1f, p.b());
        VfxEffect fx = new VfxEffect(fast ? VfxIds.THUNDER_SEVERANCE : VfxIds.INFERNAL_TEMPEST,
                distance / speed + (fast ? 5 : 8), p.seed()).cull(4.5f);
        Vec3 dir = p.dir().normalize();
        return fx.following(pt -> {
            float ticks = Math.min(fx.time(pt), distance / speed);
            float travelled = Math.max(0f, ticks * speed);
            fx.facing(dir, p.a() + (fast ? 0f : ticks * 11f));
            fx.scale(p.scale() * (fast ? 1f : 1f + 0.36f * travelled / distance));
            return p.pos().add(dir.scale(travelled));
        });
    }

    private static VfxEffect bladeEffect(net.minecraft.resources.ResourceLocation id, VfxLibrary.Params p, float ticks) {
        VfxEffect fx = new VfxEffect(id, ticks, p.seed()).cull(3f);
        fx.owner = p.ownerId();
        return AbilityVfx.onBlade(fx, AbilityVfx.owner(p), p.pos());
    }

    private CombinationVfx() {}
}
