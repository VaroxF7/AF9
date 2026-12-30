package com.ashfall.lod.client.sodium;

import com.ashfall.lod.api.LodConfig;
import com.ashfall.lod.neoforge.AshfallLodMod;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.caffeinemc.mods.sodium.api.config.structure.OptionPageBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Registers the <b>Ashfall LOD</b> section inside Sodium 0.9.4+'s Video Settings screen
 * with two dedicated pages:
 * <ul>
 *     <li><b>LODs</b> — render distance, seam fade, Vulkan backend tier, clouds, meshing &amp; storage</li>
 *     <li><b>SeedGen</b> — analytical distant terrain feeder (Ashfall Terrain), worker threads &amp; MP sync</li>
 * </ul>
 *
 * <p>Loaded lazily by Sodium via {@code [modproperties.ashfall_lod] "sodium:config_api_user"}.
 */
public final class AshfallLodSodiumConfig implements ConfigEntryPoint {

    private static final Identifier ICON = Identifier.fromNamespaceAndPath("ashfall_lod", "textures/gui/config-icon-mono.png");
    private static final int ASHFALL_EMBER_RGB = 0xE86F2C;

    public enum BackendChoice {
        AUTO("auto", "Auto"),
        MESH_SHADER("mesh_shader", "Mesh Shader"),
        VISIBILITY_BUFFER("visibility_buffer", "Visibility Buffer"),
        INDIRECT_MULTI_DRAW("indirect_multi_draw", "Indirect Multi-Draw");

        private final String configKey;
        private final String label;

        BackendChoice(String configKey, String label) {
            this.configKey = configKey;
            this.label = label;
        }

        public String configKey() {
            return configKey;
        }

        public Component label() {
            return Component.literal(label);
        }

        public static BackendChoice fromKey(String key) {
            if (key == null) return AUTO;
            for (BackendChoice c : values()) {
                if (c.configKey.equalsIgnoreCase(key.trim())) {
                    return c;
                }
            }
            return AUTO;
        }
    }

    public enum MeshletDensity {
        STANDARD_32(32, "32 Quads (Default)"),
        FINE_16(16, "16 Quads (Fine)");

        private final int maxQuads;
        private final String label;

        MeshletDensity(int maxQuads, String label) {
            this.maxQuads = maxQuads;
            this.label = label;
        }

        public int maxQuads() {
            return maxQuads;
        }

        public Component label() {
            return Component.literal(label);
        }

        public static MeshletDensity fromQuads(int quads) {
            return quads == 16 ? FINE_16 : STANDARD_32;
        }
    }

    public enum SeedGenDetailLevel {
        L0_FULL(0, "L0 (1x1 Full)"),
        L1_HALF(1, "L1 (2x2)"),
        L2_QUARTER(2, "L2 (4x4)"),
        L3_EIGHTH(3, "L3 (8x8)"),
        L4_SIXTEENTH(4, "L4 (16x16)");

        private final int level;
        private final String label;

        SeedGenDetailLevel(int level, String label) {
            this.level = level;
            this.label = label;
        }

        public int level() {
            return level;
        }

        public Component label() {
            return Component.literal(label);
        }

        public static SeedGenDetailLevel fromLevel(int level) {
            for (SeedGenDetailLevel d : values()) {
                if (d.level == level) return d;
            }
            return L0_FULL;
        }
    }

    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        LodConfig cfg = AshfallLodMod.config();
        StorageEventHandler saveHandler = cfg::save;

        builder.registerOwnModOptions()
                .setName("Ashfall LOD")
                .setVersion("0.1.0")
                .setIcon(ICON)
                .setColorTheme(builder.createColorTheme().setBaseThemeRGB(ASHFALL_EMBER_RGB))
                .addPage(createLodPage(builder, cfg, saveHandler))
                .addPage(createSeedGenPage(builder, cfg, saveHandler));
    }

    private static OptionPageBuilder createLodPage(ConfigBuilder builder, LodConfig cfg, StorageEventHandler saveHandler) {
        int maxThreads = Math.max(2, Math.min(32, Runtime.getRuntime().availableProcessors()));

        return builder.createOptionPage()
                .setName(Component.literal("LODs"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Rendering"))
                        .addOption(builder.createBooleanOption(id("lod.enabled"))
                                .setName(Component.literal("Enable Vulkan LODs"))
                                .setTooltip(Component.literal("Master toggle for the Ashfall Vulkan-native distant terrain renderer."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.HIGH)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setLodEnabled, cfg::isLodEnabled))
                        .addOption(builder.createIntegerOption(id("lod.render_distance"))
                                .setName(Component.literal("LOD Render Distance"))
                                .setTooltip(Component.literal("Maximum distant terrain draw radius in chunks (16 to 2048)."))
                                .setRange(16, 2048, 16)
                                .setDefaultValue(512)
                                .setValueFormatter(v -> Component.literal(v + " Chunks"))
                                .setImpact(OptionImpact.HIGH)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setLodRenderDistanceChunks, cfg::getLodRenderDistanceChunks))
                        .addOption(builder.createIntegerOption(id("lod.seam_fade"))
                                .setName(Component.literal("Seam Fade Distance"))
                                .setTooltip(Component.literal("Number of border chunks used to smoothly blend vanilla terrain into distant LODs."))
                                .setRange(1, 16, 1)
                                .setDefaultValue(4)
                                .setValueFormatter(v -> Component.literal(v + " Chunks"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setSeamFadeChunks, cfg::getSeamFadeChunks))
                        .addOption(builder.createEnumOption(id("lod.backend"), BackendChoice.class)
                                .setName(Component.literal("Vulkan Backend"))
                                .setTooltip(Component.literal("Selects the Vulkan LOD rendering pipeline. Auto picks Mesh Shader on RTX/RDNA2+ GPUs, falling back to Visibility Buffer or Indirect Multi-Draw."))
                                .setElementNameProvider(BackendChoice::label)
                                .setDefaultValue(BackendChoice.AUTO)
                                .setImpact(OptionImpact.MEDIUM)
                                .setStorageHandler(saveHandler)
                                .setBinding(v -> cfg.setBackendPreference(v.configKey()),
                                        () -> BackendChoice.fromKey(cfg.getBackendPreference()))))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Visual Quality"))
                        .addOption(builder.createBooleanOption(id("lod.clouds"))
                                .setName(Component.literal("Distant LOD Clouds"))
                                .setTooltip(Component.literal("Renders GPU compute clouds extending across the full LOD horizon."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableLodClouds, cfg::isEnableLodClouds))
                        .addOption(builder.createBooleanOption(id("lod.leaf_hole_fill"))
                                .setName(Component.literal("Leaf Hole Filling"))
                                .setTooltip(Component.literal("Fills transparent gaps in distant tree canopies to prevent shimmering and thin silhouettes."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableLeafHoleFill, cfg::isEnableLeafHoleFill))
                        .addOption(builder.createBooleanOption(id("lod.fluid_side_faces"))
                                .setName(Component.literal("Preserve Fluid Side Faces"))
                                .setTooltip(Component.literal("Keeps vertical side faces on waterfalls, streams, and stepped rivers in distant LOD meshes."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableFluidSideFacePreservation, cfg::isEnableFluidSideFacePreservation))
                        .addOption(builder.createEnumOption(id("lod.meshlet_density"), MeshletDensity.class)
                                .setName(Component.literal("Meshlet Density"))
                                .setTooltip(Component.literal("Maximum quads packed per Vulkan meshlet (32 default, 16 finer culling granularity)."))
                                .setElementNameProvider(MeshletDensity::label)
                                .setDefaultValue(MeshletDensity.STANDARD_32)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(v -> cfg.setMeshletMaxQuads(v.maxQuads()),
                                        () -> MeshletDensity.fromQuads(cfg.getMeshletMaxQuads())))
                        .addOption(builder.createBooleanOption(id("lod.rdna4_wave32"))
                                .setName(Component.literal("Force Wave32 on RDNA 4"))
                                .setTooltip(Component.literal("Forces Wave32 subgroup execution on AMD RDNA 4 GPUs (RX 9070 XT) for optimal mesh shader occupancy."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setForceWave32OnRdna4, cfg::isForceWave32OnRdna4)))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Performance & Storage"))
                        .addOption(builder.createIntegerOption(id("lod.mesher_threads"))
                                .setName(Component.literal("Mesher Threads"))
                                .setTooltip(Component.literal("Background worker threads dedicated to parallel greedy LOD meshing."))
                                .setRange(1, maxThreads, 1)
                                .setDefaultValue(Math.max(2, maxThreads / 2))
                                .setValueFormatter(v -> Component.literal(v + (v == 1 ? " Thread" : " Threads")))
                                .setImpact(OptionImpact.MEDIUM)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setMesherThreads, cfg::getMesherThreads))
                        .addOption(builder.createIntegerOption(id("lod.rocksdb_buffer"))
                                .setName(Component.literal("RocksDB Write Buffer"))
                                .setTooltip(Component.literal("Memory buffer size used by the persistent ZSTD-compressed RocksDB LOD section cache."))
                                .setRange(4, 256, 4)
                                .setDefaultValue(32)
                                .setValueFormatter(v -> Component.literal(v + " MiB"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setStorageWriteBufferMb, cfg::getStorageWriteBufferMb)));
    }

    private static OptionPageBuilder createSeedGenPage(ConfigBuilder builder, LodConfig cfg, StorageEventHandler saveHandler) {
        int maxThreads = Math.max(2, Math.min(32, Runtime.getRuntime().availableProcessors()));

        return builder.createOptionPage()
                .setName(Component.literal("SeedGen"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Analytical Distant Terrain"))
                        .addOption(builder.createBooleanOption(id("seedgen.enabled"))
                                .setName(Component.literal("Enable Analytical SeedGen"))
                                .setTooltip(Component.literal("Synthesizes unexplored distant terrain directly from Ashfall Terrain's lock-free analytical sampler without running full chunk generation."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.HIGH)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableAnalyticalFeeder, cfg::isEnableAnalyticalFeeder))
                        .addOption(builder.createIntegerOption(id("seedgen.radius"))
                                .setName(Component.literal("SeedGen Radius"))
                                .setTooltip(Component.literal("How far around the player SeedGen pre-generates analytical distant LOD sections."))
                                .setRange(32, 2048, 32)
                                .setDefaultValue(512)
                                .setValueFormatter(v -> Component.literal(v + " Chunks"))
                                .setImpact(OptionImpact.HIGH)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setSeedGenRadiusChunks, cfg::getSeedGenRadiusChunks))
                        .addOption(builder.createIntegerOption(id("seedgen.threads"))
                                .setName(Component.literal("SeedGen Worker Threads"))
                                .setTooltip(Component.literal("Number of background threads sampling Ashfall Terrain columns for distant LOD generation."))
                                .setRange(1, maxThreads, 1)
                                .setDefaultValue(Math.max(1, maxThreads / 4))
                                .setValueFormatter(v -> Component.literal(v + (v == 1 ? " Thread" : " Threads")))
                                .setImpact(OptionImpact.MEDIUM)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setTerrainFeederThreads, cfg::getTerrainFeederThreads))
                        .addOption(builder.createBooleanOption(id("seedgen.hydrology"))
                                .setName(Component.literal("SeedGen Rivers & Cascades"))
                                .setTooltip(Component.literal("Includes analytical watershed rivers, lakes, and downhill cascades when synthesizing unexplored distant LODs."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableSeedGenHydrology, cfg::isEnableSeedGenHydrology))
                        .addOption(builder.createEnumOption(id("seedgen.max_detail"), SeedGenDetailLevel.class)
                                .setName(Component.literal("SeedGen Base Detail"))
                                .setTooltip(Component.literal("Finest octree LOD level generated by SeedGen. Higher levels (L1-L4) generate faster at coarser distant resolution."))
                                .setElementNameProvider(SeedGenDetailLevel::label)
                                .setDefaultValue(SeedGenDetailLevel.L0_FULL)
                                .setImpact(OptionImpact.MEDIUM)
                                .setStorageHandler(saveHandler)
                                .setBinding(v -> cfg.setSeedGenMaxDetailLevel(v.level()),
                                        () -> SeedGenDetailLevel.fromLevel(cfg.getSeedGenMaxDetailLevel()))))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Multiplayer Sync"))
                        .addOption(builder.createBooleanOption(id("seedgen.server_daemon"))
                                .setName(Component.literal("Enable Server LOD Daemon"))
                                .setTooltip(Component.literal("Allows integrated and dedicated servers to stream delta-compressed LOD sections to clients."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableServerLodDaemon, cfg::isEnableServerLodDaemon))
                        .addOption(builder.createIntegerOption(id("seedgen.max_kbps"))
                                .setName(Component.literal("Sync Bandwidth Cap"))
                                .setTooltip(Component.literal("Maximum LOD sync throughput streamed per player on multiplayer servers."))
                                .setRange(64, 4096, 64)
                                .setDefaultValue(512)
                                .setValueFormatter(v -> Component.literal(v + " KB/s"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setMaxKbpsPerPlayer, cfg::getMaxKbpsPerPlayer))
                        .addOption(builder.createIntegerOption(id("seedgen.handshake_timeout"))
                                .setName(Component.literal("Vanilla Fallback Timeout"))
                                .setTooltip(Component.literal("Time to wait for a server LOD handshake before automatically switching to local client-only LOD caching."))
                                .setRange(1000, 15000, 500)
                                .setDefaultValue(4000)
                                .setValueFormatter(v -> Component.literal(v + " ms"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setVanillaFallbackHandshakeTimeoutMs, cfg::getVanillaFallbackHandshakeTimeoutMs)));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("ashfall_lod", path);
    }
}
