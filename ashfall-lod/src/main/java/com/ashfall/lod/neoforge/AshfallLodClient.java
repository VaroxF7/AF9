package com.ashfall.lod.neoforge;

import com.ashfall.lod.sync.ClientSyncController;
import com.ashfall.lod.vk.Blaze3DVulkanBridge;
import com.ashfall.lod.vk.TimelineStagingRing;
import com.ashfall.lod.vk.VmaQuadArena;
import com.ashfall.lod.vk.VulkanLodEngine;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Strictly client-only entrypoint ({@code Dist.CLIENT}) initializing {@link VulkanLodEngine}
 * and {@link ClientSyncController} once RenderPearl's {@link Blaze3DVulkanBridge} is active.
 *
 * <p>Never loaded on a dedicated server JVM!
 */
@Mod(value = AshfallLodMod.MOD_ID, dist = Dist.CLIENT)
public final class AshfallLodClient {

    private static final Logger LOGGER = LoggerFactory.getLogger("ashfall_lod/client");

    private static final ClientSyncController syncController = new ClientSyncController(AshfallLodMod.config());
    private static volatile VulkanLodEngine vulkanEngine;
    private static final AtomicLong gpuTimelineFallback = new AtomicLong(0L);

    public AshfallLodClient(IEventBus modEventBus) {
        AshfallLodMod.installClientPacketHook(AshfallLodClient::onClientPacket);
        NeoForge.EVENT_BUS.addListener(AshfallLodClient::onClientTick);
    }

    public static ClientSyncController syncController() {
        return syncController;
    }

    public static VulkanLodEngine vulkanEngine() {
        return vulkanEngine;
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        syncController.tickHandshakeTimeout();
        ensureVulkanEngineInitialized();
    }

    private static void ensureVulkanEngineInitialized() {
        if (vulkanEngine != null) {
            return;
        }
        Blaze3DVulkanBridge bridge = Blaze3DVulkanBridge.get();
        if (bridge == null) {
            return;
        }
        try {
            // Allocate 64 MiB default quad arena (32,768 blocks of 256 quads = 8.38M packed quads)
            VmaQuadArena arena = new VmaQuadArena(32_768);
            TimelineStagingRing staging = new TimelineStagingRing(
                    16 * 1024 * 1024, 64, 0L, gpuTimelineFallback::get);
            vulkanEngine = new VulkanLodEngine(AshfallLodMod.config(), bridge, arena, staging);
            LOGGER.info("Ashfall Vulkan LOD Engine active: tier={} wave32={} device={}",
                    vulkanEngine.activeTier(),
                    vulkanEngine.activeBackend().isWave32Forced(),
                    bridge.capabilities().deviceName());
        } catch (IOException e) {
            LOGGER.error("Failed to initialize Ashfall Vulkan LOD Engine", e);
        }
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
