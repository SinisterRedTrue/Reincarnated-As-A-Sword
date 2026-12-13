package com.intelligentevolution.evolution;

import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.SwordStats;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Development reads and mutations use the same tree and stage data as survival progression. */
public final class TreeDiagnostics {
    public static List<String> problems(RegistryAccess access) {
        Registry<SkillTreeNode> tree = IEEvolution.tree(access).orElse(null);
        if (tree == null) return List.of("Skill tree registry is missing");
        List<String> problems = new ArrayList<>();
        Set<ResourceLocation> complete = new HashSet<>(), visiting = new HashSet<>();
        for (ResourceLocation id : tree.keySet().stream().sorted().toList()) {
            SkillTreeNode node = tree.get(id);
            if (node.requiredStage() < 1 || node.requiredStage() > IEEvolution.MAX_STAGE
                    || node.type() == SkillTreeNode.Type.STAGE && IEEvolution.stage(access, node.stage()) == null)
                problems.add(id + " has an invalid stage");
            if (node.type() == SkillTreeNode.Type.SKILL && node.skill().map(s -> IESkills.get(access, s)).isEmpty())
                problems.add(id + " grants an unknown skill");
            if (node.type() == SkillTreeNode.Type.PASSIVE && node.cost() < 0) problems.add(id + " has a negative cost");
            for (String stat : node.stats().keySet()) if (SwordStats.DEFAULT.plus(stat, 1f) == SwordStats.DEFAULT)
                problems.add(id + " has an unknown attribute " + stat);
            for (ResourceLocation parent : node.parents()) if (!tree.containsKey(parent)) problems.add(id + " is missing " + parent);
            cycle(tree, id, visiting, complete, problems);
        }
        return List.copyOf(problems);
    }

    private static void cycle(Registry<SkillTreeNode> tree, ResourceLocation id, Set<ResourceLocation> visiting,
                              Set<ResourceLocation> complete, List<String> problems) {
        if (complete.contains(id) || !tree.containsKey(id)) return;
        if (!visiting.add(id)) {
            problems.add(id + " has a prerequisite cycle");
            return;
        }
        for (ResourceLocation parent : tree.get(id).parents()) cycle(tree, parent, visiting, complete, problems);
        visiting.remove(id);
        complete.add(id);
    }

    public static String describe(Registry<SkillTreeNode> tree, ResourceLocation id, SwordData data) {
        SkillTreeNode node = tree.get(id);
        return id + "  " + IEEvolution.state(tree, id, data) + "  stage " + node.requiredStage()
                + "  cost " + (node.type() == SkillTreeNode.Type.PASSIVE ? node.cost() : 0)
                + "  parents " + node.parents() + "  attributes " + node.stats()
                + "  grants " + node.skill().map(ResourceLocation::toString).orElse("none");
    }

    public static boolean change(ServerPlayer player, ResourceLocation id, boolean unlock) {
        var access = player.registryAccess();
        var tree = IEEvolution.tree(access).orElse(null);
        if (tree == null || !tree.containsKey(id) || !problems(access).isEmpty()) return false;
        SwordData data = SwordFormService.data(player);
        if (unlock) grant(access, tree, data, id);
        else {
            revoke(access, data, id, tree.get(id));
            prune(tree, access, data);
        }
        sync(player);
        return true;
    }

    public static boolean unlockAll(ServerPlayer player) {
        var access = player.registryAccess();
        var tree = IEEvolution.tree(access).orElse(null);
        if (tree == null || !problems(access).isEmpty()) return false;
        SwordData data = SwordFormService.data(player);
        for (ResourceLocation id : tree.keySet().stream().sorted().toList()) grant(access, tree, data, id);
        sync(player);
        return true;
    }

    public static void reset(ServerPlayer player) {
        SwordData data = SwordFormService.data(player);
        var access = player.registryAccess();
        IEEvolution.tree(access).ifPresent(tree -> {
            for (ResourceLocation id : tree.keySet()) {
                SkillTreeNode node = tree.get(id);
                if (node.type() != SkillTreeNode.Type.STAGE) revoke(access, data, id, node);
            }
        });
        stage(access, data, 1);
        data.setGrowthPoints(0);
        sync(player);
    }

    public static boolean setStage(ServerPlayer player, int value) {
        RegistryAccess access = player.registryAccess();
        if (IEEvolution.stage(access, value) == null) return false;
        SwordData data = SwordFormService.data(player);
        stage(access, data, value);
        IEEvolution.tree(access).ifPresent(tree -> prune(tree, access, data));
        sync(player);
        return true;
    }

    private static void grant(RegistryAccess access, Registry<SkillTreeNode> tree, SwordData data, ResourceLocation id) {
        if (IEEvolution.isActive(tree, id, data)) return;
        SkillTreeNode node = tree.get(id);
        for (ResourceLocation parent : node.parents()) grant(access, tree, data, parent);
        if (data.stage() < node.requiredStage()) stage(access, data, node.requiredStage());
        switch (node.type()) {
            case STAGE -> stage(access, data, Math.max(data.stage(), node.stage()));
            case SKILL -> node.skill().ifPresent(data::learn);
            case PASSIVE -> {
                data.addNode(id);
                IEEvolution.applyStats(data, node.stats());
            }
        }
    }

    private static void revoke(RegistryAccess access, SwordData data, ResourceLocation id, SkillTreeNode node) {
        switch (node.type()) {
            case STAGE -> {
                if (data.stage() >= node.stage()) stage(access, data, Math.max(1, node.stage() - 1));
            }
            case SKILL -> node.skill().ifPresent(data::forget);
            case PASSIVE -> {
                if (data.hasNode(id)) {
                    data.removeNode(id);
                    removeStats(data, node.stats());
                }
            }
        }
    }

    private static void prune(Registry<SkillTreeNode> tree, RegistryAccess access, SwordData data) {
        boolean changed;
        do {
            changed = false;
            for (ResourceLocation id : tree.keySet()) {
                SkillTreeNode node = tree.get(id);
                if (node.type() != SkillTreeNode.Type.PASSIVE || !data.hasNode(id)) continue;
                if (node.requiredStage() > data.stage() || node.parents().stream().anyMatch(p -> !IEEvolution.isActive(tree, p, data))) {
                    revoke(access, data, id, node);
                    changed = true;
                }
            }
        } while (changed);
    }

    private static void stage(RegistryAccess access, SwordData data, int value) {
        for (int i = data.stage(); i > value; i--) {
            var old = IEEvolution.stage(access, i);
            if (old != null) removeStats(data, old.statBonus());
        }
        for (int i = data.stage() + 1; i <= value; i++) {
            var next = IEEvolution.stage(access, i);
            if (next != null) IEEvolution.applyStats(data, next.statBonus());
        }
        data.setStage(value);
    }

    private static void removeStats(SwordData data, Map<String, Float> bonus) {
        SwordStats current = data.stats();
        for (var entry : bonus.entrySet()) current = current.plus(entry.getKey(), -entry.getValue());
        data.setStats(current);
    }

    public static void sync(ServerPlayer player) {
        EvolutionService.mirrorStage(player);
        SwordFormService.syncData(player);
        SwordResources.sendNow(player);
    }

    private TreeDiagnostics() {}
}
