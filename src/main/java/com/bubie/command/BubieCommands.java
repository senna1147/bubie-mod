package com.bubie.command;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /bubie demo}: says what the demo does to the world around you; {@code /bubie demo confirm} builds it
 * ({@link DemoScene}). Needs cheats (permission level 2), like other world-changing commands.
 */
public final class BubieCommands {
    private BubieCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("bubie")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("demo")
                        .executes(context -> {
                            context.getSource().sendSuccess(() -> Component.translatable("bubie.demo.confirm", DemoScene.RADIUS * 2 + 1), false);
                            return 1;
                        })
                        .then(Commands.literal("confirm")
                                .executes(context -> {
                                    ServerPlayer player = context.getSource().getPlayerOrException();
                                    Component result = DemoScene.build(player);
                                    context.getSource().sendSuccess(() -> result, false);
                                    return 1;
                                }))));
    }
}
