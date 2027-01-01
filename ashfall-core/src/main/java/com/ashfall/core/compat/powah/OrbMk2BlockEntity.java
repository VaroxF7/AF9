package com.ashfall.core.compat.powah;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import owmii.powah.block.energizing.EnergizingOrbBlockEntity;

/**
 * The Energizing Orb Mk2's block entity: Powah's orb (so its rods and wrench see an orb) that holds a stack in every input
 * slot, runs the recipes with counts and molds, stacks its products, takes items while products wait, and has a menu.
 * Hoppers, pipes and AE2 reach the slots through its inventory: the product comes out of slot 0, nothing goes in there.
 */
public class OrbMk2BlockEntity extends EnergizingOrbBlockEntity implements MenuProvider {

    /** 0 the product, 1 to 6 the inputs, 7 the mold. */
    static final int SIZE = 8;

    public OrbMk2BlockEntity(BlockPos pos, BlockState state) {
        super(OrbMk2.BLOCK_ENTITY.get(), pos, state);
    }

    @Override
    protected int getInternalInventorySize() {
        return SIZE;
    }

    @Override
    public boolean supportsCountedRecipes() {
        return true;
    }

    @Override
    public boolean allowOutputStacking() {
        return true;
    }

    @Override
    public int getSlotLimit(int index) {
        return 64;
    }

    /** The mold slot takes the items the recipes keep (molds) and nothing else, the output slot takes nothing. */
    @Override
    public boolean canInsert(int index, ItemStack stack) {
        if (index == OrbMk2Menu.PRODUCT) return false;
        return index != OrbMk2Menu.MOLD || OrbMolds.isMold(getLevel(), stack);
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new OrbMk2Menu(id, playerInventory, getInventory(), new OrbMk2Menu.OrbData(this), getBlockPos());
    }

    @Override
    public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(getBlockPos());
    }
}
