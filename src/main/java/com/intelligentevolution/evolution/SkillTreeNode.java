package com.intelligentevolution.evolution;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One node of the skill tree (datapack registry {@code intelligent_evolution:skill_tree}, synced to clients). Text lives
 * in lang: {@code skill_tree.<namespace>.<path>.name}, {@code .desc}, and {@code .hint} for skill nodes.
 *
 * @param type          what makes the node active (see {@link Type})
 * @param skill         the skill a {@link Type#SKILL} node stands for
 * @param stage         the stage a {@link Type#STAGE} node stands for
 * @param x             canvas position in grid cells (0,0 = Stage I core; +y is down)
 * @param y             canvas position in grid cells
 * @param branch        colour and filter group: core, wind, fire, lightning
 * @param parents       nodes that must all be active before a passive can be unlocked (also the drawn connectors)
 * @param requiredStage stage the sword must have reached
 * @param cost          growth points to unlock a passive
 * @param stats         stats added once, on unlock (SwordStats codec names)
 */
public record SkillTreeNode(Type type, Optional<ResourceLocation> skill, int stage, int x, int y, String branch,
                            List<ResourceLocation> parents, int requiredStage, int cost, Map<String, Float> stats) {

    public enum Type implements StringRepresentable {
        /** Active once the sword reaches {@code stage}. The spine of the tree. */
        STAGE("stage"),
        /** Active once the skill is learned from a crystal; never bought with points. */
        SKILL("skill"),
        /** Bought with growth points once its parents are active. */
        PASSIVE("passive");

        public static final Codec<Type> CODEC = StringRepresentable.fromEnum(Type::values);
        private final String name;

        Type(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    public static final Codec<SkillTreeNode> CODEC = RecordCodecBuilder.create(i -> i.group(
            Type.CODEC.fieldOf("type").forGetter(SkillTreeNode::type),
            ResourceLocation.CODEC.optionalFieldOf("skill").forGetter(SkillTreeNode::skill),
            Codec.INT.optionalFieldOf("stage", 1).forGetter(SkillTreeNode::stage),
            Codec.INT.fieldOf("x").forGetter(SkillTreeNode::x),
            Codec.INT.fieldOf("y").forGetter(SkillTreeNode::y),
            Codec.STRING.optionalFieldOf("branch", "core").forGetter(SkillTreeNode::branch),
            ResourceLocation.CODEC.listOf().optionalFieldOf("parents", List.of()).forGetter(SkillTreeNode::parents),
            Codec.INT.optionalFieldOf("required_stage", 1).forGetter(SkillTreeNode::requiredStage),
            Codec.INT.optionalFieldOf("cost", 1).forGetter(SkillTreeNode::cost),
            Codec.unboundedMap(Codec.STRING, Codec.FLOAT).optionalFieldOf("stats", Map.of()).forGetter(SkillTreeNode::stats)
    ).apply(i, SkillTreeNode::new));
}
