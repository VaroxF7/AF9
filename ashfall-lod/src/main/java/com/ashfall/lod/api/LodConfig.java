package com.ashfall.lod.api;

/**
 * Runtime configuration for the Ashfall Vulkan-Native LOD Engine ({@code ashfall_lod}).
 * Dedicated-server safe: contains zero client or Vulkan class references.
 */
public final class LodConfig {

    public static final String BACKEND_SYSTEM_PROPERTY = "ashfall.lod.backend";

    private int lodRenderDistanceChunks = 512;
    private int seamFadeChunks = 4;
    private String backendPreference = System.getProperty(BACKEND_SYSTEM_PROPERTY, "auto");
    private int maxKbpsPerPlayer = 512;
    private int mesherThreads = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
    private int terrainFeederThreads = Math.max(1, Runtime.getRuntime().availableProcessors() / 4);
    private int meshletMaxQuads = 32;
    private boolean enableLodClouds = true;
    private boolean enableAnalyticalFeeder = true;
    private boolean enableFluidSideFacePreservation = true;
    private boolean enableLeafHoleFill = true;
    private boolean enableServerLodDaemon = true;
    private boolean forceWave32OnRdna4 = true;
    private int vanillaFallbackHandshakeTimeoutMs = 4000;
    private int storageWriteBufferMb = 32;

    public static LodConfig defaults() {
        return new LodConfig();
    }

    public int getLodRenderDistanceChunks() {
        return lodRenderDistanceChunks;
    }

    public LodConfig setLodRenderDistanceChunks(int chunks) {
        this.lodRenderDistanceChunks = Math.clamp(chunks, 16, 2048);
        return this;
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
}
