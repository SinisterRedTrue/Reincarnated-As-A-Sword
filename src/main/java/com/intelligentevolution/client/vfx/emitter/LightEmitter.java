package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.fx.FlashLimit;
import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxQuality;
import com.intelligentevolution.client.vfx.VfxRenderContext;
import com.intelligentevolution.client.vfx.timeline.Curve;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;

/** Veil point light that follows the effect, with brightness, radius and colour over the effect's progress. */
public final class LightEmitter implements VfxEmitter {
    private final float lx, ly, lz;
    private Curve<Float> brightness = Curve.f(1f);
    private Curve<Float> radius = Curve.f(6f);
    private Curve<Vector4f> color = Curve.color(1, 1, 1, 1);
    private @Nullable LightRenderHandle<PointLightData> handle;

    public LightEmitter(float lx, float ly, float lz) {
        this.lx = lx;
        this.ly = ly;
        this.lz = lz;
    }

    public LightEmitter brightness(Curve<Float> c) { brightness = c; return this; }
    public LightEmitter radius(Curve<Float> c) { radius = c; return this; }
    public LightEmitter color(Curve<Vector4f> c) { color = c; return this; }

    public boolean active() {
        return handle != null && handle.isValid();
    }

    @Override
    public void tick(VfxEffect fx) {
        if (!fx.emitting() || !VfxQuality.current().lights()) dispose();
    }

    @Override
    public void render(VfxEffect fx, VfxRenderContext ctx) {
        if (!fx.emitting() || !ctx.quality.lights()) {
            dispose();
            return;
        }
        float p = fx.progress(ctx.partial);
        if (handle == null || !handle.isValid()) {
            handle = VeilRenderSystem.renderer().getLightRenderer().addLight(new PointLightData());
        }
        Vec3 pos = fx.toWorld(lx, ly, lz, ctx.partial);
        Vector4f c = color.at(p);
        handle.getLightData()
                .setPosition(pos.x, pos.y, pos.z)
                .setColor(c.x, c.y, c.z)
                .setRadius(radius.at(p) * fx.scale())
                .setBrightness(FlashLimit.soften(brightness.at(p), ctx.reducedFlashing));
        handle.markDirty();
    }

    @Override
    public void dispose() {
        if (handle != null) {
            if (handle.isValid()) handle.free();
            handle = null;
        }
    }
}
