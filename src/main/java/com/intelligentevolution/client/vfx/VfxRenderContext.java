package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.fx.FlashLimit;
import com.intelligentevolution.config.IEClientConfig;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Per-frame drawing state. Vertices are written in camera-relative world coordinates (the level stage's pose stack
 * is the identity; the camera rotation lives in the model-view matrix).
 * <p>
 * NEW_ENTITY packing read by {@code vfx/vfx.vsh}:
 * <ul>
 *   <li>Color: tint rgb, opacity a</li>
 *   <li>UV0: u along the shape, v across it (0..1, 0.5 = centre line); sprite atlas uv for sprite materials</li>
 *   <li>UV1: x = emission × 100, y = material parameter × 1000 (dissolve threshold, distortion strength, decal shape)</li>
 *   <li>UV2: x = noise seed (0..1023) + world light (0..31) × 1024, y = effect clock in tenths of a tick (wraps)</li>
 *   <li>Normal: surface normal in world space (fresnel, distortion direction)</li>
 * </ul>
 * The clock comes from the effect, not the wall clock, so a hit-stopped effect freezes its noise too.
 */
public final class VfxRenderContext {
    public final Vec3 cam;
    public final float partial;
    public final VfxQuality quality;
    /** Camera basis in world space. */
    public final Vector3f left, up, look;
    /** Client setting "Reduced flashing", read once per frame: bright peaks are compressed by {@link FlashLimit}. */
    public final boolean reducedFlashing = IEClientConfig.REDUCED_FLASHING.get();
    private final MultiBufferSource buffers;
    boolean distortionUsed;
    int quads;

    // current shading values (set by shade(), used by vertex())
    private int uv1x, uv1y, uv2x, uv2y;

    VfxRenderContext(Vec3 cam, float partial, VfxQuality quality, Vector3f left, Vector3f up, Vector3f look, MultiBufferSource buffers) {
        this.cam = cam;
        this.partial = partial;
        this.quality = quality;
        this.left = left;
        this.up = up;
        this.look = look;
        this.buffers = buffers;
    }

    public VertexConsumer buffer(VfxMaterial material) {
        if (material == VfxMaterial.DISTORTION) distortionUsed = true;
        return buffers.getBuffer(material.renderType());
    }

    /** Sets emission, material parameter, seed, effect clock (ticks) and world light (0..1) for following vertices. */
    public VfxRenderContext shade(float emission, float param, int seed, float clockTicks, float light) {
        uv1x = Mth.clamp(Math.round(FlashLimit.soften(emission, reducedFlashing) * 100f), 0, 32767);
        uv1y = Mth.clamp(Math.round(param * 1000f), 0, 32767);
        uv2x = Math.floorMod(seed, 1024) + Mth.clamp(Math.round(light * 31f), 0, 31) * 1024;
        uv2y = Math.floorMod((int) (clockTicks * 10f), 32768);
        return this;
    }

    public void vertex(VertexConsumer vc, double x, double y, double z, Vector4f color, float u, float v,
                       float nx, float ny, float nz) {
        vc.addVertex((float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z))
                .setColor(Mth.clamp(color.x, 0f, 1f), Mth.clamp(color.y, 0f, 1f), Mth.clamp(color.z, 0f, 1f), Mth.clamp(color.w, 0f, 1f))
                .setUv(u, v)
                .setUv1(uv1x, uv1y)
                .setUv2(uv2x, uv2y)
                .setNormal(nx, ny, nz);
    }

    public void vertex(VertexConsumer vc, Vec3 p, Vector4f color, float u, float v, Vector3f n) {
        vertex(vc, p.x, p.y, p.z, color, u, v, n.x, n.y, n.z);
    }

    /** One quad, corners in order; uv (u0,v0) at a, (u0,v1) at b, (u1,v1) at c, (u1,v0) at d. */
    public void quad(VertexConsumer vc, Vec3 a, Vec3 b, Vec3 c, Vec3 d, Vector4f color, float u0, float v0, float u1, float v1, Vector3f n) {
        vertex(vc, a, color, u0, v0, n);
        vertex(vc, b, color, u0, v1, n);
        vertex(vc, c, color, u1, v1, n);
        vertex(vc, d, color, u1, v0, n);
        quads++;
    }

    public void countQuads(int n) {
        quads += n;
    }

    /** Unit vector from {@code p} toward the camera. */
    public Vec3 toCamera(Vec3 p) {
        Vec3 d = cam.subtract(p);
        double len = d.length();
        return len < 1.0e-6 ? new Vec3(-look.x, -look.y, -look.z) : d.scale(1.0 / len);
    }
}
