package com.ashfall.terrain;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.PlaceOnFluidBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.ashfall.terrain.api.AshfallTerrainApi;
import com.ashfall.terrain.block.CattailBlock;
import com.ashfall.terrain.block.SandLayerBlock;
import com.ashfall.terrain.block.SeaPlantBlock;
import com.ashfall.terrain.block.TallSeaPlantBlock;
import com.ashfall.terrain.block.TallWildPlantBlock;
import com.ashfall.terrain.block.VariantKelpBlock;
import com.ashfall.terrain.block.VariantKelpPlantBlock;
import com.ashfall.terrain.block.WildPlantBlock;
import com.ashfall.terrain.hydrology.DirectionalWaterBlock;

/** Blocks and items Ashfall Terrain adds: sand layers, directional stream water, underwater plants and wild land plants. */
public final class AshfallBlocks {

    private AshfallBlocks() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AshfallTerrainApi.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AshfallTerrainApi.MOD_ID);

    private static BlockBehaviour.Properties layerProps(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).forceSolidOff().strength(0.1F)
                .sound(BlockSoundSets.SAND).isViewBlocking((s, l, p, box) -> s.getValue(SnowLayerBlock.LAYERS) >= 8)
                .pushReaction(PushReaction.POPPED);
    }

    public static final DeferredBlock<Block> SAND_LAYER = BLOCKS.registerBlock("sand_layer",
            SandLayerBlock::new, () -> layerProps(MapColor.SAND));
    public static final DeferredBlock<Block> RED_SAND_LAYER = BLOCKS.registerBlock("red_sand_layer",
            SandLayerBlock::new, () -> layerProps(MapColor.COLOR_ORANGE));

    public static final DeferredBlock<Block> DIRECTIONAL_WATER = BLOCKS.registerBlock("directional_water",
            DirectionalWaterBlock::new, () -> BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WATER)
                    .replaceable()
                    .noCollision()
                    .strength(100.0F)
                    .pushReaction(PushReaction.POPPED)
                    .noLootTable()
                    .liquid()
                    .noSound());

    public static final DeferredItem<Item> SAND_LAYER_ITEM = ITEMS.registerItem("sand_layer",
            props -> new BlockItem(SAND_LAYER.get(), props));
    public static final DeferredItem<Item> RED_SAND_LAYER_ITEM = ITEMS.registerItem("red_sand_layer",
            props -> new BlockItem(RED_SAND_LAYER.get(), props));

    // ---- Underwater plants ----

    private static BlockBehaviour.Properties waterPlant() {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.SEAGRASS);
    }

    public static final DeferredBlock<Block> SEA_LETTUCE = BLOCKS.registerBlock("sea_lettuce",
            props -> new SeaPlantBlock(props, 6.0D), AshfallBlocks::waterPlant);
    public static final DeferredBlock<Block> EELGRASS = BLOCKS.registerBlock("eelgrass",
            props -> new SeaPlantBlock(props, 12.0D), AshfallBlocks::waterPlant);
    public static final DeferredBlock<Block> TALL_EELGRASS = BLOCKS.registerBlock("tall_eelgrass",
            props -> new TallSeaPlantBlock(props, () -> AshfallBlocks.EELGRASS_ITEM.get()),
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.TALL_SEAGRASS));

    public static final DeferredBlock<Block> BULL_KELP_PLANT = BLOCKS.registerBlock("bull_kelp_plant",
            props -> new VariantKelpPlantBlock(props, () -> (GrowingPlantHeadBlock) AshfallBlocks.BULL_KELP.get()),
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.KELP_PLANT));
    public static final DeferredBlock<Block> BULL_KELP = BLOCKS.registerBlock("bull_kelp",
            props -> new VariantKelpBlock(props, () -> AshfallBlocks.BULL_KELP_PLANT.get()),
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.KELP));
    public static final DeferredBlock<Block> GOLDEN_KELP_PLANT = BLOCKS.registerBlock("golden_kelp_plant",
            props -> new VariantKelpPlantBlock(props, () -> (GrowingPlantHeadBlock) AshfallBlocks.GOLDEN_KELP.get()),
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.KELP_PLANT));
    public static final DeferredBlock<Block> GOLDEN_KELP = BLOCKS.registerBlock("golden_kelp",
            props -> new VariantKelpBlock(props, () -> AshfallBlocks.GOLDEN_KELP_PLANT.get()),
            () -> BlockBehaviour.Properties.ofFullCopy(Blocks.KELP));

    // ---- Wild land plants ----

    private static BlockBehaviour.Properties flower() {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.DANDELION);
    }

    private static BlockBehaviour.Properties tallFlower() {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.ROSE_BUSH);
    }

    public static final DeferredBlock<Block> BUTTERCUP = BLOCKS.registerBlock("buttercup",
            props -> new WildPlantBlock(props, 10.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> HEATHER = BLOCKS.registerBlock("heather",
            props -> new WildPlantBlock(props, 8.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> WILD_LAVENDER = BLOCKS.registerBlock("wild_lavender",
            props -> new WildPlantBlock(props, 13.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> YARROW = BLOCKS.registerBlock("yarrow",
            props -> new WildPlantBlock(props, 12.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> GOLDENROD = BLOCKS.registerBlock("goldenrod",
            props -> new WildPlantBlock(props, 14.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> PRIMROSE = BLOCKS.registerBlock("primrose",
            props -> new WildPlantBlock(props, 6.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> PULSATILLA = BLOCKS.registerBlock("pulsatilla",
            props -> new WildPlantBlock(props, 9.0D), AshfallBlocks::flower);
    public static final DeferredBlock<Block> SEDGE = BLOCKS.registerBlock("sedge",
            props -> new WildPlantBlock(props, 12.0D), () -> BlockBehaviour.Properties.ofFullCopy(Blocks.SHORT_GRASS));
    public static final DeferredBlock<Block> FOXGLOVE = BLOCKS.registerBlock("foxglove",
            props -> new TallWildPlantBlock(props, false), AshfallBlocks::tallFlower);
    public static final DeferredBlock<Block> FIREWEED = BLOCKS.registerBlock("fireweed",
            props -> new TallWildPlantBlock(props, false), AshfallBlocks::tallFlower);
    public static final DeferredBlock<Block> CATTAIL = BLOCKS.registerBlock("cattail",
            CattailBlock::new, AshfallBlocks::tallFlower);

    // ---- Floating plants ----
    public static final DeferredBlock<Block> WATER_LILY = BLOCKS.registerBlock("water_lily",
            LilyPadBlock::new, () -> BlockBehaviour.Properties.ofFullCopy(Blocks.LILY_PAD));
    public static final DeferredBlock<Block> DUCKWEED = BLOCKS.registerBlock("duckweed",
            LilyPadBlock::new, () -> BlockBehaviour.Properties.ofFullCopy(Blocks.LILY_PAD));

    private static DeferredItem<Item> blockItem(String name, DeferredBlock<Block> block) {
        return ITEMS.registerItem(name, props -> new BlockItem(block.get(), props));
    }

    private static DeferredItem<Item> tallItem(String name, DeferredBlock<Block> block) {
        return ITEMS.registerItem(name, props -> new DoubleHighBlockItem(block.get(), props));
    }

    public static final DeferredItem<Item> SEA_LETTUCE_ITEM = blockItem("sea_lettuce", SEA_LETTUCE);
    public static final DeferredItem<Item> EELGRASS_ITEM = blockItem("eelgrass", EELGRASS);
    public static final DeferredItem<Item> BULL_KELP_ITEM = blockItem("bull_kelp", BULL_KELP);
    public static final DeferredItem<Item> GOLDEN_KELP_ITEM = blockItem("golden_kelp", GOLDEN_KELP);
    public static final DeferredItem<Item> BUTTERCUP_ITEM = blockItem("buttercup", BUTTERCUP);
    public static final DeferredItem<Item> HEATHER_ITEM = blockItem("heather", HEATHER);
    public static final DeferredItem<Item> WILD_LAVENDER_ITEM = blockItem("wild_lavender", WILD_LAVENDER);
    public static final DeferredItem<Item> YARROW_ITEM = blockItem("yarrow", YARROW);
    public static final DeferredItem<Item> GOLDENROD_ITEM = blockItem("goldenrod", GOLDENROD);
    public static final DeferredItem<Item> PRIMROSE_ITEM = blockItem("primrose", PRIMROSE);
    public static final DeferredItem<Item> PULSATILLA_ITEM = blockItem("pulsatilla", PULSATILLA);
    public static final DeferredItem<Item> SEDGE_ITEM = blockItem("sedge", SEDGE);
    public static final DeferredItem<Item> FOXGLOVE_ITEM = tallItem("foxglove", FOXGLOVE);
    public static final DeferredItem<Item> FIREWEED_ITEM = tallItem("fireweed", FIREWEED);
    public static final DeferredItem<Item> WATER_LILY_ITEM = ITEMS.registerItem("water_lily",
            props -> new PlaceOnFluidBlockItem(WATER_LILY.get(), props));
    public static final DeferredItem<Item> DUCKWEED_ITEM = ITEMS.registerItem("duckweed",
            props -> new PlaceOnFluidBlockItem(DUCKWEED.get(), props));
    public static final DeferredItem<Item> CATTAIL_ITEM = tallItem("cattail", CATTAIL);

    /** Registry state or null when the registry is not available (unit tests). */
    public static BlockState state(DeferredBlock<Block> block) {
        try {
            return block.isBound() ? block.get().defaultBlockState() : null;
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    /**
     * Directional downhill stream water block state, or vanilla water fallback when registry is unbound (unit tests).
     */
    public static BlockState directionalWater(int flowDir, boolean cascade, int depth) {
        try {
            if (!DIRECTIONAL_WATER.isBound()) return Blocks.WATER.defaultBlockState();
            return DIRECTIONAL_WATER.get().defaultBlockState()
                    .setValue(DirectionalWaterBlock.FLOW_DIR, Math.floorMod(flowDir, 8))
                    .setValue(DirectionalWaterBlock.CASCADE, cascade)
                    .setValue(DirectionalWaterBlock.DEPTH, Math.max(1, Math.min(8, depth)));
        } catch (RuntimeException | LinkageError e) {
            return Blocks.WATER.defaultBlockState();
        }
    }

    /**
     * The sand layer block with {@code layers} (1..8), or null when the registry is not available (unit tests).
     */
    public static BlockState sandLayer(boolean red, int layers) {
        try {
            DeferredBlock<Block> db = red ? RED_SAND_LAYER : SAND_LAYER;
            if (!db.isBound()) return null;
            return db.get().defaultBlockState().setValue(SnowLayerBlock.LAYERS, Math.max(1, Math.min(8, layers)));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
