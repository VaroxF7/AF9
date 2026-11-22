package me.cortex.voxy.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Server side of Noviux's multiplayer LODs (config/noviux-server.json, read on the dedicated server or the hosting player's game). The limits
 * keep the server alive: what it sends to each player, what it accepts from them, and how much of each tick recording may take.
 */
public final class LodServerConfig {
    /** record LODs of the chunks the server loads and share them with players that have Noviux */
    public boolean enabled = true;
    /** LODs sent to one player, kilobytes per second (compressed) */
    public int sendKBpsPerPlayer = 512;
    /** LODs accepted from one player, kilobytes per second (compressed); 0 turns uploads off */
    public int uploadKBpsPerPlayer = 128;
    /** LODs accepted from all players together, kilobytes per second */
    public int uploadKBpsTotal = 512;
    /** farthest LOD (in chunks from the player) the server sends or accepts */
    public int maxRadiusChunks = 1024;
    /** milliseconds of each server tick that recording chunks may take on the main thread (the LODs are built off it) */
    public int recordBudgetMsPerTick = 2;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile LodServerConfig instance;

    public static LodServerConfig get() {
        LodServerConfig local = instance;
        if (local == null) {
            synchronized (LodServerConfig.class) {
                local = instance;
                if (local == null) instance = local = load();
            }
        }
        return local;
    }

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("noviux-server.json");
    }

    private static LodServerConfig load() {
        LodServerConfig config = null;
        if (Files.exists(file())) {
            try (Reader reader = Files.newBufferedReader(file(), StandardCharsets.UTF_8)) {
                config = GSON.fromJson(reader, LodServerConfig.class);
            } catch (Exception e) {
                LogManager.getLogger("Noviux LOD server").warn("Could not read {}, using defaults", file(), e);
            }
        }
        if (config == null) config = new LodServerConfig();
        config.sendKBpsPerPlayer = Math.max(16, config.sendKBpsPerPlayer);
        config.uploadKBpsPerPlayer = Math.max(0, config.uploadKBpsPerPlayer);
        config.uploadKBpsTotal = Math.max(0, config.uploadKBpsTotal);
        config.maxRadiusChunks = Math.max(32, Math.min(8192, config.maxRadiusChunks));
        config.recordBudgetMsPerTick = Math.max(1, Math.min(20, config.recordBudgetMsPerTick));
        try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
            GSON.toJson(config, writer);
        } catch (Exception e) {
            LogManager.getLogger("Noviux LOD server").warn("Could not write {}", file(), e);
        }
        return config;
    }
}
