package com.intelligentevolution.client.dev;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.client.render.IERenderTypes;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.enums.PlayState;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import foundry.veil.api.client.render.post.PostPipeline;
import foundry.veil.api.client.render.post.PostProcessingManager;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;

/**
 * Phase 0 smoke tests. Each proves one library works end to end in this project:
 * <ul>
 *   <li>F6 — Veil post pipeline with a Java-driven uniform (animated colour inversion).</li>
 *   <li>F7 — Veil custom framebuffer: nearest living entity drawn as a silhouette into a mask, previewed as a
 *       monochrome "impact frame" style composite. This is the foundation of the Phase 8 impact frame.</li>
 *   <li>F8 — Veil dynamic point light at the player's position.</li>
 *   <li>F9 — Player Animation Library: arm-raise animation, sent through the server so other players see it.</li>
 * </ul>
 * GeckoLib is covered by {@code /summon intelligent_evolution:test_cube}.
 */
public final class DevSmokeTests {
    private static final String CATEGORY = "key.categories.intelligent_evolution.dev";

    public static final ResourceLocation INVERT_PIPELINE = IntelligentEvolution.id("smoke_invert");
    public static final ResourceLocation MASK_PREVIEW_PIPELINE = IntelligentEvolution.id("smoke_mask_preview");
    public static final ResourceLocation PAL_LAYER = IntelligentEvolution.id("main_layer");
    public static final ResourceLocation ARM_RAISE = IntelligentEvolution.id("dev_arm_raise");

    private static final KeyMapping KEY_INVERT = key("invert", GLFW.GLFW_KEY_F6);
    private static final KeyMapping KEY_MASK = key("mask", GLFW.GLFW_KEY_F7);
    private static final KeyMapping KEY_LIGHT = key("light", GLFW.GLFW_KEY_F8);
    private static final KeyMapping KEY_ANIM = key("anim", GLFW.GLFW_KEY_F9);

    private static boolean invertOn;
    private static boolean maskOn;
    private static LightRenderHandle<PointLightData> light;

    private static MultiBufferSource.BufferSource maskBuffers;

    private static KeyMapping key(String name, int glfwKey) {
        return new KeyMapping("key.intelligent_evolution.dev." + name, InputConstants.Type.KEYSYM, glfwKey, CATEGORY);
    }

    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(KEY_INVERT);
        event.register(KEY_MASK);
        event.register(KEY_LIGHT);
        event.register(KEY_ANIM);
    }

    public static void registerGameEvents(IEventBus bus) {
        bus.addListener(DevSmokeTests::onClientTick);
        bus.addListener(DevSmokeTests::onRenderLevelStage);
    }

    /** PAL: one controller layer per player. Animations are triggered on it by id. */
    public static void registerPlayerAnimationLayer() {
        PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(PAL_LAYER, 1000,
                player -> new PlayerAnimationController(player, (controller, state, setter) -> PlayState.STOP));
    }

    public static void playPlayerAnimation(AbstractClientPlayer player, ResourceLocation animation) {
        if (PlayerAnimationAccess.getPlayerAnimationLayer(player, PAL_LAYER) instanceof PlayerAnimationController controller) {
            boolean ok = controller.triggerAnimation(animation);
            if (!ok) IntelligentEvolution.LOGGER.warn("PAL could not find animation {}", animation);
        }
    }

    // ---------------------------------------------------------------- ticking

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        PostProcessingManager post = VeilRenderSystem.renderer().getPostProcessingManager();

        while (KEY_INVERT.consumeClick()) {
            invertOn = !invertOn;
            if (invertOn) post.add(INVERT_PIPELINE); else post.remove(INVERT_PIPELINE);
            say("Veil invert pipeline " + (invertOn ? "ON" : "OFF"));
        }
        while (KEY_MASK.consumeClick()) {
            maskOn = !maskOn;
            if (maskOn) post.add(MASK_PREVIEW_PIPELINE); else post.remove(MASK_PREVIEW_PIPELINE);
            say("Silhouette mask preview " + (maskOn ? "ON (nearest living entity within 24 blocks)" : "OFF"));
        }
        while (KEY_LIGHT.consumeClick()) {
            if (light != null && light.isValid()) {
                light.free();
                light = null;
                say("Veil point light removed");
            } else {
                Vec3 p = mc.player.getEyePosition();
                PointLightData data = new PointLightData()
                        .setPosition(p.x, p.y, p.z)
                        .setColor(0.35f, 0.65f, 1.0f)
                        .setRadius(12.0f)
                        .setBrightness(2.0f);
                light = VeilRenderSystem.renderer().getLightRenderer().addLight(data);
                say("Veil point light placed at your eyes");
            }
        }
        while (KEY_ANIM.consumeClick()) {
            if (mc.player != null) playPlayerAnimation(mc.player, ARM_RAISE); // local only since P11 (no dev packet)
        }

        if (invertOn) {
            PostPipeline pipeline = post.getPipeline(INVERT_PIPELINE);
            if (pipeline != null) {
                float t = (mc.player.tickCount % 60) / 60.0f;
                pipeline.getUniformSafe("Strength").setFloat(0.5f - 0.5f * (float) Math.cos(t * Math.PI * 2.0));
            }
        }
    }

    // ---------------------------------------------------------------- mask rendering

    private static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (!maskOn || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        Entity target = mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(24.0),
                        e -> e != mc.player && e.isAlive())
                .stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player)))
                .orElse(null);
        if (target == null) return;

        if (maskBuffers == null) {
            maskBuffers = MultiBufferSource.immediate(new ByteBufferBuilder(1 << 16));
        }
        // Every entity-format draw call is redirected into the silhouette render type; anything else is dropped.
        MultiBufferSource redirect = renderType -> renderType.format() == DefaultVertexFormat.NEW_ENTITY
                ? maskBuffers.getBuffer(IERenderTypes.SILHOUETTE_MASK)
                : NoopVertexConsumer.INSTANCE;

        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        Vec3 pos = target.getPosition(partialTick);
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(pos.x - cam.x, pos.y - cam.y, pos.z - cam.z);
        dispatcher.getRenderer(target).render(target, target.getYRot(), partialTick, poseStack, redirect,
                dispatcher.getPackedLightCoords(target, partialTick));
        poseStack.popPose();

        maskBuffers.endBatch(IERenderTypes.SILHOUETTE_MASK);
        mc.getMainRenderTarget().bindWrite(false);
    }

    private static void say(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[IE dev] " + message), true);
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

    private DevSmokeTests() {}
}
