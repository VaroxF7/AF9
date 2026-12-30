package com.ashfall.lod.client;

/**
 * Per-frame telemetry for F3 debug overlay &amp; performance diagnostics.
 */
public record LodRenderStats(
        String activeBackend,
        boolean wave32Forced,
        int loadedSections,
        int activeMeshlets,
        int totalQuads,
        long arenaUsedBytes,
        long arenaCapacityBytes,
        double gpuFrameMs,
        String syncMode
) {
    public String formatF3Line() {
        double usedMb = arenaUsedBytes / (1024.0 * 1024.0);
        double capMb = arenaCapacityBytes / (1024.0 * 1024.0);
        return String.format(
                "Ashfall LOD [%s%s | %s]: %d secs, %d meshlets (%d quads), VRAM %.1f/%.1f MB, %.2f ms",
                activeBackend,
                wave32Forced ? " Wave32" : "",
                syncMode,
                loadedSections,
                activeMeshlets,
                totalQuads,
                usedMb,
                capMb,
                gpuFrameMs
        );
    }
}
