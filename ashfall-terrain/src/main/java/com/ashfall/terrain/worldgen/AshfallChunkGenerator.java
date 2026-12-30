package com.ashfall.terrain.worldgen;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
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
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import com.ashfall.terrain.config.AshfallConfig;
import com.ashfall.terrain.hydrology.HydrologyCarver;
import com.ashfall.terrain.util.ContinentalNoise;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * 1.20.1 ChunkGenerator implementing Novigen's realistic continental, island,
 * mountain, river, and volcano terrain heightfield and surface generation.
 */
public class AshfallChunkGenerator extends ChunkGenerator {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public static final MapCodec<AshfallChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            AshfallBiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.novigenBiomeSource),
            NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(g -> g.settings)
    ).apply(instance, AshfallChunkGenerator::new));

    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();

    private final AshfallBiomeSource novigenBiomeSource;
    private final Holder<NoiseGeneratorSettings> settings;
    private final NoiseBasedChunkGenerator vanillaDelegate;

    public AshfallChunkGenerator(AshfallBiomeSource biomeSource, Holder<NoiseGeneratorSettings> settings) {
        super(biomeSource);
        this.novigenBiomeSource = biomeSource;
        this.settings = settings;
        this.vanillaDelegate = new NoiseBasedChunkGenerator(biomeSource, settings);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public AshfallBiomeSource getAshfallBiomeSource() {
        return novigenBiomeSource;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(
            ChunkAccess chunk,
            Blender blender,
            RandomState randomState,
            StructureManager structureManager,
            WorldGenRegion level,
            Set<Holder<Biome>> biomes) {
        long seed = level.getSeed();
        novigenBiomeSource.initForSeed(seed);
        return CompletableFuture.supplyAsync(() -> {
            fillTerrainChunk(chunk, structureManager);
            buildSurface(seed, structureManager, chunk);
            applyAshfallCarvers(seed, structureManager, chunk);
            return chunk;
        });
    }

    private void applyAshfallCarvers(long seed, StructureManager structureManager, ChunkAccess chunk) {
        novigenBiomeSource.initForSeed(seed);
        if (AshfallConfig.generateCaves) {
            carveNoiseCaves(chunk, seed, false);

            // Prevent carvers from punching air holes through ocean water or the ocean floor
            ChunkPos chunkPos = chunk.getPos();
            int minX = chunkPos.getMinBlockX();
            int minZ = chunkPos.getMinBlockZ();
            int seaLevel = getSeaLevel();
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

            for (int lx = 0; lx < 16; lx++) {
                for (int lz = 0; lz < 16; lz++) {
                    int surfaceY = computeHeight(minX + lx, minZ + lz, seaLevel);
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
                            }
                        }
                    } else if (surfaceY <= seaLevel + 3) {
                        fillBankHoles(chunk, lx, lz, surfaceY, seaLevel, pos);
                    }
                }
            }
        }
        carveMountainRivers(chunk);
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int seaLevel = getSeaLevel();
        HydrologyCarver.carveChunk(chunk, seed, minY, maxY, seaLevel, (wx, wz) -> computeHeight(wx, wz, seaLevel));
        applySubterraneanBeardifier(chunk, structureManager);
        clearFloatingLayers(chunk);
    }

    /**
     * The surface paint lays snow and sand layers (and a few plants) on the top of a column before the carvers run, and a cave, a ravine or a
     * cave entrance that cuts the surface takes the block under such a layer and leaves it hanging in the air: whole mountain tops had snow layers
     * floating a few blocks above the ground. After the carvers every layer or cover plant with air directly under it is removed.
     */
    private void clearFloatingLayers(ChunkAccess chunk) {
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int seaLevel = getSeaLevel();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int top = AshfallColumns.clampSurface(computeHeight(minX + lx, minZ + lz, seaLevel), minY, maxY);
                for (int y = Math.min(top + 3, maxY - 1); y >= Math.max(minY + 1, top - 2); y--) {
                    pos.set(lx, y, lz);
                    BlockState state = chunk.getBlockState(pos);
                    if (state.isAir() || !isLayerOrCoverPlant(state)) {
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
                chunk, ctx, novigenBiomeSource.getTerrainNoise(), (wx, wz) -> computeHeight(wx, wz, seaLevel), minY, maxY);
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
        if (AshfallWaterLife.bankRadius(novigenBiomeSource, wx, wz, surfaceY, seaLevel, minY, maxY) == 0) {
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

    /** Caves and Cliffs style caves (entrancesOnly: just the zone SeedGen reproduces, for the parity test) (cheese, spaghetti, noodle, surface entrances, aquifers); the rules are in {@link AshfallCaveField}. */
    void carveNoiseCaves(ChunkAccess chunk, long seed, boolean entrancesOnly) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int seaLevel = getSeaLevel();
        AshfallCaveField field = new AshfallCaveField(novigenBiomeSource.getTerrainNoise());
        ChunkColumn column = new ChunkColumn();
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int groundY = AshfallColumns.clampSurface(AshfallColumns.rawHeight(novigenBiomeSource, wx, wz, seaLevel), minY, maxY);
                AshfallColumns.carveCaves(column.at(chunk, lx, lz), field, wx, wz, groundY, minY, seaLevel, seed,
                        entrancesOnly ? groundY - AshfallCaveField.ENTRANCE_DEPTH : minY);
            }
        }
    }

    private static final class ChunkColumn implements AshfallColumns.Column {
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

    /** Rivers that run into a mountain range go underground (the rules are in {@link AshfallColumns#carveMountainRiver}). */
    void carveMountainRivers(ChunkAccess chunk) {
        if (!AshfallConfig.generateMountainRiverTunnels) return; // disabled for now: rivers stay on the surface
        NoiseGenerator noise = novigenBiomeSource.getTerrainNoise();
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        ChunkColumn column = new ChunkColumn();

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                if (AshfallTerrain.mountainMask(noise, wx, wz) < 0.10f) continue;
                if (AshfallTerrain.mountainRiverDistance(noise, wx, wz) >= 1.0f) continue; // most columns: no need for the height
                int surfaceY = AshfallColumns.clampSurface(computeHeight(wx, wz, seaLevel), minY, maxY);
                AshfallColumns.carveMountainRiver(column.at(chunk, lx, lz), noise, wx, wz, surfaceY, seaLevel);
            }
        }
    }

    public void buildSurface(
            WorldGenRegion level,
            StructureManager structureManager,
            RandomState randomState,
            ChunkAccess chunk) {
        buildSurface(level.getSeed(), structureManager, chunk);
    }

    /** The surface step without a level, so a chunk can be built from just the seed (the rules are in {@link AshfallColumns#paintSurface}). */
    public void buildSurface(long seed, ChunkAccess chunk) {
        buildSurface(seed, null, chunk);
    }

    private void buildSurface(long seed, StructureManager structureManager, ChunkAccess chunk) {
        novigenBiomeSource.initForSeed(seed);
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        List<StructureTerrainBlender.FootprintRegion> structureRegions = structureManager == null
                ? List.of()
                : StructureTerrainBlender.collectRegions(structureManager, chunkPos);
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
                int maxDiff = AshfallColumns.maxDiff(selfH, hL, hR, hD, hU);
                boolean inStructureBlend = !structureRegions.isEmpty()
                        && StructureTerrainBlender.blendColumn(
                                wx, wz, computeHeight(wx, wz, seaLevel), minY, maxY, structureRegions).blendWeight() > 0.15;
                slopes[lx * 16 + lz] = (inStructureBlend && maxDiff <= 3) ? 1 : maxDiff;
            }
        }

        // Pass 2: paint
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int topY = tops[lx * 16 + lz];
                if (topY <= minY) continue;
                int wx = minX + lx;
                int wz = minZ + lz;
                AshfallColumns.paintSurface(column.at(chunk, lx, lz), novigenBiomeSource, novigenBiomeSource.getBiomeAtBlock(wx, wz), wx, wz, topY,
                        slopes[lx * 16 + lz], seaLevel, minY);
                // soft pond, lake and river beds and banks: the same rule SeedGen applies to its columns (shared, so the LODs match)
                int groundY = AshfallColumns.clampSurface(AshfallColumns.rawHeight(novigenBiomeSource, wx, wz, seaLevel), minY, maxY); // same ground height SeedGen uses
                AshfallWaterLife.applyEdges(column.at(chunk, lx, lz), novigenBiomeSource, novigenBiomeSource.getBiomeAtBlock(wx, wz), wx, wz,
                        groundY, seaLevel, minY, maxY);
            }
        }
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion level) {
        vanillaDelegate.spawnOriginalMobs(level);
        // archipelago islands and islets: their biome has no land animals, so give them a first herd by climate
        ChunkPos center = level.getCenter();
        novigenBiomeSource.initForSeed(level.getSeed());
        AshfallIslandWildlife.populateChunk(level, center, novigenBiomeSource, getSeaLevel(),
                RandomSource.create(level.getSeed() ^ (center.x() * 6364136223846793005L + center.z() * 1442695040888963407L)));
    }

    @Override
    public net.minecraft.util.random.WeightedList<net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData> getMobsAt(
            Level level, StructureManager structureManager, net.minecraft.world.entity.MobCategory category, BlockPos pos) {
        var base = super.getMobsAt(level, structureManager, category, pos);
        if (category == net.minecraft.world.entity.MobCategory.CREATURE && base.isEmpty()) {
            Holder<Biome> biome = level.getBiome(pos);
            var island = AshfallIslandWildlife.spawnersAt(novigenBiomeSource, biome, pos);
            if (island != null) return island;
        }
        return base;
    }

    @Override
    public int getGenDepth() {
        return settings.value().noiseSettings().height();
    }

    public void fillTerrainChunk(ChunkAccess chunk, StructureManager structureManager) {
        ChunkPos chunkPos = chunk.getPos();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int minY = getMinY();
        int maxY = minY + getGenDepth() - 1;
        int seaLevel = getSeaLevel();

        ChunkColumn column = new ChunkColumn();
        Heightmap oceanFloor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap worldSurface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        List<StructureTerrainBlender.FootprintRegion> structureRegions =
                StructureTerrainBlender.collectRegions(structureManager, chunkPos);

        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int wx = minX + lx;
                int wz = minZ + lz;
                int surfaceY = AshfallColumns.clampSurface(computeHeight(wx, wz, seaLevel), minY, maxY);

                // Smoothly blend structure foundations & hillside skirts without creating rectangular monoliths
                if (!structureRegions.isEmpty()) {
                    surfaceY = StructureTerrainBlender.blendColumn(
                            wx, wz, surfaceY, minY, maxY, structureRegions).surfaceY();
                }

                AshfallColumns.fillTerrain(column.at(chunk, lx, lz), wx, wz, surfaceY, minY, seaLevel);

                oceanFloor.update(lx, surfaceY, lz, STONE);
                worldSurface.update(lx, Math.max(surfaceY, seaLevel), lz, surfaceY < seaLevel ? WATER : STONE);
            }
        }
    }

    @Override
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        novigenBiomeSource.initForSeed(level.getSeed());
        try {
            super.applyBiomeDecoration(level, chunk, structureManager);
        } catch (RuntimeException e) {
            if (!messageContains(e, "asking a region for a chunk out of bound")) {
                throw e;
            }
            // GregTechCEu's ore mixin (tail of this method) was aborted by the out-of-region lookup: place its veins now.
            AshfallGtOres.placeVeinsFallback(this, level, chunk, e);
        }

        ChunkPos chunkPos = chunk.getPos();
        RandomSource rand = RandomSource.create(level.getSeed() ^ (chunkPos.x() * 341873128712L + chunkPos.z() * 132897987541L));
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int seaLevel = getSeaLevel();

        // Custom Novigen procedural trees & rocky forest outcrops
        AshfallTrees.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Reeds, seagrass and lily pads along rivers
        AshfallRiverLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Living ponds, lakes and rivers: lily pad meadows, shallows plants, softened muddy mossy banks with foliage
        AshfallWaterLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Underwater plants: sea lettuce, eelgrass, bull and golden kelp
        AshfallSeaLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Fallen logs on forest floors (after RTG's DecoFallenTree)
        AshfallFallenTrees.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Noise-patch flower fields (after RTG's DecoFlowersRTG)
        AshfallFlowerFields.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Wild land plants (buttercup, yarrow, heather, lavender, sedge, foxglove, fireweed, cattail)
        AshfallWildPlants.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);
        AshfallWildPlants.populateShallows(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Grass, flowers, shrubs and Dynamic Trees bushes on archipelago islands and islets (their biome features leave them bare)
        AshfallIslandLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Forest floor undergrowth (grass, ferns, woodland flowers, mushrooms, berry bushes)
        AshfallForestFloor.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Alpine plants, shrubs, moss and rock boulders on and around mountain ranges
        if (AshfallConfig.enableMountainLife) {
            AshfallMountainLife.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);
        }

        // Lush cave and dripstone cave blocks, placed directly so they do not depend on vanilla's biome feature pipeline
        AshfallCaveDecor.populateChunk(level, this, chunkPos, novigenBiomeSource, structureManager, rand);

        // TFC-style rock provinces and strata, after every ore vein is in place
        AshfallRockLayers.populateChunk(level, chunkPos, novigenBiomeSource);

        // Weathered ruins in fitting land biomes (terrain untouched, so SeedGen LOD parity holds)
        if (AshfallConfig.enableRuins) {
            AshfallRuins.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, structureManager, level.getSeed());
        }

        // Tinkers' Construct smeltery beside every village blacksmith (skipped when Tinkers' Construct is absent)
        if (AshfallConfig.enableVillageSmeltery) {
            AshfallVillageSmeltery.populateChunk(level, chunkPos, structureManager);
        }

        // Half slabs on the steps of cave floors and ceilings (underground only)
        AshfallCaveSlabsGen.populateChunk(level, chunkPos, rand);

        // Geysers and hot springs on volcanic ground
        AshfallGeysers.populateChunk(level, chunkPos, novigenBiomeSource, seaLevel, rand);

        // Cobblestone boulders (GT:NH 2.9 SettingsConfig.enableCobblestoneBoulders)
        if (AshfallConfig.enableCobblestoneBoulders && rand.nextInt(14) == 0) {
            int bx = minX + 4 + rand.nextInt(8);
            int bz = minZ + 4 + rand.nextInt(8);
            int by = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz);
            if (by > seaLevel + 1 && AshfallSiteRules.boulderSiteOk(level, bx, by, bz, seaLevel)
                    && level.getBlockState(new BlockPos(bx, by - 1, bz)).is(Blocks.GRASS_BLOCK)
                    && Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx + 3, bz) - by) <= 1
                    && Math.abs(level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, bx, bz + 3) - by) <= 1
                    && !AshfallTrees.hasTreeNear(level, bx, by, bz, new BlockPos.MutableBlockPos())
                    && !AshfallTrees.snowTopNear(level, bx, by, bz, 4, seaLevel, new BlockPos.MutableBlockPos())) {
                placeBoulder(level, new BlockPos(bx, by, bz), rand);
            }
        }

        // Underground water lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLakes)
        if (AshfallConfig.generateUndergroundLakes && AshfallConfig.generateCaveFluids && rand.nextInt(12) == 0) {
            BlockPos pocketPos = new BlockPos(minX + 4 + rand.nextInt(8), 12 + rand.nextInt(36), minZ + 4 + rand.nextInt(8));
            if (structureManager.getAllStructuresAt(pocketPos).isEmpty()) {
                placeSmallPocket(level, pocketPos, WATER, rand);
            }
        }

        // Underground lava lakes (GT:NH 2.9 SettingsConfig.generateUndergroundLavaLakes)
        if (AshfallConfig.generateUndergroundLavaLakes && AshfallConfig.generateCaveFluids && rand.nextInt(18) == 0) {
            BlockPos pocketPos = new BlockPos(minX + 4 + rand.nextInt(8), -48 + rand.nextInt(44), minZ + 4 + rand.nextInt(8));
            if (structureManager.getAllStructuresAt(pocketPos).isEmpty()) {
                placeSmallPocket(level, pocketPos, LAVA, rand);
            }
        }

        // Extra emeralds in mountain biomes (GT:NH 2.9 SettingsConfig.generateEmeralds)
        if (AshfallConfig.generateEmeralds) {
            Holder<Biome> centerBiome = novigenBiomeSource.getBiomeAtBlock(minX + 8, minZ + 8);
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

        // Last pass: no pockets of air inside the sea (carvers, features and structures can leave them)
        floodSeaAir(level, chunkPos, seaLevel);

        // Whatever placed them (Novigen, Dynamic Trees, biome features), trees must stand on soil and not on snowy peaks
        AshfallTreeGuard.sweep(level, chunkPos, seaLevel);

        // Very last: drop leaf clumps that float with no trunk, branch or ground under them (orphaned crowns)
        AshfallLeafSweep.sweep(level, chunkPos);

        // And the snow layers that were lying on removed trees or crowns (or anything else that is gone): no snow floating in the air
        AshfallSnowCleanup.dropUnsupported(level, chunkPos);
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

    private void placeBoulder(WorldGenLevel level, BlockPos center, RandomSource rand) {
        int radius = 1 + rand.nextInt(2);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -1; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx * dx + dy * dy + dz * dz <= radius * radius + rand.nextInt(2)) {
                        p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                        BlockState cur = level.getBlockState(p);
                        if (cur.isAir() || cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.DIRT)) {
                            BlockState boulderBlock = rand.nextInt(3) == 0
                                    ? Blocks.MOSSY_COBBLESTONE.defaultBlockState()
                                    : Blocks.COBBLESTONE.defaultBlockState();
                            level.setBlock(p, boulderBlock, 2);
                        }
                    }
                }
            }
        }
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
            HolderGetter.Provider registries,
            ChunkGeneratorStructureState structureState,
            StructureManager structureManager,
            ChunkAccess chunk,
            StructureTemplateManager templateManager,
            ResourceKey<Level> dimension) {
        return super.createStructures(registries, structureState, structureManager, chunk, templateManager, dimension)
                .thenApply(resultChunk -> {
                    filterStructures(registries, resultChunk);
                    return resultChunk;
                });
    }

    private void filterStructures(HolderGetter.Provider registries, ChunkAccess chunk) {
        Registry<Structure> structureRegistry = (registries instanceof net.minecraft.core.RegistryAccess ra)
                ? ra.lookupOrThrow(Registries.STRUCTURE)
                : null;
        Map<Structure, StructureStart> starts = chunk.getAllStarts();
        if (starts.isEmpty() || structureRegistry == null) return;

        int seaLevel = getSeaLevel();
        ChunkPos chunkPos = chunk.getPos();
        int centerX = chunkPos.getMiddleBlockX();
        int centerZ = chunkPos.getMiddleBlockZ();
        StructureStart emptyStart = null;

        for (Map.Entry<Structure, StructureStart> entry : List.copyOf(starts.entrySet())) {
            Structure structure = entry.getKey();
            StructureStart start = entry.getValue();
            if (start == null || start.getPieces().isEmpty()) continue;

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

            if (isMineshaft && !AshfallConfig.generateMineshafts) {
                chunk.setStartForStructure(structure, new StructureStart(structure, chunkPos, 0, new PiecesContainer(List.of())));
                continue;
            }

            if (isVillage) {
                if (!AshfallConfig.generateVillages || !isFlatDryGroundForVillage(centerX, centerZ, seaLevel)) {
                    chunk.setStartForStructure(structure, new StructureStart(structure, chunkPos, 0, new PiecesContainer(List.of())));
                    logRejected(id, chunkPos, "village site (water, coast or steep ground)");
                } else {
                    levelVillage(start);
                }
            } else if (isOutpost) {
                if (!isSuitableGroundForOutpost(centerX, centerZ, seaLevel)
                        || !StructureTerrainBlender.areOutpostPiecesGrounded(
                                start, (x, z) -> computeHeight(x, z, seaLevel), seaLevel)) {
                    chunk.setStartForStructure(structure, new StructureStart(structure, chunkPos, 0, new PiecesContainer(List.of())));
                    logRejected(id, chunkPos, "outpost site (water, coast or steep ground)");
                }
            } else if (isMansion) {
                if (!isSuitableGroundForMansion(start, seaLevel)) {
                    chunk.setStartForStructure(structure, new StructureStart(structure, chunkPos, 0, new PiecesContainer(List.of())));
                    logRejected(id, chunkPos, "mansion site (water, coast or steep ground)");
                }
            }
        }
    }

    private static void logRejected(Identifier id, ChunkPos chunkPos, String reason) {
        if (AshfallConfig.enableWorldgenDiagnostics) {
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
                            x + AshfallConfig.landmassOffsetX,
                            z + AshfallConfig.landmassOffsetZ);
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
                            sx + AshfallConfig.landmassOffsetX,
                            sz + AshfallConfig.landmassOffsetZ);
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
                            sx + AshfallConfig.landmassOffsetX,
                            sz + AshfallConfig.landmassOffsetZ);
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

    public int getBaseHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor level, RandomState randomState) {
        int surfaceY = computeHeight(x, z, getSeaLevel());
        if (types == Heightmap.Types.WORLD_SURFACE_WG || types == Heightmap.Types.WORLD_SURFACE) {
            return Math.max(surfaceY, getSeaLevel());
        }
        return surfaceY;
    }

    @Override
    public int getFirstFreeHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor level, RandomState randomState) {
        return getBaseHeight(x, z, types, level, randomState);
    }

    @Override
    public int getFirstOccupiedHeight(int x, int z, Heightmap.Types types, LevelHeightAccessor level, RandomState randomState) {
        return getBaseHeight(x, z, types, level, randomState) - 1;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        int minY = getMinY();
        int height = getGenDepth();
        int seaLevel = getSeaLevel();
        int surfaceY = computeHeight(x, z, seaLevel);
        NoiseColumn col = new NoiseColumn(minY, height);
        for (int i = 0; i < height; i++) {
            int y = minY + i;
            if (y <= surfaceY) {
                col.setSolid(i);
            } else if (y <= seaLevel) {
                col.setFluid(i, WATER);
            }
        }
        return col;
    }

    @Override
    public void addDebugScreenInfo(BiConsumer<String, String> info, RandomState randomState, BlockPos pos, SamplerContext context) {
        info.accept("ashfall_terrain", "Ashfall Terrain (26.4.1 NeoForge) | Continental=" + novigenBiomeSource.isContinental());
        ContinentalNoise continents = novigenBiomeSource.getContinents();
        if (continents != null) {
            float dist = continents.getValue(pos.getX() + AshfallConfig.landmassOffsetX, pos.getZ() + AshfallConfig.landmassOffsetZ);
            info.accept("ashfall_coast", String.format("Coast Distance: %.1f", dist));
        }
    }

    private int computeHeight(int wx, int wz, int seaLevel) {
        return AshfallColumns.rawHeight(novigenBiomeSource, wx, wz, seaLevel);
    }
}
