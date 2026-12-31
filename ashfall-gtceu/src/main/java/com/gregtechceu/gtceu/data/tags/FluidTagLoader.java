package com.gregtechceu.gtceu.data.tags;

import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import net.minecraft.world.level.material.Fluid;

import com.tterrag.registrate.providers.RegistrateTagsProvider;

import static com.gregtechceu.gtceu.data.tags.GTTagAppender.tag;

public class FluidTagLoader {

    public static void init(RegistrateTagsProvider<Fluid> provider) {
        tag(provider, CustomTags.LIGHTER_FLUIDS).add(GTMaterials.Butane.getFluid(), GTMaterials.Propane.getFluid());
        tag(provider, CustomTags.FREEZABLE_FLUIDS);
        tag(provider, CustomTags.HPCA_COOLANTS).add(GTMaterials.PCBCoolant.getFluid());

        tag(provider, CustomTags.MOLTEN_FLUIDS).addTag(CustomTags.FREEZABLE_FLUIDS);
    }
}
