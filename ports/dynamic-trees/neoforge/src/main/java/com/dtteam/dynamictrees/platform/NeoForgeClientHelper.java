package com.dtteam.dynamictrees.platform;

import com.dtteam.dynamictrees.DynamicTrees;
import com.dtteam.dynamictrees.entity.FallingTreeEntity;
import com.dtteam.dynamictrees.model.entity.FallingTreeEntityModel;
import com.dtteam.dynamictrees.platform.services.IClientHelper;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.lang.reflect.Field;

public class NeoForgeClientHelper implements IClientHelper {

    private static volatile Field ORIGINAL_IMAGE_FIELD;

    private static NativeImage getOriginalImage(SpriteContents contents) throws IllegalAccessException {
        Field f = ORIGINAL_IMAGE_FIELD;
        if (f == null) {
            for (Field candidate : SpriteContents.class.getDeclaredFields()) {
                if (candidate.getType() == NativeImage.class) {
                    candidate.setAccessible(true);
                    f = candidate;
                    ORIGINAL_IMAGE_FIELD = f;
                    break;
                }
            }
        }
        return f != null ? (NativeImage) f.get(contents) : null;
    }

    @Override
    public int getPixelRGBA(TextureAtlasSprite sprite, int x, int y) {
        try {
            NativeImage img = getOriginalImage(sprite.contents());
            if (img == null) {
                return 0;
            }
            return img.getPixel(x, y);
        } catch (Throwable e) {
            DynamicTrees.LOG.warn("Image {} is not allocated.", sprite);
            return 0;
        }
    }

    @Override
    public FallingTreeEntityModel newFallingTreeEntityModel(FallingTreeEntity entity) {
        return new FallingTreeEntityModel(entity);
    }

}
