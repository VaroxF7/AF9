package com.gregtechceu.gtceu.api.recipe;

import org.jetbrains.annotations.NotNull;
import java.util.List;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.api.capability.IElectricItem;
import com.gregtechceu.gtceu.api.item.datacomponents.SimpleEnergyContent;
import com.gregtechceu.gtceu.common.data.item.GTDataComponents;
import com.gregtechceu.gtceu.utils.codec.GTStreamCodecUtils;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import lombok.Getter;
import org.jetbrains.annotations.NotNullByDefault;

@NotNullByDefault
public class ShapedEnergyTransferRecipe extends ShapedRecipe {

    // spotless:off
    public static final MapCodec<ShapedEnergyTransferRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Recipe.CommonInfo.MAP_CODEC.forGetter(recipe -> recipe.commonInfo),
            CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(recipe -> recipe.bookInfo),
            ShapedRecipePattern.MAP_CODEC.forGetter(recipe -> recipe.pattern),
            Ingredient.CODEC.fieldOf("chargeIngredient").forGetter(ShapedEnergyTransferRecipe::getChargeIngredient),
            Codec.BOOL.fieldOf("overrideCharge").forGetter(ShapedEnergyTransferRecipe::isOverrideCharge),
            Codec.BOOL.fieldOf("transferMaxCharge").forGetter(ShapedEnergyTransferRecipe::isTransferMaxCharge),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(recipe -> recipe.result)
    ).apply(instance, ShapedEnergyTransferRecipe::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShapedEnergyTransferRecipe> STREAM_CODEC = GTStreamCodecUtils.composite(
            Recipe.CommonInfo.STREAM_CODEC, recipe -> recipe.commonInfo,
            CraftingRecipe.CraftingBookInfo.STREAM_CODEC, recipe -> recipe.bookInfo,
            ShapedRecipePattern.STREAM_CODEC, recipe -> recipe.pattern,
            Ingredient.CONTENTS_STREAM_CODEC, ShapedEnergyTransferRecipe::getChargeIngredient,
            ByteBufCodecs.BOOL, ShapedEnergyTransferRecipe::isOverrideCharge,
            ByteBufCodecs.BOOL, ShapedEnergyTransferRecipe::isTransferMaxCharge,
            ItemStackTemplate.STREAM_CODEC, recipe -> recipe.result,
            ShapedEnergyTransferRecipe::new);
    public static final RecipeSerializer<ShapedEnergyTransferRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);
    // spotless:on

    private final ItemStackTemplate result;

    @Getter
    private final Ingredient chargeIngredient;
    @Getter
    private final boolean transferMaxCharge;
    @Getter
    private final boolean overrideCharge;

    public ShapedEnergyTransferRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo,
                              ShapedRecipePattern pattern,
                                      Ingredient chargeIngredient, boolean overrideCharge, boolean transferMaxCharge,
                                      ItemStackTemplate result) {
        super(commonInfo, bookInfo, pattern, result);
        this.result = result;
        this.chargeIngredient = chargeIngredient;
        this.transferMaxCharge = transferMaxCharge;
        this.overrideCharge = overrideCharge;
    }

    @Override
    public ItemStack assemble(CraftingInput craftingContainer) {
        ItemStack resultStack = super.assemble(craftingContainer);
        for (int i = 0; i < craftingContainer.size(); i++) {
            ItemStack stack = craftingContainer.getItem(i);
            // compares only the item type, the charge of the ingredient does not matter
            if (stack.isEmpty() || chargeIngredient.items().noneMatch(stack::is)) continue;
            if (transferCharge(stack, resultStack)) return resultStack;
        }
        return resultStack;
    }

    private static boolean transferCharge(ItemStack from, ItemStack to) {
        IElectricItem electricItem = GTCapabilityHelper.getElectricItem(from);
        if (electricItem == null) return false;
        to.set(GTDataComponents.ENERGY_CONTENT,
                new SimpleEnergyContent(electricItem.getMaxCharge(), electricItem.getCharge()));
        return true;
    }

    /**
     * The result as recipe viewers should show it.
     */
    public ItemStack getDisplayResult() {
        ItemStack resultStack = this.result.create();
        for (var charge : chargeIngredient.items().toList()) {
            if (transferCharge(new ItemStack(charge), resultStack)) break;
        }
        return resultStack;
    }

    @Override
    public List<RecipeDisplay> display() {
        return List.of(new ShapedCraftingRecipeDisplay(
                getWidth(), getHeight(),
                this.pattern.ingredients().stream()
                        .map(e -> e.map(Ingredient::display).orElse(SlotDisplay.Empty.INSTANCE)).toList(),
                new SlotDisplay.ItemStackSlotDisplay(ItemStackTemplate.fromNonEmptyStack(getDisplayResult())),
                new SlotDisplay.ItemSlotDisplay(Items.CRAFTING_TABLE)));
    }

    @SuppressWarnings("unchecked")
    @Override
    public @NotNull RecipeSerializer<ShapedRecipe> getSerializer() {
        return (RecipeSerializer<ShapedRecipe>) (RecipeSerializer<?>) SERIALIZER;
    }
}
