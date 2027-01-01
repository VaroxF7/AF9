package com.ashfall.core.ui;

import com.gregtechceu.gtceu.GTCEu;

/** GregTech's own pictures for Ashfall's pages. */
public final class GuiTextures {

    public static final IGuiTexture BACKGROUND = nine("base/background", 16, 16, 4);
    public static final IGuiTexture BACKGROUND_INVERSE = nine("base/background_inverse", 16, 16, 4);
    public static final IGuiTexture DISPLAY = nine("base/display", 182, 117, 4);
    public static final IGuiTexture BUTTON = nine("widget/button", 18, 18, 2);
    public static final ResourceTexture SLOT = image("base/slot");
    public static final ResourceTexture FLUID_SLOT = image("base/fluid_slot");
    public static final ResourceTexture DATA_ORB_OVERLAY = image("overlay/data_orb_overlay");
    public static final ResourceTexture PROGRESS_BAR_ARROW = image("progress_bar/progress_bar_arrow");

    private GuiTextures() {}

    private static ResourceTexture image(String name) {
        return new ResourceTexture(GTCEu.MOD_ID + ":textures/gui/" + name + ".png");
    }

    private static IGuiTexture nine(String name, int width, int height, int border) {
        return new NineSliceTexture(GTCEu.id("textures/gui/" + name + ".png"), width, height, border);
    }
}
