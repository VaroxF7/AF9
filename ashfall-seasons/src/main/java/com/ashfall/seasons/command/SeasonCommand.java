package com.ashfall.seasons.command;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.api.SubSeason;
import com.ashfall.seasons.calendar.SeasonCalendar;
import com.ashfall.seasons.climate.AshfallSeasonService;
import com.ashfall.seasons.config.SeasonsConfig;

/**
 * Registers {@code /season get|set|advance|info} commands for server administrators and players.
 */
public final class SeasonCommand {

    private SeasonCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("season")
                .then(Commands.literal("get")
                        .executes(ctx -> {
                            ServerLevel level = ctx.getSource().getLevel();
                            SeasonState state = AshfallSeasonService.INSTANCE.computeState(level.getOverworldClockTime());
                            ctx.getSource().sendSuccess(() -> Component.literal(formatState(state)), false);
                            return 1;
                        }))
                .then(Commands.literal("info")
                        .executes(ctx -> {
                            ServerLevel level = ctx.getSource().getLevel();
                            SeasonState state = AshfallSeasonService.INSTANCE.computeState(level.getOverworldClockTime());
                            int profiles = AshfallSeasonService.INSTANCE.profileManager().allProfiles().size();
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    formatState(state)
                                            + String.format(" | Thermal phase: %.2f | Loaded climate profiles: %d",
                                            state.thermalPhase(), profiles)), false);
                            return 1;
                        }))
                .then(Commands.literal("set")
                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                        .then(Commands.argument("subseason", StringArgument.word())
                                .executes(ctx -> {
                                    String raw = StringArgument.getString(ctx, "subseason");
                                    SubSeason target = SubSeason.byId(raw);
                                    ServerLevel level = ctx.getSource().getLevel();
                                    long offset = SeasonCalendar.computeOffsetForSubSeason(
                                            level.getOverworldClockTime(),
                                            SeasonsConfig.daysPerSubSeason,
                                            SubSeason.byId(SeasonsConfig.startSubSeason),
                                            target);
                                    AshfallSeasonService.INSTANCE.setDayOffset(offset);
                                    SeasonState next = AshfallSeasonService.INSTANCE.computeState(level.getOverworldClockTime());
                                    AshfallSeasonService.INSTANCE.updateCurrentState(next);
                                    ctx.getSource().sendSuccess(() -> Component.literal("Season set to " + formatState(next)), true);
                                    return 1;
                                })))
                .then(Commands.literal("advance")
                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                        .then(Commands.argument("days", IntegerArgument.integer(1, 3650))
                                .executes(ctx -> {
                                    int days = IntegerArgument.getInteger(ctx, "days");
                                    AshfallSeasonService.INSTANCE.addDays(days);
                                    ServerLevel level = ctx.getSource().getLevel();
                                    SeasonState next = AshfallSeasonService.INSTANCE.computeState(level.getOverworldClockTime());
                                    AshfallSeasonService.INSTANCE.updateCurrentState(next);
                                    ctx.getSource().sendSuccess(() -> Component.literal("Advanced " + days + " days -> " + formatState(next)), true);
                                    return 1;
                                }))));
    }

    private static String formatState(SeasonState s) {
        return String.format("%s (%s) — Day %d/%d (Year %.0f%%)",
                s.subSeason().id(), s.season().id(), s.dayOfSubSeason(), s.daysPerSubSeason(), s.yearProgress() * 100.0f);
    }
}
