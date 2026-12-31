package com.gregtechceu.gtceu.data.tags;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import com.tterrag.registrate.providers.RegistrateTagsProvider;

import static com.gregtechceu.gtceu.data.tags.GTTagAppender.tag;

public class TagPrefixTagLoader {

    public static void init(RegistrateTagsProvider<TagPrefix> provider) {
        tag(provider, CustomTags.INHALATION_TRIGGER_PREFIXES)
                .add(TagPrefix.dust.value(),
                        TagPrefix.dustSmall.value(),
                        TagPrefix.dustTiny.value(),
                        TagPrefix.dustPure.value(),
                        TagPrefix.dustImpure.value());

        tag(provider, CustomTags.SKIN_CONTACT_TRIGGER_PREFIXES)
                .add(TagPrefix.dust.value(),
                        TagPrefix.dustSmall.value(),
                        TagPrefix.dustTiny.value());
    }
}
