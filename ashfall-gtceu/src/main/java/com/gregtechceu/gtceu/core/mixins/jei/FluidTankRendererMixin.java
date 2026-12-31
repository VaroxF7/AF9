package com.gregtechceu.gtceu.core.mixins.jei;

import net.minecraft.client.renderer.pipeline.RenderPipelines;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.fluids.FluidStack;

import mezz.jei.library.render.FluidTankRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = FluidTankRenderer.class, remap = false)
public class FluidTankRendererMixin {

    @Shadow
    @Final
    private int width;
    @Shadow
    @Final
    private int height;

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/lang/Object;II)V",
            at = @At("TAIL"),
            remap = false)
    private void gtceu$drawFreezingIndicator(GuiGraphicsExtractor graphics, Object ingredient, int x, int y, CallbackInfo ci) {
        if (!(ingredient instanceof FluidStack stack) || stack.isEmpty() || width < 6 || height < 6) return;
        var fluid = stack.getFluid();
        var material = ChemicalHelper.getMaterial(fluid);
        if (material == null || !material.requiresMetalFreezing() ||
                !stack.is(material.getFluid(FluidStorageKeys.LIQUID)))
            return;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + width - 5, y);
        graphics.pose().scale(0.75f, 0.75f);
        graphics.blit(RenderPipelines.GUI_TEXTURED, GTCEu.id("textures/gui/fluid_overlay/flame.png"), 0, 0, 0, 0, 8, 8, 8, 8);
        graphics.pose().popMatrix();
    }
}
