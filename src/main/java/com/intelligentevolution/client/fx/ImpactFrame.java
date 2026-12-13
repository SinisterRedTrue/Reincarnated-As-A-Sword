package com.intelligentevolution.client.fx;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.render.IERenderTypes;
import com.intelligentevolution.client.vfx.geom.Meshes;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.intelligentevolution.config.IEClientConfig;
import com.intelligentevolution.vfx.ImpactLibrary;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.PostProcessingManager;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Monochrome impact frame. While active, every frame: the attacker and target are drawn as flat white into the
 * {@code impact_mask} framebuffer, and the {@code impact_monochrome} post pipeline turns the scene into a dark
 * posterised background with near-white inked silhouettes, speed lines along the hit and bright emissive edges.
 * Holds for 2 frames / 40 ms, then eases back over 120 ms. {@link ImpactArbiter} keeps it to one at a time.
 * Reduced flashing (default on) lowers contrast and uses mid-grey instead of white.
 */
public final class ImpactFrame {
    public static final ResourceLocation PIPELINE = IntelligentEvolution.id("impact_monochrome");
    public static final int RESONANT = 2, SEVERANCE = 3, TELEKINETIC = 4, PARRY = 5, CRYSTAL = 6;
    public static final long HOLD_MS = 40, FADE_MS = 120;
    private static final int HOLD_FRAMES = 2;

    private static final ImpactArbiter ARBITER = new ImpactArbiter();
    private static @Nullable ImpactArbiter.Request current;
    private static @Nullable ImpactLibrary.Profile profile;
    private static long startMs;
    private static int frames;
    private static boolean pipelineOn;
    private static @Nullable MultiBufferSource.BufferSource maskBuffers;
    private static int seed;
    private static final com.intelligentevolution.client.vfx.geom.VfxMesh RARE_MASK = Meshes.crystal(2, false);

    /** Dev capture: keep the frame at full strength until cleared, so a screenshot can catch it. */
    public static boolean debugHold;
    /** How many impact frames started since launch (capture checks). */
    public static int started;
    /** Last strength sent to the shader (capture checks). */
    public static float lastStrength;

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(ImpactFrame::onRenderStage);
    }

    /** Asks for an impact frame; the arbiter decides at the next rendered frame. */
    public static void request(ImpactArbiter.Request request) {
        ARBITER.offer(request);
    }

    public static boolean active() {
        return current != null;
    }

    public static @Nullable ImpactArbiter.Request current() {
        return current;
    }

    public static int renderedFrames() {
        return frames;
    }

    /** Ends any running frame and forgets the cooldown (dev command and capture). */
    public static void reset() {
        end();
        ARBITER.reset();
        debugHold = false;
    }

    private static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !IEClientConfig.IMPACT_FRAMES.get()) {
            if (current != null) end();
            ARBITER.poll(Util.getMillis(), true); // drop anything waiting
            return;
        }
        long now = Util.getMillis();
        ImpactArbiter.Request next = ARBITER.poll(now, current != null);
        if (next != null) {
            profile = ImpactLibrary.profile(mc.level.registryAccess(), next.style());
            if (profile == null) return;
            current = next;
            startMs = now;
            frames = 0;
            seed = (int) (now & 0xFFFF);
            started++;
        }
        if (current == null) return;

        float envelope = envelope(now);
        if (envelope <= 0f) {
            end();
            return;
        }
        PostProcessingManager post = VeilRenderSystem.renderer().getPostProcessingManager();
        if (!pipelineOn) {
            post.add(PIPELINE);
            pipelineOn = true;
        }
        renderMask(mc, event);
        PostPipeline pipeline = post.getPipeline(PIPELINE);
        if (pipeline != null) setUniforms(mc, pipeline, event, envelope);
        frames++;
    }

    private static float envelope(long now) {
        if (debugHold) return 1f;
        long t = now - startMs;
        if (profile.fadeInMs() > 0 && t < profile.fadeInMs()) {
            return Math.max(0.16f, (t + 1f) / profile.fadeInMs());
        }
        long release = profile.fadeInMs() + profile.holdMs();
        if (t < release || frames < HOLD_FRAMES) return 1f;
        float f = 1f - (t - release) / (float) profile.fadeOutMs();
        if (f <= 0f) return 0f;
        return f * f * (3f - 2f * f);
    }

    private static void end() {
        current = null;
        profile = null;
        lastStrength = 0f;
        if (pipelineOn) {
            VeilRenderSystem.renderer().getPostProcessingManager().remove(PIPELINE);
            pipelineOn = false;
        }
    }

    /** Draws the attacker and target as flat white into the mask (entity-format geometry only). */
    private static void renderMask(Minecraft mc, RenderLevelStageEvent event) {
        if (maskBuffers == null) maskBuffers = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
        MultiBufferSource redirect = type -> type.format() == DefaultVertexFormat.NEW_ENTITY
                ? maskBuffers.getBuffer(IERenderTypes.SILHOUETTE_MASK)
                : NoopVertexConsumer.INSTANCE;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        PoseStack pose = event.getPoseStack();
        int[] subjects = switch (profile.subjects()) {
            case ATTACKER -> new int[]{current.attackerId()};
            case TARGET -> new int[]{current.targetId()};
            case BOTH -> new int[]{current.attackerId(), current.targetId()};
            case NONE -> new int[0];
        };
        for (int id : subjects) {
            Entity e = id < 0 ? null : mc.level.getEntity(id);
            if (e == null || e.isRemoved()) continue;
            // The local player in first person would be drawn around the camera and fill the screen.
            if (e == mc.player && mc.options.getCameraType().isFirstPerson()) continue;
            Vec3 p = e.getPosition(partial);
            pose.pushPose();
            pose.translate(p.x - cam.x, p.y - cam.y, p.z - cam.z);
            if (e instanceof MagicCrystalEntity crystal) {
                pose.translate(0, MagicCrystalEntity.CENTRE_HEIGHT, 0);
                pose.scale(crystal.rarity().size, crystal.rarity().size, crystal.rarity().size);
                VertexConsumer mesh = redirect.getBuffer(IERenderTypes.SILHOUETTE_MASK);
                for (int i = 0; i < RARE_MASK.vertexCount(); i++) {
                    mesh.addVertex(pose.last().pose(), RARE_MASK.get(i, 0), RARE_MASK.get(i, 1), RARE_MASK.get(i, 2))
                            .setColor(-1).setUv(RARE_MASK.get(i, 3), RARE_MASK.get(i, 4))
                            .setOverlay(0).setLight(0).setNormal(0, 1, 0);
                }
            } else {
                dispatcher.getRenderer(e).render(e, e.getViewYRot(partial), partial, pose, redirect,
                        dispatcher.getPackedLightCoords(e, partial));
            }
            pose.popPose();
        }
        maskBuffers.endBatch(IERenderTypes.SILHOUETTE_MASK);
        mc.getMainRenderTarget().bindWrite(false);
    }

    private static void setUniforms(Minecraft mc, PostPipeline pipeline, RenderLevelStageEvent event, float envelope) {
        boolean reduced = IEClientConfig.REDUCED_FLASHING.get();
        // Intensity 0.75 (the default) and above is the full effect; lower values let the normal frame show through.
        float strength = envelope * profile.intensity() * Math.min(1f, (float) (IEClientConfig.IMPACT_FRAME_INTENSITY.get() / 0.75));
        if (reduced) strength *= profile.reducedStrength();
        lastStrength = strength;
        Vec3 cam = event.getCamera().getPosition();
        ImpactArbiter.Request r = current;
        Vec3 hit = new Vec3(r.x(), r.y(), r.z());
        float[] a = toScreen(event.getModelViewMatrix(), event.getProjectionMatrix(), hit.subtract(cam));
        float[] b = toScreen(event.getModelViewMatrix(), event.getProjectionMatrix(),
                hit.add(r.dirX(), r.dirY(), r.dirZ()).subtract(cam));
        float hx = 0.5f, hy = 0.5f, dx = 1f, dy = 0f, radial = 1f;
        if (a != null) {
            hx = a[0];
            hy = a[1];
            if (b != null) {
                float aspect = mc.getWindow().getWidth() / (float) Math.max(1, mc.getWindow().getHeight());
                float ex = (b[0] - a[0]) * aspect, ey = b[1] - a[1];
                float len = (float) Math.sqrt(ex * ex + ey * ey);
                if (len > 1.0e-4f) {
                    dx = ex / len;
                    dy = ey / len;
                }
                // One block of hit direction spanning less than ~15% of the screen means the hit goes into the screen.
                radial = 1f - Math.min(1f, Math.max(0f, (len - 0.08f) / 0.12f));
            }
        }
        switch (profile.direction()) {
            case HORIZONTAL -> { dx = Math.copySign(1f, dx); dy = 0f; radial = 0f; }
            case VERTICAL -> { dx = 0f; dy = Math.copySign(1f, dy); radial = 0f; }
            case RADIAL -> radial = 1f;
            case HIT -> {}
        }
        pipeline.getUniformSafe("Strength").setFloat(strength);
        pipeline.getUniformSafe("Variant").setFloat(profile.pattern());
        pipeline.getUniformSafe("PaletteInk").setVector(red(profile.ink()), green(profile.ink()), blue(profile.ink()));
        pipeline.getUniformSafe("PaletteLight").setVector(red(profile.light()), green(profile.light()), blue(profile.light()));
        pipeline.getUniformSafe("PaletteAccent").setVector(red(profile.accent()), green(profile.accent()), blue(profile.accent()));
        pipeline.getUniformSafe("Fragmentation").setFloat(profile.fragmentation() * (reduced ? 0.65f : 1f));
        pipeline.getUniformSafe("Flash").setFloat(reduced ? 0.62f : 0.96f);
        pipeline.getUniformSafe("Ink").setFloat(reduced ? 0.16f : 0.02f);
        pipeline.getUniformSafe("Contrast").setFloat(reduced ? 0.55f : 1f);
        pipeline.getUniformSafe("HitPos").setVector(hx, hy);
        pipeline.getUniformSafe("HitDir").setVector(dx, dy);
        pipeline.getUniformSafe("Radial").setFloat(radial);
        float motion = IEClientConfig.REDUCED_CAMERA_MOTION.get() ? 0f : Math.min(1f, IEClientConfig.DISTORTION.get().floatValue());
        pipeline.getUniformSafe("Motion").setFloat(motion * profile.distortion());
        pipeline.getUniformSafe("Seed").setFloat(seed);
        pipeline.getUniformSafe("Far").setFloat(mc.gameRenderer.getDepthFar());
    }

    private static float red(int rgb) { return (rgb >> 16 & 255) / 255f; }
    private static float green(int rgb) { return (rgb >> 8 & 255) / 255f; }
    private static float blue(int rgb) { return (rgb & 255) / 255f; }

    /** Camera-relative point → screen uv (0..1), or null behind the camera. */
    private static float @Nullable [] toScreen(Matrix4f view, Matrix4f proj, Vec3 rel) {
        Vector4f v = new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1f);
        view.transform(v);
        proj.transform(v);
        if (v.w <= 1.0e-4f) return null;
        return new float[]{v.x / v.w * 0.5f + 0.5f, v.y / v.w * 0.5f + 0.5f};
    }

    private enum NoopVertexConsumer implements VertexConsumer {
        INSTANCE;

        @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }

    private ImpactFrame() {}
}
