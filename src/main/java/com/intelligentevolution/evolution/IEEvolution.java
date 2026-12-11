package com.intelligentevolution.evolution;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SwordData;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The evolution-stage and skill-tree datapack registries, and the pure rules over them (shared by the server, which
 * enforces them, and the screen, which explains them). Files:
 * {@code data/<ns>/intelligent_evolution/evolution_stage/stage_<n>.json} and
 * {@code data/<ns>/intelligent_evolution/skill_tree/<node>.json}.
 */
public final class IEEvolution {
    public static final ResourceKey<Registry<EvolutionStageDefinition>> STAGES =
            ResourceKey.createRegistryKey(IntelligentEvolution.id("evolution_stage"));
    public static final ResourceKey<Registry<SkillTreeNode>> TREE =
            ResourceKey.createRegistryKey(IntelligentEvolution.id("skill_tree"));

    /** Highest stage that has a model and data in this build. */
    public static final int MAX_STAGE = 3;

    public static void register(IEventBus modBus) {
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> {
            event.dataPackRegistry(STAGES, EvolutionStageDefinition.CODEC, EvolutionStageDefinition.CODEC);
            event.dataPackRegistry(TREE, SkillTreeNode.CODEC, SkillTreeNode.CODEC);
        });
    }

    // ------------------------------------------------------------------ stages

    public static @Nullable EvolutionStageDefinition stage(@Nullable RegistryAccess access, int stage) {
        if (access == null) return null;
        return access.registry(STAGES).map(r -> r.get(IntelligentEvolution.id("stage_" + stage))).orElse(null);
    }

    /** Level cap of {@code stage}: from its file, else 10 per stage. */
    public static int maxLevel(@Nullable RegistryAccess access, int stage) {
        EvolutionStageDefinition def = stage(access, stage);
        return def == null ? SwordData.defaultMaxLevel(stage) : def.maxLevel();
    }

    /** The stage the sword would evolve into, or null at the last stage of this build. */
    public static @Nullable EvolutionStageDefinition next(@Nullable RegistryAccess access, SwordData data) {
        if (data.stage() >= MAX_STAGE) return null;
        return stage(access, data.stage() + 1);
    }

    public enum Condition { LEVEL, DISTINCT_ABSORBED, SKILLS_KNOWN }

    /** One evolution condition and how far the sword is along it. */
    public record Check(Condition condition, int have, int need) {
        public boolean met() {
            return have >= need;
        }
    }

    public static List<Check> checks(EvolutionStageDefinition target, SwordData data) {
        EvolutionStageDefinition.Requirements r = target.requires();
        return List.of(
                new Check(Condition.LEVEL, data.level(), r.level()),
                new Check(Condition.DISTINCT_ABSORBED, data.distinctAbsorbed(), r.distinctAbsorbed()),
                new Check(Condition.SKILLS_KNOWN, data.learnedSkills().size(), r.skillsKnown()));
    }

    /** True if a next stage exists and every condition for it is met. */
    public static boolean canEvolve(@Nullable RegistryAccess access, SwordData data) {
        EvolutionStageDefinition next = next(access, data);
        return next != null && checks(next, data).stream().allMatch(Check::met);
    }

    // ------------------------------------------------------------------ skill tree

    public enum NodeState {
        /** Reached, learned or bought. */
        ACTIVE,
        /** A passive whose conditions are all met, including enough points: one click unlocks it. */
        AVAILABLE,
        LOCKED
    }

    public static Optional<Registry<SkillTreeNode>> tree(@Nullable RegistryAccess access) {
        return access == null ? Optional.empty() : access.registry(TREE);
    }

    public static boolean isActive(Registry<SkillTreeNode> tree, ResourceLocation id, SwordData data) {
        SkillTreeNode node = tree.get(id);
        if (node == null) return false;
        return switch (node.type()) {
            case STAGE -> data.stage() >= node.stage();
            case SKILL -> node.skill().map(data::knows).orElse(false);
            case PASSIVE -> data.hasNode(id);
        };
    }

    public static NodeState state(Registry<SkillTreeNode> tree, ResourceLocation id, SwordData data) {
        if (isActive(tree, id, data)) return NodeState.ACTIVE;
        return unlockProblems(tree, id, data).isEmpty() ? NodeState.AVAILABLE : NodeState.LOCKED;
    }

    public enum Problem { NOT_PURCHASABLE, ALREADY_ACTIVE, PARENT_INACTIVE, STAGE_TOO_LOW, NOT_ENOUGH_POINTS, UNKNOWN_NODE }

    /** Why {@code id} cannot be unlocked with points right now; empty if it can. */
    public static List<Problem> unlockProblems(Registry<SkillTreeNode> tree, ResourceLocation id, SwordData data) {
        SkillTreeNode node = tree.get(id);
        if (node == null) return List.of(Problem.UNKNOWN_NODE);
        if (node.type() != SkillTreeNode.Type.PASSIVE) return List.of(Problem.NOT_PURCHASABLE);
        if (data.hasNode(id)) return List.of(Problem.ALREADY_ACTIVE);
        List<Problem> out = new ArrayList<>();
        if (!node.parents().stream().allMatch(p -> isActive(tree, p, data))) out.add(Problem.PARENT_INACTIVE);
        if (data.stage() < node.requiredStage()) out.add(Problem.STAGE_TOO_LOW);
        if (data.growthPoints() < node.cost()) out.add(Problem.NOT_ENOUGH_POINTS);
        return out;
    }

    /** Adds every stat in {@code bonus} to the sword's stats. */
    public static void applyStats(SwordData data, Map<String, Float> bonus) {
        var stats = data.stats();
        for (Map.Entry<String, Float> e : bonus.entrySet()) stats = stats.plus(e.getKey(), e.getValue());
        data.setStats(stats);
    }

    private IEEvolution() {}
}
