package snownee.snow;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

/** Compile-time stand-in for Snow Real Magic's class (not shipped). */
public final class Hooks {

    public static boolean convert(LevelAccessor level, BlockPos pos, BlockState state, int layers, int flags, boolean canConvert) {
        throw new AssertionError();
    }
}
