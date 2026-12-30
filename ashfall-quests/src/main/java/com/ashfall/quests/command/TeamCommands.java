package com.ashfall.quests.command;

import com.ashfall.quests.neoforge.AshfallQuestsServerRuntime;
import com.ashfall.quests.team.QuestTeam;
import com.ashfall.quests.team.TeamColor;
import com.ashfall.quests.team.TeamRegistry;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;

/**
 * Brigadier command tree implementing {@code /team create|invite|accept|leave|kick|list|color}
 * and {@code /ashfall_quests reload}.
 */
public final class TeamCommands {

    private static final SuggestionProvider<CommandSourceStack> COLOR_SUGGESTIONS = (ctx, builder) -> {
        String rem = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (TeamColor c : TeamColor.values()) {
            if (c.id().startsWith(rem)) {
                builder.suggest(c.id());
            }
        }
        return builder.buildFuture();
    };

    private TeamCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("team")
                .then(Commands.literal("create")
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String name = StringArgumentType.getString(ctx, "name");
                                    TeamRegistry reg = AshfallQuestsServerRuntime.teams();
                                    var res = reg.createParty(player.getUUID(), player.getGameProfile().name(), name);
                                    return reply(ctx.getSource(), res.success(), res.message());
                                })))
                .then(Commands.literal("invite")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer actor = ctx.getSource().getPlayerOrException();
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                                    TeamRegistry reg = AshfallQuestsServerRuntime.teams();
                                    var res = reg.invite(actor.getUUID(), target.getUUID());
                                    if (res.success() && res.value() != null) {
                                        target.sendSystemMessage(Component.literal(
                                                "[Ashfall Quests] " + actor.getGameProfile().name()
                                                        + " invited you to team '" + res.value().name()
                                                        + "'. Run /team accept " + res.value().name()));
                                    }
                                    return reply(ctx.getSource(), res.success(), res.message());
                                })))
                .then(Commands.literal("accept")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            var res = AshfallQuestsServerRuntime.teams()
                                    .acceptInvite(player.getUUID(), player.getGameProfile().name(), null);
                            return reply(ctx.getSource(), res.success(), res.message());
                        })
                        .then(Commands.argument("team", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String teamName = StringArgumentType.getString(ctx, "team");
                                    var res = AshfallQuestsServerRuntime.teams()
                                            .acceptInvite(player.getUUID(), player.getGameProfile().name(), teamName);
                                    return reply(ctx.getSource(), res.success(), res.message());
                                })))
                .then(Commands.literal("leave")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            var res = AshfallQuestsServerRuntime.teams()
                                    .leave(player.getUUID(), player.getGameProfile().name());
                            return reply(ctx.getSource(), res.success(), res.message());
                        }))
                .then(Commands.literal("kick")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> {
                                    ServerPlayer actor = ctx.getSource().getPlayerOrException();
                                    ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
                                    var res = AshfallQuestsServerRuntime.teams()
                                            .kick(actor.getUUID(), target.getUUID(), target.getGameProfile().name());
                                    if (res.success()) {
                                        target.sendSystemMessage(Component.literal(
                                                "[Ashfall Quests] You were removed from your team."));
                                    }
                                    return reply(ctx.getSource(), res.success(), res.message());
                                })))
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            List<QuestTeam> teams = AshfallQuestsServerRuntime.teams().listAllTeams();
                            if (teams.isEmpty()) {
                                ctx.getSource().sendSuccess(() -> Component.literal("[Ashfall Quests] No teams registered."), false);
                                return 1;
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal("[Ashfall Quests] Teams (" + teams.size() + "):"), false);
                            for (QuestTeam t : teams) {
                                String kind = t.isParty() ? "Party" : "Solo";
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        " - " + t.name() + " [" + kind + ", color=" + t.color().id()
                                                + ", members=" + t.members().size() + "]"), false);
                            }
                            return teams.size();
                        }))
                .then(Commands.literal("color")
                        .then(Commands.argument("color", StringArgumentType.word())
                                .suggests(COLOR_SUGGESTIONS)
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    String raw = StringArgumentType.getString(ctx, "color");
                                    TeamColor color = TeamColor.byId(raw).orElse(null);
                                    if (color == null) {
                                        ctx.getSource().sendFailure(Component.literal("Unknown color '" + raw + "'."));
                                        return 0;
                                    }
                                    var res = AshfallQuestsServerRuntime.teams().setColor(player.getUUID(), color);
                                    return reply(ctx.getSource(), res.success(), res.message());
                                })))
        );

        dispatcher.register(Commands.literal("ashfall_quests")
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            int chapters = AshfallQuestsServerRuntime.reloadBookFromConfig();
                            ctx.getSource().sendSuccess(
                                    () -> Component.literal("[Ashfall Quests] Reloaded " + chapters + " chapters from config/ashfall_quests/."),
                                    true
                            );
                            return 1;
                        }))
        );
    }

    private static int reply(CommandSourceStack src, boolean ok, String msg) {
        if (ok) {
            src.sendSuccess(() -> Component.literal("[Ashfall Quests] " + msg), false);
            return 1;
        }
        src.sendFailure(Component.literal("[Ashfall Quests] " + msg));
        return 0;
    }
}
