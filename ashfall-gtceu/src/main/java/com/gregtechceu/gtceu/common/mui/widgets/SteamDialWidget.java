package com.gregtechceu.gtceu.common.mui.widgets;


import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

import brachy.modularui.api.drawable.IDrawable;
import brachy.modularui.drawable.UITexture;
import brachy.modularui.screen.viewport.GuiContext;
import brachy.modularui.theme.WidgetTheme;
import brachy.modularui.utils.MUIRenderTypes;
import brachy.modularui.value.sync.DoubleSyncValue;
import lombok.Setter;
import lombok.experimental.Accessors;

@Accessors(chain = true)
public class SteamDialWidget implements IDrawable {

    private final DoubleSyncValue progress;
    @Setter
    private float minAngle;
    @Setter
    private float maxAngle;
    @Setter
    private int color;
    private float lastAngle = Float.NaN;
    @Setter
    private UITexture texture;

    public SteamDialWidget(DoubleSyncValue progress) {
        this.progress = progress;
    }

    @Override
    public void draw(GuiContext context, int x, int y, int width, int height, WidgetTheme widgetTheme) {
        GuiGraphicsExtractor graphics = context.getGraphics();

        float halfH = height / 2.0f;

        final float progressPercent = Math.clamp(progress.getFloatValue(), 0.0f, 1.0f);
        final float angle = Mth.lerp(progressPercent, this.minAngle, this.maxAngle);

        if (Float.isNaN(lastAngle)) {
            lastAngle = angle;
        } else {
            lastAngle = (lastAngle + angle) / 2.0f;
        }
        final float lastAngleF = lastAngle;

        final float sinAngle = Mth.sin(-lastAngleF);
        final float cosAngle = Mth.cos(-lastAngleF);

        // the four corners in winding order: tip, one side, back, other side
        final float reach = Math.max(width, halfH);
        if (texture == null) {
            MUIRenderTypes.submitColoredQuads(graphics, x - reach, y - reach, x + reach, y + reach, (buffer, pose) -> {
                buffer.addVertexWith2DPose(pose, x + width * cosAngle, y + width * sinAngle).setColor(color);
                buffer.addVertexWith2DPose(pose, x + halfH * sinAngle, y - halfH * cosAngle).setColor(color);
                buffer.addVertexWith2DPose(pose, x - halfH * cosAngle, y - halfH * sinAngle).setColor(color);
                buffer.addVertexWith2DPose(pose, x - halfH * sinAngle, y + halfH * cosAngle).setColor(color);
            });
        } else {
            MUIRenderTypes.submitTexturedQuads(graphics, texture.location, x - reach, y - reach, x + reach, y + reach,
                    (buffer, pose) -> {
                        buffer.addVertexWith2DPose(pose, x + width * cosAngle, y + width * sinAngle)
                                .setUv(0.0f, 0.0f).setColor(color);
                        buffer.addVertexWith2DPose(pose, x + halfH * sinAngle, y - halfH * cosAngle)
                                .setUv(1.0f, 0.0f).setColor(color);
                        buffer.addVertexWith2DPose(pose, x - halfH * cosAngle, y - halfH * sinAngle)
                                .setUv(1.0f, 1.0f).setColor(color);
                        buffer.addVertexWith2DPose(pose, x - halfH * sinAngle, y + halfH * cosAngle)
                                .setUv(0.0f, 1.0f).setColor(color);
                    });
        }
    }
}
