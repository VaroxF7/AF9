package com.ashfall.lod.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runtime configuration for the Ashfall Vulkan-Native LOD Engine ({@code ashfall_lod})
 * and its analytical distant-terrain SeedGen feeder.
 * Dedicated-server safe: contains zero client, Vulkan, or third-party library references.
 */
public final class LodConfig {

    public static final String BACKEND_SYSTEM_PROPERTY = "ashfall.lod.backend";

    private static final System.Logger LOGGER = System.getLogger("ashfall_lod/config");
    private static final Pattern JSON_KV = Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(\"([^\"]*)\"|true|false|-?\\d+)");

    private boolean lodEnabled = true;
    private int lodRenderDistanceChunks = 512;
    private int lodQuality = 63;
    private int seamFadeChunks = 4;
    private String backendPreference = System.getProperty(BACKEND_SYSTEM_PROPERTY, "auto");
    private int maxKbpsPerPlayer = 512;
    private int mesherThreads = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
    private int terrainFeederThreads = Math.max(1, Runtime.getRuntime().availableProcessors() / 4);
    private int meshletMaxQuads = 32;
    private boolean enableLodClouds = true;
    private boolean enableAnalyticalFeeder = true;
    private int seedGenRadiusChunks = 512;
    private boolean enableSeedGenHydrology = true;
    private int seedGenMaxDetailLevel = 0;
    private boolean enableFluidSideFacePreservation = true;
    private boolean enableLeafHoleFill = true;
    private boolean enableServerLodDaemon = true;
    private boolean forceWave32OnRdna4 = true;
    private int vanillaFallbackHandshakeTimeoutMs = 4000;
    private int storageWriteBufferMb = 32;

    private transient volatile Path configPath;

    public static LodConfig defaults() {
        return new LodConfig();
    }

    public boolean isLodEnabled() {
        return lodEnabled;
    }

    public LodConfig setLodEnabled(boolean lodEnabled) {
        this.lodEnabled = lodEnabled;
        return this;
    }

    public int getLodRenderDistanceChunks() {
        return lodRenderDistanceChunks;
    }

    public LodConfig setLodRenderDistanceChunks(int chunks) {
        this.lodRenderDistanceChunks = Math.clamp(chunks, 16, 2048);
        return this;
    }

    /**
     * Quality of the distant terrain in percent, from coarse and fast to fine.
     */
    public int getLodQuality() {
        return lodQuality;
    }

    public LodConfig setLodQuality(int percent) {
        this.lodQuality = Math.clamp(percent, 0, 100);
        return this;
    }

    /**
     * @return how many screen pixels a section of 32 voxels may cover before the next finer detail level is used:
     *         256 at 0 %, 64 at the default of 63 %, 28 at 100 %
     */
    public double getLodSectionPixels() {
        return 256 * Math.pow(28.0 / 256.0, lodQuality / 100.0);
    }

    public int getSeamFadeChunks() {
        return seamFadeChunks;
    }

    public LodConfig setSeamFadeChunks(int seamFadeChunks) {
        this.seamFadeChunks = Math.clamp(seamFadeChunks, 1, 16);
        return this;
    }

    public String getBackendPreference() {
        return backendPreference;
    }

    public LodConfig setBackendPreference(String backendPreference) {
        this.backendPreference = backendPreference == null ? "auto" : backendPreference.trim().toLowerCase();
        return this;
    }

    public int getMaxKbpsPerPlayer() {
        return maxKbpsPerPlayer;
    }

    public LodConfig setMaxKbpsPerPlayer(int maxKbpsPerPlayer) {
        this.maxKbpsPerPlayer = Math.clamp(maxKbpsPerPlayer, 16, 100_000);
        return this;
    }

    public int getMesherThreads() {
        return mesherThreads;
    }

    public LodConfig setMesherThreads(int mesherThreads) {
        this.mesherThreads = Math.clamp(mesherThreads, 1, 64);
        return this;
    }

    public int getTerrainFeederThreads() {
        return terrainFeederThreads;
    }

    public LodConfig setTerrainFeederThreads(int terrainFeederThreads) {
        this.terrainFeederThreads = Math.clamp(terrainFeederThreads, 1, 32);
        return this;
    }

    public int getMeshletMaxQuads() {
        return meshletMaxQuads;
    }

    public LodConfig setMeshletMaxQuads(int meshletMaxQuads) {
        if (meshletMaxQuads != 16 && meshletMaxQuads != 32) {
            throw new IllegalArgumentException("meshletMaxQuads must be 16 or 32, got " + meshletMaxQuads);
        }
        this.meshletMaxQuads = meshletMaxQuads;
        return this;
    }

    public boolean isEnableLodClouds() {
        return enableLodClouds;
    }

    public LodConfig setEnableLodClouds(boolean enableLodClouds) {
        this.enableLodClouds = enableLodClouds;
        return this;
    }

    public boolean isEnableAnalyticalFeeder() {
        return enableAnalyticalFeeder;
    }

    public LodConfig setEnableAnalyticalFeeder(boolean enableAnalyticalFeeder) {
        this.enableAnalyticalFeeder = enableAnalyticalFeeder;
        return this;
    }

    public int getSeedGenRadiusChunks() {
        return seedGenRadiusChunks;
    }

    public LodConfig setSeedGenRadiusChunks(int seedGenRadiusChunks) {
        this.seedGenRadiusChunks = Math.clamp(seedGenRadiusChunks, 32, 2048);
        return this;
    }

    public boolean isEnableSeedGenHydrology() {
        return enableSeedGenHydrology;
    }

    public LodConfig setEnableSeedGenHydrology(boolean enableSeedGenHydrology) {
        this.enableSeedGenHydrology = enableSeedGenHydrology;
        return this;
    }

    public int getSeedGenMaxDetailLevel() {
        return seedGenMaxDetailLevel;
    }

    public LodConfig setSeedGenMaxDetailLevel(int level) {
        this.seedGenMaxDetailLevel = Math.clamp(level, 0, 4);
        return this;
    }

    public boolean isEnableFluidSideFacePreservation() {
        return enableFluidSideFacePreservation;
    }

    public LodConfig setEnableFluidSideFacePreservation(boolean enable) {
        this.enableFluidSideFacePreservation = enable;
        return this;
    }

    public boolean isEnableLeafHoleFill() {
        return enableLeafHoleFill;
    }

    public LodConfig setEnableLeafHoleFill(boolean enableLeafHoleFill) {
        this.enableLeafHoleFill = enableLeafHoleFill;
        return this;
    }

    public boolean isEnableServerLodDaemon() {
        return enableServerLodDaemon;
    }

    public LodConfig setEnableServerLodDaemon(boolean enableServerLodDaemon) {
        this.enableServerLodDaemon = enableServerLodDaemon;
        return this;
    }

    public boolean isForceWave32OnRdna4() {
        return forceWave32OnRdna4;
    }

    public LodConfig setForceWave32OnRdna4(boolean forceWave32OnRdna4) {
        this.forceWave32OnRdna4 = forceWave32OnRdna4;
        return this;
    }

    public int getVanillaFallbackHandshakeTimeoutMs() {
        return vanillaFallbackHandshakeTimeoutMs;
    }

    public LodConfig setVanillaFallbackHandshakeTimeoutMs(int timeoutMs) {
        this.vanillaFallbackHandshakeTimeoutMs = Math.clamp(timeoutMs, 500, 30_000);
        return this;
    }

    public int getStorageWriteBufferMb() {
        return storageWriteBufferMb;
    }

    public LodConfig setStorageWriteBufferMb(int storageWriteBufferMb) {
        this.storageWriteBufferMb = Math.clamp(storageWriteBufferMb, 4, 512);
        return this;
    }

    /**
     * Loads persisted JSON settings from {@code path} if present, or writes defaults if missing.
     */
    public synchronized void loadFrom(Path path) {
        this.configPath = path;
        if (path == null) {
            return;
        }
        if (!Files.exists(path)) {
            save();
            return;
        }
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            Map<String, String> values = new HashMap<>();
            Matcher m = JSON_KV.matcher(raw);
            while (m.find()) {
                String key = m.group(1);
                String val = m.group(3) != null ? m.group(3) : m.group(2);
                values.put(key, val);
            }
            applyMap(values);
        } catch (Exception e) {
            LOGGER.log(System.Logger.Level.WARNING, "Failed to read Ashfall LOD config at " + path + ", using defaults", e);
        }
    }

    /**
     * Saves the current configuration to the bound JSON path (if {@link #loadFrom(Path)} was called).
     */
    public synchronized void save() {
        Path path = this.configPath;
        if (path == null) {
            return;
        }
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String json = "{\n"
                    + "  \"lodEnabled\": " + lodEnabled + ",\n"
                    + "  \"lodRenderDistanceChunks\": " + lodRenderDistanceChunks + ",\n"
                    + "  \"lodQuality\": " + lodQuality + ",\n"
                    + "  \"seamFadeChunks\": " + seamFadeChunks + ",\n"
                    + "  \"backendPreference\": \"" + backendPreference.replace("\"", "") + "\",\n"
                    + "  \"maxKbpsPerPlayer\": " + maxKbpsPerPlayer + ",\n"
                    + "  \"mesherThreads\": " + mesherThreads + ",\n"
                    + "  \"terrainFeederThreads\": " + terrainFeederThreads + ",\n"
                    + "  \"meshletMaxQuads\": " + meshletMaxQuads + ",\n"
                    + "  \"enableLodClouds\": " + enableLodClouds + ",\n"
                    + "  \"enableAnalyticalFeeder\": " + enableAnalyticalFeeder + ",\n"
                    + "  \"seedGenRadiusChunks\": " + seedGenRadiusChunks + ",\n"
                    + "  \"enableSeedGenHydrology\": " + enableSeedGenHydrology + ",\n"
                    + "  \"seedGenMaxDetailLevel\": " + seedGenMaxDetailLevel + ",\n"
                    + "  \"enableFluidSideFacePreservation\": " + enableFluidSideFacePreservation + ",\n"
                    + "  \"enableLeafHoleFill\": " + enableLeafHoleFill + ",\n"
                    + "  \"enableServerLodDaemon\": " + enableServerLodDaemon + ",\n"
                    + "  \"forceWave32OnRdna4\": " + forceWave32OnRdna4 + ",\n"
                    + "  \"vanillaFallbackHandshakeTimeoutMs\": " + vanillaFallbackHandshakeTimeoutMs + ",\n"
                    + "  \"storageWriteBufferMb\": " + storageWriteBufferMb + "\n"
                    + "}\n";
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.log(System.Logger.Level.WARNING, "Failed to save Ashfall LOD config to " + path, e);
        }
    }

    private void applyMap(Map<String, String> v) {
        if (v.containsKey("lodEnabled")) setLodEnabled(Boolean.parseBoolean(v.get("lodEnabled")));
        if (v.containsKey("lodRenderDistanceChunks")) setLodRenderDistanceChunks(Integer.parseInt(v.get("lodRenderDistanceChunks")));
        if (v.containsKey("lodQuality")) setLodQuality(Integer.parseInt(v.get("lodQuality")));
        if (v.containsKey("seamFadeChunks")) setSeamFadeChunks(Integer.parseInt(v.get("seamFadeChunks")));
        if (v.containsKey("backendPreference")) setBackendPreference(v.get("backendPreference"));
        if (v.containsKey("maxKbpsPerPlayer")) setMaxKbpsPerPlayer(Integer.parseInt(v.get("maxKbpsPerPlayer")));
        if (v.containsKey("mesherThreads")) setMesherThreads(Integer.parseInt(v.get("mesherThreads")));
        if (v.containsKey("terrainFeederThreads")) setTerrainFeederThreads(Integer.parseInt(v.get("terrainFeederThreads")));
        if (v.containsKey("meshletMaxQuads")) {
            int q = Integer.parseInt(v.get("meshletMaxQuads"));
            if (q == 16 || q == 32) setMeshletMaxQuads(q);
        }
        if (v.containsKey("enableLodClouds")) setEnableLodClouds(Boolean.parseBoolean(v.get("enableLodClouds")));
        if (v.containsKey("enableAnalyticalFeeder")) setEnableAnalyticalFeeder(Boolean.parseBoolean(v.get("enableAnalyticalFeeder")));
        if (v.containsKey("seedGenRadiusChunks")) setSeedGenRadiusChunks(Integer.parseInt(v.get("seedGenRadiusChunks")));
        if (v.containsKey("enableSeedGenHydrology")) setEnableSeedGenHydrology(Boolean.parseBoolean(v.get("enableSeedGenHydrology")));
        if (v.containsKey("seedGenMaxDetailLevel")) setSeedGenMaxDetailLevel(Integer.parseInt(v.get("seedGenMaxDetailLevel")));
        if (v.containsKey("enableFluidSideFacePreservation")) setEnableFluidSideFacePreservation(Boolean.parseBoolean(v.get("enableFluidSideFacePreservation")));
        if (v.containsKey("enableLeafHoleFill")) setEnableLeafHoleFill(Boolean.parseBoolean(v.get("enableLeafHoleFill")));
        if (v.containsKey("enableServerLodDaemon")) setEnableServerLodDaemon(Boolean.parseBoolean(v.get("enableServerLodDaemon")));
        if (v.containsKey("forceWave32OnRdna4")) setForceWave32OnRdna4(Boolean.parseBoolean(v.get("forceWave32OnRdna4")));
        if (v.containsKey("vanillaFallbackHandshakeTimeoutMs")) setVanillaFallbackHandshakeTimeoutMs(Integer.parseInt(v.get("vanillaFallbackHandshakeTimeoutMs")));
        if (v.containsKey("storageWriteBufferMb")) setStorageWriteBufferMb(Integer.parseInt(v.get("storageWriteBufferMb")));
    }
}
