package me.cortex.voxy.seedgen.terrain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * {@link TileGenerator} backed by the integrated server's real {@link ServerLevel}
 * {@link ChunkGenerator} and {@link BiomeSource}.
 *
 * <p>Used automatically in singleplayer whenever code-altering worldgen mods
 * (TerraBlender, Tectonic, Lithostitched, Dynamic Trees, etc.) or custom
 * {@link ChunkGenerator}s (such as RWG2) are active, so LODs match the actual
 * modded chunks instead of vanilla-only approximations.
 */
public final class RealChunkTileGenerator implements TileGenerator {
    private static final EnumSet<Heightmap.Types> DECORATION_HEIGHTMAPS = EnumSet.of(
            Heightmap.Types.WORLD_SURFACE_WG,
            Heightmap.Types.OCEAN_FLOOR_WG,
            Heightmap.Types.MOTION_BLOCKING,
            Heightmap.Types.MOTION_BLOCKING_NO_LEAVES
    );

    private final ServerLevel level;
    private final ChunkGenerator generator;
    private final BiomeSource biomeSource;
    private final RandomState randomState;
    private final StructureManager structureManager;
    private final Registry<Biome> biomeRegistry;
    private final long seed;
    private final int minY;
    private final int maxY;
    private final int height;
    private final int seaLevel;
    private final boolean isNether;
    private final boolean isEnd;
    private final BlockState defaultBlock;
    private final BlockState defaultFluid;
    private final ThreadLocal<ColumnSpans> columns;

    public RealChunkTileGenerator(ServerLevel level) {
        this.level = level;
        this.generator = level.getChunkSource().getGenerator();
        this.biomeSource = this.generator.getBiomeSource();
        this.randomState = level.getChunkSource().randomState();
        this.structureManager = level.structureManager();
        this.biomeRegistry = level.registryAccess().registryOrThrow(Registries.BIOME);
        this.seed = level.getSeed();
        this.minY = level.getMinBuildHeight();
        this.maxY = level.getMaxBuildHeight();
        this.height = this.maxY - this.minY;
        this.seaLevel = this.generator.getSeaLevel();
        this.isNether = level.dimension().equals(Level.NETHER);
        this.isEnd = level.dimension().equals(Level.END);
        this.defaultBlock = this.isNether ? Blocks.NETHERRACK.defaultBlockState()
                : (this.isEnd ? Blocks.END_STONE.defaultBlockState() : Blocks.STONE.defaultBlockState());
        this.defaultFluid = this.isNether ? Blocks.LAVA.defaultBlockState() : Blocks.WATER.defaultBlockState();
        this.columns = ThreadLocal.withInitial(() -> new ColumnSpans(0, 15, this.height));
    }

    @Override
    public long seed() {
        return this.seed;
    }

    @Override
    public int minY() {
        return this.minY;
    }

    @Override
    public int maxY() {
        return this.maxY;
    }

    @Override
    public boolean buildTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        if (((originX | originZ | width) & 15) != 0) {
            throw new IllegalArgumentException("A tile must cover whole chunks, not " + width + " blocks from " + originX + ", " + originZ);
        }
        if (stride < 1 || stride > 32768 || Integer.bitCount(stride) != 1) {
            throw new IllegalArgumentException("Invalid stride: " + stride);
        }

        if (stride <= 2) {
            return this.buildProtoChunkTile(originX, originZ, width, stride, settings, sink);
        }
        return this.buildCoarseColumnTile(originX, originZ, width, stride, sink);
    }

    private boolean buildProtoChunkTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        int chunksPerSide = width >> 4;
        int baseChunkX = originX >> 4;
        int baseChunkZ = originZ >> 4;

        boolean anyWanted = false;
        boolean[][] wanted = new boolean[chunksPerSide][chunksPerSide];
        for (int dz = 0; dz < chunksPerSide; dz++) {
            for (int dx = 0; dx < chunksPerSide; dx++) {
                boolean w = sink.wantsChunk(baseChunkX + dx, baseChunkZ + dz);
                wanted[dz][dx] = w;
                if (w) {
                    anyWanted = true;
                }
            }
        }
        if (!anyWanted) {
            return false;
        }

        boolean doFeatures = stride == 1 && (settings.trees() || settings.foliage());
        int pad = doFeatures ? 1 : 0;
        int gridSide = chunksPerSide + pad * 2;
        ProtoChunk[][] grid = new ProtoChunk[gridSide][gridSide];

        // Determine which chunks in the padded grid actually need SURFACE generation
        boolean[][] needed = new boolean[gridSide][gridSide];
        for (int dz = 0; dz < chunksPerSide; dz++) {
            for (int dx = 0; dx < chunksPerSide; dx++) {
                if (!wanted[dz][dx]) continue;
                if (doFeatures) {
                    for (int oz = -1; oz <= 1; oz++) {
                        for (int ox = -1; ox <= 1; ox++) {
                            needed[dz + pad + oz][dx + pad + ox] = true;
                        }
                    }
                } else {
                    needed[dz + pad][dx + pad] = true;
                }
            }
        }

        for (int gz = 0; gz < gridSide; gz++) {
            for (int gx = 0; gx < gridSide; gx++) {
                if (needed[gz][gx]) {
                    grid[gz][gx] = this.generateSurfaceChunk(baseChunkX + gx - pad, baseChunkZ + gz - pad);
                }
            }
        }

        if (doFeatures) {
            for (int dz = 0; dz < chunksPerSide; dz++) {
                for (int dx = 0; dx < chunksPerSide; dx++) {
                    if (!wanted[dz][dx]) continue;
                    int gx = dx + pad;
                    int gz = dz + pad;
                    List<ChunkAccess> regionChunks = new ArrayList<>(9);
                    for (int oz = -1; oz <= 1; oz++) {
                        for (int ox = -1; ox <= 1; ox++) {
                            regionChunks.add(grid[gz + oz][gx + ox]);
                        }
                    }
                    WorldGenRegion region = new WorldGenRegion(this.level, regionChunks, ChunkStatus.FEATURES, 1);
                    try {
                        this.generator.applyBiomeDecoration(region, grid[gz][gx], this.structureManager);
                    } catch (Throwable ignored) {
                        // Fall back to SURFACE terrain if a modded feature requires wider region or server-thread-only state.
                    }
                }
            }
        }

        ColumnSpans column = this.columns.get();
        for (int dz = 0; dz < chunksPerSide; dz++) {
            for (int dx = 0; dx < chunksPerSide; dx++) {
                if (!wanted[dz][dx]) continue;
                ProtoChunk chunk = grid[dz + pad][dx + pad];
                int chunkWorldX = (baseChunkX + dx) << 4;
                int chunkWorldZ = (baseChunkZ + dz) << 4;
                for (int lz = 0; lz < 16; lz += stride) {
                    for (int lx = 0; lx < 16; lx += stride) {
                        this.emitProtoColumn(chunk, lx, lz, chunkWorldX + lx, chunkWorldZ + lz, stride, column, sink);
                    }
                }
                sink.chunkFinished(baseChunkX + dx, baseChunkZ + dz);
            }
        }
        return true;
    }

    private ProtoChunk generateSurfaceChunk(int chunkX, int chunkZ) {
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY, this.level, this.biomeRegistry, null);
        this.generator.createBiomes(Runnable::run, this.randomState, Blender.empty(), this.structureManager, chunk).join();
        this.generator.fillFromNoise(Runnable::run, Blender.empty(), this.randomState, this.structureManager, chunk).join();
        WorldGenRegion surfaceRegion = new WorldGenRegion(this.level, List.of(chunk), ChunkStatus.SURFACE, 0);
        try {
            this.generator.buildSurface(surfaceRegion, this.structureManager, this.randomState, chunk);
        } catch (Throwable ignored) {
            // Keep noise terrain if a mod's surface builder needs neighbor chunks.
        }
        Heightmap.primeHeightmaps(chunk, DECORATION_HEIGHTMAPS);
        return chunk;
    }

    private void emitProtoColumn(ProtoChunk chunk, int lx, int lz, int worldX, int worldZ, int stride, ColumnSpans column, SeedTerrain.ColumnSink sink) {
        column.clear();
        LevelChunkSection[] sections = chunk.getSections();
        BlockState air = Blocks.AIR.defaultBlockState();

        // Find highest opaque block (relative to minY) for sky light calculation
        int highestOpaqueRel = -1;
        for (int secIdx = sections.length - 1; secIdx >= 0 && highestOpaqueRel < 0; secIdx--) {
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.hasOnlyAir()) continue;
            int secBaseRel = secIdx << 4;
            for (int ly = 15; ly >= 0; ly--) {
                BlockState s = section.getBlockState(lx, ly, lz);
                if (!s.isAir() && s.canOcclude()) {
                    highestOpaqueRel = secBaseRel + ly;
                    break;
                }
            }
        }

        int qx = lx >> 2;
        int qz = lz >> 2;
        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            LevelChunkSection section = sections[secIdx];
            int secBaseRel = secIdx << 4;
            int secTopRel = Math.min(this.height, secBaseRel + 16);
            if (secBaseRel >= this.height) break;

            if (section == null || section.hasOnlyAir()) {
                Holder<Biome> biome = section != null ? section.getNoiseBiome(qx, 0, qz) : null;
                if (biome == null) {
                    biome = this.biomeSource.getNoiseBiome(QuartPos.fromBlock(worldX), QuartPos.fromBlock(this.minY + secBaseRel), QuartPos.fromBlock(worldZ), this.randomState.sampler());
                }
                if (secBaseRel > highestOpaqueRel) {
                    column.add(secBaseRel, secTopRel, air, biome, 0, 15);
                } else if (secTopRel - 1 <= highestOpaqueRel) {
                    column.add(secBaseRel, secTopRel, air, biome, 0, 0);
                } else {
                    column.add(secBaseRel, highestOpaqueRel + 1, air, biome, 0, 0);
                    column.add(highestOpaqueRel + 1, secTopRel, air, biome, 0, 15);
                }
                continue;
            }

            for (int ly = 0; ly < 16; ly++) {
                int relY = secBaseRel + ly;
                if (relY >= this.height) break;
                BlockState state = section.getBlockState(lx, ly, lz);
                Holder<Biome> biome = section.getNoiseBiome(qx, ly >> 2, qz);
                int blockLight = state.getLightEmission();
                int skyLight = relY >= highestOpaqueRel ? 15 : 0;
                column.add(relY, relY + 1, state, biome, blockLight, skyLight);
            }
        }

        sink.column(worldX, worldZ, stride, column);
    }

    private boolean buildCoarseColumnTile(int originX, int originZ, int width, int stride, SeedTerrain.ColumnSink sink) {
        boolean any = false;
        ColumnSpans column = this.columns.get();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos biomePos = new BlockPos.MutableBlockPos();

        if (stride <= 16) {
            int chunksPerSide = width >> 4;
            int baseChunkX = originX >> 4;
            int baseChunkZ = originZ >> 4;
            for (int dz = 0; dz < chunksPerSide; dz++) {
                int cz = baseChunkZ + dz;
                int chunkWorldZ = cz << 4;
                for (int dx = 0; dx < chunksPerSide; dx++) {
                    int cx = baseChunkX + dx;
                    if (!sink.wantsChunk(cx, cz)) {
                        continue;
                    }
                    any = true;
                    int chunkWorldX = cx << 4;
                    for (int lz = 0; lz < 16; lz += stride) {
                        for (int lx = 0; lx < 16; lx += stride) {
                            this.emitCoarseColumn(chunkWorldX + lx, chunkWorldZ + lz, stride, column, air, biomePos, sink);
                        }
                    }
                    sink.chunkFinished(cx, cz);
                }
            }
            return any;
        }

        for (int worldZ = originZ; worldZ < originZ + width; worldZ += stride) {
            for (int worldX = originX; worldX < originX + width; worldX += stride) {
                any = true;
                this.emitCoarseColumn(worldX, worldZ, stride, column, air, biomePos, sink);
            }
        }
        return any;
    }

    private void emitCoarseColumn(int worldX, int worldZ, int stride, ColumnSpans column, BlockState air, BlockPos.MutableBlockPos biomePos, SeedTerrain.ColumnSink sink) {
        column.clear();

        NoiseColumn noiseCol = this.generator.getBaseColumn(worldX, worldZ, this.level, this.randomState);
        int hintSurface = this.generator.getBaseHeight(worldX, worldZ, Heightmap.Types.WORLD_SURFACE_WG, this.level, this.randomState);
        int topSolidY = this.minY - 1;
        int topFluidY = this.minY - 1;

        int scanStart = Math.min(this.maxY - 1, Math.max(hintSurface + 8, this.seaLevel + 2));
        if (hintSurface <= this.minY) {
            scanStart = this.maxY - 1;
        }

        for (int y = scanStart; y >= this.minY; y--) {
            BlockState s = noiseCol.getBlock(y);
            if (!s.isAir()) {
                if (s.getFluidState().isEmpty()) {
                    topSolidY = y;
                    break;
                } else if (topFluidY < y) {
                    topFluidY = y;
                }
            }
        }

        // Fallback if a custom ChunkGenerator implements getBaseHeight but returns an empty getBaseColumn
        if (topSolidY < this.minY && hintSurface > this.minY) {
            topSolidY = Math.min(this.maxY - 1, hintSurface - 1);
            if (topSolidY < this.seaLevel && !this.isEnd) {
                topFluidY = this.seaLevel;
            }
        }

        int surfaceY = Math.max(topSolidY, topFluidY);
        Holder<Biome> biome = this.biomeSource.getNoiseBiome(
                QuartPos.fromBlock(worldX),
                QuartPos.fromBlock(Math.max(this.minY, surfaceY)),
                QuartPos.fromBlock(worldZ),
                this.randomState.sampler()
        );

        if (surfaceY < this.minY) {
            column.add(0, this.height, air, biome, 0, 15);
            sink.column(worldX, worldZ, stride, column);
            return;
        }

        int solidTopRel = topSolidY >= this.minY ? (topSolidY - this.minY + 1) : 0;
        int fluidTopRel = topFluidY > topSolidY ? (topFluidY - this.minY + 1) : solidTopRel;

        if (solidTopRel > 0) {
            BlockState topBlock = this.surfaceBlockFor(biome, topSolidY, biomePos.set(worldX, topSolidY, worldZ));
            if (solidTopRel > 1) {
                column.add(0, solidTopRel - 1, this.defaultBlock, biome, 0, 0);
            }
            column.add(solidTopRel - 1, solidTopRel, topBlock, biome, topBlock.getLightEmission(), topFluidY > topSolidY ? 0 : 15);
        }

        if (fluidTopRel > solidTopRel) {
            column.add(solidTopRel, fluidTopRel, this.defaultFluid, biome, this.defaultFluid.getLightEmission(), 15);
        }

        if (fluidTopRel < this.height) {
            column.add(fluidTopRel, this.height, air, biome, 0, 15);
        }

        sink.column(worldX, worldZ, stride, column);
    }

    private BlockState surfaceBlockFor(Holder<Biome> biome, int surfaceY, BlockPos pos) {
        if (this.isEnd) {
            return Blocks.END_STONE.defaultBlockState();
        }
        if (this.isNether) {
            return Blocks.NETHERRACK.defaultBlockState();
        }
        if (surfaceY < this.seaLevel - 1) {
            return Blocks.SAND.defaultBlockState();
        }
        if (biome.is(BiomeTags.IS_BADLANDS)) {
            return Blocks.TERRACOTTA.defaultBlockState();
        }
        if (biome.is(BiomeTags.IS_BEACH) || biome.is(Biomes.DESERT)) {
            return Blocks.SAND.defaultBlockState();
        }
        if (biome.is(Biomes.MUSHROOM_FIELDS)) {
            return Blocks.MYCELIUM.defaultBlockState();
        }
        if (biome.is(Biomes.OLD_GROWTH_PINE_TAIGA) || biome.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA)) {
            return Blocks.PODZOL.defaultBlockState();
        }
        Biome value = biome.value();
        if (value.coldEnoughToSnow(pos) && surfaceY >= this.seaLevel) {
            return Blocks.SNOW_BLOCK.defaultBlockState();
        }
        if (!value.hasPrecipitation() && value.getBaseTemperature() >= 1.5F) {
            return Blocks.SAND.defaultBlockState();
        }
        if (surfaceY > 140) {
            return Blocks.STONE.defaultBlockState();
        }
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }
}
