package com.gregtechceu.gtceu.core.util.extensions;

import com.gregtechceu.gtceu.client.model.FaceLayer;

import net.minecraft.client.resources.model.cuboid.CuboidFace;

import org.jetbrains.annotations.ApiStatus;

public interface BlockElementFaceExt {

    @ApiStatus.Internal
    default CuboidFace gtceu$setFaceLayer(FaceLayer layer) {
        throw new AssertionError("Mixin didn't apply");
    }

    default FaceLayer gtceu$getFaceLayer() {
        throw new AssertionError("Mixin didn't apply");
    }
}
