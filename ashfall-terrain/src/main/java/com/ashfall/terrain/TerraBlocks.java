package com.ashfall.terrain;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.block.PlantedLayerBlock;
import com.ashfall.terrain.block.SandLayerBlock;
import com.ashfall.terrain.block.SeaGrassTopBlock;
import com.ashfall.terrain.block.SeaPlantBlock;
import com.ashfall.terrain.block.TallSeaPlantBlock;
import com.ashfall.terrain.block.TallWildPlantBlock;
import com.ashfall.terrain.block.VariantKelpBlock;
import com.ashfall.terrain.block.VariantKelpPlantBlock;
import net.minecraft.world.level.block.Blocks;
import com.ashfall.terrain.block.WildPlantBlock;

/** Blocks and items Terra adds: sand layers, underwater plants (kelp, eelgrass) and wild land plants. */
public final class TerraBlocks {

    private TerraBlocks() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, TerraApi.MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, TerraApi.MOD_ID);

    private static BlockBehaviour.Properties layerProps(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).forceSolidOff().strength(0.1F)
                .sound(SoundType.SAND).isViewBlocking((s, l, p) -> s.getValue(SnowLayerBlock.LAYERS) >= 8)
                .pushReaction(PushReaction.DESTROY);
    }

    public static final RegistryObject<Block> SAND_LAYER = BLOCKS.register("sand_layer", () -> new SandLayerBlock(layerProps(MapColor.SAND)));
    public static final RegistryObject<Block> RED_SAND_LAYER = BLOCKS.register("red_sand_layer", () -> new SandLayerBlock(layerProps(MapColor.COLOR_ORANGE)));
    public static final RegistryObject<Block> GRAVEL_LAYER = BLOCKS.register("gravel_layer", () -> new SandLayerBlock(layerProps(MapColor.STONE).sound(SoundType.GRAVEL)));

    /** Dune sand: rippled sand of the deserts' dunes (falls like sand), and its eight-step layer block for the smooth dunes. */
    public static final RegistryObject<Block> DUNE_SAND = BLOCKS.register("dune_sand",
            () -> new net.minecraft.world.level.block.SandBlock(0xDBCCA0, BlockBehaviour.Properties.copy(Blocks.SAND)));
    public static final RegistryObject<Block> DUNE_SAND_LAYER = BLOCKS.register("dune_sand_layer", () -> new SandLayerBlock(layerProps(MapColor.SAND)));
    public static final RegistryObject<Item> DUNE_SAND_ITEM = ITEMS.register("dune_sand", () -> new BlockItem(DUNE_SAND.get(), new Item.Properties()));
    public static final RegistryObject<Item> DUNE_SAND_LAYER_ITEM = ITEMS.register("dune_sand_layer", () -> new BlockItem(DUNE_SAND_LAYER.get(), new Item.Properties()));

    /** Grey weathered basalt of the Basalt Coast's columns, and the black shingle (non-falling) of its beaches. */
    public static final RegistryObject<Block> BASALT_COLUMN = BLOCKS.register("basalt_column", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY).requiresCorrectToolForDrops().strength(1.8F, 6.0F).sound(SoundType.STONE)));
    public static final RegistryObject<Block> BASALT_SHINGLE = BLOCKS.register("basalt_shingle", () -> new Block(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_BLACK).strength(0.7F).sound(SoundType.GRAVEL)));
    public static final RegistryObject<Item> BASALT_COLUMN_ITEM = ITEMS.register("basalt_column", () -> new BlockItem(BASALT_COLUMN.get(), new Item.Properties()));
    public static final RegistryObject<Item> BASALT_SHINGLE_ITEM = ITEMS.register("basalt_shingle", () -> new BlockItem(BASALT_SHINGLE.get(), new Item.Properties()));

    public static final RegistryObject<Item> SAND_LAYER_ITEM = ITEMS.register("sand_layer", () -> new BlockItem(SAND_LAYER.get(), new Item.Properties()));
    public static final RegistryObject<Item> RED_SAND_LAYER_ITEM = ITEMS.register("red_sand_layer", () -> new BlockItem(RED_SAND_LAYER.get(), new Item.Properties()));
    public static final RegistryObject<Item> GRAVEL_LAYER_ITEM = ITEMS.register("gravel_layer", () -> new BlockItem(GRAVEL_LAYER.get(), new Item.Properties()));

    // ---- Underwater plants (placed by TerraSeaLife; textures and code are our own, TFC was only an inspiration) ----

    private static BlockBehaviour.Properties waterPlant() {
        return BlockBehaviour.Properties.copy(Blocks.SEAGRASS);
    }

    public static final RegistryObject<Block> SEA_LETTUCE = BLOCKS.register("sea_lettuce", () -> new SeaPlantBlock(waterPlant(), 6.0D));
    public static final RegistryObject<Block> EELGRASS = BLOCKS.register("eelgrass", () -> new SeaPlantBlock(waterPlant(), 12.0D));
    public static final RegistryObject<Block> TALL_EELGRASS = BLOCKS.register("tall_eelgrass",
            () -> new TallSeaPlantBlock(BlockBehaviour.Properties.copy(Blocks.TALL_SEAGRASS), () -> TerraBlocks.EELGRASS_ITEM.get()));

    /** Layers of the sea floor that plants grow out of, and the upper halves of the tall grasses on them. */
    public static final RegistryObject<Block> PLANTED_SAND_LAYER = BLOCKS.register("planted_sand_layer",
            () -> new PlantedLayerBlock(plantedProps(MapColor.SAND), SAND_LAYER));
    public static final RegistryObject<Block> PLANTED_GRAVEL_LAYER = BLOCKS.register("planted_gravel_layer",
            () -> new PlantedLayerBlock(plantedProps(MapColor.STONE), GRAVEL_LAYER));
    public static final RegistryObject<Block> TALL_SEAGRASS_TOP = BLOCKS.register("tall_seagrass_top",
            () -> new SeaGrassTopBlock(waterPlant(), PlantedLayerBlock.Plant.TALL_SEAGRASS, () -> Blocks.SEAGRASS));
    public static final RegistryObject<Block> TALL_EELGRASS_TOP = BLOCKS.register("tall_eelgrass_top",
            () -> new SeaGrassTopBlock(waterPlant(), PlantedLayerBlock.Plant.TALL_EELGRASS, () -> TerraBlocks.EELGRASS_ITEM.get()));

    private static BlockBehaviour.Properties plantedProps(MapColor color) {
        return layerProps(color).instabreak().noOcclusion().sound(SoundType.WET_GRASS)
                .lightLevel(state -> state.getValue(PlantedLayerBlock.PLANT) == PlantedLayerBlock.Plant.SEA_PEN ? 5 : 0);
    }

    // The plant (body) is registered before its head so the head can refer to it, and the other way round by qualified name.
    public static final RegistryObject<Block> BULL_KELP_PLANT = BLOCKS.register("bull_kelp_plant",
            () -> new VariantKelpPlantBlock(BlockBehaviour.Properties.copy(Blocks.KELP_PLANT), () -> (net.minecraft.world.level.block.GrowingPlantHeadBlock) TerraBlocks.BULL_KELP.get()));
    public static final RegistryObject<Block> BULL_KELP = BLOCKS.register("bull_kelp",
            () -> new VariantKelpBlock(BlockBehaviour.Properties.copy(Blocks.KELP), () -> TerraBlocks.BULL_KELP_PLANT.get()));
    public static final RegistryObject<Block> GOLDEN_KELP_PLANT = BLOCKS.register("golden_kelp_plant",
            () -> new VariantKelpPlantBlock(BlockBehaviour.Properties.copy(Blocks.KELP_PLANT), () -> (net.minecraft.world.level.block.GrowingPlantHeadBlock) TerraBlocks.GOLDEN_KELP.get()));
    public static final RegistryObject<Block> GOLDEN_KELP = BLOCKS.register("golden_kelp",
            () -> new VariantKelpBlock(BlockBehaviour.Properties.copy(Blocks.KELP), () -> TerraBlocks.GOLDEN_KELP_PLANT.get()));

    // ---- Wild land plants (placed by TerraWildPlants) ----

    private static BlockBehaviour.Properties flower() {
        return BlockBehaviour.Properties.copy(Blocks.DANDELION);
    }

    private static BlockBehaviour.Properties tallFlower() {
        return BlockBehaviour.Properties.copy(Blocks.ROSE_BUSH);
    }

    public static final RegistryObject<Block> BUTTERCUP = BLOCKS.register("buttercup", () -> new WildPlantBlock(flower(), 10.0D));
    public static final RegistryObject<Block> HEATHER = BLOCKS.register("heather", () -> new WildPlantBlock(flower(), 8.0D));
    public static final RegistryObject<Block> WILD_LAVENDER = BLOCKS.register("wild_lavender", () -> new WildPlantBlock(flower(), 13.0D));
    public static final RegistryObject<Block> YARROW = BLOCKS.register("yarrow", () -> new WildPlantBlock(flower(), 12.0D));
    public static final RegistryObject<Block> GOLDENROD = BLOCKS.register("goldenrod", () -> new WildPlantBlock(flower(), 14.0D));
    public static final RegistryObject<Block> PRIMROSE = BLOCKS.register("primrose", () -> new WildPlantBlock(flower(), 6.0D));
    public static final RegistryObject<Block> PULSATILLA = BLOCKS.register("pulsatilla", () -> new WildPlantBlock(flower(), 9.0D));
    public static final RegistryObject<Block> SEDGE = BLOCKS.register("sedge", () -> new WildPlantBlock(BlockBehaviour.Properties.copy(Blocks.GRASS), 12.0D));
    public static final RegistryObject<Block> FOXGLOVE = BLOCKS.register("foxglove", () -> new TallWildPlantBlock(tallFlower(), false));
    public static final RegistryObject<Block> FIREWEED = BLOCKS.register("fireweed", () -> new TallWildPlantBlock(tallFlower(), false));
    public static final RegistryObject<Block> CATTAIL = BLOCKS.register("cattail", () -> new com.ashfall.terrain.block.CattailBlock(tallFlower()));

    // ---- Floating plants (placed by TerraWaterLife) ----
    public static final RegistryObject<Block> WATER_LILY = BLOCKS.register("water_lily",
            () -> new net.minecraft.world.level.block.WaterlilyBlock(BlockBehaviour.Properties.copy(Blocks.LILY_PAD)));
    public static final RegistryObject<Block> DUCKWEED = BLOCKS.register("duckweed",
            () -> new net.minecraft.world.level.block.WaterlilyBlock(BlockBehaviour.Properties.copy(Blocks.LILY_PAD)));

    /** Golden weed that drifts along the coasts of the milder seas ({@link com.ashfall.terrain.worldgen.TerraSeaLife#weed}). */
    public static final RegistryObject<Block> SARGASSUM = BLOCKS.register("sargassum",
            () -> new com.ashfall.terrain.block.FloatingWeedBlock(BlockBehaviour.Properties.copy(Blocks.LILY_PAD).noCollission().offsetType(BlockBehaviour.OffsetType.XZ)));

    // Items. Tall plants and kelp drop/pick their own item; the 2-block ones use the vanilla double-plant item.
    private static RegistryObject<Item> blockItem(String name, RegistryObject<Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static RegistryObject<Item> tallItem(String name, RegistryObject<Block> block) {
        return ITEMS.register(name, () -> new net.minecraft.world.item.DoubleHighBlockItem(block.get(), new Item.Properties()));
    }

    public static final RegistryObject<Item> SEA_LETTUCE_ITEM = blockItem("sea_lettuce", SEA_LETTUCE);
    public static final RegistryObject<Item> EELGRASS_ITEM = blockItem("eelgrass", EELGRASS);
    public static final RegistryObject<Item> BULL_KELP_ITEM = blockItem("bull_kelp", BULL_KELP);
    public static final RegistryObject<Item> GOLDEN_KELP_ITEM = blockItem("golden_kelp", GOLDEN_KELP);
    public static final RegistryObject<Item> BUTTERCUP_ITEM = blockItem("buttercup", BUTTERCUP);
    public static final RegistryObject<Item> HEATHER_ITEM = blockItem("heather", HEATHER);
    public static final RegistryObject<Item> WILD_LAVENDER_ITEM = blockItem("wild_lavender", WILD_LAVENDER);
    public static final RegistryObject<Item> YARROW_ITEM = blockItem("yarrow", YARROW);
    public static final RegistryObject<Item> GOLDENROD_ITEM = blockItem("goldenrod", GOLDENROD);
    public static final RegistryObject<Item> PRIMROSE_ITEM = blockItem("primrose", PRIMROSE);
    public static final RegistryObject<Item> PULSATILLA_ITEM = blockItem("pulsatilla", PULSATILLA);
    public static final RegistryObject<Item> SEDGE_ITEM = blockItem("sedge", SEDGE);
    public static final RegistryObject<Item> FOXGLOVE_ITEM = tallItem("foxglove", FOXGLOVE);
    public static final RegistryObject<Item> FIREWEED_ITEM = tallItem("fireweed", FIREWEED);
    public static final RegistryObject<Item> WATER_LILY_ITEM = ITEMS.register("water_lily",
            () -> new net.minecraft.world.item.PlaceOnWaterBlockItem(WATER_LILY.get(), new Item.Properties()));
    public static final RegistryObject<Item> DUCKWEED_ITEM = ITEMS.register("duckweed",
            () -> new net.minecraft.world.item.PlaceOnWaterBlockItem(DUCKWEED.get(), new Item.Properties()));
    public static final RegistryObject<Item> SARGASSUM_ITEM = ITEMS.register("sargassum",
            () -> new net.minecraft.world.item.PlaceOnWaterBlockItem(SARGASSUM.get(), new Item.Properties()));
    public static final RegistryObject<Item> CATTAIL_ITEM = tallItem("cattail", CATTAIL);

    /** Registry state or null when the registry is not available (unit tests). */
    public static BlockState state(RegistryObject<Block> block) {
        try {
            return block.isPresent() ? block.get().defaultBlockState() : null;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /**
     * The sand layer block with {@code layers} (1..8), or null when the registry is not available (unit tests). The real
     * world and SeedGen resolve it from the same registry, so they agree.
     */
    /** The dune sand block, or null when the registry is not available (unit tests; the generator then uses plain sand). */
    public static BlockState duneSand() {
        try {
            return DUNE_SAND.isPresent() ? DUNE_SAND.get().defaultBlockState() : null;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** {@code layers} (1 to 8) of dune sand, or null without the registry. */
    public static BlockState duneSandLayer(int layers) {
        try {
            if (!DUNE_SAND_LAYER.isPresent()) return null;
            return DUNE_SAND_LAYER.get().defaultBlockState().setValue(SnowLayerBlock.LAYERS, Math.max(1, Math.min(8, layers)));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    public static BlockState sandLayer(boolean red, int layers) {
        try {
            RegistryObject<Block> ro = red ? RED_SAND_LAYER : SAND_LAYER;
            if (!ro.isPresent()) return null;
            return ro.get().defaultBlockState().setValue(SnowLayerBlock.LAYERS, Math.max(1, Math.min(8, layers)));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /** {@code layers} (1..8) of the loose ground {@code bed} (sand, red sand or gravel) lying in water, or null for any other block. */
    public static BlockState layerUnderWater(BlockState bed, int layers) {
        RegistryObject<Block> ro = bed.is(Blocks.SAND) ? SAND_LAYER : bed.is(Blocks.GRAVEL) ? GRAVEL_LAYER : bed.is(Blocks.RED_SAND) ? RED_SAND_LAYER : null;
        return ro == null ? null : ro.get().defaultBlockState().setValue(SandLayerBlock.LAYERS, layers).setValue(SandLayerBlock.WATERLOGGED, true);
    }

    /** The same with a plant growing out of it, or null where there is none (there is no red one). */
    public static BlockState plantedLayer(BlockState bed, int layers, PlantedLayerBlock.Plant plant) {
        RegistryObject<Block> ro = bed.is(Blocks.SAND) ? PLANTED_SAND_LAYER : bed.is(Blocks.GRAVEL) ? PLANTED_GRAVEL_LAYER : null;
        return ro == null ? null : ro.get().defaultBlockState().setValue(SandLayerBlock.LAYERS, layers).setValue(PlantedLayerBlock.PLANT, plant);
    }
}
