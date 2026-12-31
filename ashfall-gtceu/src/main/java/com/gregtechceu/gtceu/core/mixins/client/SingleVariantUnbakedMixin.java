package com.gregtechceu.gtceu.core.mixins.client;

import com.gregtechceu.gtceu.client.model.GTBlockStateModel;
import com.gregtechceu.gtceu.client.model.GTModelBaking;
import com.gregtechceu.gtceu.client.model.GTUnbakedGeometry;

import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Block states name machine, pipe and other GregTech models like any other model file, but the look of those depends
 * on the block entity, so they can't become the fixed list of quads that the game makes of a normal model.
 */
@Mixin(SingleVariant.Unbaked.class)
public class SingleVariantUnbakedMixin {

    @Shadow
    @Final
    private Variant variant;

    @WrapMethod(method = "bake")
    private BlockStateModel gtceu$bakeDynamicModel(ModelBaker baker, Operation<BlockStateModel> original) {
        ResolvedModel model = baker.getModel(this.variant.modelLocation());
        if (model.getTopGeometry() instanceof GTUnbakedGeometry) {
            return new GTBlockStateModel(GTModelBaking.bake(baker, model, this.variant.modelState().asModelState()));
        }
        return original.call(baker);
    }
}
