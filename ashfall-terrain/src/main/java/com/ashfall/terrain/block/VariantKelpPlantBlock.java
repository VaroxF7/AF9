package com.ashfall.terrain.block;

import java.util.function.Supplier;

import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.KelpPlantBlock;

/** Body (stem) of an own kelp species, paired with a {@link VariantKelpBlock} head. */
public class VariantKelpPlantBlock extends KelpPlantBlock {

    private final Supplier<? extends GrowingPlantHeadBlock> head;

    public VariantKelpPlantBlock(Properties properties, Supplier<? extends GrowingPlantHeadBlock> head) {
        super(properties);
        this.head = head;
    }

    @Override
    protected GrowingPlantHeadBlock getHeadBlock() {
        return head.get();
    }
}
