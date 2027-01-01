package com.ashfall.lod.neoforge;

import com.ashfall.lod.render.LodClient;
import com.ashfall.lod.seedgen.SeedGenClient;
import com.ashfall.lod.seedgen.SeedLodTarget;
import com.ashfall.lod.sync.ClientSyncController;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * Client-only entrypoint: starts the {@link LodClient} that collects and draws the distant terrain, and the
 * {@link ClientSyncController} for servers that run the mod too.
 *
 * <p>Never loaded on a dedicated server JVM!
 */
@Mod(value = AshfallLodMod.MOD_ID, dist = Dist.CLIENT)
public final class AshfallLodClient {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/client");

    private static final ClientSyncController syncController = new ClientSyncController(AshfallLodMod.config());

    public AshfallLodClient(IEventBus modEventBus) {
        AshfallLodMod.installClientPacketHook(AshfallLodClient::onClientPacket);
        NeoForge.EVENT_BUS.addListener(AshfallLodClient::onClientTick);
        LodClient.init(modEventBus, AshfallLodMod.config());
        SeedGenClient.install(AshfallLodMod.config(), SeedLodTarget::of);
    }

    public static ClientSyncController syncController() {
        return syncController;
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        syncController.tickHandshakeTimeout();
    }

    private static void onClientPacket(CustomPacketPayload payload) {
        try {
            if (payload instanceof AshfallLodPayloads.HandshakePayload hs) {
                syncController.onServerHandshake(hs.decode());
            } else if (payload instanceof AshfallLodPayloads.SectionDeltaPayload sd) {
                syncController.applyServerSectionDelta(sd.decode());
            } else if (payload instanceof AshfallLodPayloads.BlockEditDeltaPayload bd) {
                syncController.applyServerBlockEditDelta(bd.decode());
            }
        } catch (IOException e) {
            LOGGER.warn("Failed applying incoming Ashfall LOD payload {}", payload.type().id(), e);
        }
    }
}
