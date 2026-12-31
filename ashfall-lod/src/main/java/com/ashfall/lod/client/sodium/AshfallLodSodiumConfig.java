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
 *     <li><b>LODs</b> — render distance, quality, worker threads &amp; storage</li>
 *     <li><b>SeedGen</b> — analytical distant terrain feeder (Ashfall Terrain), worker threads &amp; MP sync</li>
 * </ul>
 *
 * <p>Loaded lazily by Sodium via {@code [modproperties.ashfall_lod] "sodium:config_api_user"}.
 */
public final class AshfallLodSodiumConfig implements ConfigEntryPoint {

    private static final Identifier ICON = Identifier.fromNamespaceAndPath("ashfall_lod", "textures/gui/config-icon-mono.png");
    private static final int ASHFALL_EMBER_RGB = 0xE86F2C;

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
                                .setName(Component.literal("Enable LODs"))
                                .setTooltip(Component.literal("Draws terrain you have already seen far beyond the render distance."))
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
                                .setBinding(cfg::setLodRenderDistanceChunks, cfg::getLodRenderDistanceChunks)))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Visual Quality"))
                        .addOption(builder.createIntegerOption(id("lod.quality"))
                                .setName(Component.literal("LOD Quality"))
                                .setTooltip(Component.literal("How fine distant terrain is. Higher values keep small blocks visible farther away and cost more."))
                                .setRange(0, 100, 1)
                                .setDefaultValue(63)
                                .setValueFormatter(v -> Component.literal(v + "%"))
                                .setImpact(OptionImpact.HIGH)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setLodQuality, cfg::getLodQuality))
                        .addOption(builder.createBooleanOption(id("lod.leaf_hole_fill"))
                                .setName(Component.literal("Leaf Hole Filling"))
                                .setTooltip(Component.literal("Fills transparent gaps in distant tree canopies to prevent shimmering and thin silhouettes."))
                                .setDefaultValue(true)
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(saveHandler)
                                .setBinding(cfg::setEnableLeafHoleFill, cfg::isEnableLeafHoleFill)))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.literal("Performance & Storage"))
                        .addOption(builder.createIntegerOption(id("lod.mesher_threads"))
                                .setName(Component.literal("LOD Threads"))
                                .setTooltip(Component.literal("Background threads that turn chunks into LODs. Takes effect after a restart."))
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
