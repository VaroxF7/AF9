package novigen;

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

import novigen.api.NovigenApi;
import novigen.block.SandLayerBlock;

/** Blocks and items Novigen adds: sand and red sand layers. */
public final class NovigenBlocks {

    private NovigenBlocks() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, NovigenApi.MOD_ID);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NovigenApi.MOD_ID);

    private static BlockBehaviour.Properties layerProps(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).replaceable().forceSolidOff().strength(0.1F)
                .sound(SoundType.SAND).isViewBlocking((s, l, p) -> s.getValue(SnowLayerBlock.LAYERS) >= 8)
                .pushReaction(PushReaction.DESTROY);
    }

    public static final RegistryObject<Block> SAND_LAYER = BLOCKS.register("sand_layer", () -> new SandLayerBlock(layerProps(MapColor.SAND)));
    public static final RegistryObject<Block> RED_SAND_LAYER = BLOCKS.register("red_sand_layer", () -> new SandLayerBlock(layerProps(MapColor.COLOR_ORANGE)));

    public static final RegistryObject<Item> SAND_LAYER_ITEM = ITEMS.register("sand_layer", () -> new BlockItem(SAND_LAYER.get(), new Item.Properties()));
    public static final RegistryObject<Item> RED_SAND_LAYER_ITEM = ITEMS.register("red_sand_layer", () -> new BlockItem(RED_SAND_LAYER.get(), new Item.Properties()));

    /**
     * The sand layer block with {@code layers} (1..8), or null when the registry is not available (unit tests). The real
     * world and SeedGen resolve it from the same registry, so they agree.
     */
    public static BlockState sandLayer(boolean red, int layers) {
        try {
            RegistryObject<Block> ro = red ? RED_SAND_LAYER : SAND_LAYER;
            if (!ro.isPresent()) return null;
            return ro.get().defaultBlockState().setValue(SnowLayerBlock.LAYERS, Math.max(1, Math.min(8, layers)));
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}
