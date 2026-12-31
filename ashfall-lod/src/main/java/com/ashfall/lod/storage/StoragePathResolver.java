package com.ashfall.lod.storage;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Resolves per-dimension RocksDB storage paths for both Singleplayer world directories and
 * Multiplayer server-hashed local caches.
 */
public final class StoragePathResolver {

    private static final String SP_SUBDIR = "ashfall_lod";
    private static final String CLIENT_SUBDIR = "ashfall_lod_client";
    private static final String MP_CACHE_SUBDIR = "ashfall_lod_cache";

    private StoragePathResolver() {}

    /**
     * Resolves a Singleplayer or dedicated-server per-dimension LOD database directory:
     * {@code <worldSaveDir>/ashfall_lod/<sanitized_dim_id>}.
     */
    public static Path resolveWorldDimensionDir(Path worldSaveDir, String dimensionId) {
        return worldSaveDir.resolve(SP_SUBDIR).resolve(sanitizeDimensionId(dimensionId));
    }

    /**
     * Resolves the directory of the client's own LOD database for a singleplayer world:
     * {@code <worldSaveDir>/ashfall_lod_client/<sanitized_dim_id>}. The integrated server may have its own database open
     * in the same save, and one directory can only be opened once.
     */
    public static Path resolveClientWorldDir(Path worldSaveDir, String dimensionId) {
        return worldSaveDir.resolve(CLIENT_SUBDIR).resolve(sanitizeDimensionId(dimensionId));
    }

    /**
     * Resolves a Multiplayer client-side cached LOD database directory keyed by a SHA-256
     * hash of the normalized server address/identity:
     * {@code <gameDir>/ashfall_lod_cache/<serverHash16>/<sanitized_dim_id>}.
     */
    public static Path resolveMultiplayerCacheDir(Path gameDir, String serverAddress, String dimensionId) {
        return resolveServerDir(gameDir, serverAddress).resolve(sanitizeDimensionId(dimensionId));
    }

    /** The folder that holds everything stored about one server. */
    public static Path resolveServerDir(Path gameDir, String serverAddress) {
        return gameDir.resolve(MP_CACHE_SUBDIR).resolve(hashServerAddress(serverAddress));
    }

    public static String hashServerAddress(String serverAddress) {
        String normalized = serverAddress == null ? "unknown" : serverAddress.trim().toLowerCase();
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 12); // 24 hex chars (96-bit collision-free key)
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String sanitizeDimensionId(String dimensionId) {
        if (dimensionId == null || dimensionId.isBlank()) {
            return "minecraft__overworld";
        }
        return dimensionId.trim()
                .toLowerCase()
                .replace(":", "__")
                .replaceAll("[^a-z0-9._-]", "_");
    }
}
