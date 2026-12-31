package com.gregtechceu.gtceu.data;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.registry.GTRegistries;

import com.tterrag.registrate.providers.ProviderType;
import com.tterrag.registrate.providers.RegistrateTagsProvider;

// Custom registrate data provider types
public class GTProviderTypes {

    // spotless:off
    public static final ProviderType<RegistrateTagsProvider.Impl<Material>> MATERIAL_TAGS = ProviderType
            .registerTag("tags/material", "materials", GTRegistries.Keys.MATERIAL);

    public static final ProviderType<RegistrateTagsProvider.Impl<TagPrefix>> TAG_PREFIX_TAGS = ProviderType
            .registerTag("tags/tag_prefix", "tag_prefixes", GTRegistries.Keys.TAG_PREFIX);

    // spotless:on
}
