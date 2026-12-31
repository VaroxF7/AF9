package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import com.google.common.base.Suppliers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * ChunkGenerator implementing Terra's realistic continental, island,
 * mountain, river, and volcano terrain heightfield and surface generation.
 */
public class TerraChunkGenerator extends ChunkGenerator {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static final MapCodec<TerraChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            TerraBiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.terraBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.configuredSettings),
            Codec.BOOL.optionalFieldOf("deeper", false).forGetter(g -> g.deeperWorld)
    ).apply(instance, TerraChunkGenerator::new));

    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();

    private final TerraBiomeSource terraBiomeSource;
    /** The settings as the world's data names them (what the codec writes back). */
    private final Holder<NoiseGeneratorSettings> configuredSettings;
    /** The settings the generator really uses: the same, with the world 32 blocks deeper and 192 taller (see {@link #deeper}). */
    private final Supplier<Holder<NoiseGeneratorSettings>> settings;
    private final Supplier<NoiseBasedChunkGenerator> vanillaDelegate;

    /** The overworld reaches this far down (vanilla: -64); the dimension type ashfall_terrain:overworld has the same minimum. */
    public static final int WORLD_MIN_Y = -96;
    /** The overworld is this many blocks tall (vanilla: 384); min y -96 + 608 = top at y 512, so blocks reach y 511. Must be a multiple of 16. */
    public static final int WORLD_HEIGHT = 608;

    /**
     * Vanilla's overworld settings with the world deeper and taller (min y -96, height {@link #WORLD_HEIGHT}, top y 512), everything else (router,
     * material rule, sea level) unchanged. Settings that do not start at -64 are left alone.
     */
    static Holder<NoiseGeneratorSettings> deeper(Holder<NoiseGeneratorSettings> in) {
        NoiseGeneratorSettings s = in.value();
        if (s.noiseSettings().minY() != -64) return in;
        var deep = net.minecraft.world.level.levelgen.NoiseSettings.create(WORLD_MIN_Y, WORLD_HEIGHT);
        return Holder.direct(new NoiseGeneratorSettings(deep, s.defaultFluid(), s.noiseRouter(), s.materialRule(),
                s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), s.aquifers(), s.useLegacyRandomSource(), s.debugFunctions()));
    }

    /** True for worlds made with dimension type ashfall_terrain:overworld (min y -96); older worlds keep their -64. */
    private final boolean deeperWorld;

    public TerraChunkGenerator(TerraBiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings) {
        this(biomeSource, settings, false);
    }

    public TerraChunkGenerator(TerraBiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings, boolean deeper) {
        super(biomeSource);
        this.deeperWorld = deeper;
        this.terraBiomeSource = biomeSource;
        this.configuredSettings = settings;
        // both on first use: the game reads the world presets before the noise settings have their values
        this.settings = Suppliers.memoize(() -> deeper ? deeper(settings) : settings);
        this.vanillaDelegate = Suppliers.memoize(() -> new NoiseBasedChunkGenerator(biomeSource, this.settings.get()));
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public TerraBiomeSource getTerraBiomeSource() {
        return terraBiomeSource;
    }

    /**
     * The whole ground of a chunk. 1.20.1 asked for it in three steps (fill, surface, carvers) with nothing of the chunk's neighbours in between, 26.4 asks once; the
     * three steps run here one after the other, in their old order.
     */
    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(
            ChunkAccess chunk,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            @org.jspecify.annotations.Nullable WorldGenRegion carverBiomeRegion,
            java.util.Set<Holder<Biome>> possibleBiomes) {
        return CompletableFuture.supplyAsync(() -> {
            buildTerrainNow(randomState.seed(), chunk, structureManager);
            return chunk;
        }, Util.backgroundExecutor().forName("buildTerrain"));
    }

    /** {@link #buildTerrain} on the calling thread; {@code structureManager} may be null (no structures). */
    void buildTerrainNow(long seed, ChunkAccess chunk, StructureManager structureManager) {
        terraBiomeSource.initForSeed(seed);
        List<StructureTerrainBlender.FootprintRegion> regions = structureManager == null ? List.of() : StructureTerrainBlender.collectRegions(structureManager, chunk.getPos());
        fillTerrainChunk(chunk, regions);
        buildSurface(seed, regions, chunk);
        // the real ground of the chunk: a village plateau lifts or cuts the natural height, and every cave rule below must measure from it
        StructureGround ground = structureManager == null ? null : structureGround(chunk.getPos(), regions);
        carve(seed, chunk, ground, false, getMinY());
        applySubterraneanBeardifier(chunk, structureManager);
        clearFloatingLayers(chunk, ground);
    }

    private volatile TerraSurfaceCarvers surfaceCarvers;

    /** how far under the lowest ground of a chunk the game's ravines and caves are followed for far terrain; no ravine is deeper */
    private static final int SURFACE_CARVE_DEPTH = 64;

    /**
     * The carver step of a chunk of far terrain: what {@link #buildTerrain} does to everything that can be seen from outside (ravines, cave mouths, mountain river
     * tunnels), without the caves that are closed in rock deeper down.
     *
     * @param chunk   the filled and painted ground ({@link TerraColumns#buildColumn}, not finished)
     * @param regions the structure foundations that reach the chunk
     */
    public void carveSurface(long seed, List<StructureTerrainBlender.FootprintRegion> regions, ChunkAccess chunk) {
        terraBiomeSource.initForSeed(seed);
        StructureGround ground = structureGround(chunk.getPos(), regions);
        int lowest = Integer.MAX_VALUE;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                lowest = Math.min(lowest, groundAt(ground, lx, lz, chunk.getPos().getMinBlockX() + lx, chunk.getPos().getMinBlockZ() + lz, getSeaLevel()));
            }
        }
        carve(seed, chunk, ground, true, lowest - SURFACE_CARVE_DEPTH);
        clearFloatingLayers(chunk, ground);
    }

    /**
     * The terrain step for SeedGen of Ashfall LOD, which finds this method, {@link #farFeatures} and {@link #farFinish} by name: the ground of {@link #buildTerrain}
     * without the caves that nobody can see from outside.
     */
    public void farTerrain(long seed, ChunkAccess chunk, StructureManager structureManager) {
        terraBiomeSource.initForSeed(seed);
        List<StructureTerrainBlender.FootprintRegion> regions = StructureTerrainBlender.collectRegions(structureManager, chunk.getPos());
        fillTerrainChunk(chunk, regions);
        buildSurface(seed, regions, chunk);
        carveSurface(seed, regions, chunk);
    }

    /** The biome at the ground of a column, for SeedGen, which leaves out the cave biomes below. */
    public Holder<Biome> farBiome(long seed, int blockX, int blockZ) {
        terraBiomeSource.initForSeed(seed);
        return terraBiomeSource.getBiomeAtBlock(blockX, blockZ);
    }

    /** The feature step for SeedGen: {@link #decorateSurface} above the lowest ground of the chunks around. */
    public void farFeatures(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        int lowest = Integer.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkAccess around = level.getChunk(chunk.getPos().x() + dx, chunk.getPos().z() + dz);
                for (int i = 0; i < 256; i++) {
                    lowest = Math.min(lowest, around.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, i & 15, i >> 4));
                }
            }
        }
        decorateSurface(level, chunk, structureManager, lowest);
    }

    /** how far under the lowest ground of a chunk the rock layers are laid for far terrain, where a cave opens the rock */
    private static final int FAR_ROCK_DEPTH = 40;
    /** how far under the ground of a column and its neighbours the rock layers are always laid for far terrain: the coarsest LOD block is 16 high */
    private static final int FAR_ROCK_SKIN = 18;

    /** Lays the rock layers for SeedGen, once everything that reaches into the chunk stands. Rock that nothing opens to the air stays plain. */
    public void farFinish(ChunkAccess chunk) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int seaLevel = getSeaLevel();
        int[] ground = new int[18 * 18]; // with one column around the chunk
        int lowest = Integer.MAX_VALUE;
        for (int x = -1; x <= 16; x++) {
            for (int z = -1; z <= 16; z++) {
                boolean inside = (x & 15) == x && (z & 15) == z;
                int height = inside ? chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) : computeHeight(minX + x, minZ + z, seaLevel);
                ground[(x + 1) * 18 + z + 1] = height;
                if (inside) lowest = Math.min(lowest, height);
            }
        }
        boolean[] open = sectionsWith(chunk, state -> !state.canOcclude());
        FarColumn column = new FarColumn(chunk);
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int at = (lx + 1) * 18 + lz + 1;
                int near = Math.min(ground[at], Math.min(Math.min(ground[at - 1], ground[at + 1]), Math.min(ground[at - 18], ground[at + 18])));
                // the first free block, as in TerraRockLayers.populateChunk
                TerraRockLayers.applySeen(column.at(lx, lz), terraBiomeSource, minX + lx, minZ + lz, lowest - FAR_ROCK_DEPTH, near - FAR_ROCK_SKIN, ground[at] + 1,
                        open, chunk.getMinY());
            }
        }
    }

    /** Which sections of a chunk may hold such a block (a "no" is certain). */
    private static boolean[] sectionsWith(ChunkAccess chunk, java.util.function.Predicate<BlockState> wanted) {
        net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
        boolean[] may = new boolean[sections.length];
        for (int i = 0; i < may.length; i++) may[i] = sections[i].maybeHas(wanted);
        return may;
    }

    private TerraSurfaceCarvers gameCarvers(long seed) {
        TerraSurfaceCarvers carvers = surfaceCarvers;
        if (carvers == null || !carvers.isFor(seed)) {
            surfaceCarvers = carvers = new TerraSurfaceCarvers(this, terraBiomeSource, settings.get().value().defaultFluid(), seed);
        }
        return carvers;
    }

    /** The carver step both share; {@code surfaceOnly} keeps Terra's own caves to the zone under the surface, {@code gameCarversFrom} the game's above a height. */
    private void carve(long seed, ChunkAccess chunk, StructureGround ground, boolean surfaceOnly, int gameCarversFrom) {
        if (TerraConfig.generateCaves) {
            BlockState[][] roof = snapshotStructureRoof(chunk, ground);
            drainInlandCaves(chunk, gameCarvers(seed).carve(chunk, gameCarversFrom), ground);
            carveNoiseCaves(chunk, seed, surfaceOnly, ground);
            restoreStructureRoof(chunk, ground, roof);
            refillSprings(chunk, ground);

            // Prevent vanilla carvers from punching air holes through ocean water or the ocean floor
            ChunkPos chunkPos = chunk.getPos();
            int minX = chunkPos.getMinBlockX();
            int minZ = chunkPos.getMinBlockZ();
            int seaLevel = getSeaLevel();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            boolean[][] nearWater = nearWaterColumns(minX, minZ, seaLevel);
            ChunkColumn column = new ChunkColumn();

            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int surfaceY = groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel);
                    boolean refilled = nearWater[lx][lz] && refillUnderWater(chunk, lx, lz, surfaceY, pos);
                    if (surfaceY < seaLevel) {
                        for (int y = surfaceY + 1; y <= seaLevel; y++) {
                            pos.set(lx, y, lz);
                            if (chunk.getBlockState(pos).isAir()) {
                                chunk.setBlockState(pos, WATER, 0);
                            }
                        }
                        for (int y = Math.max(getMinY() + 5, surfaceY - 1); y <= surfaceY; y++) {
                            pos.set(lx, y, lz);
                            if (chunk.getBlockState(pos).isAir()) {
                                chunk.setBlockState(pos, y < 0 ? DEEPSLATE : STONE, 0);
                                refilled = true;
                            }
                        }
                        if (refilled) coverRefilledBed(column.at(chunk, lx, lz), minX + lx, minZ + lz, surfaceY, seaLevel);
                    } else if (surfaceY <= seaLevel + 3) {
                        fillBankHoles(chunk, lx, lz, surfaceY, seaLevel, pos);
                    }
                }
            }
        }
        carveMountainRivers(chunk, ground);
        sealWaterLeaks(chunk);
    }

    /**
     * Last carver pass: no water is left hanging over or beside open air. A cave, canyon or mountain river tunnel that cuts a river, pond or sea left
     * the water as a bare wall or pane with nothing under it (water placed by worldgen is never ticked, so it does not flow into the hole).
     * Every air block under a water block (3 deep, so the bed over a hollow is a real roof) or beside it (inside the chunk) is closed: with water at sea level (a river
     * wall that stopped short), with stone (deepslate under y 0) lower down, so the cave keeps a rock ceiling and wall where the water touches it.
     */
    void sealWaterLeaks(ChunkAccess chunk) {
        int seaLevel = getSeaLevel();
        int minY = getMinY() + 5;
        // only water can leak and only air can be closed: most sections hold just one of the two
        boolean[] water = sectionsWith(chunk, state -> state.is(Blocks.WATER));
        boolean[] air = sectionsWith(chunk, BlockState::isAir);
        int bottom = chunk.getMinY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                pos.set(lx, seaLevel, lz);
                if (!chunk.getBlockState(pos).is(Blocks.WATER)) continue; // a dry column: nothing to seal
                for (int y = seaLevel; y >= minY; y--) {
                    int section = y - bottom >> 4;
                    if (!water[section] || !air[section] && ((y & 15) > 2 || section == 0 || !air[section - 1])) {
                        if (!water[section]) y = bottom + (section << 4); // on with the section below
                        continue;
                    }
                    pos.set(lx, y, lz);
                    if (!chunk.getBlockState(pos).is(Blocks.WATER)) continue;
                    for (int d = 1; d <= 3; d++) sealIfAir(chunk, lx, y - d, lz, nb, false); // a bed 3 blocks thick over a hollow
                    if (lx > 0) sealIfAir(chunk, lx - 1, y, lz, nb, y == seaLevel);
                    if (lx < 15) sealIfAir(chunk, lx + 1, y, lz, nb, y == seaLevel);
                    if (lz > 0) sealIfAir(chunk, lx, y, lz - 1, nb, y == seaLevel);
                    if (lz < 15) sealIfAir(chunk, lx, y, lz + 1, nb, y == seaLevel);
                }
            }
        }
    }

    private void sealIfAir(ChunkAccess chunk, int lx, int y, int lz, BlockPos.MutableBlockPos pos, boolean water) {
        if (y < getMinY() + 5) return;
        pos.set(lx, y, lz);
        if (chunk.getBlockState(pos).isAir()) {
            chunk.setBlockState(pos, water ? WATER : y < 0 ? DEEPSLATE : STONE, 0);
        }
    }

    /**
     * The ground height of every column of a chunk with the structure foundations applied (above all the village plateau, which cuts hills
     * down and fills hollows by up to ~20 blocks), and how much rock must stay solid under it ({@link TerraBiomeSource#caveRoof}).
     */
    record StructureGround(int[] surface, int[] roof) {
        int surfaceAt(int lx, int lz) {
            return surface[lx * 16 + lz];
        }

        int roofAt(int lx, int lz) {
            return roof[lx * 16 + lz];
        }
    }

    /** {@link StructureGround} of the chunk, or null when no structure with a terrain adjustment reaches it (then the ground is the natural height). */
    StructureGround structureGround(ChunkPos chunkPos, StructureManager structureManager) {
        if (structureManager == null) {
            return null;
        }
        List<StructureTerrainBlender.FootprintRegion> regions = StructureTerrainBlender.collectRegions(structureManager, chunkPos);
        return structureGround(chunkPos, regions);
    }

    /** As above, from already collected structure regions (the same blend {@link #buildTerrain} applies, so the heights match the filled terrain). */
    StructureGround structureGround(ChunkPos chunkPos, List<StructureTerrainBlender.FootprintRegion> regions) {
        if (terraBiomeSource.springsReach(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), 16, 16, getSeaLevel())) return groundAndRoof(chunkPos, regions);
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        if (regions.isEmpty() && !terraBiomeSource.ownLandReaches(minX, minZ, 16, 16) && !terraBiomeSource.highlandReaches(minX, minZ)) {
            return null;
        }
        return groundAndRoof(chunkPos, regions);
    }

    private StructureGround groundAndRoof(ChunkPos chunkPos, List<StructureTerrainBlender.FootprintRegion> regions) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int[] surface = new int[256];
        int[] roof = new int[256];
        boolean any = false;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int base = TerraColumns.clampSurface(computeHeight(wx, wz, seaLevel), minY, maxY);
                int y = StructureTerrainBlender.blendColumn(wx, wz, base, minY, maxY, regions).surfaceY();
                surface[lx * 16 + lz] = y;
                roof[lx * 16 + lz] = terraBiomeSource.wholeRoof(wx, wz, y, regions);
                any |= y != base || roof[lx * 16 + lz] > 0;
            }
        }
        return any ? new StructureGround(surface, roof) : null;
    }

    /** The column's real ground height: the structure-blended one where a structure reaches the chunk, else the natural height. */
    int groundAt(StructureGround ground, int lx, int lz, int wx, int wz, int seaLevel) {
        return ground != null ? ground.surfaceAt(lx, lz) : computeHeight(wx, wz, seaLevel);
    }

    /**
     * The rock under village pieces (and rigid surface structure pieces), from the ground down {@link StructureGround#roofAt} blocks, as it is
     * before any carver runs. Null when there is none.
     */
    BlockState[][] snapshotStructureRoof(ChunkAccess chunk, StructureGround ground) {
        if (ground == null) {
            return null;
        }
        int minY = getMinY() + 5;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockState[][] saved = new BlockState[256][];
        boolean any = false;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int depth = ground.roofAt(lx, lz);
                if (depth <= 0) continue;
                int top = ground.surfaceAt(lx, lz);
                BlockState[] col = new BlockState[depth];
                for (int k = 0; k < depth && top - k >= minY; k++) {
                    col[k] = chunk.getBlockState(pos.set(lx, top - k, lz));
                }
                saved[lx * 16 + lz] = col;
                any = true;
            }
        }
        return any ? saved : null;
    }

    /** A carver may take the water of a hot spring like rock: put it back (its bed and shore are restored by {@link #restoreStructureRoof}). */
    void refillSprings(ChunkAccess chunk, StructureGround ground) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int seaLevel = getSeaLevel();
        if (!terraBiomeSource.springsReach(minX, minZ, 16, 16, seaLevel)) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int water = terraBiomeSource.springWaterAt(minX + lx, minZ + lz, seaLevel);
                for (int y = groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel) + 1; y <= water; y++) {
                    if (isAirOrFluid(chunk.getBlockState(pos.set(lx, y, lz)))) chunk.setBlockState(pos, WATER, 0);
                }
            }
        }
    }

    private static boolean isAirOrFluid(BlockState s) {
        return s.isAir() || s.is(Blocks.WATER) || s.is(Blocks.LAVA);
    }

    /**
     * Puts the rock under village pieces back where a carver (vanilla's caves and canyons, Terra's noise caves) hollowed it: the vanilla noise
     * router keeps its caves away from structures through the beard, but Terra carves after the terrain is filled, so the levelled village
     * ground sat on a thin crust over open caves (holes in the village floor, hollow hills in the lifted ground beside it). Only carved blocks
     * (now air or fluid) are restored; mountain river tunnels are carved afterwards and stay.
     */
    void restoreStructureRoof(ChunkAccess chunk, StructureGround ground, BlockState[][] saved) {
        if (saved == null) {
            return;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                BlockState[] col = saved[lx * 16 + lz];
                if (col == null) continue;
                int top = ground.surfaceAt(lx, lz);
                for (int k = 0; k < col.length; k++) {
                    BlockState was = col[k];
                    if (was == null || isAirOrFluid(was)) continue;
                    pos.set(lx, top - k, lz);
                    if (isAirOrFluid(chunk.getBlockState(pos))) {
                        chunk.setBlockState(pos, was, 0);
                    }
                }
            }
        }
    }

    /**
     * The surface paint lays snow and sand layers (and a few plants) on the top of a column before the carvers run, and a cave, a ravine or a
     * cave entrance that cuts the surface takes the block under such a layer and leaves it hanging in the air: whole mountain tops had snow layers
     * floating a few blocks above the ground. After the carvers every layer or cover plant with air directly under it is removed, and so is a
     * whole snow or sand block lying above the ground (the layers can be a full block plus up to seven eighths) with air under it.
     */
    void clearFloatingLayers(ChunkAccess chunk) {
        clearFloatingLayers(chunk, null);
    }

    void clearFloatingLayers(ChunkAccess chunk, StructureGround ground) {
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int seaLevel = getSeaLevel();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int top = TerraColumns.clampSurface(groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel), minY, maxY);
                // from the bottom up: a layer lying on a whole snow or sand block that is removed has air under it once that block is gone
                for (int y = Math.max(minY + 1, top - 2); y <= Math.min(top + 3, maxY - 1); y++) {
                    pos.set(lx, y, lz);
                    BlockState state = chunk.getBlockState(pos);
                    if (state.isAir() || !(isLayerOrCoverPlant(state) || (y > top && isWholeLayerBlock(state)))) {
                        continue;
                    }
                    below.set(lx, y - 1, lz);
                    if (chunk.getBlockState(below).isAir()) {
                        chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), 0);
                    }
                }
            }
        }
    }

    /** The whole block the smooth snow and sand layers lay on top of the ground when the surface is a full block higher (they float over a carved entrance). */
    private static boolean isWholeLayerBlock(BlockState s) {
        return s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND);
    }

    private static boolean isLayerOrCoverPlant(BlockState s) {
        return s.is(Blocks.SNOW) || s.getBlock() instanceof com.ashfall.terrain.block.SandLayerBlock || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.FERN)
                || s.is(Blocks.DANDELION) || s.is(Blocks.AZURE_BLUET);
    }

    private void applySubterraneanBeardifier(ChunkAccess chunk, StructureManager structureManager) {
        if (structureManager == null) {
            return;
        }
        int seaLevel = getSeaLevel();
        SubterraneanBeardifier.Context ctx = SubterraneanBeardifier.collect(
                structureManager, chunk.getPos(), (wx, wz) -> computeHeight(wx, wz, seaLevel));
        if (ctx == null) {
            return;
        }
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        SubterraneanBeardifier.applyToChunk(
                chunk, ctx, terraBiomeSource.getTerrainNoise(), (wx, wz) -> computeHeight(wx, wz, seaLevel), minY, maxY);
    }

    /** Blocks from the ground down that stay solid under and beside water (the same depth as the noise caves keep under low ground). */
    private static final int WATER_ROOF_DEPTH = 24;
    /** How far from a water column (ground under sea level + 3) a carver may not hollow the rock under the ground. */
    private static final int WATER_ROOF_RADIUS = 8;

    /**
     * Which columns of the chunk lie within {@link #WATER_ROOF_RADIUS} blocks of a water column (ground below sea level + 3: sea, river, pond
     * or beach). Heights are read over the chunk and the margin around it (memoised, so the columns of the chunk itself are free).
     */
    boolean[][] nearWaterColumns(int minX, int minZ, int seaLevel) {
        int r = WATER_ROOF_RADIUS;
        int n = 16 + 2 * r;
        boolean[][] wet = new boolean[n][n];
        boolean any = false;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (computeHeight(minX - r + i, minZ - r + j, seaLevel) < seaLevel + 3) {
                    wet[i][j] = true;
                    any = true;
                }
            }
        }
        boolean[][] near = new boolean[16][16];
        if (!any) {
            return near;
        }
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                search:
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (dx * dx + dz * dz <= r * r && wet[lx + r + dx][lz + r + dz]) {
                            near[lx][lz] = true;
                            break search;
                        }
                    }
                }
            }
        }
        return near;
    }

    /**
     * Under a river, sea or pond and beside it the rock is never hollowed near the ground: a vanilla carver (or a noise cave) that cut a canyon or a cavern
     * right beside the water left the 2 refilled blocks of the bed hanging over the hole as a floating shelf with the water running off it. Every air or
     * fluid block from the ground down {@link #WATER_ROOF_DEPTH} blocks becomes stone (deepslate under y 0) again; deeper caves are untouched.
     * Returns whether anything was refilled.
     */
    private boolean refillUnderWater(ChunkAccess chunk, int lx, int lz, int surfaceY, BlockPos.MutableBlockPos pos) {
        int top = Math.min(surfaceY, getMinY() + getGenDepth() - 1);
        int wx = chunk.getPos().getMinBlockX() + lx, wz = chunk.getPos().getMinBlockZ() + lz;
        boolean refilled = false;
        for (int y = Math.max(getMinY() + 5, surfaceY - WATER_ROOF_DEPTH); y <= top; y++) {
            pos.set(lx, y, lz);
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir() || !state.getFluidState().isEmpty()) {
                if (TerraSeabed.isCave(terraBiomeSource, wx, y, wz, surfaceY, getSeaLevel(), getMinY())) {
                    chunk.setBlockState(pos, WATER, 0); // a flooded cave of the sea floor, not a carver's hole
                    continue;
                }
                chunk.setBlockState(pos, y < 0 ? DEEPSLATE : STONE, 0);
                refilled = true;
            }
        }
        return refilled;
    }

    /** The rock put back into a hole of the bed gets the sand, gravel or clay of that bed again, or the carver's hole would show as a plate of bare rock in it. */
    private void coverRefilledBed(TerraColumns.Column column, int wx, int wz, int surfaceY, int seaLevel) {
        if (!column.get(surfaceY + 1).is(Blocks.WATER) || TerraColumns.isNearVolcano(terraBiomeSource.getContinents(), wx, wz)) return;
        TerraSeabed.paint(column, terraBiomeSource.getTerrainNoise(), terraBiomeSource, wx, wz, surfaceY + 1, seaLevel, getMinY());
    }

    /**
     * River, pond and lake banks: a vanilla carver that cuts into the low ground beside the water leaves air at or under the water line (the
     * carved water is drained again by {@link #drainInlandCaves}, which keeps nothing above a bank), so the bank showed dark sunken cells
     * and holes where the river should have reached. In a bank column (ground within 3 blocks of the sea level, water within 3 columns)
     * every air block from the cave floor up to the sea level becomes water again, so the water meets the bank without gaps.
     */
    private void fillBankHoles(ChunkAccess chunk, int lx, int lz, int surfaceY, int seaLevel, BlockPos.MutableBlockPos pos) {
        int wx = chunk.getPos().getMinBlockX() + lx;
        int wz = chunk.getPos().getMinBlockZ() + lz;
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        if (TerraWaterLife.bankRadius(terraBiomeSource, wx, wz, surfaceY, seaLevel, minY, maxY) == 0) {
            return;
        }
        int top = Math.min(seaLevel, surfaceY);
        for (int y = Math.max(minY + 5, surfaceY - 16); y <= top; y++) {
            pos.set(lx, y, lz);
            if (chunk.getBlockState(pos).isAir()) {
                chunk.setBlockState(pos, WATER, 0);
            }
        }
    }

    /**
     * The vanilla carvers ask the vanilla noise router's aquifer what fills a cave, and that router knows nothing about
     * Terra's terrain: it answers "sea-level water" for almost every cave below y=63, even far inland. So after the
     * vanilla carvers, every water block they carved under land (terrain above sea level) turns back into cave air,
     * with no exceptions: a leftover cell of water is a floating block-shaped lake in a ravine. Underground lakes come from {@link TerraCaveField#fluidAt} (floor-up, never floating). Water that other
     * code placed (mountain river channels, ocean floors) is not in the carving mask and stays.
     */
    private void drainInlandCaves(ChunkAccess chunk, TerraSurfaceCarvers.Carved carved, StructureGround ground) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = getMinY();
        int seaLevel = getSeaLevel();
        int maxY = minY + getGenDepth() - 1;
        int[] tops = new int[256];
        java.util.Arrays.fill(tops, Integer.MIN_VALUE);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        carved.forEach((lx, y, lz) -> { // only what was carved: most chunks have little or nothing of it
            int top = tops[lx * 16 + lz];
            if (top == Integer.MIN_VALUE) {
                int surfaceY = groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel);
                // Preserve shallow seabed/riverbed water near the surface, but drain deep aquifer water underneath (e.g. y=-51).
                tops[lx * 16 + lz] = top = Math.min(surfaceY <= seaLevel + 1 ? surfaceY - 3 : surfaceY, maxY);
            }
            if (y <= top && chunk.getBlockState(pos.set(lx, y, lz)).is(Blocks.WATER)) {
                chunk.setBlockState(pos, Blocks.CAVE_AIR.defaultBlockState(), 0);
            }
        });
    }

    /** Caves and Cliffs style caves (entrancesOnly: just the zone SeedGen reproduces, for the parity test) (cheese, spaghetti, noodle, surface entrances, aquifers); the rules are in {@link TerraCaveField}. */
    void carveNoiseCaves(ChunkAccess chunk, long seed, boolean entrancesOnly) {
        carveNoiseCaves(chunk, seed, entrancesOnly, null);
    }

    /**
     * As above; where a structure reaches the chunk the cave depth is measured from the structure-blended ground ({@code ground}), the height the
     * column was really filled to. Measured from the natural height, a village cut 10 blocks into a hill had its caves' 13 block entrance-only
     * zone still up in the removed hill (big caves 3 blocks under the village floor), and the ground lifted beside a village was hollow.
     */
    void carveNoiseCaves(ChunkAccess chunk, long seed, boolean entrancesOnly, StructureGround ground) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int seaLevel = getSeaLevel();
        TerraCaveField field = terraBiomeSource.caveField();
        ChunkColumn column = new ChunkColumn();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int groundY = ground != null ? ground.surfaceAt(lx, lz)
                        : TerraColumns.clampSurface(TerraColumns.rawHeight(terraBiomeSource, wx, wz, seaLevel), minY, maxY);
                TerraColumns.carveCaves(column.at(chunk, lx, lz), field, wx, wz, groundY,
                        groundY, minY, seaLevel, seed,
                        entrancesOnly ? groundY - TerraCaveField.ENTRANCE_DEPTH : minY);
            }
        }
        // Lava tubes of the volcanic caves, once every noise cave of the chunk is carved (their lava checks read it). They stay below the zone
        // SeedGen reproduces, so the entrance-only run (column parity) skips them.
        if (!entrancesOnly && TerraConfig.generateCaveBiomes) {
            TerraLavaTubes.Cache tubes = new TerraLavaTubes.Cache();
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    TerraLavaTubes.carve(column.at(chunk, lx, lz), chunk, terraBiomeSource, field, tubes, minX + lx, minZ + lz, minY, maxY, seaLevel);
                }
            }
        }
        // The glacier caves; of the far terrain only the shafts that open at the surface
        if (TerraConfig.generateCaveBiomes && TerraConfig.generateIceCaverns) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    TerraIceCaverns.carve(column.at(chunk, lx, lz), terraBiomeSource, minX + lx, minZ + lz, minY, entrancesOnly);
                }
            }
        }
        // The vibrant caverns; all of them lie below what the far terrain shows, also where a structure lowered the ground
        if (!entrancesOnly && TerraConfig.generateCaveBiomes && TerraConfig.generateVibrantCaverns) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int highest = ground != null ? ground.surfaceAt(lx, lz) - TerraCaveField.ENTRANCE_DEPTH - 1 : maxY;
                    TerraVibrantCaverns.carve(column.at(chunk, lx, lz), terraBiomeSource, minX + lx, minZ + lz, minY, highest);
                }
            }
        }
        // The halls of the Ribben caves, deep below all of these
        if (!entrancesOnly && TerraConfig.generateCaveBiomes && TerraConfig.generateRibbenCaves && terraBiomeSource.ribbenCaves().isPresent()) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int highest = ground != null ? ground.surfaceAt(lx, lz) - TerraCaveField.ENTRANCE_DEPTH - 1 : maxY;
                    TerraRibbenCaverns.carve(column.at(chunk, lx, lz), terraBiomeSource, minX + lx, minZ + lz, highest);
                }
            }
        }
        // The big sulfur caverns, closed as well
        if (!entrancesOnly && terraBiomeSource.sulfurOn()) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int highest = ground != null ? ground.surfaceAt(lx, lz) - TerraCaveField.ENTRANCE_DEPTH - 1 : maxY;
                    TerraSulfurCaverns.carve(column.at(chunk, lx, lz), terraBiomeSource, minX + lx, minZ + lz, minY, highest);
                }
            }
        }
    }

    /** A column whose blocks go straight into the sections: for whole blocks that become other whole blocks, which no height map notices. */
    private static final class FarColumn implements TerraColumns.Column {
        private final net.minecraft.world.level.chunk.LevelChunkSection[] sections;
        private final int minY;
        private int lx;
        private int lz;

        FarColumn(ChunkAccess chunk) {
            this.sections = chunk.getSections();
            this.minY = chunk.getMinY();
        }

        FarColumn at(int lx, int lz) {
            this.lx = lx;
            this.lz = lz;
            return this;
        }

        @Override
        public BlockState get(int y) {
            int i = y - this.minY >> 4;
            return i < 0 || i >= this.sections.length ? TerraColumns.AIR : this.sections[i].getBlockState(this.lx, y & 15, this.lz);
        }

        @Override
        public void set(int y, BlockState state) {
            int i = y - this.minY >> 4;
            if (i >= 0 && i < this.sections.length) this.sections[i].setBlockState(this.lx, y & 15, this.lz, state, false);
        }
    }

    private static final class ChunkColumn implements TerraColumns.Column {
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private ChunkAccess chunk;
        private int lx;
        private int lz;

        ChunkColumn at(ChunkAccess chunk, int lx, int lz) {
            this.chunk = chunk;
            this.lx = lx;
            this.lz = lz;
            return this;
        }

        @Override
        public BlockState get(int y) {
            this.pos.set(this.lx, y, this.lz);
            return this.chunk.getBlockState(this.pos);
        }

        @Override
        public void set(int y, BlockState state) {
            this.pos.set(this.lx, y, this.lz);
            this.chunk.setBlockState(this.pos, state, 0);
        }
    }

    /** Rivers that run into a mountain range go underground (the rules are in {@link TerraColumns#carveMountainRiver}). */
    void carveMountainRivers(ChunkAccess chunk) {
        carveMountainRivers(chunk, null);
    }

    void carveMountainRivers(ChunkAccess chunk, StructureGround ground) {
        if (!TerraConfig.generateMountainRiverTunnels) return;
        NoiseGenerator noise = terraBiomeSource.getTerrainNoise();
        ContinentalNoise continents = terraBiomeSource.getContinents();
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        if (terraBiomeSource.onOwnLand(minX + 8, minZ + 8)) return; // glaciers, or red rivers, instead
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        ChunkColumn column = new ChunkColumn();

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                TerraRivers.Sample river = TerraRivers.at(noise, continents, wx, wz);
                if (river.tunnel() <= 0.03f || river.bank() >= TerraColumns.MOUNTAIN_RIVER_REACH) continue; // most columns: no need for the height
                int surfaceY = TerraColumns.clampSurface(groundAt(ground, lx, lz, wx, wz, seaLevel), minY, maxY);
                TerraColumns.carveMountainRiver(column.at(chunk, lx, lz), noise, continents, wx, wz, surfaceY, seaLevel);
            }
        }
    }

    /** The surface step without a level, so a chunk can be built from just the seed (the rules are in {@link TerraColumns#paintSurface}). */
    public void buildSurface(long seed, ChunkAccess chunk) {
        buildSurface(seed, List.of(), chunk);
    }

    /** The surface rules of one chunk with the structure foundations {@code structureRegions} applied (split out of the above for tests). */
    void buildSurface(long seed, List<StructureTerrainBlender.FootprintRegion> structureRegions, ChunkAccess chunk) {
        terraBiomeSource.initForSeed(seed);
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        ChunkColumn column = new ChunkColumn();

        // Pass 1: read every column's height and slope off the heightmaps BEFORE anything is painted. Painting can
        // add blocks above the ground (snow layers), which would otherwise leak into the neighbouring columns' slopes
        // and make the real chunk differ from what SeedGen computes column by column.
        int[] tops = new int[256];
        int[] slopes = new int[256];
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int topY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz);
                tops[lx * 16 + lz] = topY;
                if (topY <= minY) continue;

                int selfH = topY - 1;
                int hL = lx > 0 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx - 1, lz) - 1
                        : effectiveNeighborHeight(wx - 1, wz, minY, maxY, seaLevel, structureRegions);
                int hR = lx < 15 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx + 1, lz) - 1
                        : effectiveNeighborHeight(wx + 1, wz, minY, maxY, seaLevel, structureRegions);
                int hD = lz > 0 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz - 1) - 1
                        : effectiveNeighborHeight(wx, wz - 1, minY, maxY, seaLevel, structureRegions);
                int hU = lz < 15 ? chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, lx, lz + 1) - 1
                        : effectiveNeighborHeight(wx, wz + 1, minY, maxY, seaLevel, structureRegions);
                int maxDiff = TerraColumns.maxDiff(selfH, hL, hR, hD, hU);
                boolean inStructureBlend = !structureRegions.isEmpty()
                        && StructureTerrainBlender.blendColumn(
                                wx, wz, computeHeight(wx, wz, seaLevel), minY, maxY, structureRegions).blendWeight() > 0.15;
                slopes[lx * 16 + lz] = (inStructureBlend && maxDiff <= 3) ? 1 : maxDiff;
            }
        }

        // Pass 2: paint (the smooth sand and snow layers read the ground with the structure foundations applied, see GroundField)
        TerraColumns.setGroundField(structureRegions.isEmpty() ? null : structureGroundField(structureRegions, minY, maxY, seaLevel));
        try {
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int topY = tops[lx * 16 + lz];
                if (topY <= minY) continue;
                int wx = minX + lx;
                int wz = minZ + lz;
                TerraColumns.paintSurface(column.at(chunk, lx, lz), terraBiomeSource, terraBiomeSource.getBiomeAtBlock(wx, wz), wx, wz, topY,
                        slopes[lx * 16 + lz], seaLevel, minY);
                // soft pond, lake and river beds and banks: the same rule SeedGen applies to its columns (shared, so the LODs match)
                // same ground height SeedGen uses (no structures there); a village plateau's levelled ground where one reaches the chunk
                int groundY = effectiveNeighborHeight(wx, wz, minY, maxY, seaLevel, structureRegions);
                TerraWaterLife.applyEdges(column.at(chunk, lx, lz), terraBiomeSource, terraBiomeSource.getBiomeAtBlock(wx, wz), wx, wz,
                        groundY, seaLevel, minY, maxY);
            }
        }
        } finally {
            TerraColumns.setGroundField(null);
        }
    }

    /** The natural height blended with the structure foundations, with its fraction, as the terrain was filled (memoised: the layers ask for the same columns often). */
    private TerraColumns.GroundField structureGroundField(List<StructureTerrainBlender.FootprintRegion> regions, int minY, int maxY, int seaLevel) {
        return TerraColumns.structureGroundField(terraBiomeSource, regions, minY, maxY, seaLevel);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        vanillaDelegate.get().spawnOriginalMobs(level);
        // archipelago islands and islets: their biome has no land animals, so give them a first herd by climate
        ChunkPos center = level.getCenter();
        terraBiomeSource.initForSeed(level.getSeed());
        TerraIslandWildlife.populateChunk(level, center, terraBiomeSource, getSeaLevel(),
                RandomSource.create(level.getSeed() ^ (center.x() * 6364136223846793005L + center.z() * 1442695040888963407L)));
    }

    @Override
    public net.minecraft.util.random.WeightedList<net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData> getMobsAt(
            net.minecraft.world.level.Level level, StructureManager structureManager, net.minecraft.world.entity.MobCategory category, BlockPos pos) {
        var base = super.getMobsAt(level, structureManager, category, pos);
        if (category == net.minecraft.world.entity.MobCategory.CREATURE && base.isEmpty()) {
            var island = TerraIslandWildlife.spawnersAt(terraBiomeSource, level.getBiome(pos), pos);
            if (island != null) return island;
        }
        return base;
    }

    @Override
    public int getGenDepth() {
        return settings.get().value().noiseSettings().height();
    }

    /** The terrain fill of one chunk with the structure foundations {@code structureRegions} applied (split out of {@link #buildTerrain} for tests). */
    void fillTerrainChunk(ChunkAccess chunk, List<StructureTerrainBlender.FootprintRegion> structureRegions) {
        {
            ChunkPos chunkPos = chunk.getPos();
            int minX = chunkPos.getMinBlockX();
            int minZ = chunkPos.getMinBlockZ();
            int minY = getMinY();
            int maxY = minY + getGenDepth() - 1;
            int seaLevel = getSeaLevel();

            int[] surface = new int[256];
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int wx = minX + lx;
                    int wz = minZ + lz;
                    int surfaceY = TerraColumns.clampSurface(computeHeight(wx, wz, seaLevel), minY, maxY);

                    // Smoothly blend structure foundations & hillside skirts without creating rectangular monoliths
                    if (!structureRegions.isEmpty()) {
                        surfaceY = StructureTerrainBlender.blendColumn(
                                wx, wz, surfaceY, minY, maxY, structureRegions).surfaceY();
                    }
                    surface[lz << 4 | lx] = surfaceY;
                }
            }
            TerraFill.fill(chunk, surface, minY, seaLevel);
        }
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        decorate(level, chunk, structureManager, false, 0);
    }

    /**
     * The decoration a real chunk gets, minus everything that only fills caves: the structures and features of every vanilla step and the Terra populators in
     * their real order with their real random sequence, so what stands on the ground comes out block for block as in a real chunk. Noviux SeedGen runs it on an
     * in-memory copy of the ground to draw the far terrain exactly. The ground must still be plain stone where the rock layers go: the caller lays them afterwards
     * ({@link TerraRockLayers#applyColumn}), as they come after the plants in a real chunk too.
     *
     * @param lowestSeen the lowest ground of the 3 x 3 chunks around: what only changes rock further down is left out ({@link TerraBuriedFeatures})
     */
    public void decorateSurface(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, int lowestSeen) {
        ChunkPos pos = chunk.getPos();
        int fromX = pos.getMinBlockX() - 17, toX = pos.getMaxBlockX() + 17, fromZ = pos.getMinBlockZ() - 17, toZ = pos.getMaxBlockZ() + 17;
        int sea = getSeaLevel();
        // a cliff at the very edge of those chunks is seen from the ones behind it
        for (int i = 0; i <= toX - fromX; i++) {
            lowestSeen = Math.min(lowestSeen, Math.min(computeHeight(fromX + i, fromZ, sea), computeHeight(fromX + i, toZ, sea)));
            lowestSeen = Math.min(lowestSeen, Math.min(computeHeight(fromX, fromZ + i, sea), computeHeight(toX, fromZ + i, sea)));
        }
        decorate(level, chunk, structureManager, true, lowestSeen);
    }

    private final java.util.function.Supplier<List<net.minecraft.world.level.biome.FeatureSorter.StepFeatureData>> featureSteps = com.google.common.base.Suppliers.memoize(
            () -> net.minecraft.world.level.biome.FeatureSorter.buildFeaturesPerStep(List.copyOf(getBiomeSource().possibleBiomes()),
                    b -> getBiomeGenerationSettings(b).features(), true));
    private final TerraBuriedFeatures buriedFeatures = new TerraBuriedFeatures(this);
    /** the structures by decoration step, in registry order (the index in the step seeds the random), as vanilla groups them for every chunk */
    private volatile Map<Integer, List<Structure>> structureSteps;

    /**
     * Vanilla's {@code ChunkGenerator.applyBiomeDecoration} for far terrain: every step in the same order, the structures of a step before its features, every
     * structure and feature with the seed the real chunk gives it. The one difference is that a feature which fails is left out and named in the log, instead of
     * taking the chunk with it.
     */
    private void applyVanillaSurfaceFeatures(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, int lowestSeen) {
        ChunkPos chunkPos = chunk.getPos();
        net.minecraft.core.SectionPos sectionPos = net.minecraft.core.SectionPos.of(chunkPos, level.getMinSectionY());
        BlockPos origin = sectionPos.origin();
        List<net.minecraft.world.level.biome.FeatureSorter.StepFeatureData> steps = featureSteps.get();
        net.minecraft.world.level.levelgen.WorldgenRandom random = new net.minecraft.world.level.levelgen.WorldgenRandom(
                new net.minecraft.world.level.levelgen.XoroshiroRandomSource(0L));
        long decorationSeed = random.setDecorationSeed(level.getSeed(), origin.getX(), origin.getZ());
        java.util.Set<Holder<Biome>> present = new it.unimi.dsi.fastutil.objects.ObjectArraySet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                present.addAll(biomesIn(level.getChunk(chunkPos.x() + dx, chunkPos.z() + dz)));
            }
        }
        present.retainAll(getBiomeSource().possibleBiomes());
        boolean anyStructure = structureManager.shouldGenerateStructures() && GameStructures.anyIn(chunk);
        Map<Integer, List<Structure>> structures = anyStructure ? structureSteps(level) : Map.of();
        int stepCount = Math.max(GenerationStep.Decoration.values().length, steps.size());
        for (int k = 0; k < stepCount; k++) {
            List<Structure> ofStep = structures.get(k);
            if (ofStep != null) {
                for (int index = 0; index < ofStep.size(); index++) {
                    Structure structure = ofStep.get(index);
                    if (chunk.getReferencesForStructure(structure).isEmpty()) continue; // nothing to place, and the random is seeded anew for the next one
                    random.setFeatureSeed(decorationSeed, index, k);
                    guarded(true, "structure " + level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(structure), () -> structureManager.startsForStructure(chunkPos.x(), chunkPos.z(), structure)
                            .forEach(start -> {
                                synchronized (start) { // a template piece keeps the box it is placed into: the game places one chunk at a time, far terrain does not
                                    start.placeInChunk(level, structureManager, this, random, writableArea(chunk), chunkPos);
                                }
                            }));
                }
            }
            if (k >= steps.size() || k == GenerationStep.Decoration.UNDERGROUND_DECORATION.ordinal()) continue; // that step only fills caves
            it.unimi.dsi.fastutil.ints.IntSet indices = new it.unimi.dsi.fastutil.ints.IntArraySet();
            net.minecraft.world.level.biome.FeatureSorter.StepFeatureData data = steps.get(k);
            for (Holder<Biome> biome : present) {
                List<net.minecraft.core.HolderSet<net.minecraft.world.level.levelgen.placement.PlacedFeature>> perStep = getBiomeGenerationSettings(biome).features();
                if (k < perStep.size()) {
                    perStep.get(k).stream().map(Holder::value).forEach(f -> indices.add(data.indexMapping().applyAsInt(f)));
                }
            }
            int[] sorted = indices.toIntArray();
            java.util.Arrays.sort(sorted);
            for (int index : sorted) {
                net.minecraft.world.level.levelgen.placement.PlacedFeature feature = data.features().get(index);
                if (buriedFeatures.reach(feature) < lowestSeen - TerraBuriedFeatures.MARGIN) continue; // every feature has a random of its own, so the next one does not notice
                random.setFeatureSeed(decorationSeed, index, k);
                long started = FEATURE_TIMES == null ? 0L : System.nanoTime();
                try {
                    buriedFeatures.place(feature, level, random, origin);
                } catch (RuntimeException | StackOverflowError | LinkageError e) {
                    tellFailure("feature " + level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE).getKey(feature), e);
                }
                if (FEATURE_TIMES != null) {
                    String id = k + " " + level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE).getKey(feature);
                    FEATURE_TIMES.computeIfAbsent(id, i -> new java.util.concurrent.atomic.LongAdder()).add(System.nanoTime() - started);
                }
            }
        }
    }

    /** the biomes of the chunks far terrain is decorating around: nine chunks ask for the biomes of each */
    private static final java.util.concurrent.ConcurrentMap<ChunkAccess, java.util.Set<Holder<Biome>>> BIOMES_IN =
            new com.google.common.collect.MapMaker().weakKeys().makeMap();

    private static java.util.Set<Holder<Biome>> biomesIn(ChunkAccess chunk) {
        java.util.Set<Holder<Biome>> known = BIOMES_IN.get(chunk);
        if (known == null) {
            java.util.Set<Holder<Biome>> found = new it.unimi.dsi.fastutil.objects.ObjectArraySet<>();
            net.minecraft.world.level.chunk.PalettedContainerRO<Holder<Biome>> last = null;
            for (net.minecraft.world.level.chunk.LevelChunkSection section : chunk.getSections()) {
                net.minecraft.world.level.chunk.PalettedContainerRO<Holder<Biome>> biomes = section.getBiomes();
                if (biomes == last) continue; // sections of far terrain may share one biome container per chunk
                last = biomes;
                if (biomes.bitsPerEntry() == 0) {
                    found.add(biomes.get(0, 0, 0));
                } else {
                    biomes.getAll(found::add);
                }
            }
            known = found;
            BIOMES_IN.put(chunk, known);
        }
        return known;
    }

    /** nanoseconds per surface feature and pass, only kept with -Dterra.featureTimes=true (diagnosis of far terrain speed) */
    public static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.LongAdder> FEATURE_TIMES =
            Boolean.getBoolean("terra.featureTimes") ? new java.util.concurrent.ConcurrentHashMap<>() : null;

    private Map<Integer, List<Structure>> structureSteps(WorldGenLevel level) {
        Map<Integer, List<Structure>> known = structureSteps;
        if (known == null) {
            known = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).stream().collect(java.util.stream.Collectors.groupingBy(s -> s.step().ordinal()));
            structureSteps = known;
        }
        return known;
    }

    /** the part of the world a chunk's structures may write to: the chunk itself, like vanilla's {@code getWritableArea} */
    private static BoundingBox writableArea(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        return new BoundingBox(pos.getMinBlockX(), chunk.getMinY() + 1, pos.getMinBlockZ(), pos.getMaxBlockX(), chunk.getMaxY(), pos.getMaxBlockZ());
    }

    private static final java.util.Set<String> GUARD_LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** One populator of the decoration; the surface variant (made for far terrain drawn in memory) skips a pass that fails instead of losing the whole chunk. */
    private static void guarded(boolean surfaceOnly, String what, Runnable pass) {
        if (!surfaceOnly) {
            pass.run();
            return;
        }
        long started = FEATURE_TIMES == null ? 0L : System.nanoTime();
        try {
            pass.run();
        } catch (RuntimeException | StackOverflowError | LinkageError e) {
            tellFailure(what, e);
        }
        if (FEATURE_TIMES != null) FEATURE_TIMES.computeIfAbsent(what, i -> new java.util.concurrent.atomic.LongAdder()).add(System.nanoTime() - started);
    }

    /** the things that could not be placed in far terrain so far, with the reason */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> FAILURES = new java.util.concurrent.ConcurrentHashMap<>();

    /** What far terrain lacks because it failed in memory (name to reason); empty when everything was placed. */
    public static Map<String, String> surfaceFailures() {
        return Map.copyOf(FAILURES);
    }

    private static void tellFailure(String what, Throwable e) {
        if (FAILURES.size() >= 200 || FAILURES.putIfAbsent(what, e.toString()) != null) return;
        if (GUARD_LOGGED.size() < 12 && GUARD_LOGGED.add(what)) {
            LOGGER.warn("Terra: {} failed in memory; it is left out of the far terrain", what, e);
        }
    }

    private void decorate(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, boolean surfaceOnly, int lowestSeen) {
        TerraWorldgenContext before = TerraWorldgenContext.begin(level, terraBiomeSource);
        try {
            decorateNow(level, chunk, structureManager, surfaceOnly, lowestSeen);
        } finally {
            TerraWorldgenContext.end(before);
        }
    }

    private void decorateNow(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, boolean surfaceOnly, int lowestSeen) {
        terraBiomeSource.initForSeed(level.getSeed());
        // the game's freeze_top_layer feature overwrites every snow layer with a one-layer snow: remember the smooth snow of the surface rules, put it back below
        int minX0 = chunk.getPos().getMinBlockX();
        int minZ0 = chunk.getPos().getMinBlockZ();
        int sea0 = getSeaLevel();
        int minY0 = getMinY();
        int maxY0 = minY0 + getGenDepth() - 1;
        StructureGround ground0 = structureGround(chunk.getPos(), structureManager);
        TerraSnowCleanup.Layers snowLayers = TerraSnowCleanup.remember(chunk,
                i -> ground0 != null ? ground0.surface()[i] : TerraColumns.clampSurface(computeHeight(minX0 + (i >> 4), minZ0 + (i & 15), sea0), minY0, maxY0));
        // the freeze feature of a neighbouring cold biome would freeze the leads between the pack ice and snow on the floes: undone below
        TerraIce.Surface seaIce = TerraIce.rememberSurface(chunk, terraBiomeSource, sea0);
        // The Arctic has rules of its own: none of the land passes below know its ground, and its snow lies where the surface rules put it
        boolean arctic = terraBiomeSource.inArctic(minX0 + 8, minZ0 + 8);
        boolean acidic = !arctic && terraBiomeSource.inAcidicPlain(minX0 + 8, minZ0 + 8); // so has the Acidic Plain
        boolean ordinary = !arctic && !acidic;
        int[] arcticTops = arctic ? TerraSnowCleanup.tops(chunk) : null;
        // the rocks of the hills and the landmarks between them: before the biomes' own trees and plants, which then grow round them
        List<TerraSnowCleanup.RockTop> rockTops = new ArrayList<>();
        if (!arctic) guarded(surfaceOnly, "TerraRockHills.populate", () -> rockTops.addAll(TerraRockHills.populate(level, chunk.getPos(), terraBiomeSource, structureManager, sea0)));
        if (ordinary) guarded(surfaceOnly, "TerraHighlandRocks.populate", () -> TerraHighlandRocks.populate(level, chunk.getPos(), terraBiomeSource, structureManager, sea0));
        try {
            if (surfaceOnly) {
                applyVanillaSurfaceFeatures(level, chunk, structureManager, lowestSeen);
            } else {
                super.applyBiomeDecoration(level, chunk, structureManager);
            }
        } catch (RuntimeException e) {
            if (!messageContains(e, "asking a region for a chunk out of bound")) {
                throw e;
            }
            // GregTechCEu's ore mixin (tail of this method) was aborted by the out-of-region lookup: place its veins now.
            TerraGtOres.placeVeinsFallback(this, level, chunk, e);
        }
        TerraSnowCleanup.restore(chunk, snowLayers);
        TerraSnowCleanup.restoreRocks(chunk, rockTops);
        // the freeze pass runs over a whole chunk whatever its biomes: undo its snow where the biome is not snowed at that height
        TerraSnowCleanup.stripOffSeasonSnow(level, chunk.getPos(), terraBiomeSource, sea0);
        TerraIce.restoreSurface(chunk, seaIce);
        if (arctic) TerraSnowCleanup.dropNewSnow(chunk, arcticTops);

        ChunkPos chunkPos = chunk.getPos();
        TerraTreeDiagnostics.check(level, chunkPos, "biome features");
        RandomSource rand = RandomSource.create(level.getSeed() ^ (chunkPos.x() * 341873128712L + chunkPos.z() * 132897987541L));
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();

        if (arctic) {
            guarded(surfaceOnly, "TerraArcticLife.populateChunk", () -> TerraArcticLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));
        } else if (acidic) {
            guarded(surfaceOnly, "TerraRibbenLife.populateChunk", () -> TerraRibbenLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel));
        } else {
            // Sand Swept Savanna landmarks (red mesas, arches, spires, desert rocks): before the trees, which then stand on their tops too
            guarded(surfaceOnly, "TerraSandSwept.populateLandmarks", () -> TerraSandSwept.populateLandmarks(level, chunkPos, terraBiomeSource, structureManager, seaLevel));
            // Wisconsin Dells: river basins between banded sandstone walls with pillars in the water
            TerraDells.populateLandmarks(level, chunkPos, terraBiomeSource, seaLevel);

            // The vents of the hot springs' geysers (their cones, pools and bands are part of the terrain)
            TerraHotSprings.populateVents(level, chunkPos, terraBiomeSource, seaLevel);

            // Custom Terra procedural trees & rocky forest outcrops
            guarded(surfaceOnly, "TerraTrees.populateChunk", () -> TerraTrees.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));
            TerraTreeDiagnostics.check(level, chunkPos, "Terra trees");

            // Reeds, seagrass and lily pads along rivers
            guarded(surfaceOnly, "TerraRiverLife.populateChunk", () -> TerraRiverLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Sugar cane patches standing in warm and temperate shallows
            guarded(surfaceOnly, "TerraReeds.populateChunk", () -> TerraReeds.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Living ponds, lakes and rivers: lily pad meadows, shallows plants, softened muddy mossy banks with foliage
            guarded(surfaceOnly, "TerraWaterLife.populateChunk", () -> TerraWaterLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));
        }

        // Life on the sea floor: coral reefs, kelp forests, meadows, anemones, soft corals, vents, and what hangs under the pack ice
        guarded(surfaceOnly, "TerraSeaLife.populateChunk", () -> TerraSeaLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel));

        if (ordinary) {
            // Fallen logs on forest floors (after RTG's DecoFallenTree)
            guarded(surfaceOnly, "TerraFallenTrees.populateChunk", () -> TerraFallenTrees.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Noise-patch flower fields (after RTG's DecoFlowersRTG)
            guarded(surfaceOnly, "TerraFlowerFields.populateChunk", () -> TerraFlowerFields.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Wild land plants (buttercup, yarrow, heather, lavender, sedge, foxglove, fireweed, cattail)
            guarded(surfaceOnly, "TerraWildPlants.populateChunk", () -> TerraWildPlants.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));
            guarded(surfaceOnly, "TerraWildPlants.populateShallows", () -> TerraWildPlants.populateShallows(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Grass, flowers, shrubs and Dynamic Trees bushes on archipelago islands and islets (their biome features leave them bare)
            guarded(surfaceOnly, "TerraIslandLife.populateChunk", () -> TerraIslandLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Shrubs, bushes and low green on the soil of the Rocky Ridges skerry coast
            guarded(surfaceOnly, "TerraRockyRidgesLife.populateChunk", () -> TerraRockyRidgesLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Dead bushes, cacti, acacia undergrowth and fallen rock of the Sand Swept Savanna
            TerraSandSwept.populateLife(level, chunkPos, terraBiomeSource, seaLevel, rand);

            // Grass, white flowers, shrubs and the cacti of the basins of the Highland Savanna
            TerraHighlandsGround.populateLife(level, chunkPos, terraBiomeSource, seaLevel);

            // Forest floor undergrowth (grass, ferns, woodland flowers, mushrooms, berry bushes)
            guarded(surfaceOnly, "TerraForestFloor.populateChunk", () -> TerraForestFloor.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));

            // Alpine plants, shrubs and moss on and around mountain ranges
            if (TerraConfig.enableMountainLife) {
                guarded(surfaceOnly, "TerraMountainLife.populateChunk", () -> TerraMountainLife.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, rand));
            }
        }

        // a random of its own: far terrain, which leaves out the caves below, gets the same geysers
        RandomSource geysers = RandomSource.create(level.getSeed() ^ (chunkPos.x() * 341873128712L + chunkPos.z() * 132897987541L) ^ 0x6765797365724CL);
        if (surfaceOnly) {
            if (TerraConfig.enableVillageSmeltery) guarded(true, "TerraVillageSmeltery.populateChunk", () -> TerraVillageSmeltery.populateChunk(level, chunkPos, structureManager));
            if (TerraConfig.generateCaveBiomes) {
                guarded(true, "TerraIceCaverns.skin", () -> TerraIceCaverns.skin(level, chunkPos, terraBiomeSource, true));
                guarded(true, "TerraIceDressing.populateChunk", () -> TerraIceDressing.populateChunk(level, chunkPos, terraBiomeSource, structureManager, true));
            }
            if (ordinary) guarded(true, "TerraGeysers.populateChunk", () -> TerraGeysers.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, geysers));
        } else { // the caves
            // Lush cave and dripstone cave blocks, placed directly so they do not depend on vanilla's biome feature pipeline
            TerraCaveDecor.populateChunk(level, this, chunkPos, terraBiomeSource, structureManager, rand);

            // TFC-style rock provinces and strata, after every ore vein is in place
            TerraRockLayers.populateChunk(level, chunkPos, terraBiomeSource);

            // Walls, floors and decorations of the caves (before the formations and slabs, which use them): Terra's own cave biomes, then every ordinary cave with them
            if (TerraConfig.generateCaveBiomes) {
                TerraLavaTubes.sealOpenLava(level, chunkPos, terraBiomeSource, getMinY(), getMinY() + getGenDepth() - 1, seaLevel);
                TerraIceCaverns.skin(level, chunkPos, terraBiomeSource, false);
                if (TerraConfig.generateVibrantCaverns) TerraVibrantCaverns.skin(level, chunkPos, terraBiomeSource);
                if (TerraConfig.generateRibbenCaves) TerraRibbenCaverns.fill(level, chunkPos, terraBiomeSource);
                if (terraBiomeSource.sulfurOn()) TerraSulfurCaverns.skin(level, chunkPos, terraBiomeSource);
                TerraCaveBiomes.populateChunk(level, chunkPos, terraBiomeSource, structureManager, rand);
                if (TerraConfig.dressRockCaves) TerraCaveLife.populateChunk(level, chunkPos, terraBiomeSource, structureManager);
                TerraIceDressing.populateChunk(level, chunkPos, terraBiomeSource, structureManager, false);
                if (TerraConfig.generateRibbenCaves) TerraRibbenDressing.populateChunk(level, chunkPos, terraBiomeSource);
            }

            // Tinkers' Construct smeltery beside every village blacksmith (skipped when Tinkers' Construct is absent)
            if (TerraConfig.enableVillageSmeltery) {
                TerraVillageSmeltery.populateChunk(level, chunkPos, structureManager);
            }

            // Stalactites, stalagmites and columns in the stone of the caves (before the slabs, which then smooth floors and ceilings)
            if (TerraConfig.generateCaveFormations) {
                TerraCaveFormations.populateChunk(level, chunkPos, structureManager, rand);
            }

            // Half slabs on the steps of cave floors and ceilings (underground only)
            TerraCaveSlabsGen.populateChunk(level, chunkPos, rand);
            // Glow berry vines and dripleaves of the lush caves and the vibrant caverns, on the finished roofs and floors
            TerraLushLife.populateChunk(level, chunkPos, terraBiomeSource, structureManager);
            if (TerraConfig.generateCaveBiomes && TerraConfig.dressRockCaves) TerraCaveLife.fringes(level, chunkPos);
            if (TerraConfig.generateCaveBiomes && TerraConfig.generateRibbenCaves) TerraRibbenDressing.fringes(level, chunkPos);


            // Geysers and hot springs on volcanic ground
            if (ordinary) TerraGeysers.populateChunk(level, chunkPos, terraBiomeSource, seaLevel, geysers);

            // Underground water lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLakes)
            if (TerraConfig.generateUndergroundLakes && TerraConfig.generateCaveFluids && rand.nextInt(12) == 0) {
                BlockPos pocketPos = new BlockPos(minX + 4 + rand.nextInt(8), 12 + rand.nextInt(36), minZ + 4 + rand.nextInt(8));
                if (!GameStructures.anyAt(structureManager, pocketPos)) {
                    placeSmallPocket(level, pocketPos, WATER, rand);
                }
            }

            // Underground lava lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLavaLakes)
            if (TerraConfig.generateUndergroundLavaLakes && TerraConfig.generateCaveFluids && rand.nextInt(18) == 0) {
                BlockPos pocketPos = new BlockPos(minX + 4 + rand.nextInt(8), -48 + rand.nextInt(44), minZ + 4 + rand.nextInt(8));
                if (!GameStructures.anyAt(structureManager, pocketPos)) {
                    placeSmallPocket(level, pocketPos, LAVA, rand);
                }
            }

            // Sealed underground oil deposits (GregTech's gtceu:oil), about one per TerraConfig.undergroundOilChance chunks
            if (TerraConfig.generateUndergroundOil) {
                BlockPos oilProbe = new BlockPos(minX + 8, 0, minZ + 8);
                TerraOilDeposits.populateChunk(level, chunkPos, rand, TerraConfig.undergroundOilChance,
                        GameStructures.anyAt(structureManager, oilProbe));
            }

            // Extra emeralds in mountain biomes (GT:NH 2.9 SettingsConfig.generateEmeralds)
            if (TerraConfig.generateEmeralds) {
                Holder<Biome> centerBiome = terraBiomeSource.getBiomeAtBlock(minX + 8, minZ + 8);
                boolean emeraldRange = centerBiome.unwrapKey().map(k -> k.identifier().toString().equals("ashfall_terrain:emerald_mountains")).orElse(false);
                if (emeraldRange || centerBiome.is(Biomes.JAGGED_PEAKS) || centerBiome.is(Biomes.STONY_PEAKS) || centerBiome.is(Biomes.WINDSWEPT_HILLS)) {
                    int count = (emeraldRange ? 6 : 3) + rand.nextInt(5); // Emerald Mountains are rich in emerald ore
                    for (int i = 0; i < count; i++) {
                        int ex = minX + rand.nextInt(16);
                        int ez = minZ + rand.nextInt(16);
                        int ey = 4 + rand.nextInt(48);
                        BlockPos ePos = new BlockPos(ex, ey, ez);
                        if (level.getBlockState(ePos).is(Blocks.STONE)) {
                            level.setBlock(ePos, Blocks.EMERALD_ORE.defaultBlockState(), 2);
                        }
                    }
                }
            }

        }

        // Last pass: no pockets of air inside the sea (carvers, features and structures can leave them)
        floodSeaAir(level, chunkPos, seaLevel);
        TerraTreeDiagnostics.check(level, chunkPos, "before the sweeps");

        // Whatever placed them (Terra, Dynamic Trees, biome features), trees must stand on soil and not on snowy peaks
        TerraTreeGuard.sweep(level, chunkPos, seaLevel);

        // Very last: drop leaf clumps that float with no trunk, branch or ground under them (orphaned crowns)
        TerraLeafSweep.sweep(level, chunkPos);
        TerraDynamicRoots.sweep(level, chunkPos);//the root soil and surface roots of trees the passes above removed

        // Two-block plants whose other half or ground a pass above took away (tree trunk over the bottom half, then removed): no floating tall grass
        TerraTallPlantSweep.sweep(level, chunkPos);

        // And the snow layers that were lying on removed trees or crowns (or anything else that is gone): no snow floating in the air
        TerraSnowCleanup.dropUnsupported(level, chunkPos);
        // Then the snow on the crowns, over this chunk and its ring, so a tree that crosses a chunk border is covered whole
        TerraSnowCleanup.coverCanopies(level, chunkPos, level.getMinY(), (level.getMaxY() + 1), terraBiomeSource, getSeaLevel());
    }

    /**
     * Turns every air block above the sea floor and up to the sea level (inclusive: Terra's sea surface is the block at
     * {@code seaLevel}) into water, so oceans and rivers have no holes and no one-block-lower rectangles. Ocean monuments
     * (whose water boxes put air back at sea level) and carvers are what leave them.
     */
    private static void floodSeaAir(WorldGenLevel level, ChunkPos chunkPos, int seaLevel) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = minX + lx;
                int z = minZ + lz;
                int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z); // first free block above the floor
                if (floor >= seaLevel) continue;
                // only columns that really hold open water just under the sea surface
                if (!level.getBlockState(pos.set(x, seaLevel - 1, z)).is(Blocks.WATER)) continue;
                for (int y = floor; y <= seaLevel; y++) {
                    pos.set(x, y, z);
                    if (level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, WATER, 2);
                    }
                }
            }
        }
    }

    private static boolean messageContains(Throwable t, String text) {
        for (int i = 0; t != null && i < 8; i++, t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains(text)) return true;
        }
        return false;
    }

    private void placeSmallPocket(WorldGenLevel level, BlockPos center, BlockState fluid, RandomSource rand) {
        int rx = 2 + rand.nextInt(2);
        int rz = 2 + rand.nextInt(2);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -rx; dx <= rx; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -rz; dz <= rz; dz++) {
                    if ((dx * dx) / (float) (rx * rx) + (dz * dz) / (float) (rz * rz) + (dy * dy) <= 1.0f) {
                        p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                        if (!level.getBlockState(p).isAir()) {
                            level.setBlock(p, dy > 0 ? Blocks.AIR.defaultBlockState() : fluid, 2);
                        }
                    }
                }
            }
        }
    }

    @Override
    public CompletableFuture<ChunkAccess> createStructures(
            net.minecraft.core.HolderGetter.Provider registries,
            ChunkGeneratorStructureState structureState,
            StructureManager structureManager,
            ChunkAccess chunk,
            StructureTemplateManager templateManager,
            net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {
        return super.createStructures(registries, structureState, structureManager, chunk, templateManager, dimension).thenApply(made -> {
            judgeStructures(structureManager.registryAccess(), made);
            return made;
        });
    }

    /** Takes the structures back that do not fit Terra's ground, and levels the villages that do. */
    private void judgeStructures(RegistryAccess registries, ChunkAccess chunk) {
        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (starts.isEmpty()) return;
        Registry<Structure> structureRegistry = registries.lookupOrThrow(Registries.STRUCTURE);

        int seaLevel = getSeaLevel();
        ChunkPos chunkPos = chunk.getPos();
        int centerX = chunkPos.getMiddleBlockX();
        int centerZ = chunkPos.getMiddleBlockZ();

        for (Map.Entry<Structure, StructureStart> entry : List.copyOf(starts.entrySet())) {
            Structure structure = entry.getKey();
            StructureStart start = entry.getValue();
            if (start == null) continue;

            Holder<Structure> holder = structureRegistry.wrapAsHolder(structure);
            Identifier id = structureRegistry.getKey(structure);
            boolean isVillage = holder.is(StructureTags.VILLAGE)
                    || (id != null && id.getPath().contains("village"));
            boolean isMineshaft = holder.is(StructureTags.MINESHAFT)
                    || (id != null && id.getPath().contains("mineshaft"));
            boolean isOutpost = id != null
                    && (id.getPath().equals("pillager_outpost")
                    || id.getPath().contains("pillager_outpost")
                    || id.getPath().endsWith("_outpost"));
            boolean isMansion = id != null
                    && (id.getPath().equals("mansion")
                    || id.getPath().contains("mansion"));

            if (isMineshaft && !TerraConfig.generateMineshafts) {
                dropStart(chunk, structure);
                continue;
            }

            if (isVillage) {
                if (!TerraConfig.generateVillages || !isFlatDryGroundForVillage(centerX, centerZ, seaLevel)) {
                    dropStart(chunk, structure);
                    logRejected(id, chunkPos, "village site (water, coast or steep ground)");
                } else {
                    levelVillage(start);
                }
            } else if (isOutpost) {
                if (!isSuitableGroundForOutpost(centerX, centerZ, seaLevel)
                        || !StructureTerrainBlender.areOutpostPiecesGrounded(
                                start, (x, z) -> computeHeight(x, z, seaLevel), seaLevel)) {
                    dropStart(chunk, structure);
                    logRejected(id, chunkPos, "outpost site (water, coast or steep ground)");
                }
            } else if (isMansion) {
                if (!isSuitableGroundForMansion(start, seaLevel)) {
                    dropStart(chunk, structure);
                    logRejected(id, chunkPos, "mansion site (water, coast or steep ground)");
                }
            } else if (id != null && id.getPath().contains("monument")) {
                // Monuments stand on the sea floor, which lies anywhere between 12 and 90 blocks down: only where the water covers their roof.
                int roof = start.getPieces().stream().mapToInt(piece -> piece.getBoundingBox().maxY()).max().orElse(seaLevel);
                if (roof > seaLevel - 2) {
                    dropStart(chunk, structure);
                    logRejected(id, chunkPos, "monument site (sea too shallow for its height)");
                }
            }
        }
    }

    /**
     * Vanilla references a structure from every chunk its box (grown by 12 blocks for structures with a terrain adjustment) touches, and a
     * chunk only blends the structures it references. A village's levelled ground and its skirt reach further than that
     * ({@link StructureTerrainBlender#VILLAGE_REACH}), so villages are also referenced from the chunks in a wider margin: otherwise the skirt
     * stopped at the first chunk border outside the 12 blocks and left a straight step or wall in the ground around the village.
     */
    @Override
    public void createReferences(WorldGenLevel level, StructureManager structureManager, ChunkAccess chunk) {
        super.createReferences(level, structureManager, chunk);
        Registry<Structure> structureRegistry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        ChunkPos pos = chunk.getPos();
        int minX = pos.getMinBlockX();
        int minZ = pos.getMinBlockZ();
        for (int cx = pos.x() - 8; cx <= pos.x() + 8; cx++) {
            for (int cz = pos.z() - 8; cz <= pos.z() + 8; cz++) {
                long origin = ChunkPos.pack(cx, cz);
                for (StructureStart start : level.getChunk(cx, cz).getAllStarts().values()) {
                    if (start.getStructure().terrainAdaptation() == net.minecraft.world.level.levelgen.structure.TerrainAdjustment.NONE
                            || !StructureTerrainBlender.isVillage(structureRegistry, start.getStructure())) {
                        continue;
                    }
                    BoundingBox box = start.getBoundingBox();
                    if (box.intersects(minX, minZ, minX + 15, minZ + 15)) {
                        continue; // vanilla already referenced it
                    }
                    if (box.inflatedBy(StructureTerrainBlender.VILLAGE_REFERENCE_MARGIN).intersects(minX, minZ, minX + 15, minZ + 15)) {
                        structureManager.addReferenceForStructure(start.getStructure(), origin, chunk);
                    }
                }
            }
        }
    }

    private static void dropStart(ChunkAccess chunk, Structure structure) {
        Map<Structure, StructureStart> kept = new java.util.HashMap<>(chunk.getAllStarts());
        kept.remove(structure);
        chunk.setAllStarts(kept);
    }

    private static void logRejected(Identifier id, ChunkPos chunkPos, String reason) {
        if (TerraConfig.enableWorldgenDiagnostics) {
            LOGGER.info("Terra: dropped {} start at chunk {}: {}", id, chunkPos, reason);
        }
    }

    private int effectiveNeighborHeight(
            int wx,
            int wz,
            int minY,
            int maxY,
            int seaLevel,
            List<StructureTerrainBlender.FootprintRegion> structureRegions) {
        int baseH = Math.max(minY + 5, Math.min(maxY - 4, computeHeight(wx, wz, seaLevel)));
        if (structureRegions.isEmpty()) {
            return baseH;
        }
        return StructureTerrainBlender.blendColumn(wx, wz, baseH, minY, maxY, structureRegions).surfaceY();
    }

    boolean isSuitableGroundForMansion(StructureStart start, int seaLevel) {
        BoundingBox box = start.getBoundingBox();
        int minX = box.minX() - 8;
        int maxX = box.maxX() + 8;
        int minZ = box.minZ() - 8;
        int maxZ = box.maxZ() + 8;

        ContinentalNoise continents = terraBiomeSource.getContinents();
        if (continents != null) {
            for (int x = minX; x <= maxX; x += 16) {
                for (int z = minZ; z <= maxZ; z += 16) {
                    float coastDist = continents.getValue(
                            x + TerraConfig.landmassOffsetX,
                            z + TerraConfig.landmassOffsetZ);
                    if (coastDist < 16.0f) {
                        return false;
                    }
                }
            }
        }

        return StructureTerrainBlender.isFootprintFlatDryGround(
                minX, maxX, minZ, maxZ,
                (x, z) -> computeHeight(x, z, seaLevel),
                seaLevel, 8, 18);
    }

    boolean isSuitableGroundForOutpost(int centerX, int centerZ, int seaLevel) {
        ContinentalNoise continents = terraBiomeSource.getContinents();
        int coreMinH = Integer.MAX_VALUE;
        int coreMaxH = Integer.MIN_VALUE;
        int fullMinH = Integer.MAX_VALUE;
        int fullMaxH = Integer.MIN_VALUE;

        // Allow hills and mountain plateaus, but keep outposts out of rivers, oceans, and sheer cliffs.
        for (int dx = -20; dx <= 20; dx += 10) {
            for (int dz = -20; dz <= 20; dz += 10) {
                int sx = centerX + dx;
                int sz = centerZ + dz;
                if (continents != null) {
                    float coastDist = continents.getValue(
                            sx + TerraConfig.landmassOffsetX,
                            sz + TerraConfig.landmassOffsetZ);
                    if (coastDist < 16.0f) {
                        return false;
                    }
                }
                int h = computeHeight(sx, sz, seaLevel);
                if (h < seaLevel + 1) {
                    return false;
                }
                if (h < fullMinH) fullMinH = h;
                if (h > fullMaxH) fullMaxH = h;
                if (fullMaxH - fullMinH > 22) {
                    return false;
                }
                if (Math.abs(dx) <= 10 && Math.abs(dz) <= 10) {
                    if (h < coreMinH) coreMinH = h;
                    if (h > coreMaxH) coreMaxH = h;
                    if (coreMaxH - coreMinH > 12) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Most height difference (blocks) allowed across the 48x48 area around a village origin. The village is levelled
     * afterwards ({@link #levelVillage}), so this only keeps it off cliffs and steep mountain sides.
     */
    private static final int VILLAGE_MAX_RELIEF = 20;

    boolean isFlatDryGroundForVillage(int centerX, int centerZ, int seaLevel) {
        ContinentalNoise continents = terraBiomeSource.getContinents();
        int minH = Integer.MAX_VALUE;
        int maxH = Integer.MIN_VALUE;
        int wet = 0;

        // Sample a 3x3 grid covering a 48x48 area around the village origin. The origin itself must be dry land; up to two
        // of the other eight samples may be water (a river or a bay), because the village is levelled over them afterwards.
        for (int dx = -24; dx <= 24; dx += 24) {
            for (int dz = -24; dz <= 24; dz += 24) {
                int sx = centerX + dx;
                int sz = centerZ + dz;
                boolean center = dx == 0 && dz == 0;
                boolean nearCoast = false;
                if (continents != null) {
                    float coastDist = continents.getValue(
                            sx + TerraConfig.landmassOffsetX,
                            sz + TerraConfig.landmassOffsetZ);
                    nearCoast = coastDist < 8.0f;
                }
                int h = computeHeight(sx, sz, seaLevel);
                if (nearCoast || h < seaLevel + 1) {
                    if (center || ++wet > 2) {
                        return false;
                    }
                    continue;
                }
                if (h < minH) minH = h;
                if (h > maxH) maxH = h;
                if (maxH - minH > VILLAGE_MAX_RELIEF) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Puts every piece of a village on one ground level (the median of the pieces' levels), so houses and streets
     * sit side by side on flat ground. The terrain under and between the pieces is levelled to the same height in
     * {@link StructureTerrainBlender} (it flattens every column near a village piece to that level), so nothing floats
     * and nothing is buried. Run once, when the village start is created.
     */
    private static void levelVillage(StructureStart start) {
        List<StructurePiece> pieces = start.getPieces();
        int ground = StructureTerrainBlender.villageGroundLevel(pieces);
        for (StructurePiece piece : pieces) {
            int dy = ground - StructureTerrainBlender.pieceGroundLevel(piece);
            if (dy != 0) {
                piece.move(0, dy, 0);
            }
        }
    }

    @Override
    public int getSeaLevel() {
        return settings.get().value().seaLevel();
    }

    @Override
    public int getMinY() {
        return settings.get().value().noiseSettings().minY();
    }

    /** The height the game asks structures and spawns to start from: the ground itself, as it was in 1.20.1 (not the block over it, which 26.4's own generators answer). */
    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor level, RandomState randomState) {
        int surfaceY = computeHeight(x, z, getSeaLevel());
        if (types == Heightmap.Types.WORLD_SURFACE_WG || types == Heightmap.Types.WORLD_SURFACE) {
            return Math.max(Math.max(surfaceY, getSeaLevel()), terraBiomeSource.springWaterAt(x, z, getSeaLevel()));
        }
        return surfaceY;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        int minY = getMinY();
        int height = getGenDepth();
        int seaLevel = getSeaLevel();
        int surfaceY = computeHeight(x, z, seaLevel);
        int waterY = Math.max(seaLevel, terraBiomeSource.springWaterAt(x, z, seaLevel));
        NoiseColumn column = new NoiseColumn(minY, height);
        int top = Math.min(minY + height - 1, Math.max(surfaceY, waterY));
        for (int y = minY; y <= top; y++) {
            if (y <= surfaceY) column.setSolid(y);
            else column.setFluid(y, WATER);
        }
        return column;
    }

    @Override
    public void addDebugScreenInfo(java.util.function.BiConsumer<String, String> info, RandomState randomState, BlockPos pos,
            net.minecraft.world.level.levelgen.densityfunction.SamplerContext context) {
        info.accept("Terra continental", String.valueOf(terraBiomeSource.isContinental()));
        ContinentalNoise continents = terraBiomeSource.getContinents();
        if (continents != null) {
            float dist = continents.getValue(pos.getX() + TerraConfig.landmassOffsetX, pos.getZ() + TerraConfig.landmassOffsetZ);
            info.accept("Terra coast distance", String.format(java.util.Locale.ROOT, "%.1f", dist));
        }
    }

    private int computeHeight(int wx, int wz, int seaLevel) {
        return TerraColumns.rawHeight(terraBiomeSource, wx, wz, seaLevel);
    }
}
