package me.cortex.voxy.seedgen.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.platform.Services;
import me.cortex.voxy.common.util.HardwareProfile;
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
    public static final int MAX_RADIUS = 4096;
    public static final int DEFAULT_RADIUS = 256;
    public boolean structures = true;
    public boolean trees = true;
    public boolean waterFeatures = true;
    public boolean foliage = true;
    public boolean detailByDistance = true;
    /** the filled circle moves with the player */
    public boolean continuous = true;
    /** Full-detail tiles take their terrain heights from the GPU when it passed the bit-exact self-test (the numbers are the same, only faster); false keeps everything on the CPU. */
    public boolean gpuFill = true;
    /** a pregenerate stores every chunk block for block; otherwise only with the detail it is seen with from where the player stands, and the rest when they come closer */
    public boolean pregenFullDetail = false;
    /** what a fill does while the game is busy with chunks of its own */
    public GiveWay giveWay = GiveWay.BALANCED;
    /** megabytes of finished chunks kept for their neighbours, 0: as much as fits the memory the game was given */
    public int memoryMb = 0;
    /**
     * start the fill by itself when a world with a known seed is joined (a server that shares its seed, or a typed one). Without a running fill
     * nothing refines the LOD detail Voxy asks for and nothing fills new ground, which left holes and coarse LODs
     */
    public boolean autoFill = true;
    public boolean debug = false;
    /** start anyway in a pack whose world generation is changed in code (TerraBlender, Tectonic, ...): the result will not match the real terrain */
    public boolean allowAlteredWorldgen = false;
    public int fillRadius = 256;
    /** threads that build LODs, 0: as many as fit the processor (see {@link #workers()}) */
    public int threads = 0;
    /** the circle a pregenerate started from the settings builds, in chunks from its middle */
    public int pregenRadius = 256;
    /** a server or host sends its world generation settings (seed) to joining players, so their SeedGen works (see SeedNet) */
    public boolean shareSeedWithPlayers = true;
    /** 0 in files written before the version was stored (Gson keeps this initializer for a missing field), see {@link #load()}; save() writes the current one */
    public int configVersion = 0;
    private static final int CONFIG_VERSION = 4;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile VoxySeedGenConfig instance;

    public enum GiveWay {
        /** the fill never waits: fastest, real chunks and the game's own speed suffer */
        NEVER(0),
        BALANCED(500),
        /** real chunks always come first */
        ALWAYS(5000);

        /** the longest a tile waits for the game, in milliseconds */
        public final int millis;

        GiveWay(int millis) {
            this.millis = millis;
        }
    }

    /** all settings a running fill was started with, to see whether it has to start over */
    public String fillSettings() {
        return this.fillRadius + " " + this.workers() + " " + this.terrainSettings() + " " + this.detailByDistance + " " + this.continuous + " " + this.giveWay + " " + this.memoryBytes() + " " + this.gpuFill;
    }

    /** how much memory a fill may keep chunks in */
    public long memoryBytes() {
        if (this.memoryMb > 0) return (long) this.memoryMb << 20;
        return Math.max(192L << 20, Math.min(1024L << 20, Runtime.getRuntime().maxMemory() / 12L));
    }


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

    /** the threads a fill that runs next to the game builds with */
    public int workers() {
        return this.threads > 0 ? Math.min(this.threads, maxThreads()) : HardwareProfile.get().fillThreads();
    }

    /** the threads a pregenerate builds with: the player waits for it, so it may use nearly everything */
    public int pregenWorkers() {
        return this.threads > 0 ? Math.min(this.threads, maxThreads()) : HardwareProfile.get().pregenThreads();
    }

    /** What the threads were before version 4, where it was not chosen by the player: every save wrote the default of the time (about half the cores, then a quarter) into the file. */
    private static boolean neverChosen(int threads) {
        int cores = Runtime.getRuntime().availableProcessors();
        int half = cores / 2;
        return threads == Math.max(1, half - Math.max(1, half / 6)) || threads == Math.max(1, cores / 4);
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
            loaded.fillRadius = Mth.clamp(loaded.fillRadius, MIN_RADIUS, MAX_RADIUS);
            final int from = loaded.configVersion; // save() stamps the current version, so read it once
            if (from < 4 && neverChosen(loaded.threads)) loaded.threads = 0;
            if (from < 4) loaded.continuous = true; // starting and stopping a fill used to switch it, it was not the player's choice
            if (loaded.giveWay == null) loaded.giveWay = GiveWay.BALANCED;
            loaded.threads = Mth.clamp(loaded.threads, 0, maxThreads());
            loaded.pregenRadius = Mth.clamp(loaded.pregenRadius, MIN_RADIUS, MAX_RADIUS);
            if (from != CONFIG_VERSION) loaded.save();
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
