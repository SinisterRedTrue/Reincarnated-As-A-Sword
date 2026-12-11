package com.intelligentevolution.client.dev;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.dev.TestCubeEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/** Uses geo/entity/test_cube.geo.json, animations/entity/test_cube.animation.json, textures/entity/test_cube.png */
public class TestCubeRenderer extends GeoEntityRenderer<TestCubeEntity> {
    public TestCubeRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(IntelligentEvolution.id("test_cube")));
    }
}
