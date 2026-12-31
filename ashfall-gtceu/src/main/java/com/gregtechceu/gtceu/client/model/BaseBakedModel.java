package com.gregtechceu.gtceu.client.model;

import com.gregtechceu.gtceu.client.util.RenderUtil;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

public abstract class BaseBakedModel implements BakedModel {

    public BaseBakedModel() {}

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return RenderUtil.getMissingBlockSprite();
    }
}
