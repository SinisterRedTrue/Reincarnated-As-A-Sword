package com.intelligentevolution.registry;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.dev.TestCubeEntity;
import com.intelligentevolution.combat.TrainingDummyEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class IEEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, IntelligentEvolution.MODID);

    /** P0 smoke test: GeckoLib-animated cube. Summon with /summon intelligent_evolution:test_cube */
    public static final DeferredHolder<EntityType<?>, EntityType<TestCubeEntity>> TEST_CUBE =
            ENTITY_TYPES.register("test_cube", () -> EntityType.Builder.of(TestCubeEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.9f)
                    .build("test_cube"));

    /** Combat testing target, see {@code /ie debug dummy}. */
    public static final DeferredHolder<EntityType<?>, EntityType<TrainingDummyEntity>> TRAINING_DUMMY =
            ENTITY_TYPES.register("training_dummy", () -> EntityType.Builder.of(TrainingDummyEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.95f)
                    .build("training_dummy"));

    /** Magic crystal dropped by mobs a sword kills (P10). Drawn by the client effect system. */
    public static final DeferredHolder<EntityType<?>, EntityType<com.intelligentevolution.crystal.MagicCrystalEntity>> MAGIC_CRYSTAL =
            ENTITY_TYPES.register("magic_crystal", () -> EntityType.Builder.<com.intelligentevolution.crystal.MagicCrystalEntity>of(
                            com.intelligentevolution.crystal.MagicCrystalEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.8f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(4)
                    .build("magic_crystal"));

    private IEEntities() {}
}
