package com.ashfall.terrain.client;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.FogEnvironment;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSource;
import org.jspecify.annotations.Nullable;
import org.joml.Vector4f;

import com.ashfall.terrain.TerraRibbenBlocks;
import com.ashfall.terrain.api.TerraApi;

/** What the Ribben liquid looks like: its two pictures, and the thick red fog inside it. The pictures are see-through, so the game draws it as such by itself. */
final class RibbenLiquidLook implements IClientFluidExtensions {

    private RibbenLiquidLook() {}

    static void register(IEventBus modBus) {
        modBus.addListener((RegisterFluidModelsEvent event) -> {
            event.register(TerraRibbenBlocks.LIQUID.get(), new FluidModel.Unbaked(picture("still"), picture("flow"), null, (FluidTintSource) null));
        });
        modBus.addListener((RegisterClientExtensionsEvent event) ->
                event.registerFluid(new RibbenLiquidLook(), TerraRibbenBlocks.LIQUID.get()));
    }

    private static Material picture(String name) {
        return new Material(Identifier.fromNamespaceAndPath(TerraApi.MOD_ID, "block/ribben/ribben_lites_" + name));
    }

    @Override
    public void modifyFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, Vector4f colour) {
        colour.set(0.36F, 0.035F, 0.07F, 1.0F);
    }

    @Override
    public void modifyFogRender(Camera camera, @Nullable FogEnvironment environment, float renderDistance, float partialTick, FogData fog) {
        fog.environmentalStart = -4.0F;
        fog.environmentalEnd = 18.0F;
    }
}
