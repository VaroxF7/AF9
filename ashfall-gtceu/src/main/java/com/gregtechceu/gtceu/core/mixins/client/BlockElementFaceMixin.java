package com.gregtechceu.gtceu.core.mixins.client;

import com.gregtechceu.gtceu.client.model.FaceLayer;
import com.gregtechceu.gtceu.core.util.extensions.BlockElementFaceExt;

import net.minecraft.client.resources.model.cuboid.CuboidFace;

import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(CuboidFace.class)
public class BlockElementFaceMixin implements BlockElementFaceExt {

    @Unique
    private @Nullable FaceLayer gtceu$faceLayer;

    @Override
    public void gtceu$setFaceLayer(FaceLayer layer) {
        this.gtceu$faceLayer = layer;
    }

    @Override
    public FaceLayer gtceu$getFaceLayer() {
        return this.gtceu$faceLayer == null ? FaceLayer.UNCLASSIFIED : this.gtceu$faceLayer;
    }
}
