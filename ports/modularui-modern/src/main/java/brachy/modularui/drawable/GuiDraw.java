package brachy.modularui.drawable;

import net.minecraft.client.gui.Font;
import brachy.modularui.api.drawable.IRichTextBuilder;
import brachy.modularui.drawable.text.TextRenderer;
import brachy.modularui.screen.event.RichTooltipEvent;
import brachy.modularui.screen.viewport.GuiContext;
import brachy.modularui.screen.viewport.ModularGuiContext;
import brachy.modularui.utils.Alignment;
import brachy.modularui.utils.Color;
import brachy.modularui.utils.FluidTextureType;
import brachy.modularui.utils.MUIRenderTypes;
import brachy.modularui.utils.RectangleF;
import brachy.modularui.utils.math.NumberFormat;
import brachy.modularui.widget.sizer.Area;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;
import java.util.function.BiConsumer;

import static brachy.modularui.drawable.UITexture.GUI_TEXTURE_ID_CONVERTER;
import static net.minecraft.util.Mth.HALF_PI;
import static net.minecraft.util.Mth.TWO_PI;

public class GuiDraw {

    private static final TextRenderer textRenderer = new TextRenderer();

    public static void drawRect(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h, int color) {
        drawRect(graphics, x0, y0, w, h, color, color, color, color);
    }

    public static void drawHorizontalGradientRect(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h,
                                                  int colorLeft, int colorRight) {
        drawRect(graphics, x0, y0, w, h, colorLeft, colorRight, colorLeft, colorRight);
    }

    public static void drawVerticalGradientRect(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h,
                                                int colorTop, int colorBottom) {
        drawRect(graphics, x0, y0, w, h, colorTop, colorTop, colorBottom, colorBottom);
    }

    public static void drawRect(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h,
                                int colorTL, int colorTR, int colorBL, int colorBR) {
        float x1 = x0 + w, y1 = y0 + h;
        MUIRenderTypes.submitColoredQuads(graphics, x0, y0, x1, y1, (buffer, pose) -> {
            buffer.addVertexWith2DPose(pose, x0, y0).setColor(colorTL);
            buffer.addVertexWith2DPose(pose, x0, y1).setColor(colorBL);
            buffer.addVertexWith2DPose(pose, x1, y1).setColor(colorBR);
            buffer.addVertexWith2DPose(pose, x1, y0).setColor(colorTR);
        });
    }

    public static void drawRectRaw(VertexConsumer buffer, Matrix3x2fc pose, float x0, float y0, float x1, float y1,
                                   int color) {
        buffer.addVertexWith2DPose(pose, x0, y0).setColor(color);
        buffer.addVertexWith2DPose(pose, x0, y1).setColor(color);
        buffer.addVertexWith2DPose(pose, x1, y1).setColor(color);
        buffer.addVertexWith2DPose(pose, x1, y0).setColor(color);
    }

    public static void drawRectRaw(VertexConsumer buffer, Matrix3x2fc pose, float x0, float y0, float x1, float y1,
                                   int r, int g, int b, int a) {
        int color = Color.argb(r, g, b, a);
        drawRectRaw(buffer, pose, x0, y0, x1, y1, color);
    }

    public static void drawCircle(GuiGraphicsExtractor graphics, float x0, float y0, float diameter, int color,
                                  int segments) {
        drawEllipse(graphics, x0, y0, diameter, diameter, color, color, segments);
    }

    public static void drawCircle(GuiGraphicsExtractor graphics, float x0, float y0, float diameter,
                                  int centerColor, int outerColor, int segments) {
        drawEllipse(graphics, x0, y0, diameter, diameter, centerColor, outerColor, segments);
    }

    public static void drawEllipse(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h,
                                   int color, int segments) {
        drawEllipse(graphics, x0, y0, w, h, color, color, segments);
    }

    public static void drawEllipse(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h,
                                   int centerColor, int outerColor, int segments) {
        float cx = x0 + w / 2f, cy = y0 + h / 2f;
        float rx = w / 2f, ry = h / 2f;
        float incr = TWO_PI / segments;
        MUIRenderTypes.submitColoredQuads(graphics, x0, y0, x0 + w, y0 + h, (buffer, pose) -> {
            for (int i = 0; i < segments; i++) {
                float a0 = incr * i;
                float a1 = incr * (i + 1);
                float px0 = Mth.sin(a0) * rx + cx;
                float py0 = Mth.cos(a0) * ry + cy;
                float px1 = Mth.sin(a1) * rx + cx;
                float py1 = Mth.cos(a1) * ry + cy;
                buffer.addVertexWith2DPose(pose, cx, cy).setColor(centerColor);
                buffer.addVertexWith2DPose(pose, px0, py0).setColor(outerColor);
                buffer.addVertexWith2DPose(pose, px1, py1).setColor(outerColor);
                buffer.addVertexWith2DPose(pose, px1, py1).setColor(outerColor);
            }
        });
    }

    public static void drawRoundedRect(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h, int color,
                                       int cornerRadius, int segments) {
        drawRoundedRect(graphics, x0, y0, w, h, color, color, color, color, cornerRadius, segments);
    }

    public static void drawVerticalGradientRoundedRect(GuiGraphicsExtractor graphics, float x0, float y0, float w,
                                                       float h, int colorTop, int colorBottom, int cornerRadius,
                                                       int segments) {
        drawRoundedRect(graphics, x0, y0, w, h, colorTop, colorTop, colorBottom, colorBottom, cornerRadius, segments);
    }

    public static void drawHorizontalGradientRoundedRect(GuiGraphicsExtractor graphics, float x0, float y0, float w,
                                                         float h, int colorLeft, int colorRight, int cornerRadius,
                                                         int segments) {
        drawRoundedRect(graphics, x0, y0, w, h, colorLeft, colorRight, colorLeft, colorRight, cornerRadius, segments);
    }

    public static void drawRoundedRect(GuiGraphicsExtractor graphics, float x0, float y0, float w, float h,
                                       int colorTL, int colorTR, int colorBL, int colorBR,
                                       int cornerRadius, int segments) {
        float x1 = x0 + w, y1 = y0 + h;
        float cx = x0 + w / 2f, cy = y0 + h / 2f;
        int centerColor = Color.average(colorBL, colorBR, colorTR, colorTL);
        int totalPts = 4 * (segments + 1);
        float[] px = new float[totalPts];
        float[] py = new float[totalPts];
        int[] pc = new int[totalPts];
        int idx = 0;

        // bottom-left arc
        for (int i = 0; i <= segments; i++) {
            float a = HALF_PI / segments * i;
            px[idx] = x0 + cornerRadius - Mth.cos(a) * cornerRadius;
            py[idx] = y1 - cornerRadius + Mth.sin(a) * cornerRadius;
            pc[idx++] = colorBL;
        }
        // bottom-right arc
        for (int i = 0; i <= segments; i++) {
            float a = HALF_PI / segments * i;
            px[idx] = x1 - cornerRadius + Mth.sin(a) * cornerRadius;
            py[idx] = y1 - cornerRadius + Mth.cos(a) * cornerRadius;
            pc[idx++] = colorBR;
        }
        // top-right arc
        for (int i = 0; i <= segments; i++) {
            float a = HALF_PI / segments * i;
            px[idx] = x1 - cornerRadius + Mth.cos(a) * cornerRadius;
            py[idx] = y0 + cornerRadius - Mth.sin(a) * cornerRadius;
            pc[idx++] = colorTR;
        }
        // top-left arc
        for (int i = 0; i <= segments; i++) {
            float a = HALF_PI / segments * i;
            px[idx] = x0 + cornerRadius - Mth.sin(a) * cornerRadius;
            py[idx] = y0 + cornerRadius - Mth.cos(a) * cornerRadius;
            pc[idx++] = colorTL;
        }

        final int count = idx;
        MUIRenderTypes.submitColoredQuads(graphics, x0, y0, x1, y1, (buffer, pose) -> {
            for (int i = 0; i < count; i++) {
                int next = (i + 1) % count;
                buffer.addVertexWith2DPose(pose, cx, cy).setColor(centerColor);
                buffer.addVertexWith2DPose(pose, px[i], py[i]).setColor(pc[i]);
                buffer.addVertexWith2DPose(pose, px[next], py[next]).setColor(pc[next]);
                buffer.addVertexWith2DPose(pose, px[next], py[next]).setColor(pc[next]);
            }
        });
    }

    public static boolean isGuiAtlasSprite(Identifier location) {
        if (!GUI_TEXTURE_ID_CONVERTER.matches(location)) return false;
        Identifier spriteId = GUI_TEXTURE_ID_CONVERTER.fileToId(location);
        TextureAtlasSprite sprite = GuiSpriteManager.getInstance().getSprite(spriteId);
        return !sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation());
    }

    private static ResolvedTexture resolveTexture(Identifier location, float u0, float v0, float u1, float v1) {
        // textures made by code are not files of the GUI atlas
        if (!GUI_TEXTURE_ID_CONVERTER.matches(location)) return new ResolvedTexture(location, u0, v0, u1, v1);
        Identifier spriteId = GUI_TEXTURE_ID_CONVERTER.fileToId(location);
        TextureAtlasSprite sprite = GuiSpriteManager.getInstance().getSprite(spriteId);
        if (!sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
            return new ResolvedTexture(sprite.atlasLocation(),
                    sprite.getU(u0), sprite.getV(v0), sprite.getU(u1), sprite.getV(v1));
        }
        return new ResolvedTexture(location, u0, v0, u1, v1);
    }

    private record ResolvedTexture(Identifier atlasOrFile, float u0, float v0, float u1, float v1) {}

    public static RectangleF setupTexture(Identifier location, float u0, float v0, float u1, float v1) {
        ResolvedTexture resolved = resolveTexture(location, u0, v0, u1, v1);
        return new RectangleF(resolved.u0(), resolved.v0(), resolved.u1(), resolved.v1());
    }

    public static void drawTexture(GuiGraphicsExtractor graphics, Identifier location, float x, float y, float w, float h,
                                   int u, int v, int textureWidth, int textureHeight) {
        float tw = 1F / textureWidth;
        float th = 1F / textureHeight;
        drawTexture(graphics, location, x, y, x + w, y + h, u * tw, v * th, (u + w) * tw, (v + h) * th, true);
    }

    public static void drawTexture(GuiGraphicsExtractor graphics, Identifier location, float x0, float y0, float x1,
                                   float y1, float u0, float v0, float u1, float v1) {
        drawTexture(graphics, location, x0, y0, x1, y1, u0, v0, u1, v1, true);
    }

    public static void drawTexture(GuiGraphicsExtractor graphics, Identifier location, float x0, float y0, float x1,
                                   float y1, float u0, float v0, float u1, float v1, boolean withBlend) {
        ResolvedTexture resolved = resolveTexture(location, u0, v0, u1, v1);
        int tint = Color.getGlColor();
        MUIRenderTypes.submitTexturedQuads(graphics, resolved.atlasOrFile(), x0, y0, x1, y1, (buffer, pose) -> {
            drawTextureQuad(pose, buffer, x0, y0, x1, y1, resolved.u0(), resolved.v0(), resolved.u1(), resolved.v1(),
                    tint);
        });
    }

    public static void drawTextureQuad(Matrix3x2fc pose, VertexConsumer buffer, float x0, float y0, float x1, float y1,
                                       float u0, float v0, float u1, float v1, int color) {
        buffer.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(color);
        buffer.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(color);
        buffer.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(color);
        buffer.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(color);
    }

    public static void drawTiledTexture(GuiGraphicsExtractor graphics, Identifier location, float x, float y, float w,
                                        float h, int u, int v, int tileWidth, int tileHeight, int textureWidth,
                                        int textureHeight, float z) {
        float wRatio = 1f / textureWidth;
        float hRatio = 1f / textureHeight;
        drawTiledTexture(graphics, location, x, y, w, h, u * wRatio, v * hRatio,
                (u + tileWidth) * wRatio, (v + tileHeight) * hRatio, tileWidth, tileHeight, z);
    }

    public static void drawTiledTexture(GuiGraphicsExtractor graphics, Identifier location, float x, float y, float w,
                                        float h, float u0, float v0, float u1, float v1,
                                        int tileWidth, int tileHeight, float z) {
        if (w <= 0 || h <= 0 || tileWidth <= 0 || tileHeight <= 0) return;
        ResolvedTexture resolved = resolveTexture(location, u0, v0, u1, v1);
        int tint = Color.getGlColor();
        drawTiledTextureRaw(graphics, resolved.atlasOrFile(), x, y, w, h,
                resolved.u0(), resolved.v0(), resolved.u1(), resolved.v1(), tileWidth, tileHeight, tint);
    }

    private static void drawTiledTextureRaw(GuiGraphicsExtractor graphics, Identifier atlasOrFile,
                                            float x, float y, float w, float h,
                                            float u0, float v0, float u1, float v1,
                                            int tileWidth, int tileHeight, int tint) {
        int countX = (((int) w - 1) / tileWidth) + 1;
        int countY = (((int) h - 1) / tileHeight) + 1;
        float fillerX = w - (countX - 1) * tileWidth;
        float fillerY = h - (countY - 1) * tileHeight;
        float fillerU = u0 + (u1 - u0) * fillerX / tileWidth;
        float fillerV = v0 + (v1 - v0) * fillerY / tileHeight;

        MUIRenderTypes.submitTexturedQuads(graphics, atlasOrFile, x, y, x + w, y + h, (buffer, pose) -> {
            for (int i = 0, c = countX * countY; i < c; i++) {
                int ix = i % countX;
                int iy = i / countX;
                float xx = x + ix * tileWidth;
                float yy = y + iy * tileHeight;
                float xw = tileWidth, yh = tileHeight, uEnd = u1, vEnd = v1;
                if (ix == countX - 1) {
                    xw = fillerX;
                    uEnd = fillerU;
                }
                if (iy == countY - 1) {
                    yh = fillerY;
                    vEnd = fillerV;
                }
                drawTextureQuad(pose, buffer, xx, yy, xx + xw, yy + yh, u0, v0, uEnd, vEnd, tint);
            }
        });
    }

    public static <T extends Entity> void drawEntity(GuiGraphicsExtractor graphics, T entity,
                                                     float x, float y, float w, float h, float z,
                                                     @Nullable BiConsumer<GuiGraphicsExtractor, T> preDraw,
                                                     @Nullable BiConsumer<GuiGraphicsExtractor, T> postDraw) {
        drawEntityLookingAtAngle(graphics, entity, x, y, w, h, z, 0.0f, 0.0f, preDraw, postDraw);
    }

    public static <T extends Entity> void drawEntityLookingAtMouse(GuiGraphicsExtractor graphics, T entity,
                                                                   float x, float y, float w, float h, float z,
                                                                   int mouseX, int mouseY,
                                                                   @Nullable BiConsumer<GuiGraphicsExtractor, T> preDraw,
                                                                   @Nullable BiConsumer<GuiGraphicsExtractor, T> postDraw) {
        float xAngle = (float) Math.atan((x + w / 2 - mouseX) / h);
        float yAngle = (float) Math.atan((y + h / 2 - mouseY) / h);
        drawEntityLookingAtAngle(graphics, entity, x, y, w, h, z, xAngle, yAngle, preDraw, postDraw);
    }

    public static <T extends Entity> void drawEntityLookingAtAngle(GuiGraphicsExtractor graphics, T entity,
                                                                   float x, float y, float w, float h, float z,
                                                                   float xAngle, float yAngle,
                                                                   @Nullable BiConsumer<GuiGraphicsExtractor, T> preDraw,
                                                                   @Nullable BiConsumer<GuiGraphicsExtractor, T> postDraw) {
        if (preDraw != null) preDraw.accept(graphics, entity);
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        EntityRenderer<? super Entity, ?> renderer = dispatcher.getRenderer(entity);
        EntityRenderState renderState = renderer.createRenderState(entity, 1.0F);
        renderState.shadowPieces.clear();
        renderState.outlineColor = 0;
        if (renderState instanceof LivingEntityRenderState living) {
            living.boundingBoxWidth = living.boundingBoxWidth / living.scale;
            living.boundingBoxHeight = living.boundingBoxHeight / living.scale;
            living.eyeHeight = living.eyeHeight / living.scale;
            living.scale = 1.0F;
        }
        float scale = Math.min(h / Math.max(0.1f, entity.getBbHeight()), w / Math.max(0.1f, entity.getBbWidth()));
        EntityPortraitWidget.renderEntityInInventoryFollowsAngle(graphics,
                (int) x, (int) y, (int) (x + w), (int) (y + h), scale, 0.0625F, xAngle, yAngle, renderState);
        if (postDraw != null) postDraw.accept(graphics, entity);
    }

    public static void drawItem(GuiGraphicsExtractor graphics, ItemStack item, int x, int y, float width, float height,
                                int z) {
        if (item.isEmpty()) return;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(width / 16f, height / 16f);
        graphics.item(item, 0, 0);
        graphics.itemDecorations(Minecraft.getInstance().font, item, 0, 0);
        graphics.pose().popMatrix();
    }

    public static void drawFluidTexture(GuiGraphicsExtractor graphics, FluidStack content,
                                        float x0, float y0, float width, float height, float z) {
        if (content == null || content.isEmpty()) {
            return;
        }
        Fluid fluid = content.getFluid();
        TextureAtlasSprite sprite = FluidTextureType.STILL.map(content);
        FluidModel model = Minecraft.getInstance().getModelManager().getFluidStateModelSet()
                .get(fluid.defaultFluidState());
        int fluidColor = 0xFFFFFFFF;
        if (model.fluidTintSource() != null) {
            fluidColor = model.fluidTintSource().color(fluid.defaultFluidState());
            if (Color.getAlpha(fluidColor) == 0) {
                fluidColor = Color.withAlpha(fluidColor, 0xFF);
            }
        }
        drawTiledTextureRaw(graphics, sprite.atlasLocation(), x0, y0, width, height,
                sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(),
                sprite.contents().width(), sprite.contents().height(), fluidColor);
    }

    public static void drawStandardSlotAmountText(GuiContext context, int amount, String format, Area area,
                                                  float z) {
        drawAmountText(context.getMuiContext(), amount, format, 0, 0, area.width, area.height, Alignment.BottomRight,
                z);
    }

    public static void drawAmountText(ModularGuiContext context, int amount, String format,
                                      int x, int y, int width, int height, Alignment alignment, float z) {
        if (amount <= 1) return;
        String amountText = NumberFormat.AMOUNT_TEXT.format(amount);
        if (format != null) {
            amountText = format + amountText;
        }
        drawScaledAlignedTextInBox(context, amountText, x, y, width, height, alignment, 1f, z);
    }

    public static void drawScaledAlignedTextInBox(ModularGuiContext context, String amountText,
                                                  int x, int y, int width, int height, Alignment alignment) {
        drawScaledAlignedTextInBox(context, amountText, x, y, width, height, alignment, 1f, 0.0f);
    }

    public static void drawScaledAlignedTextInBox(ModularGuiContext context, String amountText,
                                                  int x, int y, int width, int height,
                                                  Alignment alignment, float maxScale, float z) {
        if (amountText == null || amountText.isEmpty()) return;
        textRenderer.setShadow(true);
        textRenderer.setScale(1f);
        textRenderer.setColor(Color.WHITE.main);
        textRenderer.setAlignment(alignment, width, height);
        textRenderer.setPos(x, y);
        textRenderer.setHardWrapOnBorder(false);
        if (amountText.length() > 2 && width > 16) {
            textRenderer.setSimulate(true);
            textRenderer.draw(context.getGraphics(), amountText);
            textRenderer.setSimulate(false);
            textRenderer.setScale(Math.min(maxScale, width / textRenderer.getLastWidth()));
        }
        textRenderer.draw(context.getGraphics(), amountText);
        textRenderer.setHardWrapOnBorder(true);
    }

    public static void drawSprite(GuiGraphicsExtractor graphics, TextureAtlasSprite sprite, float x0, float y0, float w,
                                  float h) {
        int tint = Color.getGlColor();
        MUIRenderTypes.submitTexturedQuads(graphics, sprite.atlasLocation(), x0, y0, x0 + w, y0 + h, (buffer, pose) -> {
            drawTextureQuad(pose, buffer, x0, y0, x0 + w, y0 + h,
                    sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(), tint);
        });
    }

    public static void drawTiledSprite(GuiGraphicsExtractor graphics, TextureAtlasSprite sprite, float x0, float y0,
                                       float w, float h) {
        drawTiledTextureRaw(graphics, sprite.atlasLocation(), x0, y0, w, h,
                sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(),
                sprite.contents().width(), sprite.contents().height(), Color.getGlColor());
    }

    public static void drawOutlineCenter(GuiGraphicsExtractor graphics, int x, int y, int offset, int color) {
        drawOutlineCenter(graphics, x, y, offset, color, 1);
    }

    public static void drawOutlineCenter(GuiGraphicsExtractor graphics, int x, int y, int offset, int color,
                                         int border) {
        drawOutline(graphics, x - offset, y - offset, x + offset, y + offset, color, border);
    }

    public static void drawOutline(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int color) {
        drawOutline(graphics, left, top, right, bottom, color, 1);
    }

    public static void drawOutline(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom,
                                   int color, int border) {
        graphics.fill(left, top, left + border, bottom, color);
        graphics.fill(right - border, top, right, bottom, color);
        graphics.fill(left + border, top, right - border, top + border, color);
        graphics.fill(left + border, bottom - border, right - border, bottom, color);
    }

    private static void drawBorderLTRB(GuiGraphicsExtractor graphics, float left, float top, float right, float bottom,
                                       float border, int color, boolean outside) {
        if (outside) {
            left -= border;
            top -= border;
            right += border;
            bottom += border;
        }
        final float x0 = left, y0 = top, x1 = right, y1 = bottom, d = border;
        MUIRenderTypes.submitColoredQuads(graphics, x0, y0, x1, y1, (buffer, pose) -> {
            drawRectRaw(buffer, pose, x0, y0, x1, y0 + d, color);
            drawRectRaw(buffer, pose, x0, y1 - d, x1, y1, color);
            drawRectRaw(buffer, pose, x0, y0 + d, x0 + d, y1 - d, color);
            drawRectRaw(buffer, pose, x1 - d, y0 + d, x1, y1 - d, color);
        });
    }

    public static void drawBorderOutsideLTRB(GuiGraphicsExtractor graphics, float left, float top, float right,
                                             float bottom, int color) {
        drawBorderLTRB(graphics, left, top, right, bottom, 1, color, true);
    }

    public static void drawBorderOutsideLTRB(GuiGraphicsExtractor graphics, float left, float top, float right,
                                             float bottom, float border, int color) {
        drawBorderLTRB(graphics, left, top, right, bottom, border, color, true);
    }

    public static void drawBorderInsideLTRB(GuiGraphicsExtractor graphics, float left, float top, float right,
                                            float bottom, int color) {
        drawBorderLTRB(graphics, left, top, right, bottom, 1, color, false);
    }

    public static void drawBorderInsideLTRB(GuiGraphicsExtractor graphics, float left, float top, float right,
                                            float bottom, float border, int color) {
        drawBorderLTRB(graphics, left, top, right, bottom, border, color, false);
    }

    private static void drawBorderXYWH(GuiGraphicsExtractor graphics, float x, float y, float w, float h, float border,
                                       int color, boolean outside) {
        drawBorderLTRB(graphics, x, y, x + w, y + h, border, color, outside);
    }

    public static void drawBorderOutsideXYWH(GuiGraphicsExtractor graphics, float x, float y, float w, float h,
                                             float border, int color) {
        drawBorderXYWH(graphics, x, y, w, h, border, color, true);
    }

    public static void drawBorderOutsideXYWH(GuiGraphicsExtractor graphics, float x, float y, float w, float h,
                                             int color) {
        drawBorderXYWH(graphics, x, y, w, h, 1, color, true);
    }

    public static void drawBorderInsideXYWH(GuiGraphicsExtractor graphics, float x, float y, float w, float h,
                                            float border, int color) {
        drawBorderXYWH(graphics, x, y, w, h, border, color, false);
    }

    public static void drawBorderInsideXYWH(GuiGraphicsExtractor graphics, float x, float y, float w, float h,
                                            int color) {
        drawBorderXYWH(graphics, x, y, w, h, 1, color, false);
    }

    public static void drawDropShadow(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int oX, int oY,
                                      int opaque, int shadow) {
        float x1 = x + w, y1 = y + h;
        MUIRenderTypes.submitColoredQuads(graphics, x - oX, y - oY, x1 + oX, y1 + oY, (buffer, pose) -> {
            // opaque part
            drawRectRaw(buffer, pose, x, y, x1, y1, opaque);
            // top shadow
            buffer.addVertexWith2DPose(pose, x - oX, y - oY).setColor(shadow);
            buffer.addVertexWith2DPose(pose, x, y).setColor(opaque);
            buffer.addVertexWith2DPose(pose, x1, y).setColor(opaque);
            buffer.addVertexWith2DPose(pose, x1 + oX, y - oY).setColor(shadow);
            // bottom shadow
            buffer.addVertexWith2DPose(pose, x, y1).setColor(opaque);
            buffer.addVertexWith2DPose(pose, x - oX, y1 + oY).setColor(shadow);
            buffer.addVertexWith2DPose(pose, x1 + oX, y1 + oY).setColor(shadow);
            buffer.addVertexWith2DPose(pose, x1, y1).setColor(opaque);
            // left shadow
            buffer.addVertexWith2DPose(pose, x - oX, y - oY).setColor(shadow);
            buffer.addVertexWith2DPose(pose, x - oX, y1 + oY).setColor(shadow);
            buffer.addVertexWith2DPose(pose, x, y1).setColor(opaque);
            buffer.addVertexWith2DPose(pose, x, y).setColor(opaque);
            // right shadow
            buffer.addVertexWith2DPose(pose, x1, y).setColor(opaque);
            buffer.addVertexWith2DPose(pose, x1, y1).setColor(opaque);
            buffer.addVertexWith2DPose(pose, x1 + oX, y1 + oY).setColor(shadow);
            buffer.addVertexWith2DPose(pose, x1 + oX, y - oY).setColor(shadow);
        });
    }

    public static void drawDropCircleShadow(GuiGraphicsExtractor graphics, int x, int y, int radius, int segments,
                                            int opaque, int shadow) {
        MUIRenderTypes.submitColoredQuads(graphics, x - radius, y - radius, x + radius, y + radius, (buffer, pose) -> {
            for (int i = 0; i < segments; i++) {
                float a0 = i / (float) segments * TWO_PI - HALF_PI;
                float a1 = (i + 1) / (float) segments * TWO_PI - HALF_PI;
                buffer.addVertexWith2DPose(pose, x, y).setColor(opaque);
                buffer.addVertexWith2DPose(pose, x - Mth.cos(a0) * radius, y + Mth.sin(a0) * radius).setColor(shadow);
                buffer.addVertexWith2DPose(pose, x - Mth.cos(a1) * radius, y + Mth.sin(a1) * radius).setColor(shadow);
                buffer.addVertexWith2DPose(pose, x - Mth.cos(a1) * radius, y + Mth.sin(a1) * radius).setColor(shadow);
            }
        });
    }

    public static void drawDropCircleShadow(GuiGraphicsExtractor graphics, int x, int y, int radius, int offset,
                                            int segments, int opaque, int shadow) {
        if (offset >= radius) {
            drawDropCircleShadow(graphics, x, y, radius, segments, opaque, shadow);
            return;
        }
        MUIRenderTypes.submitColoredQuads(graphics, x - radius, y - radius, x + radius, y + radius, (buffer, pose) -> {
            for (int i = 0; i < segments; i++) {
                float a0 = i / (float) segments * TWO_PI - HALF_PI;
                float a1 = (i + 1) / (float) segments * TWO_PI - HALF_PI;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                // inner opaque fan slice
                buffer.addVertexWith2DPose(pose, x, y).setColor(opaque);
                buffer.addVertexWith2DPose(pose, x - c0 * offset, y + s0 * offset).setColor(opaque);
                buffer.addVertexWith2DPose(pose, x - c1 * offset, y + s1 * offset).setColor(opaque);
                buffer.addVertexWith2DPose(pose, x - c1 * offset, y + s1 * offset).setColor(opaque);
                // outer gradient ring quad
                buffer.addVertexWith2DPose(pose, x - c1 * offset, y + s1 * offset).setColor(opaque);
                buffer.addVertexWith2DPose(pose, x - c0 * offset, y + s0 * offset).setColor(opaque);
                buffer.addVertexWith2DPose(pose, x - c0 * radius, y + s0 * radius).setColor(shadow);
                buffer.addVertexWith2DPose(pose, x - c1 * radius, y + s1 * radius).setColor(shadow);
            }
        });
    }

    public static void drawBorder(GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color,
                                  float border) {
        drawBorderLTRB(graphics, x, y, x + width, y + height, border, color, false);
    }

    /**
     * Draws text at a position which is not necessarily a whole gui pixel.
     */
    public static void drawTextPrecise(GuiGraphicsExtractor graphics, Font font, FormattedCharSequence text,
                                       float x, float y, int color, boolean shadow) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.text(font, text, 0, 0, color, shadow);
        graphics.pose().popMatrix();
    }

    public static void drawText(GuiGraphicsExtractor graphics, String text, float x, float y,
                                float scale, int color, boolean shadow) {
        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        float sf = 1 / scale;
        graphics.text(Minecraft.getInstance().font, text, Math.round(x * sf), Math.round(y * sf), color, shadow);
        graphics.pose().popMatrix();
    }

    public static void drawText(GuiGraphicsExtractor graphics, Component text, float x, float y, float scale,
                                int color, boolean shadow) {
        drawText(graphics, text.getVisualOrderText(), x, y, scale, color, shadow);
    }

    public static void drawText(GuiGraphicsExtractor graphics, FormattedCharSequence text, float x, float y, float scale,
                                int color, boolean shadow) {
        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        float sf = 1 / scale;
        graphics.text(Minecraft.getInstance().font, text, Math.round(x * sf), Math.round(y * sf), color, shadow);
        graphics.pose().popMatrix();
    }

    @SuppressWarnings("UnstableApiUsage")
    public static void drawTooltipBackground(GuiContext context, ItemStack stack, List<ClientTooltipComponent> lines,
                                             int x, int y, int textWidth, int height,
                                             @Nullable IRichTextBuilder<?> tooltip) {
        GuiGraphicsExtractor graphics = context.getGraphics();

        int backgroundTop = 0xF0100010;
        int backgroundBottom = backgroundTop;
        int borderColorStart = 0x505000FF;
        int borderColorEnd = (borderColorStart & 0xFEFEFE) >> 1 | borderColorStart & 0xFF000000;

        if (tooltip != null) {
            RichTooltipEvent.Color colorEvent = new RichTooltipEvent.Color(stack, graphics, x, y, context.getFont(),
                    backgroundTop, borderColorStart, borderColorEnd, lines, tooltip);
            NeoForge.EVENT_BUS.post(colorEvent);
            backgroundTop = colorEvent.getBackgroundStart();
            backgroundBottom = colorEvent.getBackgroundEnd();
            borderColorStart = colorEvent.getBorderStart();
            borderColorEnd = colorEvent.getBorderEnd();
        }

        drawVerticalGradientRect(graphics, x - 3, y - 4, textWidth + 6, 1, backgroundTop, backgroundTop);
        drawVerticalGradientRect(graphics, x - 3, y + height + 3, textWidth + 6, 1, backgroundBottom, backgroundBottom);
        drawVerticalGradientRect(graphics, x - 3, y - 3, textWidth + 6, height + 6, backgroundTop, backgroundBottom);
        drawVerticalGradientRect(graphics, x - 4, y - 3, 1, height + 6, backgroundTop, backgroundBottom);
        drawVerticalGradientRect(graphics, x + textWidth + 3, y - 3, 1, height + 6, backgroundTop, backgroundBottom);

        drawVerticalGradientRect(graphics, x - 3, y - 2, 1, height + 4, borderColorStart, borderColorEnd);
        drawVerticalGradientRect(graphics, x + textWidth + 2, y - 2, 1, height + 4, borderColorStart, borderColorEnd);
        drawVerticalGradientRect(graphics, x - 3, y - 3, textWidth + 6, 1, borderColorStart, borderColorStart);
        drawVerticalGradientRect(graphics, x - 3, y + height + 2, textWidth + 6, 1, borderColorEnd, borderColorEnd);
    }
}
