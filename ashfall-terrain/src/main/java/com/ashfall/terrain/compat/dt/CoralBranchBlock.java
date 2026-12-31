package com.ashfall.terrain.compat.dt;

import com.ferreusveritas.dynamictrees.block.branch.BasicBranchBlock;
import com.ferreusveritas.dynamictrees.util.Connections;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import com.ashfall.terrain.block.CoralHolder;
import com.ashfall.terrain.block.CoralPolypsBlock;

/** A coral branch: a Dynamic Trees branch that reaches out to the polyps sitting on it, and leaves water behind. */
final class CoralBranchBlock extends BasicBranchBlock implements CoralHolder {

    CoralBranchBlock(ResourceLocation name, Properties properties) {
        super(name, properties);
        setFireSpreadSpeed(0).setFlammability(0);
    }

    private static boolean polyps(BlockState beside, Direction side) {
        return beside.getBlock() instanceof CoralPolypsBlock && beside.getValue(CoralPolypsBlock.FACING) == side;
    }

    @Override
    public Connections getConnectionData(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        Connections connections = super.getConnectionData(level, pos, state);
        int radius = getRadius(state);
        for (Direction side : Direction.values()) {
            if (polyps(level.getBlockState(pos.relative(side)), side)) connections.setRadius(side, twig(radius));
        }
        return connections;
    }

    @Override
    protected int getSideConnectionRadius(BlockGetter level, BlockPos pos, int radius, Direction side) {
        return polyps(level.getBlockState(pos.relative(side)), side) ? twig(radius) : super.getSideConnectionRadius(level, pos, radius, side);
    }

    /** a tuft sits on a stub a little thinner than the arm it grows from */
    private static int twig(int radius) {
        return Math.max(1, Math.min(2, radius - 1));
    }

    /** Sea water stays sea water when a coral is cut or breaks off. */
    @Override
    public void setBlockStateIgnored(Level level, BlockPos pos, BlockState state, int flags) {
        boolean sea = state.isAir() && level.getFluidState(pos.above()).is(Fluids.WATER);
        super.setBlockStateIgnored(level, pos, sea ? Blocks.WATER.defaultBlockState() : state, flags);
    }
}
