package com.gregtechceu.gtceu.data.tags;

import net.minecraft.world.entity.EntityTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import net.minecraft.world.entity.EntityType;

import com.tterrag.registrate.providers.RegistrateTagsProvider;

import static com.gregtechceu.gtceu.data.tags.GTTagAppender.tag;

public class EntityTypeTagLoader {

    public static void init(RegistrateTagsProvider<EntityType<?>> provider) {
        tag(provider, CustomTags.HEAT_IMMUNE)
                .add(EntityTypes.BLAZE, EntityTypes.MAGMA_CUBE)
                .add(EntityTypes.WITHER_SKELETON, EntityTypes.WITHER);
        tag(provider, CustomTags.FREEZE_IMMUNE)
                .add(EntityTypes.STRAY, EntityTypes.POLAR_BEAR)
                .add(EntityTypes.SNOW_GOLEM, EntityTypes.WITHER);
        tag(provider, CustomTags.CHEMICAL_IMMUNE)
                .add(EntityTypes.SKELETON, EntityTypes.STRAY, EntityTypes.BOGGED);
        tag(provider, CustomTags.IRON_GOLEMS).add(EntityTypes.IRON_GOLEM);
        tag(provider, CustomTags.SPIDERS)
                .add(EntityTypes.SPIDER, EntityTypes.CAVE_SPIDER);
    }
}
