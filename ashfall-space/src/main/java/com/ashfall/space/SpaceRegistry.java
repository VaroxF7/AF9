package com.ashfall.space;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.mojang.serialization.Codec;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.ashfall.space.block.LaunchPadBlock;
import com.ashfall.space.entity.RocketEntity;
import com.ashfall.space.item.OxygenCanisterItem;
import com.ashfall.space.item.RocketItem;
import com.ashfall.space.item.SpaceSuit;
import com.ashfall.space.item.SpaceSuitItem;
import com.ashfall.space.menu.RocketMenu;
import com.ashfall.space.world.CraterFunction;

/** Everything the mod adds to the game's registries. */
public final class SpaceRegistry {
    private static final String ID = AshfallSpace.MOD_ID;
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    private static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(Registries.FLUID, ID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ID);
    private static final DeferredRegister<com.mojang.serialization.MapCodec<? extends DensityFunction>> DENSITY = DeferredRegister.create(BuiltInRegistries.DENSITY_FUNCTION_TYPE, ID);

    public static final TagKey<Fluid> ROCKET_FUELS = TagKey.create(Registries.FLUID, AshfallSpace.id("rocket_fuel"));
    public static final ResourceKey<DamageType> NO_AIR = ResourceKey.create(Registries.DAMAGE_TYPE, AshfallSpace.id("no_air"));
    public static final ResourceKey<DamageType> ROCKET_EXHAUST = ResourceKey.create(Registries.DAMAGE_TYPE, AshfallSpace.id("rocket_exhaust"));

    /** Ticks of breathing in a suit or canister. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> AIR = COMPONENTS.registerComponentType("air",
            builder -> builder.persistent(Codec.intRange(0, Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT));

    // ---- blocks ----

    private static BlockBehaviour.Properties stone(MapColor color, float strength) {
        return BlockBehaviour.Properties.of().mapColor(color).requiresCorrectToolForDrops().strength(strength, 6F).sound(BlockSoundSets.STONE);
    }

    private static BlockBehaviour.Properties hull() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(4F, 8F).sound(BlockSoundSets.METAL);
    }

    private static DeferredBlock<Block> block(String name, java.util.function.Supplier<BlockBehaviour.Properties> properties) {
        return block(name, Block::new, properties);
    }

    private static DeferredBlock<Block> block(String name, Function<BlockBehaviour.Properties, Block> factory, java.util.function.Supplier<BlockBehaviour.Properties> properties) {
        DeferredBlock<Block> block = BLOCKS.registerBlock(name, factory, properties);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    public static final DeferredBlock<Block> MOON_REGOLITH = block("moon_regolith", () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(0.6F).sound(BlockSoundSets.SAND));
    public static final DeferredBlock<Block> MARE_REGOLITH = block("mare_regolith", () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY).strength(0.6F).sound(BlockSoundSets.SAND));
    public static final DeferredBlock<Block> MOON_ROCK = block("moon_rock", () -> stone(MapColor.STONE, 1.5F));
    public static final DeferredBlock<Block> MOON_COBBLE = block("moon_cobble", () -> stone(MapColor.STONE, 2F));
    public static final DeferredBlock<Block> MOON_BRICKS = block("moon_bricks", () -> stone(MapColor.STONE, 1.5F));
    public static final DeferredBlock<Block> POLISHED_MOON_ROCK = block("polished_moon_rock", () -> stone(MapColor.STONE, 1.5F));
    public static final DeferredBlock<Block> DEEP_MOON_ROCK = block("deep_moon_rock", () -> stone(MapColor.DEEPSLATE, 3F).sound(BlockSoundSets.DEEPSLATE));
    public static final DeferredBlock<Block> DEEP_MOON_BRICKS = block("deep_moon_bricks", () -> stone(MapColor.DEEPSLATE, 3F).sound(BlockSoundSets.DEEPSLATE));
    public static final DeferredBlock<Block> HULL_PLATING = block("hull_plating", () -> hull().mapColor(MapColor.QUARTZ));
    public static final DeferredBlock<Block> DARK_HULL_PLATING = block("dark_hull_plating", SpaceRegistry::hull);
    public static final DeferredBlock<Block> HAZARD_PLATING = block("hazard_plating", () -> hull().mapColor(MapColor.COLOR_ORANGE));
    public static final DeferredBlock<Block> HULL_GRATE = block("hull_grate", SpaceRegistry::hull);
    public static final DeferredBlock<Block> HULL_LAMP = block("hull_lamp", () -> hull().lightLevel(state -> 15));
    public static final DeferredBlock<Block> LAUNCH_PAD = block("launch_pad", LaunchPadBlock::new, () -> hull().noOcclusion());

    // ---- rocket fuel ----

    public static final DeferredHolder<Fluid, BaseFlowingFluid> ROCKET_FUEL = FLUIDS.register("rocket_fuel", () -> new BaseFlowingFluid(
            Fluid.Properties.of().bucketItem(ResourceKey.create(Registries.ITEM, AshfallSpace.id("rocket_fuel_bucket"))).soundEvent(SoundEvents.BUCKET_FILL).explosionResistance(100F).drag(0.6F)
                    .fogType(net.minecraft.world.level.material.FogType.WATER).fallDistanceMultiplier(0F).canDrown(true).canExtinguish(false).canHydrate(false),
            SpaceRegistry::fuelBlock));
    public static final DeferredBlock<LiquidBlock> ROCKET_FUEL_BLOCK = BLOCKS.registerBlock("rocket_fuel", p -> new LiquidBlock(ROCKET_FUEL.get(), p),
            () -> BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.WATER).mapColor(MapColor.COLOR_ORANGE));
    public static final DeferredItem<BucketItem> ROCKET_FUEL_BUCKET = ITEMS.registerItem("rocket_fuel_bucket", p -> new BucketItem(ROCKET_FUEL.get(), p), p -> p.craftRemainder(Items.BUCKET).stacksTo(1));

    private static LiquidBlock fuelBlock() {
        return ROCKET_FUEL_BLOCK.get();
    }

    // ---- items ----

    public static final DeferredItem<Item> HULL_PLATE = ITEMS.registerSimpleItem("hull_plate");
    public static final DeferredItem<Item> ROCKET_NOSE_CONE = ITEMS.registerSimpleItem("rocket_nose_cone");
    public static final DeferredItem<Item> ROCKET_HULL_SECTION = ITEMS.registerSimpleItem("rocket_hull_section");
    public static final DeferredItem<Item> ROCKET_FIN = ITEMS.registerSimpleItem("rocket_fin");
    public static final DeferredItem<Item> ROCKET_ENGINE = ITEMS.registerSimpleItem("rocket_engine");
    public static final DeferredItem<Item> FUEL_TANK = ITEMS.registerSimpleItem("fuel_tank");
    public static final DeferredItem<Item> OXYGEN_CANISTER = ITEMS.registerItem("oxygen_canister", OxygenCanisterItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<Item> ROCKET_T1 = ITEMS.registerItem("rocket_t1", RocketItem::new, p -> p.stacksTo(1));

    private static final ArmorMaterial SUIT = new ArmorMaterial(20, new EnumMap<>(Map.of(ArmorType.BOOTS, 1, ArmorType.LEGGINGS, 3, ArmorType.CHESTPLATE, 4, ArmorType.HELMET, 2, ArmorType.BODY, 4)), 8,
            SoundEvents.ARMOR_EQUIP_LEATHER, 0F, 0F, TagKey.create(Registries.ITEM, AshfallSpace.id("repairs_space_suit")), ResourceKey.create(EquipmentAssets.ROOT_ID, AshfallSpace.id("space_suit")));
    public static final DeferredItem<Item> SPACE_HELMET = ITEMS.registerSimpleItem("space_helmet", p -> p.humanoidArmor(SUIT, ArmorType.HELMET));
    public static final DeferredItem<Item> SPACE_SUIT = ITEMS.registerItem("space_suit", SpaceSuitItem::new, p -> p.humanoidArmor(SUIT, ArmorType.CHESTPLATE));
    public static final DeferredItem<Item> SPACE_LEGGINGS = ITEMS.registerSimpleItem("space_leggings", p -> p.humanoidArmor(SUIT, ArmorType.LEGGINGS));
    public static final DeferredItem<Item> SPACE_BOOTS = ITEMS.registerSimpleItem("space_boots", p -> p.humanoidArmor(SUIT, ArmorType.BOOTS));

    // ---- the rest ----

    public static final DeferredHolder<EntityType<?>, EntityType<RocketEntity>> ROCKET = ENTITIES.register("rocket_t1", () -> EntityType.Builder.<RocketEntity>of(RocketEntity::new, MobCategory.MISC)
            .sized(2.2F, 8F).passengerAttachments(new Vec3(0, 3.3, 0)).clientTrackingRange(24).updateInterval(1).fireImmune().build(ResourceKey.create(Registries.ENTITY_TYPE, AshfallSpace.id("rocket_t1"))));
    public static final DeferredHolder<MenuType<?>, MenuType<RocketMenu>> ROCKET_MENU = MENUS.register("rocket", () -> IMenuTypeExtension.create(RocketMenu::new));

    public static final DeferredHolder<SoundEvent, SoundEvent> COUNTDOWN_BEEP = sound("countdown_beep");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_IGNITION = sound("rocket_ignition");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_ENGINE_LOOP = sound("rocket_engine");
    public static final DeferredHolder<SoundEvent, SoundEvent> ROCKET_TOUCHDOWN = sound("rocket_touchdown");

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(AshfallSpace.id(name)));
    }

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("main", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.ashfall_space"))
            .icon(() -> new ItemStack(ROCKET_T1.get())).displayItems((parameters, output) -> {
                ItemStack suit = new ItemStack(SPACE_SUIT.get());
                suit.set(AIR, SpaceSuit.CAPACITY);
                ItemStack canister = new ItemStack(OXYGEN_CANISTER.get());
                canister.set(AIR, OxygenCanisterItem.CAPACITY);
                for (var item : List.of(ROCKET_T1, ROCKET_FUEL_BUCKET)) {
                    output.accept(item.get());
                }
                output.accept(LAUNCH_PAD.get());
                output.accept(SPACE_HELMET.get());
                output.accept(suit);
                output.accept(SPACE_LEGGINGS.get());
                output.accept(SPACE_BOOTS.get());
                output.accept(canister);
                for (var item : List.of(HULL_PLATE, ROCKET_NOSE_CONE, ROCKET_HULL_SECTION, ROCKET_FIN, ROCKET_ENGINE, FUEL_TANK)) {
                    output.accept(item.get());
                }
                for (var block : List.of(MOON_REGOLITH, MARE_REGOLITH, MOON_ROCK, MOON_COBBLE, MOON_BRICKS, POLISHED_MOON_ROCK, DEEP_MOON_ROCK, DEEP_MOON_BRICKS, HULL_PLATING, DARK_HULL_PLATING,
                        HAZARD_PLATING, HULL_GRATE, HULL_LAMP)) {
                    output.accept(block.get());
                }
            }).build());

    static {
        DENSITY.register("craters", () -> CraterFunction.CODEC);
    }

    private SpaceRegistry() {}

    static void register(IEventBus bus) {
        for (DeferredRegister<?> register : List.of(BLOCKS, ITEMS, ENTITIES, MENUS, FLUIDS, SOUNDS, TABS, COMPONENTS, DENSITY)) {
            register.register(bus);
        }
        bus.addListener((RegisterCapabilitiesEvent event) -> event.registerEntity(Capabilities.Fluid.ENTITY, ROCKET.get(), (rocket, side) -> rocket.tank()));
    }
}
