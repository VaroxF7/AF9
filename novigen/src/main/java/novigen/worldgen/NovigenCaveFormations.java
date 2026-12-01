package novigen.worldgen;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.level.levelgen.Heightmap;
import novigen.NovigenFormations;
import novigen.block.CaveFormationBlock;

/**
 * Stalactites, stalagmites and columns in the stone of the cave. In every cave (not just vanilla's dripstone biomes) clusters of formations
 * grow from ceilings and floors; each one is the formation block that matches the rock it grows from ({@link NovigenFormations}), so a marble
 * cave has marble spikes and a deepslate cave deepslate ones. Big caverns get long formations and sometimes full columns where a stalactite
 * meets a stalagmite; tunnels get short ones, and nothing ever blocks a walkway (3 free blocks of headroom, stalagmites only where there is
 * room around them). Runs before {@link NovigenCaveSlabsGen}, which smooths the floors and ceilings with slabs afterwards.
 */
public final class NovigenCaveFormations {

    private NovigenCaveFormations() {}

    private static final int ATTEMPTS = 150;
    /** how far a ceiling or floor is looked for from a cave block */
    private static final int SCAN = 40;
    /** longest formation of a cave, in blocks */
    static final int MAX_LENGTH = 16;
    /** blocks kept free between the tips of a stalactite and a stalagmite (not a column) */
    static final int HEADROOM = 3;

    /**
     * Lengths of the formations of one spot: {@code {stalactite, stalagmite}} for a gap of {@code gap} air blocks between floor and ceiling.
     * When the two add up to the gap they meet and form a column. Pure function of its arguments (unit tested).
     */
    static int[] plan(int gap, boolean ceiling, boolean floor, float scale, Random r) {
        int cap = Math.max(1, Math.min(MAX_LENGTH, (int) (gap * 0.6f)));
        float a = r.nextFloat();
        float b = r.nextFloat();
        if (ceiling && floor && gap >= 6 && gap <= 20 && r.nextFloat() < 0.2f * scale) {
            int down = Math.max(1, Math.min(gap - 1, gap / 2 + r.nextInt(3) - 1));
            return new int[] {down, gap - down};
        }
        int down = ceiling ? 1 + (int) (a * a * cap * scale) : 0;
        int up = floor ? 1 + (int) (b * b * cap * scale) : 0;
        int room = gap - HEADROOM;
        while (down + up > room && down + up > 0) {
            if (up >= down) up--;
            else down--;
        }
        return new int[] {down, up};
    }

    /** Thickness of the piece {@code k} blocks from the tip of a formation {@code length} long (k = 0 is the tip). */
    static DripstoneThickness thickness(int k, int length, boolean merged) {
        if (k == 0) return merged ? DripstoneThickness.TIP_MERGE : DripstoneThickness.TIP;
        if (k == 1) return DripstoneThickness.FRUSTUM;
        return k == length - 1 ? DripstoneThickness.BASE : DripstoneThickness.MIDDLE;
    }

    private static boolean passable(BlockState s) {
        return s.isAir() || s.is(Blocks.WATER);
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, StructureManager structures, RandomSource rand) {
        int minY = level.getMinBuildHeight() + 10;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < ATTEMPTS; i++) {
            int x = chunkPos.getMinBlockX() + rand.nextInt(16);
            int z = chunkPos.getMinBlockZ() + rand.nextInt(16);
            int maxY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 8;
            if (maxY <= minY) continue;
            int y = minY + rand.nextInt(maxY - minY + 1);
            p.set(x, y, z);
            if (!level.getBlockState(p).isAir()) continue;
            if (structures != null && structures.hasAnyStructureAt(p)) continue;
            cluster(level, x, y, z, rand);
        }
    }

    private static void cluster(WorldGenLevel level, int cx, int cy, int cz, RandomSource rand) {
        int members = 2 + rand.nextInt(6);
        for (int m = 0; m < members; m++) {
            int dx = m == 0 ? 0 : rand.nextInt(7) - 3;
            int dz = m == 0 ? 0 : rand.nextInt(7) - 3;
            float scale = 1.0f - 0.18f * Math.max(Math.abs(dx), Math.abs(dz));
            int y = airNear(level, cx + dx, cy, cz + dz);
            if (y == Integer.MIN_VALUE) continue;
            spot(level, cx + dx, y, cz + dz, scale, new Random(rand.nextLong()));
        }
    }

    /** The y of a cave air block in the column within 4 blocks of {@code y}, or MIN_VALUE. */
    private static int airNear(WorldGenLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int d = 0; d <= 4; d++) {
            p.set(x, y + d, z);
            if (level.getBlockState(p).isAir()) return y + d;
            p.set(x, y - d, z);
            if (level.getBlockState(p).isAir()) return y - d;
        }
        return Integer.MIN_VALUE;
    }

    private static void spot(WorldGenLevel level, int x, int y, int z, float scale, Random r) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int ceilY = Integer.MIN_VALUE;
        for (int d = 1; d <= SCAN; d++) {
            p.set(x, y + d, z);
            if (!passable(level.getBlockState(p))) {
                ceilY = y + d;
                break;
            }
        }
        if (ceilY == Integer.MIN_VALUE) return; // open to the sky or a huge void: no formation
        int floorY = Integer.MIN_VALUE;
        for (int d = 0; d <= SCAN; d++) {
            p.set(x, y - d, z);
            if (!passable(level.getBlockState(p))) {
                floorY = y - d;
                break;
            }
        }
        boolean hasFloor = floorY != Integer.MIN_VALUE;
        int gap = ceilY - (hasFloor ? floorY : y - SCAN) - 1;
        if (gap < HEADROOM + 1) return;

        Block ceilingRock = level.getBlockState(p.set(x, ceilY, z)).getBlock();
        Block ceilingFormation = NovigenFormations.formationOf(ceilingRock);
        Block floorFormation = hasFloor ? NovigenFormations.formationOf(level.getBlockState(p.set(x, floorY, z)).getBlock()) : null;
        boolean wantFloor = hasFloor && (floorFormation != null || ceilingFormation != null) && openSides(level, x, floorY + 1, z) >= 3;
        int[] plan = plan(gap, ceilingFormation != null, wantFloor, scale, r);
        int down = plan[0];
        int up = plan[1];
        boolean column = down > 0 && up > 0 && down + up == gap;
        Block stalactite = ceilingFormation != null ? ceilingFormation : floorFormation;
        Block stalagmite = column ? stalactite : (floorFormation != null ? floorFormation : ceilingFormation);

        if (down > 0 && stalactite != null) grow(level, stalactite, x, ceilY - 1, z, Direction.DOWN, down, column);
        if (up > 0 && stalagmite != null) grow(level, stalagmite, x, floorY + 1, z, Direction.UP, up, column);
    }

    /** Number of the four horizontal neighbours of the block that are free (a formation is never placed in a 1 block wide passage). */
    private static int openSides(WorldGenLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int open = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            p.set(x + d.getStepX(), y, z + d.getStepZ());
            if (passable(level.getBlockState(p))) open++;
        }
        return open;
    }

    /** Places {@code length} blocks from {@code start} (the block next to the support) away from it, in direction {@code tip}. */
    private static void grow(WorldGenLevel level, Block formation, int x, int startY, int z, Direction tip, int length, boolean merged) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        // cells run from the support (startY) towards the tip: a stalactite (tip DOWN) goes down from the ceiling, a stalagmite up from the floor
        int dir = tip == Direction.DOWN ? -1 : 1;
        int run = 0;
        for (int k = 0; k < length; k++) {
            BlockState s = level.getBlockState(p.set(x, startY + dir * k, z));
            if (!passable(s)) break;
            run++;
        }
        if (run == 0) return;
        for (int k = 0; k < run; k++) {
            int fromTip = run - 1 - k;
            p.set(x, startY + dir * k, z);
            boolean water = level.getBlockState(p).is(Blocks.WATER);
            BlockState state = formation.defaultBlockState()
                    .setValue(CaveFormationBlock.TIP_DIRECTION, tip)
                    .setValue(CaveFormationBlock.THICKNESS, thickness(fromTip, run, merged && run == length))
                    .setValue(CaveFormationBlock.WATERLOGGED, water);
            level.setBlock(p, state, 2);
        }
    }
}
