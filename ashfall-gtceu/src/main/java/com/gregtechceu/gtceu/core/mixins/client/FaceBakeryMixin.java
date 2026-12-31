package com.gregtechceu.gtceu.core.mixins.client;

import com.gregtechceu.gtceu.core.util.extensions.BlockElementFaceExt;

import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FaceBakery.class, priority = 1500)
public class FaceBakeryMixin {

    @ModifyReturnValue(method = "bakeQuad", at = @At(value = "RETURN"))
    private BakedQuad gtceu$addQuadTextureKey(BakedQuad quad, Vector3f posFrom, Vector3f posTo, CuboidFace face) {
        return quad.gtceu$setTextureKey(face.texture())
                .gtceu$setFaceLayer(((BlockElementFaceExt) (Object) face).gtceu$getFaceLayer());
    }
}
