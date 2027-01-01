package com.ashfall.quests.command;

import com.ashfall.quests.neoforge.AshfallQuestsServerRuntime;
import com.ashfall.quests.network.OpenBookPayload;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collection;
import java.util.UUID;

/**
 * {@code /ashfall_quests}, and the same commands as {@code /ftbquests} because rewards of imported quest books call
 * them by that name.
 */
public final class QuestCommands {

    private QuestCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(tree("ashfall_quests"));
        if (dispatcher.getRoot().getChild("ftbquests") == null) {
            dispatcher.register(tree("ftbquests"));
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tree(String name) {
        return Commands.literal(name)
                .then(admin("reload").executes(QuestCommands::reload))
                .then(admin("change_progress")
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(change("reset", false))
                                .then(change("complete", true))))
                .then(admin("block_rewards")
                        .then(Commands.argument("blocked", BoolArgumentType.bool())
                                .executes(ctx -> blockRewards(ctx, ctx.getSource().getPlayerOrException()))
                                .then(Commands.argument("player", EntityArgument.player())
                                        .executes(ctx -> blockRewards(ctx, EntityArgument.getPlayer(ctx, "player"))))))
                .then(Commands.literal("open_book")
                        .executes(ctx -> open(ctx, ""))
                        .then(Commands.argument("quest_object", StringArgumentType.greedyString())
                                .executes(ctx -> open(ctx, StringArgumentType.getString(ctx, "quest_object")))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name) {
        return Commands.literal(name).requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String name, boolean complete) {
        // Greedy, because ids can be "*" or start with '#'.
        return Commands.literal(name).then(Commands.argument("quest_object", StringArgumentType.greedyString())
                .executes(ctx -> changeProgress(ctx, complete)));
    }

    private static int changeProgress(CommandContext<CommandSourceStack> ctx, boolean complete)
            throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(ctx, "players");
        String target = StringArgumentType.getString(ctx, "quest_object").trim();
        int found = 0;
        for (ServerPlayer player : players) {
            found = AshfallQuestsServerRuntime.engine().changeProgress(player.getUUID(), target, complete);
        }
        if (found == 0) {
            ctx.getSource().sendFailure(Component.translatable("commands.ashfall_quests.no_object", target));
            return 0;
        }
        ctx.getSource().sendSuccess(
                () -> Component.translatable("commands.ashfall_quests.progress_changed", players.size()), false);
        return players.size();
    }

    private static int blockRewards(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
        boolean blocked = BoolArgumentType.getBool(ctx, "blocked");
        UUID id = player.getUUID();
        AshfallQuestsServerRuntime.engine().setRewardsBlocked(id, blocked);
        ctx.getSource().sendSuccess(() -> Component.translatable(
                blocked ? "commands.ashfall_quests.rewards_blocked" : "commands.ashfall_quests.rewards_unblocked",
                player.getDisplayName()), false);
        return 1;
    }

    private static int open(CommandContext<CommandSourceStack> ctx, String id) throws CommandSyntaxException {
        PacketDistributor.sendToPlayer(ctx.getSource().getPlayerOrException(), new OpenBookPayload(id.trim()));
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> ctx) {
        AshfallQuestsServerRuntime.LoadResult result = AshfallQuestsServerRuntime.reloadBook();
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.ashfall_quests.reloaded",
                result.book().chapters().size(), result.book().questsById().size(),
                result.book().settings().description()), true);
        result.problems().stream().limit(5)
                .forEach(problem -> ctx.getSource().sendFailure(Component.literal(problem)));
        if (result.problems().size() > 5) {
            ctx.getSource().sendFailure(
                    Component.translatable("commands.ashfall_quests.more_problems", result.problems().size() - 5));
        }
        return 1;
    }
}
