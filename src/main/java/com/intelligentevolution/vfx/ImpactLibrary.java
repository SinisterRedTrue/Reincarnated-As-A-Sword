package com.intelligentevolution.vfx;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

import java.util.List;

/** Datapack definitions used by the single Veil impact compositor, for gameplay cues and debug playback. */
public final class ImpactLibrary {
    public static final ResourceKey<Registry<Profile>> REGISTRY = ResourceKey.createRegistryKey(IntelligentEvolution.id("impact_frame"));
    public static final int HEAVY = 0, FLAME = 1, COUNTER = 2, HORIZONTAL = 3, TELEKINETIC = 4,
            PARRY = 5, CRYSTAL = 6, VERTICAL = 7, THUNDER = 8, PLASMA = 9, CLASH = 10, COMBINED = 11, OVERDRIVE = 12;

    private static final List<ResourceLocation> PRESETS = List.of(
            id("heavy_impact"), id("flame_ignition"), id("resonant_counter"), id("horizontal_severance"),
            id("telekinetic_impact"), id("perfect_parry"), id("crystal_fracture"), id("vertical_severance"),
            id("thunder_strike"), id("plasma_discharge"), id("blade_clash"), id("combined_skill_impact"),
            id("resonance_overdrive"));

    public enum Subjects implements StringRepresentable {
        BOTH, ATTACKER, TARGET, NONE;
        static final Codec<Subjects> CODEC = StringRepresentable.fromEnum(Subjects::values);
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Direction implements StringRepresentable {
        HIT, HORIZONTAL, VERTICAL, RADIAL;
        static final Codec<Direction> CODEC = StringRepresentable.fromEnum(Direction::values);
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public record Profile(int pattern, int fadeInMs, int holdMs, int fadeOutMs, float intensity, float reducedStrength,
                          int ink, int light, int accent, Subjects subjects, Direction direction,
                          float distortion, float fragmentation, int minimumTier) {
        public static final Codec<Profile> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 12).fieldOf("pattern").forGetter(Profile::pattern),
                Codec.intRange(0, 200).optionalFieldOf("fade_in_ms", 0).forGetter(Profile::fadeInMs),
                Codec.intRange(0, 250).fieldOf("hold_ms").forGetter(Profile::holdMs),
                Codec.intRange(25, 1000).fieldOf("fade_out_ms").forGetter(Profile::fadeOutMs),
                Codec.floatRange(0f, 1f).fieldOf("intensity").forGetter(Profile::intensity),
                Codec.floatRange(0f, 0.8f).fieldOf("reduced_strength").forGetter(Profile::reducedStrength),
                Codec.intRange(0, 0xFFFFFF).fieldOf("ink").forGetter(Profile::ink),
                Codec.intRange(0, 0xFFFFFF).fieldOf("light").forGetter(Profile::light),
                Codec.intRange(0, 0xFFFFFF).fieldOf("accent").forGetter(Profile::accent),
                Subjects.CODEC.fieldOf("subjects").forGetter(Profile::subjects),
                Direction.CODEC.fieldOf("direction").forGetter(Profile::direction),
                Codec.floatRange(0f, 1f).fieldOf("distortion").forGetter(Profile::distortion),
                Codec.floatRange(0f, 1f).fieldOf("fragmentation").forGetter(Profile::fragmentation),
                Codec.intRange(1, 3).fieldOf("minimum_tier").forGetter(Profile::minimumTier)
        ).apply(i, Profile::new));
    }

    public static void register(IEventBus mod) {
        mod.addListener((DataPackRegistryEvent.NewRegistry event) -> event.dataPackRegistry(REGISTRY, Profile.CODEC, Profile.CODEC));
    }

    public static ResourceLocation preset(int variant) {
        return PRESETS.get(Math.max(0, Math.min(PRESETS.size() - 1, variant)));
    }

    public static int variant(HitConfirmedPayload hit) {
        if (hit.has(HitConfirmedPayload.PLASMA)) return PLASMA;
        if (hit.has(HitConfirmedPayload.CLASH)) return CLASH;
        if (hit.has(HitConfirmedPayload.PARRY)) return PARRY;
        if (hit.has(HitConfirmedPayload.CRYSTAL)) return CRYSTAL;
        if (hit.has(HitConfirmedPayload.OVERDRIVE | HitConfirmedPayload.EVOLUTION)) return OVERDRIVE;
        if (hit.has(HitConfirmedPayload.THUNDER)) return THUNDER;
        if (hit.has(HitConfirmedPayload.COMBINED)) return COMBINED;
        if (hit.has(HitConfirmedPayload.RESONANT)) return COUNTER;
        if (hit.has(HitConfirmedPayload.TELEKINETIC)) return TELEKINETIC;
        if (hit.has(HitConfirmedPayload.FLAME | HitConfirmedPayload.CRIT)) return FLAME;
        if (hit.has(HitConfirmedPayload.VERTICAL)) return VERTICAL;
        return hit.has(HitConfirmedPayload.SEVERANCE) ? HORIZONTAL : HEAVY;
    }

    public static Profile profile(RegistryAccess access, ResourceLocation id) {
        return access.registry(REGISTRY).map(r -> r.get(id)).orElse(null);
    }

    public static List<ResourceLocation> ids(RegistryAccess access) {
        return access.registry(REGISTRY).stream().flatMap(r -> r.keySet().stream()).sorted().toList();
    }

    private static ResourceLocation id(String key) { return IntelligentEvolution.id(key); }
    private ImpactLibrary() {}
}
