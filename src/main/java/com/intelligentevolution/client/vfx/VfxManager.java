package com.intelligentevolution.client.vfx;

import com.intelligentevolution.client.fx.HitStop;
import com.intelligentevolution.config.IEClientConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.post.PostProcessingManager;
import foundry.veil.api.client.render.shader.program.ShaderProgram;
import org.lwjgl.opengl.GL11;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;

/**
 * Owns all live effects: ticks them on the client tick, culls them by distance and frustum, draws them after
 * particles (one buffer per material, drawn in material order), caps the number alive per quality level, and turns
 * the distortion post pass on only on frames that drew distortion.
 * <p>
 * Before translucent blocks are drawn it copies the depth buffer into {@link #solidDepth}; the materials test against
 * that copy (bound as Sampler2), so effects behind water or glass stay visible.
 */
public final class VfxManager {
    private static final List<VfxEffect> LIVE = new ArrayList<>();
    private static @Nullable MultiBufferSource.BufferSource buffers;
    private static boolean distortionPostActive;
    private static @Nullable TextureTarget solidDepth;
    private static boolean depthCopied;

    /** Stats from the last frame / tick, for the debug overlay and the capture checks. */
    public static int lastDrawn, lastQuads, lastCulled, evicted;
    public static boolean lastDistortion;

    public static void registerGameEvents(IEventBus bus) {
        bus.addListener(VfxManager::onTick);
        bus.addListener(VfxManager::onRender);
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> clear());
    }

    public static VfxEffect play(VfxEffect fx) {
        int cap = VfxQuality.current().maxInstances();
        while (LIVE.size() >= cap) {
            LIVE.remove(0).dispose();
            evicted++;
        }
        LIVE.add(fx);
        return fx;
    }

    public static int count() {
        return LIVE.size();
    }

    public static int count(Predicate<VfxEffect> filter) {
        int n = 0;
        for (VfxEffect fx : LIVE) if (filter.test(fx)) n++;
        return n;
    }

    public static List<VfxEffect> live() {
        return List.copyOf(LIVE);
    }

    public static void clear() {
        for (VfxEffect fx : LIVE) fx.dispose();
        LIVE.clear();
        SwordTrails.clear();
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (!LIVE.isEmpty()) clear();
            return;
        }
        if (mc.isPaused()) return;
        VfxDebug.tick();
        Iterator<VfxEffect> it = LIVE.iterator();
        while (it.hasNext()) {
            VfxEffect fx = it.next();
            if (!fx.tick(mc.level)) {
                fx.dispose();
                it.remove();
            } else if (fx.owner >= 0) {
                // Speed for the coming interval: the owner's hit-stop clock (advance() above used the previous one,
                // so the effect clock stays continuous).
                fx.timeScale = HitStop.scale(fx.owner);
            }
        }
    }

    private static void onRender(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            if (!LIVE.isEmpty() || SwordTrails.active() > 0) copySolidDepth(mc);
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (buffers == null) {
            // Warm up on the first world frame (render types, buffers, effect classes) so the first hit never stutters.
            buffers();
            VfxLibrary.create(com.intelligentevolution.vfx.VfxIds.IMPACT_SPARK,
                    new VfxLibrary.Params(Vec3.ZERO, new Vec3(0, 0, 1), 1f, -1, -1, 0));
        }
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        SwordTrails.update(partial);

        VfxQuality quality = VfxQuality.current();
        boolean distortionAllowed = quality.distortion() && IEClientConfig.DISTORTION.get() > 0.0;
        VfxQuality effective = distortionAllowed ? quality
                : new VfxQuality(quality.maxInstances(), quality.ribbonSegments(), quality.emissionScale(), quality.lights(),
                false, quality.meshSegments(), quality.cullDistance());
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        VfxRenderContext ctx = new VfxRenderContext(cam, partial, effective,
                new Vector3f(camera.getLeftVector()), new Vector3f(camera.getUpVector()), new Vector3f(camera.getLookVector()),
                buffers());
        int drawn = 0, culled = 0;
        double maxDist = effective.cullDistance();
        for (VfxEffect fx : LIVE) {
            Vec3 o = fx.origin(partial);
            double r = fx.cullRadius * fx.scale();
            if (o.distanceTo(cam) - r > maxDist
                    || !event.getFrustum().isVisible(new AABB(o.x - r, o.y - r, o.z - r, o.x + r, o.y + r, o.z + r))) {
                culled++;
                continue;
            }
            fx.render(ctx);
            drawn++;
        }
        MultiBufferSource.BufferSource src = buffers();
        if (ctx.quads > 0) {
            // Rare first frame of a new effect: no copy was taken before translucent blocks, use the live depth.
            if (!depthCopied) copySolidDepth(mc);
            bindSolidDepth(solidDepth.getDepthTextureId());
        }
        for (VfxMaterial m : VfxMaterial.values()) {
            if (m == VfxMaterial.DISTORTION && !ctx.distortionUsed) continue;
            src.endBatch(m.renderType());
        }
        depthCopied = false;
        updateDistortionPost(ctx.distortionUsed);
        lastDrawn = drawn;
        lastCulled = culled;
        lastQuads = ctx.quads;
        lastDistortion = ctx.distortionUsed;
    }

    /** Sets the depth copy on every effect program by name; numbered sampler slots are reset by vanilla render states. */
    private static void bindSolidDepth(int textureId) {
        var shaders = VeilRenderSystem.renderer().getShaderManager();
        for (VfxMaterial m : VfxMaterial.values()) {
            ShaderProgram program = shaders.getShader(m.program());
            if (program != null) program.setTexture("SolidDepth", GL11.GL_TEXTURE_2D, textureId);
        }
    }

    private static void copySolidDepth(Minecraft mc) {
        RenderTarget main = mc.getMainRenderTarget();
        if (solidDepth == null) {
            solidDepth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        } else if (solidDepth.width != main.width || solidDepth.height != main.height) {
            solidDepth.resize(main.width, main.height, Minecraft.ON_OSX);
        }
        solidDepth.copyDepthFrom(main); // same class as the main target, so the depth formats match
        main.bindWrite(false);
        depthCopied = true;
    }

    private static void updateDistortionPost(boolean used) {
        if (used == distortionPostActive) return;
        PostProcessingManager post = VeilRenderSystem.renderer().getPostProcessingManager();
        if (used) post.add(VfxMaterial.DISTORTION_POST);
        else post.remove(VfxMaterial.DISTORTION_POST);
        distortionPostActive = used;
    }

    private static MultiBufferSource.BufferSource buffers() {
        if (buffers == null) {
            LinkedHashMap<RenderType, ByteBufferBuilder> map = new LinkedHashMap<>();
            for (VfxMaterial m : VfxMaterial.values()) map.put(m.renderType(), new ByteBufferBuilder(m.renderType().bufferSize()));
            buffers = MultiBufferSource.immediateWithBuffers(map, new ByteBufferBuilder(1 << 12));
        }
        return buffers;
    }

    private VfxManager() {}
}
