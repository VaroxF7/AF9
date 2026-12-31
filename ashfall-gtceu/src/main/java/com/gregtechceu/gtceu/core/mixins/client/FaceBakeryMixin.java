package com.gregtechceu.gtceu.core.mixins.client;

import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.platform.Transparency;
import net.minecraft.client.renderer.texture.SpriteContents;
import com.gregtechceu.gtceu.core.util.extensions.BakedQuadExt;
import com.gregtechceu.gtceu.core.util.extensions.BlockElementFaceExt;

import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.resources.model.cuboid.FaceBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = FaceBakery.class, priority = 1500)
public class FaceBakeryMixin {

    /**
     * Pipe models reach a bit past the edge of their block, and so do their default UVs. The game accepts such UVs for
     * drawing, but not for checking whether the texture has transparent parts.
     */
    @WrapOperation(method = "computeMaterialTransparency",
                   at = @At(value = "INVOKE",
                            target = "Lnet/minecraft/client/renderer/texture/SpriteContents;computeTransparency(FFFF)Lcom/mojang/blaze3d/platform/Transparency;"))
    private static Transparency gtceu$clampUVs(SpriteContents sprite, float minU, float minV, float maxU, float maxV,
                                               Operation<Transparency> original) {
        return original.call(sprite, Math.clamp(minU, 0, 1), Math.clamp(minV, 0, 1),
                Math.clamp(maxU, 0, 1), Math.clamp(maxV, 0, 1));
    }

    @ModifyReturnValue(method = "bakeQuad(Lnet/minecraft/client/resources/model/ModelBaker;Lorg/joml/Vector3fc;Lorg/joml/Vector3fc;Lnet/minecraft/client/resources/model/cuboid/CuboidFace;Lnet/minecraft/client/resources/model/sprite/Material$Baked;Lnet/minecraft/core/Direction;Lnet/minecraft/client/renderer/block/dispatch/ModelState;Lnet/minecraft/client/resources/model/cuboid/CuboidRotation;Lnet/minecraft/core/Direction;I)Lnet/minecraft/client/resources/model/geometry/BakedQuad;",
                       at = @At(value = "RETURN"))
    private static BakedQuad gtceu$addQuadTextureKey(BakedQuad quad, @Local(argsOnly = true) CuboidFace face) {
        BakedQuadExt.setTextureKey(quad, face.texture());
        return BakedQuadExt.setFaceLayer(quad, BlockElementFaceExt.getFaceLayer(face));
    }
}
