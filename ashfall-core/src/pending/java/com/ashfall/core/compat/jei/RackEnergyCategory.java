package com.ashfall.core.compat.jei;

import com.ashfall.core.AshfallCore;
import com.ashfall.core.datacenter.Datacenter;
import com.ashfall.core.datacenter.RackModuleType;

import com.gregtechceu.gtceu.api.GTValues;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * "Server Rack Energy": one page for every rack module with what it draws from the rack's GTCEu power (docs/datacenter.md): the
 * base 1 A of MV every module takes, its own requirement on top, the total in EU/t, and for the Computing Module the overclock
 * scale. EMI shows the page too (it bridges JEI's categories).
 */
public final class RackEnergyCategory implements IRecipeCategory<RackEnergyCategory.Page> {

    /** The page of one module type. */
    public record Page(RackModuleType type) {}

    @SuppressWarnings("removal")
    public static final RecipeType<Page> TYPE = new RecipeType<>(Identifier.fromNamespaceAndPath(AshfallCore.MOD_ID, "rack_energy"), Page.class);

    private static final int WIDTH = 170, HEIGHT = 98;

    private final IDrawable background;
    private final IDrawable icon;

    public RackEnergyCategory(IGuiHelper helper) {
        this.background = helper.createBlankDrawable(WIDTH, HEIGHT);
        this.icon = helper.createDrawableItemStack(Datacenter.stack(RackModuleType.COMPUTING));
    }

    public static List<Page> pages() {
        return java.util.Arrays.stream(RackModuleType.values()).map(Page::new).toList();
    }

    @Override
    public RecipeType<Page> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("ashfall.datacenter.jei.energy.title");
    }

    @Override
    public IDrawable getBackground() {
        return background;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, Page page, IFocusGroup focuses) {
        builder.addSlot(RecipeIngredientRole.CATALYST, 1, 1).addItemStack(Datacenter.stack(page.type()));
    }

    private static String fmt(long n) {
        return NumberFormat.getIntegerInstance(Locale.US).format(n);
    }

    private static String amps(RackModuleType type, int level) {
        return type.amps(level) + " A " + GTValues.VNF[type.tier(level)] + " (" + fmt(type.ownEut(level)) + " EU/t)";
    }

    @Override
    public void draw(Page page, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
        var font = Minecraft.getInstance().font;
        RackModuleType type = page.type();
        graphics.text(font, type.displayName(), 24, 5, 0xFF222222, false);
        int y = 22;
        graphics.text(font, Component.translatable("ashfall.datacenter.jei.energy.base", GTValues.VNF[RackModuleType.BASE_TIER],
                fmt(RackModuleType.BASE_EUT)), 2, y, 0xFF444444, false);
        y += 11;
        graphics.text(font, Component.translatable("ashfall.datacenter.jei.energy.own", amps(type, 0)), 2, y, 0xFF444444, false);
        y += 11;
        graphics.text(font, Component.translatable("ashfall.datacenter.jei.energy.total", fmt(type.totalEut(0))), 2, y,
                0xFF1B5E20, false);
        y += 13;
        if (type.maxOc() > 0) {
            graphics.text(font, Component.translatable("ashfall.datacenter.jei.energy.oc"), 2, y, 0xFF444444, false);
            y += 10;
            for (int level = 1; level <= type.maxOc(); level++) {
                graphics.text(font, Component.translatable("ashfall.datacenter.jei.energy.oc_level", level, amps(type, level),
                        fmt(type.totalEut(level)), type.outputFactor(level)), 2, y, 0xFF555555, false);
                y += 9;
            }
        } else if (type.coProcessors() > 0) {
            graphics.text(font, Component.translatable("ashfall.datacenter.jei.energy.coproc", type.coProcessors()), 2, y,
                    0xFF555555, false);
        }
    }
}
