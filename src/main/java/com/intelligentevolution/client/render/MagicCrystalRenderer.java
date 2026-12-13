package com.intelligentevolution.client.render;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.crystal.MagicCrystalEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.Color;

/** Persistent, full-bright GeckoLib core. Veil adds the nearby shell and handles the broken state. */
public final class MagicCrystalRenderer extends GeoEntityRenderer<MagicCrystalEntity> {
    public MagicCrystalRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(IntelligentEvolution.id("magic_crystal")));
        shadowRadius = 0;
    }

    @Override
    public Color getRenderColor(MagicCrystalEntity crystal, float partialTick, int light) {
        return Color.ofOpaque(crystal.color());
    }

    @Override
    public void render(MagicCrystalEntity crystal, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        if (crystal.absorbStart() != 0) return;
        float size = crystal.rarity().size;
        pose.pushPose();
        pose.translate(0, MagicCrystalEntity.CENTRE_HEIGHT, 0);
        pose.scale(size, size, size);
        super.render(crystal, yaw, partial, pose, buffers, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
