package com.ashfall.terrain.registry;

import java.util.function.Supplier;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Properties of blocks and items that already carry the id of the thing {@link Register} is making. */
public final class Props {

    private Props() {}

    private static final ThreadLocal<Identifier> MAKING = new ThreadLocal<>();

    static <T> T making(Identifier id, Supplier<? extends T> make) {
        Identifier outer = MAKING.get();
        MAKING.set(id);
        try {
            return make.get();
        } finally {
            if (outer == null) MAKING.remove();
            else MAKING.set(outer);
        }
    }

    private static Identifier id() {
        Identifier id = MAKING.get();
        if (id == null) throw new IllegalStateException("properties of a block or item outside its registration");
        return id;
    }

    /** {@code BlockBehaviour.Properties.of()} for the block being registered. */
    public static BlockBehaviour.Properties of() {
        return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, id()));
    }

    /**
     * The properties of another block for the block being registered. As in 1.20.1 the copy takes neither the other block's loot table nor its name with
     * it: both follow the new id.
     */
    public static BlockBehaviour.Properties copy(Block other) {
        return BlockBehaviour.Properties.ofLegacyCopy(other).setId(ResourceKey.create(Registries.BLOCK, id()));
    }

    /** {@code new Item.Properties()} for the item being registered. */
    public static Item.Properties item() {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id()));
    }

    /** {@link #item()} for the item of a block: named like the block. */
    public static Item.Properties blockItem() {
        return item().useBlockDescriptionPrefix();
    }
}
