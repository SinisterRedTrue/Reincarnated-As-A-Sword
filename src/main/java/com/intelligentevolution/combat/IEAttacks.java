package com.intelligentevolution.combat;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The {@code intelligent_evolution:attack} datapack registry. Files live in
 * {@code data/<namespace>/intelligent_evolution/attack/<name>.json} and are synced to clients on join, so both sides
 * evaluate the same blade curves.
 */
public final class IEAttacks {
    public static final ResourceKey<Registry<AttackDefinition>> REGISTRY = ResourceKey.createRegistryKey(IntelligentEvolution.id("attack"));

    public static final ResourceLocation SLASH_RIGHT = IntelligentEvolution.id("slash_right");
    public static final ResourceLocation SLASH_LEFT = IntelligentEvolution.id("slash_left");
    public static final ResourceLocation SLASH_OVERHEAD = IntelligentEvolution.id("slash_overhead");
    public static final ResourceLocation THRUST = IntelligentEvolution.id("thrust");
    public static final ResourceLocation LUNGE = IntelligentEvolution.id("telekinetic_lunge");
    public static final ResourceLocation RISING = IntelligentEvolution.id("slash_rising");
    public static final ResourceLocation SPIN = IntelligentEvolution.id("telekinetic_spin");

    public static void register(IEventBus modBus) {
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) ->
                event.dataPackRegistry(REGISTRY, AttackDefinition.CODEC, AttackDefinition.CODEC));
    }

    @Nullable
    public static AttackDefinition get(RegistryAccess access, @Nullable ResourceLocation id) {
        if (id == null) return null;
        return access.registry(REGISTRY).map(r -> r.get(id)).orElse(null);
    }

    /** The first attack for an input kind (light starts the combo chain). */
    public static ResourceLocation first(AttackKind kind) {
        return switch (kind) {
            case LIGHT -> SLASH_RIGHT;
            case HEAVY -> THRUST;
            case LUNGE -> LUNGE;
            case RISING -> RISING;
            case SPIN -> SPIN;
        };
    }

    private IEAttacks() {}
}
