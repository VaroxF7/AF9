package com.af9.core.compat.adastra.logistics;

import com.af9.core.AF9Core;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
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
    public static final String CARGO_LOADER_ID = "cargo_loader";
    public static final String CARGO_ROCKET_ID = "cargo_rocket";

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, AF9Core.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, AF9Core.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TILES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, AF9Core.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, AF9Core.MOD_ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, AF9Core.MOD_ID);

    public static final RegistryObject<Block> FUEL_LOADER = BLOCKS.register(FUEL_LOADER_ID, () -> new FuelLoaderBlock(
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> FUEL_LOADER_ITEM = ITEMS.register(FUEL_LOADER_ID,
            () -> new BlockItem(FUEL_LOADER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<FuelLoaderBlockEntity>> FUEL_LOADER_TILE = TILES.register(FUEL_LOADER_ID,
            () -> BlockEntityType.Builder.of(FuelLoaderBlockEntity::new, FUEL_LOADER.get()).build(null));
    public static final RegistryObject<MenuType<FuelLoaderMenu>> FUEL_LOADER_MENU = MENUS.register(FUEL_LOADER_ID,
            () -> IForgeMenuType.create(FuelLoaderMenu::client));

    public static final RegistryObject<Block> CARGO_LOADER = BLOCKS.register(CARGO_LOADER_ID, () -> new CargoLoaderBlock(
            BlockBehaviour.Properties.of().strength(3.0F, 6.0F).sound(SoundType.METAL).requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> CARGO_LOADER_ITEM = ITEMS.register(CARGO_LOADER_ID,
            () -> new BlockItem(CARGO_LOADER.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<CargoLoaderBlockEntity>> CARGO_LOADER_TILE = TILES.register(CARGO_LOADER_ID,
            () -> BlockEntityType.Builder.of(CargoLoaderBlockEntity::new, CARGO_LOADER.get()).build(null));
    public static final RegistryObject<MenuType<CargoLoaderMenu>> CARGO_LOADER_MENU = MENUS.register(CARGO_LOADER_ID,
            () -> IForgeMenuType.create(CargoLoaderMenu::client));

    public static final RegistryObject<MenuType<CargoRocketMenu>> CARGO_ROCKET_MENU = MENUS.register(CARGO_ROCKET_ID + "_hold",
            () -> IForgeMenuType.create(CargoRocketMenu::client));

    /** The Cargo Rocket is this many times as big as Ad Astra's tier 2 rocket (1.1 wide, 4.8 high): the model and the box. */
    public static final float SCALE = 4.0F;
    /** The box is as wide as the model's body (the tank stack is about 2.3 blocks across; the fins stick out of the box). */
    public static final float WIDTH = 2.4F;
    /** The rocket's box: Ad Astra's tier 2 rocket's, times {@link #SCALE}. */
    public static final RegistryObject<EntityType<CargoRocket>> CARGO_ROCKET = ENTITIES.register(CARGO_ROCKET_ID,
            () -> EntityType.Builder.<CargoRocket>of(CargoRocket::new, MobCategory.MISC).fireImmune().clientTrackingRange(10)
                    .sized(WIDTH, 4.8F * SCALE).build(CARGO_ROCKET_ID));
    public static final RegistryObject<Item> CARGO_ROCKET_ITEM = ITEMS.register(CARGO_ROCKET_ID,
            () -> new CargoRocketItem(new Item.Properties().stacksTo(1).fireResistant()));

    private AdAstraLogistics() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TILES.register(modBus);
        ENTITIES.register(modBus);
        MENUS.register(modBus);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(CargoFlights::onServerTick);
    }
}
