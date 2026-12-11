package com.intelligentevolution.skill;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * Tuning of one ability (datapack registry {@code intelligent_evolution:skill}, synced to clients). Shared fields are
 * the cost, the cooldown and the sword motions it plays (attack ids, used in turn when there are several); everything
 * specific to one ability lives in {@code params}, read with {@link #param} and a code default.
 *
 * @param element  wind, fire or lightning (affinity lookup)
 * @param attacks  sword motions from the attack registry; empty for buffs
 * @param passive  always on once learned (never equipped in a slot, cannot be cast)
 */
public record SkillDefinition(String element, float manaCost, int cooldownTicks, List<ResourceLocation> attacks,
                              Map<String, Float> params, boolean passive) {
    public static final Codec<SkillDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("element", "none").forGetter(SkillDefinition::element),
            Codec.FLOAT.fieldOf("mana_cost").forGetter(SkillDefinition::manaCost),
            Codec.INT.fieldOf("cooldown_ticks").forGetter(SkillDefinition::cooldownTicks),
            ResourceLocation.CODEC.listOf().optionalFieldOf("attacks", List.of()).forGetter(SkillDefinition::attacks),
            Codec.unboundedMap(Codec.STRING, Codec.FLOAT).optionalFieldOf("params", Map.of()).forGetter(SkillDefinition::params),
            Codec.BOOL.optionalFieldOf("passive", false).forGetter(SkillDefinition::passive)
    ).apply(i, SkillDefinition::new));

    public float param(String key, float fallback) {
        Float v = params.get(key);
        return v == null ? fallback : v;
    }

    /** {@code base + perLevel × level}, the common scaling shape. */
    public float scaled(String key, float base, float perLevel, int level) {
        return param(key + "_base", base) + param(key + "_per_level", perLevel) * level;
    }
}
