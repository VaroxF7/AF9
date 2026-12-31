package com.ashfall.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.common.SoundActions;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import com.ashfall.terrain.api.TerraApi;
import com.ashfall.terrain.block.FrostPlumeBlock;
import com.ashfall.terrain.block.GlowCrystalBlock;
import com.ashfall.terrain.block.HangingIceBlock;
import com.ashfall.terrain.block.IcePlantBlock;
import com.ashfall.terrain.block.MossFringeBlock;
import com.ashfall.terrain.block.WidePlantBlock;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

/**
 * Ribben Lites and what belongs to it: the red liquid that eats into the deep of the world where volcanoes once stood, the crystal it hardens into, the rock it changes and
 * the red plants that live on it, in the Ribben caves and on the Acidic Plain above them (docs/ashfall_terrain-ribben.md). Textures, models and states are written by
 * {@code tools/gen_ribben_assets.py}.
 */
public final class TerraRibbenBlocks {

    private TerraRibbenBlocks() {}

    /** Light of what glows in the caves: 9 and less, so the red light of the caves can tell it from torches ({@code CaveAtmosphere}). */
    public static final int LIQUID_LIGHT = 7, SOLID_LIGHT = 9, CRYSTAL_LIGHT = 4;

    public static final DeferredRegister<FluidType> FLUID_TYPES = DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, TerraApi.MOD_ID);
    public static final DeferredRegister<Fluid> FLUIDS = DeferredRegister.create(ForgeRegistries.FLUIDS, TerraApi.MOD_ID);

    /** every item of this class, in the order of the creative tab */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

    // ---- the liquid

    /** Thicker than water and lazier; one can swim in it, and it does no harm. */
    public static final RegistryObject<FluidType> LIQUID_TYPE = FLUID_TYPES.register("ribben_lites", () -> new FluidType(FluidType.Properties.create()
            .density(1400).viscosity(2600).temperature(330).lightLevel(LIQUID_LIGHT).motionScale(0.009D).canSwim(true).canDrown(true).canExtinguish(true)
            .supportsBoating(true).fallDistanceModifier(0F)
            .sound(SoundActions.BUCKET_FILL, net.minecraft.sounds.SoundEvents.BUCKET_FILL).sound(SoundActions.BUCKET_EMPTY, net.minecraft.sounds.SoundEvents.BUCKET_EMPTY)) {
        @Override
        public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
            consumer.accept(new Looks());
        }
    });

    public static final RegistryObject<FlowingFluid> LIQUID = FLUIDS.register("ribben_lites", () -> new Still(liquidProperties()));
    public static final RegistryObject<FlowingFluid> FLOWING_LIQUID = FLUIDS.register("flowing_ribben_lites", () -> new Flowing(liquidProperties()));
    /** No item: the bucket is its item. */
    public static final RegistryObject<LiquidBlock> LIQUID_BLOCK = TerraBlocks.BLOCKS.register("ribben_lites", () -> new LiquidBlock(LIQUID, BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_RED).replaceable().noCollission().strength(100.0F).lightLevel(s -> LIQUID_LIGHT).pushReaction(PushReaction.DESTROY).noLootTable().liquid()
            .sound(SoundType.EMPTY)));
    public static final RegistryObject<Item> BUCKET = item("ribben_lites_bucket", () -> new BucketItem(LIQUID, new Item.Properties().craftRemainder(Items.BUCKET).stacksTo(1)));

    private static ForgeFlowingFluid.Properties liquidProperties() {
        return new ForgeFlowingFluid.Properties(LIQUID_TYPE, LIQUID, FLOWING_LIQUID).block(LIQUID_BLOCK).bucket(BUCKET).slopeFindDistance(3).levelDecreasePerBlock(2).tickRate(12)
                .explosionResistance(100F);
    }

    /** Water that flows over it does not wash it away: the rivers of the Acidic Plain lie beside the sea. */
    private static final class Still extends ForgeFlowingFluid.Source {
        Still(Properties properties) {
            super(properties);
        }

        @Override
        protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid fluid, Direction direction) {
            return false;
        }
    }

    private static final class Flowing extends ForgeFlowingFluid.Flowing {
        Flowing(Properties properties) {
            super(properties);
        }
    }

    /** What the client knows of the liquid; a class of its own, so a server never loads it. */
    private static final class Looks implements IClientFluidTypeExtensions {
        private static final ResourceLocation STILL = new ResourceLocation(TerraApi.MOD_ID, "block/ribben/ribben_lites_still");
        private static final ResourceLocation FLOW = new ResourceLocation(TerraApi.MOD_ID, "block/ribben/ribben_lites_flow");

        @Override
        public ResourceLocation getStillTexture() {
            return STILL;
        }

        @Override
        public ResourceLocation getFlowingTexture() {
            return FLOW;
        }

        @Override
        public @NotNull Vector3f modifyFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector3f fluidFogColor) {
            return new Vector3f(0.36F, 0.035F, 0.07F);
        }

        @Override
        public void modifyFogRender(Camera camera, net.minecraft.client.renderer.FogRenderer.FogMode mode, float renderDistance, float partialTick, float nearDistance,
                float farDistance, com.mojang.blaze3d.shaders.FogShape shape) {
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogStart(-4.0F);
            com.mojang.blaze3d.systems.RenderSystem.setShaderFogEnd(18.0F);
        }
    }

    // ---- rock, crust and crystal

    /** The rock the liquid has gone through: nearly grey, brittle. */
    public static final RegistryObject<Block> CORRODED_ROCK = block("corroded_rock", () -> new Block(rock(MapColor.TERRACOTTA_BLACK, SoundType.DEEPSLATE)));
    public static final RegistryObject<Block> CORRODED_ROCK_SLAB = block("corroded_rock_slab", () -> new SlabBlock(rock(MapColor.TERRACOTTA_BLACK, SoundType.DEEPSLATE)));
    /** The same rock with the liquid still in it. */
    public static final RegistryObject<Block> SOAKED_ROCK = block("soaked_rock", () -> new Block(rock(MapColor.CRIMSON_HYPHAE, SoundType.DEEPSLATE)));
    /** What the liquid leaves at the rims of its pools. */
    public static final RegistryObject<Block> CRUST = block("ribben_crust", () -> new Block(rock(MapColor.TERRACOTTA_PINK, SoundType.CALCITE)));
    public static final RegistryObject<Block> CRYSTAL = block("ribben_crystal", () -> new HalfTransparentBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
            .strength(1.2F, 3.0F).requiresCorrectToolForDrops().noOcclusion().sound(SoundType.AMETHYST).lightLevel(s -> CRYSTAL_LIGHT).isValidSpawn((s, l, p, e) -> false)
            .isViewBlocking((s, l, p) -> false).isSuffocating((s, l, p) -> false)));
    /** The heart of the big shards: the liquid itself, held still. */
    public static final RegistryObject<Block> SOLID = block("solid_ribben", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.FIRE).strength(1.5F, 3.0F)
            .requiresCorrectToolForDrops().sound(SoundType.AMETHYST).lightLevel(s -> SOLID_LIGHT)));
    public static final RegistryObject<Block> CLUSTER = block("ribben_shard_cluster", () -> new GlowCrystalBlock(15, 2, 0, crystal(9, SoundType.AMETHYST_CLUSTER)));
    public static final RegistryObject<Block> SMALL_SHARDS = block("small_ribben_shards", () -> new GlowCrystalBlock(10, 3, 0, crystal(7, SoundType.MEDIUM_AMETHYST_BUD)));
    public static final RegistryObject<Block> SPLINTERS = block("ribben_splinters", () -> new GlowCrystalBlock(5, 4, 0, crystal(4, SoundType.SMALL_AMETHYST_BUD)));

    // ---- the ground of the Acidic Plain

    public static final RegistryObject<Block> PALESTONE = block("palestone", () -> new Block(rock(MapColor.TERRACOTTA_WHITE, SoundType.CALCITE)));
    public static final RegistryObject<Block> PALESTONE_SLAB = block("palestone_slab", () -> new SlabBlock(rock(MapColor.TERRACOTTA_WHITE, SoundType.CALCITE)));
    public static final RegistryObject<Block> PALESTONE_RUBBLE = block("palestone_rubble", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE)
            .strength(0.6F).sound(SoundType.GRAVEL)));
    public static final RegistryObject<Block> SOIL = block("acidic_soil", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(0.5F)
            .sound(SoundType.GRAVEL)));
    public static final RegistryObject<Block> TURF = block("ribben_turf", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.CRIMSON_NYLIUM).strength(0.6F)
            .sound(SoundType.GRASS)));
    public static final RegistryObject<Block> LOG = block("ribbenwood_log", () -> new RotatedPillarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE)
            .strength(2.0F).sound(SoundType.WOOD).ignitedByLava()));
    public static final RegistryObject<Block> LEAVES = block("ribben_leaves", () -> new LeavesBlock(leaves(MapColor.COLOR_RED)));
    public static final RegistryObject<Block> EMBER_LEAVES = block("ember_leaves", () -> new LeavesBlock(leaves(MapColor.COLOR_ORANGE)));

    // ---- plants

    public static final RegistryObject<Block> MOSS = block("ribben_moss_block", () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.CRIMSON_NYLIUM).strength(0.1F)
            .sound(SoundType.MOSS).pushReaction(PushReaction.DESTROY)));
    public static final RegistryObject<Block> MOSS_CARPET = block("ribben_moss_carpet", () -> new CarpetBlock(BlockBehaviour.Properties.of().mapColor(MapColor.CRIMSON_NYLIUM)
            .strength(0.1F).sound(SoundType.MOSS_CARPET).pushReaction(PushReaction.DESTROY)));
    /** No item: it comes and goes with the moss beside it. */
    public static final RegistryObject<Block> MOSS_FRINGE = TerraBlocks.BLOCKS.register("ribben_moss_fringe", () -> new MossFringeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.CRIMSON_NYLIUM).replaceable().noCollission().instabreak().noLootTable().sound(SoundType.MOSS).pushReaction(PushReaction.DESTROY),
            s -> is(s, TerraRibbenBlocks.MOSS)));
    /** Grass and fern stand one block high or (tall) nearly two. */
    public static final RegistryObject<Block> GRASS = block("ribben_grass", () -> new FrostPlumeBlock(plant(SoundType.GRASS, 0)));
    public static final RegistryObject<Block> FERN = block("ember_fern", () -> new FrostPlumeBlock(plant(SoundType.GRASS, 0)));
    public static final RegistryObject<Block> CUPS = block("trumpet_cups", () -> new IcePlantBlock(plant(SoundType.FUNGUS, 6), 14.0D));
    public static final RegistryObject<Block> FINGERS = block("finger_bush", () -> new IcePlantBlock(plant(SoundType.FUNGUS, 0), 13.0D));
    public static final RegistryObject<Block> TENDRILS = block("ribben_tendrils", () -> new HangingIceBlock(plant(SoundType.WEEPING_VINES, 4)));
    // two blocks wide and deep; the glowing one gives its light from every block of it
    public static final RegistryObject<Block> GIANT_TRUMPETS = block("giant_trumpets", () -> wide(2, 8));
    public static final RegistryObject<Block> GIANT_FINGERS = block("giant_finger_bush", () -> wide(2, 0));
    public static final RegistryObject<Block> PARASOLS = block("parasol_bush", () -> wide(2, 0));
    public static final RegistryObject<Block> RIBBONS = block("ribbon_fan", () -> wide(1, 0));

    private static WidePlantBlock wide(int height, int light) {
        return new WidePlantBlock(plant(SoundType.FUNGUS, light), height, TerraRibbenBlocks::isGround);
    }

    private static BlockBehaviour.Properties rock(MapColor colour, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(1.5F, 6.0F).requiresCorrectToolForDrops().sound(sound);
    }

    private static BlockBehaviour.Properties crystal(int light, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).forceSolidOn().noOcclusion().sound(sound).strength(1.0F).lightLevel(s -> light)
                .pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties plant(SoundType sound, int light) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.CRIMSON_NYLIUM).noCollission().instabreak().sound(sound).lightLevel(s -> light).pushReaction(PushReaction.DESTROY);
    }

    private static BlockBehaviour.Properties leaves(MapColor colour) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(0.2F).randomTicks().sound(SoundType.AZALEA_LEAVES).noOcclusion().isValidSpawn((s, l, p, e) -> false)
                .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false).ignitedByLava().pushReaction(PushReaction.DESTROY).isRedstoneConductor((s, l, p) -> false);
    }

    private static RegistryObject<Item> item(String name, Supplier<Item> make) {
        RegistryObject<Item> item = TerraBlocks.ITEMS.register(name, make);
        ITEMS.add(item);
        return item;
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> make) {
        RegistryObject<Block> block = TerraBlocks.BLOCKS.register(name, make);
        item(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    /** Registers the liquid; the static registration of the blocks above runs with it, before the registries are attached to the mod bus. */
    public static void init(IEventBus modBus) {
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
    }

    // ---- kinds of blocks, for the world generation

    /** True for a state of the block; false while the blocks are not registered (unit tests). */
    public static boolean is(BlockState s, RegistryObject<? extends Block> block) {
        return block.isPresent() && s.is(block.get());
    }

    private static Predicate<BlockState> any(List<RegistryObject<? extends Block>> blocks) {
        return s -> {
            for (RegistryObject<? extends Block> b : blocks) if (is(s, b)) return true;
            return false;
        };
    }

    private static final Predicate<BlockState> MATERIALS = any(List.of(CORRODED_ROCK, SOAKED_ROCK, CRUST, MOSS, CRYSTAL, SOLID));
    private static final Predicate<BlockState> FILLINGS = any(List.of(LIQUID_BLOCK, CRYSTAL, SOLID));
    private static final Predicate<BlockState> GROWTHS = any(List.of(CLUSTER, SMALL_SHARDS, SPLINTERS, MOSS_CARPET, MOSS_FRINGE, GRASS, FERN, CUPS, FINGERS, TENDRILS, GIANT_TRUMPETS,
            GIANT_FINGERS, PARASOLS, RIBBONS));
    private static final Predicate<BlockState> GROUND = any(List.of(TURF, SOIL, MOSS, CORRODED_ROCK, SOAKED_ROCK, CRUST, PALESTONE, PALESTONE_RUBBLE));

    /** Any full block the caves put in place of the rock. */
    public static boolean isMaterial(BlockState s) {
        return MATERIALS.test(s);
    }

    /** What the caves put into cave air: open space still. The liquid is not: it lies where its pools hold it. */
    public static boolean isGrowth(BlockState s) {
        return GROWTHS.test(s);
    }

    /** What stands in the open space of the caves as whole blocks: the liquid and the shards. */
    public static boolean isFilling(BlockState s) {
        return FILLINGS.test(s);
    }

    /** What the plants grow on. */
    public static boolean isGround(BlockState s) {
        return GROUND.test(s) || s.is(Blocks.DIRT) || s.is(Blocks.GRASS_BLOCK);
    }
}
