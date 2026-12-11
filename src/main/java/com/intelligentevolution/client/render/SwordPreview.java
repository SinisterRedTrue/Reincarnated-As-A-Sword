package com.intelligentevolution.client.render;

import com.intelligentevolution.evolution.IEEvolution;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Draws a sword stage model in a screen (the Evolution tab): blade up, turned by {@code yaw}, lit like an inventory
 * entity, with the stage's glowmask and idle animation. Animates in real time, also while a single-player game is
 * paused behind the screen.
 */
public final class SwordPreview {
    /** Model-space Z of the sword's centre, matching {@code SwordFormRenderer}. */
    private static final float MODEL_CENTRE_Z = -7.5f;
    /** Model length in blocks (tip to pommel end), for sizing. */
    public static final float MODEL_LENGTH_BLOCKS = 56f / 16f;

    private static final Model[] MODELS = new Model[IEEvolution.MAX_STAGE];
    private static Renderer renderer;

    /** One animatable per stage so each keeps its own animation state. */
    static final class Model implements GeoAnimatable {
        final int stage;
        private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

        Model(int stage) {
            this.stage = stage;
        }

        @Override
        public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
            controllers.add(new AnimationController<>(this, "main", 0, state -> state.setAndContinue(SwordModels.idle(stage))));
        }

        @Override
        public AnimatableInstanceCache getAnimatableInstanceCache() {
            return cache;
        }

        @Override
        public double getTick(Object object) {
            return Util.getMillis() / 50.0;
        }

        @Override
        public boolean shouldPlayAnimsWhileGamePaused() {
            return true;
        }
    }

    static final class Renderer extends GeoObjectRenderer<Model> {
        private final GeoModel<Model>[] stageModels = SwordModels.create();

        Renderer() {
            super(null);
            addRenderLayer(new AutoGlowingGeoLayer<>(this));
        }

        /**
         * GeoObjectRenderer moves to a block centre here, and runs it again for every render layer (the glowmask
         * re-render), which would draw the glow half a block off. The caller positions the model, so skip it.
         */
        @Override
        public void preRender(PoseStack poseStack, Model animatable, BakedGeoModel model, @Nullable MultiBufferSource bufferSource,
                              @Nullable VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight,
                              int packedOverlay, int colour) {
            this.objectRenderTranslations = new Matrix4f(poseStack.last().pose());
        }

        @Override
        public GeoModel<Model> getGeoModel() {
            Model m = getAnimatable();
            return stageModels[m == null ? 0 : m.stage - 1];
        }
    }

    /**
     * Draws stage {@code stage} centred on ({@code x}, {@code y}) in GUI pixels, {@code height} pixels from tip to pommel,
     * spun {@code yaw} degrees about the blade and tilted {@code tilt} degrees toward the viewer.
     */
    public static void render(GuiGraphics g, int stage, float x, float y, float height, float yaw, float tilt) {
        int s = SwordModels.clamp(stage);
        if (MODELS[s - 1] == null) MODELS[s - 1] = new Model(s);
        if (renderer == null) renderer = new Renderer();
        float scale = height / MODEL_LENGTH_BLOCKS;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 150);
        pose.scale(scale, scale, -scale);
        pose.mulPose(Axis.ZP.rotationDegrees(180f)); // GUI y grows downward
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.XP.rotationDegrees(90f)); // model blade points to -Z; stand it tip-up
        pose.translate(0, 0, -MODEL_CENTRE_Z / 16f);
        Lighting.setupForEntityInInventory();
        RenderSystem.runAsFancy(() -> renderer.render(pose, MODELS[s - 1], g.bufferSource(), null, null, 15728880, 0f));
        g.flush();
        pose.popPose();
        Lighting.setupFor3DItems();
    }

    private SwordPreview() {}
}
