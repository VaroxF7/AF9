package com.ashfall.seasons;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.ashfall.seasons.api.ISeasonApi;
import com.ashfall.seasons.api.SeasonApiRegistry;
import com.ashfall.seasons.api.SeasonState;
import com.ashfall.seasons.climate.AshfallSeasonService;
import com.ashfall.seasons.command.SeasonCommand;
import com.ashfall.seasons.config.SeasonsConfig;
import com.ashfall.seasons.network.SeasonSyncPayload;

/**
 * Main entry point for Ashfall Seasons — a standalone, highly compatible data-driven seasons addon
 * for Minecraft 26.4.1 NeoForge with zero hard dependency on {@code ashfall_terrain}.
 */
@Mod(ISeasonApi.MOD_ID)
public class AshfallSeasonsMod {

    private int tickCounter = 0;

    public AshfallSeasonsMod(IEventBus modBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.LOCAL, SeasonsConfig.SPEC, "ashfall_seasons-common.toml");
        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);
        modBus.addListener(this::onRegisterPayloads);

        SeasonApiRegistry.register(AshfallSeasonService.INSTANCE);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onLevelTick);
        NeoForge.EVENT_BUS.addListener(this::onPlayerJoin);
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SeasonsConfig.SPEC) {
            SeasonsConfig.loadFromSpec();
        }
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SeasonsConfig.SPEC) {
            SeasonsConfig.loadFromSpec();
        }
    }

    private void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(
                SeasonSyncPayload.TYPE,
                SeasonSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> AshfallSeasonService.INSTANCE.updateCurrentState(payload.toState()))
        );
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        SeasonCommand.register(event.getDispatcher());
    }

    private void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerLevel overworld = player.level().getServer() != null ? player.level().getServer().overworld() : null;
            long dayTime = overworld != null ? overworld.getOverworldClockTime() : 0L;
            SeasonState state = AshfallSeasonService.INSTANCE.computeState(dayTime);
            AshfallSeasonService.INSTANCE.updateCurrentState(state);
            PacketDistributor.sendToPlayer(player, SeasonSyncPayload.fromState(state));
        }
    }

    private void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (level != level.getServer().overworld()) return;
        if (++tickCounter < 100) return;
        tickCounter = 0;

        SeasonState prev = AshfallSeasonService.INSTANCE.getCurrentState();
        SeasonState next = AshfallSeasonService.INSTANCE.computeState(level.getOverworldClockTime());
        AshfallSeasonService.INSTANCE.updateCurrentState(next);
        if (prev.subSeason() != next.subSeason() || prev.dayOfSubSeason() != next.dayOfSubSeason()) {
            PacketDistributor.sendToAllPlayers(SeasonSyncPayload.fromState(next));
        }
    }
}
