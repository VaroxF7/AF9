package com.gregtechceu.gtceu.core.mixins.neoforge;

import com.tterrag.registrate.providers.json.BlockStateProvider;
import com.tterrag.registrate.providers.json.ConfiguredModel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(value = BlockStateProvider.ConfiguredModelList.class, remap = false)
public interface ConfiguredModelListAccessor {

    @Accessor("models")
    List<ConfiguredModel> gtceu$getModels();
}
