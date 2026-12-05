package com.af9.core.datacenter;

import com.gregtechceu.gtceu.api.machine.MetaMachine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The upper half of the Tall Server Rack: no machine of its own, it hands every click to the rack below (the bays reach
 * across both blocks) and takes the rack with it when it is broken. Placed and removed by the rack
 * ({@link ServerRackMachine#onMachinePlaced}).
 */
public class RackTopBlock extends Block {

    public RackTopBlock(Properties properties) {
        super(properties);
    }

    private static BlockPos below(BlockPos pos) {
        return pos.below();
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        BlockPos base = below(pos);
        BlockState rack = level.getBlockState(base);
        if (!(MetaMachine.getMachine(level, base) instanceof ServerRackMachine)) return InteractionResult.PASS;
        // the same click, on the rack's own block (its slot maths takes the hit's world position)
        return rack.use(level, player, hand, new BlockHitResult(hit.getLocation(), hit.getDirection(), base, hit.isInside()));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        super.onRemove(state, level, pos, newState, moving);
        if (!level.isClientSide && !state.is(newState.getBlock()) &&
                MetaMachine.getMachine(level, below(pos)) instanceof ServerRackMachine) {
            level.destroyBlock(below(pos), true);
        }
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos base = below(pos);
        BlockState rack = level.getBlockState(base);
        return rack.getBlock().getCloneItemStack(level, base, rack);
    }
}
