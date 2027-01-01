package com.ashfall.terrain;

import net.minecraft.resources.ResourceKey;
import com.ashfall.terrain.registry.Props;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.block.HangingSeaBlock;
import com.ashfall.terrain.block.SeaPlantBlock;
import com.ashfall.terrain.block.SeaShellBlock;
import com.ashfall.terrain.block.TubeSpongeBlock;
import com.ashfall.terrain.block.VariantKelpBlock;
import com.ashfall.terrain.block.VariantKelpPlantBlock;
import com.ashfall.terrain.block.WildPlantBlock;

/**
 * What lives on the floors of the six oceans and on the shores of the Arctic, all after real species: sponges, clams, starfish and feather stars of the
 * warm reefs, red sea grass and sea whips of the lukewarm meadows, giant kelp, urchins and plumose anemones of the ocean, soft corals, glass sponges,
 * sea pens and the tube worms of the cold deep, sugar kelp, ice algae and brinicles under the pack ice, and cotton grass, poppies and lichen on the
 * tundra. Only the sea pens glow, as the living ones do. Placed by {@link com.ashfall.terrain.worldgen.TerraSeaLife}; textures, models and states are written
 * by {@code tools/gen_sea_assets.py} (own drawings).
 */
public final class TerraSeaBlocks {

    private TerraSeaBlocks() {}

    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    /** Broken, bleached coral and shell in sand. */
    public static final RegistryObject<Block> CORAL_RUBBLE = block("coral_rubble", () -> new Block(Props.of().mapColor(MapColor.SAND)
            .strength(0.6F).sound(BlockSoundSets.GRAVEL)));

    // ---- warm and lukewarm
    public static final RegistryObject<Block> TUBE_SPONGE = block("tube_sponge", () -> new TubeSpongeBlock(soft(BlockSoundSets.SLIME_BLOCK).instabreak().noCollision(), 14.0D));
    public static final RegistryObject<Block> BARREL_SPONGE = block("barrel_sponge", () -> new SeaShellBlock(soft(BlockSoundSets.SLIME_BLOCK).strength(0.4F), 2.0D, 15.0D));
    public static final RegistryObject<Block> GIANT_CLAM = block("giant_clam", () -> new SeaShellBlock(soft(BlockSoundSets.CORAL_BLOCK).strength(0.8F), 1.0D, 8.0D));
    public static final RegistryObject<Block> STARFISH = plant("starfish", 2.0D, BlockSoundSets.CORAL_BLOCK);
    public static final RegistryObject<Block> SEA_URCHIN = plant("sea_urchin", 6.0D, BlockSoundSets.CORAL_BLOCK);
    public static final RegistryObject<Block> FEATHER_STAR = plant("feather_star", 12.0D, BlockSoundSets.WET_GRASS);
    public static final RegistryObject<Block> RED_SEAGRASS = plant("red_seagrass", 12.0D, BlockSoundSets.WET_GRASS);
    public static final RegistryObject<Block> SEA_WHIP = plant("sea_whip", 16.0D, BlockSoundSets.WET_GRASS);

    // ---- ocean and cold
    /** The plant (body) is registered before its head, as for the other kelps. */
    public static final RegistryObject<Block> GIANT_KELP_PLANT = TerraBlocks.BLOCKS.register("giant_kelp_plant",
            () -> new VariantKelpPlantBlock(Props.copy(Blocks.KELP_PLANT), () -> (GrowingPlantHeadBlock) TerraSeaBlocks.GIANT_KELP.get()));
    public static final RegistryObject<Block> GIANT_KELP = block("giant_kelp",
            () -> new VariantKelpBlock(Props.copy(Blocks.KELP), () -> TerraSeaBlocks.GIANT_KELP_PLANT.get()));
    public static final RegistryObject<Block> ROCKWEED = plant("rockweed", 9.0D, BlockSoundSets.WET_GRASS);
    public static final RegistryObject<Block> PLUMOSE_ANEMONE = plant("plumose_anemone", 14.0D, BlockSoundSets.SLIME_BLOCK);
    public static final RegistryObject<Block> DEAD_MANS_FINGERS = plant("dead_mans_fingers", 11.0D, BlockSoundSets.SLIME_BLOCK);
    public static final RegistryObject<Block> GLASS_SPONGE = plant("glass_sponge", 15.0D, BlockSoundSets.GLASS);
    /** Light 5: sea pens glow when something brushes past them. */
    public static final RegistryObject<Block> SEA_PEN = block("sea_pen", () -> new SeaPlantBlock(soft(BlockSoundSets.WET_GRASS).instabreak().noCollision().lightLevel(s -> 5), 15.0D));
    public static final RegistryObject<Block> TUBE_WORMS = plant("tube_worms", 15.0D, BlockSoundSets.CORAL_BLOCK);

    // ---- under the ice
    public static final RegistryObject<Block> SUGAR_KELP = plant("sugar_kelp", 15.0D, BlockSoundSets.WET_GRASS);
    public static final RegistryObject<Block> ICE_ALGAE = block("ice_algae", () -> new HangingSeaBlock(soft(BlockSoundSets.WET_GRASS).instabreak().noCollision()));
    /** A hollow icicle that grows down from the sea ice where brine drains out of it. */
    public static final RegistryObject<Block> BRINICLE = block("brinicle", () -> new HangingSeaBlock(soft(BlockSoundSets.GLASS).mapColor(MapColor.ICE).instabreak().noCollision()));

    // ---- tundra
    public static final RegistryObject<Block> COTTON_GRASS = block("cotton_grass", () -> new WildPlantBlock(Props.copy(Blocks.DANDELION), 13.0D));
    public static final RegistryObject<Block> ARCTIC_POPPY = block("arctic_poppy", () -> new WildPlantBlock(Props.copy(Blocks.DANDELION), 9.0D));
    public static final RegistryObject<Block> REINDEER_LICHEN = block("reindeer_lichen", () -> new WildPlantBlock(Props.copy(Blocks.DANDELION), 5.0D));

    private static BlockBehaviour.Properties soft(ResourceKey<BlockSoundSet> sound) {
        return Props.of().mapColor(MapColor.WATER).noOcclusion().sound(sound).pushReaction(PushReaction.POPPED);
    }

    private static RegistryObject<Block> plant(String name, double height, ResourceKey<BlockSoundSet> sound) {
        return block(name, () -> new SeaPlantBlock(soft(sound).instabreak().noCollision(), height));
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        ITEMS.add(TerraBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), Props.blockItem())));
        return block;
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}
}
