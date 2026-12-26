package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.util.NoiseGenerator;

/**
 * Custom procedural tree &amp; rocky forest-floor generator for Novigen.
 *
 * <p>Places multi-scale trees (tall conifers, grand spreading oaks, tall birches, gnarled alpine pines,
 * flat-topped acacias, and jungle giants) using grove/clearing noise, riparian moisture, slope, and
 * alpine treeline elevation so forests cluster naturally instead of scattering uniformly.
 */
public final class NovigenTrees {

    private NovigenTrees() {}

    enum TreeKind {
        TALL_SPRUCE,
        ALPINE_PINE,
        GRAND_OAK,
        DARK_OAK,
        TALL_BIRCH,
        ACACIA,
        JUNGLE_GIANT,
        MANGROVE
    }

    private static float clamp01(float x) {
        return Math.max(0.0f, Math.min(1.0f, x));
    }

    private static float smooth(float edge0, float edge1, float x) {
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }

    public static void populateChunk(
            WorldGenLevel level,
            ChunkPos chunkPos,
            NovigenBiomeSource biomeSource,
            int seaLevel,
            RandomSource rand
    ) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        NoiseGenerator noise = biomeSource.getTerrainNoise();

        // Determine regional grove density around chunk center
        int centerX = minX + 8;
        int centerZ = minZ + 8;
        Holder<Biome> centerBiome = biomeSource.getBiomeAtBlock(centerX, centerZ);
        float baseDensity = biomeTreeDensity(centerBiome);
        if (centerBiome.is(BiomeTags.IS_BADLANDS)) {
            // Badlands lead-in: acacia groves on the dry soil of the outer canyon region, only scattered trees on the canyon mesas
            float lead = NovigenBadlandsLeadIn.leadInFactor(NovigenTerrain.canyonMask(noise, centerX, centerZ, biomeSource.climateAt(centerX, centerZ)[0]));
            baseDensity = 0.10f + 0.50f * lead + (centerBiome.is(Biomes.WOODED_BADLANDS) ? 0.10f : 0.0f);
        }

        // Modest riparian boost along river banks in biomes that can support trees
        if (baseDensity >= 0.04f) {
            float riverProx = NovigenTerrain.riverChannel(noise, biomeSource.getContinents(), centerX, centerZ);
            if (riverProx > 0.15f) {
                baseDensity = Math.min(0.75f, baseDensity + 0.08f);
            }
        }

        if (baseDensity <= 0.005f) {
            return;
        }

        float grove = noise.noise2(centerX / 135.0f + 51.0f, centerZ / 135.0f - 87.0f);
        float cluster = noise.noise2(centerX / 30.0f - 13.0f, centerZ / 30.0f + 41.0f);
        float clearing = smooth(-0.05f, 0.60f, grove * 0.65f + cluster * 0.35f);
        if (NovigenHotSprings.is(centerBiome)) clearing = Math.max(clearing, 0.55f); // no wide clearings: the springs are the open places
        float effectiveDensity = baseDensity * (0.05f + 0.95f * clearing);

        float expectedTrees = effectiveDensity * 4.5f;
        int attempts = (int) expectedTrees + (rand.nextFloat() < (expectedTrees - (int) expectedTrees) ? 1 : 0);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int i = 0; i < attempts; i++) {
            // Dynamic Trees clip branches and leaves at the safe chunk bounds, leaving bare trunks with a lopsided
            // canopy hanging off one side. Keep their trunks in the chunk centre so full canopies fit inside.
            boolean dyn = NovigenDynamicTrees.isAvailable();
            int tx = dyn ? minX + 5 + rand.nextInt(6) : minX + 3 + rand.nextInt(10);
            int tz = dyn ? minZ + 5 + rand.nextInt(6) : minZ + 3 + rand.nextInt(10);
            int ty = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, tx, tz);
            boolean wading = false;
            if (ty <= seaLevel + 1) {
                // Mangrove swamps are flooded: their trees stand on the mud in up to three blocks of water (Dynamic Trees' mangrove does too)
                boolean mangroveSite = biomeSource.getBiomeAtBlock(tx, tz).unwrapKey().map(k -> k.location().getPath().contains("mangrove")).orElse(false);
                if (!mangroveSite) {
                    continue;
                }
                int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, tx, tz);
                if (ty - floor > 3 || floor < seaLevel - 4) {
                    continue;
                }
                ty = floor;
                wading = true;
            }
            if (ty >= level.getMaxBuildHeight() - 28) {
                continue;
            }
            // Rocky Ridges: no trees in the wash zone and the lichen band (the first three blocks above the water), only further up
            if (ty < seaLevel + 4 && NovigenRockyRidges.is(biomeSource.getBiomeAtBlock(tx, tz))) {
                continue;
            }

            // Treeline: trees thin out over the last 30 blocks below the tree line (which sits under the snow line) and stop there,
            // so no trees on snowy peaks or bare summit rock. Same line the snow and rock rules use.
            int treeLine = NovigenColumns.treeLine(biomeSource, tx, tz, seaLevel);
            float treeline = 1.0f - smooth(treeLine - 30.0f, treeLine, ty);
            if (treeline <= 0.02f || rand.nextFloat() > treeline) {
                continue;
            }

            // Slope check inside safe neighbor range
            int slope = localSlope(level, tx, tz, ty);
            if (slope >= 4) {
                continue;
            }
            if (slope >= 2 && rand.nextFloat() > 0.45f) {
                continue;
            }

            BlockState at = level.getBlockState(pos.set(tx, ty, tz));
            if (at.isCollisionShapeFullBlock(level, pos) && !at.is(BlockTags.LEAVES) && !at.is(BlockTags.LOGS)) {
                continue; // a great rock stands here since the ground was measured
            }

            pos.set(tx, ty - 1, tz);
            BlockState ground = level.getBlockState(pos);
            // Snowy lowlands are covered by snow layers or a snow block over real soil; the tree roots in that soil
            int snowDepth = 0;
            for (int d = 1; d <= 4; d++) {
                BlockState s = level.getBlockState(pos.set(tx, ty - d, tz));
                if (s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK)) {
                    snowDepth = d;
                } else {
                    break;
                }
            }
            if (snowDepth > 0) {
                BlockState soil = level.getBlockState(pos.set(tx, ty - 1 - snowDepth, tz));
                if (soil.is(Blocks.DIRT) || soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.COARSE_DIRT) || soil.is(Blocks.PODZOL)) {
                    ground = soil;
                }
            }
            if (snowTopNear(level, tx, ty, tz, 3, seaLevel, pos)) {
                continue;
            }
            if (!isTreeGround(ground) || !isSupported(level, tx, ty, tz, 2, pos)) {
                continue;
            }

            // Guarantee traversable spacing between trunks (5 blocks clearance for DynamicTrees canopies)
            if (hasNearbyTrunk(level, chunkPos, tx, ty, tz, 5, pos)) {
                continue;
            }

            Holder<Biome> biome = biomeSource.getBiomeAtBlock(tx, tz);
            float localDens = biomeTreeDensity(biome);
            if (localDens <= 0.01f) {
                continue;
            }

            TreeKind kind = pickTreeKind(biome, ty, slope, rand);
            if (kind == null) {
                continue;
            }


            if (NovigenDynamicTrees.isAvailable()
                    && (!isUprightSite(level, tx, ty, tz, pos, wading) || hasBranchConflict(level, chunkPos, tx, ty, tz, pos))) {
                // Dynamic Trees bend toward free space: only plant on level, open ground so trunks grow upright
                continue;
            }

            // Clear the snow over the soil (kept to restore if the tree fails): the trunk stands on the soil, not on the snow
            BlockState[] cleared = new BlockState[snowDepth];
            for (int d = 0; d < snowDepth; d++) {
                pos.set(tx, ty - 1 - d, tz);
                cleared[d] = level.getBlockState(pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
            int baseY = ty - snowDepth;
            boolean placed = true;
            if (NovigenDynamicTrees.isAvailable()) {
                placed = NovigenDynamicTrees.tryPlaceTree(level, chunkPos, biome, tx, baseY, tz, ground, kind, rand);
            } else {
                placeTree(level, chunkPos, tx, baseY, tz, kind, rand, pos);
            }
            if (!placed) {
                for (int d = 0; d < snowDepth; d++) {
                    level.setBlock(pos.set(tx, ty - 1 - d, tz), cleared[d], 2);
                }
            }
        }

        if (centerBiome.is(BiomeTags.IS_BADLANDS)) {
            scatterDeadBushes(level, chunkPos, seaLevel, rand, pos);
        }
    }

    /** Dry scrub for canyon country: dead bushes on the dirt, sand and terracotta between the trees. */
    private static void scatterDeadBushes(WorldGenLevel level, ChunkPos chunkPos, int seaLevel, RandomSource rand, BlockPos.MutableBlockPos pos) {
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        for (int i = 0; i < 12; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
            if (y <= seaLevel + 1) continue;
            pos.set(x, y, z);
            BlockState bush = Blocks.DEAD_BUSH.defaultBlockState();
            if (level.getBlockState(pos).isAir() && bush.canSurvive(level, pos)) {
                level.setBlock(pos, bush, 2);
            }
        }
    }

    static float biomeTreeDensity(Holder<Biome> biome) {
        String id = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
        if (id.equals("novigen:ruby_ranges")) {
            return 0.40f; // spruce on the foothills, thinning out into the bare rock
        }
        if (id.equals("novigen:emerald_mountains")) {
            return 0.55f; // dense spruce forest at the foot; the tree line thins it out going up
        }
        if (id.equals(NovigenSandSwept.ID)) {
            return 0.30f; // acacia groves on the dry soil pockets only (sand takes no tree), wide flat crowns with sand between them
        }
        if (id.equals(NovigenHotSprings.ID)) {
            return 0.85f; // tall spruce wood on every shore and island (the mats and the sinter take no tree)
        }
        if (id.equals(NovigenDells.ID)) {
            return 0.85f; // pine, oak and maple forest on every rim and on the pillar tops
        }
        if (id.equals(NovigenRockyRidges.ID)) {
            return 0.75f; // pines on the soil between the whalebacks and in the clefts (the bare rock takes no tree), see NovigenRockyRidges
        }
        if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_DEEP_OCEAN)
                || biome.is(BiomeTags.IS_BEACH) || biome.is(Biomes.DESERT)
                || biome.is(Biomes.ICE_SPIKES) || biome.is(Biomes.STONY_SHORE)
                || id.contains("desert") || id.contains("glacier") || id.contains("wasteland")) {
            return 0.0f;
        }
        if (id.contains("mangrove")) {
            return 0.5f;
        }
        if (biome.is(Biomes.DARK_FOREST) || biome.is(Biomes.OLD_GROWTH_PINE_TAIGA)
                || biome.is(Biomes.OLD_GROWTH_SPRUCE_TAIGA) || biome.is(BiomeTags.IS_JUNGLE)
                || id.contains("redwood") || id.contains("rainforest") || id.contains("mystic_grove")) {
            return 0.65f;
        }
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_FOREST)
                || id.contains("forest") || id.contains("woods") || id.contains("taiga")
                || id.contains("grove") || id.contains("orchard")) {
            return 0.42f;
        }
        if (biome.is(Biomes.WINDSWEPT_FOREST) || biome.is(Biomes.SWAMP)) {
            return 0.22f;
        }
        if (biome.is(Biomes.WINDSWEPT_HILLS) || biome.is(Biomes.RIVER)
                || id.contains("highland") || id.contains("alpine") || id.contains("foothills")) {
            return 0.08f;
        }
        if (biome.is(BiomeTags.IS_SAVANNA) || biome.is(Biomes.MEADOW)
                || id.contains("steppe") || id.contains("prairie") || id.contains("meadow")) {
            return 0.05f;
        }
        if (biome.is(Biomes.SNOWY_PLAINS)) {
            return 0.14f; // spruce groves with open snow between them (the grove noise clusters them), no longer a bare white plain
        }
        if (id.contains("muskeg") || id.contains("tundra")) {
            return 0.06f; // sparse, the biome is meant to look open
        }
        if (biome.is(Biomes.PLAINS) || biome.is(Biomes.SUNFLOWER_PLAINS)) {
            return 0.02f;
        }
        if (biome.is(Biomes.STONY_PEAKS) || biome.is(Biomes.JAGGED_PEAKS)) {
            return 0.01f;
        }
        // Canyon plateaus and mesa tops (wooded badlands is a real woodland, plain and eroded badlands carry scattered scrub trees)
        if (biome.is(Biomes.WOODED_BADLANDS)) {
            return 0.36f;
        }
        if (biome.is(Biomes.BADLANDS)) {
            return 0.16f;
        }
        if (biome.is(Biomes.ERODED_BADLANDS)) {
            return 0.09f;
        }
        return 0.10f;
    }

    private static TreeKind pickTreeKind(Holder<Biome> biome, int y, int slope, RandomSource rand) {
        String id = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
        if (biome.is(BiomeTags.IS_BADLANDS)) {
            // oaks and acacias, no alpine conifers on the red plateaus
            float r = rand.nextFloat();
            if (biome.is(Biomes.WOODED_BADLANDS)) {
                return r < 0.45f ? TreeKind.GRAND_OAK : (r < 0.80f ? TreeKind.ACACIA : TreeKind.DARK_OAK);
            }
            return r < 0.72f ? TreeKind.ACACIA : (r < 0.86f ? TreeKind.DARK_OAK : TreeKind.GRAND_OAK);
        }
        if (id.contains("mangrove")) {
            return TreeKind.MANGROVE;
        }
        if (id.equals(NovigenRockyRidges.ID)) {
            return rand.nextFloat() < 0.65f ? TreeKind.ALPINE_PINE : TreeKind.TALL_SPRUCE; // wind-bent pines with some spruce
        }
        if (y > 118 || slope >= 2) {
            return rand.nextFloat() < 0.55f ? TreeKind.ALPINE_PINE : TreeKind.TALL_SPRUCE;
        }
        if (biome.is(BiomeTags.IS_JUNGLE) || id.contains("jungle") || id.contains("rainforest")) {
            return rand.nextFloat() < 0.7f ? TreeKind.JUNGLE_GIANT : TreeKind.GRAND_OAK;
        }
        if (biome.is(BiomeTags.IS_SAVANNA) || id.contains("savanna") || id.contains("outback")) {
            return TreeKind.ACACIA;
        }
        if (biome.is(Biomes.DARK_FOREST) || id.contains("dark_") || id.contains("ominous")) {
            return rand.nextFloat() < 0.75f ? TreeKind.DARK_OAK : TreeKind.GRAND_OAK;
        }
        if (biome.is(Biomes.BIRCH_FOREST) || biome.is(Biomes.OLD_GROWTH_BIRCH_FOREST) || id.contains("birch")) {
            return rand.nextFloat() < 0.8f ? TreeKind.TALL_BIRCH : TreeKind.GRAND_OAK;
        }
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(Biomes.SNOWY_TAIGA) || biome.is(Biomes.SNOWY_PLAINS)
                || biome.is(Biomes.WINDSWEPT_HILLS) || biome.is(Biomes.STONY_PEAKS)
                || id.contains("taiga") || id.contains("pine") || id.contains("spruce")
                || id.contains("redwood") || id.contains("alpine") || id.contains("conifer")
                || id.equals(NovigenHotSprings.ID) || id.contains("emerald_mountains") || id.contains("ruby_ranges") || id.contains("muskeg") || id.contains("tundra")) {
            return rand.nextFloat() < 0.80f ? TreeKind.TALL_SPRUCE : TreeKind.ALPINE_PINE;
        }
        if (biome.is(BiomeTags.IS_FOREST) || id.contains("forest") || id.contains("woods")) {
            float r = rand.nextFloat();
            if (r < 0.45f) return TreeKind.GRAND_OAK;
            if (r < 0.75f) return TreeKind.TALL_BIRCH;
            return TreeKind.TALL_SPRUCE;
        }
        return rand.nextFloat() < 0.65f ? TreeKind.GRAND_OAK : TreeKind.TALL_SPRUCE;
    }

    private static int localSlope(WorldGenLevel level, int x, int z, int y) {
        int hL = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x - 1, z);
        int hR = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + 1, z);
        int hD = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z - 1);
        int hU = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z + 1);
        return Math.max(
                Math.max(Math.abs(y - hL), Math.abs(y - hR)),
                Math.max(Math.abs(y - hD), Math.abs(y - hU))
        );
    }

    /**
     * Dynamic Trees growth leans away from solid neighbours and uphill terrain. A site is upright-safe when the
     * ground within two blocks is almost flat and the column above the trunk (3x3, 14 blocks) is free of solids.
     */
    private static boolean isUprightSite(WorldGenLevel level, int tx, int ty, int tz, BlockPos.MutableBlockPos pos, boolean wading) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                int h = level.getHeight(wading ? Heightmap.Types.OCEAN_FLOOR_WG : Heightmap.Types.WORLD_SURFACE_WG, tx + dx, tz + dz);
                if (Math.abs(h - ty) > 1) {
                    return false;
                }
            }
        }
        for (int dy = 0; dy < 14; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    pos.set(tx + dx, ty + dy, tz + dz);
                    BlockState s = level.getBlockState(pos);
                    if (!s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.FLOWERS)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Dynamic Trees grow "carefully" during worldgen: the moment a branch would touch another tree's branch (or a solid
     * block) the whole growth stops, leaving a bare trunk with a stub arm sticking out sideways and no leaves. So keep
     * the whole crown volume (6 blocks around, 24 up) free of other trunks, branches and roots before planting.
     */
    private static boolean hasBranchConflict(
            WorldGenLevel level, ChunkPos center, int tx, int ty, int tz, BlockPos.MutableBlockPos pos
    ) {
        final int r = 6;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (!inRegion(center, tx + dx, tz + dz)) continue;
                pos.set(tx + dx, ty - 1, tz + dz);
                if (NovigenSiteRules.isRoot(level.getBlockState(pos))) return true;
                for (int dy = 0; dy <= 24; dy++) {
                    pos.set(tx + dx, ty + dy, tz + dz);
                    BlockState s = level.getBlockState(pos);
                    if (!s.isAir() && NovigenLeafSweep.isWood(s)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasNearbyTrunk(
            WorldGenLevel level, ChunkPos center, int tx, int ty, int tz, int radius, BlockPos.MutableBlockPos pos
    ) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius + 1) continue;
                if (!inRegion(center, tx + dx, tz + dz)) continue;
                for (int dy = 0; dy <= 3; dy++) {
                    pos.set(tx + dx, ty + dy, tz + dz);
                    if (NovigenLeafSweep.isWood(level.getBlockState(pos))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * True when the ground really holds something up: solid blocks (not air, water or caves) for three blocks under the
     * centre and under the surface at every point {@code r} blocks out in the four directions. Keeps trees and rocks off ledges,
     * overhangs and thin shelves above cave entrances and cliffs, which is where they ended up hanging in the air.
     */
    static boolean isSupported(WorldGenLevel level, int x, int y, int z, int r, BlockPos.MutableBlockPos pos) {
        int[][] offs = {{0, 0}, {r, 0}, {-r, 0}, {0, r}, {0, -r}};
        for (int[] o : offs) {
            int h = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + o[0], z + o[1]);
            if (Math.abs(h - y) > 2) return false;
            for (int d = 1; d <= 3; d++) {
                pos.set(x + o[0], h - d, z + o[1]);
                BlockState s = level.getBlockState(pos);
                if (s.is(Blocks.SNOW)) continue; // a thin snow layer on the ground is not a gap
                if (s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced()) return false;
            }
        }
        return true;
    }

    /** Snow, powder snow or ice: the cover of snowy peaks. */
    static boolean isSnowCover(BlockState s) {
        return s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.ICE)
                || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE);
    }

    /**
     * True when snow lies on the surface at the spot or anywhere on a ring {@code r} blocks around it, high up (well above sea
     * level, where snow means a snowy mountain top and not a snowy lowland biome). Trees stay off those.
     */
    static boolean snowTopNear(WorldGenLevel level, int x, int y, int z, int r, int seaLevel, BlockPos.MutableBlockPos pos) {
        if (y <= seaLevel + 40) return false;
        int[][] offs = {{0, 0}, {r, 0}, {-r, 0}, {0, r}, {0, -r}, {r, r}, {-r, -r}, {r, -r}, {-r, r}};
        for (int[] o : offs) {
            int h = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x + o[0], z + o[1]);
            for (int d = 0; d <= 1; d++) {
                pos.set(x + o[0], h - 1 - d, z + o[1]);
                if (isSnowCover(level.getBlockState(pos))) return true;
            }
        }
        return false;
    }

    /** Real soil a tree may stand on: any dirt-tag block (dirt, grass, podzol, coarse dirt, mud, moss...) or roots, never stone, snow or ice. */
    static boolean isSoilBelow(BlockState s) {
        if (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.MUD)) return true;
        net.minecraft.resources.ResourceLocation key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(s.getBlock());
        return key != null && (key.getNamespace().startsWith("dynamictrees") || key.getPath().contains("root"));
    }

    private static boolean isTreeGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.PODZOL) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.SNOW_BLOCK); // snow block only in snowy lowland biomes: populateChunk rejects it on mountain tops
    }

    private static boolean inRegion(ChunkPos center, int x, int z) {
        int cx = x >> 4;
        int cz = z >> 4;
        return Math.abs(cx - center.x) <= 1 && Math.abs(cz - center.z) <= 1;
    }

    private static void setLog(WorldGenLevel level, ChunkPos center, int x, int y, int z, BlockState log, BlockPos.MutableBlockPos pos) {
        if (!inRegion(center, x, z) || y < level.getMinBuildHeight() + 1 || y >= level.getMaxBuildHeight() - 1) return;
        pos.set(x, y, z);
        BlockState cur = level.getBlockState(pos);
        if (cur.isAir() || cur.canBeReplaced() || cur.getBlock() instanceof LeavesBlock || cur.is(Blocks.SNOW)) {
            level.setBlock(pos, log, 2);
        }
    }

    private static void setLeaf(WorldGenLevel level, ChunkPos center, int x, int y, int z, BlockState leaf, BlockPos.MutableBlockPos pos) {
        if (!inRegion(center, x, z) || y < level.getMinBuildHeight() + 1 || y >= level.getMaxBuildHeight() - 1) return;
        pos.set(x, y, z);
        BlockState cur = level.getBlockState(pos);
        if (cur.isAir() || cur.is(Blocks.SNOW) || cur.is(Blocks.GRASS) || cur.is(Blocks.TALL_GRASS)) {
            level.setBlock(pos, leaf, 2);
        }
    }

    private static BlockState persistent(BlockState leaves) {
        return leaves.hasProperty(LeavesBlock.PERSISTENT) ? leaves.setValue(LeavesBlock.PERSISTENT, true) : leaves;
    }

    private static void placeTree(
            WorldGenLevel level,
            ChunkPos center,
            int x,
            int y,
            int z,
            TreeKind kind,
            RandomSource rand,
            BlockPos.MutableBlockPos pos
    ) {
        switch (kind) {
            case TALL_SPRUCE -> placeTallSpruce(level, center, x, y, z, rand, pos);
            case ALPINE_PINE -> placeAlpinePine(level, center, x, y, z, rand, pos);
            case GRAND_OAK -> placeBroadleaf(level, center, x, y, z, Blocks.OAK_LOG.defaultBlockState(),
                    persistent(Blocks.OAK_LEAVES.defaultBlockState()), 10 + rand.nextInt(7), 4, rand, pos);
            case DARK_OAK -> placeBroadleaf(level, center, x, y, z, Blocks.DARK_OAK_LOG.defaultBlockState(),
                    persistent(Blocks.DARK_OAK_LEAVES.defaultBlockState()), 11 + rand.nextInt(6), 5, rand, pos);
            case TALL_BIRCH -> placeTallBirch(level, center, x, y, z, rand, pos);
            case ACACIA -> placeAcacia(level, center, x, y, z, rand, pos);
            case JUNGLE_GIANT -> placeBroadleaf(level, center, x, y, z, Blocks.JUNGLE_LOG.defaultBlockState(),
                    persistent(Blocks.JUNGLE_LEAVES.defaultBlockState()), 16 + rand.nextInt(9), 6, rand, pos);
            case MANGROVE -> placeBroadleaf(level, center, x, y, z, Blocks.MANGROVE_LOG.defaultBlockState(),
                    persistent(Blocks.MANGROVE_LEAVES.defaultBlockState()), 8 + rand.nextInt(5), 4, rand, pos);
        }
    }

    private static void placeTallSpruce(
            WorldGenLevel level, ChunkPos center, int x, int y, int z, RandomSource rand, BlockPos.MutableBlockPos pos
    ) {
        BlockState log = Blocks.SPRUCE_LOG.defaultBlockState();
        BlockState leaves = persistent(Blocks.SPRUCE_LEAVES.defaultBlockState());
        int height = 13 + rand.nextInt(10);

        // Flared roots on uneven terrain
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx == 0 || dz == 0) && (dx != 0 || dz != 0) && rand.nextFloat() < 0.65f) {
                    setLog(level, center, x + dx, y, z + dz, log, pos);
                    setLog(level, center, x + dx, y - 1, z + dz, log, pos);
                }
            }
        }

        for (int dy = 0; dy < height; dy++) {
            setLog(level, center, x, y + dy, z, log, pos);
        }

        int crownStart = 4 + rand.nextInt(3);
        int maxR = 3 + (height > 18 ? 1 : 0);
        for (int dy = crownStart; dy <= height + 2; dy++) {
            float t = (float) (dy - crownStart) / Math.max(1, (height + 2 - crownStart));
            int layerMod = (dy - crownStart) % 2;
            int radius = Math.max(0, Math.round((1.0f - t) * maxR) - (layerMod == 1 && t < 0.7f ? 1 : 0));
            if (dy >= height + 1) radius = 0;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx == 0 && dz == 0 && dy < height) continue;
                    int d2 = dx * dx + dz * dz;
                    if (d2 <= radius * radius + 1 && !(Math.abs(dx) == radius && Math.abs(dz) == radius && radius >= 2)) {
                        setLeaf(level, center, x + dx, y + dy, z + dz, leaves, pos);
                    }
                }
            }
        }
    }

    private static void placeAlpinePine(
            WorldGenLevel level, ChunkPos center, int x, int y, int z, RandomSource rand, BlockPos.MutableBlockPos pos
    ) {
        BlockState log = Blocks.SPRUCE_LOG.defaultBlockState();
        BlockState leaves = persistent(Blocks.SPRUCE_LEAVES.defaultBlockState());
        int height = 7 + rand.nextInt(5);
        int leanX = rand.nextInt(3) - 1;
        int leanZ = rand.nextInt(3) - 1;
        int cx = x;
        int cz = z;

        for (int dy = 0; dy < height; dy++) {
            if (dy > 2 && dy % 3 == 0) {
                cx += leanX;
                cz += leanZ;
            }
            setLog(level, center, cx, y + dy, cz, log, pos);
            if (dy >= 3 && dy % 2 == 1) {
                int r = dy >= height - 2 ? 1 : 2;
                placeLeafBlob(level, center, cx, y + dy, cz, r, 1, leaves, rand, pos);
            }
        }
        placeLeafBlob(level, center, cx, y + height, cz, 1, 1, leaves, rand, pos);
    }

    private static void placeTallBirch(
            WorldGenLevel level, ChunkPos center, int x, int y, int z, RandomSource rand, BlockPos.MutableBlockPos pos
    ) {
        BlockState log = Blocks.BIRCH_LOG.defaultBlockState();
        BlockState leaves = persistent(Blocks.BIRCH_LEAVES.defaultBlockState());
        int height = 10 + rand.nextInt(6);
        int cx = x;
        int cz = z;
        int bendX = rand.nextFloat() < 0.5f ? 1 : -1;
        int bendZ = rand.nextFloat() < 0.5f ? 1 : -1;

        for (int dy = 0; dy < height; dy++) {
            if (dy > 4 && dy % 4 == 0 && rand.nextFloat() < 0.6f) {
                cx += bendX;
                if (rand.nextBoolean()) cz += bendZ;
            }
            setLog(level, center, cx, y + dy, cz, log, pos);
            if (dy >= height - 4 && dy < height - 1) {
                placeLeafBlob(level, center, cx, y + dy, cz, 2, 1, leaves, rand, pos);
            }
        }
        placeLeafBlob(level, center, cx, y + height, cz, 2, 2, leaves, rand, pos);
    }

    private static void placeBroadleaf(
            WorldGenLevel level,
            ChunkPos center,
            int x,
            int y,
            int z,
            BlockState log,
            BlockState leaves,
            int height,
            int canopyRadius,
            RandomSource rand,
            BlockPos.MutableBlockPos pos
    ) {
        // Root buttresses
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && rand.nextFloat() < 0.55f) {
                    setLog(level, center, x + dx, y, z + dz, log, pos);
                    setLog(level, center, x + dx, y - 1, z + dz, log, pos);
                }
            }
        }

        int trunkTop = Math.max(4, height - 3);
        for (int dy = 0; dy < trunkTop; dy++) {
            setLog(level, center, x, y + dy, z, log, pos);
            if (height >= 14 && dy < trunkTop - 2) {
                setLog(level, center, x + 1, y + dy, z, log, pos);
            }
        }

        // Main branches radiating out into layered leaf lobes
        int branches = 3 + rand.nextInt(3);
        for (int b = 0; b < branches; b++) {
            double angle = (Math.PI * 2.0 * b) / branches + rand.nextDouble() * 0.6;
            int len = 2 + rand.nextInt(Math.max(2, canopyRadius - 1));
            int startY = y + Math.max(3, trunkTop - 2 - rand.nextInt(3));
            int bx = x;
            int by = startY;
            int bz = z;
            for (int step = 1; step <= len; step++) {
                bx = x + (int) Math.round(Math.cos(angle) * step);
                bz = z + (int) Math.round(Math.sin(angle) * step);
                by = startY + (step + 1) / 2;
                setLog(level, center, bx, by, bz, log, pos);
            }
            placeLeafBlob(level, center, bx, by + 1, bz, Math.max(2, canopyRadius - 1), 2, leaves, rand, pos);
        }

        // Central crown
        placeLeafBlob(level, center, x, y + height - 2, z, canopyRadius, 2, leaves, rand, pos);
    }

    private static void placeAcacia(
            WorldGenLevel level, ChunkPos center, int x, int y, int z, RandomSource rand, BlockPos.MutableBlockPos pos
    ) {
        BlockState log = Blocks.ACACIA_LOG.defaultBlockState();
        BlockState leaves = persistent(Blocks.ACACIA_LEAVES.defaultBlockState());
        int height = 8 + rand.nextInt(5);
        int cx = x;
        int cz = z;
        int dirX = rand.nextBoolean() ? 1 : -1;
        int dirZ = rand.nextBoolean() ? 1 : -1;

        for (int dy = 0; dy < height; dy++) {
            if (dy >= 3 && dy % 2 == 0) {
                cx += dirX;
                if (rand.nextBoolean()) cz += dirZ;
            }
            setLog(level, center, cx, y + dy, cz, log, pos);
        }
        placeFlatDisk(level, center, cx, y + height, cz, 3, leaves, rand, pos);
        placeFlatDisk(level, center, cx, y + height + 1, cz, 2, leaves, rand, pos);

        // Secondary fork
        int fx = cx - dirX * 2;
        int fz = cz + dirZ * 2;
        int fy = y + height - 2;
        setLog(level, center, (cx + fx) / 2, fy - 1, (cz + fz) / 2, log, pos);
        setLog(level, center, fx, fy, fz, log, pos);
        placeFlatDisk(level, center, fx, fy + 1, fz, 2, leaves, rand, pos);
    }

    private static void placeLeafBlob(
            WorldGenLevel level, ChunkPos center, int cx, int cy, int cz, int radius, int halfHeight,
            BlockState leaves, RandomSource rand, BlockPos.MutableBlockPos pos
    ) {
        for (int dy = -halfHeight; dy <= halfHeight; dy++) {
            float ry = (float) dy / Math.max(1.0f, halfHeight + 0.5f);
            float r = radius * (1.0f - ry * ry * 0.45f);
            int ir = (int) Math.ceil(r);
            for (int dx = -ir; dx <= ir; dx++) {
                for (int dz = -ir; dz <= ir; dz++) {
                    double dist = Math.sqrt(dx * dx + dz * dz);
                    if (dist <= r - 0.15 || (dist <= r + 0.35 && rand.nextFloat() < 0.45f)) {
                        setLeaf(level, center, cx + dx, cy + dy, cz + dz, leaves, pos);
                    }
                }
            }
        }
    }

    private static void placeFlatDisk(
            WorldGenLevel level, ChunkPos center, int cx, int cy, int cz, int radius,
            BlockState leaves, RandomSource rand, BlockPos.MutableBlockPos pos
    ) {
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 <= radius * radius || (d2 <= radius * radius + 1 && rand.nextFloat() < 0.5f)) {
                    setLeaf(level, center, cx + dx, cy, cz + dz, leaves, pos);
                }
            }
        }
    }
}
