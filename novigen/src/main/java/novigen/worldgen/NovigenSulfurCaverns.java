package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenFormations;
import novigen.NovigenRockCaveBlocks;
import novigen.NovigenSulfurBlocks;
import novigen.block.CaveFormationBlock;
import novigen.config.NovigenConfig;
import novigen.util.NoiseGenerator;

/**
 * The sulfur caves over hot rock (biome {@code novigen:sulfur_caves}): Novigen's take on the caves of Minecraft 26.2. This class holds what is theirs alone:
 * <ul>
 * <li>the beds of sulfur and cinnabar in the natural rock ({@link #bed}), used by the dressing of every cave of the biome ({@link NovigenCaveBiomes});</li>
 * <li>the big terrace caverns ({@link NovigenSulfurSystem}): where they lie, their carving with the other caves, their pools and vents with the decoration. They are closed and lie
 * under {@link NovigenIceSystem#ROOF_MARGIN} blocks of rock, so the far terrain knows nothing of them;</li>
 * <li>the hot springs on the land above them ({@link #springs}), placed for real chunks and for the far terrain by the same rule, which asks only the seed and the ground.</li>
 * </ul>
 * Written for Novigen, no code or structure of the game's newer versions or of another mod.
 */
public final class NovigenSulfurCaverns {
    static final int CELL = 240;
    /** how far the middle of a cavern may lie from the middle of its cell */
    private static final int JITTER = 60;
    /** share of the cells (in percent) that try to hold a cavern, and the places each of them tries */
    private static final int SHARE = 85, TRIES = 5;
    /** share of the caverns that have a spring on the land above */
    private static final float SPRINGS = 0.75f;
    private static final int SALT = 71;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState();
    private static final BlockState MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState();

    private NovigenSulfurCaverns() {}

    // ------------------------------------------------------------------ the rock

    /** A block of the sulfur caves, or the one that stands for it while Novigen's blocks are not registered (unit tests). */
    private static BlockState or(RegistryObject<Block> block, Block other) {
        return block.isPresent() ? block.get().defaultBlockState() : other.defaultBlockState();
    }

    static BlockState sulfur() {
        return or(NovigenSulfurBlocks.SULFUR.raw(), Blocks.YELLOW_TERRACOTTA);
    }

    static BlockState cinnabar() {
        return or(NovigenSulfurBlocks.CINNABAR.raw(), Blocks.RED_TERRACOTTA);
    }

    static BlockState potent() {
        return or(NovigenSulfurBlocks.POTENT_SULFUR, Blocks.GOLD_BLOCK);
    }

    /** the pale rims of the pools */
    private static BlockState sinter() {
        return or(NovigenRockCaveBlocks.FLOWSTONE, Blocks.CALCITE);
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

    /** A cavern and the spring over it; both may be missing. */
    record Site(NovigenSulfurSystem cavern, Spring spring) {}

    private static final Site NOTHING = new Site(null, null);
    private static final ConcurrentHashMap<Long, ConcurrentHashMap<Long, Site>> SITES = new ConcurrentHashMap<>();

    static Site siteOf(NovigenBiomeSource biomes, int gx, int gz) {
        long seed = biomes.seedValue();
        ConcurrentHashMap<Long, Site> cache = SITES.get(seed);
        if (cache == null) {
            if (SITES.size() > 3) SITES.clear();
            cache = SITES.computeIfAbsent(seed, k -> new ConcurrentHashMap<>());
        }
        long key = (long) gx << 32 ^ gz & 0xFFFFFFFFL;
        Site site = cache.get(key);
        if (site == null) {
            site = build(biomes, seed, gx, gz);
            if (cache.size() > 1500) cache.clear(); // a cavern keeps a map of its columns
            cache.put(key, site);
        }
        return site;
    }

    private static Site build(NovigenBiomeSource biomes, long seed, int gx, int gz) {
        long h = NovigenIceSystem.hash(seed, gx, gz, SALT);
        if (Math.floorMod(h, 100L) >= SHARE) return NOTHING;
        NovigenSulfurSystem.Land land = new NovigenSulfurSystem.Land() {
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
            int cx = gx * CELL + CELL / 2 + Math.round((NovigenIceSystem.unit(h, 100 + i) * 2f - 1f) * JITTER);
            int cz = gz * CELL + CELL / 2 + Math.round((NovigenIceSystem.unit(h, 110 + i) * 2f - 1f) * JITTER);
            if (land.heat(cx, cz) < 0.5f || vibrantNear(biomes, cx, cz)) continue;
            NovigenSulfurSystem cavern = NovigenSulfurSystem.layOut(land, biomes.getTerrainNoise(), NovigenIceSystem.hash(h, i, 0, 5), cx, cz);
            if (cavern != null) return new Site(cavern, NovigenIceSystem.unit(h, 120) < SPRINGS ? spring(biomes, h, cx, cz) : null);
        }
        return NOTHING;
    }

    /** The green halls keep a place that both could have. */
    private static boolean vibrantNear(NovigenBiomeSource biomes, int cx, int cz) {
        if (!NovigenConfig.generateVibrantCaverns || biomes.vibrantCaverns().isEmpty()) return false;
        int step = NovigenSulfurSystem.REACH / 2;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) if (NovigenVibrantCaverns.near(biomes, cx + dx * step, cz + dz * step)) return true;
        }
        return false;
    }

    private record Neighbourhood(long seed, int gx, int gz, Site[] sites) {}

    /** the last one asked for: a chunk asks thousands of times for the same */
    private static volatile Neighbourhood last;

    /** The sites of the nine cells around a column: none reaches further than into the next cell. */
    private static Site[] sitesAround(NovigenBiomeSource biomes, int x, int z) {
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
    static boolean contains(NovigenBiomeSource biomes, int x, int y, int z) {
        for (Site s : sitesAround(biomes, x, z)) if (s.cavern.contains(x, y, z)) return true;
        return false;
    }

    private static NovigenSulfurSystem.Column columnAt(NovigenBiomeSource biomes, int x, int z) {
        for (Site s : sitesAround(biomes, x, z)) {
            NovigenSulfurSystem.Column c = s.cavern.column(x, z);
            if (c != null) return c;
        }
        return null;
    }

    // ------------------------------------------------------------------ the caverns

    /** Carves the big cavern through one column up to {@code highest}, after the noise caves; what it needs solid is plain stone until the decoration. */
    static void carve(NovigenColumns.Column col, NovigenBiomeSource biomes, int wx, int wz, int minY, int highest) {
        NovigenSulfurSystem.Column c = columnAt(biomes, wx, wz);
        if (c == null) return;
        for (int y = Math.max(c.bed, minY + NovigenCaveField.FLOOR_MARGIN); y < Math.max(c.solid, c.open() ? c.roof : c.solid) && y <= highest; y++) {
            BlockState cur = col.get(y);
            if (c.hollow(y)) {
                if (!cur.isAir() && !cur.is(Blocks.BEDROCK)) col.set(y, CAVE_AIR);
            } else if (cur.isAir() || !cur.getFluidState().isEmpty()) {
                col.set(y, y < 0 ? NovigenColumns.DEEPSLATE : NovigenColumns.STONE);
            }
        }
    }

    /** The pools with their rims, beds and vents, in this chunk only. Runs before the dressing, which gives walls, roofs and dry floors their rock. */
    static void skin(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                NovigenSulfurSystem.Column c = columnAt(biomes, x, z);
                if (c == null || !c.open()) continue;
                if (c.kind == NovigenSulfurSystem.RIM) {
                    for (int y = c.floor - 1; y >= c.floor - 4; y--) paint(level, pos.set(x, y, z), sinter());
                    continue;
                }
                if (c.water == 0 || !NovigenConfig.rockCavePools || !level.getBlockState(pos.set(x, c.floor, z)).isAir()) continue;
                int y = c.floor - 1, end = y - c.water;
                while (y > end && NovigenRockCaves.held(level, pos, x, y, z)) level.setBlock(pos.set(x, y--, z), WATER, 2);
                if (y == c.floor - 1) continue;
                boolean vent = c.kind == NovigenSulfurSystem.VENT || c.kind == NovigenSulfurSystem.HOT_VENT;
                if (vent) level.setBlock(pos.set(x, y, z), potent(), 2);
                else paint(level, pos.set(x, y, z), sulfur());
                if (c.kind == NovigenSulfurSystem.HOT_VENT) level.setBlock(pos.set(x, y - 1, z), MAGMA, 2);
            }
        }
    }

    /** Natural rock turns into {@code now}; ores stay. */
    private static void paint(WorldGenLevel level, BlockPos pos, BlockState now) {
        if (NovigenCaveBiomes.isRock(level.getBlockState(pos))) level.setBlock(pos, now, 2);
    }

    // ------------------------------------------------------------------ growths

    /** A crystal (or a smaller one, by {@code size} 0..1) that grows out of a face in the direction {@code out}; empty while the blocks are not registered. */
    static Optional<BlockState> crystal(float size, Direction out) {
        RegistryObject<Block> block = size > 0.72f ? NovigenSulfurBlocks.CRYSTAL : size > 0.4f ? NovigenSulfurBlocks.SMALL_CRYSTAL : NovigenSulfurBlocks.SHARDS;
        return block.isPresent() ? Optional.of(block.get().defaultBlockState().setValue(AmethystClusterBlock.FACING, out)) : Optional.empty();
    }

    static Optional<BlockState> flame() {
        return NovigenSulfurBlocks.BLUE_FLAME.isPresent() ? Optional.of(NovigenSulfurBlocks.BLUE_FLAME.get().defaultBlockState()) : Optional.empty();
    }

    // ------------------------------------------------------------------ the springs on the land

    /** A round pool with a geyser in the land: its middle, the height of its water, and its radius. */
    record Spring(int x, int y, int z, float radius, long hash) {
        /** how far the crust around the water reaches */
        static final float CRUST = 6f;

        float reach() {
            return radius + CRUST + 1.5f;
        }
    }

    /** An even, dry place near the middle of a cavern, or null. */
    private static Spring spring(NovigenBiomeSource biomes, long h, int cx, int cz) {
        for (int i = 0; i < 48; i++) {
            float a = NovigenIceSystem.unit(h, 130 + i) * 6.2831855f, far = 1.5f * i;
            int x = cx + Math.round((float) Math.cos(a) * far), z = cz + Math.round((float) Math.sin(a) * far);
            float radius = 4.2f + 1.8f * NovigenIceSystem.unit(h, 180 + i);
            int low = biomes.groundAt(x, z), high = low;
            for (int k = 0; k < 16 && low > NovigenBiomeSource.CAVE_SEA_LEVEL + 2 && high - low <= 2; k++) {
                float b = k * 0.7853982f, r = k < 8 ? radius + 1f : radius + Spring.CRUST;
                int g = biomes.groundAt(x + Math.round((float) Math.cos(b) * r), z + Math.round((float) Math.sin(b) * r));
                low = Math.min(low, g);
                high = Math.max(high, g);
            }
            if (low > NovigenBiomeSource.CAVE_SEA_LEVEL + 2 && high - low <= 2 && biomes.plainGround(x, z)) return new Spring(x, low, z, radius, h);
        }
        return null;
    }

    /** The springs of this chunk, for real chunks and for the far terrain alike. Only blocks of this chunk are changed. */
    static void springs(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, StructureManager structures) {
        for (Site s : sitesAround(biomes, chunkPos.getMinBlockX() + 8, chunkPos.getMinBlockZ() + 8)) {
            Spring spring = s.spring;
            if (spring == null) continue;
            int reach = Mth.ceil(spring.reach());
            if (spring.x + reach < chunkPos.getMinBlockX() || spring.x - reach > chunkPos.getMaxBlockX()
                    || spring.z + reach < chunkPos.getMinBlockZ() || spring.z - reach > chunkPos.getMaxBlockZ()) continue;
            if (structures != null && built(structures, spring, reach)) continue;
            place(level, chunkPos, biomes.getTerrainNoise(), spring);
        }
    }

    /** True when a part of a structure lies at the spring; the ones deep under it (mineshafts) do not count. */
    private static boolean built(StructureManager structures, Spring s, int reach) {
        BlockPos middle = new BlockPos(s.x, s.y, s.z);
        BoundingBox place = new BoundingBox(s.x - reach, s.y - 6, s.z - reach, s.x + reach, s.y + 12, s.z + reach);
        boolean[] found = new boolean[1];
        structures.getAllStructuresAt(middle).forEach((structure, chunks) -> structures.fillStartsForStructure(structure, chunks, start -> {
            for (StructurePiece piece : start.getPieces()) found[0] |= piece.getBoundingBox().intersects(place);
        }));
        return found[0];
    }

    private static void place(WorldGenLevel level, ChunkPos chunkPos, NoiseGenerator noise, Spring s) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                float dx = x - s.x, dz = z - s.z, d = (float) Math.sqrt(dx * dx + dz * dz) + noise.noise2(x / 6f, z / 6f) * 1.4f;
                if (d >= s.radius + Spring.CRUST) continue;
                int ground = ground(level, pos, x, z, s.y);
                if (ground == Integer.MIN_VALUE) continue; // a building, or land that something else moved
                long h = NovigenIceSystem.hash(s.hash, x, z, 9);
                if (d < s.radius) {
                    int depth = d < s.radius * 0.38f ? 3 : d < s.radius * 0.72f ? 2 : 1, y = s.y;
                    for (int above = ground + 1; above > y; above--) clear(level, pos.set(x, above, z));
                    // the bed first, so that the lowest water lies on something
                    boolean vent = x == s.x && z == s.z;
                    level.setBlock(pos.set(x, y - depth, z), vent ? potent() : sulfur(), 2);
                    if (vent) level.setBlock(pos.set(x, y - depth - 1, z), MAGMA, 2);
                    else if (!NovigenRockCaves.carries(level.getBlockState(pos.set(x, y - depth - 1, z)))) level.setBlock(pos, NovigenColumns.STONE, 2);
                    while (y > s.y - depth && NovigenRockCaves.held(level, pos, x, y, z)) level.setBlock(pos.set(x, y--, z), WATER, 2);
                    continue;
                }
                boolean rim = d < s.radius + 1.2f;
                if (rim && ground > s.y) { // the pool lies in a shallow bowl
                    clear(level, pos.set(x, ground + 1, z));
                    while (ground > s.y) level.setBlock(pos.set(x, ground--, z), AIR, 2);
                }
                float patch = noise.noise2(x / 4.5f + 33f, z / 4.5f - 33f), out = (d - s.radius) / Spring.CRUST;
                if (!rim && patch < out * 1.7f - 1.05f) continue; // the crust thins out into the land
                clear(level, pos.set(x, ground + 1, z));
                BlockState crust = rim && patch > -0.12f ? sinter() : noise.noise2(x / 9f - 200f, z / 9f + 200f) > 0.22f ? cinnabar() : sulfur();
                level.setBlock(pos.set(x, ground, z), crust, 2);
                if (rim) continue;
                float what = NovigenIceSystem.unit(h, 1);
                boolean free = level.getBlockState(pos.set(x, ground + 1, z)).isAir();
                if (!free) continue;
                if (what < 0.05f) spike(level, pos, x, ground + 1, z, crust, 1 + (int) (NovigenIceSystem.unit(h, 2) * 2.4f));
                else if (what < 0.13f && crust == sulfur()) crystal(NovigenIceSystem.unit(h, 3) * 0.8f, Direction.UP).ifPresent(b -> level.setBlock(pos, b, 2));
            }
        }
    }

    /** The top block of the natural ground near {@code y}, or MIN_VALUE where the land is not what the spring was laid out on. */
    private static int ground(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int z, int y) {
        if (level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) < y - 2) return Integer.MIN_VALUE;
        for (int at = y + 3; at >= y - 2; at--) {
            BlockState s = level.getBlockState(pos.set(x, at, z));
            if (s.isAir() || plant(s)) continue;
            if (!s.getFluidState().isEmpty() || !s.isCollisionShapeFullBlock(level, pos)) return Integer.MIN_VALUE;
            return at == y + 3 ? Integer.MIN_VALUE : at; // no deeper cut than two blocks
        }
        return Integer.MIN_VALUE;
    }

    private static boolean plant(BlockState s) {
        return s.getFluidState().isEmpty() && !s.blocksMotion();
    }

    /** Takes away what grew at and right over a block of the ground. */
    private static void clear(WorldGenLevel level, BlockPos.MutableBlockPos pos) {
        int y = pos.getY();
        for (int i = 2; i >= 0; i--) {
            BlockState s = level.getBlockState(pos.setY(y + i));
            if (!s.isAir() && (i == 0 || plant(s))) level.setBlock(pos, AIR, 2);
        }
        pos.setY(y);
    }

    /** A stalagmite of the crust it stands on, {@code length} blocks high. */
    private static void spike(WorldGenLevel level, BlockPos.MutableBlockPos pos, int x, int y, int z, BlockState crust, int length) {
        Block formation = NovigenFormations.BLOCKS.get("sulfur").isPresent() ? NovigenFormations.formationOf(crust.getBlock()) : null;
        if (formation == null) return;
        for (int i = 0; i < length; i++) {
            if (!level.getBlockState(pos.set(x, y + i, z)).isAir()) return;
            DripstoneThickness thickness = NovigenCaveFormations.thickness(length - 1 - i, length, false);
            level.setBlock(pos, formation.defaultBlockState().setValue(CaveFormationBlock.TIP_DIRECTION, Direction.UP).setValue(CaveFormationBlock.THICKNESS, thickness), 2);
        }
    }
}
