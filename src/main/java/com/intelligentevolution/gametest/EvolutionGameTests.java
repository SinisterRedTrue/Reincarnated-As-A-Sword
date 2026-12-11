package com.intelligentevolution.gametest;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.evolution.EvolutionService;
import com.intelligentevolution.evolution.EvolutionStageDefinition;
import com.intelligentevolution.evolution.IEEvolution;
import com.intelligentevolution.evolution.SkillTreeNode;
import com.intelligentevolution.network.SkillTreeActionPayload;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.SwordStats;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Registry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Evolution stages II–III and the skill tree: data integrity, level caps, migration, evolve and unlock rules. */
@GameTestHolder(IntelligentEvolution.MODID)
@PrefixGameTestTemplate(false)
public final class EvolutionGameTests {
    private static ResourceLocation id(String path) {
        return IntelligentEvolution.id(path);
    }

    private static Registry<SkillTreeNode> tree(GameTestHelper helper) {
        return IEEvolution.tree(helper.getLevel().registryAccess()).orElseThrow();
    }

    @GameTest(template = "empty")
    public static void stageAndTreeDataIsConsistent(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        int lastCap = 0;
        for (int s = 1; s <= IEEvolution.MAX_STAGE; s++) {
            EvolutionStageDefinition def = IEEvolution.stage(access, s);
            helper.assertTrue(def != null && def.stage() == s, "stage_" + s + " is loaded");
            helper.assertTrue(def.maxLevel() > lastCap, "stage " + s + " raises the level cap");
            if (s > 1) helper.assertTrue(def.requires().level() == lastCap, "stage " + s + " needs the previous cap");
            for (String stat : def.statBonus().keySet()) helper.assertTrue(SwordStats.STAT_NAMES.contains(stat), "known stat " + stat);
            lastCap = def.maxLevel();
        }

        Registry<SkillTreeNode> tree = tree(helper);
        helper.assertTrue(tree.size() >= 20, "the tree has its nodes: " + tree.size());
        Set<String> cells = new HashSet<>();
        Set<Integer> stageNodes = new HashSet<>();
        for (var e : tree.entrySet()) {
            ResourceLocation nid = e.getKey().location();
            SkillTreeNode n = e.getValue();
            helper.assertTrue(cells.add(n.x() + "," + n.y()), "no two nodes share a cell: " + nid);
            for (ResourceLocation parent : n.parents()) helper.assertTrue(tree.containsKey(parent), nid + " parent " + parent + " exists");
            for (String stat : n.stats().keySet()) helper.assertTrue(SwordStats.STAT_NAMES.contains(stat), nid + " known stat " + stat);
            helper.assertTrue(n.requiredStage() >= 1 && n.requiredStage() <= IEEvolution.MAX_STAGE, nid + " stage in range");
            switch (n.type()) {
                case SKILL -> helper.assertTrue(n.skill().isPresent() && IESkills.get(access, n.skill().get()) != null,
                        nid + " names a loaded skill");
                case PASSIVE -> helper.assertTrue(n.cost() >= 1 && !n.parents().isEmpty() && !n.stats().isEmpty(),
                        nid + " costs points, has parents and gives stats");
                case STAGE -> stageNodes.add(n.stage());
            }
            // no cycles: walking parents never returns to the node
            Set<ResourceLocation> seen = new HashSet<>();
            List<ResourceLocation> frontier = new java.util.ArrayList<>(n.parents());
            while (!frontier.isEmpty()) {
                ResourceLocation p = frontier.removeLast();
                helper.assertTrue(!p.equals(nid), nid + " is not its own ancestor");
                if (seen.add(p) && tree.get(p) != null) frontier.addAll(tree.get(p).parents());
            }
        }
        for (int s = 1; s <= IEEvolution.MAX_STAGE; s++) helper.assertTrue(stageNodes.contains(s), "a stage node for stage " + s);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void levelCapFollowsStageAndPaysPoints(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        SwordData d = new SwordData();
        int gained = d.gainEvolutionXp(1_000_000, IEEvolution.maxLevel(access, d.stage()));
        helper.assertTrue(d.level() == 10 && gained == 9, "stage I stops at 10: " + d.level());
        helper.assertTrue(d.growthPoints() == 9, "one point per level: " + d.growthPoints());
        helper.assertTrue(d.evolutionXp() == SwordData.xpToNextLevel(10), "the bar reads full at the cap");
        d.setStage(2);
        d.gainEvolutionXp(1_000_000, IEEvolution.maxLevel(access, 2));
        helper.assertTrue(d.level() == 20 && d.growthPoints() == 19, "stage II stops at 20: " + d.level());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void schemaOneSavesGetPointsForTheirLevels(GameTestHelper helper) {
        JsonObject old = new JsonObject();
        old.addProperty("schema_version", 1);
        old.addProperty("level", 7);
        SwordData migrated = SwordData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        helper.assertTrue(migrated.stage() == 1 && migrated.growthPoints() == 6, "v1 level 7 → 6 points, stage I");

        migrated.setStage(2);
        migrated.addNode(id("keen_steel"));
        migrated.markSeen(List.of(id("awakened")));
        var json = SwordData.CODEC.encodeStart(JsonOps.INSTANCE, migrated).getOrThrow();
        SwordData back = SwordData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        helper.assertTrue(back.stage() == 2 && back.growthPoints() == 6 && back.hasNode(id("keen_steel"))
                && back.hasSeen(id("awakened")), "v2 round trip keeps stage, points, nodes and seen");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void evolveNeedsEveryCondition(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        SwordData d = SwordFormService.data(player);
        d.gainEvolutionXp(1_000_000, IEEvolution.maxLevel(player.registryAccess(), 1));
        helper.assertTrue(!EvolutionService.evolve(player), "level alone is not enough");

        d.recordAbsorption(ResourceLocation.withDefaultNamespace("zombie"));
        d.recordAbsorption(ResourceLocation.withDefaultNamespace("skeleton"));
        d.recordAbsorption(ResourceLocation.withDefaultNamespace("spider"));
        helper.assertTrue(!IEEvolution.canEvolve(player.registryAccess(), d), "still needs a skill");
        d.learn(IESkills.AIR_SLASH);
        helper.assertTrue(IEEvolution.canEvolve(player.registryAccess(), d), "all conditions met");

        float attackBefore = d.stats().attackPower();
        int pointsBefore = d.growthPoints();
        helper.assertTrue(EvolutionService.evolve(player), "evolves");
        helper.assertTrue(d.stage() == 2, "stage II");
        helper.assertTrue(SwordFormService.form(player).stage() == 2, "the public form shows stage II");
        EvolutionStageDefinition two = IEEvolution.stage(player.registryAccess(), 2);
        helper.assertTrue(Math.abs(d.stats().attackPower() - attackBefore - two.statBonus().get("attack_power")) < 1e-4,
                "stage bonus applied");
        helper.assertTrue(d.growthPoints() == pointsBefore + two.points(), "evolution grants points");
        helper.assertTrue(d.mana() == d.stats().maxMana(), "mana refilled to the new maximum");
        helper.assertTrue(!EvolutionService.evolve(player), "stage III needs level 20");

        helper.assertTrue(EvolutionService.evolve(player, true), "force evolves to III");
        helper.assertTrue(!EvolutionService.evolve(player, true), "no stage IV in this build");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void unlockFollowsParentsStageAndPoints(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        SwordData d = SwordFormService.data(player);
        Registry<SkillTreeNode> tree = tree(helper);
        ResourceLocation keen = id("keen_steel"), wind = id("wind_attunement"), honed = id("honed_resonance");

        helper.assertTrue(IEEvolution.unlockProblems(tree, keen, d).equals(List.of(IEEvolution.Problem.NOT_ENOUGH_POINTS)),
                "needs a point");
        helper.assertTrue(!EvolutionService.unlock(player, keen), "refused without points");
        d.setGrowthPoints(5);
        float attack = d.stats().attackPower();
        helper.assertTrue(EvolutionService.unlock(player, keen), "unlocks");
        helper.assertTrue(d.hasNode(keen) && d.growthPoints() == 4 && Math.abs(d.stats().attackPower() - attack - 0.5f) < 1e-4,
                "point spent, stat applied");
        helper.assertTrue(!EvolutionService.unlock(player, keen), "cannot buy twice");
        helper.assertTrue(IEEvolution.state(tree, keen, d) == IEEvolution.NodeState.ACTIVE, "now active");

        helper.assertTrue(IEEvolution.unlockProblems(tree, wind, d).contains(IEEvolution.Problem.PARENT_INACTIVE),
                "the wind branch waits for Air Slash");
        d.learn(IESkills.AIR_SLASH);
        helper.assertTrue(IEEvolution.state(tree, wind, d) == IEEvolution.NodeState.AVAILABLE, "opened by the crystal skill");

        d.addNode(id("tempered_core"));
        helper.assertTrue(IEEvolution.unlockProblems(tree, honed, d).contains(IEEvolution.Problem.STAGE_TOO_LOW), "needs stage II");
        helper.assertTrue(!EvolutionService.unlock(player, id("air_slash")), "skill nodes are never bought");
        helper.assertTrue(!EvolutionService.unlock(player, id("no_such_node")), "unknown nodes are refused");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void closingTheScreenMarksActiveNodesSeen(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        SwordData d = SwordFormService.data(player);
        d.learn(IESkills.FLAME_BLADE);
        helper.assertTrue(!d.hasSeen(id("flame_blade")) && !d.hasSeen(id("awakened")), "new before viewing");
        EvolutionService.markSeen(player);
        helper.assertTrue(d.hasSeen(id("flame_blade")) && d.hasSeen(id("awakened")), "seen after closing");
        helper.assertTrue(!d.hasSeen(id("air_slash")), "unlearned skills stay unseen");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void skillTreeActionPayloadRoundTrips(GameTestHelper helper) {
        for (SkillTreeActionPayload p : List.of(SkillTreeActionPayload.unlock(id("mana_well")),
                SkillTreeActionPayload.of(SkillTreeActionPayload.Action.EVOLVE),
                SkillTreeActionPayload.of(SkillTreeActionPayload.Action.MARK_SEEN))) {
            ByteBuf buf = Unpooled.buffer();
            SkillTreeActionPayload.STREAM_CODEC.encode(buf, p);
            SkillTreeActionPayload back = SkillTreeActionPayload.STREAM_CODEC.decode(buf);
            helper.assertTrue(back.equals(p), "round trip " + p);
        }
        helper.succeed();
    }
}
