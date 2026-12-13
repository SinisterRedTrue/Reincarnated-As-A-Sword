package com.intelligentevolution.client.render;

import com.intelligentevolution.IntelligentEvolution;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import foundry.veil.api.client.render.VeilRenderBridge;
import net.minecraft.client.renderer.RenderType;

/**
 * Custom render types. Extends RenderType only to reach its protected state shards; never instantiated.
 */
public final class IERenderTypes extends RenderType {

    /** Veil framebuffer defined in assets/intelligent_evolution/pinwheel/framebuffers/impact_mask.json */
    public static final net.minecraft.resources.ResourceLocation IMPACT_MASK_FBO = IntelligentEvolution.id("impact_mask");

    /**
     * Draws any entity-format geometry as a flat white silhouette into the impact mask framebuffer.
     * Keeps the nearest subject depth. The Veil post pass compares it against scene depth.
     */
    public static final RenderType SILHOUETTE_MASK = create(
            "intelligent_evolution_silhouette_mask",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            1536,
            false,
            false,
            CompositeState.builder()
                    .setShaderState(VeilRenderBridge.shaderState(IntelligentEvolution.id("mask/silhouette")))
                    .setOutputState(VeilRenderBridge.outputState(IMPACT_MASK_FBO))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .createCompositeState(false));

    private IERenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                          boolean crumbling, boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
