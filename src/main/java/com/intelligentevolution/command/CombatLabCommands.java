package com.intelligentevolution.command;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.evolution.IEEvolution;
import com.intelligentevolution.evolution.TreeDiagnostics;
import com.intelligentevolution.network.DebugTogglePayload;
import com.intelligentevolution.network.IENet;
import com.intelligentevolution.network.ImpactPreviewPayload;
import com.intelligentevolution.resonance.ResonanceInput;
import com.intelligentevolution.resonance.SoloPartner;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.ImpactLibrary;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Creative-only combat laboratory commands. Normal skill and Resonance inputs still go through their own validation. */
final class CombatLabCommands {
    private static LiteralArgumentBuilder<CommandSourceStack> laboratory(String name) {
        return Commands.literal(name).requires(source -> source.getEntity() instanceof ServerPlayer player && LabSnapshot.allowed(player));
    }

    static LiteralArgumentBuilder<CommandSourceStack> partner() {
        return laboratory("partner")
                .then(Commands.literal("spawn")
                        .then(Commands.literal("sword").executes(c -> result(c, SoloPartner.spawn(player(c), true), "Sword partner joined")))
                        .then(Commands.literal("wielder").executes(c -> result(c, SoloPartner.spawn(player(c), false), "Wielder partner joined"))))
                .then(Commands.literal("remove").executes(c -> {
                    if (SoloPartner.partner(player(c)) == null) return result(c, false, "");
                    LabSnapshot.close(player(c));
                    return result(c, true, "Partner removed and original character restored");
                }))
                .then(Commands.literal("switch").executes(c -> result(c, SoloPartner.switchRole(player(c)), "Switched control")))
                .then(Commands.literal("hold").executes(c -> result(c, SoloPartner.hold(player(c)), "Handoff requested")))
                .then(Commands.literal("release").executes(c -> result(c, SoloPartner.release(player(c)), "Sword released")))
                .then(Commands.literal("follow").executes(c -> {
                    ServerPlayer player = player(c);
                    return result(c, SoloPartner.partner(player) != null,
                            SoloPartner.follow(player) ? "Partner following" : "Partner waiting");
                }))
                .then(Commands.literal("attack").executes(c -> result(c, SoloPartner.attack(player(c)), "Attack input sent")))
                .then(Commands.literal("parry").executes(c -> result(c, SoloPartner.parry(player(c)), "Parry input sent")))
                .then(Commands.literal("reinforce").executes(c -> result(c,
                        SoloPartner.support(player(c), ResonanceInput.Action.ASSIST), "Reinforcement input sent")))
                .then(Commands.literal("counter").executes(c -> result(c,
                        SoloPartner.support(player(c), ResonanceInput.Action.COUNTER), "Counter input sent")))
                .then(Commands.literal("ward").executes(c -> result(c,
                        SoloPartner.support(player(c), ResonanceInput.Action.WARD), "Ward input sent")))
                .then(Commands.literal("spar").executes(c -> result(c, SoloPartner.spar(player(c)), "Sparring partner attacked")))
                .then(Commands.literal("rebond").executes(c -> result(c, SoloPartner.rebond(player(c)), "Training bond restored")))
                .then(Commands.literal("cast").then(Commands.argument("skill", ResourceLocationArgument.id())
                        .executes(c -> cast(c, false)).then(Commands.literal("combo").executes(c -> cast(c, true)))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> resonance() {
        return laboratory("resonance")
                .then(Commands.literal("set").then(Commands.argument("meter", IntegerArgumentType.integer(0, 100))
                        .executes(c -> result(c, SoloPartner.meter(player(c), IntegerArgumentType.getInteger(c, "meter"), false),
                                "Training Resonance set"))))
                .then(Commands.literal("overdrive").executes(c -> result(c, SoloPartner.meter(player(c), 100, true),
                        "Training Overdrive active")));
    }

    static LiteralArgumentBuilder<CommandSourceStack> skillTree() {
        return laboratory("skilltree")
                .then(Commands.literal("unlock_all").executes(c -> result(c, TreeDiagnostics.unlockAll(editSword(c)), "All nodes active")))
                .then(Commands.literal("reset").executes(c -> {
                    TreeDiagnostics.reset(editSword(c));
                    return result(c, true, "Training tree reset");
                }))
                .then(nodeCommand("unlock", true)).then(nodeCommand("lock", false))
                .then(Commands.literal("points").then(Commands.argument("amount", IntegerArgumentType.integer(0, 100000))
                        .executes(c -> {
                            ServerPlayer sword = editSword(c);
                            SwordFormService.data(sword).setGrowthPoints(IntegerArgumentType.getInteger(c, "amount"));
                            TreeDiagnostics.sync(sword);
                            return result(c, true, "Training growth points updated");
                        })))
                .then(Commands.literal("validate").executes(c -> {
                    var problems = TreeDiagnostics.problems(c.getSource().registryAccess());
                    for (String problem : problems) c.getSource().sendFailure(Component.literal(problem));
                    return result(c, problems.isEmpty(), "Skill tree definitions passed validation");
                }))
                .then(Commands.literal("dump").executes(CombatLabCommands::dump))
                .then(Commands.literal("overlay").then(Commands.argument("enabled", BoolArgumentType.bool()).executes(c -> {
                    IENet.send(player(c), new DebugTogglePayload(DebugTogglePayload.SKILL_TREE, BoolArgumentType.getBool(c, "enabled")));
                    return result(c, true, "Skill tree overlay updated");
                })))
                .then(Commands.literal("restore").executes(c -> {
                    LabSnapshot.close(player(c));
                    return result(c, true, "Original character restored");
                }));
    }

    static LiteralArgumentBuilder<CommandSourceStack> evolution() {
        return laboratory("evolution").then(Commands.literal("stage")
                .then(Commands.argument("number", IntegerArgumentType.integer(1, IEEvolution.MAX_STAGE)).executes(c ->
                        result(c, TreeDiagnostics.setStage(editSword(c), IntegerArgumentType.getInteger(c, "number")),
                                "Training stage updated"))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> impact() {
        return laboratory("impact")
                .then(Commands.literal("list").executes(c -> {
                    var ids = ImpactLibrary.ids(c.getSource().registryAccess());
                    for (var id : ids) c.getSource().sendSuccess(() -> Component.literal(id.toString()), false);
                    return ids.size();
                }))
                .then(Commands.literal("play").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(ImpactLibrary.ids(c.getSource().registryAccess()), b))
                        .executes(c -> {
                            ResourceLocation id = ResourceLocationArgument.getId(c, "id");
                            if (ImpactLibrary.profile(c.getSource().registryAccess(), id) == null)
                                id = IntelligentEvolution.id(id.getPath());
                            if (ImpactLibrary.profile(c.getSource().registryAccess(), id) == null) return result(c, false, "");
                            IENet.send(player(c), new ImpactPreviewPayload(id, false));
                            return result(c, true, "Impact preview queued");
                        })))
                .then(Commands.literal("showcase").executes(c -> {
                    IENet.send(player(c), new ImpactPreviewPayload(ImpactLibrary.preset(0), true));
                    return result(c, true, "Impact library showcase queued");
                }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> nodeCommand(String name, boolean unlock) {
        return Commands.literal(name).then(Commands.argument("node", ResourceLocationArgument.id())
                .suggests((c, b) -> SharedSuggestionProvider.suggestResource(IEEvolution.tree(c.getSource().registryAccess())
                        .map(net.minecraft.core.Registry::keySet).orElse(java.util.Set.of()), b))
                .executes(c -> {
                    ServerPlayer sword = editSword(c);
                    ResourceLocation id = ResourceLocationArgument.getId(c, "node");
                    if (id.getNamespace().equals("minecraft")) id = IntelligentEvolution.id(id.getPath());
                    return result(c, TreeDiagnostics.change(sword, id, unlock), "Training node " + id + (unlock ? " unlocked" : " locked"));
                }));
    }

    private static int dump(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer sword = targetSword(player(c));
        var data = SwordFormService.data(sword);
        var tree = IEEvolution.tree(c.getSource().registryAccess()).orElse(null);
        if (tree == null) return result(c, false, "");
        c.getSource().sendSuccess(() -> Component.literal("Stage " + data.stage() + "  Points " + data.growthPoints()
                + "  Effective attributes " + data.stats()), false);
        for (ResourceLocation id : tree.keySet().stream().sorted().toList()) {
            c.getSource().sendSuccess(() -> Component.literal(TreeDiagnostics.describe(tree, id, data)), false);
        }
        return tree.size();
    }

    private static int cast(CommandContext<CommandSourceStack> context, boolean combo) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(context, "skill");
        if (id.getNamespace().equals("minecraft")) id = IntelligentEvolution.id(id.getPath());
        return result(context, SoloPartner.cast(player(context), id, combo), "Partner cast accepted");
    }

    private static ServerPlayer targetSword(ServerPlayer owner) {
        ServerPlayer partner = SoloPartner.partner(owner);
        return !SwordFormService.isSword(owner) && partner != null && SwordFormService.isSword(partner) ? partner : owner;
    }

    private static ServerPlayer editSword(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer owner = player(c);
        LabSnapshot.begin(owner);
        return targetSword(owner);
    }

    private static ServerPlayer player(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }

    private static int result(CommandContext<CommandSourceStack> c, boolean success, String message) {
        if (success) c.getSource().sendSuccess(() -> Component.literal(message), false);
        else c.getSource().sendFailure(Component.literal("Unavailable in the current training state"));
        return success ? 1 : 0;
    }

    private CombatLabCommands() {}
}
