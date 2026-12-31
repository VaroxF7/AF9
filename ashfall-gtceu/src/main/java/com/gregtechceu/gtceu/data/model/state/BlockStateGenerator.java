package com.gregtechceu.gtceu.data.model.state;

import net.minecraft.world.level.block.Block;

import com.google.gson.JsonElement;

import java.util.function.Supplier;

/** Produces the blockstate JSON of one block. */
public interface BlockStateGenerator extends Supplier<JsonElement> {

    Block getBlock();
}
