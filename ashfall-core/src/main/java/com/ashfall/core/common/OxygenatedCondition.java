package com.ashfall.core.common;

import com.ashfall.core.registry.AshfallRegistrate;

import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.tterrag.registrate.util.entry.RegistryEntry;
import com.gregtechceu.gtceu.api.machine.trait.recipe.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.condition.RecipeConditionType;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;

import org.jetbrains.annotations.NotNull;

/**
 * Recipe condition: the machine stands in air that can be breathed ({@link Air}). {@code isOxygenated = false} asks for
 * the opposite. After TerraFirmaGreg's {@code OxygenatedCondition} (TerraFirmaGreg-Team/Core-Modern, LGPL-3.0; see
 * CREDITS-textures.md).
 */
public class OxygenatedCondition extends RecipeCondition<OxygenatedCondition> {

    public static final MapCodec<OxygenatedCondition> CODEC = RecordCodecBuilder.mapCodec(instance -> RecipeCondition
            .isReverse(instance)
            .and(Codec.BOOL.fieldOf("isOxygenated").forGetter(condition -> condition.isOxygenated))
            .apply(instance, OxygenatedCondition::new));

    public static final RegistryEntry<RecipeConditionType<?>, RecipeConditionType<OxygenatedCondition>> TYPE =
            AshfallRegistrate.GT.simple("oxygenated", GTRegistries.Keys.RECIPE_CONDITION,
                    () -> new RecipeConditionType<>(OxygenatedCondition::new, OxygenatedCondition.CODEC));

    private final boolean isOxygenated;

    public OxygenatedCondition() {
        super(false);
        this.isOxygenated = true;
    }

    public OxygenatedCondition(boolean isReverse, boolean isOxygenated) {
        super(isReverse);
        this.isOxygenated = isOxygenated;
    }

    /** Loads the class, which registers the condition. */
    public static void init() {}

    @Override
    public RecipeConditionType<OxygenatedCondition> getType() {
        return TYPE.get();
    }

    @Override
    public boolean isOr() {
        return true;
    }

    @Override
    public Component getTooltips() {
        return Component.translatable(isOxygenated ? "ashfall.recipe_condition.oxygenated.true" :
                "ashfall.recipe_condition.oxygenated.false");
    }

    @Override
    protected boolean testCondition(@NotNull GTRecipe recipe, @NotNull RecipeLogic recipeLogic) {
        return isOxygenated == Air.breathable(recipeLogic.getLevel());
    }

    @Override
    public OxygenatedCondition createTemplate() {
        return new OxygenatedCondition();
    }
}
