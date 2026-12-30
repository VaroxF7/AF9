package com.ashfall.terrain.block;

import java.util.function.Supplier;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.KelpBlock;

/** Growing head of an own kelp species: grows and behaves like vanilla kelp but with its own body block. */
public class VariantKelpBlock extends KelpBlock {

    private final Supplier<? extends Block> body;

    public VariantKelpBlock(Properties properties, Supplier<? extends Block> body) {
        super(properties);
        this.body = body;
    }

    @Override
    protected Block getBodyBlock() {
        return body.get();
    }
}
