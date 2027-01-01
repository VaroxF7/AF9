package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.util.GameStructures;
import com.ashfall.terrain.util.GameBlocks;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * A Tinkers' Construct smeltery built beside the blacksmith (the village weaponsmith / blacksmith house) of every village.
 *
 * <p>Written fresh for this mod from Tinkers' Construct block ids looked up at run time (no Tinkers' Construct code or
 * asset is copied; the mod is not a compile dependency). When Tinkers' Construct is not installed nothing is placed.
 * The site is derived only from the village's pieces, so every chunk of the village computes the same smeltery; each
 * chunk places just the part inside itself. One smeltery per village, on the first side of the blacksmith (gap of one
 * or two blocks, so it stays on the levelled village ground) where it touches no other village piece.
 *
 * <p>The structure is a ready-to-form smeltery: a 5x5 seared brick floor, a 3x3x3 open interior, a controller facing the
 * blacksmith, a seared fuel tank and a drain in the side walls. The player right-clicks the controller to form it.
 */
public final class TerraVillageSmeltery {

    private TerraVillageSmeltery() {}

    private static final String MOD = "tconstruct";
    private static final int HALF = 2; // 5x5 outer footprint
    private static final int WALL_HEIGHT = 3;

    record Site(int cx, int cz, int floorY, Direction front) {}

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, StructureManager structureManager) {
        if (structureManager == null) return;
        Block controller = block("smeltery_controller");
        Block bricks = block("seared_bricks");
        if (controller == Blocks.AIR || bricks == Blocks.AIR) return; // Tinkers' Construct not installed
        Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        List<StructureStart> starts = GameStructures.starts(structureManager, chunkPos,
                st -> StructureTerrainBlender.isVillage(registry, st));
        for (StructureStart start : starts) {
            if (start == null) continue;
            Site site = findSite(start);
            if (site != null) build(level, chunkPos, site, controller, bricks);
        }
    }

    private static Block block(String name) {
        Block b = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath(MOD, name));
        return b == null ? Blocks.AIR : b;
    }

    private static boolean isBlacksmith(StructurePiece piece) {
        if (!(piece instanceof PoolElementStructurePiece pool)) return false;
        String name = pool.getElement().toString();
        return name.contains("weaponsmith") || name.contains("blacksmith");
    }

    /** First blacksmith piece of the village and a free spot beside it, or null. Pure function of the village pieces. */
    static Site findSite(StructureStart start) {
        List<StructurePiece> pieces = start.getPieces();
        StructurePiece smith = null;
        for (StructurePiece p : pieces) {
            if (isBlacksmith(p)) {
                smith = p;
                break;
            }
        }
        if (smith == null) return null;
        BoundingBox sb = smith.getBoundingBox();
        int ground = StructureTerrainBlender.pieceGroundLevel(smith);
        int floorY = ground - 1;
        int rot = Math.floorMod(start.getChunkPos().x() * 31 + start.getChunkPos().z(), 4);
        Direction[] horizontals = { Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST };
        int[] offsets = { 0, 1, -1, 2, -2, 3, -3, 4, -4 };
        int midX = (sb.minX() + sb.maxX()) / 2;
        int midZ = (sb.minZ() + sb.maxZ()) / 2;
        for (int gap = 1; gap <= 2; gap++) {
            for (int d = 0; d < 4; d++) {
                Direction dir = horizontals[(d + rot) % 4]; // side of the blacksmith the smeltery stands on
                for (int off : offsets) {
                    int cx;
                    int cz;
                    switch (dir) {
                        case NORTH -> { cx = midX + off; cz = sb.minZ() - gap - 1 - HALF; }
                        case SOUTH -> { cx = midX + off; cz = sb.maxZ() + gap + 1 + HALF; }
                        case WEST -> { cx = sb.minX() - gap - 1 - HALF; cz = midZ + off; }
                        default -> { cx = sb.maxX() + gap + 1 + HALF; cz = midZ + off; }
                    }
                    BoundingBox box = new BoundingBox(cx - HALF - 1, floorY - 1, cz - HALF - 1,
                            cx + HALF + 1, floorY + WALL_HEIGHT + 2, cz + HALF + 1);
                    boolean free = true;
                    for (StructurePiece other : pieces) {
                        if (other != smith && other.getBoundingBox().intersects(box)) {
                            free = false;
                            break;
                        }
                    }
                    if (free) return new Site(cx, cz, floorY, dir.getOpposite()); // controller faces the blacksmith
                }
            }
        }
        return null;
    }

    private static void build(WorldGenLevel level, ChunkPos chunkPos, Site site, Block controller, Block bricks) {
        Block stone = block("seared_stone");
        if (stone == Blocks.AIR) stone = bricks;
        Block tank = block("seared_fuel_tank");
        Block drain = block("seared_drain");
        Direction front = site.front();
        Direction right = front.getClockWise();
        int minX = chunkPos.getMinBlockX();
        int maxX = chunkPos.getMaxBlockX();
        int minZ = chunkPos.getMinBlockZ();
        int maxZ = chunkPos.getMaxBlockZ();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int u = -HALF; u <= HALF; u++) {
            for (int v = -HALF; v <= HALF; v++) { // v = HALF is the front wall (controller side)
                int x = site.cx() + right.getStepX() * u + front.getStepX() * v;
                int z = site.cz() + right.getStepZ() * u + front.getStepZ() * v;
                if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
                // foundation so the floor never hangs over a dip
                for (int y = site.floorY() - 1; y >= site.floorY() - 8; y--) {
                    BlockState below = level.getBlockState(p.set(x, y, z));
                    if (GameBlocks.blocksMotion(below) && below.getFluidState().isEmpty()) break;
                    level.setBlock(p, stone.defaultBlockState(), 2);
                }
                level.setBlock(p.set(x, site.floorY(), z), bricks.defaultBlockState(), 2);
                boolean edge = Math.abs(u) == HALF || Math.abs(v) == HALF;
                boolean corner = Math.abs(u) == HALF && Math.abs(v) == HALF;
                for (int h = 1; h <= WALL_HEIGHT + 1; h++) {
                    BlockState st = Blocks.AIR.defaultBlockState();
                    if (edge && h <= WALL_HEIGHT) {
                        st = (corner || h == WALL_HEIGHT ? stone : bricks).defaultBlockState();
                        if (h == 1 && u == 0 && v == HALF) {
                            st = withFacing(controller.defaultBlockState(), front);
                        } else if (h == 1 && u == -HALF && v == 0 && tank != Blocks.AIR) {
                            st = tank.defaultBlockState();
                        } else if (h == 1 && u == HALF && v == 0 && drain != Blocks.AIR) {
                            st = withFacing(drain.defaultBlockState(), right);
                        }
                    }
                    level.setBlock(p.set(x, site.floorY() + h, z), st, 2);
                }
            }
        }
    }

    private static BlockState withFacing(BlockState state, Direction dir) {
        for (Property<?> prop : state.getProperties()) {
            if (prop instanceof EnumProperty<?> && prop.getValueClass() == Direction.class && prop.getName().equals("facing") && prop.getPossibleValues().contains(dir)) {
                @SuppressWarnings("unchecked")
                Property<Direction> facing = (Property<Direction>) prop;
                return state.setValue(facing, dir);
            }
        }
        return state;
    }
}
