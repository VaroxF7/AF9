package com.dtteam.dynamictreesplus.data;

import com.dtteam.dynamictrees.api.registry.Registry;
import com.dtteam.dynamictrees.data.provider.DTModelProvider;
import com.dtteam.dynamictreesplus.DynamicTreesPlus;
import com.dtteam.dynamictreesplus.block.CactusFruitBlock;
import net.minecraft.core.Holder;
import net.minecraft.data.PackOutput;
import net.minecraft.world.level.block.Block;

import java.util.List;
import java.util.stream.Stream;

public class DTPModelProvider extends DTModelProvider {

    public DTPModelProvider(PackOutput output, List<Registry<?>> registries) {
        super(output, DynamicTreesPlus.MOD_ID, registries);
    }

    /** The block state file of the saguaro fruit is written by hand. */
    @Override
    protected Stream<? extends Holder<Block>> getKnownBlocks() {
        return super.getKnownBlocks().filter(block -> !(block.value() instanceof CactusFruitBlock));
    }

}
