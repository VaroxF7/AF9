package novigen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.registries.RegistryObject;
import novigen.block.WildPlantBlock;

/**
 * Blocks of the Ice Caverns (huge ice halls deep under snowy land, {@link novigen.worldgen.NovigenIceCaverns}): glowing ice crystals that grow
 * from floors, ceilings and walls (a cluster like vanilla's amethyst, with its own light and textures) and two frost plants that grow on ice,
 * snow and rock. Written for Novigen; the textures are drawn by {@code tools/gen_ice_cave_assets.py}.
 */
public final class NovigenIceCaveBlocks {

    private NovigenIceCaveBlocks() {}

    /** Glowing blue crystals: light 10, brittle, grow on any sturdy face. */
    public static final RegistryObject<Block> GLOW_CRYSTAL = NovigenBlocks.BLOCKS.register("glow_ice_crystal", () -> new AmethystClusterBlock(7, 3,
            BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).forceSolidOn().noOcclusion().randomTicks().sound(SoundType.AMETHYST_CLUSTER)
                    .strength(1.5F).lightLevel(s -> 10).pushReaction(PushReaction.DESTROY)));
    /** A fainter, smaller cluster (light 6) that fills the gaps between the big ones. */
    public static final RegistryObject<Block> SMALL_CRYSTAL = NovigenBlocks.BLOCKS.register("small_glow_ice_crystal", () -> new AmethystClusterBlock(4, 3,
            BlockBehaviour.Properties.of().mapColor(MapColor.DIAMOND).forceSolidOn().noOcclusion().randomTicks().sound(SoundType.SMALL_AMETHYST_BUD)
                    .strength(1.0F).lightLevel(s -> 6).pushReaction(PushReaction.DESTROY)));
    /** A fern of frost that grows on snow, ice and rock; no light. */
    public static final RegistryObject<Block> FROST_FERN = NovigenBlocks.BLOCKS.register("frost_fern", () -> new IcePlant(plant(0), 13.0D));
    /** Small glowing bells (light 5) on thin stalks. */
    public static final RegistryObject<Block> GLIMMERBELL = NovigenBlocks.BLOCKS.register("glimmerbell", () -> new IcePlant(plant(5), 11.0D));

    public static final RegistryObject<Item> GLOW_CRYSTAL_ITEM = item("glow_ice_crystal", GLOW_CRYSTAL);
    public static final RegistryObject<Item> SMALL_CRYSTAL_ITEM = item("small_glow_ice_crystal", SMALL_CRYSTAL);
    public static final RegistryObject<Item> FROST_FERN_ITEM = item("frost_fern", FROST_FERN);
    public static final RegistryObject<Item> GLIMMERBELL_ITEM = item("glimmerbell", GLIMMERBELL);

    private static BlockBehaviour.Properties plant(int light) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.ICE).noCollission().instabreak().sound(SoundType.GLASS).lightLevel(s -> light)
                .pushReaction(PushReaction.DESTROY).offsetType(BlockBehaviour.OffsetType.XZ);
    }

    private static RegistryObject<Item> item(String name, RegistryObject<Block> block) {
        return NovigenBlocks.ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    /** Forces the static registration above; call before the registries are attached to the mod bus. */
    public static void init() {}

    /** A cave plant that grows on any sturdy top face (ice, snow, stone), not only on soil. */
    public static final class IcePlant extends WildPlantBlock {
        public IcePlant(Properties properties, double height) {
            super(properties, height);
        }

        @Override
        protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
            return state.isFaceSturdy(level, pos, Direction.UP);
        }

        @Override
        public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
            BlockPos below = pos.below();
            return mayPlaceOn(level.getBlockState(below), level, below);
        }
    }
}
