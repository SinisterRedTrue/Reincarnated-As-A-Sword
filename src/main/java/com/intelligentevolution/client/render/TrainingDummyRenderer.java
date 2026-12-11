package com.intelligentevolution.client.render;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.TrainingDummyEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Humanoid scarecrow with arms held out, using the vanilla humanoid mesh and an original straw texture. */
public class TrainingDummyRenderer extends HumanoidMobRenderer<TrainingDummyEntity, HumanoidModel<TrainingDummyEntity>> {
    private static final ResourceLocation TEXTURE = IntelligentEvolution.id("textures/entity/training_dummy.png");

    public TrainingDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)) {
            @Override
            public void setupAnim(TrainingDummyEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                  float netHeadYaw, float headPitch) {
                super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
                rightArm.xRot = 0f;
                leftArm.xRot = 0f;
                rightArm.zRot = 1.4f;
                leftArm.zRot = -1.4f;
                head.xRot = 0.15f;
            }
        }, 0.4f);
    }

    @Override
    public ResourceLocation getTextureLocation(TrainingDummyEntity entity) {
        return TEXTURE;
    }
}
