package com.intelligentevolution.resonance;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class ResonanceCommands {
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("resonance")
                .executes(c -> run(c.getSource().getPlayerOrException(), ResonanceService::help))
                .then(Commands.literal("wielder").executes(c ->
                        run(c.getSource().getPlayerOrException(), p -> ResonanceService.setWielder(p, true))))
                .then(Commands.literal("leave").executes(c ->
                        run(c.getSource().getPlayerOrException(), ResonanceService::leave)))
                .then(Commands.literal("invite").then(Commands.argument("sword", EntityArgument.player())
                        .executes(c -> ResonanceService.invite(c.getSource().getPlayerOrException(),
                                EntityArgument.getPlayer(c, "sword")) ? 1 : 0)))
                .then(Commands.literal("accept").then(Commands.argument("wielder", EntityArgument.player())
                        .executes(c -> ResonanceService.accept(c.getSource().getPlayerOrException(),
                                EntityArgument.getPlayer(c, "wielder")) ? 1 : 0)))
                .then(Commands.literal("share").then(Commands.argument("slot", IntegerArgumentType.integer(1, 3))
                        .executes(c -> ResonanceService.share(c.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(c, "slot") - 1) ? 1 : 0)))
                .then(Commands.literal("unbond").executes(c ->
                        run(c.getSource().getPlayerOrException(), ResonanceService::unbond))));
    }

    private static int run(ServerPlayer player, java.util.function.Consumer<ServerPlayer> action) {
        action.accept(player);
        return 1;
    }

    private ResonanceCommands() {}
}
