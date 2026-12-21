package me.cortex.voxy.seedgen.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.platform.Services;
import me.cortex.voxy.seedgen.terrain.TerrainSettings;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** SeedGen settings of the Noviux port (config/noviux-seedgen.json). Server sharing and real-chunk options are not part of the port. */
public final class VoxySeedGenConfig {
    public static final int MIN_RADIUS = 16;
    public static final int MAX_RADIUS = 1874999;
    public static final int MAX_DISTANT_REACH = 1874999;
    public static final int MIN_DISTANT_REACH = 2048;
    public static final int MAX_RADIUS_NEAR = 4096;
    public static final int DEFAULT_RADIUS = 256;
    public boolean structures = true;
    public boolean trees = true;
    public boolean waterFeatures = true;
    public boolean foliage = true;
    public boolean detailByDistance = true;
    public boolean continuous = false;
    /**
     * far tiles (levels 1 to 4) are built from every level-0 column and mipped with Voxy's own mipper, like real chunks, instead of one sampled column per voxel.
     * Slower per far tile, exact at every level. Changing it redoes the fills already saved.
     */
    public boolean exactMip = true;
    /** Full-detail tiles take their terrain heights from the GPU when it passed the bit-exact self-test (the numbers are the same, only faster); false keeps everything on the CPU. */
    public boolean gpuFill = true;
    /**
     * singleplayer fills build the tiles near the player from real chunks and the far ones from the seed. The seed has no real feature passes, so its trees and
     * ground plants are a statistical guess (right density per biome, not the real positions). Janne wants far trees: on by default, and configs written before
     * version 2 are switched on once (the false in them was only the old default, see {@link #load()}). Changing it redoes the far tiles.
     */
    public boolean hybridFarTrees = true;
    /**
     * Full-detail tiles run the real generator's surface decoration (plants, shrubs, trees, snow layers, ice, ...) over their ground in memory instead of SeedGen's
     * statistical trees and plants: block for block what the real chunks have, at the cost of about the real decoration time per chunk. On by default
     * (Janne: accuracy before speed); configs written before version 3 are switched on once, the false in them was only the old default. Changing it redoes the fills already saved.
     */
    public boolean exactDecoration = true;
    /**
     * start the fill by itself when a world with a known seed is joined (a server that shares its seed, or a typed one). Without a running fill
     * nothing refines the LOD detail Voxy asks for and nothing fills new ground, which left holes and coarse LODs
     */
    public boolean autoFill = true;
    public boolean debug = false;
    /** start anyway in a pack whose world generation is changed in code (TerraBlender, Tectonic, ...): the result will not match the real terrain */
    public boolean allowAlteredWorldgen = false;
    public int renderDistance = 0;
    public int distantReach = 1874999;
    public boolean extendedDistance = false;
    public int coarseLevels = 11;
    public int fillRadius = 256;
    public int threads = defaultThreads();
    /** a server or host sends its world generation settings (seed) to joining players, so their SeedGen works (see SeedNet) */
    public boolean shareSeedWithPlayers = true;
    /** 0 in files written before the version was stored (Gson keeps this initializer for a missing field), see {@link #load()}; save() writes the current one */
    public int configVersion = 0;
    private static final int CONFIG_VERSION = 3;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile VoxySeedGenConfig instance;

    public int reach() { return this.extendedDistance ? this.distantReach : 0; }
    public int maxFillRadius() { return this.extendedDistance ? MAX_RADIUS : MAX_RADIUS_NEAR; }

    private static Path file() { return Services.platform().configDir().resolve("noviux-seedgen.json"); }

    public static VoxySeedGenConfig get() {
        VoxySeedGenConfig local = instance;
        if (local == null) {
            synchronized (VoxySeedGenConfig.class) {
                local = instance;
                if (local == null) {
                    local = load();
                    instance = local;
                }
            }
        }
        return local;
    }

    public static int defaultThreads() {
        // a quarter of the cores: the fill competes with the chunks the player is waiting for (and with every lock the world generators share)
        return Math.max(1, Runtime.getRuntime().availableProcessors() / 4);
    }

    /** The default before version 1 (about half the cores). Every save wrote it into the file, so a file holding exactly this was never chosen by the player. */
    private static int oldDefaultThreads() {
        int half = Runtime.getRuntime().availableProcessors() / 2;
        return Math.max(1, half - Math.max(1, half / 6));
    }

    public static int maxThreads() { return Math.max(1, Runtime.getRuntime().availableProcessors()); }

    public TerrainSettings terrainSettings() { return new TerrainSettings(this.structures, this.trees, this.waterFeatures, this.foliage); }

    private static VoxySeedGenConfig load() {
        if (!Files.exists(file())) {
            var fresh = new VoxySeedGenConfig();
            fresh.save();
            return fresh;
        }
        try (Reader reader = Files.newBufferedReader(file(), StandardCharsets.UTF_8)) {
            var loaded = GSON.fromJson(reader, VoxySeedGenConfig.class);
            if (loaded == null) return new VoxySeedGenConfig();
            loaded.fillRadius = Mth.clamp(loaded.fillRadius, MIN_RADIUS, loaded.maxFillRadius());
            loaded.distantReach = Mth.clamp(loaded.distantReach, MIN_DISTANT_REACH, MAX_DISTANT_REACH);
            final int from = loaded.configVersion; // save() stamps the current version, so read it once
            if (from < 1) {
                // the old default thread count kept running in every existing config (the new, lower default never reached them)
                if (loaded.threads == oldDefaultThreads()) loaded.threads = defaultThreads();
                loaded.threads = Mth.clamp(loaded.threads, 1, maxThreads());
                loaded.save();
            }
            if (from < 2) {
                // far trees were off by default for one release, which every saved config kept; drawing them is what the player wants
                loaded.hybridFarTrees = true;
                loaded.save();
            }
            if (from < 3) {
                // exact decoration was off for the release that introduced it, which every saved config kept
                loaded.exactDecoration = true;
                loaded.save();
            }
            loaded.threads = Mth.clamp(loaded.threads, 1, maxThreads());
            return loaded;
        } catch (RuntimeException | IOException e) {
            VoxySeedGen.LOGGER.warn("Could not read {}, falling back to defaults", file(), e);
            return new VoxySeedGenConfig();
        }
    }

    public void save() {
        this.configVersion = CONFIG_VERSION;
        try {
            Files.createDirectories(file().getParent());
            try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
                GSON.toJson(this, writer);
            }
        } catch (RuntimeException | IOException e) {
            VoxySeedGen.LOGGER.warn("Could not write {}", file(), e);
        }
    }
}
