package com.gregtechceu.gtceu.core.mixins.client;

import com.gregtechceu.gtceu.client.model.FaceLayer;
import com.gregtechceu.gtceu.core.util.extensions.BakedQuadExt;

import net.minecraft.client.resources.model.geometry.BakedQuad;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BakedQuad.class)
public class BakedQuadMixin implements BakedQuadExt {

    @Unique
    private @Nullable String gtceu$textureKey;
    @Unique
    private @Nullable FaceLayer gtceu$faceLayer;

    @Override
    public void gtceu$setTextureKey(@Nullable String key) {
        this.gtceu$textureKey = key;
    }

    @Override
    public @Nullable String gtceu$getTextureKey() {
        return this.gtceu$textureKey;
    }

    @Override
    public void gtceu$setFaceLayer(FaceLayer layer) {
        this.gtceu$faceLayer = layer;
    }

    @Override
    public FaceLayer gtceu$getFaceLayer() {
        return this.gtceu$faceLayer == null ? FaceLayer.UNCLASSIFIED : this.gtceu$faceLayer;
    }
}
