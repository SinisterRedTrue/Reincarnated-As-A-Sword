package com.intelligentevolution.registry;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.StaggeredEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class IEEffects {
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, IntelligentEvolution.MODID);

    public static final DeferredHolder<MobEffect, MobEffect> STAGGERED = EFFECTS.register("staggered", () -> new StaggeredEffect()
            .addAttributeModifier(Attributes.MOVEMENT_SPEED, IntelligentEvolution.id("staggered_slow"), -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
            .addAttributeModifier(Attributes.FLYING_SPEED, IntelligentEvolution.id("staggered_slow_flying"), -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));

    private IEEffects() {}
}
