package com.intelligentevolution.command;

import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * {@code /ie ...} developer commands (permission level 2). More subcommands are added per phase; see the plan §6.
 */
public final class IECommands {
    public static final int PERMISSION = 2;

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("ie")
                .requires(s -> s.hasPermission(PERMISSION))
                .then(forTargets("reincarnate", SwordFormService::reincarnate,
                        "is now a sword", "is already a sword"))
                .then(forTargets("revert", SwordFormService::revert,
                        "returned to human form", "is not a sword"))
                .then(Commands.literal("data")
                        .then(Commands.literal("dump")
                                .executes(c -> dump(c, c.getSource().getPlayerOrException()))
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(c -> dump(c, EntityArgument.getPlayer(c, "target")))))
                        .then(forTargets("reset", p -> { SwordFormService.reset(p); return true; },
                                "had all sword data reset", "")))
                .then(SwordDevCommands.skill())
                .then(SwordDevCommands.evolution())
                .then(SwordDevCommands.resource())
                .then(SwordDevCommands.cooldown())
                .then(SwordDevCommands.debug())
                .then(SwordDevCommands.vfx())
                .then(SwordDevCommands.impact())
                .then(SwordDevCommands.camera())
                .then(SwordDevCommands.crystal())
                .then(SwordDevCommands.anim())
                .then(SwordDevCommands.net()));
    }

    /** Builds {@code /ie <name> [targets]} that applies {@code action} to each target (default: the caller). */
    private static LiteralArgumentBuilder<CommandSourceStack> forTargets(String name, Predicate<ServerPlayer> action,
                                                                        String okText, String skipText) {
        return Commands.literal(name)
                .executes(c -> apply(c, List.of(c.getSource().getPlayerOrException()), action, okText, skipText))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(c -> apply(c, EntityArgument.getPlayers(c, "targets"), action, okText, skipText)));
    }

    private static int apply(CommandContext<CommandSourceStack> c, Collection<ServerPlayer> targets,
                             Predicate<ServerPlayer> action, String okText, String skipText) {
        int changed = 0;
        for (ServerPlayer target : targets) {
            String name = target.getGameProfile().getName();
            if (action.test(target)) {
                changed++;
                c.getSource().sendSuccess(() -> Component.literal(name + " " + okText), true);
            } else if (!skipText.isEmpty()) {
                c.getSource().sendFailure(Component.literal(name + " " + skipText));
            }
        }
        return changed;
    }

    private static int dump(CommandContext<CommandSourceStack> c, ServerPlayer target) throws CommandSyntaxException {
        String form = SwordFormService.form(target).toString();
        String data = SwordData.CODEC.encodeStart(JsonOps.INSTANCE, SwordFormService.data(target))
                .mapOrElse(Object::toString, err -> "<encode error: " + err.message() + ">");
        c.getSource().sendSuccess(() -> Component.literal(target.getGameProfile().getName() + " " + form + "\n" + data), false);
        return 1;
    }

    private IECommands() {}
}
