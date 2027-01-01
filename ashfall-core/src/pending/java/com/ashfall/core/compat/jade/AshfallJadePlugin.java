package com.ashfall.core.compat.jade;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;

import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * Jade: what the Ashfall machines are doing, at the top of the tooltip (see {@link AshfallMachineProvider}).
 */
@WailaPlugin
public class AshfallJadePlugin implements IWailaPlugin {

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(AshfallMachineProvider.INSTANCE, MetaMachineBlockEntity.class);
        if (ModList.get().isLoaded("ae2")) {
            registration.registerBlockDataProvider(AshfallControllerProvider.INSTANCE, appeng.blockentity.networking.ControllerBlockEntity.class);
        }
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(AshfallMachineProvider.INSTANCE, Block.class);
        if (ModList.get().isLoaded("ae2")) registration.registerBlockComponent(AshfallControllerProvider.INSTANCE, Block.class);
    }
}
