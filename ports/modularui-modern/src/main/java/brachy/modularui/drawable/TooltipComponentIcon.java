package brachy.modularui.drawable;

import brachy.modularui.api.drawable.IDrawable;
import brachy.modularui.api.drawable.IIcon;
import brachy.modularui.screen.viewport.GuiContext;
import brachy.modularui.theme.WidgetTheme;
import brachy.modularui.widget.sizer.Box;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import org.jetbrains.annotations.Nullable;

public record TooltipComponentIcon(ClientTooltipComponent clientComponent, boolean forceFitInBounds) implements IIcon {

    public TooltipComponentIcon(ClientTooltipComponent clientComponent) {
        this(clientComponent, true);
    }

    public TooltipComponentIcon(TooltipComponent component, boolean forceFitInBounds) {
        this(ClientTooltipComponent.create(component), forceFitInBounds);
    }

    public TooltipComponentIcon(TooltipComponent component) {
        this(ClientTooltipComponent.create(component), true);
    }

    @Override
    public @Nullable IDrawable getWrappedDrawable() {
        return null;
    }

    @Override
    public int getWidth() {
        return clientComponent.getWidth(Minecraft.getInstance().font);
    }

    @Override
    public int getHeight() {
        return clientComponent.getHeight(Minecraft.getInstance().font);
    }

    @Override
    public Box getMargin() {
        return Box.ZERO;
    }

    @OnlyIn(Dist.CLIENT)
    @Override
    public void draw(GuiContext context, int x, int y, int width, int height, WidgetTheme widgetTheme) {
        Font font = context.getFont();
        context.graphicsPose().pushMatrix();

        if (forceFitInBounds) {
            float ratio = 1.0f;
            int compW = clientComponent.getWidth(font);
            int compH = clientComponent.getHeight(font);
            if (width < compW) {
                ratio = (float) width / compW;
            }
            if (height < compH) {
                ratio = Math.min(ratio, (float) height / compH);
            }
            if (!Mth.equal(ratio, 1.0f)) {
                context.graphicsPose().scale(ratio, ratio);
            }
        }
        clientComponent.extractText(context.getGraphics(), font, x, y);
        clientComponent.extractImage(font, x, y, width, height, context.getGraphics());

        context.graphicsPose().popMatrix();
    }
}
