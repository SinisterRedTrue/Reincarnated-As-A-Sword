package com.intelligentevolution.evolution;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Map;

/**
 * One evolution stage (datapack registry {@code intelligent_evolution:evolution_stage}, synced to clients). File
 * {@code stage_<n>.json}. The sword reaches this stage from the previous one once {@code requires} is met and the
 * player chooses to evolve.
 *
 * @param stage     1-based stage number
 * @param maxLevel  sword level cap while at this stage
 * @param requires  conditions to evolve <em>into</em> this stage (ignored for stage 1)
 * @param statBonus stats added once, when the sword evolves into this stage (SwordStats codec names)
 * @param points    extra growth points granted on evolving into this stage
 */
public record EvolutionStageDefinition(int stage, int maxLevel, Requirements requires, Map<String, Float> statBonus, int points) {

    /**
     * @param level            sword level needed (normally the previous stage's cap)
     * @param distinctAbsorbed different monster types the sword has absorbed crystals from
     * @param skillsKnown      skills learned (active or passive)
     */
    public record Requirements(int level, int distinctAbsorbed, int skillsKnown) {
        public static final Requirements NONE = new Requirements(1, 0, 0);
        public static final Codec<Requirements> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("level", 1).forGetter(Requirements::level),
                Codec.INT.optionalFieldOf("distinct_absorbed", 0).forGetter(Requirements::distinctAbsorbed),
                Codec.INT.optionalFieldOf("skills_known", 0).forGetter(Requirements::skillsKnown)
        ).apply(i, Requirements::new));
    }

    public static final Codec<EvolutionStageDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("stage").forGetter(EvolutionStageDefinition::stage),
            Codec.INT.fieldOf("max_level").forGetter(EvolutionStageDefinition::maxLevel),
            Requirements.CODEC.optionalFieldOf("requires", Requirements.NONE).forGetter(EvolutionStageDefinition::requires),
            Codec.unboundedMap(Codec.STRING, Codec.FLOAT).optionalFieldOf("stat_bonus", Map.of()).forGetter(EvolutionStageDefinition::statBonus),
            Codec.INT.optionalFieldOf("points", 0).forGetter(EvolutionStageDefinition::points)
    ).apply(i, EvolutionStageDefinition::new));
}
