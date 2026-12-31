package com.ashfall.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.block.GeyserVentBlock;
import com.ashfall.terrain.block.GeyserVentBlockEntity;

/**
 * The ground of the hot springs ({@link com.ashfall.terrain.worldgen.TerraHotSprings}): mats of microbes in five colours from the hot water outwards, the white
 * sinter (geyserite) the water leaves behind, and the vent of a geyser. Textures, models and states are written by
 * {@code tools/gen_hot_spring_assets.py} (own drawings).
 */
public final class TerraHotSpringBlocks {

    private TerraHotSpringBlocks() {}

    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    public static final RegistryObject<Block> YELLOW_MAT = mat("yellow_thermal_mat", MapColor.COLOR_YELLOW);
    public static final RegistryObject<Block> AMBER_MAT = mat("amber_thermal_mat", MapColor.GOLD);
    public static final RegistryObject<Block> ORANGE_MAT = mat("orange_thermal_mat", MapColor.COLOR_ORANGE);
    public static final RegistryObject<Block> RUST_MAT = mat("rust_thermal_mat", MapColor.TERRACOTTA_ORANGE);
    public static final RegistryObject<Block> OCHRE_MAT = mat("ochre_thermal_mat", MapColor.DIRT);
    public static final RegistryObject<Block> GEYSERITE = block("geyserite", () -> new Block(rock()));
    public static final RegistryObject<Block> GEYSER_VENT = block("geyser_vent", () -> new GeyserVentBlock(rock()));

    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TerraApi.MOD_ID);
    private static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, TerraApi.MOD_ID);

    public static final RegistryObject<BlockEntityType<GeyserVentBlockEntity>> GEYSER_VENT_ENTITY = BLOCK_ENTITIES.register("geyser_vent",
            () -> BlockEntityType.Builder.of(GeyserVentBlockEntity::new, GEYSER_VENT.get()).build(null));
    /** a puff of steam that grows, thins out and drifts up */
    public static final RegistryObject<SimpleParticleType> STEAM = PARTICLES.register("steam", () -> new SimpleParticleType(false));

    /** Loads the class, so its blocks are in the registers before they are handed to the bus, and registers what only it has. */
    public static void init(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
        PARTICLES.register(modBus);
    }

    private static BlockBehaviour.Properties rock() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).requiresCorrectToolForDrops().strength(1.0F, 3.0F).sound(SoundType.CALCITE);
    }

    private static RegistryObject<Block> mat(String name, MapColor color) {
        return block(name, () -> new Block(BlockBehaviour.Properties.of().mapColor(color).strength(0.6F).sound(SoundType.MUD)));
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        ITEMS.add(TerraBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties())));
        return block;
    }

    /** What the generator paints with: these blocks, or blocks of the game in about their colours where there is no registry (unit tests). */
    public record Palette(BlockState yellow, BlockState amber, BlockState orange, BlockState rust, BlockState ochre, BlockState geyserite) {}

    private static volatile Palette palette;

    public static Palette palette() {
        Palette p = palette;
        if (p == null) {
            BlockState yellow = TerraBlocks.state(YELLOW_MAT);
            p = yellow == null
                    ? new Palette(Blocks.YELLOW_CONCRETE.defaultBlockState(), Blocks.HONEYCOMB_BLOCK.defaultBlockState(), Blocks.ORANGE_CONCRETE.defaultBlockState(),
                            Blocks.RED_TERRACOTTA.defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(), Blocks.CALCITE.defaultBlockState())
                    : new Palette(yellow, AMBER_MAT.get().defaultBlockState(), ORANGE_MAT.get().defaultBlockState(), RUST_MAT.get().defaultBlockState(),
                            OCHRE_MAT.get().defaultBlockState(), GEYSERITE.get().defaultBlockState());
            palette = p;
        }
        return p;
    }

    /** The vent of a geyser, or null without the registry. */
    public static BlockState vent() {
        return TerraBlocks.state(GEYSER_VENT);
    }
}
