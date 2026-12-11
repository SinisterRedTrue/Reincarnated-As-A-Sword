package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.vfx.emitter.BillboardEmitter;
import com.intelligentevolution.client.vfx.emitter.LightEmitter;
import com.intelligentevolution.client.vfx.emitter.MeshEmitter;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.intelligentevolution.client.vfx.timeline.Ease;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import static com.intelligentevolution.client.vfx.VfxLibrary.fade;
import static com.intelligentevolution.client.vfx.VfxLibrary.rgba;

/**
 * The sword evolving. The new model is swapped in the moment the stage syncs, so the effect opens on a white flash that
 * hides the swap, then rings out (one horizontal ring, one upright ring turning with the sword), and finally lets
 * motes drift upward for two seconds while the light settles. Stage III adds a second, wider ring.
 */
final class EvolutionVfx {
    static VfxEffect evolution(VfxLibrary.Params p) {
        int color = p.colorOr(0x9FD8FF);
        int stage = Math.max(2, Math.round(p.a()));
        VfxEffect fx = new VfxEffect(VfxIds.EVOLUTION, 60, p.seed()).cull(6);
        Player owner = AbilityVfx.owner(p);
        if (owner != null) fx.following(partial -> CrystalVfx.swordCore(owner, partial));
        else fx.at(p.pos());

        // flash, then a slow settle (FlashLimit compresses the peak when reduced flashing is on)
        fx.add(new LightEmitter(0, 0, 0).brightness(Curve.f(3.2f).key(0.12f, 1.6f, Ease.QUAD_OUT).key(1f, 0f, Ease.QUAD_IN))
                .radius(Curve.f(9f).key(1f, 5f)).color(Curve.of(Curve.COLOR, rgba(color, 1))));
        fx.add(new MeshEmitter(Meshes.sphere(16, 10), VfxMaterial.ENERGY_CORE)
                .uniformScale(Curve.f(0.1f).key(0.18f, 0.55f, Ease.EXPO_OUT).key(0.35f, 0.3f))
                .window(0f, 0.35f).color(fade(0xFFFFFF, 0.9f, 0.05f)).emission(Curve.f(2.2f)));

        // rings: flat shock ring, and an upright one spinning about the vertical
        fx.add(new MeshEmitter(Meshes.ring(AbilityVfx.segments(), 0.12f, 0f), VfxMaterial.ENERGY_CORE)
                .uniformScale(Curve.f(0.2f).key(1f, 2.6f, Ease.EXPO_OUT)).window(0f, 0.5f).color(fade(color, 0.8f, 0.1f))
                .emission(Curve.f(2.2f)));
        fx.add(new MeshEmitter(Meshes.ring(AbilityVfx.segments(), 0.08f, 0f), VfxMaterial.ENERGY_CORE)
                .uniformScale(Curve.f(0.3f).key(1f, 1.6f, Ease.EXPO_OUT)).window(0.05f, 0.65f).color(fade(color, 0.7f, 0.2f))
                .rotation(Curve.v(new Vec3(90, 0, 0)).key(1f, new Vec3(90, 0, 180))).emission(Curve.f(2f)));
        if (stage >= 3) {
            fx.add(new MeshEmitter(Meshes.ring(AbilityVfx.segments(), 0.06f, 0f), VfxMaterial.ENERGY_CORE)
                    .uniformScale(Curve.f(0.4f).key(1f, 4f, Ease.EXPO_OUT)).window(0.1f, 0.75f).color(fade(color, 0.6f, 0.2f))
                    .rotation(Curve.v(new Vec3(0, 0, 0)).key(1f, new Vec3(0, 90, 0))).emission(Curve.f(2f)));
        }

        // star sprite at the core, sparks outward, and motes that keep rising after the flash
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 2).frames(1, 1, false).burst(1).speed(0, 0).life(14, 14)
                .size(1.1f, 1.2f).spin(4).emission(2f).sizeOverLife(Curve.f(0.2f).key(0.2f, 1f, Ease.QUAD_OUT).key(1f, 0.1f))
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.4f, rgba(color, 1f)).key(1f, rgba(color, 0f))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 60).frames(0, 0, false).burst(40).cone(0, 1, 0, 180)
                .speed(0.12f, 0.35f).life(10, 22).size(0.03f, 0.07f).drag(0.1f).stretch(2f).emission(2.4f)
                .colorOverLife(Curve.color(1, 1, 1, 1).key(0.3f, rgba(color, 1)).key(1f, rgba(color, 0))));
        fx.add(new BillboardEmitter(VfxMaterial.SPRITE_ADD, 50).frames(0, 0, false).rate(Curve.f(1.2f).key(0.8f, 0f)).cone(0, 1, 0, 70)
                .speed(0.02f, 0.06f).life(24, 40).size(0.025f, 0.05f).gravity(-0.003f).drag(0.02f).emission(1.8f)
                .colorOverLife(Curve.color(1, 1, 1, 0).key(0.2f, rgba(color, 1)).key(1f, rgba(color, 0))));
        return fx;
    }

    private EvolutionVfx() {}
}
