package me.cortex.voxy.seedgen.terrain;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.core.SectionPos;
import java.util.function.Predicate;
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
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * {@link TileGenerator} that runs the world's real {@link ChunkGenerator} (noise, biomes, surface rules, with whatever TerraBlender, Tectonic, Terralith, BOP or other
 * worldgen mods hook into it) on a private copy built on the client: the generator and the noise state come from the client's own loaded worldgen registries and the
 * seed, chunks are plain {@link ProtoChunk}s on background threads, and no server (integrated or remote) is touched. Trees and ground cover come from SeedGen's own
 * per-biome tree definitions on top of the generated ground.
 */
public final class ClientChunkTerrain implements TileGenerator {
    private final LevelHeightAccessor level;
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
    private final ThreadLocal<TreeCover.Canopy> canopies;

    /** a structure manager that knows no structures (there is no level to ask): terrain is built without village/pillager foundations */
    private static StructureManager noStructures() {
        return new StructureManager(null, null, null) {
            @Override
            public List<StructureStart> startsForStructure(ChunkPos pos, Predicate<Structure> filter) {
                return List.of();
            }

            @Override
            public List<StructureStart> startsForStructure(SectionPos pos, Structure structure) {
                return List.of();
            }
        };
    }

    public ClientChunkTerrain(long seed, ChunkGenerator generator, RandomState randomState, RegistryAccess access, ResourceKey<Level> dimension, int minY, int height) {
        this.level = LevelHeightAccessor.create(minY, height);
        this.generator = generator;
        this.biomeSource = generator.getBiomeSource();
        this.randomState = randomState;
        this.structureManager = noStructures();
        this.biomeRegistry = access.registryOrThrow(Registries.BIOME);
        this.seed = seed;
        this.minY = minY;
        this.maxY = minY + height;
        this.height = height;
        this.seaLevel = generator.getSeaLevel();
        this.isNether = dimension.equals(Level.NETHER);
        this.isEnd = dimension.equals(Level.END);
        this.defaultBlock = this.isNether ? Blocks.NETHERRACK.defaultBlockState()
                : (this.isEnd ? Blocks.END_STONE.defaultBlockState() : Blocks.STONE.defaultBlockState());
        this.defaultFluid = this.isNether ? Blocks.LAVA.defaultBlockState() : Blocks.WATER.defaultBlockState();
        this.columns = ThreadLocal.withInitial(() -> new ColumnSpans(0, 15, this.height));
        this.canopies = ThreadLocal.withInitial(TreeCover.Canopy::new);
        BiomeTrees.read(access, this.biomeSource.possibleBiomes(), this.minY, this.maxY, this.isEnd ? 64 : this.seaLevel + 8, this.generator, null);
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

        if (stride == 1) {
            return this.buildProtoChunkTile(originX, originZ, width, stride, settings, sink);
        }
        return this.buildCoarseColumnTile(originX, originZ, width, stride, settings, sink);
    }

    private boolean buildProtoChunkTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        int chunksPerSide = width >> 4;
        int baseChunkX = originX >> 4;
        int baseChunkZ = originZ >> 4;

        boolean anyWanted = false;
        ColumnSpans column = this.columns.get();
        TreeCover.Canopy canopy = this.canopies.get();
        for (int dz = 0; dz < chunksPerSide; dz++) {
            for (int dx = 0; dx < chunksPerSide; dx++) {
                int chunkX = baseChunkX + dx;
                int chunkZ = baseChunkZ + dz;
                if (!sink.wantsChunk(chunkX, chunkZ)) {
                    continue;
                }
                anyWanted = true;
                ProtoChunk chunk = this.generateSurfaceChunk(chunkX, chunkZ);
                int chunkWorldX = chunkX << 4;
                int chunkWorldZ = chunkZ << 4;
                for (int lz = 0; lz < 16; lz += stride) {
                    for (int lx = 0; lx < 16; lx += stride) {
                        this.emitProtoColumn(chunk, lx, lz, chunkWorldX + lx, chunkWorldZ + lz, stride, settings, column, canopy, sink);
                    }
                }
                sink.chunkFinished(chunkX, chunkZ);
            }
        }
        return anyWanted;
    }

    private ProtoChunk generateSurfaceChunk(int chunkX, int chunkZ) {
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY, this.level, this.biomeRegistry, null);
        this.generator.createBiomes(Runnable::run, this.randomState, Blender.empty(), this.structureManager, chunk).join();
        this.generator.fillFromNoise(Runnable::run, Blender.empty(), this.randomState, this.structureManager, chunk).join();
        if (this.generator instanceof NoiseBasedChunkGenerator noise) {
            try {
                BiomeManager biomes = new BiomeManager((qx, qy, qz) -> this.biomeSource.getNoiseBiome(qx, qy, qz, this.randomState.sampler()), BiomeManager.obfuscateSeed(this.seed));
                noise.buildSurface(chunk, new WorldGenerationContext(this.generator, this.level), this.randomState, this.structureManager, biomes, this.biomeRegistry, Blender.empty());
            } catch (Throwable ignored) {
                // keep the noise terrain if a mod's surface builder needs neighbour chunks or a level
            }
        }
        return chunk;
    }

    private void emitProtoColumn(
            ProtoChunk chunk,
            int lx,
            int lz,
            int worldX,
            int worldZ,
            int stride,
            TerrainSettings settings,
            ColumnSpans column,
            TreeCover.Canopy canopy,
            SeedTerrain.ColumnSink sink
    ) {
        column.clear();
        LevelChunkSection[] sections = chunk.getSections();
        BlockState air = Blocks.AIR.defaultBlockState();
        int qx = lx >> 2;
        int qz = lz >> 2;

        // Find highest opaque block, highest solid block, and highest fluid block (relative to minY)
        int highestOpaqueRel = -1;
        int topSolidRel = -1;
        int topFluidRel = -1;
        BlockState surfaceBlock = air;
        Holder<Biome> surfaceBiome = null;
        for (int secIdx = sections.length - 1; secIdx >= 0; secIdx--) {
            LevelChunkSection section = sections[secIdx];
            if (section == null || section.hasOnlyAir()) continue;
            int secBaseRel = secIdx << 4;
            if (secBaseRel >= this.height) continue;
            int maxLy = Math.min(15, this.height - 1 - secBaseRel);
            for (int ly = maxLy; ly >= 0; ly--) {
                BlockState s = section.getBlockState(lx, ly, lz);
                if (s.isAir()) continue;
                int relY = secBaseRel + ly;
                if (highestOpaqueRel < 0 && s.canOcclude()) {
                    highestOpaqueRel = relY;
                }
                if (s.getFluidState().isEmpty()) {
                    if (topSolidRel < 0) {
                        topSolidRel = relY;
                        surfaceBlock = s;
                        surfaceBiome = section.getNoiseBiome(qx, ly >> 2, qz);
                    }
                } else if (topFluidRel < relY) {
                    topFluidRel = relY;
                }
                if (highestOpaqueRel >= 0 && topSolidRel >= 0) {
                    break;
                }
            }
            if (highestOpaqueRel >= 0 && topSolidRel >= 0) {
                break;
            }
        }

        int groundEnd = Math.max(topSolidRel, topFluidRel) + 1;
        if (surfaceBiome == null) {
            surfaceBiome = this.biomeSource.getNoiseBiome(
                    QuartPos.fromBlock(worldX),
                    QuartPos.fromBlock(this.minY + Math.max(0, groundEnd - 1)),
                    QuartPos.fromBlock(worldZ),
                    this.randomState.sampler()
            );
        }

        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            int secBaseRel = secIdx << 4;
            if (secBaseRel >= groundEnd || secBaseRel >= this.height) break;
            LevelChunkSection section = sections[secIdx];
            int secTopRel = Math.min(groundEnd, Math.min(this.height, secBaseRel + 16));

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

            int limitLy = secTopRel - secBaseRel;
            for (int ly = 0; ly < limitLy; ly++) {
                int relY = secBaseRel + ly;
                BlockState state = section.getBlockState(lx, ly, lz);
                Holder<Biome> biome = section.getNoiseBiome(qx, ly >> 2, qz);
                int blockLight = state.getLightEmission();
                int skyLight = relY >= highestOpaqueRel ? 15 : 0;
                column.add(relY, relY + 1, state, biome, blockLight, skyLight);
            }
        }

        int top = Math.max(0, groundEnd);
        if (topSolidRel >= 0 && topFluidRel <= topSolidRel) {
            if (settings.trees()) {
                TreeCover.Rule rule = BiomeTrees.ruleFor(surfaceBiome);
                if (rule != null && TreeCover.sample(this.seed, worldX, worldZ, top, rule, null, canopy, false)) {
                    top = this.addTrees(column, canopy, top, this.height, surfaceBiome, air);
                }
            }
            if (settings.foliage() && stride == 1 && top == groundEnd && top < this.height) {
                BlockState[] plant = FoliageCover.at(this.seed, worldX, this.minY + top, worldZ, surfaceBlock, BiomeTrees.foliageFor(surfaceBiome));
                if (plant != null) {
                    for (BlockState state : plant) {
                        if (top >= this.height) break;
                        column.add(top, top + 1, state, surfaceBiome, state.getLightEmission(), 15);
                        top++;
                    }
                }
            }
        }

        if (top < this.height) {
            column.add(top, this.height, air, surfaceBiome, 0, 15);
        }

        sink.column(worldX, worldZ, stride, column);
    }

    private boolean buildCoarseColumnTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        boolean any = false;
        ColumnSpans column = this.columns.get();
        TreeCover.Canopy canopy = this.canopies.get();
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
                            this.emitCoarseColumn(chunkWorldX + lx, chunkWorldZ + lz, stride, settings, column, canopy, air, biomePos, sink);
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
                this.emitCoarseColumn(worldX, worldZ, stride, settings, column, canopy, air, biomePos, sink);
            }
        }
        return any;
    }

    private void emitCoarseColumn(
            int worldX,
            int worldZ,
            int stride,
            TerrainSettings settings,
            ColumnSpans column,
            TreeCover.Canopy canopy,
            BlockState air,
            BlockPos.MutableBlockPos biomePos,
            SeedTerrain.ColumnSink sink
    ) {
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

        int top = fluidTopRel;
        if (settings.trees() && solidTopRel > 0 && fluidTopRel <= solidTopRel) {
            TreeCover.Rule rule = BiomeTrees.ruleFor(biome);
            if (rule != null && TreeCover.sample(this.seed, worldX, worldZ, top, rule, null, canopy, false)) {
                top = this.addTrees(column, canopy, top, this.height, biome, air);
            }
        }

        if (top < this.height) {
            column.add(top, this.height, air, biome, 0, 15);
        }

        sink.column(worldX, worldZ, stride, column);
    }

    private int addTrees(ColumnSpans column, TreeCover.Canopy canopy, int top, int worldHeight, Holder<Biome> biome, BlockState air) {
        if (canopy.template != null) {
            return this.addCapturedTree(column, canopy, top, worldHeight, biome, air);
        }
        int leafTop = Math.min(canopy.leafTop, worldHeight - 2);
        if (leafTop <= top) {
            return top;
        }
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
            column.add(cursor, leafBottom, air, biome, 0, 15);
            cursor = leafBottom;
        }
        BlockState leaves = species.leaves();
        column.add(cursor, leafTop, leaves, biome, leaves.getLightEmission(), 15);
        return leafTop;
    }

    private int addCapturedTree(ColumnSpans column, TreeCover.Canopy canopy, int top, int worldHeight, Holder<Biome> biome, BlockState air) {
        int cursor = top;
        for (TreeTemplate.Span span : canopy.template.spans()) {
            int bottom = canopy.templateBase + span.bottom();
            int spanTop = Math.min(worldHeight - 1, canopy.templateBase + span.top());
            if (spanTop > cursor) {
                if (bottom > cursor) {
                    column.add(cursor, bottom, air, biome, 0, 15);
                    cursor = bottom;
                }
                BlockState state = span.state();
                column.add(cursor, spanTop, state, biome, state.getLightEmission(), 15);
                cursor = spanTop;
            }
        }
        return cursor;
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

    // ------------------------------------------------------------------ self check

    /** height of the highest solid, non vegetation block (relative to nothing: absolute y), or min-1 when none; fluids reported separately */
    private int[] terrainAndFluidTop(net.minecraft.world.level.chunk.ChunkAccess chunk, int lx, int lz) {
        int terrain = this.minY - 1;
        int fluid = this.minY - 1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = this.maxY - 1; y >= this.minY; y--) {
            pos.set(lx, y, lz);
            BlockState s = chunk.getBlockState(pos);
            if (s.isAir()) continue;
            if (!s.getFluidState().isEmpty()) {
                if (fluid < this.minY) fluid = y;
                continue;
            }
            if (s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(net.minecraft.tags.BlockTags.LOGS) || !s.canOcclude()) continue;
            terrain = y;
            break;
        }
        return new int[]{terrain, fluid};
    }

    /**
     * Compares what this generator builds with the chunks the client really has (the real world's terrain): per column the terrain height and fluid top, the biome
     * at the surface and the surface block. Returns a report; also logged. Run on a worker thread, reads the client's chunks.
     */
    public String verify(net.minecraft.client.multiplayer.ClientLevel real, int centerChunkX, int centerChunkZ, int radius) {
        long columns = 0, heightExact = 0, heightWithin2 = 0, fluidExact = 0, biomeSame = 0, surfaceSame = 0;
        long absSum = 0;
        int maxDiff = 0;
        int chunksUsed = 0;
        StringBuilder worst = new StringBuilder();
        int samples = 0;
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int cx = centerChunkX + dx, cz = centerChunkZ + dz;
                net.minecraft.world.level.chunk.ChunkAccess realChunk = real.getChunk(cx, cz, ChunkStatus.FULL, false);
                if (realChunk == null) continue;
                ProtoChunk gen = this.generateSurfaceChunk(cx, cz);
                chunksUsed++;
                for (int lz = 0; lz < 16; lz += 2) {
                    for (int lx = 0; lx < 16; lx += 2) {
                        int[] r = this.terrainAndFluidTop(realChunk, lx, lz);
                        int[] g = this.terrainAndFluidTop(gen, lx, lz);
                        columns++;
                        int diff = Math.abs(r[0] - g[0]);
                        absSum += diff;
                        if (diff == 0) heightExact++;
                        if (diff <= 2) heightWithin2++;
                        if (diff > maxDiff) maxDiff = diff;
                        if (r[1] == g[1]) fluidExact++;
                        int sy = Math.max(r[0], this.minY);
                        BlockPos bp = new BlockPos(lx, sy, lz);
                        Holder<Biome> rb = realChunk.getNoiseBiome(lx >> 2, sy >> 2, lz >> 2);
                        Holder<Biome> gb = gen.getNoiseBiome(lx >> 2, sy >> 2, lz >> 2);
                        if (rb.is(gb.unwrapKey().orElse(null))) biomeSame++;
                        BlockState rs = realChunk.getBlockState(bp);
                        BlockState gs = gen.getBlockState(new BlockPos(lx, Math.max(g[0], this.minY), lz));
                        if (rs.getBlock() == gs.getBlock()) surfaceSame++;
                        if (diff > 3 && samples < 8) {
                            samples++;
                            worst.append(String.format("  block (%d,%d): real terrain y=%d fluid=%d %s %s | generated y=%d fluid=%d %s %s%n",
                                    (cx << 4) + lx, (cz << 4) + lz, r[0], r[1], rb.unwrapKey().map(k -> k.location().toString()).orElse("?"), rs.getBlock().getDescriptionId(),
                                    g[0], g[1], gb.unwrapKey().map(k -> k.location().toString()).orElse("?"), gs.getBlock().getDescriptionId()));
                        }
                    }
                }
            }
        }
        if (columns == 0) return "SeedGen verify: no loaded real chunks within " + radius + " chunks of " + centerChunkX + ", " + centerChunkZ;
        String report = String.format("SeedGen verify (seed %d, %d chunks, %d columns): terrain height exact %.1f%%, within 2 blocks %.1f%%, mean |diff| %.2f, max |diff| %d; fluid top same %.1f%%; surface biome same %.1f%%; surface block same %.1f%%%n%s",
                this.seed, chunksUsed, columns, 100.0 * heightExact / columns, 100.0 * heightWithin2 / columns, (double) absSum / columns, maxDiff,
                100.0 * fluidExact / columns, 100.0 * biomeSame / columns, 100.0 * surfaceSame / columns, worst);
        me.cortex.voxy.seedgen.VoxySeedGen.LOGGER.info(report);
        return report;
    }
}
