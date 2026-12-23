package me.cortex.voxy.forge;

import me.cortex.voxy.client.config.VoxyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Noviux leaf culling (real chunks only, the LODs have their own): a leaf face whose neighbour in that direction is a leaf
 * block with another leaf or an opaque block right behind it lies at least two blocks inside the canopy and cannot be seen
 * through the transparent texels of the outer two layers, so it is not meshed. This is the pack's only leaf culling, a
 * separate leaf culling mod is not needed next to it.
 */
public final class LeafCulling {
    private LeafCulling() {
    }

    /** For chunk meshes: another leaf or an opaque block behind the neighbouring leaf. */
    public static boolean hiddenInChunk(BlockState self, BlockGetter view, BlockPos pos, Direction facing) {
        if (!facesLeaf(self, view, pos, facing)) return false;
        var far = view.getBlockState(pos.relative(facing, 2));
        return far.getBlock() instanceof LeavesBlock || far.canOcclude();
    }

    /** For everything the game's own renderer draws: only leaves behind leaves. */
    public static boolean hiddenBehindLeaves(BlockState self, BlockGetter view, BlockPos pos, Direction facing) {
        return facesLeaf(self, view, pos, facing) && view.getBlockState(pos.relative(facing, 2)).getBlock() instanceof LeavesBlock;
    }

    private static boolean facesLeaf(BlockState self, BlockGetter view, BlockPos pos, Direction facing) {
        return self.getBlock() instanceof LeavesBlock && VoxyConfig.CONFIG.cullLeaves
                && view.getBlockState(pos.relative(facing)).getBlock() instanceof LeavesBlock;
    }
}
