package com.ashfall.terrain;

import net.minecraft.resources.ResourceKey;
import com.ashfall.terrain.registry.Props;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import com.ashfall.terrain.registry.Register;
import net.minecraft.core.registries.Registries;
import com.ashfall.terrain.registry.RegistryObject;
import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.block.BlueFlameBlock;
import com.ashfall.terrain.block.GlowCrystalBlock;
import com.ashfall.terrain.block.PotentSulfurBlock;
import com.ashfall.terrain.block.PotentSulfurBlockEntity;

/**
 * Blocks of the sulfur caves ({@link com.ashfall.terrain.worldgen.TerraSulfurCaverns}): sulfur and cinnabar with what is cut from them, potent sulfur, sulfur crystals and the blue flame.
 * The idea and the rules of sulfur, cinnabar and potent sulfur follow Minecraft 26.2; code, models and pictures are Terra's own ({@code tools/gen_sulfur_cave_assets.py}).
 * The spikes of both rocks are in {@link TerraFormations}.
 */
public final class TerraSulfurBlocks {

    private TerraSulfurBlocks() {}

    public static final Register<BlockEntityType<?>> BLOCK_ENTITIES = Register.create(Registries.BLOCK_ENTITY_TYPE, TerraApi.MOD_ID);

    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    /** A rock and everything cut from it. */
    public record Family(RegistryObject<Block> raw, RegistryObject<Block> slab, RegistryObject<Block> polished, RegistryObject<Block> bricks, RegistryObject<Block> chiseled) {}

    public static final Family SULFUR = family("sulfur", MapColor.COLOR_YELLOW);
    public static final Family CINNABAR = family("cinnabar", MapColor.TERRACOTTA_RED);

    /** Gives off gas under still water, and over magma it drives a geyser. It glows, so the pools with a vent are lit from below. */
    public static final RegistryObject<Block> POTENT_SULFUR = block("potent_sulfur", () -> new PotentSulfurBlock(rock(MapColor.COLOR_YELLOW).lightLevel(s -> 8).pushReaction(PushReaction.IMMOVEABLE)));
    public static final RegistryObject<BlockEntityType<PotentSulfurBlockEntity>> POTENT_SULFUR_ENTITY = BLOCK_ENTITIES.register("potent_sulfur",
            () -> new BlockEntityType<>(PotentSulfurBlockEntity::new, java.util.Set.of(POTENT_SULFUR.get())));

    /** Light of 9 and less, so the light of the sulfur caves can tell it from torches ({@code CaveAtmosphere}). */
    public static final RegistryObject<Block> CRYSTAL = block("sulfur_crystal", () -> new GlowCrystalBlock(15, 2, 0, crystal(6, BlockSoundSets.AMETHYST_CLUSTER)));
    public static final RegistryObject<Block> SMALL_CRYSTAL = block("small_sulfur_crystal", () -> new GlowCrystalBlock(10, 3, 0, crystal(4, BlockSoundSets.MEDIUM_AMETHYST_BUD)));
    public static final RegistryObject<Block> SHARDS = block("sulfur_shards", () -> new GlowCrystalBlock(5, 4, 0, crystal(2, BlockSoundSets.SMALL_AMETHYST_BUD)));
    /** Burning sulfur gas, blue as in the crater of Kawah Ijen. */
    public static final RegistryObject<Block> BLUE_FLAME = block("blue_flame", () -> new BlueFlameBlock(Props.of().mapColor(MapColor.COLOR_LIGHT_BLUE)
            .noCollision().instabreak().noLootTable().sound(BlockSoundSets.WOOL).lightLevel(s -> 9).pushReaction(PushReaction.POPPED)));

    private static Family family(String name, MapColor colour) {
        RegistryObject<Block> raw = block(name, () -> new Block(rock(colour)));
        RegistryObject<Block> slab = cuts(name, raw, colour);
        RegistryObject<Block> polished = block("polished_" + name, () -> new Block(rock(colour)));
        cuts("polished_" + name, polished, colour);
        RegistryObject<Block> bricks = block(name + "_bricks", () -> new Block(rock(colour)));
        cuts(name + "_brick", bricks, colour);
        return new Family(raw, slab, polished, bricks, block("chiseled_" + name, () -> new Block(rock(colour))));
    }

    /** slab, stairs and wall; returns the slab */
    private static RegistryObject<Block> cuts(String name, RegistryObject<Block> full, MapColor colour) {
        RegistryObject<Block> slab = block(name + "_slab", () -> new SlabBlock(rock(colour)));
        block(name + "_stairs", () -> new StairBlock(full.get().defaultBlockState(), rock(colour)));
        block(name + "_wall", () -> new WallBlock(rock(colour)));
        return slab;
    }

    private static BlockBehaviour.Properties rock(MapColor colour) {
        return Props.of().mapColor(colour).strength(1.5F, 6.0F).requiresCorrectToolForDrops().sound(BlockSoundSets.CALCITE);
    }

    private static BlockBehaviour.Properties crystal(int light, ResourceKey<BlockSoundSet> sound) {
        return Props.of().mapColor(MapColor.COLOR_YELLOW).forceSolidOn().noOcclusion().sound(sound).strength(1.0F).lightLevel(s -> light)
                .pushReaction(PushReaction.POPPED);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        ITEMS.add(TerraBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), Props.blockItem())));
        return block;
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    private static volatile Set<Block> materials;

    /** The rock of the sulfur caves: what their dressing puts in place of the natural rock. */
    public static boolean isMaterial(BlockState s) {
        Set<Block> set = materials;
        if (set == null) {
            if (!SULFUR.raw.isPresent()) return false; // unit tests
            materials = set = Set.of(SULFUR.raw.get(), CINNABAR.raw.get(), POTENT_SULFUR.get());
        }
        return set.contains(s.getBlock());
    }

    /** What the sulfur caves put into cave air beside their crystals ({@link TerraIceCaveBlocks#isGrowth} knows those). */
    public static boolean isGrowth(BlockState s) {
        return s.getBlock() instanceof BlueFlameBlock;
    }
}
