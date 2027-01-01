package com.gregtechceu.gtceu.api.registry.registrate;

import net.neoforged.neoforge.client.fluid.FluidTintSources;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.renderer.block.FluidModel;
import com.gregtechceu.gtceu.client.renderer.fluid.InvertedFluidRenderer;
import com.gregtechceu.gtceu.GTCEu;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.extensions.common.IClientFluidExtensions;

/**
 * Client side behavior shared by all material fluids. Textures and colors are part of the fluid's model instead.
 */
public final class GTClientFluidExtensions implements IClientFluidExtensions {

    public static final Identifier FLUID_SCREEN_OVERLAY = GTCEu.id("textures/misc/fluid_screen_overlay.png");
    public static final GTClientFluidExtensions INSTANCE = new GTClientFluidExtensions();

    private GTClientFluidExtensions() {}

    /**
     * @param color the ARGB tint of the textures
     */
    public static FluidModel.Unbaked createModel(Identifier stillTexture, Identifier flowingTexture, int color) {
        return new FluidModel.Unbaked(new Material(stillTexture), new Material(flowingTexture), null,
                FluidTintSources.constant(color), InvertedFluidRenderer.INSTANCE);
    }

    @Override
    public Identifier getRenderOverlayTexture(Minecraft minecraft) {
        return FLUID_SCREEN_OVERLAY;
    }
}
