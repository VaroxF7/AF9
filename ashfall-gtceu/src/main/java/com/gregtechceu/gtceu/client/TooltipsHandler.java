package com.gregtechceu.gtceu.client;

import com.gregtechceu.gtceu.api.fluids.FluidProperties;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import net.minecraft.world.item.BlockItem;
import com.gregtechceu.gtceu.api.block.IBlockTooltip;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.HazardProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.fluids.FluidConstants;
import com.gregtechceu.gtceu.api.fluids.GTFluid;
import com.gregtechceu.gtceu.api.fluids.MaterialFluidState;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;
import com.gregtechceu.gtceu.common.data.GTFluids;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.item.GTDataComponents;
import com.gregtechceu.gtceu.common.fluid.potion.PotionFluidHelper;
import com.gregtechceu.gtceu.common.item.datacomponents.FormatStringList;
import com.gregtechceu.gtceu.utils.GTStringUtils;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.gregtechceu.gtceu.utils.GlobalPosWithRot;
import com.gregtechceu.gtceu.utils.lang.FormattingUtil;
import com.gregtechceu.gtceu.utils.lang.GTCommonComponents;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.common.util.AttributeTooltipContext;
import net.neoforged.neoforge.fluids.FluidStack;

import com.mojang.datafixers.util.Either;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

@OnlyIn(Dist.CLIENT)
public class TooltipsHandler {

    public static void appendTooltips(ItemStack stack, TooltipFlag flag, List<Component> tooltips,
                                      Item.TooltipContext context) {
        // Lines from the item's block
        if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof IBlockTooltip block) {
            List<Component> lines = new ArrayList<>();
            block.appendHoverText(stack, context, lines, flag);
            tooltips.addAll(1, lines);
        }

        // Formula
        var materialEntry = ChemicalHelper.getMaterialEntry(stack.getItem());
        if (materialEntry != null) {
            var formula = materialEntry.material().getChemicalFormula();
            if (!formula.isEmpty()) {
                tooltips.add(1, Component.literal(formula).withStyle(ChatFormatting.YELLOW));
            }
        }

        // Make the advanced tooltips (durability, item registry name, component info) be displayed after the tooltips GT adds
        Component advancedComponents = null;
        Component advancedItemRegistryKey = null;
        Component advancedDurability = null;

        if (flag.isAdvanced()) {
            if (!stack.getComponents().isEmpty()) {
                advancedComponents = tooltips.removeLast();
            }
            advancedItemRegistryKey = tooltips.removeLast();
            if (stack.isDamaged()) {
                advancedDurability = tooltips.removeLast();
            }
        }

        if (stack.getItem() instanceof BucketItem bucket) {
            var fluid = bucket.content;
            if (fluid != Fluids.EMPTY) {
                appendFluidTooltips(new FluidStack(fluid, FluidInstance.BUCKET_VOLUME), tooltips::add, flag, context);
            }
        } else if (stack.is(Items.MILK_BUCKET)) {
            appendFluidTooltips(GTMaterials.Milk.getFluid(FluidInstance.BUCKET_VOLUME), tooltips::add, flag, context);
        }

        Either<Material, MaterialEntry> material = HazardProperty.getValidHazardMaterial(stack);
        if (material != null) {
            GTUtil.appendHazardTooltips(material.map(UnaryOperator.identity(), MaterialEntry::material), tooltips);
        }

        if (advancedDurability != null) tooltips.add(advancedDurability);
        if (advancedItemRegistryKey != null) tooltips.add(advancedItemRegistryKey);
        if (advancedComponents != null) tooltips.add(advancedComponents);
    }

    public static void appendAttributeTooltips(ItemStack stack, Consumer<Component> tooltips, AttributeTooltipContext context) {
        stack.addToTooltip(GTDataComponents.BINDING_DATA, context, context.tooltipDisplay(), tooltips, context.flag());
        stack.addToTooltip(GTDataComponents.COMPUTER_MONITOR_CONFIG, context, context.tooltipDisplay(), tooltips, context.flag());

        if (stack.has(GTDataComponents.MONITOR_TARGET)) {
            GlobalPosWithRot target = stack.get(GTDataComponents.MONITOR_TARGET);
            BlockPos pos = target.pos();
            tooltips.accept(Component.translatable(
                    "tooltip.gtceu.wireless_transmitter_bind",
                    Component.literal("" + pos.getX()).withStyle(ChatFormatting.GOLD),
                    Component.literal("" + pos.getY()).withStyle(ChatFormatting.GOLD),
                    Component.literal("" + pos.getZ()).withStyle(ChatFormatting.GOLD),
                    Component.translatable("gtceu.direction.tooltip." + target.side().getName())
                            .withStyle(ChatFormatting.DARK_PURPLE),
                    Component.translatable(target.dimension().identifier().toLanguageKey(Level.TRANSLATION_PREFIX))
                            .withStyle(ChatFormatting.DARK_PURPLE)));
        }
        if (!stack.has(GTDataComponents.RESEARCH_ITEM) && stack.has(GTDataComponents.DATA_COPY_POS)) {
            BlockPos pos = stack.get(GTDataComponents.DATA_COPY_POS);
            tooltips.accept(Component.translatable("gui.gtceu.machine.pattern_buffer.proxy_bind",
                    Component.literal("" + pos.getX()).withStyle(ChatFormatting.LIGHT_PURPLE),
                    Component.literal("" + pos.getY()).withStyle(ChatFormatting.LIGHT_PURPLE),
                    Component.literal("" + pos.getZ()).withStyle(ChatFormatting.LIGHT_PURPLE)));
        }
        if (stack.has(GTDataComponents.COMPUTER_MONITOR_DATA)) {
            FormatStringList list = stack.getOrDefault(GTDataComponents.COMPUTER_MONITOR_DATA, FormatStringList.EMPTY);
            tooltips.accept(Component.translatable("tooltip.gtceu.computer_monitor_data",
                    GTStringUtils.toCompactedComponent(list.lines())));
        }
        if (!stack.has(GTDataComponents.DATA_COPY_POS)) {
            stack.addToTooltip(GTDataComponents.RESEARCH_ITEM, context, context.tooltipDisplay(), tooltips, context.flag());
        }
    }

    public static void appendFluidTooltips(FluidStack fluidStack, Consumer<Component> tooltips, TooltipFlag flag,
                                           Item.TooltipContext context) {
        Fluid fluid = fluidStack.getFluid();
        int amount = fluidStack.getAmount();

        if (fluid == GTFluids.POTION.get()) {
            if (fluidStack.is(FluidTags.WATER)) {
                return;
            }
            PotionFluidHelper.addPotionTooltip(fluidStack, tooltips, context);
            return;
        }

        var material = ChemicalHelper.getMaterial(fluid);
        if (material != null) {
            if (material.requiresMetalFreezing() && fluid == material.getFluid(FluidStorageKeys.LIQUID)) {
                tooltips.accept(Component.translatable("gtceu.material.fluid_requires_metal_freezing")
                        .withStyle(ChatFormatting.GOLD));
            }
            var formula = material.getChemicalFormula();
            if (formula != null && !formula.isEmpty()) {
                tooltips.accept(Component.literal(formula).withStyle(ChatFormatting.YELLOW));
            }

            if (material.hasProperty(PropertyKey.INGOT)) {
                if (GTUtil.isShiftDown() && amount >= GTValues.L) {
                    long ingots = amount / GTValues.L;
                    long remainder = amount % GTValues.L;
                    String fluidAmount = String.format(" %,d mB = %,d * %d mB", amount, ingots, GTValues.L);
                    if (remainder != 0) {
                        fluidAmount += String.format(" + %d mB", remainder);
                    }
                    tooltips.accept(GTCommonComponents.FLUID_AMOUNT.copy().withStyle(ChatFormatting.GRAY)
                            .append(Component.literal(fluidAmount)));
                }
            }
        }

        if (fluid instanceof GTFluid attributedFluid) {
            MaterialFluidState state = attributedFluid.getState();
            tooltips.accept(Component.translatable(state.getTranslationKey()).withStyle(ChatFormatting.GREEN));
            attributedFluid.getAttributes().forEach(a -> a.appendFluidTooltips(tooltips));
        } else {
            String key = "gtceu.material.fluid_state." + (FluidProperties.isLighterThanAir(fluid) ? "gas" : "liquid");
            tooltips.accept(Component.translatable(key));
        }

        tooltips.accept(Component.translatable("gtceu.material.fluid_property.temperature",
                FormattingUtil.formatTemperature(FluidProperties.getTemperature(fluidStack))).withStyle(ChatFormatting.RED));
        if (FluidProperties.getTemperature(fluidStack) < FluidConstants.CRYOGENIC_FLUID_THRESHOLD) {
            tooltips.accept(
                    Component.translatable("gtceu.material.fluid_property.cryogenic").withStyle(ChatFormatting.AQUA));
        }
    }
}
