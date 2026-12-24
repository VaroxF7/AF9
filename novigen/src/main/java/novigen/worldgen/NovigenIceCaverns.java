package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.RegistryObject;
import novigen.NovigenIceCaveBlocks;
import novigen.config.NovigenConfig;

/**
 * The glacier caves under snowy and icy land: where the systems of {@link NovigenIceSystem} lie, how they get into a chunk and into the biome map, and their decoration.
 * Written for Novigen, no code of another mod.
 *
 * <p>One system at most lies in each cell of a {@value #CELL} block grid. It is a pure function of the position and the seed, so neighbouring chunks agree. All of it
 * keeps {@link NovigenIceSystem#ROOF_MARGIN} blocks of rock over it, below everything the far terrain shows, except the shafts that open at the surface: those are
 * carved whole on both sides, so the far terrain shows the same holes. The hollows are {@code novigen:ice_caves} biome ({@link #contains}).
 */
public final class NovigenIceCaverns {

    private NovigenIceCaverns() {}

    static final int CELL = NovigenCaveGrid.CELL;
    /** share of the cells (in percent) that try to hold a system */
    private static final int SHARE = 85;
    /** share of the systems that look for a place to open at the surface; about one in three finds one */
    private static final float OPEN_SHARE = 0.7f;
    /** the biome ends this far under the ground, so the surface keeps its own above an open shaft */
    private static final int BIOME_MARGIN = 14;

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();

    private static final NovigenCaveGrid GRID = new NovigenCaveGrid(SHARE, OPEN_SHARE, 1, biomes -> new NovigenIceSystem.Land() {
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
    static NovigenIceSystem systemOf(NovigenBiomeSource biomes, int gx, int gz) {
        return GRID.systemOf(biomes, gx, gz);
    }

    /** The system whose blocks a column holds (the first one, when two should ever touch), or null. */
    private static NovigenIceSystem.Column columnAt(NovigenBiomeSource biomes, int x, int z, boolean openShaftsOnly) {
        return GRID.around(biomes, x, z, s -> !s.covers(x, z) || openShaftsOnly && !s.open ? null : s.column(biomes.getTerrainNoise(), x, z));
    }

    static NovigenIceSystem.Column columnAt(NovigenBiomeSource biomes, int x, int z) {
        return columnAt(biomes, x, z, false);
    }

    /** True in and close around the hollows of a system, for the biome; never near the ground. */
    public static boolean contains(NovigenBiomeSource biomes, int x, int y, int z) {
        return GRID.around(biomes, x, z, s -> s.contains(x, y, z) && (!s.open || y <= s.shaftGround - BIOME_MARGIN) ? s : null) != null;
    }

    /**
     * Carves the system through one column, after the noise caves, and sets its ice. The dark rock comes with the decoration, when the ores are in place.
     *
     * @param surfaceOnly just what can be seen from the ground: the shafts that open there, from top to bottom
     * @return the blocks changed
     */
    public static int carve(NovigenColumns.Column col, NovigenBiomeSource biomes, int wx, int wz, int minY, boolean surfaceOnly) {
        NovigenIceSystem.Column c = columnAt(biomes, wx, wz, surfaceOnly);
        if (c == null || surfaceOnly && !c.openShaft) return 0;
        int changed = 0;
        int ground = Integer.MIN_VALUE; // looked up when the first block is set
        for (int y = Math.max(c.minY, minY + NovigenCaveField.FLOOR_MARGIN); y <= c.maxY(); y++) {
            byte cell = c.at(y);
            if (cell == NovigenIceSystem.NONE) continue;
            BlockState cur = col.get(y);
            if (cur.is(Blocks.BEDROCK)) continue;
            if (cell == NovigenIceSystem.AIR) {
                if (cur.isAir()) continue;
                col.set(y, CAVE_AIR);
            } else {
                boolean hollow = cur.isAir() || !cur.getFluidState().isEmpty();
                if (hollow && !c.fixedAt(y)) continue; // another cave opens here: a way in
                if (ground == Integer.MIN_VALUE) ground = biomes.groundAt(wx, wz);
                if (y > ground - 3) continue; // the ground around an open shaft stays as it is, also where only the ice round the shaft reaches it
                if (cell == NovigenIceSystem.ROCK || cell == NovigenIceSystem.RIMED) {
                    if (!hollow) continue;
                    col.set(y, y < 0 ? NovigenColumns.DEEPSLATE : NovigenColumns.STONE);
                } else {
                    col.set(y, block(cell));
                }
            }
            changed++;
        }
        return changed;
    }

    static BlockState block(byte cell) {
        return switch (cell) { // the second block stands in where Novigen's are not registered (unit tests)
            case NovigenIceSystem.GLACIER -> state(NovigenIceCaveBlocks.GLACIER_ICE, Blocks.PACKED_ICE);
            case NovigenIceSystem.DEEP -> state(NovigenIceCaveBlocks.DEEP_ICE, Blocks.BLUE_ICE);
            case NovigenIceSystem.SCALLOPED -> state(NovigenIceCaveBlocks.SCALLOPED_ICE, Blocks.BLUE_ICE);
            case NovigenIceSystem.ASH -> state(NovigenIceCaveBlocks.ASH_BANDED_ICE, Blocks.PACKED_ICE);
            case NovigenIceSystem.LAKE -> state(NovigenIceCaveBlocks.LAKE_ICE, Blocks.ICE);
            case NovigenIceSystem.RIME -> state(NovigenIceCaveBlocks.RIME, Blocks.SNOW_BLOCK);
            case NovigenIceSystem.TILL -> state(NovigenIceCaveBlocks.GLACIAL_TILL, Blocks.GRAVEL);
            case NovigenIceSystem.GLOW -> state(NovigenIceCaveBlocks.GLOW_ICE, Blocks.SEA_LANTERN);
            case NovigenIceSystem.ROCK -> state(NovigenIceCaveBlocks.FROSTROCK, Blocks.DEEPSLATE);
            case NovigenIceSystem.RIMED -> state(NovigenIceCaveBlocks.RIMED_FROSTROCK, Blocks.TUFF);
            default -> CAVE_AIR;
        };
    }

    private static BlockState state(RegistryObject<Block> block, Block standIn) {
        return (block.isPresent() ? block.get() : standIn).defaultBlockState();
    }

    /** The height of the ground over a shaft that opens there and reaches this column, or {@link Integer#MAX_VALUE}. */
    static int openGround(NovigenBiomeSource biomes, int x, int z) {
        if (!NovigenConfig.generateIceCaverns) return Integer.MAX_VALUE;
        NovigenIceSystem open = GRID.around(biomes, x, z, s -> s.open && Math.hypot(x - s.px[0], z - s.pz[0]) < s.shaftRadius + 6f ? s : null);
        return open == null ? Integer.MAX_VALUE : open.shaftGround;
    }

    /**
     * The dark skin of the rock, before the other caves are dressed: natural rock only, so ores stay in sight. Only blocks of this chunk are set.
     *
     * @param surfaceOnly just the shafts that open at the surface, for the far terrain
     */
    public static void skin(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, boolean surfaceOnly) {
        if (!NovigenConfig.generateIceCaverns) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = chunkPos.getMinBlockX(); x <= chunkPos.getMaxBlockX(); x++) {
            for (int z = chunkPos.getMinBlockZ(); z <= chunkPos.getMaxBlockZ(); z++) {
                NovigenIceSystem.Column c = columnAt(biomes, x, z, surfaceOnly);
                if (c == null || surfaceOnly && !c.openShaft) continue;
                for (int y = Math.max(c.minY, level.getMinBuildHeight() + NovigenCaveField.FLOOR_MARGIN); y <= c.maxY(); y++) {
                    byte cell = c.at(y);
                    if (cell != NovigenIceSystem.ROCK && cell != NovigenIceSystem.RIMED) continue;
                    if (NovigenCaveBiomes.isRock(level.getBlockState(pos.set(x, y, z)))) level.setBlock(pos, block(cell), 2);
                }
            }
        }
    }
}
