package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.seedgen.VoxySeedGen;
import me.cortex.voxy.seedgen.sample.ColumnSampler;
import me.cortex.voxy.seedgen.sample.SampleQuality;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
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
import rwg2.util.ContinentalNoise;
import rwg2.util.NoiseGenerator;
import rwg2.worldgen.RwgBiomeSource;
import rwg2.worldgen.RwgTerrain;

/**
 * SeedGen terrain for worlds made by rwg2 (our Realistic World Gen 2 port): the height, biome, surface and water of every column are computed by calling
 * rwg2's own code (RwgTerrain.computeHeight, RwgBiomeSource, the same surface rules as RwgChunkGenerator.buildSurface) from the seed, on the client, without a server.
 * Only loaded when the rwg2 mod is present (it is a compile time dependency only). Draws terrain, trees, foliage, and structures across LODs.
 */
public final class Rwg2Terrain implements TileGenerator, ColumnSampler {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    private static final BlockState WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    private static final BlockState RED_SAND = Blocks.RED_SAND.defaultBlockState();
    private static final BlockState TERRACOTTA = Blocks.TERRACOTTA.defaultBlockState();
    private static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState BASALT = Blocks.BASALT.defaultBlockState();
    private static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    private static final BlockState[] CANYON_BANDS = {
            Blocks.WHITE_TERRACOTTA.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
            Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState(), Blocks.RED_TERRACOTTA.defaultBlockState(),
            Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState()
    };

    private final long seed;
    private final RwgBiomeSource biomes;
    private final int minY;
    private final int maxY;
    private final int seaLevel;
    private final ThreadLocal<ColumnSpans> columns;
    private final ThreadLocal<TreeCover.Canopy> canopies = ThreadLocal.withInitial(TreeCover.Canopy::new);
    private final StructureCover.Sites structureSites = new StructureCover.Sites();
    private final ThreadLocal<StructureCover> structureCovers;
    private final ThreadLocal<int[]> structureBases = ThreadLocal.withInitial(() -> new int[1]);

    private Rwg2Terrain(long seed, RwgBiomeSource biomes, int minY, int height, int seaLevel, ModStructures.World modStructures) {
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

    /** @param continental the biome source's own flag from level.dat (default true) */
    public static Rwg2Terrain create(long seed, boolean continental, RegistryAccess access, Holder<NoiseGeneratorSettings> settings, int minY, int height, int seaLevel, WorldBasis basis) {
        HolderLookup.RegistryLookup<Biome> lookup = access.lookupOrThrow(Registries.BIOME);
        RwgBiomeSource source = new RwgBiomeSource(lookup, continental);
        source.initForSeed(seed);
        //trees: SeedGen reads every biome's own tree definitions (BiomeTrees) and places them like the other SeedGen terrains; a plain noise generator over rwg2's biome source stands in for the ChunkGenerator it asks about (no level, nothing server side)
        ChunkGenerator standIn = new NoiseBasedChunkGenerator(source, settings);
        BiomeTrees.read(access, source.possibleBiomes(), minY, minY + height, seaLevel + 8, standIn, null);
        ModStructures.World modStructures = null;
        if (basis != null) {
            try {
                modStructures = ModStructures.read(basis, standIn);
            } catch (Throwable t) {
                VoxySeedGen.LOGGER.warn("Voxy SeedGen: could not read modded structures for rwg2 ({})", t.toString());
            }
        }
        VoxySeedGen.LOGGER.info("Voxy SeedGen: rwg2 terrain from seed {} (continental {}, y {}..{}, sea level {})", seed, continental, minY, minY + height, seaLevel);
        return new Rwg2Terrain(seed, source, minY, height, seaLevel, modStructures);
    }

    @Override
    public int surfaceHeight(int x, int z, SampleQuality quality, int stride) {
        return this.rawHeight(this.biomes.getTerrainNoise(), this.biomes.getContinents(), x, z);
    }

    @Override
    public Holder<Biome> biome(int x, int y, int z) {
        return this.biomes.getBiomeAtBlock(x, z);
    }

    public long seed() { return this.seed; }
    public int minY() { return this.minY; }
    public int maxY() { return this.maxY; }

    public boolean buildTile(int originX, int originZ, int width, int stride, TerrainSettings settings, SeedTerrain.ColumnSink sink) {
        if (((originX | originZ | width) & 15) != 0) {
            throw new IllegalArgumentException("A tile must cover whole chunks, not " + width + " blocks from " + originX + ", " + originZ);
        }
        ColumnSpans column = this.columns.get();
        StructureCover structures = this.structureCovers.get();
        int[] structureBase = this.structureBases.get();
        if (settings.structures() && stride <= 8) {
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

    private static final TreeCover.Rule FALLBACK_SPRUCE = TreeCover.Rule.single(3.2, TreeSpecies.SPRUCE);
    private static final TreeCover.Rule FALLBACK_TAIGA_SPARSE = TreeCover.Rule.single(1.2, TreeSpecies.SPRUCE);
    private static final TreeCover.Rule FALLBACK_OAK = TreeCover.Rule.single(2.8, TreeSpecies.OAK);
    private static final TreeCover.Rule FALLBACK_DARK_OAK = TreeCover.Rule.single(4.0, TreeSpecies.DARK_OAK);
    private static final TreeCover.Rule FALLBACK_BIRCH = TreeCover.Rule.single(2.8, TreeSpecies.BIRCH);
    private static final TreeCover.Rule FALLBACK_ACACIA = TreeCover.Rule.single(0.9, TreeSpecies.ACACIA);
    private static final TreeCover.Rule FALLBACK_JUNGLE = TreeCover.Rule.single(4.5, TreeSpecies.MEGA_JUNGLE);
    private static final TreeCover.Rule FALLBACK_PLAINS = TreeCover.Rule.single(0.25, TreeSpecies.OAK);

    private int rawHeight(NoiseGenerator noise, ContinentalNoise continents, int wx, int wz) {
        return RwgTerrain.computeHeight(
                noise,
                continents,
                wx,
                wz,
                this.seaLevel,
                this.biomes.flatness(wx, wz),
                this.biomes.getClimateTemp(wx, wz),
                this.biomes.getClimateRain(wx, wz)
        );
    }

    private boolean isNearVolcano(ContinentalNoise continents, int wx, int wz) {
        if (continents == null) return false;
        long packed = continents.getVolcanoCoordinates(wx + rwg2.config.Rwg2Config.landmassOffsetX, wz + rwg2.config.Rwg2Config.landmassOffsetZ);
        if (packed == Long.MIN_VALUE) return false;
        float vx = ContinentalNoise.unpackVolcanoX(packed);
        float vz = ContinentalNoise.unpackVolcanoY(packed);
        double dx = (wx + rwg2.config.Rwg2Config.landmassOffsetX) - vx;
        double dz = (wz + rwg2.config.Rwg2Config.landmassOffsetZ) - vz;
        return dx * dx + dz * dz < ContinentalNoise.VOLCANO_RADIUS * ContinentalNoise.VOLCANO_RADIUS;
    }

    private static boolean isBadlandsBiome(Holder<Biome> biome) {
        return biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.WOODED_BADLANDS);
    }

    private static BlockState canyonBand(NoiseGenerator noise, int y) {
        float n = 3.0f + noise.noise1(y / 5.0f) * 8.0f;
        n = n < 0.0f ? 0.0f : n > 5.9f ? 5.9f : n;
        return CANYON_BANDS[(int) n];
    }

    private static int skyLightUnderWater(int depth) {
        return Mth.clamp(15 - depth, 0, 15);
    }

    /** the block states of one column bottom to top, indexed by y - minY (heights are relative like in every other SeedGen column builder) */
    private ThreadLocal<BlockState[]> scratch;

    private void build(ColumnSpans column, int wx, int wz, int stride, TerrainSettings settings, StructureCover structures, int[] structureBase) {
        ContinentalNoise continents = this.biomes.getContinents();
        NoiseGenerator noise = this.biomes.getTerrainNoise();
        int sea = this.seaLevel;
        int minY = this.minY;
        int maxYInclusive = this.maxY - 1;
        Holder<Biome> biome = this.biomes.getBiomeAtBlock(wx, wz);
        String biomeId = biome.unwrapKey().map(k -> k.location().toString()).orElse("");

        int surfaceY = Math.max(minY + 5, Math.min(maxYInclusive - 4, this.rawHeight(noise, continents, wx, wz)));
        int height = this.maxY - minY;
        BlockState[] states = this.scratch.get();
        for (int i = 0; i < height; i++) states[i] = AIR;

        // bedrock floor, stone, water (rwg2 fillFromNoise)
        for (int y = minY; y < minY + 5; y++) {
            boolean bedrock = y == minY || ((wx * 31 + wz * 17 + y * 13) & 3) == 0;
            states[y - minY] = bedrock ? BEDROCK : DEEPSLATE;
        }
        for (int y = minY + 5; y <= surfaceY; y++) states[y - minY] = y < 0 ? DEEPSLATE : STONE;
        for (int y = surfaceY + 1; y <= sea; y++) states[y - minY] = WATER;

        // surface (rwg2 buildSurface): topY is the first free y above the world surface
        int topY = Math.max(surfaceY, sea) + 1;
        int selfH = topY - 1;
        int hL = (wx & 15) > 0 ? Math.max(this.rawHeight(noise, continents, wx - 1, wz), sea) : this.rawHeight(noise, continents, wx - 1, wz);
        int hR = (wx & 15) < 15 ? Math.max(this.rawHeight(noise, continents, wx + 1, wz), sea) : this.rawHeight(noise, continents, wx + 1, wz);
        int hD = (wz & 15) > 0 ? Math.max(this.rawHeight(noise, continents, wx, wz - 1), sea) : this.rawHeight(noise, continents, wx, wz - 1);
        int hU = (wz & 15) < 15 ? Math.max(this.rawHeight(noise, continents, wx, wz + 1), sea) : this.rawHeight(noise, continents, wx, wz + 1);
        int maxDiff = Math.max(Math.max(Math.abs(selfH - hL), Math.abs(selfH - hR)), Math.max(Math.abs(selfH - hD), Math.abs(selfH - hU)));
        float detailNoise = noise.noise2(wx * 0.16f, wz * 0.16f);
        boolean isVolcano = this.isNearVolcano(continents, wx, wz) || biomeId.equals("biomesoplenty:volcano");

        float canyonVal = RwgTerrain.canyonMask(noise, wx, wz);
        if (!isVolcano && topY >= sea - 1 && ((canyonVal + detailNoise * 0.16f > 0.48f) || (isBadlandsBiome(biome) && canyonVal > 0.28f))) {
            this.paintCanyon(states, noise, wx, wz, topY, maxDiff, sea, minY);
        } else {
            BlockState topBlock = GRASS;
            BlockState fillerBlock = DIRT;
            if (isVolcano && topY > sea + 18) {
                topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                fillerBlock = BASALT;
            } else if (biomeId.equals("biomesoplenty:volcanic_plains")) {
                topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                fillerBlock = BASALT;
            } else if (biomeId.startsWith("terralith:")) {
                String p = biomeId.substring("terralith:".length());
                if (p.equals("gravel_desert") || p.equals("gravel_beach")) {
                    topBlock = GRAVEL;
                    fillerBlock = GRAVEL;
                } else if (p.contains("desert") || p.contains("sands") || p.contains("oasis") || p.equals("sandstone_valley")) {
                    topBlock = SAND;
                    fillerBlock = SANDSTONE;
                } else if (p.contains("mesa") || p.contains("bryce") || p.contains("badlands")) {
                    topBlock = p.startsWith("white") ? SAND : RED_SAND;
                    fillerBlock = TERRACOTTA;
                } else if (p.equals("yellowstone") || p.contains("volcanic") || p.equals("basalt_cliffs")) {
                    topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                    fillerBlock = BASALT;
                } else if (p.contains("glacial") || p.contains("frozen") || p.equals("snowy_shield") || p.equals("ice_marsh")) {
                    topBlock = topY >= sea ? SNOW_BLOCK : GRAVEL;
                    fillerBlock = DIRT;
                } else if (p.contains("cliffs") || p.contains("spires") || p.contains("peaks")) {
                    topBlock = maxDiff >= 2 ? STONE : GRAVEL;
                    fillerBlock = STONE;
                } else if (p.contains("ashen") || p.equals("fractured_savanna")) {
                    topBlock = COARSE_DIRT;
                    fillerBlock = DIRT;
                }
            } else if (biome.is(Biomes.DESERT) || biome.is(Biomes.BEACH) || biomeId.equals("biomesoplenty:dune_beach") || biomeId.equals("biomesoplenty:lush_desert")) {
                topBlock = SAND;
                fillerBlock = SANDSTONE;
            } else if (biome.is(Biomes.SNOWY_BEACH) || biomeId.equals("biomesoplenty:cold_desert")) {
                topBlock = topY > sea + 4 && maxDiff < 2 ? SNOW_BLOCK : SAND;
                fillerBlock = SAND;
            } else if (biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS)) {
                topBlock = RED_SAND;
                fillerBlock = TERRACOTTA;
            } else if (biome.is(Biomes.STONY_SHORE) || biome.is(Biomes.STONY_PEAKS) || biomeId.equals("biomesoplenty:gravel_beach") || biomeId.equals("biomesoplenty:crag")) {
                topBlock = maxDiff >= 2 || topY > sea + 12 ? STONE : GRAVEL;
                fillerBlock = STONE;
            } else if (biomeId.equals("biomesoplenty:wasteland") || biomeId.equals("biomesoplenty:wasteland_steppe")) {
                topBlock = maxDiff >= 2 ? GRAVEL : COARSE_DIRT;
                fillerBlock = DIRT;
            } else if (biome.is(Biomes.JAGGED_PEAKS) || biome.is(Biomes.ICE_SPIKES)) {
                topBlock = topY > 110 || maxDiff < 2 ? SNOW_BLOCK : STONE;
                fillerBlock = STONE;
            } else if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.SNOWY_TAIGA) || biomeId.startsWith("biomesoplenty:snowy_") || biomeId.equals("biomesoplenty:wintry_origin_valley")) {
                topBlock = topY >= sea ? SNOW_BLOCK : GRAVEL;
                fillerBlock = DIRT;
            } else if (topY < sea - 1) {
                topBlock = detailNoise > 0.15f ? GRAVEL : SAND;
                fillerBlock = DIRT;
            } else if (topY > sea + 85 + detailNoise * 10.0f && maxDiff <= 2) {
                topBlock = SNOW_BLOCK;
                fillerBlock = STONE;
            } else if (maxDiff >= 3 || (topY > 92 + detailNoise * 7.0f && maxDiff >= 2) || topY > 136 + detailNoise * 10.0f) {
                float strata = noise.noise2(wx * 0.055f, wz * 0.055f + topY * 0.14f);
                if (maxDiff == 2 && topY < 130 && detailNoise < -0.15f) {
                    topBlock = GRAVEL;
                } else if (strata > 0.30f) {
                    topBlock = Blocks.ANDESITE.defaultBlockState();
                } else if (strata < -0.35f) {
                    topBlock = topY > 140 ? DEEPSLATE : Blocks.TUFF.defaultBlockState();
                } else {
                    topBlock = STONE;
                }
                fillerBlock = STONE;
            } else if (!biomeId.startsWith("minecraft:") && !biomeId.startsWith("terralith:") && !biomeId.startsWith("biomesoplenty:")) {
                String path = biomeId.contains(":") ? biomeId.substring(biomeId.indexOf(':') + 1) : biomeId;
                float baseTemp = biome.value().getBaseTemperature();
                if (biome.is(BiomeTags.IS_BADLANDS) || path.contains("badlands") || path.contains("mesa") || path.contains("canyon")) {
                    topBlock = RED_SAND;
                    fillerBlock = TERRACOTTA;
                } else if (biome.is(BiomeTags.IS_BEACH) || path.contains("desert") || path.contains("dunes")
                        || path.contains("sands") || path.contains("oasis")
                        || (baseTemp >= 1.5f && !biome.is(BiomeTags.IS_SAVANNA) && !biome.is(BiomeTags.IS_JUNGLE))) {
                    topBlock = SAND;
                    fillerBlock = SANDSTONE;
                } else if (path.contains("volcan") || path.contains("basalt") || path.contains("caldera")) {
                    topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                    fillerBlock = BASALT;
                } else if (path.contains("ashen") || path.contains("wasteland")) {
                    topBlock = maxDiff >= 2 ? GRAVEL : COARSE_DIRT;
                    fillerBlock = DIRT;
                } else if (baseTemp < 0.15f || path.contains("snow") || path.contains("frozen") || path.contains("glacial")
                        || path.contains("ice") || path.contains("tundra") || path.contains("wintry")) {
                    topBlock = topY >= sea ? SNOW_BLOCK : GRAVEL;
                    fillerBlock = DIRT;
                } else if ((biome.is(BiomeTags.IS_MOUNTAIN) || path.contains("crag") || path.contains("cliffs")
                        || path.contains("peaks") || path.contains("spires")) && maxDiff >= 2) {
                    topBlock = STONE;
                    fillerBlock = STONE;
                }
            }

            int depth = 0;
            for (int y = topY; y >= Math.max(minY + 1, topY - 4); y--) {
                int idx = y - minY;
                if (idx < 0 || idx >= height) continue;
                BlockState cur = states[idx];
                if (cur == STONE || cur == DEEPSLATE) {
                    states[idx] = depth == 0 ? topBlock : fillerBlock;
                    depth++;
                }
            }
        }

        // spans, merged by ColumnSpans when neighbours are equal; lights as in the other column builders
        int waterTopRel = sea - minY + 1;
        int groundEnd = Math.max(surfaceY, sea) - minY + 1;
        BlockState runState = states[0];
        int runStart = 0;
        for (int i = 1; i <= groundEnd; i++) {
            BlockState s = i == groundEnd ? null : states[i];
            if (s != runState) {
                this.addRun(column, runStart, i, runState, biome, waterTopRel, surfaceY - minY);
                runStart = i;
                runState = s;
            }
        }

        // trees and ground cover on dry land, matching RwgTrees clearing/slope/treeline rules
        int top = groundEnd;
        if (surfaceY >= sea) {
            BlockState surfaceBlock = states[Math.max(0, surfaceY - minY)];
            if (settings.trees() && surfaceY < 154 && maxDiff < 4 && isTreeGround(surfaceBlock)) {
                float grove = noise.noise2(wx / 135.0f + 51.0f, wz / 135.0f - 87.0f);
                float cluster = noise.noise2(wx / 30.0f - 13.0f, wz / 30.0f + 41.0f);
                float clearingT = Mth.clamp(((grove * 0.65f + cluster * 0.35f) + 0.05f) / 0.65f, 0.0f, 1.0f);
                float clearing = clearingT * clearingT * (3.0f - 2.0f * clearingT);
                if (clearing > 0.12f) {
                    TreeCover.Rule rule = BiomeTrees.ruleFor(biome);
                    if (rule == null) {
                        rule = fallbackTreeRule(biome, biomeId);
                    } else if (rule.treesPerChunk() > 4.5) {
                        rule = new TreeCover.Rule(4.5, rule.species(), rule.cumulative(), rule.maxReach(), rule.lowest(), rule.highest());
                    }
                    TreeCover.Canopy canopy = this.canopies.get();
                    if (rule != null && TreeCover.sample(this.seed, wx, wz, top, rule, null, canopy, false)) {
                        top = this.addTrees(column, canopy, top, height, biome);
                    }
                }
            }
            if (settings.foliage() && stride == 1 && top == groundEnd && top < height) {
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
        TreeTemplate.Column standing = structures.isEmpty() ? null : structures.coverAt(wx, wz, surfaceY - minY, structureBase);
        if (standing != null) {
            top = this.addStructure(column, standing, structureBase[0], top, height, biome);
        }
        if (top < height) {
            column.add(top, height, AIR, biome, 0, 15);
        }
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
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(Biomes.SNOWY_TAIGA)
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
        } else if (state == AIR) {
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

    private void paintCanyon(BlockState[] states, NoiseGenerator noise, int wx, int wz, int topY, int maxDiff, int sea, int minY) {
        boolean cliff = maxDiff >= 2;
        boolean patch = ((wx * 73856093) ^ (wz * 19349663)) % 5 == 0;
        int depth = 0;
        for (int y = topY; y >= Math.max(minY + 1, Math.max(sea - 2, topY - 48)); y--) {
            int idx = y - minY;
            if (idx < 0 || idx >= states.length) continue;
            BlockState cur = states[idx];
            if (!(cur == STONE || cur == DEEPSLATE)) continue;
            BlockState out;
            if (cliff || depth > 4) out = canyonBand(noise, y);
            else if (topY < sea + 1) out = depth == 0 ? SAND : DIRT;
            else if (depth == 0) out = patch ? COARSE_DIRT : GRASS;
            else out = DIRT;
            states[idx] = out;
            depth++;
        }
    }
}
