package com.gregtechceu.gtceu.client.renderer.item.decorator;

import com.gregtechceu.gtceu.common.data.item.GTDataComponents;
import com.gregtechceu.gtceu.common.item.LampBlockItem;
import com.gregtechceu.gtceu.common.mui.GTGuiTextures;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.IItemDecorator;

import brachy.modularui.drawable.GuiDraw;
import org.jetbrains.annotations.NotNull;

@OnlyIn(Dist.CLIENT)
public class GTLampItemOverlayRenderer implements IItemDecorator {

    public static final GTLampItemOverlayRenderer INSTANCE = new GTLampItemOverlayRenderer();

    private GTLampItemOverlayRenderer() {}

    @Override
    public void extractMainDecorations(@NotNull GuiGraphicsExtractor graphics, @NotNull Font font,
                          ItemStack stack, int xPosition, int yPosition) {
        LampBlockItem.LampData lampData = stack.get(GTDataComponents.LAMP_DATA);
        if (lampData == null) {
            return;
        }
        if (lampData.lit() && lampData.bloom()) {
            return;
        }

        if (!lampData.bloom()) {
            var texture = GTGuiTextures.LAMP_NO_BLOOM;
            GuiDraw.drawTexture(graphics, texture.location, xPosition, yPosition, xPosition + 16,
                    yPosition + 16, texture.u0, texture.v0,
                    texture.u1, texture.v1);
        }

        if (!lampData.lit()) {
            var texture = GTGuiTextures.LAMP_NO_LIGHT;
            GuiDraw.drawTexture(graphics, texture.location, xPosition, yPosition, xPosition + 16,
                    yPosition + 16, texture.u0, texture.v0,
                    texture.u1, texture.v1);
        }
    }
}
