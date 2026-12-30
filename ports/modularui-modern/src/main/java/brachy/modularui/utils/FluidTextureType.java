package brachy.modularui.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.fluids.FluidStack;

public enum FluidTextureType {

    STILL,
    FLOWING,
    OVERLAY;

    private static final Identifier WATER_STILL = Identifier.withDefaultNamespace("block/water_still");

    public TextureAtlasSprite map(Fluid fluid) {
        return map(fluid.defaultFluidState());
    }

    public TextureAtlasSprite map(FluidStack fluidStack) {
        return map(fluidStack.getFluid().defaultFluidState());
    }

    public TextureAtlasSprite map(FluidState state) {
        FluidModel model = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state);
        TextureAtlasSprite sprite = switch (this) {
            case STILL -> model.stillMaterial() != null ? model.stillMaterial().sprite() : null;
            case FLOWING -> model.flowingMaterial() != null ? model.flowingMaterial().sprite() : null;
            case OVERLAY -> model.overlayMaterial() != null ? model.overlayMaterial().sprite() :
                    (model.stillMaterial() != null ? model.stillMaterial().sprite() : null);
        };
        if (sprite == null) {
            return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(WATER_STILL);
        }
        return sprite;
    }
}
