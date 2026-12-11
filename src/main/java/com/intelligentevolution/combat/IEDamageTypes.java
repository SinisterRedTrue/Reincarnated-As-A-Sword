package com.intelligentevolution.combat;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;

/** Custom damage types (JSON in data/intelligent_evolution/damage_type) for death messages and resistances. */
public final class IEDamageTypes {
    public static final ResourceKey<DamageType> SWORD_SLASH = ResourceKey.create(Registries.DAMAGE_TYPE, IntelligentEvolution.id("sword_slash"));
    public static final ResourceKey<DamageType> SWORD_MAGIC = ResourceKey.create(Registries.DAMAGE_TYPE, IntelligentEvolution.id("sword_magic"));

    public static DamageSource source(ResourceKey<DamageType> type, Entity attacker) {
        return new DamageSource(attacker.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type), attacker);
    }

    private IEDamageTypes() {}
}
