package com.ashfall.terrain.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.RegistryObject;
import com.ashfall.terrain.TerraIceCaveBlocks;
import com.ashfall.terrain.config.TerraConfig;

/**
 * The glacier caves under snowy and icy land: where the systems of {@link TerraIceSystem} lie, how they get into a chunk and into the biome map, and their decoration.
 * Written for Terra, no code of another mod.
 *
 * <p>One system at most lies in each cell of a {@value #CELL} block grid. It is a pure function of the position and the seed, so neighbouring chunks agree. All of it
 * keeps {@link TerraIceSystem#ROOF_MARGIN} blocks of rock over it, below everything the far terrain shows, except the shafts that open at the surface: those are
 * carved whole on both sides, so the far terrain shows the same holes. The hollows are {@code ashfall_terrain:ice_caves} biome ({@link #contains}).
 */
public final class TerraIceCaverns {

    private TerraIceCaverns() {}

    static final int CELL = TerraCaveGrid.CELL;
    /** share of the cells (in percent) that try to hold a system */
    private static final int SHARE = 85;
    /** share of the systems that look for a place to open at the surface; about one in three finds one */
    private static final float OPEN_SHARE = 0.7f;
    /** the biome ends this far under the ground, so the surface keeps its own above an open shaft */
    private static final int BIOME_MARGIN = 14;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();

    private static final TerraCaveGrid GRID = new TerraCaveGrid(SHARE, OPEN_SHARE, 1, biomes -> new TerraIceSystem.Land() {
        @Override
        public int ground(int x, int z) {
            return biomes.groundAt(x, z);
        }

        @Override
        public float coldness(int x, int z) {
            return biomes.iceColdness(x, z);
        }
    });

    /** The system of a grid cell, or null. */
    static TerraIceSystem systemOf(TerraBiomeSource biomes, int gx, int gz) {
        return GRID.systemOf(biomes, gx, gz);
    }

    /** The system whose blocks a column holds (the first one, when two should ever touch), or null. */
    private static TerraIceSystem.Column columnAt(TerraBiomeSource biomes, int x, int z, boolean openShaftsOnly) {
        return GRID.around(biomes, x, z, s -> !s.covers(x, z) || openShaftsOnly && !s.open ? null : s.column(biomes.getTerrainNoise(), x, z));
    }

    static TerraIceSystem.Column columnAt(TerraBiomeSource biomes, int x, int z) {
        return columnAt(biomes, x, z, false);
    }

    /** True in and close around the hollows of a system, for the biome; never near the ground. */
    public static boolean contains(TerraBiomeSource biomes, int x, int y, int z) {
        return GRID.around(biomes, x, z, s -> s.contains(x, y, z) && (!s.open || y <= s.shaftGround - BIOME_MARGIN) ? s : null) != null;
    }

    /**
     * Carves the system through one column, after the noise caves, and sets its ice. The dark rock comes with the decoration, when the ores are in place.
     *
     * @param surfaceOnly just what can be seen from the ground: the shafts that open there, from top to bottom
     * @return the blocks changed
     */
    public static int carve(TerraColumns.Column col, TerraBiomeSource biomes, int wx, int wz, int minY, boolean surfaceOnly) {
        TerraIceSystem.Column c = columnAt(biomes, wx, wz, surfaceOnly);
        if (c == null || surfaceOnly && !c.openShaft) return 0;
        int changed = 0;
        int ground = Integer.MIN_VALUE; // looked up when the first block is set
        for (int y = Math.max(c.minY, minY + TerraCaveField.FLOOR_MARGIN); y <= c.maxY(); y++) {
            byte cell = c.at(y);
            if (cell == TerraIceSystem.NONE) continue;
            BlockState cur = col.get(y);
            if (cur.is(Blocks.BEDROCK)) continue;
            if (cell == TerraIceSystem.AIR) {
                if (cur.isAir()) continue;
                col.set(y, CAVE_AIR);
            } else {
                boolean hollow = cur.isAir() || !cur.getFluidState().isEmpty();
                if (hollow && !c.fixedAt(y)) continue; // another cave opens here: a way in
                if (ground == Integer.MIN_VALUE) ground = biomes.groundAt(wx, wz);
                if (y > ground - 3) continue; // the ground around an open shaft stays as it is, also where only the ice round the shaft reaches it
                if (cell == TerraIceSystem.ROCK || cell == TerraIceSystem.RIMED) {
                    if (!hollow) continue;
                    col.set(y, y < 0 ? TerraColumns.DEEPSLATE : TerraColumns.STONE);
                } else {
                    col.set(y, block(cell));
                }
            }
            changed++;
        }
        return changed;
    }

    static BlockState block(byte cell) {
        return switch (cell) { // the second block stands in where Terra's are not registered (unit tests)
            case TerraIceSystem.GLACIER -> state(TerraIceCaveBlocks.GLACIER_ICE, Blocks.PACKED_ICE);
            case TerraIceSystem.DEEP -> state(TerraIceCaveBlocks.DEEP_ICE, Blocks.BLUE_ICE);
            case TerraIceSystem.SCALLOPED -> state(TerraIceCaveBlocks.SCALLOPED_ICE, Blocks.BLUE_ICE);
            case TerraIceSystem.ASH -> state(TerraIceCaveBlocks.ASH_BANDED_ICE, Blocks.PACKED_ICE);
            case TerraIceSystem.LAKE -> state(TerraIceCaveBlocks.LAKE_ICE, Blocks.ICE);
            case TerraIceSystem.RIME -> state(TerraIceCaveBlocks.RIME, Blocks.SNOW_BLOCK);
            case TerraIceSystem.TILL -> state(TerraIceCaveBlocks.GLACIAL_TILL, Blocks.GRAVEL);
            case TerraIceSystem.GLOW -> state(TerraIceCaveBlocks.GLOW_ICE, Blocks.SEA_LANTERN);
            case TerraIceSystem.ROCK -> state(TerraIceCaveBlocks.FROSTROCK, Blocks.DEEPSLATE);
            case TerraIceSystem.RIMED -> state(TerraIceCaveBlocks.RIMED_FROSTROCK, Blocks.TUFF);
            default -> CAVE_AIR;
        };
    }

    private static BlockState state(RegistryObject<Block> block, Block standIn) {
        return (block.isPresent() ? block.get() : standIn).defaultBlockState();
    }

    /** The height of the ground over a shaft that opens there and reaches this column, or {@link Integer#MAX_VALUE}. */
    static int openGround(TerraBiomeSource biomes, int x, int z) {
        if (!TerraConfig.generateIceCaverns) return Integer.MAX_VALUE;
        TerraIceSystem open = GRID.around(biomes, x, z, s -> s.open && Math.hypot(x - s.px[0], z - s.pz[0]) < s.shaftRadius + 6f ? s : null);
        return open == null ? Integer.MAX_VALUE : open.shaftGround;
    }

    /**
     * The dark skin of the rock, before the other caves are dressed: natural rock only, so ores stay in sight. Only blocks of this chunk are set.
     *
     * @param surfaceOnly just the shafts that open at the surface, for the far terrain
     */
    public static void skin(WorldGenLevel level, ChunkPos chunkPos, TerraBiomeSource biomes, boolean surfaceOnly) {
        if (!TerraConfig.generateIceCaverns) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                TerraIceSystem.Column c = columnAt(biomes, x, z, surfaceOnly);
                if (c == null || surfaceOnly && !c.openShaft) continue;
                for (int y = Math.max(c.minY, level.getMinBuildHeight() + TerraCaveField.FLOOR_MARGIN); y <= c.maxY(); y++) {
                    byte cell = c.at(y);
                    if (cell != TerraIceSystem.ROCK && cell != TerraIceSystem.RIMED) continue;
                    if (TerraCaveBiomes.isRock(level.getBlockState(pos.set(x, y, z)))) level.setBlock(pos, block(cell), 2);
                }
            }
        }
    }
}
