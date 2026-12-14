package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Core;

import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Rocket logistics for Ad Astra: the Fuel Loader (a port of the one in the Ad Astra: Giselle Addon, MIT, see
 * {@code licenses/ad-astra-giselle-addon.txt}) and what is built on it. Everything in this package extends Ad Astra's
 * classes, so it is registered (and loaded) only where Ad Astra is, like {@code compat.powah.OrbMk2}.
 */
public final class AdAstraLogistics {

    public static final String FUEL_LOADER_ID = "fuel_loader";

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, AF9Core.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, AF9Core.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, AF9Core.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, AF9Core.MOD_ID);

    public static final RegistryObject<Block> FUEL_LOADER = BLOCKS.register(FUEL_LOADER_ID, () -> new FuelLoaderBlock(
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> FUEL_LOADER_ITEM = ITEMS.register(FUEL_LOADER_ID,
            () -> new BlockItem(FUEL_LOADER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<FuelLoaderBlockEntity>> FUEL_LOADER_TILE = TILES.register(FUEL_LOADER_ID,
            () -> BlockEntityType.Builder.of(FuelLoaderBlockEntity::new, FUEL_LOADER.get()).build(null));
    public static final RegistryObject<MenuType<FuelLoaderMenu>> FUEL_LOADER_MENU = MENUS.register(FUEL_LOADER_ID,
            () -> IForgeMenuType.create(FuelLoaderMenu::client));

    private AdAstraLogistics() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TILES.register(modBus);
        MENUS.register(modBus);
    }
}
