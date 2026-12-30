package brachy.modularui.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import org.jetbrains.annotations.Nullable;

public class SpriteHelper {

    public static TextureAtlasSprite getSpriteOfBlockState(BlockState blockState, @Nullable Direction facing) {
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(blockState);
        return getBestTexture(model, blockState, facing);
    }

    public static TextureAtlasSprite getBestTexture(BlockStateModel model, @Nullable BlockState blockState,
                                                    @Nullable Direction facing) {
        TextureAtlasSprite sprite = model.particleMaterial() != null ? model.particleMaterial().sprite() : null;
        if (sprite == null) {
            return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS)
                    .getSprite(MissingTextureAtlasSprite.getLocation());
        }
        return sprite;
    }

    public static TextureAtlasSprite getSpriteOfItem(ItemStack item) {
        if (item.getItem() instanceof BlockItem blockItem) {
            return getSpriteOfBlockState(blockItem.getBlock().defaultBlockState(), null);
        }
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS)
                .getSprite(MissingTextureAtlasSprite.getLocation());
    }
}
