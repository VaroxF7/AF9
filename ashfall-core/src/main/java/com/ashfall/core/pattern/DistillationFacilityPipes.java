package com.ashfall.core.pattern;

import com.gregtechceu.gtceu.api.blockentity.PipeBlockEntity;
import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;


import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * The real GT pipes of the Distillation Facility (ashfall-core/src/main/java/com/ashfall/core/startup/machines/DistillationFacility.java), the way the
 * Chemical Plant has them ({@link ChemicalPlantPipes}): the pattern asks for exactly this pipe block
 * at each spot, as in Janne's structure file (v3.nbt), and the controller sets the connections itself, so an auto-built facility (which places plain pipes) ends up connected the way the file
 * has it. The file's 9 framed pipes are plain pipes here: the frame is not asked for.
 * <p>
 * The masks are written for a controller facing SOUTH (the file as it stands in the world); {@link ChemicalPlantPipes#rotate}
 * turns them for the other facings. The positions are the file's coordinates, the controller stands at {@link #CX},
 * {@link #CY}, {@link #CZ}. The pipes are marked with {@link ChemicalPlantPipes#LOCK_TAG}, so {@code PipeBlockMixin} keeps their
 * connections as they are.
 */
public final class DistillationFacilityPipes {

    /** The controller's spot in the file's coordinates (where the green wool stood). */
    public static final int CX = 4, CY = 2, CZ = 13;

    /** {@code frame}: the file has the pipe in a HSLA Steel Frame (not asked for, kept as a note of the file). */
    public record Pipe(int x, int y, int z, String block, int mask, boolean frame) {}

    /** Every pipe of the file. */
    public static final List<Pipe> PIPES = List.of(
            new Pipe(6, 3, 2, "gtceu:tungsten_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 2, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 2, "gtceu:tungsten_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 2, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 2, "gtceu:tungsten_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 3, "gtceu:stainless_steel_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 3, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 3, "gtceu:stainless_steel_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 3, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 3, "gtceu:stainless_steel_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 4, "gtceu:stainless_steel_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 4, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 4, "gtceu:stainless_steel_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 4, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 4, "gtceu:stainless_steel_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 6, "gtceu:stainless_steel_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 6, "gtceu:stainless_steel_small_fluid_pipe", 34, false),
            new Pipe(4, 4, 6, "gtceu:stainless_steel_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 6, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 6, "gtceu:stainless_steel_small_fluid_pipe", 17, false),
            new Pipe(3, 5, 6, "gtceu:stainless_steel_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 7, "gtceu:tungsten_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 7, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 7, "gtceu:tungsten_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 7, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 7, "gtceu:tungsten_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 8, "gtceu:stainless_steel_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 8, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 8, "gtceu:stainless_steel_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 8, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 8, "gtceu:stainless_steel_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 10, "gtceu:stainless_steel_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 10, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 10, "gtceu:stainless_steel_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 10, "gtceu:stainless_steel_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 10, "gtceu:stainless_steel_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 11, "gtceu:tungsten_small_fluid_pipe", 3, false),
            new Pipe(6, 4, 11, "gtceu:tungsten_small_fluid_pipe", 3, false),
            new Pipe(3, 5, 11, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(4, 5, 11, "gtceu:tungsten_small_fluid_pipe", 48, true),
            new Pipe(5, 5, 11, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(6, 5, 11, "gtceu:tungsten_small_fluid_pipe", 17, false),
            new Pipe(6, 3, 12, "gtceu:tungsten_small_fluid_pipe", 3, false),
            new Pipe(3, 4, 12, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(4, 4, 12, "gtceu:tungsten_small_fluid_pipe", 48, true),
            new Pipe(5, 4, 12, "gtceu:tungsten_small_fluid_pipe", 48, false),
            new Pipe(6, 4, 12, "gtceu:tungsten_small_fluid_pipe", 17, false)
    );

    private DistillationFacilityPipes() {}

    /** Where a pipe of the file stands in the world for a controller at {@code controller} facing {@code facing}. */
    public static BlockPos worldPos(BlockPos controller, Direction facing, Pipe pipe) {
        int dx = pipe.x() - CX, dz = pipe.z() - CZ;
        for (int i = 0; i < facing.get2DDataValue(); i++) {
            int tmp = dx;
            dx = -dz;
            dz = tmp;
        }
        return controller.offset(dx, pipe.y() - CY, dz);
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
    }

    /**
     * This pipe block, for the pattern. The connections ({@code mask}, in the file's frame) are not asked for there: the
     * controller sets them itself, before the structure forms and as long as it stands ({@link #repair}).
     */
    public static MultiPredicate pipe(String blockId, int mask) {
        return AshfallPatterns.blocks(() -> block(blockId));
    }

    /** The same; {@code frame} is the file's note of a framed pipe (a framed or a plain pipe both form). */
    public static MultiPredicate pipe(String blockId, int mask, boolean frame) {
        return pipe(blockId, mask);
    }

    /**
     * What is wrong at the pipe spots of the file (at most {@code limit} lines, as "x y z: what"): a controller shows these while the
     * facility is not formed, so a pattern that does not form says which pipe it is.
     */
    public static List<String> problems(Level level, BlockPos controller, Direction facing, int limit) {
        List<String> out = new ArrayList<>();
        for (Pipe spot : PIPES) {
            if (out.size() >= limit) break;
            BlockPos pos = worldPos(controller, facing, spot);
            String where = pos.getX() + " " + pos.getY() + " " + pos.getZ() + ": ";
            if (!level.isLoaded(pos)) {
                out.add(where + "not loaded");
                continue;
            }
            Block want = block(spot.block());
            if (!level.getBlockState(pos).is(want)) {
                out.add(where + "needs " + spot.block() + ", has " + BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
            } else if (!(level.getBlockEntity(pos) instanceof PipeBlockEntity<?, ?> pipe)) {
                out.add(where + "no pipe block entity");
            } else if (pipe.getConnections() != ChemicalPlantPipes.rotate(spot.mask(), facing)) {
                out.add(where + "connections " + pipe.getConnections() + ", want " + ChemicalPlantPipes.rotate(spot.mask(), facing));
            }
        }
        return out;
    }

    /** Lets the pipes at the file's spots behave as normal pipes again (the controller or the structure is gone). */
    public static void release(Level level, BlockPos controller, Direction facing) {
        for (Pipe spot : PIPES) {
            BlockPos pos = worldPos(controller, facing, spot);
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof PipeBlockEntity<?, ?> pipe &&
                    pipe.getPersistentData().getBooleanOr(ChemicalPlantPipes.LOCK_TAG, false)) {
                pipe.getPersistentData().remove(ChemicalPlantPipes.LOCK_TAG);
                pipe.setChanged();
            }
        }
    }

    /**
     * Marks every right pipe that stands where the file has one, then sets their connections; true if anything changed. Only
     * while every pipe of the file is there (or the facility is formed): a structure that was taken down, or a few pipes
     * built by hand, are left alone, and the pipes lose their mark.
     */
    public static boolean repair(Level level, BlockPos controller, Direction facing, boolean formed) {
        boolean changed = false;
        // mark them all first, so no neighbour update caused by the first pipe's change trims the next one
        List<PipeBlockEntity<?, ?>> found = new ArrayList<>();
        List<Pipe> spots = new ArrayList<>();
        for (Pipe spot : PIPES) {
            BlockPos pos = worldPos(controller, facing, spot);
            if (!level.isLoaded(pos)) return false; // part of the structure is not loaded: nothing to judge
            if (!level.getBlockState(pos).is(block(spot.block()))) continue;
            if (!(level.getBlockEntity(pos) instanceof PipeBlockEntity<?, ?> pipe)) continue;
            found.add(pipe);
            spots.add(spot);
        }
        if (!formed && found.size() < PIPES.size()) {
            release(level, controller, facing);
            return false;
        }
        for (PipeBlockEntity<?, ?> pipe : found) {
            if (!pipe.getPersistentData().getBooleanOr(ChemicalPlantPipes.LOCK_TAG, false)) {
                pipe.getPersistentData().putBoolean(ChemicalPlantPipes.LOCK_TAG, true);
                pipe.setChanged();
            }
        }
        for (int i = 0; i < found.size(); i++) {
            PipeBlockEntity<?, ?> pipe = found.get(i);
            int want = ChemicalPlantPipes.rotate(spots.get(i).mask(), facing);
            for (Direction side : Direction.values()) {
                boolean open = (want & (1 << side.ordinal())) != 0;
                if (pipe.isConnected(side) != open) {
                    pipe.setConnection(side, open, false);
                    changed = true;
                }
            }
        }
        return changed;
    }
}
