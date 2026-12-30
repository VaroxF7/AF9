package com.dtteam.dynamictrees.command.subcommand;

import com.dtteam.dynamictrees.command.CommandConstants;
import com.dtteam.dynamictrees.utility.CoordUtils;
import com.mojang.brigadier.builder.ArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

import java.util.Collections;

public final class SetCoordXorCommand extends SubCommand {

    @Override
    protected String getName() {
        return CommandConstants.SET_COORD_XOR;
    }

    @Override
    protected PermissionCheck getPermissionLevel() {
        return new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER);
    }

    private static final String XOR = "xor";

    @Override
    public ArgumentBuilder<CommandSourceStack, ?> registerArgument() {
        return intArgument(XOR).suggests(((context, builder) -> SuggestionContext.suggest(Collections.singletonList("0"), builder)))
                .executes(context -> executesSuccess(() -> this.setXor(context.getSource(), intArgument(context, XOR))));
    }

    private void setXor(final CommandSourceStack source, final int xor) {
        CoordUtils.coordXor = xor;
        sendSuccessAndLog(source, Component.translatable("commands.dynamictrees.success.set_xor", aqua(xor)));
    }

}
