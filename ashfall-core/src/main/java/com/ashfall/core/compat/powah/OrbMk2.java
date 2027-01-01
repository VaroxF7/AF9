package com.ashfall.core.compat.powah;

import com.ashfall.core.AshfallCore;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The Energizing Orb Mk2: Powah's orb with a screen, for recipes with counts and molds. Registered only with Powah loaded
 * (the classes extend Powah's).
 */
public final class OrbMk2 {

    public static final String ID = "energizing_orb_mk2";

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AshfallCore.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AshfallCore.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister
            .create(Registries.BLOCK_ENTITY_TYPE, AshfallCore.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, AshfallCore.MOD_ID);

    public static final DeferredBlock<OrbMk2Block> BLOCK = BLOCKS.registerBlock(ID, OrbMk2Block::new);
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OrbMk2BlockEntity>> BLOCK_ENTITY = BLOCK_ENTITIES
            .register(ID, () -> new BlockEntityType<>(OrbMk2BlockEntity::new, BLOCK.get()));
    public static final DeferredHolder<MenuType<?>, MenuType<OrbMk2Menu>> MENU = MENUS.register(ID,
            () -> IMenuTypeExtension.create(OrbMk2Menu::client));

    private OrbMk2() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        modBus.addListener((RegisterCapabilitiesEvent event) -> event.registerBlockEntity(Capabilities.Item.BLOCK,
                BLOCK_ENTITY.get(), (orb, side) -> orb.getInventory()));
    }
}
