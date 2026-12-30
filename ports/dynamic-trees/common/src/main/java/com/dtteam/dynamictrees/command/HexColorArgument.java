package com.dtteam.dynamictrees.command;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;

import java.awt.*;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;

public final class HexColorArgument implements SerializableArgument.ContextFree<Integer> {

    public static final HexColorArgument INSTANCE = new HexColorArgument();
    public static final SerializableArgument.Type<HexColorArgument> TYPE = SerializableArgument.singletonType(INSTANCE);

    public static final DynamicCommandExceptionType COLOR_INVALID = new DynamicCommandExceptionType(colourString -> Component.translatable("argument.color.invalid", colourString));

    public static ArgumentType<Integer> hex() {
        return INSTANCE.toBrigadier();
    }

    public static int getHexCode(final CommandContext<?> context, final String name) {
        return context.getArgument(name, Integer.class);
    }

    @Override
    public SerializableArgument.Type<HexColorArgument> type() {
        return TYPE;
    }

    @Override
    public Integer parse(StringReader reader) throws CommandSyntaxException {
        final String in = reader.readString();
        final int colour;

        try {
            colour = Color.decode((in.startsWith("#") ? "" : "#") + in).getRGB();
        } catch (NumberFormatException e) {
            throw COLOR_INVALID.create(in);
        }

        return colour;
    }

    @Override
    public CompletableFuture<Suggestions> listSuggestions(CommandContext<? extends SuggestionContext> context, SuggestionsBuilder builder) {
        return SuggestionContext.suggest(Collections.singletonList("00FFFF"), builder);
    }

}
