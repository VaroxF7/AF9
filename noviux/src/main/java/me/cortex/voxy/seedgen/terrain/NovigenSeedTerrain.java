package me.cortex.voxy.seedgen.terrain;

import java.util.List;
import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.ColumnSampler;
import me.cortex.voxy.seedgen.sample.SampleQuality;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import novigen.util.NoiseGenerator;
import novigen.worldgen.NovigenBiomeSource;
import novigen.worldgen.NovigenColumns;
import novigen.worldgen.NovigenIce;

/**
 * SeedGen terrain for worlds made by novigen (our terrain mod, derived from GT:NH Realistic World Gen 2): the height, biome, surface and water of every column are computed by calling
 * novigen's own code (NovigenTerrain.computeHeight, NovigenBiomeSource, the same surface rules as NovigenChunkGenerator.buildSurface) from the seed, on the client, without a server.
 * Only loaded when the novigen mod is present (it is a compile time dependency only). Draws terrain, trees, foliage, and structures across LODs.
 */
public final class NovigenSeedTerrain implements TileGenerator, ColumnSampler {
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();

    private final long seed;
    private final NovigenBiomeSource biomes;
    private final int minY;
    private final int maxY;
    private final int seaLevel;
    private final ThreadLocal<ColumnSpans> columns;
    private final ThreadLocal<TreeCover.Canopy> canopies = ThreadLocal.withInitial(TreeCover.Canopy::new);
    private final StructureCover.Sites structureSites = new StructureCover.Sites();
    private final ThreadLocal<StructureCover> structureCovers;
    private final ThreadLocal<int[]> structureBases = ThreadLocal.withInitial(() -> new int[1]);
    private final ThreadLocal<int[]> slopes = ThreadLocal.withInitial(() -> new int[1]);
    /** the structures as the real chunks make them (null: SeedGen's own, older structure drawing is used) */
    private volatile RealStructureWorld realStructures;
    /** the structure data of the tile this thread is building */
    private final ThreadLocal<TileStructures> tileStructures = new ThreadLocal<>();
    /** the real decoration (plants, trees, snow, ...) of the tile this thread is building; null: SeedGen's own approximations are drawn */
    private final ThreadLocal<TileDecoration> decorations = new ThreadLocal<>();
    private static volatile Boolean exactDecorationOverride;

    /** Forces the exact decoration on or off (tests, benchmarks); null goes back to the setting. */
    public static void overrideExactDecoration(Boolean on) {
        exactDecorationOverride = on;
    }

    private static boolean exactDecorationOn() {
        Boolean forced = exactDecorationOverride;
        if (forced != null) return forced;
        try {
            return me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get().exactDecoration;
        } catch (RuntimeException e) {
            return false; // no config folder (unit tests)
        }
    }

    /** the exact decoration of a tile: the real generator's surface pass over the ground this terrain builds */
    private TileDecoration decorate(RealStructureWorld real, TileStructures tile, int originX, int originZ, int width) {
        long started = System.nanoTime();
        int chunks = width >> 4;
        TileDecoration decoration = new TileDecoration(real, this.seed, this.minY, this.maxY - this.minY, this.seaLevel, originX >> 4, originZ >> 4, chunks);
        BlockState[] states = new BlockState[this.maxY - this.minY];
        decoration.run(new TileDecoration.Ground() {
            @Override
            public int column(int wx, int wz, BlockState[] out, int[] slope) {
                int surface = NovigenColumns.buildColumn(NovigenSeedTerrain.this.biomes, null, wx, wz, NovigenSeedTerrain.this.minY, out.length, NovigenSeedTerrain.this.seaLevel, out, slope,
                        tile == null ? null : tile.regionsOf(wx >> 4, wz >> 4));
                RealStructureWorld.Column placed = tile == null ? null : tile.blocks.at(wx, wz);
                if (placed != null) {
                    for (int i = 0; i < placed.size(); i++) {
                        int at = placed.y(i) - NovigenSeedTerrain.this.minY;
                        if (at >= 0 && at < out.length) out[at] = placed.state(i);
                    }
                }
                return surface;
            }

            @Override
            public Holder<Biome> biome(int wx, int wz) {
                return real.generator().getBiomeSource() instanceof NovigenBiomeSource source ? source.getBiomeAtBlock(wx, wz) : NovigenSeedTerrain.this.biomes.getBiomeAtBlock(wx, wz);
            }
        }, originX >> 4, originZ >> 4, chunks);
        DECORATION_NANOS.addAndGet(System.nanoTime() - started);
        DECORATED_CHUNKS.addAndGet((long) chunks * chunks);
        return decoration;
    }

    private static final java.util.concurrent.atomic.AtomicLong DECORATION_NANOS = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong DECORATED_CHUNKS = new java.util.concurrent.atomic.AtomicLong();

    /** nanoseconds and tile chunks spent on the exact decoration so far (for logs and benchmarks) */
    public static long[] decorationTotals() {
        return new long[] {DECORATION_NANOS.get(), DECORATED_CHUNKS.get()};
    }

    private NovigenSeedTerrain(long seed, NovigenBiomeSource biomes, int minY, int height, int seaLevel, ModStructures.World modStructures) {
        this.seed = seed;
        this.biomes = biomes;
        this.minY = minY;
        this.maxY = minY + height;
        this.seaLevel = seaLevel;
        int worldHeight = height;
        this.columns = ThreadLocal.withInitial(() -> new ColumnSpans(0, 15, worldHeight));
        this.scratch = ThreadLocal.withInitial(() -> new BlockState[worldHeight]);
        this.structureCovers = ThreadLocal.withInitial(() -> new StructureCover(this, seed, minY, seaLevel, this.structureSites, modStructures));
    }

    /**
     * @param continental the biome source's own flag from level.dat (default true)
     * @param worldAccess the registries the client got from the server it plays on: its biome registry is the server's own (every biome the world has, whatever
     *                    mods or data packs added it), so the biome source built on it picks the same biome from the same pools in the same order as the real generator
     * @param dataAccess  the client's own copy of the worldgen data (ClientWorldgen); the server does not send biome features, which the tree and structure
     *                    definitions are read from
     */
    public static NovigenSeedTerrain create(long seed, boolean continental, RegistryAccess worldAccess, RegistryAccess dataAccess, Holder<NoiseGeneratorSettings> settings, int minY, int height, int seaLevel, WorldBasis basis) {
        NovigenBiomeSource source = new NovigenBiomeSource(worldAccess.lookupOrThrow(Registries.BIOME), continental);
        source.initForSeed(seed);
        //trees: SeedGen reads every biome's own tree definitions (BiomeTrees) and places them like the other SeedGen terrains; a plain noise generator stands in for the ChunkGenerator it asks about (no level, nothing server side)
        NovigenBiomeSource dataSource = new NovigenBiomeSource(dataAccess.lookupOrThrow(Registries.BIOME), continental);
        dataSource.initForSeed(seed);
        if (!dataSource.fingerprint().equals(source.fingerprint())) {
            VoxySeedGen.LOGGER.warn("Voxy SeedGen: the client's own worldgen data and the world's biome registry give different novigen biome pools ({} against {}); the world's is used for placing biomes", dataSource.describe(), source.describe());
        }
        ChunkGenerator standIn = new NoiseBasedChunkGenerator(dataSource, settings);
        BiomeTrees.read(dataAccess, dataSource.possibleBiomes(), minY, minY + height, seaLevel + 8, standIn, null);
        ModStructures.World modStructures = null;
        if (basis != null) {
            try {
                modStructures = ModStructures.read(basis, standIn);
            } catch (Throwable t) {
                VoxySeedGen.LOGGER.warn("Voxy SeedGen: could not read modded structures for novigen ({})", t.toString());
            }
        }
        VoxySeedGen.LOGGER.info("Voxy SeedGen: novigen terrain from seed {} (continental {}, y {}..{}, sea level {}), biome pools: {}", seed, continental, minY, minY + height, seaLevel, source.describe());
        NovigenSeedTerrain terrain = new NovigenSeedTerrain(seed, source, minY, height, seaLevel, modStructures);
        terrain.realStructures = RealStructureWorld.create(seed, dataSource, dataAccess, ClientWorldgen.resources(), settings, minY < -64, minY, height);
        return terrain;
    }

    /** the structures come from the real structure starts and pieces (see {@link RealStructureWorld}) */
    public boolean usesRealStructures() {
        return this.realStructures != null;
    }

    public RealStructureWorld realStructures() {
        return this.realStructures;
    }

    @Override
    public int surfaceHeight(int x, int z, SampleQuality quality, int stride) {
        return this.rawHeight(x, z);
    }

    @Override
    public Holder<Biome> biome(int x, int y, int z) {
        return this.biomes.getBiomeAtBlock(x, z);
    }

    /**
     * The ground this column has in a real novigen chunk right after generation (terrain, sea and surface rules, no trees or features), index {@code y - minY};
     * what {@code /voxy seedgen verify} compares with the real chunks.
     *
     * @return the solid surface height
     */
    public int ground(int wx, int wz, BlockState[] states) {
        return NovigenColumns.buildColumn(this.biomes, null, wx, wz, this.minY, this.maxY - this.minY, this.seaLevel, states, null);
    }

    /** the digest of the biome pools this terrain places biomes with, to be compared with the one the real world logs ({@code NovigenBiomeSource#fingerprint}) */
    public String biomeFingerprint() { return this.biomes.fingerprint(); }

    public String biomeDescription() { return this.biomes.describe(); }

    public int seaLevel() { return this.seaLevel; }

    public long seed() { return this.seed; }
    public int minY() { return this.minY; }
    public int maxY() { return this.maxY; }

    public boolean buildTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        if (((originX | originZ | width) & 15) != 0) {
            throw new IllegalArgumentException("A tile must cover whole chunks, not " + width + " blocks from " + originX + ", " + originZ);
        }
        boolean onGpu = stride == 1 && gpuHeights();
        if (onGpu) {
            try {
                // every column of the tile (and the ring the surface rules read) gets its terrain height from the GPU, computed one 256 block tile at a time
                NovigenBiomeSource.useGpuHeightOnThisThread(true);
                // the biomes of the tile and a ring around it (the surface rules blend biomes over up to 12 blocks) come off the GPU first, so the flatness and
                // heights below find them; any failure leaves the CPU to pick them
                // with the exact decoration the ground of a two chunk ring around the tile is built too (the features spill over chunk borders), so the ring is that much wider
                int ring = this.realStructures != null && exactDecorationOn() ? 32 : 0;
                this.biomes.prefetchGpuBiomes(originX - 16 - ring, originZ - 16 - ring, width + 32 + 2 * ring, width + 32 + 2 * ring);
                this.biomes.prefetchGpuHeights(originX - 1 - ring, originZ - 1 - ring, width + 2 + 2 * ring, width + 2 + 2 * ring, this.seaLevel);
            } catch (Throwable t) {
                onGpu = false;
                GPU_HEIGHTS_BROKEN.set(true);
                VoxySeedGen.LOGGER.warn("Voxy SeedGen: GPU heights are off for this session, the CPU builds the terrain ({})", t.toString());
            }
        }
        if (onGpu && GPU_ANNOUNCED.compareAndSet(false, true)) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen: full-detail tiles take their terrain heights and biomes from the GPU ({})", me.cortex.voxy.seedgen.gpu.SeedGpu.status().describe());
        } else if (!onGpu && stride == 1 && CPU_ANNOUNCED.compareAndSet(false, true)) {
            VoxySeedGen.LOGGER.info("Voxy SeedGen: full-detail tiles are built on the CPU (gpuFill {}, GPU heights broken: {})", me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get().gpuFill, GPU_HEIGHTS_BROKEN.get());
        }
        try {
            return buildTileColumns(originX, originZ, width, stride, settings, sink);
        } finally {
            if (onGpu) {
                this.biomes.forgetGpuBiomes();
                NovigenBiomeSource.useGpuHeightOnThisThread(false);
            }
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean GPU_ANNOUNCED = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicBoolean CPU_ANNOUNCED = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicBoolean GPU_HEIGHTS_BROKEN = new java.util.concurrent.atomic.AtomicBoolean();

    /** True when full-detail tiles may take their heights from the GPU: the setting is on, the GPU passed its bit-exact self-test, and nothing failed so far. */
    private static volatile Boolean gpuOverride;

    /** Forces the GPU heights on or off for a benchmark; null goes back to the setting. */
    public static void overrideGpuHeights(Boolean on) {
        gpuOverride = on;
    }

    private static boolean gpuHeights() {
        Boolean forced = gpuOverride;
        if (GPU_HEIGHTS_BROKEN.get() || !(forced != null ? forced : me.cortex.voxy.seedgen.config.VoxySeedGenConfig.get().gpuFill)) return false;
        try {
            return me.cortex.voxy.seedgen.gpu.SeedGpu.ready();
        } catch (Throwable t) {
            GPU_HEIGHTS_BROKEN.set(true);
            return false;
        }
    }

    private boolean buildTileColumns(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        TileStructures tile = null;
        RealStructureWorld real = this.realStructures;
        if (real != null && settings.structures() && stride <= STRUCTURE_MAX_STRIDE) {
            tile = new TileStructures(real, originX >> 4, originZ >> 4, width >> 4);
            tile.prepare(sink);
        }
        this.tileStructures.set(tile);
        try {
            if (real != null && stride == 1 && exactDecorationOn()) {
                this.decorations.set(this.decorate(real, tile, originX, originZ, width));
            }
            return buildTileColumnsIn(originX, originZ, width, stride, settings, sink, real != null);
        } finally {
            this.tileStructures.remove();
            this.decorations.remove();
        }
    }

    private boolean buildTileColumnsIn(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink, boolean realStructuresOn) {
        ColumnSpans column = this.columns.get();
        StructureCover structures = this.structureCovers.get();
        int[] structureBase = this.structureBases.get();
        if (!realStructuresOn && settings.structures() && stride <= STRUCTURE_MAX_STRIDE) {
            structures.beginSection(originX, originZ, width, true);
        } else {
            structures.clear();
        }
        if (stride > 16) {
            for (int x = 0; x < width; x += stride) {
                for (int z = 0; z < width; z += stride) {
                    int worldX = originX + x;
                    int worldZ = originZ + z;
                    column.clear();
                    this.build(column, worldX, worldZ, stride, settings, structures, structureBase);
                    sink.column(worldX, worldZ, stride, column);
                }
            }
        } else {
            int chunks = width >> 4;
            for (int cox = 0; cox < chunks; ++cox) {
                for (int coz = 0; coz < chunks; ++coz) {
                    int chunkX = (originX >> 4) + cox;
                    int chunkZ = (originZ >> 4) + coz;
                    if (!sink.wantsChunk(chunkX, chunkZ)) continue;
                    for (int x = 0; x < 16; x += stride) {
                        for (int z = 0; z < 16; z += stride) {
                            int worldX = (chunkX << 4) + x;
                            int worldZ = (chunkZ << 4) + z;
                            column.clear();
                            this.build(column, worldX, worldZ, stride, settings, structures, structureBase);
                            sink.column(worldX, worldZ, stride, column);
                        }
                    }
                    sink.chunkFinished(chunkX, chunkZ);
                }
            }
        }
        return true;
    }

    // -------------------------------------------------------------- column

    /** structures (villages, ruins, bases) are drawn on every LOD level the near ladder builds (strides 1..16); the coarser rings are plain terrain */
    private static final int STRUCTURE_MAX_STRIDE = 16;
    /** a strided column stands for stride*stride blocks: it is sampled on up to 4x4 points so thin features (trees, houses) are not lost between single sample points */
    private static final int MAX_SAMPLES_PER_SIDE = 4;

    private static final TreeCover.Rule FALLBACK_SPRUCE = TreeCover.Rule.single(3.2, TreeSpecies.SPRUCE);
    private static final TreeCover.Rule FALLBACK_TAIGA_SPARSE = TreeCover.Rule.single(1.2, TreeSpecies.SPRUCE);
    private static final TreeCover.Rule FALLBACK_OAK = TreeCover.Rule.single(2.8, TreeSpecies.OAK);
    private static final TreeCover.Rule FALLBACK_DARK_OAK = TreeCover.Rule.single(4.0, TreeSpecies.DARK_OAK);
    private static final TreeCover.Rule FALLBACK_BIRCH = TreeCover.Rule.single(2.8, TreeSpecies.BIRCH);
    private static final TreeCover.Rule FALLBACK_ACACIA = TreeCover.Rule.single(0.9, TreeSpecies.ACACIA);
    private static final TreeCover.Rule FALLBACK_JUNGLE = TreeCover.Rule.single(4.5, TreeSpecies.MEGA_JUNGLE);
    private static final TreeCover.Rule FALLBACK_PLAINS = TreeCover.Rule.single(0.25, TreeSpecies.OAK);

    private int rawHeight(int wx, int wz) {
        return NovigenColumns.rawHeight(this.biomes, wx, wz, this.seaLevel);
    }

    private static int skyLightUnderWater(int depth) {
        return Mth.clamp(15 - depth, 0, 15);
    }

    /** the block states of one column bottom to top, indexed by y - minY (heights are relative like in every other SeedGen column builder) */
    private ThreadLocal<BlockState[]> scratch;

    private void build(ColumnSpans column, int wx, int wz, int stride, TerrainSettings settings, StructureCover structures, int[] structureBase) {
        NoiseGenerator noise = this.biomes.getTerrainNoise();
        int sea = this.seaLevel;
        int minY = this.minY;
        Holder<Biome> biome = this.biomes.getBiomeAtBlock(wx, wz);
        String biomeId = NovigenColumns.biomeId(biome);

        // the ground: novigen's own column build (terrain, sea, surface rules) is called, not copied, so the LODs get exactly what the real chunks get
        int height = this.maxY - minY;
        BlockState[] states = this.scratch.get();
        int[] slope = this.slopes.get();
        TileStructures tile = this.tileStructures.get();
        // the blocks the structures place here (real pieces: foundations, paths, walls, roofs), over the ground
        TileDecoration decoration = this.decorations.get();
        boolean decorated = decoration != null;
        int surfaceY;
        if (decorated) {
            // the decoration pass built this ground already (same call, same inputs): its surface and steepness are taken, its lower blocks put back, the rest is read below
            surfaceY = decoration.surface(wx, wz);
            slope[0] = decoration.slope(wx, wz);
            decoration.readLower(wx, wz, states);
        } else {
            surfaceY = NovigenColumns.buildColumn(this.biomes, biome, wx, wz, minY, height, sea, states, slope, tile == null ? null : tile.regionsOf(wx >> 4, wz >> 4));
        }
        int maxDiff = slope[0];
        // the decorated chunk holds the structure blocks, plants and trees already (the real decoration placed them over the ground)
        RealStructureWorld.Column placed = tile == null || decorated ? null : tile.blocks.at(wx, wz);
        int placedTop = -1;
        if (decorated) {
            placedTop = decoration.read(wx, wz, states) - 1;
        } else if (placed != null) {
            for (int i = 0; i < placed.size(); i++) {
                int at = placed.y(i) - minY;
                if (at >= 0 && at < height) states[at] = placed.state(i);
            }
            for (int i = height - 1; i >= 0; i--) {
                if (!states[i].isAir()) {
                    placedTop = i;
                    break;
                }
            }
        }

        // spans, merged by ColumnSpans when neighbours are equal; lights as in the other column builders
        int waterTopRel = sea - minY + 1;
        int groundEnd = Math.max(surfaceY, sea) - minY + 1;
        boolean frozenSea = surfaceY < sea && NovigenIce.carries(biome);
        boolean raised = frozenSea || ((placed != null || decorated) && placedTop >= groundEnd);
        if ((placed != null || decorated) && placedTop >= groundEnd) {
            groundEnd = placedTop + 1;
        } else if (frozenSea) {
            // pack ice stands above the water: the column runs up to the highest block of them
            for (int i = height - 1; i >= groundEnd; i--) {
                if (states[i] != AIR) {
                    groundEnd = i + 1;
                    break;
                }
            }
        }
        BlockState runState = states[0];
        int runStart = 0;
        for (int i = 1; i <= groundEnd; i++) {
            BlockState s = i == groundEnd ? null : states[i];
            if (s != runState) {
                // ice above the sea floor is lit from above like any other top surface
                this.addRun(column, runStart, i, runState, biome, waterTopRel, raised && runStart > surfaceY - minY ? i - 1 : surfaceY - minY);
                runStart = i;
                runState = s;
            }
        }

        // trees and ground cover on dry land, matching NovigenTrees clearing/slope/treeline/density rules
        int top = groundEnd;
        if (surfaceY >= sea) {
            BlockState surfaceBlock = states[Math.max(0, surfaceY - minY)];
            // novigen plants no tree on a snowy mountain top (snow ground well above the sea)
            boolean snowTop = surfaceBlock == SNOW_BLOCK && surfaceY > sea + 40 && biomeId.equals("novigen:emerald_mountains");
            if (placed == null && !decorated && settings.trees() && surfaceY < 156 && maxDiff < 4 && !snowTop && isTreeGround(surfaceBlock)) {
                double baseDensity = novigenBiomeTreeDensity(biome, biomeId);
                if (baseDensity > 0.005) {
                    float grove = noise.noise2(wx / 135.0f + 51.0f, wz / 135.0f - 87.0f);
                    float cluster = noise.noise2(wx / 30.0f - 13.0f, wz / 30.0f + 41.0f);
                    float clearingT = Mth.clamp(((grove * 0.65f + cluster * 0.35f) + 0.05f) / 0.65f, 0.0f, 1.0f);
                    float clearing = clearingT * clearingT * (3.0f - 2.0f * clearingT);
                    // the Emerald Mountains have their own, lower tree line (novigen's, thinning over the last 30 blocks)
                    double treelineT = biomeId.equals("novigen:emerald_mountains")
                            ? Mth.clamp((surfaceY - (NovigenColumns.treeLine(this.biomes, wx, wz, sea) - 30.0)) / 30.0, 0.0, 1.0)
                            : Mth.clamp((surfaceY - 122.0) / (156.0 - 122.0), 0.0, 1.0);
                    double treeline = 1.0 - treelineT * treelineT * (3.0 - 2.0 * treelineT);
                    double slopeFactor = maxDiff >= 2 ? 0.45 : 1.0;
                    double effectiveTreesPerChunk = baseDensity * 4.5 * (0.05 + 0.95 * clearing) * treeline * slopeFactor;
                    if (clearing > 0.12f && effectiveTreesPerChunk > 0.01) {
                        TreeCover.Rule rule = BiomeTrees.ruleFor(biome);
                        if (rule == null) {
                            rule = fallbackTreeRule(biome, biomeId);
                        }
                        if (rule != null) {
                            double capped = Math.min(rule.treesPerChunk(), effectiveTreesPerChunk);
                            if (capped > 0.01) {
                                rule = new TreeCover.Rule(capped, rule.species(), rule.cumulative(), rule.maxReach(), rule.lowest(), rule.highest());
                                TreeCover.Canopy canopy = this.canopies.get();
                                if (this.sampleCanopy(wx, wz, stride, top, rule, canopy)) {
                                    top = this.addTrees(column, canopy, top, height, biome);
                                }
                            }
                        }
                    }
                }
            }
            if (placed == null && !decorated && settings.foliage() && stride == 1 && top == groundEnd && top < height) {
                BlockState[] plant = FoliageCover.at(this.seed, wx, minY + top, wz, surfaceBlock, BiomeTrees.foliageFor(biome));
                if (plant != null) {
                    for (BlockState state : plant) {
                        if (top >= height) break;
                        column.add(top, top + 1, state, biome, state.getLightEmission(), 15);
                        top++;
                    }
                }
            }
        }
        TreeTemplate.Column standing = structures.isEmpty() ? null : this.sampleStructure(structures, wx, wz, stride, surfaceY - minY, structureBase);
        if (standing != null) {
            top = this.addStructure(column, standing, structureBase[0], top, height, biome);
        } else if (placed == null && !decorated && surfaceY >= sea && stride == 1 && top == groundEnd && top < height) {
            // the smooth snow and sand layers over the ground block (a tree, a plant or a structure stands where they were; the real chunks replace them there too)
            top = GroundLayers.add(column, states, top, biome);
        }
        if (top < height) {
            column.add(top, height, AIR, biome, 0, 15);
        }
    }

    /**
     * Whether a tree stands in the column. At stride 1 that is one point; a strided column stands for stride*stride blocks, so up to 4x4 points of it are tried and the
     * column gets the tallest canopy found when enough of them are covered (a forest stays a forest at any detail level instead of thinning out to single sample
     * points). {@code out} holds that canopy afterwards.
     */
    private boolean sampleCanopy(int wx, int wz, int stride, int top, TreeCover.Rule rule, TreeCover.Canopy out) {
        if (stride <= 1) {
            return TreeCover.sample(this.seed, wx, wz, top, rule, null, out, false);
        }
        int n = Math.min(stride, MAX_SAMPLES_PER_SIDE);
        int step = stride / n;
        int need = Math.max(1, n * n / 8);
        int hits = 0;
        int bestTop = Integer.MIN_VALUE;
        int bestX = 0;
        int bestZ = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                int px = wx + i * step + step / 2;
                int pz = wz + j * step + step / 2;
                if (TreeCover.sample(this.seed, px, pz, top, rule, null, out, false)) {
                    hits++;
                    int t = out.top();
                    if (t > bestTop) {
                        bestTop = t;
                        bestX = px;
                        bestZ = pz;
                    }
                }
            }
        }
        if (hits < need) {
            out.clear();
            return false;
        }
        return TreeCover.sample(this.seed, bestX, bestZ, top, rule, null, out, false);
    }

    /** the structure standing in the column; a strided column takes the tallest piece found on up to 4x4 points of the stride*stride blocks it stands for */
    private TreeTemplate.Column sampleStructure(StructureCover structures, int wx, int wz, int stride, int surfaceDh, int[] baseOut) {
        if (stride <= 1) {
            return structures.coverAt(wx, wz, surfaceDh, baseOut);
        }
        int n = Math.min(stride, MAX_SAMPLES_PER_SIDE);
        int step = stride / n;
        int bestTop = Integer.MIN_VALUE;
        int bestX = 0;
        int bestZ = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                int px = wx + i * step + step / 2;
                int pz = wz + j * step + step / 2;
                TreeTemplate.Column found = structures.coverAt(px, pz, surfaceDh, baseOut);
                if (found != null) {
                    int t = baseOut[0] + found.top();
                    if (t > bestTop) {
                        bestTop = t;
                        bestX = px;
                        bestZ = pz;
                    }
                }
            }
        }
        return bestTop == Integer.MIN_VALUE ? null : structures.coverAt(bestX, bestZ, surfaceDh, baseOut);
    }

    private int addStructure(ColumnSpans column, TreeTemplate.Column standing, int base, int top, int worldHeight, Holder<Biome> biome) {
        int cursor = top;
        for (TreeTemplate.Span span : standing.spans()) {
            int bottom = base + span.bottom();
            int spanTop = Math.min(worldHeight - 1, base + span.top());
            if (spanTop > cursor) {
                if (bottom > cursor) {
                    column.add(cursor, bottom, AIR, biome, 0, 15);
                    cursor = bottom;
                }
                BlockState state = span.state();
                column.add(cursor, spanTop, state, biome, state.getLightEmission(), 15);
                cursor = spanTop;
            }
        }
        return cursor;
    }

    private static boolean isTreeGround(BlockState state) {
        return state == GRASS || state == DIRT || state == COARSE_DIRT || state == SNOW_BLOCK
                || state.is(Blocks.PODZOL) || state.is(Blocks.MOSS_BLOCK);
    }

    /** Matches {@code NovigenTrees.biomeTreeDensity} so LODs never hallucinate forests in sparse or treeless biomes. */
    private static double novigenBiomeTreeDensity(Holder<Biome> biome, String id) {
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN)
                || biome.is(BiomeTags.IS_BEACH) || biome.is(Biomes.DESERT)
                || biome.is(Biomes.ICE_SPIKES) || biome.is(Biomes.STONY_SHORE)
                || id.contains("desert") || id.contains("glacier") || id.contains("wasteland")) {
            return 0.0;
        }
        if (id.equals("novigen:emerald_mountains")) {
            return 0.55;
        }
        if (biome.is(Biomes.DARK_FOREST) || biome.is(Biomes.OLD_GROWTH_PINE_TAIGA)
                || biome.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA) || biome.is(BiomeTags.IS_JUNGLE)
                || id.contains("redwood") || id.contains("rainforest") || id.contains("mystic_grove")) {
            return 0.65;
        }
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_FOREST)
                || id.contains("forest") || id.contains("woods") || id.contains("taiga")
                || id.contains("grove") || id.contains("orchard")) {
            return 0.42;
        }
        if (biome.is(Biomes.WINDSWEPT_FOREST) || biome.is(Biomes.SWAMP)) {
            return 0.22;
        }
        if (biome.is(Biomes.WINDSWEPT_HILLS) || biome.is(Biomes.RIVER)
                || id.contains("highland") || id.contains("alpine") || id.contains("foothills")) {
            return 0.08;
        }
        if (biome.is(BiomeTags.IS_SAVANNA) || biome.is(Biomes.MEADOW)
                || id.contains("steppe") || id.contains("prairie") || id.contains("meadow")) {
            return 0.05;
        }
        if (biome.is(Biomes.SNOWY_PLAINS)) {
            return 0.14; // keep equal to NovigenTrees.biomeTreeDensity
        }
        if (id.contains("muskeg") || id.contains("tundra")) {
            return 0.06;
        }
        if (biome.is(Biomes.PLAINS) || biome.is(Biomes.SUNFLOWER_PLAINS)) {
            return 0.02;
        }
        if (biome.is(Biomes.STONY_PEAKS) || biome.is(Biomes.JAGGED_PEAKS)) {
            return 0.01;
        }
        return 0.10;
    }

    private static TreeCover.Rule fallbackTreeRule(Holder<Biome> biome, String id) {
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN)
                || biome.is(BiomeTags.IS_BEACH) || biome.is(Biomes.DESERT)
                || biome.is(Biomes.ICE_SPIKES) || biome.is(Biomes.STONY_SHORE)
                || id.contains("desert") || id.contains("glacier") || id.contains("wasteland")) {
            return null;
        }
        if (biome.is(BiomeTags.IS_JUNGLE) || id.contains("jungle") || id.contains("rainforest")) {
            return FALLBACK_JUNGLE;
        }
        if (biome.is(BiomeTags.IS_SAVANNA) || id.contains("savanna") || id.contains("outback")) {
            return FALLBACK_ACACIA;
        }
        if (biome.is(Biomes.DARK_FOREST) || id.contains("dark_") || id.contains("ominous")) {
            return FALLBACK_DARK_OAK;
        }
        if (biome.is(Biomes.BIRCH_FOREST) || biome.is(Biomes.OLD_GROWTH_BIRCH_FOREST) || id.contains("birch")) {
            return FALLBACK_BIRCH;
        }
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(Biomes.SNOWY_TAIGA) || id.equals("novigen:emerald_mountains")
                || id.contains("taiga") || id.contains("pine") || id.contains("spruce") || id.contains("redwood")) {
            return FALLBACK_SPRUCE;
        }
        if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.WINDSWEPT_HILLS)
                || biome.is(Biomes.STONY_PEAKS) || biome.is(Biomes.JAGGED_PEAKS)
                || id.contains("alpine") || id.contains("highland")) {
            return FALLBACK_TAIGA_SPARSE;
        }
        if (biome.is(BiomeTags.IS_FOREST) || id.contains("forest") || id.contains("woods") || id.contains("grove")) {
            return FALLBACK_OAK;
        }
        return FALLBACK_PLAINS;
    }

    private int addTrees(ColumnSpans column, TreeCover.Canopy canopy, int top, int worldHeight, Holder<Biome> biome) {
        if (canopy.template != null) {
            int cursor = top;
            for (TreeTemplate.Span span : canopy.template.spans()) {
                int bottom = canopy.templateBase + span.bottom();
                int spanTop = Math.min(worldHeight - 1, canopy.templateBase + span.top());
                if (spanTop > cursor) {
                    if (bottom > cursor) {
                        column.add(cursor, bottom, AIR, biome, 0, 15);
                        cursor = bottom;
                    }
                    BlockState state = span.state();
                    column.add(cursor, spanTop, state, biome, state.getLightEmission(), 15);
                    cursor = spanTop;
                }
            }
            return cursor;
        }
        int leafTop = Math.min(canopy.leafTop, worldHeight - 2);
        if (leafTop <= top) return top;
        TreeShape species = canopy.species;
        int cursor = top;
        if (species == TreeSpecies.BAMBOO) {
            BambooStalks.add(column, top, leafTop, biome);
            return leafTop;
        }
        if (canopy.trunk) {
            int trunkTop = Math.min(canopy.trunkTop, leafTop);
            if (trunkTop > top) {
                BlockState log = species.log();
                column.add(top, trunkTop, log, biome, log.getLightEmission(), 15);
                cursor = trunkTop;
            }
        }
        int leafBottom = Math.max(cursor, Math.min(canopy.leafBottom, leafTop - 1));
        if (leafBottom > cursor) {
            column.add(cursor, leafBottom, AIR, biome, 0, 15);
            cursor = leafBottom;
        }
        BlockState leaves = species.leaves();
        column.add(cursor, leafTop, leaves, biome, leaves.getLightEmission(), 15);
        return leafTop;
    }

    private void addRun(ColumnSpans column, int bottom, int top, BlockState state, Holder<Biome> biome, int waterTopRel, int surfaceRel) {
        if (state == WATER) {
            int litBottom = Mth.clamp(waterTopRel - 15, bottom, top);
            if (litBottom > bottom) column.add(bottom, litBottom, WATER, biome, 0);
            int spanTop;
            for (int spanBottom = litBottom; spanBottom < top; spanBottom = spanTop) {
                spanTop = Math.min(top, spanBottom + 4);
                column.add(spanBottom, spanTop, WATER, biome, skyLightUnderWater(waterTopRel - spanTop));
            }
        } else if (state.isAir()) {
            column.add(bottom, top, AIR, biome);
        } else {
            //solid: only the top layer sees the sky (through water when below the sea), everything underground has none
            if (top - 1 >= surfaceRel && bottom <= surfaceRel && top > bottom) {
                if (top - 1 > bottom) column.add(bottom, top - 1, state, biome, 0);
                column.add(top - 1, top, state, biome, top < waterTopRel ? skyLightUnderWater(waterTopRel - top) : 15);
            } else {
                column.add(bottom, top, state, biome, 0);
            }
        }
    }

    /**
     * The structures of one tile of chunks, as the real chunks make them: the structure foundations every chunk is filled with, and the blocks the pieces place (the real
     * placement pass of every chunk of the tile, over the ground the real chunks have there).
     */
    private final class TileStructures {
        private final RealStructureWorld world;
        private final int minChunkX;
        private final int minChunkZ;
        private final int chunks;
        private List<net.minecraft.world.level.levelgen.structure.StructureStart> candidates = List.of();
        private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<List<net.minecraft.world.level.levelgen.structure.StructureStart>> referenced = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<List<novigen.worldgen.StructureTerrainBlender.FootprintRegion>> regions = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        final RealStructureWorld.Blocks blocks = new RealStructureWorld.Blocks();

        TileStructures(RealStructureWorld world, int minChunkX, int minChunkZ, int chunks) {
            this.world = world;
            this.minChunkX = minChunkX;
            this.minChunkZ = minChunkZ;
            this.chunks = chunks;
        }

        /** finds the starts around the tile and places their pieces chunk by chunk */
        void prepare(SeedTerrain.ColumnSink sink) {
            // a chunk's references come from starts within 8 chunks of it; the ground the pieces read reaches a village's width further, so two rings of margin
            this.candidates = this.world.startsWithin(this.minChunkX - 16, this.minChunkZ - 16, this.minChunkX + this.chunks + 15, this.minChunkZ + this.chunks + 15);
            if (this.candidates.isEmpty()) return;
            GroundTerrain terrain = null;
            for (int cx = this.minChunkX; cx < this.minChunkX + this.chunks; cx++) {
                for (int cz = this.minChunkZ; cz < this.minChunkZ + this.chunks; cz++) {
                    if (!sink.wantsChunk(cx, cz)) continue;
                    List<net.minecraft.world.level.levelgen.structure.StructureStart> starts = this.referencedOf(cx, cz);
                    if (starts.isEmpty()) continue;
                    if (terrain == null) terrain = new GroundTerrain(this);
                    this.world.placeChunk(cx, cz, starts, terrain, (pos) -> NovigenSeedTerrain.this.biomes.getBiomeAtBlock(pos.getX(), pos.getZ()), this.blocks);
                }
            }
        }

        List<net.minecraft.world.level.levelgen.structure.StructureStart> referencedOf(int cx, int cz) {
            long key = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
            List<net.minecraft.world.level.levelgen.structure.StructureStart> known = this.referenced.get(key);
            if (known == null) {
                boolean inside = cx >= this.minChunkX - 8 && cx < this.minChunkX + this.chunks + 8 && cz >= this.minChunkZ - 8 && cz < this.minChunkZ + this.chunks + 8;
                known = inside ? this.world.referencedBy(cx, cz, this.candidates) : this.world.referencedBy(cx, cz);
                this.referenced.put(key, known);
            }
            return known;
        }

        /** the foundations the chunk is filled with; null when none reaches it */
        List<novigen.worldgen.StructureTerrainBlender.FootprintRegion> regionsOf(int cx, int cz) {
            if (this.candidates.isEmpty()) return null;
            long key = net.minecraft.world.level.ChunkPos.asLong(cx, cz);
            List<novigen.worldgen.StructureTerrainBlender.FootprintRegion> known = this.regions.get(key);
            if (known == null) {
                known = this.world.regions(cx, cz, this.referencedOf(cx, cz));
                this.regions.put(key, known);
            }
            return known;
        }
    }

    /** The ground the structure pieces of a tile see: the columns SeedGen builds (structure foundations included), as the real chunks have them when the pieces are placed. */
    private final class GroundTerrain implements TreeGrower.Terrain {
        private final TileStructures tile;
        private final java.util.HashMap<Long, Window> windows = new java.util.HashMap<>();
        private final BlockState[] scratch = new BlockState[NovigenSeedTerrain.this.maxY - NovigenSeedTerrain.this.minY];
        private final int[] slope = new int[1];

        GroundTerrain(TileStructures tile) {
            this.tile = tile;
        }

        /** the blocks of a column from {@code low} up to its highest block, and the two heightmaps */
        private record Window(int low, BlockState[] states, int worldSurface, int oceanFloor) {
        }

        private Window window(int x, int z) {
            long key = net.minecraft.core.BlockPos.asLong(x, 0, z);
            Window known = this.windows.get(key);
            if (known != null) return known;
            int minY = NovigenSeedTerrain.this.minY;
            int height = this.scratch.length;
            int surfaceY = NovigenColumns.buildColumn(NovigenSeedTerrain.this.biomes, null, x, z, minY, height, NovigenSeedTerrain.this.seaLevel, this.scratch, this.slope, this.tile.regionsOf(x >> 4, z >> 4));
            int top = height - 1;
            while (top > 0 && this.scratch[top].isAir()) top--;
            int low = Math.max(0, Math.min(top, surfaceY - minY - 6));
            BlockState[] kept = java.util.Arrays.copyOfRange(this.scratch, low, top + 1);
            int floor = top;
            while (floor > 0 && !this.scratch[floor].blocksMotion()) floor--;
            Window made = new Window(low, kept, minY + top + 1, minY + floor + 1);
            this.windows.put(key, made);
            return made;
        }

        @Override
        public BlockState at(int x, int y, int z) {
            Window w = this.window(x, z);
            int index = y - NovigenSeedTerrain.this.minY;
            if (index < w.low) return y < 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.STONE.defaultBlockState();
            if (index >= w.low + w.states.length) return AIR;
            return w.states[index - w.low];
        }

        @Override
        public int surface(net.minecraft.world.level.levelgen.Heightmap.Types type, int x, int z) {
            Window w = this.window(x, z);
            return switch (type) {
                case OCEAN_FLOOR, OCEAN_FLOOR_WG, MOTION_BLOCKING_NO_LEAVES -> w.oceanFloor;
                default -> w.worldSurface;
            };
        }
    }
}
