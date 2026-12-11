package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxMaterial;
import com.intelligentevolution.client.vfx.VfxRenderContext;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Quad on the surface below the effect (ring, soft disc or scorch), aligned to the hit face's normal. Looks for a
 * surface once, on the first tick, up to {@code reach} blocks down; draws nothing if there is none.
 */
public final class DecalEmitter implements VfxEmitter {
    public static final int DISC = 0, RING = 1, SCORCH = 2;
    private final int shape;
    private final float reach;
    private Curve<Float> radius = Curve.f(1f);
    private Curve<Vector4f> color = Curve.color(1, 1, 1, 1);
    private Curve<Float> emission = Curve.f(0f);
    private @Nullable Vec3 pos;
    private @Nullable Vector3f normal;
    private boolean searched;
    private float lingerTicks;

    public DecalEmitter(int shape, float reach) {
        this.shape = shape;
        this.reach = reach;
    }

    public DecalEmitter radius(Curve<Float> c) { radius = c; return this; }
    public DecalEmitter color(Curve<Vector4f> c) { color = c; return this; }
    public DecalEmitter emission(Curve<Float> c) { emission = c; return this; }

    public boolean placed() {
        return pos != null;
    }

    @Override
    public void tick(VfxEffect fx) {
        if (searched) return;
        searched = true;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 o = fx.origin(1f);
        BlockHitResult hit = level.clip(new ClipContext(o.add(0, 0.5, 0), o.subtract(0, reach, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        if (hit.getType() != HitResult.Type.BLOCK) return;
        Vector3f n = hit.getDirection().step();
        normal = n;
        pos = hit.getLocation().add(n.x * 0.015, n.y * 0.015, n.z * 0.015);
    }

    @Override
    public void render(VfxEffect fx, VfxRenderContext ctx) {
        if (pos == null || normal == null || !fx.emitting()) return;
        float p = fx.progress(ctx.partial);
        Vector4f c = color.at(p);
        float r = radius.at(p) * fx.scale();
        if (c.w <= 0.003f || r <= 0.01f) return;
        Vector3f n = normal;
        Vector3f t = Math.abs(n.y) > 0.9f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        t.cross(n).normalize();
        float rot = (fx.seed % 360) * Mth.DEG_TO_RAD;
        Vector3f b = new Vector3f(n).cross(t);
        Vector3f tr = new Vector3f(t).mul(Mth.cos(rot)).add(new Vector3f(b).mul(Mth.sin(rot))).mul(r);
        Vector3f br = new Vector3f(n).cross(tr);
        Vec3 T = new Vec3(tr.x, tr.y, tr.z), B = new Vec3(br.x, br.y, br.z);
        ctx.shade(emission.at(p), shape, fx.seed, fx.time(ctx.partial), fx.light);
        VertexConsumer vc = ctx.buffer(VfxMaterial.DECAL);
        ctx.quad(vc, pos.subtract(T).subtract(B), pos.subtract(T).add(B), pos.add(T).add(B), pos.add(T).subtract(B), c, 0, 0, 1, 1, n);
    }
}
