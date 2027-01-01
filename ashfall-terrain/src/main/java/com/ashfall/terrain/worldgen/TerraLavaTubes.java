package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameBlocks;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import com.ashfall.terrain.config.TerraConfig;
import com.ashfall.terrain.util.NoiseGenerator;

/**
 * Lava tubes of the Volcanic Caves: long, round tunnels with a lava river sunk into the middle of the floor and a ledge (a "lava bench") along both
 * walls, the shape real lava tubes have (Kazumura Cave, Thurston): the river drained out of a crusted flow, leaving a vaulted tube with flow marks on
 * the walls. In Terra they run deep (floor at y=-52 to -28, the depth of Tectonic's lava tunnels) and only inside the volcanic cave biome
 * ({@link TerraBiomeSource#volcanicMargin}); they narrow to nothing where the biome ends. Written for Terra, no code of another mod.
 *
 * <p>The tube follows the zero line of a slow 2D noise, like Terra's rivers: the distance to the line, divided by the local width, gives the
 * cross-section of a column. Everything is a pure function of the position and the seed, so neighbouring chunks agree. The lava is placed only
 * where every side and the block below hold it (rock, more lava of the tube): a cell that would touch open air (another cave crossing the
 * tube, a step in the river) becomes a magma crust instead, so no lava ever spills or floats. At decoration time {@link #sealOpenLava} looks once
 * more, with every neighbouring chunk carved, and crusts any lava a vanilla carver tunnel of a neighbouring chunk has opened.
 *
 * <p>Real chunks only: the tubes stay more than {@link TerraCaveField#ENTRANCE_DEPTH} blocks under the ground, below everything SeedGen
 * reproduces, so the LODs and the column parity are untouched.
 */
public final class TerraLavaTubes {

    private TerraLavaTubes() {}

    /** what a tube makes of a block */
    static final int NONE = 0, AIR = 1, LAVA = 2, ROCK = 3;

    /** horizontal scale of the noise whose zero line the tubes follow (about one tube every 200 blocks) */
    static final float LINE_SCALE = 170.0f;
    /** floor height: around this, +-{@link #FLOOR_SWING}, changing slowly (one block in about 30) */
    static final int FLOOR_BASE = -40, FLOOR_SWING = 12;
    /** the tube's half-width in blocks: base +- swing, before the taper at the edge of the biome */
    static final float WIDTH_BASE = 4.4f, WIDTH_SWING = 2.0f, MIN_WIDTH = 2.4f;
    /** the lava channel: one block below the walkway where the column is within this share of the half-width, two where it is within the deep share */
    static final float CHANNEL = 0.45f, CHANNEL_DEEP = 0.22f;
    /** the ledge along the walls: the outer part of the tube stays rock at the bench height */
    static final float BENCH = 0.72f;
    /** the tube never comes closer to the ground than this (SeedGen reproduces the caves down to ENTRANCE_DEPTH) */
    static final int ROOF_MARGIN = TerraCaveField.ENTRANCE_DEPTH + 4;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState LAVA_STATE = Blocks.LAVA.defaultBlockState();
    private static final BlockState CRUST = Blocks.MAGMA_BLOCK.defaultBlockState();

    /** The cross-section of the tube at one column. */
    static final class Section {
        final int floorY;
        final float halfWidth;
        final float dist;

        Section(int floorY, float halfWidth, float dist) {
            this.floorY = floorY;
            this.halfWidth = halfWidth;
            this.dist = dist;
        }

        /** height of the vault over the floor at this column (round, highest in the middle) */
        int top() {
            float s = (float) Math.sqrt(Math.max(0.0f, 1.0f - (dist / halfWidth) * (dist / halfWidth)));
            float vault = 3.0f + halfWidth * 0.75f;
            return floorY + Math.max(1, Math.round(vault * (float) Math.pow(s, 0.8)));
        }

        int benchY() {
            return floorY + Math.max(2, Math.round((3.0f + halfWidth * 0.75f) * 0.4f));
        }

        /** what the tube makes of the block at height y of this column (NONE outside it) */
        int cell(int y, boolean lava) {
            float t = dist / halfWidth;
            if (y >= floorY) {
                if (y > top()) return NONE;
                if (y == benchY() && t > BENCH) return NONE; // the ledge along the wall
                return AIR;
            }
            if (t >= CHANNEL) return NONE;
            if (y == floorY - 1) return AIR; // the river runs one block below the walkway
            if (!lava) return NONE;
            if (y == floorY - 2) return LAVA;
            if (y == floorY - 3 && t < CHANNEL_DEEP) return LAVA;
            return NONE;
        }
    }

    /** Per-chunk memo of the sections of the columns a chunk carves and the neighbours its lava checks look at. */
    static final class Cache {
        private final Long2ObjectOpenHashMap<Object> sections = new Long2ObjectOpenHashMap<>();
        private static final Object NO_TUBE = new Object();

        Section get(TerraBiomeSource biomes, int x, int z, int minY, int maxY, int seaLevel) {
            long key = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
            Object v = this.sections.get(key);
            if (v == null) {
                // the terrain height (the costly part) only for the few columns a tube passes under
                Section s = sectionBelowAnyGround(biomes, x, z, minY);
                if (s != null && !underRoof(s, TerraColumns.clampSurface(TerraColumns.rawHeight(biomes, x, z, seaLevel), minY, maxY))) s = null;
                v = s == null ? NO_TUBE : s;
                this.sections.put(key, v);
            }
            return v == NO_TUBE ? null : (Section) v;
        }
    }

    private static float smooth(float edge0, float edge1, float v) {
        float t = (v - edge0) / (edge1 - edge0);
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return t * t * (3f - 2f * t);
    }

    private static float line(NoiseGenerator n, float x, float z) {
        return n.noise2(x / LINE_SCALE + 5100.0f, z / LINE_SCALE - 2300.0f);
    }

    /** Distance in blocks from the column to the tube's centre line (the zero line of the noise), as Terra's rivers measure it. */
    static float lineDistance(NoiseGenerator n, int x, int z) {
        float v = line(n, x, z);
        if (Math.abs(v) > 0.2f) return Float.MAX_VALUE; // far from any line: no need for the gradient
        float gx = (line(n, x + 4.0f, z) - line(n, x - 4.0f, z)) / 8.0f;
        float gz = (line(n, x, z + 4.0f) - line(n, x, z - 4.0f)) / 8.0f;
        float grad = (float) Math.hypot(gx, gz);
        return Math.abs(v) / Math.max(0.0005f, grad);
    }

    /** The floor height of the tube at a column. */
    static int floorAt(NoiseGenerator n, int x, int z) {
        return FLOOR_BASE + Math.round(n.noise2(x / 380.0f - 700.0f, z / 380.0f + 900.0f) * FLOOR_SWING);
    }

    /** The tube's cross-section at a column, or null when no tube passes (outside the volcanic caves, too near the ground or the bedrock). */
    static Section sectionAt(TerraBiomeSource biomes, int x, int z, int groundY, int minY) {
        Section s = sectionBelowAnyGround(biomes, x, z, minY);
        return s != null && underRoof(s, groundY) ? s : null;
    }

    /** True when the vault keeps {@link #ROOF_MARGIN} blocks of rock under the ground. */
    private static boolean underRoof(Section s, int groundY) {
        return s.top() <= groundY - ROOF_MARGIN;
    }

    /** The cross-section before the check against the ground: everything but the terrain height. */
    private static Section sectionBelowAnyGround(TerraBiomeSource biomes, int x, int z, int minY) {
        NoiseGenerator n = biomes.getTerrainNoise();
        float dist = lineDistance(n, x, z);
        float widest = WIDTH_BASE + WIDTH_SWING;
        if (dist >= widest) return null;
        float width = WIDTH_BASE + WIDTH_SWING * n.noise2(x / 70.0f + 311.0f, z / 70.0f - 97.0f);
        if (dist >= width) return null;
        int floorY = Math.max(floorAt(n, x, z), minY + TerraCaveField.FLOOR_MARGIN + 4);
        // inside the volcanic caves only (deep dark keeps its ancient cities): narrows to nothing over the last bit of the biome's mask
        float margin = biomes.volcanicMargin(x, floorY + 2, z);
        if (margin <= 0.0f) return null;
        if (biomes.caveBiomeAt(x, floorY + 2, z) != biomes.volcanicCaves().orElse(null)) return null;
        width *= smooth(0.0f, 0.07f, margin);
        if (width < MIN_WIDTH || dist >= width) return null;
        return new Section(floorY, width, dist);
    }

    /**
     * Carves the lava tube through one column of a real chunk, after the vanilla carvers and the noise caves of the whole chunk. Lava only where it
     * is held on every side and below, else a magma crust. {@code chunk} (may be null) is read for the neighbours inside it, so a carver's
     * tunnel there counts as open air too. Returns the number of blocks changed.
     */
    public static int carve(TerraColumns.Column col, ChunkAccess chunk, TerraBiomeSource biomes, TerraCaveField field, Cache cache, int wx, int wz,
            int minY, int maxY, int seaLevel) {
        Section s = cache.get(biomes, wx, wz, minY, maxY, seaLevel);
        if (s == null) return 0;
        boolean lava = TerraConfig.volcanicCaveLava;
        int changed = 0;
        for (int y = s.floorY - 3; y <= s.top(); y++) {
            if (y < minY + TerraCaveField.FLOOR_MARGIN) continue;
            int cell = s.cell(y, lava);
            if (cell == NONE) continue;
            BlockState cur = col.get(y);
            if (cur.is(Blocks.BEDROCK) || cur.is(Blocks.WATER)) continue;
            if (cell == LAVA) {
                col.set(y, held(col, chunk, biomes, field, cache, wx, y, wz, minY, maxY, seaLevel) ? LAVA_STATE : CRUST);
            } else {
                col.set(y, CAVE_AIR);
            }
            changed++;
        }
        return changed;
    }

    /** True when the lava cell (x, y, z) of the tube is held: rock or lava of the tube below it and on all four sides once every chunk is carved. */
    static boolean held(TerraColumns.Column col, ChunkAccess chunk, TerraBiomeSource biomes, TerraCaveField field, Cache cache, int x, int y, int z,
            int minY, int maxY, int seaLevel) {
        // below: the tube's own deeper lava, or this column's block after the noise caves (already carved)
        Section own = cache.get(biomes, x, z, minY, maxY, seaLevel);
        if (own == null || own.cell(y - 1, true) != LAVA) {
            BlockState below = col.get(y - 1);
            if (below.isAir() || !below.getFluidState().isEmpty()) return false;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return sideHolds(chunk, pos, biomes, field, cache, x + 1, y, z, minY, maxY, seaLevel)
                && sideHolds(chunk, pos, biomes, field, cache, x - 1, y, z, minY, maxY, seaLevel)
                && sideHolds(chunk, pos, biomes, field, cache, x, y, z + 1, minY, maxY, seaLevel)
                && sideHolds(chunk, pos, biomes, field, cache, x, y, z - 1, minY, maxY, seaLevel);
    }

    /** What the neighbouring column has at y once carved: holds unless it is open air (of the tube or of a noise cave). */
    private static boolean sideHolds(ChunkAccess chunk, BlockPos.MutableBlockPos pos, TerraBiomeSource biomes, TerraCaveField field, Cache cache,
            int x, int y, int z, int minY, int maxY, int seaLevel) {
        Section s = cache.get(biomes, x, z, minY, maxY, seaLevel);
        int cell = s == null ? NONE : s.cell(y, true);
        if (cell == LAVA) return true; // lava or its crust: both hold
        if (cell == AIR) return false;
        if (chunk != null && (x >> 4) == chunk.getPos().x() && (z >> 4) == chunk.getPos().z()) {
            // inside this chunk the noise caves and the vanilla carvers are already in the blocks
            BlockState st = chunk.getBlockState(pos.set(x, y, z));
            return !st.isAir() && st.getFluidState().isEmpty();
        }
        if (!TerraConfig.generateCaves) return true;
        int groundY = TerraColumns.clampSurface(TerraColumns.rawHeight(biomes, x, z, seaLevel), minY, maxY);
        // the same rule as TerraColumns.carveCaves: no caves under the sea floor and beaches
        if (groundY < seaLevel + 3) return true;
        return !field.isCave(x, y, z, groundY, minY);
    }

    /**
     * Second look at the lava of one chunk's tubes, at decoration time, when every chunk around it is carved: the vanilla carvers of a neighbouring
     * chunk can open a tunnel beside the river that the carve-time check could not see (it predicts only Terra's own caves outside the chunk).
     * Lava with an open side or open space under it becomes a magma crust, so no lava face hangs in the air of a tunnel. Returns the blocks sealed.
     */
    public static int sealOpenLava(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, int minY, int maxY, int seaLevel) {
        if (!TerraConfig.volcanicCaveLava) return 0;
        Cache cache = new Cache();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        int sealed = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = chunkPos.getMinBlockX() + lx, z = chunkPos.getMinBlockZ() + lz;
                Section s = cache.get(biomes, x, z, minY, maxY, seaLevel);
                if (s == null) continue;
                // bottom up: a cell sealed below holds the one above it
                for (int y = s.floorY - 3; y <= s.floorY - 2; y++) {
                    if (s.cell(y, true) != LAVA || !level.getBlockState(pos.set(x, y, z)).is(Blocks.LAVA)) continue;
                    if (holdsLava(level, side.set(x, y - 1, z)) && holdsLava(level, side.set(x + 1, y, z)) && holdsLava(level, side.set(x - 1, y, z))
                            && holdsLava(level, side.set(x, y, z + 1)) && holdsLava(level, side.set(x, y, z - 1))) continue;
                    level.setBlock(pos, CRUST, 2);
                    sealed++;
                }
            }
        }
        return sealed;
    }

    /**
     * A neighbour lava cannot flow into: more lava, or a block that stops motion as {@code FlowingFluid} asks it (lava flows into air, other fluids,
     * replaceable blocks such as snow layers and lichen, and blocks without a solid collision box such as plants). A full collision cube also
     * holds: the same answer where the block state caches are not built yet.
     */
    private static boolean holdsLava(WorldGenLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (st.is(Blocks.LAVA)) return true;
        FluidState fluid = st.getFluidState();
        if (!fluid.isEmpty()) return fluid.is(FluidTags.LAVA);
        if (st.isAir() || st.canBeReplaced()) return false;
        return GameBlocks.blocksMotion(st) || st.isCollisionShapeFullBlock(level, pos);
    }
}
