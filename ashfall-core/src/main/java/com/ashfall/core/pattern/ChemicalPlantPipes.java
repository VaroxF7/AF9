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
 * The real GT pipes of the Chemical Plant (ashfall-core/src/main/java/com/ashfall/core/startup/machines/ChemicalPlant.java): the pattern asks for exactly
 * this pipe block with exactly this {@code connections} mask at each spot, as in Janne's structure file, and a controller
 * that is not formed yet sets the masks itself ({@link #repair}), so an auto-built plant (which places plain pipes)
 * ends up connected the way the file has it.
 * <p>
 * The masks are the file's: bit {@code 1 << Direction.ordinal()}, written for a controller facing SOUTH (the file as it
 * stands in the world, x east, z south, the controller in the last aisle); {@link #rotate} turns them for the other
 * three facings. The positions are the file's coordinates; the controller stands at {@link #CX}, {@link #CY}, {@link #CZ}.
 */
public final class ChemicalPlantPipes {

    /** The controller's spot in the file's coordinates. */
    public static final int CX = 3, CY = 1, CZ = 3;

    public record Pipe(int x, int y, int z, String block, int mask) {}

    /** Every pipe of the file. */
    public static final List<Pipe> PIPES = List.of(
            new Pipe(1, 2, 0, "gtceu:bronze_huge_fluid_pipe", 3),
            new Pipe(1, 3, 0, "gtceu:bronze_huge_fluid_pipe", 3),
            new Pipe(1, 4, 0, "gtceu:bronze_huge_fluid_pipe", 33),
            new Pipe(2, 4, 0, "gtceu:bronze_huge_fluid_pipe", 50),
            new Pipe(3, 4, 0, "gtceu:bronze_huge_fluid_pipe", 48),
            new Pipe(4, 4, 0, "gtceu:bronze_huge_fluid_pipe", 24),
            new Pipe(2, 5, 0, "gtceu:stainless_steel_quadruple_fluid_pipe", 9),
            new Pipe(2, 2, 1, "gtceu:niobium_titanium_huge_fluid_pipe", 9),
            new Pipe(4, 4, 1, "gtceu:bronze_huge_fluid_pipe", 12),
            new Pipe(2, 5, 1, "gtceu:stainless_steel_quadruple_fluid_pipe", 12),
            new Pipe(2, 2, 2, "gtceu:stainless_steel_quadruple_fluid_pipe", 7),
            new Pipe(4, 2, 2, "gtceu:bronze_huge_fluid_pipe", 3),
            new Pipe(2, 3, 2, "gtceu:stainless_steel_quadruple_fluid_pipe", 3),
            new Pipe(4, 3, 2, "gtceu:bronze_huge_fluid_pipe", 3),
            new Pipe(2, 4, 2, "gtceu:stainless_steel_quadruple_fluid_pipe", 3),
            new Pipe(4, 4, 2, "gtceu:bronze_huge_fluid_pipe", 5),
            new Pipe(2, 5, 2, "gtceu:stainless_steel_quadruple_fluid_pipe", 5)
    );

    private ChemicalPlantPipes() {}

    /** The mask turned from the file's frame (controller facing SOUTH) to a controller facing {@code facing}. */
    public static int rotate(int mask, Direction facing) {
        int turns = facing.get2DDataValue();
        if (turns == 0) return mask;
        int out = 0;
        for (Direction side : Direction.values()) {
            if ((mask & (1 << side.ordinal())) == 0) continue;
            Direction turned = side;
            if (side.getAxis().isHorizontal()) {
                for (int i = 0; i < turns; i++) turned = turned.getClockWise();
            }
            out |= 1 << turned.ordinal();
        }
        return out;
    }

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

    /**
     * The pipe's own data tag that marks a pipe of a plant: GT closes a connection whenever a neighbour changes and the
     * side has nothing to connect to (air, a casing), so the file's connections toward casings and air would not last;
     * a marked pipe keeps its connections as they are (com.ashfall.core.mixin.gtceu.PipeBlockMixin).
     */
    public static final String LOCK_TAG = "ashfall_plant_pipe";

    /** Marks every right pipe that stands where the file has one, then sets their connections; true if anything changed. */
    public static boolean repair(Level level, BlockPos controller, Direction facing) {
        boolean changed = false;
        // mark them all first, so no neighbour update caused by the first pipe's change trims the next one
        List<PipeBlockEntity<?, ?>> found = new ArrayList<>();
        List<Pipe> spots = new ArrayList<>();
        for (Pipe spot : PIPES) {
            BlockPos pos = worldPos(controller, facing, spot);
            if (!level.isLoaded(pos) || !level.getBlockState(pos).is(block(spot.block()))) continue;
            if (!(level.getBlockEntity(pos) instanceof PipeBlockEntity<?, ?> pipe)) continue;
            if (!pipe.getPersistentData().getBooleanOr(LOCK_TAG, false)) {
                pipe.getPersistentData().putBoolean(LOCK_TAG, true);
                pipe.setChanged();
            }
            found.add(pipe);
            spots.add(spot);
        }
        for (int i = 0; i < found.size(); i++) {
            PipeBlockEntity<?, ?> pipe = found.get(i);
            int want = rotate(spots.get(i).mask(), facing);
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
