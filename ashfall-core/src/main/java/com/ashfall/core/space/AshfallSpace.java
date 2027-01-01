package com.ashfall.core.space;

import com.ashfall.core.AshfallCore;

import com.gregtechceu.gtceu.api.data.worldgen.SimpleWorldGenLayer;


import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.registries.DeferredHolder;

import com.gregtechceu.gtceu.api.data.worldgen.IWorldGenLayer;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.mojang.serialization.MapCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import java.util.Set;

/**
 * Space: the world generation of the Asteroid Field and the Ceres belt (data/ashfall: dimensions ashfall:asteroid_field and
 * ashfall:ceres, the biomes of the same names that carry the features, the planets ashfall:ceres and ashfall:asteroid_field for
 * Ad Astra). Both dimensions are voids with asteroid clusters ({@link AsteroidFieldFeature}, two belts with their own
 * layout and stone mix); GT's ore veins grow into the rock, the prospector and the Fluid Drilling Rig find GT's fluid
 * deposits there. Spec: docs/asteroid-fission.md.
 */
@SuppressWarnings("removal") // Identifier.fromNamespaceAndPath(ns, path) is the only constructor on 1.20.1
public final class AshfallSpace {

    public static final DeferredRegister<MapCodec<? extends Feature>> FEATURES = DeferredRegister.create(Registries.FEATURE_TYPE,
            AshfallCore.MOD_ID);

    public static final DeferredRegister<MapCodec<? extends BiomeSource>> BIOME_SOURCES = DeferredRegister.create(
            Registries.BIOME_SOURCE, AshfallCore.MOD_ID);
    public static final DeferredHolder<MapCodec<? extends BiomeSource>, MapCodec<CertusRegionsBiomeSource>> CERTUS_REGIONS = BIOME_SOURCES.register(
            "certus_regions", () -> CertusRegionsBiomeSource.CODEC);

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AshfallCore.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AshfallCore.MOD_ID);

    /** Oil Regolith: the oil of the game, in pockets of the asteroids' rock (docs/oil.md). */
    public static final DeferredBlock<Block> OIL_REGOLITH = BLOCKS.registerBlock("oil_regolith",
            base -> new OilRegolithBlock(base
                    .mapColor(MapColor.COLOR_BROWN)
                    .strength(0.6f)
                    .sound(BlockSoundSets.SAND)));
    public static final DeferredItem<BlockItem> OIL_REGOLITH_ITEM = ITEMS.registerSimpleBlockItem(OIL_REGOLITH);

    /** Impact Slag: regolith fused by a meteorite strike; the rim and fallout of the Moon's and Mars's craters. */
    public static final DeferredBlock<Block> IMPACT_SLAG = BLOCKS.registerBlock("impact_slag",
            base -> new Block(base
                    .mapColor(MapColor.COLOR_GRAY)
                    .instrument(NoteBlockInstrument.BASEDRUM)
                    .requiresCorrectToolForDrops()
                    .strength(2.0f, 6.0f)
                    .sound(BlockSoundSets.BASALT)));
    public static final DeferredItem<BlockItem> IMPACT_SLAG_ITEM = ITEMS.registerSimpleBlockItem(IMPACT_SLAG);

    /**
     * The clouds of the gas giants (amber and rust: Zephyr; pale and ochre: Kronos) and the plasma of the Sun (Helios):
     * the blocks of data/ashfall/worldgen/noise_settings. Translucent, soft, no drops.
     */
    public static final DeferredBlock<Block> AMBER_CLOUD = BLOCKS.registerBlock("amber_cloud",
            base -> new GasCloudBlock(base
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(0.3f)
                    .sound(BlockSoundSets.WOOL)
                    .noOcclusion()
                    .isViewBlocking((state, level, pos, near) -> false)
                    .isSuffocating((state, level, pos) -> false), false));
    public static final DeferredItem<BlockItem> AMBER_CLOUD_ITEM = ITEMS.registerSimpleBlockItem(AMBER_CLOUD);
    public static final DeferredBlock<Block> RUST_CLOUD = BLOCKS.registerBlock("rust_cloud",
            base -> new GasCloudBlock(base
                    .mapColor(MapColor.TERRACOTTA_ORANGE)
                    .strength(0.3f)
                    .sound(BlockSoundSets.WOOL)
                    .noOcclusion()
                    .isViewBlocking((state, level, pos, near) -> false)
                    .isSuffocating((state, level, pos) -> false), false));
    public static final DeferredItem<BlockItem> RUST_CLOUD_ITEM = ITEMS.registerSimpleBlockItem(RUST_CLOUD);
    public static final DeferredBlock<Block> PALE_CLOUD = BLOCKS.registerBlock("pale_cloud",
            base -> new GasCloudBlock(base
                    .mapColor(MapColor.TERRACOTTA_WHITE)
                    .strength(0.3f)
                    .sound(BlockSoundSets.WOOL)
                    .noOcclusion()
                    .isViewBlocking((state, level, pos, near) -> false)
                    .isSuffocating((state, level, pos) -> false), false));
    public static final DeferredItem<BlockItem> PALE_CLOUD_ITEM = ITEMS.registerSimpleBlockItem(PALE_CLOUD);
    public static final DeferredBlock<Block> OCHRE_CLOUD = BLOCKS.registerBlock("ochre_cloud",
            base -> new GasCloudBlock(base
                    .mapColor(MapColor.TERRACOTTA_YELLOW)
                    .strength(0.3f)
                    .sound(BlockSoundSets.WOOL)
                    .noOcclusion()
                    .isViewBlocking((state, level, pos, near) -> false)
                    .isSuffocating((state, level, pos) -> false), false));
    public static final DeferredItem<BlockItem> OCHRE_CLOUD_ITEM = ITEMS.registerSimpleBlockItem(OCHRE_CLOUD);
    public static final DeferredBlock<Block> PLASMA_CLOUD = BLOCKS.registerBlock("plasma_cloud",
            base -> new GasCloudBlock(base
                    .mapColor(MapColor.COLOR_YELLOW)
                    .strength(0.3f)
                    .sound(BlockSoundSets.WOOL)
                    .noOcclusion()
                    .lightLevel(state -> 15)
                    .isViewBlocking((state, level, pos, near) -> false)
                    .isSuffocating((state, level, pos) -> false), true));
    public static final DeferredItem<BlockItem> PLASMA_CLOUD_ITEM = ITEMS.registerSimpleBlockItem(PLASMA_CLOUD);
    public static final DeferredBlock<Block> CORE_PLASMA = BLOCKS.registerBlock("core_plasma",
            base -> new GasCloudBlock(base
                    .mapColor(MapColor.COLOR_ORANGE)
                    .strength(0.3f)
                    .sound(BlockSoundSets.WOOL)
                    .noOcclusion()
                    .lightLevel(state -> 15)
                    .isViewBlocking((state, level, pos, near) -> false)
                    .isSuffocating((state, level, pos) -> false), true));
    public static final DeferredItem<BlockItem> CORE_PLASMA_ITEM = ITEMS.registerSimpleBlockItem(CORE_PLASMA);

    /** The asteroids, of either belt; data/ashfall/worldgen/feature/asteroid_field.json and ceres_field.json. */
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<AsteroidFieldFeature>> ASTEROIDS = FEATURES
            .register("asteroids", () -> AsteroidFieldFeature.CODEC);

    /** The certus crystal formations of the Moon and the asteroids; data/ashfall/worldgen/feature/certus_crystal*.json. */
    public static final DeferredHolder<MapCodec<? extends Feature>, MapCodec<CertusCrystalFeature>> CERTUS_CRYSTALS = FEATURES
            .register("certus_crystals", () -> CertusCrystalFeature.CODEC);

    /** The dimension of the Asteroid Field (data/ashfall/dimension). */
    public static final ResourceKey<Level> ASTEROID_FIELD_DIMENSION = dimension(AshfallCore.id("asteroid_field"));
    /** The dimension of the Ceres belt (data/ashfall/dimension): a second void asteroid field below the first. */
    public static final ResourceKey<Level> CERES_DIMENSION = dimension(AshfallCore.id("ceres"));
    /** The Moon of Ashfall Space: Artemite generates nowhere else. Mars and Venus follow when that mod has them. */
    public static final ResourceKey<Level> MOON_DIMENSION = dimension(Identifier.parse("ashfall_space:moon"));
    /**
     * The rock of the asteroids: the four volcanic stones of the Ceres belt and the four exotic stones of the upper
     * field, which {@link AsteroidFieldFeature} builds them of (data/ashfall/tags/block/asteroid_rock.json).
     */
    public static final TagKey<Block> ASTEROID_ROCK = BlockTags.create(AshfallCore.id("asteroid_rock"));
    /** The Moon's rock and regolith (data/ashfall/tags/block/moon_rock.json). */
    public static final TagKey<Block> MOON_ROCK = BlockTags.create(AshfallCore.id("moon_rock"));

    public static final DeferredRegister<IWorldGenLayer> LAYERS = DeferredRegister
            .create(GTRegistries.Keys.WORLD_GEN_LAYER, AshfallCore.MOD_ID);
    /** The layer GT's ore veins grow into in both belts. */
    public static final DeferredHolder<IWorldGenLayer, IWorldGenLayer> ASTEROID_LAYER = layer("asteroid", ASTEROID_ROCK,
            ASTEROID_FIELD_DIMENSION, CERES_DIMENSION);
    /** The layer GT's Moon veins grow into. */
    public static final DeferredHolder<IWorldGenLayer, IWorldGenLayer> MOON_LAYER = layer("moon", MOON_ROCK, MOON_DIMENSION);

    private AshfallSpace() {}

    private static ResourceKey<Level> dimension(Identifier id) {
        return ResourceKey.create(Registries.DIMENSION, id);
    }

    @SafeVarargs
    private static DeferredHolder<IWorldGenLayer, IWorldGenLayer> layer(String name, TagKey<Block> rock,
            ResourceKey<Level>... dimensions) {
        return LAYERS.register(name, id -> new SimpleWorldGenLayer(id, () -> new TagMatchTest(rock), Set.of(dimensions)));
    }

    private static void fillCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != CreativeModeTabs.NATURAL_BLOCKS) return;
        event.accept(OIL_REGOLITH_ITEM.get());
        event.accept(IMPACT_SLAG_ITEM.get());
        event.accept(AMBER_CLOUD_ITEM.get());
        event.accept(RUST_CLOUD_ITEM.get());
        event.accept(PALE_CLOUD_ITEM.get());
        event.accept(OCHRE_CLOUD_ITEM.get());
        event.accept(PLASMA_CLOUD_ITEM.get());
        event.accept(CORE_PLASMA_ITEM.get());
    }

    public static void register(IEventBus modEventBus) {
        LAYERS.register(modEventBus);
        FEATURES.register(modEventBus);
        BIOME_SOURCES.register(modEventBus);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        modEventBus.addListener(AshfallSpace::fillCreativeTabs);
    }
}
