package com.ashfall.lod.neoforge;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.seedgen.SeedSelfCheck;
import com.ashfall.lod.sync.LodSyncProtocol;
import com.ashfall.lod.sync.ServerLodDaemon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Common &amp; dedicated-server entrypoint for {@code ashfall_lod} on Minecraft 26.4.1 NeoForge.
 *
 * <p>Strictly dedicated-server safe: contains ZERO references to client or Vulkan classes.
 * Client/Vulkan initialization lives exclusively in {@link AshfallLodClient} ({@code Dist.CLIENT}).
 */
@Mod(AshfallLodMod.MOD_ID)
public final class AshfallLodMod {

    public static final String MOD_ID = "ashfall_lod";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final LodConfig CONFIG = LodConfig.defaults();
    private static volatile ServerLodDaemon serverDaemon;
    private static final CopyOnWriteArrayList<ServerPlayer> activePlayers = new CopyOnWriteArrayList<>();

    public AshfallLodMod(IEventBus modEventBus) {
        CONFIG.loadFrom(FMLPaths.CONFIGDIR.get().resolve("ashfall_lod.json"));
        modEventBus.addListener(this::onRegisterPayloads);

        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);
    }

    public static LodConfig config() {
        return CONFIG;
    }

    public static ServerLodDaemon serverDaemon() {
        return serverDaemon;
    }

    private void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1").optional();

        registrar.playToClient(
                AshfallLodPayloads.HandshakePayload.TYPE,
                AshfallLodPayloads.HandshakePayload.STREAM_CODEC,
                AshfallLodMod::handleClientPayloadDispatch
        );
        registrar.playToServer(
                AshfallLodPayloads.SyncRequestPayload.TYPE,
                AshfallLodPayloads.SyncRequestPayload.STREAM_CODEC,
                AshfallLodMod::handleServerSyncRequest
        );
        registrar.playToClient(
                AshfallLodPayloads.SectionDeltaPayload.TYPE,
                AshfallLodPayloads.SectionDeltaPayload.STREAM_CODEC,
                AshfallLodMod::handleClientPayloadDispatch
        );
        registrar.playToClient(
                AshfallLodPayloads.BlockEditDeltaPayload.TYPE,
                AshfallLodPayloads.BlockEditDeltaPayload.STREAM_CODEC,
                AshfallLodMod::handleClientPayloadDispatch
        );
    }

    private void onServerStarted(ServerStartedEvent event) {
        SeedSelfCheck.runIfAsked(event.getServer());
        if (!CONFIG.isEnableServerLodDaemon()) {
            return;
        }
        Path worldDir = event.getServer().getWorldPath(LevelResource.ROOT);
        serverDaemon = new ServerLodDaemon(worldDir, CONFIG);
        LOGGER.info("Ashfall LOD server daemon initialized at {} (maxKbpsPerPlayer={})",
                worldDir, CONFIG.getMaxKbpsPerPlayer());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        activePlayers.clear();
        ServerLodDaemon daemon = serverDaemon;
        serverDaemon = null;
        if (daemon != null) {
            daemon.close();
            LOGGER.info("Ashfall LOD server daemon closed cleanly");
        }
    }

    private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && serverDaemon != null) {
            activePlayers.addIfAbsent(player);
            PacketDistributor.sendToPlayer(player, AshfallLodPayloads.HandshakePayload.from(serverDaemon.createHandshake()));
        }
    }

    private void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            activePlayers.remove(player);
            ServerLodDaemon daemon = serverDaemon;
            if (daemon != null) {
                daemon.onPlayerDisconnect(player.getStringUUID());
            }
        }
    }

    private void onServerTick(ServerTickEvent.Post event) {
        ServerLodDaemon daemon = serverDaemon;
        if (daemon == null || activePlayers.isEmpty()) {
            return;
        }
        for (ServerPlayer player : activePlayers) {
            try {
                List<LodSyncProtocol.ServerSectionDelta> batch =
                        daemon.drainThrottledDeltas(player.getStringUUID(), 4);
                for (LodSyncProtocol.ServerSectionDelta delta : batch) {
                    PacketDistributor.sendToPlayer(player, AshfallLodPayloads.SectionDeltaPayload.from(delta));
                }
            } catch (IOException e) {
                LOGGER.warn("Failed draining LOD deltas for {}", player.getScoreboardName(), e);
            }
        }
    }

    private static void handleServerSyncRequest(AshfallLodPayloads.SyncRequestPayload payload, IPayloadContext ctx) {
        ServerLodDaemon daemon = serverDaemon;
        if (daemon == null || !(ctx.player() instanceof ServerPlayer player)) {
            return;
        }
        ctx.enqueueWork(() -> {
            try {
                daemon.handleSyncRequest(player.getStringUUID(), payload.decode());
            } catch (IOException e) {
                LOGGER.warn("Error handling LOD sync request from {}", player.getScoreboardName(), e);
            }
        });
    }

    private static void handleClientPayloadDispatch(
            net.minecraft.network.protocol.common.custom.CustomPacketPayload payload,
            IPayloadContext ctx
    ) {
        ClientPacketHook hook = clientPacketHook;
        if (hook != null) {
            ctx.enqueueWork(() -> hook.accept(payload));
        }
    }

    private static volatile ClientPacketHook clientPacketHook;

    public static void installClientPacketHook(ClientPacketHook hook) {
        clientPacketHook = hook;
    }

    @FunctionalInterface
    public interface ClientPacketHook {
        void accept(net.minecraft.network.protocol.common.custom.CustomPacketPayload payload);
    }
}
