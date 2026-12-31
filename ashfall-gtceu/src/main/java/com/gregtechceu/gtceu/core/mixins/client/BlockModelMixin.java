package com.gregtechceu.gtceu.core.mixins.client;

import com.gregtechceu.gtceu.core.util.extensions.BlockElementFaceExt;

import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.cuboid.CuboidModelElement;
import net.minecraft.client.resources.model.cuboid.CuboidFace;
import net.minecraft.client.renderer.block.model.BlockModel;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlockModel.class, priority = 1500)
public class BlockModelMixin {

    @ModifyReturnValue(method = "bakeFace", at = @At(value = "RETURN"))
    private static BakedQuad gtceu$addQuadTextureKeyBlock(BakedQuad quad, CuboidModelElement part, CuboidFace face) {
        return quad.gtceu$setTextureKey(face.texture())
                .gtceu$setFaceLayer(((BlockElementFaceExt) (Object) face).gtceu$getFaceLayer());
    }
}
