package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.ProtoChunk;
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

import novigen.config.NovigenConfig;
import novigen.util.ContinentalNoise;
import novigen.util.NoiseGenerator;

/**
 * 1.20.1 ChunkGenerator implementing Novigen's realistic continental, island,
 * mountain, river, and volcano terrain heightfield and surface generation.
 */
public class NovigenChunkGenerator extends ChunkGenerator {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static final Codec<NovigenChunkGenerator> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            NovigenBiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.novigenBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.configuredSettings),
            Codec.BOOL.optionalFieldOf("deeper", false).forGetter(g -> g.deeperWorld)
    ).apply(instance, NovigenChunkGenerator::new));

    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();

    private final NovigenBiomeSource novigenBiomeSource;
    /** The settings as the world's data names them (what the codec writes back). */
    private final Holder<NoiseGeneratorSettings> configuredSettings;
    /** The settings the generator really uses: the same, with the world 32 blocks deeper and 192 taller (see {@link #deeper}). */
    private final Holder<NoiseGeneratorSettings> settings;
    private final NoiseBasedChunkGenerator vanillaDelegate;

    /** The overworld reaches this far down (vanilla: -64); the dimension type novigen:overworld has the same minimum. */
    public static final int WORLD_MIN_Y = -96;
    /** The overworld is this many blocks tall (vanilla: 384); min y -96 + 608 = top at y 512, so blocks reach y 511. Must be a multiple of 16. */
    public static final int WORLD_HEIGHT = 608;

    /**
     * Vanilla's overworld settings with the world deeper and taller (min y -96, height {@link #WORLD_HEIGHT}, top y 512), everything else (router,
     * surface rule, sea level) unchanged. Settings that do not start at -64 are left alone.
     */
    static Holder<NoiseGeneratorSettings> deeper(Holder<NoiseGeneratorSettings> in) {
        NoiseGeneratorSettings s = in.value();
        if (s.noiseSettings().minY() != -64) return in;
        var ns = s.noiseSettings();
        var deep = net.minecraft.world.level.levelgen.NoiseSettings.create(WORLD_MIN_Y, WORLD_HEIGHT, ns.noiseSizeHorizontal(), ns.noiseSizeVertical());
        return Holder.direct(new NoiseGeneratorSettings(deep, s.defaultBlock(), s.defaultFluid(), s.noiseRouter(), s.surfaceRule(),
                s.spawnTarget(), s.seaLevel(), s.disableMobGeneration(), s.isAquifersEnabled(), s.oreVeinsEnabled(), s.useLegacyRandomSource()));
    }

    /** True for worlds made with dimension type novigen:overworld (min y -96); older worlds keep their -64. */
    private final boolean deeperWorld;

    public NovigenChunkGenerator(NovigenBiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings) {
        this(biomeSource, settings, false);
    }

    public NovigenChunkGenerator(NovigenBiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings, boolean deeper) {
        super(biomeSource);
        this.deeperWorld = deeper;
        this.novigenBiomeSource = biomeSource;
        this.configuredSettings = settings;
        this.settings = deeper ? deeper(settings) : settings;
        this.vanillaDelegate = new NoiseBasedChunkGenerator(biomeSource, this.settings);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public NovigenBiomeSource getNovigenBiomeSource() {
        return novigenBiomeSource;
    }

    @Override
    public void applyCarvers(
            WorldGenRegion level,
            long seed,
            RandomState randomState,
            BiomeManager biomeManager,
            StructureManager structureManager,
            ChunkAccess chunk,
            GenerationStep.Carving carving) {
        novigenBiomeSource.initForSeed(seed);
        // the real ground of the chunk: a village plateau lifts or cuts the natural height, and every cave rule below must measure from it
        StructureGround ground = structureGround(chunk.getPos(), structureManager);
        carve(seed, chunk, ground, carving, false,
                () -> vanillaDelegate.applyCarvers(level, seed, randomState, biomeManager, structureManager, chunk, carving));
        applySubterraneanBeardifier(chunk, structureManager);
        clearFloatingLayers(chunk, ground);
    }

    private volatile NovigenSurfaceCarvers surfaceCarvers;

    /** how far under the lowest ground of a chunk the game's ravines and caves are followed for far terrain; no ravine is deeper */
    private static final int SURFACE_CARVE_DEPTH = 64;

    /**
     * The carver step of a chunk of far terrain: what {@link #applyCarvers} does to everything that can be seen from outside (ravines, cave mouths, mountain river
     * tunnels), without the caves that are closed in rock deeper down.
     *
     * @param chunk   the filled and painted ground ({@link NovigenColumns#buildColumn}, not finished)
     * @param regions the structure foundations that reach the chunk
     */
    public void carveSurface(long seed, RandomState randomState, RegistryAccess access, BiomeManager biomeManager, List<StructureTerrainBlender.FootprintRegion> regions, ProtoChunk chunk) {
        novigenBiomeSource.initForSeed(seed);
        NovigenSurfaceCarvers carvers = surfaceCarvers;
        if (carvers == null || !carvers.isFor(seed, randomState)) {
            surfaceCarvers = carvers = new NovigenSurfaceCarvers(this, vanillaDelegate, novigenBiomeSource, seed, randomState, access);
        }
        StructureGround ground = structureGround(chunk.getPos(), regions);
        int lowest = Integer.MAX_VALUE;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                lowest = Math.min(lowest, groundAt(ground, lx, lz, chunk.getPos().getMinBlockX() + lx, chunk.getPos().getMinBlockZ() + lz, getSeaLevel()));
            }
        }
        NovigenSurfaceCarvers used = carvers;
        int from = lowest - SURFACE_CARVE_DEPTH;
        carve(seed, chunk, ground, GenerationStep.Carving.AIR, true, () -> used.carve(chunk, biomeManager, from));
        clearFloatingLayers(chunk, ground);
    }

    /** The carver step both share; {@code surfaceOnly} keeps Novigen's own caves to the zone under the surface. */
    private void carve(long seed, ChunkAccess chunk, StructureGround ground, GenerationStep.Carving carving, boolean surfaceOnly, Runnable vanillaCarvers) {
        if (NovigenConfig.generateCaves) {
            BlockState[][] roof = snapshotStructureRoof(chunk, ground);
            vanillaCarvers.run();
            drainInlandCaves(chunk, carving, seed, ground);
            if (carving == GenerationStep.Carving.AIR) {
                carveNoiseCaves(chunk, seed, surfaceOnly, ground);
            }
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
                                chunk.setBlockState(pos, WATER, false);
                            }
                        }
                        for (int y = Math.max(getMinY() + 5, surfaceY - 1); y <= surfaceY; y++) {
                            pos.set(lx, y, lz);
                            if (chunk.getBlockState(pos).isAir()) {
                                chunk.setBlockState(pos, y < 0 ? DEEPSLATE : STONE, false);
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
        if (carving == GenerationStep.Carving.AIR) {
            carveMountainRivers(chunk, ground);
        }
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
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nb = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                pos.set(lx, seaLevel, lz);
                if (!chunk.getBlockState(pos).is(Blocks.WATER)) continue; // a dry column: nothing to seal
                for (int y = seaLevel; y >= minY; y--) {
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
            chunk.setBlockState(pos, water ? WATER : y < 0 ? DEEPSLATE : STONE, false);
        }
    }

    /**
     * The ground height of every column of a chunk with the structure foundations applied (above all the village plateau, which cuts hills
     * down and fills hollows by up to ~20 blocks), and how much rock must stay solid under it ({@link NovigenBiomeSource#caveRoof}).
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

    /** As above, from already collected structure regions (the same blend {@link #fillFromNoise} applies, so the heights match the filled terrain). */
    StructureGround structureGround(ChunkPos chunkPos, List<StructureTerrainBlender.FootprintRegion> regions) {
        if (novigenBiomeSource.springsReach(chunkPos.getMinBlockX(), chunkPos.getMinBlockZ(), 16, 16, getSeaLevel())) return groundAndRoof(chunkPos, regions);
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        if (regions.isEmpty() && !novigenBiomeSource.ownLandReaches(minX, minZ, 16, 16) && !novigenBiomeSource.highlandReaches(minX, minZ)) {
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
                int base = NovigenColumns.clampSurface(computeHeight(wx, wz, seaLevel), minY, maxY);
                int y = StructureTerrainBlender.blendColumn(wx, wz, base, minY, maxY, regions).surfaceY();
                surface[lx * 16 + lz] = y;
                roof[lx * 16 + lz] = novigenBiomeSource.wholeRoof(wx, wz, y, regions);
                any |= y != base || roof[lx * 16 + lz] > 0;
            }
        }
        return any ? new StructureGround(surface, roof) : null;
    }

    /** The column's real ground height: the structure-blended one where a structure reaches the chunk, else the natural height. */
    private int groundAt(StructureGround ground, int lx, int lz, int wx, int wz, int seaLevel) {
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
        if (!novigenBiomeSource.springsReach(minX, minZ, 16, 16, seaLevel)) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int water = novigenBiomeSource.springWaterAt(minX + lx, minZ + lz, seaLevel);
                for (int y = groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel) + 1; y <= water; y++) {
                    if (isAirOrFluid(chunk.getBlockState(pos.set(lx, y, lz)))) chunk.setBlockState(pos, WATER, false);
                }
            }
        }
    }

    private static boolean isAirOrFluid(BlockState s) {
        return s.isAir() || s.is(Blocks.WATER) || s.is(Blocks.LAVA);
    }

    /**
     * Puts the rock under village pieces back where a carver (vanilla's caves and canyons, Novigen's noise caves) hollowed it: the vanilla noise
     * router keeps its caves away from structures through the beard, but Novigen carves after the terrain is filled, so the levelled village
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
                        chunk.setBlockState(pos, was, false);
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
                int top = NovigenColumns.clampSurface(groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel), minY, maxY);
                // from the bottom up: a layer lying on a whole snow or sand block that is removed has air under it once that block is gone
                for (int y = Math.max(minY + 1, top - 2); y <= Math.min(top + 3, maxY - 1); y++) {
                    pos.set(lx, y, lz);
                    BlockState state = chunk.getBlockState(pos);
                    if (state.isAir() || !(isLayerOrCoverPlant(state) || (y > top && isWholeLayerBlock(state)))) {
                        continue;
                    }
                    below.set(lx, y - 1, lz);
                    if (chunk.getBlockState(below).isAir()) {
                        chunk.setBlockState(pos, Blocks.AIR.defaultBlockState(), false);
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
        return s.is(Blocks.SNOW) || s.getBlock() instanceof novigen.block.SandLayerBlock || s.is(Blocks.GRASS) || s.is(Blocks.FERN)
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
                chunk, ctx, novigenBiomeSource.getTerrainNoise(), (wx, wz) -> computeHeight(wx, wz, seaLevel), minY, maxY);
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
                if (NovigenSeabed.isCave(novigenBiomeSource, wx, y, wz, surfaceY, getSeaLevel(), getMinY())) {
                    chunk.setBlockState(pos, WATER, false); // a flooded cave of the sea floor, not a carver's hole
                    continue;
                }
                chunk.setBlockState(pos, y < 0 ? DEEPSLATE : STONE, false);
                refilled = true;
            }
        }
        return refilled;
    }

    /** The rock put back into a hole of the bed gets the sand, gravel or clay of that bed again, or the carver's hole would show as a plate of bare rock in it. */
    private void coverRefilledBed(NovigenColumns.Column column, int wx, int wz, int surfaceY, int seaLevel) {
        if (!column.get(surfaceY + 1).is(Blocks.WATER) || NovigenColumns.isNearVolcano(novigenBiomeSource.getContinents(), wx, wz)) return;
        NovigenSeabed.paint(column, novigenBiomeSource.getTerrainNoise(), novigenBiomeSource, wx, wz, surfaceY + 1, seaLevel, getMinY());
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
        if (NovigenWaterLife.bankRadius(novigenBiomeSource, wx, wz, surfaceY, seaLevel, minY, maxY) == 0) {
            return;
        }
        int top = Math.min(seaLevel, surfaceY);
        for (int y = Math.max(minY + 5, surfaceY - 16); y <= top; y++) {
            pos.set(lx, y, lz);
            if (chunk.getBlockState(pos).isAir()) {
                chunk.setBlockState(pos, WATER, false);
            }
        }
    }

    /**
     * The vanilla carvers ask the vanilla noise router's aquifer what fills a cave, and that router knows nothing about
     * Novigen's terrain: it answers "sea-level water" for almost every cave below y=63, even far inland. So after the
     * vanilla carvers, every water block they carved under land (terrain above sea level) turns back into cave air,
     * with no exceptions: a leftover cell of water is a floating block-shaped lake in a ravine. Underground lakes come from {@link NovigenCaveField#fluidAt} (floor-up, never floating). Water that other
     * code placed (mountain river channels, ocean floors) is not in the carving mask and stays.
     */
    private void drainInlandCaves(ChunkAccess chunk, GenerationStep.Carving carving, long seed, StructureGround ground) {
        if (!(chunk instanceof ProtoChunk proto)) {
            return;
        }
        CarvingMask mask = proto.getCarvingMask(carving);
        if (mask == null) {
            return;
        }
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = getMinY();
        int seaLevel = getSeaLevel();
        int maxY = minY + getGenDepth() - 1;
        int[] tops = new int[256];
        java.util.Arrays.fill(tops, Integer.MIN_VALUE);
        mask.stream(chunkPos).forEach(pos -> { // only what was carved: most chunks have little or nothing of it
            int lx = pos.getX() & 15;
            int lz = pos.getZ() & 15;
            int top = tops[lx * 16 + lz];
            if (top == Integer.MIN_VALUE) {
                int surfaceY = groundAt(ground, lx, lz, minX + lx, minZ + lz, seaLevel);
                // Preserve shallow seabed/riverbed water near the surface, but drain deep aquifer water underneath (e.g. y=-51).
                tops[lx * 16 + lz] = top = Math.min(surfaceY <= seaLevel + 1 ? surfaceY - 3 : surfaceY, maxY);
            }
            if (pos.getY() <= top && chunk.getBlockState(pos).is(Blocks.WATER)) {
                chunk.setBlockState(pos, Blocks.CAVE_AIR.defaultBlockState(), false);
            }
        });
    }

    /** Caves and Cliffs style caves (entrancesOnly: just the zone SeedGen reproduces, for the parity test) (cheese, spaghetti, noodle, surface entrances, aquifers); the rules are in {@link NovigenCaveField}. */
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
        NovigenCaveField field = novigenBiomeSource.caveField();
        ChunkColumn column = new ChunkColumn();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int groundY = ground != null ? ground.surfaceAt(lx, lz)
                        : NovigenColumns.clampSurface(NovigenColumns.rawHeight(novigenBiomeSource, wx, wz, seaLevel), minY, maxY);
                NovigenColumns.carveCaves(column.at(chunk, lx, lz), field, wx, wz, groundY,
                        groundY, minY, seaLevel, seed,
                        entrancesOnly ? groundY - NovigenCaveField.ENTRANCE_DEPTH : minY);
            }
        }
        // Lava tubes of the volcanic caves, once every noise cave of the chunk is carved (their lava checks read it). They stay below the zone
        // SeedGen reproduces, so the entrance-only run (column parity) skips them.
        if (!entrancesOnly && NovigenConfig.generateCaveBiomes) {
            NovigenLavaTubes.Cache tubes = new NovigenLavaTubes.Cache();
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    NovigenLavaTubes.carve(column.at(chunk, lx, lz), chunk, novigenBiomeSource, field, tubes, minX + lx, minZ + lz, minY, maxY, seaLevel);
                }
            }
        }
        // The glacier caves; of the far terrain only the shafts that open at the surface
        if (NovigenConfig.generateCaveBiomes && NovigenConfig.generateIceCaverns) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    NovigenIceCaverns.carve(column.at(chunk, lx, lz), novigenBiomeSource, minX + lx, minZ + lz, minY, entrancesOnly);
                }
            }
        }
        // The vibrant caverns; all of them lie below what the far terrain shows, also where a structure lowered the ground
        if (!entrancesOnly && NovigenConfig.generateCaveBiomes && NovigenConfig.generateVibrantCaverns) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int highest = ground != null ? ground.surfaceAt(lx, lz) - NovigenCaveField.ENTRANCE_DEPTH - 1 : maxY;
                    NovigenVibrantCaverns.carve(column.at(chunk, lx, lz), novigenBiomeSource, minX + lx, minZ + lz, minY, highest);
                }
            }
        }
        // The halls of the Ribben caves, deep below all of these
        if (!entrancesOnly && NovigenConfig.generateCaveBiomes && NovigenConfig.generateRibbenCaves && novigenBiomeSource.ribbenCaves().isPresent()) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int highest = ground != null ? ground.surfaceAt(lx, lz) - NovigenCaveField.ENTRANCE_DEPTH - 1 : maxY;
                    NovigenRibbenCaverns.carve(column.at(chunk, lx, lz), novigenBiomeSource, minX + lx, minZ + lz, highest);
                }
            }
        }
        // The big sulfur caverns, closed as well
        if (!entrancesOnly && novigenBiomeSource.sulfurOn()) {
            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int highest = ground != null ? ground.surfaceAt(lx, lz) - NovigenCaveField.ENTRANCE_DEPTH - 1 : maxY;
                    NovigenSulfurCaverns.carve(column.at(chunk, lx, lz), novigenBiomeSource, minX + lx, minZ + lz, minY, highest);
                }
            }
        }
    }

    private static final class ChunkColumn implements NovigenColumns.Column {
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
            this.chunk.setBlockState(this.pos, state, false);
        }
    }

    /** Rivers that run into a mountain range go underground (the rules are in {@link NovigenColumns#carveMountainRiver}). */
    void carveMountainRivers(ChunkAccess chunk) {
        carveMountainRivers(chunk, null);
    }

    void carveMountainRivers(ChunkAccess chunk, StructureGround ground) {
        if (!NovigenConfig.generateMountainRiverTunnels) return;
        NoiseGenerator noise = novigenBiomeSource.getTerrainNoise();
        ContinentalNoise continents = novigenBiomeSource.getContinents();
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        if (novigenBiomeSource.onOwnLand(minX + 8, minZ + 8)) return; // glaciers, or red rivers, instead
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        ChunkColumn column = new ChunkColumn();

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                NovigenRivers.Sample river = NovigenRivers.at(noise, continents, wx, wz);
                if (river.tunnel() <= 0.03f || river.bank() >= NovigenColumns.MOUNTAIN_RIVER_REACH) continue; // most columns: no need for the height
                int surfaceY = NovigenColumns.clampSurface(groundAt(ground, lx, lz, wx, wz, seaLevel), minY, maxY);
                NovigenColumns.carveMountainRiver(column.at(chunk, lx, lz), noise, continents, wx, wz, surfaceY, seaLevel);
            }
        }
    }

    @Override
    public void buildSurface(
            WorldGenRegion level,
            StructureManager structureManager,
            RandomState randomState,
            ChunkAccess chunk) {
        buildSurface(level.getSeed(), structureManager, chunk);
    }

    /** The surface step without a level, so a chunk can be built from just the seed (the rules are in {@link NovigenColumns#paintSurface}). */
    public void buildSurface(long seed, ChunkAccess chunk) {
        buildSurface(seed, (StructureManager) null, chunk);
    }

    private void buildSurface(long seed, StructureManager structureManager, ChunkAccess chunk) {
        buildSurface(seed, structureManager == null ? List.of() : StructureTerrainBlender.collectRegions(structureManager, chunk.getPos()), chunk);
    }

    /** The surface rules of one chunk with the structure foundations {@code structureRegions} applied (split out of the above for tests). */
    void buildSurface(long seed, List<StructureTerrainBlender.FootprintRegion> structureRegions, ChunkAccess chunk) {
        novigenBiomeSource.initForSeed(seed);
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
                int maxDiff = NovigenColumns.maxDiff(selfH, hL, hR, hD, hU);
                boolean inStructureBlend = !structureRegions.isEmpty()
                        && StructureTerrainBlender.blendColumn(
                                wx, wz, computeHeight(wx, wz, seaLevel), minY, maxY, structureRegions).blendWeight() > 0.15;
                slopes[lx * 16 + lz] = (inStructureBlend && maxDiff <= 3) ? 1 : maxDiff;
            }
        }

        // Pass 2: paint (the smooth sand and snow layers read the ground with the structure foundations applied, see GroundField)
        NovigenColumns.setGroundField(structureRegions.isEmpty() ? null : structureGroundField(structureRegions, minY, maxY, seaLevel));
        try {
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int topY = tops[lx * 16 + lz];
                if (topY <= minY) continue;
                int wx = minX + lx;
                int wz = minZ + lz;
                NovigenColumns.paintSurface(column.at(chunk, lx, lz), novigenBiomeSource, novigenBiomeSource.getBiomeAtBlock(wx, wz), wx, wz, topY,
                        slopes[lx * 16 + lz], seaLevel, minY);
                // soft pond, lake and river beds and banks: the same rule SeedGen applies to its columns (shared, so the LODs match)
                // same ground height SeedGen uses (no structures there); a village plateau's levelled ground where one reaches the chunk
                int groundY = effectiveNeighborHeight(wx, wz, minY, maxY, seaLevel, structureRegions);
                NovigenWaterLife.applyEdges(column.at(chunk, lx, lz), novigenBiomeSource, novigenBiomeSource.getBiomeAtBlock(wx, wz), wx, wz,
                        groundY, seaLevel, minY, maxY);
            }
        }
        } finally {
            NovigenColumns.setGroundField(null);
        }
    }

    /** The natural height blended with the structure foundations, with its fraction, as the terrain was filled (memoised: the layers ask for the same columns often). */
    private NovigenColumns.GroundField structureGroundField(List<StructureTerrainBlender.FootprintRegion> regions, int minY, int maxY, int seaLevel) {
        return NovigenColumns.structureGroundField(novigenBiomeSource, regions, minY, maxY, seaLevel);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        vanillaDelegate.spawnOriginalMobs(level);
        // archipelago islands and islets: their biome has no land animals, so give them a first herd by climate
        ChunkPos center = level.getCenter();
        novigenBiomeSource.initForSeed(level.getSeed());
        NovigenIslandWildlife.populateChunk(level, center, novigenBiomeSource, getSeaLevel(),
                RandomSource.create(level.getSeed() ^ (center.x * 6364136223846793005L + center.z * 1442695040888963407L)));
    }

    @Override
    public net.minecraft.util.random.WeightedRandomList<net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData> getMobsAt(
            Holder<Biome> biome, StructureManager structureManager, net.minecraft.world.entity.MobCategory category, BlockPos pos) {
        var base = super.getMobsAt(biome, structureManager, category, pos);
        if (category == net.minecraft.world.entity.MobCategory.CREATURE && base.isEmpty()) {
            var island = NovigenIslandWildlife.spawnersAt(novigenBiomeSource, biome, pos);
            if (island != null) return island;
        }
        return base;
    }

    @Override
    public int getGenDepth() {
        return settings.value().noiseSettings().height();
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(
            Executor executor,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            ChunkAccess chunk) {
        return CompletableFuture.supplyAsync(() -> {
            fillTerrainChunk(chunk, StructureTerrainBlender.collectRegions(structureManager, chunk.getPos()));
            return chunk;
        }, fillExecutor(executor));
    }

    /** The terrain fill of one chunk with the structure foundations {@code structureRegions} applied (split out of {@link #fillFromNoise} for tests). */
    void fillTerrainChunk(ChunkAccess chunk, List<StructureTerrainBlender.FootprintRegion> structureRegions) {
        {
            ChunkPos chunkPos = chunk.getPos();
            int minX = chunkPos.getMinBlockX();
            int minZ = chunkPos.getMinBlockZ();
            int minY = getMinY();
            int maxY = minY + getGenDepth() - 1;
            int seaLevel = getSeaLevel();

            ChunkColumn column = new ChunkColumn();
            Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
            Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);

            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int wx = minX + lx;
                    int wz = minZ + lz;
                    int surfaceY = NovigenColumns.clampSurface(computeHeight(wx, wz, seaLevel), minY, maxY);

                    // Smoothly blend structure foundations & hillside skirts without creating rectangular monoliths
                    if (!structureRegions.isEmpty()) {
                        surfaceY = StructureTerrainBlender.blendColumn(
                                wx, wz, surfaceY, minY, maxY, structureRegions).surfaceY();
                    }

                    NovigenColumns.fillTerrain(column.at(chunk, lx, lz), wx, wz, surfaceY, minY, seaLevel);

                    oceanFloor.update(lx, surfaceY, lz, STONE);
                    worldSurface.update(lx, Math.max(surfaceY, seaLevel), lz, surfaceY < seaLevel ? WATER : STONE);
                }
            }
        }
    }

    /**
     * Where the terrain fill runs. The executor vanilla passes in leads to the one worldgen mailbox, which builds one chunk after the other
     * (while it also runs surface, carvers and features), so like vanilla's own noise generator the fill goes to the background pool instead
     * and chunks are filled side by side. Only when the call comes from that pool: a caller on its own thread (SeedGen's workers, a chunk
     * system with its own threads, tests) keeps the executor it chose.
     */
    static Executor fillExecutor(Executor requested) {
        ExecutorService background = Util.backgroundExecutor();
        return background instanceof ForkJoinPool && ForkJoinTask.getPool() == background ? background : requested;
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        decorate(level, chunk, structureManager, false, 0);
    }

    /**
     * The decoration a real chunk gets, minus everything that only fills caves: the structures and features of every vanilla step and the Novigen populators in
     * their real order with their real random sequence, so what stands on the ground comes out block for block as in a real chunk. Noviux SeedGen runs it on an
     * in-memory copy of the ground to draw the far terrain exactly. The ground must still be plain stone where the rock layers go: the caller lays them afterwards
     * ({@link NovigenRockLayers#applyColumn}), as they come after the plants in a real chunk too.
     *
     * @param lowestSeen the lowest ground of the 3 x 3 chunks around: what only changes rock further down is left out ({@link NovigenBuriedFeatures})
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
    private final NovigenBuriedFeatures buriedFeatures = new NovigenBuriedFeatures(this);
    /** the structures by decoration step, in registry order (the index in the step seeds the random), as vanilla groups them for every chunk */
    private volatile Map<Integer, List<Structure>> structureSteps;

    /**
     * Vanilla's {@code ChunkGenerator.applyBiomeDecoration} for far terrain: every step in the same order, the structures of a step before its features, every
     * structure and feature with the seed the real chunk gives it. The one difference is that a feature which fails is left out and named in the log, instead of
     * taking the chunk with it.
     */
    private void applyVanillaSurfaceFeatures(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, int lowestSeen) {
        ChunkPos chunkPos = chunk.getPos();
        net.minecraft.core.SectionPos sectionPos = net.minecraft.core.SectionPos.of(chunkPos, level.getMinSection());
        BlockPos origin = sectionPos.origin();
        List<net.minecraft.world.level.biome.FeatureSorter.StepFeatureData> steps = featureSteps.get();
        net.minecraft.world.level.levelgen.WorldgenRandom random = new net.minecraft.world.level.levelgen.WorldgenRandom(
                new net.minecraft.world.level.levelgen.XoroshiroRandomSource(0L));
        long decorationSeed = random.setDecorationSeed(level.getSeed(), origin.getX(), origin.getZ());
        java.util.Set<Holder<Biome>> present = new it.unimi.dsi.fastutil.objects.ObjectArraySet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                net.minecraft.world.level.chunk.PalettedContainerRO<Holder<Biome>> last = null;
                for (net.minecraft.world.level.chunk.LevelChunkSection section : level.getChunk(chunkPos.x + dx, chunkPos.z + dz).getSections()) {
                    if (section.getBiomes() == last) continue; // sections of far terrain share one biome container per chunk
                    last = section.getBiomes();
                    last.getAll(present::add);
                }
            }
        }
        present.retainAll(getBiomeSource().possibleBiomes());
        boolean anyStructure = structureManager.shouldGenerateStructures() && chunk.hasAnyStructureReferences();
        Map<Integer, List<Structure>> structures = anyStructure ? structureSteps(level) : Map.of();
        int stepCount = Math.max(GenerationStep.Decoration.values().length, steps.size());
        for (int k = 0; k < stepCount; k++) {
            List<Structure> ofStep = structures.get(k);
            if (ofStep != null) {
                for (int index = 0; index < ofStep.size(); index++) {
                    Structure structure = ofStep.get(index);
                    if (chunk.getReferencesForStructure(structure).isEmpty()) continue; // nothing to place, and the random is seeded anew for the next one
                    random.setFeatureSeed(decorationSeed, index, k);
                    guarded(true, "structure " + level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(structure), () -> structureManager.startsForStructure(sectionPos, structure)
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
                if (buriedFeatures.reach(feature) < lowestSeen - NovigenBuriedFeatures.MARGIN) continue; // every feature has a random of its own, so the next one does not notice
                random.setFeatureSeed(decorationSeed, index, k);
                long started = FEATURE_TIMES == null ? 0L : System.nanoTime();
                try {
                    buriedFeatures.place(feature, level, random, origin);
                } catch (RuntimeException | StackOverflowError | LinkageError e) {
                    tellFailure("feature " + level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE).getKey(feature), e);
                }
                if (FEATURE_TIMES != null) {
                    String id = k + " " + level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.PLACED_FEATURE).getKey(feature);
                    FEATURE_TIMES.computeIfAbsent(id, i -> new java.util.concurrent.atomic.LongAdder()).add(System.nanoTime() - started);
                }
            }
        }
    }

    /** nanoseconds per surface feature and pass, only kept with -Dnovigen.featureTimes=true (diagnosis of far terrain speed) */
    public static final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.LongAdder> FEATURE_TIMES =
            Boolean.getBoolean("novigen.featureTimes") ? new java.util.concurrent.ConcurrentHashMap<>() : null;

    private Map<Integer, List<Structure>> structureSteps(WorldGenLevel level) {
        Map<Integer, List<Structure>> known = structureSteps;
        if (known == null) {
            known = level.registryAccess().registryOrThrow(Registries.STRUCTURE).stream().collect(java.util.stream.Collectors.groupingBy(s -> s.step().ordinal()));
            structureSteps = known;
        }
        return known;
    }

    /** the part of the world a chunk's structures may write to: the chunk itself, like vanilla's {@code getWritableArea} */
    private static BoundingBox writableArea(ChunkAccess chunk) {
        ChunkPos pos = chunk.getPos();
        return new BoundingBox(pos.getMinBlockX(), chunk.getMinBuildHeight() + 1, pos.getMinBlockZ(), pos.getMaxBlockX(), chunk.getMaxBuildHeight() - 1, pos.getMaxBlockZ());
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
            LOGGER.warn("Novigen: {} failed in memory; it is left out of the far terrain", what, e);
        }
    }

    private void decorate(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, boolean surfaceOnly, int lowestSeen) {
        NovigenWorldgenContext before = NovigenWorldgenContext.begin(level, novigenBiomeSource);
        try {
            decorateNow(level, chunk, structureManager, surfaceOnly, lowestSeen);
        } finally {
            NovigenWorldgenContext.end(before);
        }
    }

    private void decorateNow(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager, boolean surfaceOnly, int lowestSeen) {
        novigenBiomeSource.initForSeed(level.getSeed());
        // the game's freeze_top_layer feature overwrites every snow layer with a one-layer snow: remember the smooth snow of the surface rules, put it back below
        int minX0 = chunk.getPos().getMinBlockX();
        int minZ0 = chunk.getPos().getMinBlockZ();
        int sea0 = getSeaLevel();
        int minY0 = getMinY();
        int maxY0 = minY0 + getGenDepth() - 1;
        StructureGround ground0 = structureGround(chunk.getPos(), structureManager);
        NovigenSnowCleanup.Layers snowLayers = NovigenSnowCleanup.remember(chunk,
                i -> ground0 != null ? ground0.surface()[i] : NovigenColumns.clampSurface(computeHeight(minX0 + (i >> 4), minZ0 + (i & 15), sea0), minY0, maxY0));
        // the freeze feature of a neighbouring cold biome would freeze the leads between the pack ice and snow on the floes: undone below
        NovigenIce.Surface seaIce = NovigenIce.rememberSurface(chunk, sea0);
        // The Arctic has rules of its own: none of the land passes below know its ground, and its snow lies where the surface rules put it
        boolean arctic = novigenBiomeSource.inArctic(minX0 + 8, minZ0 + 8);
        boolean acidic = !arctic && novigenBiomeSource.inAcidicPlain(minX0 + 8, minZ0 + 8); // so has the Acidic Plain
        boolean ordinary = !arctic && !acidic;
        int[] arcticTops = arctic ? NovigenSnowCleanup.tops(chunk) : null;
        // the rocks of the hills and the landmarks between them: before the biomes' own trees and plants, which then grow round them
        List<NovigenSnowCleanup.RockTop> rockTops = new ArrayList<>();
        if (!arctic) guarded(surfaceOnly, "NovigenRockHills.populate", () -> rockTops.addAll(NovigenRockHills.populate(level, chunk.getPos(), novigenBiomeSource, structureManager, sea0)));
        if (ordinary) guarded(surfaceOnly, "NovigenHighlandRocks.populate", () -> NovigenHighlandRocks.populate(level, chunk.getPos(), novigenBiomeSource, structureManager, sea0));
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
            NovigenGtOres.placeVeinsFallback(this, level, chunk, e);
        }
        NovigenSnowCleanup.restore(chunk, snowLayers);
        NovigenSnowCleanup.restoreRocks(chunk, rockTops);
        // the freeze pass runs over a whole chunk whatever its biomes: undo its snow where the biome is not snowed at that height
        NovigenSnowCleanup.stripOffSeasonSnow(level, chunk.getPos(), novigenBiomeSource, sea0);
        NovigenIce.restoreSurface(chunk, seaIce);
        if (arctic) NovigenSnowCleanup.dropNewSnow(chunk, arcticTops);

        ChunkPos chunkPos = chunk.getPos();
        NovigenTreeDiagnostics.check(level, chunkPos, "biome features");
        RandomSource rand = RandomSource.create(level.getSeed() ^ (chunkPos.x * 341873128712L + chunkPos.z * 132897987541L));
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();

        if (arctic) {
            guarded(surfaceOnly, "NovigenArcticLife.populateChunk", () -> NovigenArcticLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));
        } else if (acidic) {
            guarded(surfaceOnly, "NovigenRibbenLife.populateChunk", () -> NovigenRibbenLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel));
        } else {
            // Sand Swept Savanna landmarks (red mesas, arches, spires, desert rocks): before the trees, which then stand on their tops too
            guarded(surfaceOnly, "NovigenSandSwept.populateLandmarks", () -> NovigenSandSwept.populateLandmarks(level, chunkPos, novigenBiomeSource, structureManager, seaLevel));
            // Wisconsin Dells: river basins between banded sandstone walls with pillars in the water
            NovigenDells.populateLandmarks(level, chunkPos, novigenBiomeSource, seaLevel);

            // The vents of the hot springs' geysers (their cones, pools and bands are part of the terrain)
            NovigenHotSprings.populateVents(level, chunkPos, novigenBiomeSource, seaLevel);

            // Custom Novigen procedural trees & rocky forest outcrops
            guarded(surfaceOnly, "NovigenTrees.populateChunk", () -> NovigenTrees.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));
            NovigenTreeDiagnostics.check(level, chunkPos, "Novigen trees");

            // Reeds, seagrass and lily pads along rivers
            guarded(surfaceOnly, "NovigenRiverLife.populateChunk", () -> NovigenRiverLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Sugar cane patches standing in warm and temperate shallows
            guarded(surfaceOnly, "NovigenReeds.populateChunk", () -> NovigenReeds.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Living ponds, lakes and rivers: lily pad meadows, shallows plants, softened muddy mossy banks with foliage
            guarded(surfaceOnly, "NovigenWaterLife.populateChunk", () -> NovigenWaterLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));
        }

        // Life on the sea floor: coral reefs, kelp forests, meadows, anemones, soft corals, vents, and what hangs under the pack ice
        guarded(surfaceOnly, "NovigenSeaLife.populateChunk", () -> NovigenSeaLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel));

        if (ordinary) {
            // Fallen logs on forest floors (after RTG's DecoFallenTree)
            guarded(surfaceOnly, "NovigenFallenTrees.populateChunk", () -> NovigenFallenTrees.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Noise-patch flower fields (after RTG's DecoFlowersRTG)
            guarded(surfaceOnly, "NovigenFlowerFields.populateChunk", () -> NovigenFlowerFields.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Wild land plants (buttercup, yarrow, heather, lavender, sedge, foxglove, fireweed, cattail)
            guarded(surfaceOnly, "NovigenWildPlants.populateChunk", () -> NovigenWildPlants.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));
            guarded(surfaceOnly, "NovigenWildPlants.populateShallows", () -> NovigenWildPlants.populateShallows(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Grass, flowers, shrubs and Dynamic Trees bushes on archipelago islands and islets (their biome features leave them bare)
            guarded(surfaceOnly, "NovigenIslandLife.populateChunk", () -> NovigenIslandLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Shrubs, bushes and low green on the soil of the Rocky Ridges skerry coast
            guarded(surfaceOnly, "NovigenRockyRidgesLife.populateChunk", () -> NovigenRockyRidgesLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Dead bushes, cacti, acacia undergrowth and fallen rock of the Sand Swept Savanna
            NovigenSandSwept.populateLife(level, chunkPos, novigenBiomeSource, seaLevel, rand);

            // Grass, white flowers, shrubs and the cacti of the basins of the Highland Savanna
            NovigenHighlandsGround.populateLife(level, chunkPos, novigenBiomeSource, seaLevel);

            // Forest floor undergrowth (grass, ferns, woodland flowers, mushrooms, berry bushes)
            guarded(surfaceOnly, "NovigenForestFloor.populateChunk", () -> NovigenForestFloor.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));

            // Alpine plants, shrubs and moss on and around mountain ranges
            if (NovigenConfig.enableMountainLife) {
                guarded(surfaceOnly, "NovigenMountainLife.populateChunk", () -> NovigenMountainLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand));
            }
        }

        // a random of its own: far terrain, which leaves out the caves below, gets the same geysers
        RandomSource geysers = RandomSource.create(level.getSeed() ^ (chunkPos.x * 341873128712L + chunkPos.z * 132897987541L) ^ 0x6765797365724CL);
        if (surfaceOnly) {
            if (NovigenConfig.enableVillageSmeltery) guarded(true, "NovigenVillageSmeltery.populateChunk", () -> NovigenVillageSmeltery.populateChunk(level, chunkPos, structureManager));
            if (NovigenConfig.generateCaveBiomes) {
                guarded(true, "NovigenIceCaverns.skin", () -> NovigenIceCaverns.skin(level, chunkPos, novigenBiomeSource, true));
                guarded(true, "NovigenIceDressing.populateChunk", () -> NovigenIceDressing.populateChunk(level, chunkPos, novigenBiomeSource, structureManager, true));
            }
            if (ordinary) guarded(true, "NovigenGeysers.populateChunk", () -> NovigenGeysers.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, geysers));
        } else { // the caves
            // Lush cave and dripstone cave blocks, placed directly so they do not depend on vanilla's biome feature pipeline
            NovigenCaveDecor.populateChunk(level, this, chunkPos, novigenBiomeSource, structureManager, rand);

            // TFC-style rock provinces and strata, after every ore vein is in place
            NovigenRockLayers.populateChunk(level, chunkPos, novigenBiomeSource);

            // Walls, floors and decorations of the caves (before the formations and slabs, which use them): Novigen's own cave biomes, then every ordinary cave with them
            if (NovigenConfig.generateCaveBiomes) {
                NovigenLavaTubes.sealOpenLava(level, chunkPos, novigenBiomeSource, getMinY(), getMinY() + getGenDepth() - 1, seaLevel);
                NovigenIceCaverns.skin(level, chunkPos, novigenBiomeSource, false);
                if (NovigenConfig.generateVibrantCaverns) NovigenVibrantCaverns.skin(level, chunkPos, novigenBiomeSource);
                if (NovigenConfig.generateRibbenCaves) NovigenRibbenCaverns.fill(level, chunkPos, novigenBiomeSource);
                if (novigenBiomeSource.sulfurOn()) NovigenSulfurCaverns.skin(level, chunkPos, novigenBiomeSource);
                NovigenCaveBiomes.populateChunk(level, chunkPos, novigenBiomeSource, structureManager, rand);
                if (NovigenConfig.dressRockCaves) NovigenCaveLife.populateChunk(level, chunkPos, novigenBiomeSource, structureManager);
                NovigenIceDressing.populateChunk(level, chunkPos, novigenBiomeSource, structureManager, false);
                if (NovigenConfig.generateRibbenCaves) NovigenRibbenDressing.populateChunk(level, chunkPos, novigenBiomeSource);
            }

            // Tinkers' Construct smeltery beside every village blacksmith (skipped when Tinkers' Construct is absent)
            if (NovigenConfig.enableVillageSmeltery) {
                NovigenVillageSmeltery.populateChunk(level, chunkPos, structureManager);
            }

            // Stalactites, stalagmites and columns in the stone of the caves (before the slabs, which then smooth floors and ceilings)
            if (NovigenConfig.generateCaveFormations) {
                NovigenCaveFormations.populateChunk(level, chunkPos, structureManager, rand);
            }

            // Half slabs on the steps of cave floors and ceilings (underground only)
            NovigenCaveSlabsGen.populateChunk(level, chunkPos, rand);
            // Glow berry vines and dripleaves of the lush caves and the vibrant caverns, on the finished roofs and floors
            NovigenLushLife.populateChunk(level, chunkPos, novigenBiomeSource, structureManager);
            if (NovigenConfig.generateCaveBiomes && NovigenConfig.dressRockCaves) NovigenCaveLife.fringes(level, chunkPos);
            if (NovigenConfig.generateCaveBiomes && NovigenConfig.generateRibbenCaves) NovigenRibbenDressing.fringes(level, chunkPos);


            // Geysers and hot springs on volcanic ground
            if (ordinary) NovigenGeysers.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, geysers);

            // Underground water lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLakes)
            if (NovigenConfig.generateUndergroundLakes && NovigenConfig.generateCaveFluids && rand.nextInt(12) == 0) {
                BlockPos pocketPos = new BlockPos(minX + 4 + rand.nextInt(8), 12 + rand.nextInt(36), minZ + 4 + rand.nextInt(8));
                if (!structureManager.hasAnyStructureAt(pocketPos)) {
                    placeSmallPocket(level, pocketPos, WATER, rand);
                }
            }

            // Underground lava lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLavaLakes)
            if (NovigenConfig.generateUndergroundLavaLakes && NovigenConfig.generateCaveFluids && rand.nextInt(18) == 0) {
                BlockPos pocketPos = new BlockPos(minX + 4 + rand.nextInt(8), -48 + rand.nextInt(44), minZ + 4 + rand.nextInt(8));
                if (!structureManager.hasAnyStructureAt(pocketPos)) {
                    placeSmallPocket(level, pocketPos, LAVA, rand);
                }
            }

            // Sealed underground oil deposits (GregTech's gtceu:oil), about one per NovigenConfig.undergroundOilChance chunks
            if (NovigenConfig.generateUndergroundOil) {
                BlockPos oilProbe = new BlockPos(minX + 8, 0, minZ + 8);
                NovigenOilDeposits.populateChunk(level, chunkPos, rand, NovigenConfig.undergroundOilChance,
                        structureManager.hasAnyStructureAt(oilProbe));
            }

            // Extra emeralds in mountain biomes (GT:NH 2.9 SettingsConfig.generateEmeralds)
            if (NovigenConfig.generateEmeralds) {
                Holder<Biome> centerBiome = novigenBiomeSource.getBiomeAtBlock(minX + 8, minZ + 8);
                boolean emeraldRange = centerBiome.unwrapKey().map(k -> k.location().toString().equals("novigen:emerald_mountains")).orElse(false);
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
        NovigenTreeDiagnostics.check(level, chunkPos, "before the sweeps");

        // Whatever placed them (Novigen, Dynamic Trees, biome features), trees must stand on soil and not on snowy peaks
        NovigenTreeGuard.sweep(level, chunkPos, seaLevel);

        // Very last: drop leaf clumps that float with no trunk, branch or ground under them (orphaned crowns)
        NovigenLeafSweep.sweep(level, chunkPos);
        NovigenDynamicRoots.sweep(level, chunkPos);//the root soil and surface roots of trees the passes above removed

        // Two-block plants whose other half or ground a pass above took away (tree trunk over the bottom half, then removed): no floating tall grass
        NovigenTallPlantSweep.sweep(level, chunkPos);

        // And the snow layers that were lying on removed trees or crowns (or anything else that is gone): no snow floating in the air
        NovigenSnowCleanup.dropUnsupported(level, chunkPos);
        // Then the snow on the crowns, over this chunk and its ring, so a tree that crosses a chunk border is covered whole
        NovigenSnowCleanup.coverCanopies(level, chunkPos, level.getMinBuildHeight(), level.getMaxBuildHeight(), novigenBiomeSource, getSeaLevel());
    }

    /**
     * Turns every air block above the sea floor and up to the sea level (inclusive: Novigen's sea surface is the block at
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
    public void createStructures(
            RegistryAccess registries,
            ChunkGeneratorStructureState structureState,
            StructureManager structureManager,
            ChunkAccess chunk,
            StructureTemplateManager templateManager) {
        super.createStructures(registries, structureState, structureManager, chunk, templateManager);

        Registry<Structure> structureRegistry = registries.registryOrThrow(Registries.STRUCTURE);
        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (starts.isEmpty()) return;

        int seaLevel = getSeaLevel();
        ChunkPos chunkPos = chunk.getPos();
        int centerX = chunkPos.getMiddleBlockX();
        int centerZ = chunkPos.getMiddleBlockZ();

        for (Map.Entry<Structure, StructureStart> entry : List.copyOf(starts.entrySet())) {
            Structure structure = entry.getKey();
            StructureStart start = entry.getValue();
            if (start == null || !start.isValid()) continue;

            Holder<Structure> holder = structureRegistry.wrapAsHolder(structure);
            ResourceLocation id = structureRegistry.getKey(structure);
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

            if (isMineshaft && !NovigenConfig.generateMineshafts) {
                chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                continue;
            }

            if (isVillage) {
                if (!NovigenConfig.generateVillages || !isFlatDryGroundForVillage(centerX, centerZ, seaLevel)) {
                    chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                    logRejected(id, chunkPos, "village site (water, coast or steep ground)");
                } else {
                    levelVillage(start);
                }
            } else if (isOutpost) {
                if (!isSuitableGroundForOutpost(centerX, centerZ, seaLevel)
                        || !StructureTerrainBlender.areOutpostPiecesGrounded(
                                start, (x, z) -> computeHeight(x, z, seaLevel), seaLevel)) {
                    chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                    logRejected(id, chunkPos, "outpost site (water, coast or steep ground)");
                }
            } else if (isMansion) {
                if (!isSuitableGroundForMansion(start, seaLevel)) {
                    chunk.setStartForStructure(structure, StructureStart.INVALID_START);
                    logRejected(id, chunkPos, "mansion site (water, coast or steep ground)");
                }
            } else if (id != null && id.getPath().contains("monument")) {
                // Monuments stand on the sea floor, which lies anywhere between 12 and 90 blocks down: only where the water covers their roof.
                int roof = start.getPieces().stream().mapToInt(piece -> piece.getBoundingBox().maxY()).max().orElse(seaLevel);
                if (roof > seaLevel - 2) {
                    chunk.setStartForStructure(structure, StructureStart.INVALID_START);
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
        Registry<Structure> structureRegistry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ChunkPos pos = chunk.getPos();
        int minX = pos.getMinBlockX();
        int minZ = pos.getMinBlockZ();
        net.minecraft.core.SectionPos section = net.minecraft.core.SectionPos.bottomOf(chunk);
        for (int cx = pos.x - 8; cx <= pos.x + 8; cx++) {
            for (int cz = pos.z - 8; cz <= pos.z + 8; cz++) {
                long origin = ChunkPos.asLong(cx, cz);
                for (StructureStart start : level.getChunk(cx, cz).getAllStarts().values()) {
                    if (!start.isValid() || start.getStructure().terrainAdaptation() == net.minecraft.world.level.levelgen.structure.TerrainAdjustment.NONE
                            || !StructureTerrainBlender.isVillage(structureRegistry, start.getStructure())) {
                        continue;
                    }
                    BoundingBox box = start.getBoundingBox();
                    if (box.intersects(minX, minZ, minX + 15, minZ + 15)) {
                        continue; // vanilla already referenced it
                    }
                    if (box.inflatedBy(StructureTerrainBlender.VILLAGE_REFERENCE_MARGIN).intersects(minX, minZ, minX + 15, minZ + 15)) {
                        structureManager.addReferenceForStructure(section, start.getStructure(), origin, chunk);
                    }
                }
            }
        }
    }

    private static void logRejected(ResourceLocation id, ChunkPos chunkPos, String reason) {
        if (NovigenConfig.enableWorldgenDiagnostics) {
            LOGGER.info("Novigen: dropped {} start at chunk {}: {}", id, chunkPos, reason);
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

        ContinentalNoise continents = novigenBiomeSource.getContinents();
        if (continents != null) {
            for (int x = minX; x <= maxX; x += 16) {
                for (int z = minZ; z <= maxZ; z += 16) {
                    float coastDist = continents.getValue(
                            x + NovigenConfig.landmassOffsetX,
                            z + NovigenConfig.landmassOffsetZ);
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
        ContinentalNoise continents = novigenBiomeSource.getContinents();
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
                            sx + NovigenConfig.landmassOffsetX,
                            sz + NovigenConfig.landmassOffsetZ);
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
        ContinentalNoise continents = novigenBiomeSource.getContinents();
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
                            sx + NovigenConfig.landmassOffsetX,
                            sz + NovigenConfig.landmassOffsetZ);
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
        return settings.value().seaLevel();
    }

    @Override
    public int getMinY() {
        return settings.value().noiseSettings().minY();
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor level, RandomState randomState) {
        int surfaceY = computeHeight(x, z, getSeaLevel());
        if (types == Heightmap.Types.WORLD_SURFACE_WG || types == Heightmap.Types.WORLD_SURFACE) {
            return Math.max(Math.max(surfaceY, getSeaLevel()), novigenBiomeSource.springWaterAt(x, z, getSeaLevel()));
        }
        return surfaceY;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        int minY = getMinY();
        int height = getGenDepth();
        int seaLevel = getSeaLevel();
        int surfaceY = computeHeight(x, z, seaLevel);
        int waterY = Math.max(seaLevel, novigenBiomeSource.springWaterAt(x, z, seaLevel));
        BlockState[] states = new BlockState[height];
        for (int i = 0; i < height; i++) {
            int y = minY + i;
            if (y <= surfaceY) {
                states[i] = y < 0 ? DEEPSLATE : STONE;
            } else if (y <= waterY) {
                states[i] = WATER;
            } else {
                states[i] = Blocks.AIR.defaultBlockState();
            }
        }
        return new NoiseColumn(minY, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
        info.add("Novigen (1.20.1 Forge) | Continental=" + novigenBiomeSource.isContinental());
        ContinentalNoise continents = novigenBiomeSource.getContinents();
        if (continents != null) {
            float dist = continents.getValue(pos.getX() + NovigenConfig.landmassOffsetX, pos.getZ() + NovigenConfig.landmassOffsetZ);
            info.add(String.format("Novigen Coast Distance: %.1f", dist));
        }
    }

    private int computeHeight(int wx, int wz, int seaLevel) {
        return NovigenColumns.rawHeight(novigenBiomeSource, wx, wz, seaLevel);
    }
}
