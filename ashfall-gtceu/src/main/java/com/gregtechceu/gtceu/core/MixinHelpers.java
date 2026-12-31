package com.gregtechceu.gtceu.core;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.worldgen.GTOreDefinition;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockfluid.BedrockFluidDefinition;
import com.gregtechceu.gtceu.api.data.worldgen.bedrockore.BedrockOreDefinition;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorage;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.api.registry.registrate.GTClientFluidTypeExtensions;

import net.minecraft.core.*;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

import org.jetbrains.annotations.ApiStatus;

import java.util.function.Consumer;

@SuppressWarnings("deprecation")
@ApiStatus.Internal
public class MixinHelpers {



    public static void addFluidTexture(Material material, FluidStorage.FluidEntry value) {
        IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(value.getFluid().get());
        if (extensions instanceof GTClientFluidTypeExtensions gtExtensions && value.getBuilder() != null) {
            value.getBuilder().determineTextures(material, value.getKey());

            gtExtensions.setFlowingTexture(value.getBuilder().flowing());
            gtExtensions.setStillTexture(value.getBuilder().still());
        }
    }

}
