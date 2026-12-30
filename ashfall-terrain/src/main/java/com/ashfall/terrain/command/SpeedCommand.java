package com.ashfall.terrain.command;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/**
 * Registers Novigen's /speed <0-10> flight speed multiplier command.
 */
public final class SpeedCommand {

    private SpeedCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("speed")
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                .then(Commands.argument("multiplier", FloatArgument.floatArg(0.0f, 10.0f))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            float mult = FloatArgument.getFloat(ctx, "multiplier");
                            float flySpeed = 0.05f * mult;
                            player.getAbilities().setFlyingSpeed(flySpeed);
                            player.onUpdateAbilities();
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("Flight speed set to " + mult + "x"),
                                    false);
                            return 1;
                        })));
    }
}
