package com.intelligentevolution.skill;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The {@code intelligent_evolution:skill} datapack registry. Files live in
 * {@code data/<namespace>/intelligent_evolution/skill/<name>.json} and are synced to clients on join.
 */
public final class IESkills {
    public static final ResourceKey<Registry<SkillDefinition>> REGISTRY = ResourceKey.createRegistryKey(IntelligentEvolution.id("skill"));

    public static final ResourceLocation AIR_SLASH = IntelligentEvolution.id("air_slash");
    public static final ResourceLocation FLAME_BLADE = IntelligentEvolution.id("flame_blade");
    public static final ResourceLocation THUNDER_ACCELERATION = IntelligentEvolution.id("thunder_acceleration");
    public static final List<ResourceLocation> PROTOTYPE = List.of(AIR_SLASH, FLAME_BLADE, THUNDER_ACCELERATION);
    /** Passive (Spider crystals): poison cannot take hold of the sword. */
    public static final ResourceLocation POISON_RESISTANCE = IntelligentEvolution.id("poison_resistance");

    public static void register(IEventBus modBus) {
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) ->
                event.dataPackRegistry(REGISTRY, SkillDefinition.CODEC, SkillDefinition.CODEC));
    }

    public static @Nullable SkillDefinition get(RegistryAccess access, @Nullable ResourceLocation id) {
        if (id == null) return null;
        return access.registry(REGISTRY).map(r -> r.get(id)).orElse(null);
    }

    private IESkills() {}
}
