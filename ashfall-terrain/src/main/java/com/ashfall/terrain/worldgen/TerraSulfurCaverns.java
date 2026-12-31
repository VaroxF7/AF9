package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.TerraRockCaveBlocks;
import com.ashfall.terrain.TerraSulfurBlocks;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * The sulfur caves over hot rock (biome {@code ashfall_terrain:sulfur_caves}): Terra's take on the caves of Minecraft 26.2. This class holds what is theirs alone:
 * <ul>
 * <li>the beds of sulfur and cinnabar in the natural rock ({@link #bed}), used by the dressing of every cave of the biome ({@link TerraCaveBiomes});</li>
 * <li>the big terrace caverns ({@link TerraSulfurSystem}): where they lie, their carving with the other caves, their pools and vents with the decoration. They are closed and lie
 * under {@link TerraIceSystem#ROOF_MARGIN} blocks of rock, so the far terrain knows nothing of them;</li>
 * </ul>
 * Written for Terra, no code or structure of the game's newer versions or of another mod.
 */
public final class TerraSulfurCaverns {
    static final int CELL = 240;
    /** how far the middle of a cavern may lie from the middle of its cell */
    private static final int JITTER = 60;
    /** share of the cells (in percent) that try to hold a cavern, and the places each of them tries */
    private static final int SHARE = 85, TRIES = 5;
    private static final int SALT = 71;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState();

    private TerraSulfurCaverns() {}

    // ------------------------------------------------------------------ the rock

    /** A block of the sulfur caves, or the one that stands for it while Terra's blocks are not registered (unit tests). */
    private static BlockState or(RegistryObject<Block> block, Block other) {
        return block.isPresent() ? block.get().defaultBlockState() : other.defaultBlockState();
    }

    static BlockState sulfur() {
        return or(TerraSulfurBlocks.SULFUR.raw(), Blocks.DYED_TERRACOTTA.yellow());
    }

    static BlockState cinnabar() {
        return or(TerraSulfurBlocks.CINNABAR.raw(), Blocks.DYED_TERRACOTTA.red());
    }

    static BlockState potent() {
        return or(TerraSulfurBlocks.POTENT_SULFUR, Blocks.GOLD_BLOCK);
    }

    /** the pale rims of the pools */
    private static BlockState sinter() {
        return or(TerraRockCaveBlocks.FLOWSTONE, Blocks.CALCITE);
    }

    /**
     * The bed a block of the rock lies in, or null for the natural rock between them: a thick bed of sulfur, bare rock, a bed of cinnabar and more bare rock, over and over, about 26
     * blocks in all. The beds are tilted by tens of blocks over a cave and ragged at their edges, and each is one material.
     */
    static BlockState bed(NoiseGenerator n, int x, int y, int z) {
        float tilt = n.noise2(x / 85f + 610f, z / 85f - 230f) * 22f + n.noise3(x / 21f, y / 17f + 50f, z / 21f) * 5f + n.noise3(x / 5f, y / 5f - 70f, z / 5f) * 1.1f;
        float at = (y + tilt) / 26f;
        at -= Mth.floor(at);
        if (at < 0.38f) return sulfur();
        return at >= 0.50f && at < 0.76f ? cinnabar() : null;
    }

    /** The sulfur that settles on the floors, in patches, whatever they are made of. */
    static boolean crust(NoiseGenerator n, int x, int y, int z) {
        return n.noise3(x / 11f - 80f, y / 7f, z / 11f + 80f) > 0.16f;
    }

    // ------------------------------------------------------------------ where the caverns lie

    /** What a cell holds; the cavern may be missing. */
    record Site(TerraSulfurSystem cavern) {}

    private static final Site NOTHING = new Site(null);
    private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Site>> SITES = new ConcurrentHashMap<>();

    static Site siteOf(TerraBiomeSource biomes, int gx, int gz) {
        long seed = biomes.seedValue();
        ConcurrentHashMap<Long, Site> cache = SITES.get(seed);
        if (cache == null) {
            if (SITES.size() > 3) SITES.clear();
            cache = SITES.computeIfAbsent(seed, k -> new ConcurrentHashMap<>());
        }
        // mixed: Long.hashCode of the plain pair is x ^ z, which puts whole diagonals into one bucket
        long key = it.unimi.dsi.fastutil.HashCommon.mix((long) gx << 32 ^ gz & 0xFFFFFFFFL);
        Site site = cache.get(key);
        if (site == null) {
            site = build(biomes, seed, gx, gz);
            if (cache.size() > 1500) cache.clear(); // a cavern keeps a map of its columns
            cache.put(key, site);
        }
        return site;
    }

    private static Site build(TerraBiomeSource biomes, long seed, int gx, int gz) {
        long h = TerraIceSystem.hash(seed, gx, gz, SALT);
        if (Math.floorMod(h, 100L) >= SHARE) return NOTHING;
        TerraSulfurSystem.Land land = new TerraSulfurSystem.Land() {
            @Override
            public int ground(int x, int z) {
                return biomes.groundAt(x, z);
            }

            @Override
            public float heat(int x, int z) {
                return biomes.sulfurHeat(x, z);
            }
        };
        for (int i = 0; i < TRIES; i++) {
            int cx = gx * CELL + CELL / 2 + Math.round((TerraIceSystem.unit(h, 100 + i) * 2f - 1f) * JITTER);
            int cz = gz * CELL + CELL / 2 + Math.round((TerraIceSystem.unit(h, 110 + i) * 2f - 1f) * JITTER);
            if (land.heat(cx, cz) < 0.5f || vibrantNear(biomes, cx, cz) || biomes.inAcidicPlain(cx, cz)) continue; // under the red island are the halls of the Ribben caves
            TerraSulfurSystem cavern = TerraSulfurSystem.layOut(land, biomes.getTerrainNoise(), TerraIceSystem.hash(h, i, 0, 5), cx, cz);
            if (cavern != null) return new Site(cavern);
        }
        return NOTHING;
    }

    /** The green halls keep a place that both could have. */
    private static boolean vibrantNear(TerraBiomeSource biomes, int cx, int cz) {
        if (!TerraConfig.generateVibrantCaverns || biomes.vibrantCaverns().isEmpty()) return false;
        int step = TerraSulfurSystem.REACH / 2;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) if (TerraVibrantCaverns.near(biomes, cx + dx * step, cz + dz * step)) return true;
        }
        return false;
    }

    private record Neighbourhood(long seed, int gx, int gz, Site[] sites) {}

    /** the last one asked for: a chunk asks thousands of times for the same */
    private static volatile Neighbourhood last;

    /** The sites of the nine cells around a column: none reaches further than into the next cell. */
    private static Site[] sitesAround(TerraBiomeSource biomes, int x, int z) {
        int gx = Math.floorDiv(x, CELL), gz = Math.floorDiv(z, CELL);
        long seed = biomes.seedValue();
        Neighbourhood known = last;
        if (known != null && known.gx == gx && known.gz == gz && known.seed == seed) return known.sites;
        List<Site> found = new ArrayList<>(9);
        for (int i = gx - 1; i <= gx + 1; i++) {
            for (int j = gz - 1; j <= gz + 1; j++) {
                Site s = siteOf(biomes, i, j);
                if (s != NOTHING) found.add(s);
            }
        }
        Site[] sites = found.toArray(Site[]::new);
        last = new Neighbourhood(seed, gx, gz, sites);
        return sites;
    }

    /** True in and close around the hollows of a big cavern, for the biome. */
    static boolean contains(TerraBiomeSource biomes, int x, int y, int z) {
        for (Site s : sitesAround(biomes, x, z)) if (s.cavern.contains(x, y, z)) return true;
        return false;
    }

    /** Whether the middle of a big cavern is less than {@code distance} blocks (up to a cell) away: the deeper halls of the Ribben caves stay under those. */
    static boolean near(TerraBiomeSource biomes, int x, int z, int distance) {
        if (!biomes.sulfurOn()) return false;
        for (Site s : sitesAround(biomes, x, z)) {
            if (Math.max(Math.abs(s.cavern.cx - x), Math.abs(s.cavern.cz - z)) < distance) return true;
        }
        return false;
    }

    private static TerraSulfurSystem.Column columnAt(TerraBiomeSource biomes, int x, int z) {
        for (Site s : sitesAround(biomes, x, z)) {
            TerraSulfurSystem.Column c = s.cavern.column(x, z);
            if (c != null) return c;
        }
        return null;
    }

    // ------------------------------------------------------------------ the caverns

    /** Carves the big cavern through one column up to {@code highest}, after the noise caves; what it needs solid is plain stone until the decoration. */
    static void carve(TerraColumns.Column col, TerraBiomeSource biomes, int wx, int wz, int minY, int highest) {
        TerraSulfurSystem.Column c = columnAt(biomes, wx, wz);
        if (c == null) return;
        for (int y = Math.max(c.bed, minY + TerraCaveField.FLOOR_MARGIN); y < Math.max(c.solid, c.open() ? c.roof : c.solid) && y <= highest; y++) {
            BlockState cur = col.get(y);
            if (c.hollow(y)) {
                if (!cur.isAir() && !cur.is(Blocks.BEDROCK)) col.set(y, CAVE_AIR);
            } else if (cur.isAir() || !cur.getFluidState().isEmpty()) {
                col.set(y, y < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE);
            }
        }
    }

    /** The pools with their rims, beds and vents, in this chunk only. Runs before the dressing, which gives walls, roofs and dry floors their rock. */
    static void skin(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                TerraSulfurSystem.Column c = columnAt(biomes, x, z);
                if (c == null || !c.open()) continue;
                if (c.kind == TerraSulfurSystem.RIM) {
                    for (int y = c.floor - 1; y >= c.floor - 4; y--) paint(level, pos.set(x, y, z), sinter());
                    continue;
                }
                if (c.water == 0 || !TerraConfig.rockCavePools || !level.getBlockState(pos.set(x, c.floor, z)).isAir()) continue;
                int y = c.floor - 1, end = y - c.water;
                while (y > end && TerraRockCaves.held(level, pos, x, y, z)) level.setBlock(pos.set(x, y--, z), WATER, 2);
                if (y == c.floor - 1) continue;
                boolean vent = c.kind == TerraSulfurSystem.VENT || c.kind == TerraSulfurSystem.HOT_VENT;
                if (vent) level.setBlock(pos.set(x, y, z), potent(), 2);
                else paint(level, pos.set(x, y, z), sulfur());
                if (c.kind == TerraSulfurSystem.HOT_VENT) level.setBlock(pos.set(x, y - 1, z), MAGMA, 2);
            }
        }
    }

    /** Natural rock turns into {@code now}; ores stay. */
    private static void paint(WorldGenLevel level, BlockPos pos, BlockState now) {
        if (TerraCaveBiomes.isRock(level.getBlockState(pos))) level.setBlock(pos, now, 2);
    }

    // ------------------------------------------------------------------ growths

    /** A crystal (or a smaller one, by {@code size} 0..1) that grows out of a face in the direction {@code out}; empty while the blocks are not registered. */
    static Optional<BlockState> crystal(float size, Direction out) {
        RegistryObject<Block> block = size > 0.72f ? TerraSulfurBlocks.CRYSTAL : size > 0.4f ? TerraSulfurBlocks.SMALL_CRYSTAL : TerraSulfurBlocks.SHARDS;
        return block.isPresent() ? Optional.of(block.get().defaultBlockState().setValue(AmethystClusterBlock.FACING, out)) : Optional.empty();
    }

    static Optional<BlockState> flame() {
        return TerraSulfurBlocks.BLUE_FLAME.isPresent() ? Optional.of(TerraSulfurBlocks.BLUE_FLAME.get().defaultBlockState()) : Optional.empty();
    }
}
