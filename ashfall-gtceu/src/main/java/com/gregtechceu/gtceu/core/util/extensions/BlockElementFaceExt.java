package com.gregtechceu.gtceu.core.util.extensions;

import com.gregtechceu.gtceu.client.model.FaceLayer;

import net.minecraft.client.resources.model.cuboid.CuboidFace;

import org.jetbrains.annotations.ApiStatus;

/** The {@link FaceLayer} a model file gives to one face of an element. */
public interface BlockElementFaceExt {

    @ApiStatus.Internal
    void gtceu$setFaceLayer(FaceLayer layer);

    @ApiStatus.Internal
    FaceLayer gtceu$getFaceLayer();

    static FaceLayer getFaceLayer(CuboidFace face) {
        return ((BlockElementFaceExt) (Object) face).gtceu$getFaceLayer();
    }

    static CuboidFace setFaceLayer(CuboidFace face, FaceLayer layer) {
        ((BlockElementFaceExt) (Object) face).gtceu$setFaceLayer(layer);
        return face;
    }
}
