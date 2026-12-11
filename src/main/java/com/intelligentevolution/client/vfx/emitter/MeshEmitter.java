package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxMaterial;
import com.intelligentevolution.client.vfx.VfxRenderContext;
import com.intelligentevolution.client.vfx.geom.VfxMesh;
import com.intelligentevolution.client.vfx.timeline.Curve;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Draws a mesh with a material. Tracks run over the emitter's own window of the effect timeline ({@link #window}):
 * offset (local blocks), rotation (local Euler degrees, applied Y then X then Z), scale (per axis), colour, emission
 * and the material parameter.
 */
public final class MeshEmitter implements VfxEmitter {
    private final VfxMesh mesh;
    private final VfxMaterial material;
    private Curve<Vec3> offset = Curve.v(Vec3.ZERO);
    private Curve<Vec3> rotation = Curve.v(Vec3.ZERO);
    private Curve<Vec3> scale = Curve.v(new Vec3(1, 1, 1));
    private Curve<Vector4f> color = Curve.color(1, 1, 1, 1);
    private Curve<Float> emission = Curve.f(1f);
    private Curve<Float> param = Curve.f(0f);
    private Curve<Float> uniform;
    private float from = 0f, to = 1f;
    private int seedOffset;

    public MeshEmitter(VfxMesh mesh, VfxMaterial material) {
        this.mesh = mesh;
        this.material = material;
    }

    public MeshEmitter offset(Curve<Vec3> c) { offset = c; return this; }
    public MeshEmitter rotation(Curve<Vec3> c) { rotation = c; return this; }
    public MeshEmitter scale(Curve<Vec3> c) { scale = c; return this; }
    public MeshEmitter uniformScale(Curve<Float> c) { uniform = c; return this; }
    public MeshEmitter color(Curve<Vector4f> c) { color = c; return this; }
    public MeshEmitter emission(Curve<Float> c) { emission = c; return this; }
    public MeshEmitter param(Curve<Float> c) { param = c; return this; }
    public MeshEmitter seedOffset(int s) { seedOffset = s; return this; }

    /** Visible only between these fractions of the effect timeline; tracks are evaluated over this window. */
    public MeshEmitter window(float from, float to) {
        this.from = from;
        this.to = to;
        return this;
    }

    @Override
    public void render(VfxEffect fx, VfxRenderContext ctx) {
        float p = fx.progress(ctx.partial);
        if (!fx.emitting() || p < from || p > to) return;
        float t = to > from ? (p - from) / (to - from) : 1f;
        Vector4f col = color.at(t);
        if (col.w <= 0.003f) return;
        if (material == VfxMaterial.DISTORTION && !ctx.quality.distortion()) return;

        Vec3 off = offset.at(t);
        Vec3 rot = rotation.at(t);
        Vec3 sc = uniform != null ? new Vec3(1, 1, 1).scale(uniform.at(t)) : scale.at(t);
        Quaternionf local = new Quaternionf()
                .rotateY((float) rot.y * Mth.DEG_TO_RAD)
                .rotateX((float) rot.x * Mth.DEG_TO_RAD)
                .rotateZ((float) rot.z * Mth.DEG_TO_RAD);
        Quaternionf world = new Quaternionf(fx.orientation()).mul(local);
        float s = fx.scale();
        if (uniform == null && sc.x == 0 && sc.y == 0 && sc.z == 0) return;
        Matrix4f m = new Matrix4f()
                .rotate(fx.orientation())
                .scale(s)
                .translate((float) off.x, (float) off.y, (float) off.z)
                .rotate(local)
                .scale((float) sc.x, (float) sc.y, (float) sc.z);
        Vec3 o = fx.origin(ctx.partial);

        float light = material.additive() ? 1f : fx.light;
        ctx.shade(emission.at(t), param.at(t), fx.seed + seedOffset, fx.time(ctx.partial), light);
        VertexConsumer vc = ctx.buffer(material);
        Vector3f pos = new Vector3f(), nrm = new Vector3f();
        Vector4f vcol = new Vector4f();
        int n = mesh.vertexCount();
        for (int i = 0; i < n; i++) {
            m.transformPosition(mesh.get(i, 0), mesh.get(i, 1), mesh.get(i, 2), pos);
            world.transform(mesh.get(i, 5), mesh.get(i, 6), mesh.get(i, 7), nrm);
            vcol.set(col.x, col.y, col.z, col.w * mesh.get(i, 8));
            ctx.vertex(vc, o.x + pos.x, o.y + pos.y, o.z + pos.z, vcol, mesh.get(i, 3), mesh.get(i, 4), nrm.x, nrm.y, nrm.z);
        }
        ctx.countQuads(n / 4);
    }
}
