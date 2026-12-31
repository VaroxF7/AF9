package com.gregtechceu.gtceu.core.mixins.client;

import com.gregtechceu.gtceu.client.model.FaceLayer;
import com.gregtechceu.gtceu.core.util.extensions.BlockElementFaceExt;

import net.minecraft.client.resources.model.cuboid.CuboidFace;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(CuboidFace.class)
public class BlockElementFaceMixin implements BlockElementFaceExt {

    @Unique
    private FaceLayer gtceu$faceLayer = FaceLayer.UNCLASSIFIED;

    @Override
    public CuboidFace gtceu$setFaceLayer(FaceLayer layer) {
        this.gtceu$faceLayer = layer;
        return (CuboidFace) (Object) this;
    }

    @Override
    public FaceLayer gtceu$getFaceLayer() {
        return this.gtceu$faceLayer;
    }
}
