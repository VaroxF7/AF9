package brachy.modularui.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.function.BiConsumer;

/**
 * Blaze3D / Vulkan-native MC 26.4 GUI pipeline and {@link GuiElementRenderState} helpers.
 */
@OnlyIn(Dist.CLIENT)
public final class MUIRenderTypes {

    private MUIRenderTypes() {}

    public static GuiPipeline guiColored() {
        return GuiPipeline.DEFAULT;
    }

    public static GuiPipeline guiTextured() {
        return GuiPipeline.TEXTURED;
    }

    public static TextureSetup textureSetup(Identifier textureLocation) {
        var texture = Minecraft.getInstance().getTextureManager().getTexture(textureLocation);
        return TextureSetup.singleTexture(texture.textureView(), texture.sampler());
    }

    public static void submitColoredQuads(GuiGraphicsExtractor graphics, float minX, float minY, float maxX, float maxY,
                                          BiConsumer<VertexConsumer, Matrix3x2fc> vertexBuilder) {
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        ScreenRectangle scissor = graphics.peekScissorStack();
        ScreenRectangle bounds = computeBounds(minX, minY, maxX, maxY, pose, scissor);
        graphics.submitGuiElementRenderState(
                new CustomGuiElementState(GuiPipeline.DEFAULT, TextureSetup.noTexture(), pose, scissor, bounds,
                        vertexBuilder));
    }

    public static void submitTexturedQuads(GuiGraphicsExtractor graphics, Identifier texture,
                                           float minX, float minY, float maxX, float maxY,
                                           BiConsumer<VertexConsumer, Matrix3x2fc> vertexBuilder) {
        submitTexturedQuads(graphics, textureSetup(texture), minX, minY, maxX, maxY, vertexBuilder);
    }

    public static void submitTexturedQuads(GuiGraphicsExtractor graphics, TextureSetup textureSetup,
                                           float minX, float minY, float maxX, float maxY,
                                           BiConsumer<VertexConsumer, Matrix3x2fc> vertexBuilder) {
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        ScreenRectangle scissor = graphics.peekScissorStack();
        ScreenRectangle bounds = computeBounds(minX, minY, maxX, maxY, pose, scissor);
        graphics.submitGuiElementRenderState(
                new CustomGuiElementState(GuiPipeline.TEXTURED, textureSetup, pose, scissor, bounds, vertexBuilder));
    }

    public static @Nullable ScreenRectangle computeBounds(float minX, float minY, float maxX, float maxY,
                                                          Matrix3x2fc pose, @Nullable ScreenRectangle scissor) {
        int x0 = (int) Math.floor(Math.min(minX, maxX));
        int y0 = (int) Math.floor(Math.min(minY, maxY));
        int x1 = (int) Math.ceil(Math.max(minX, maxX));
        int y1 = (int) Math.ceil(Math.max(minY, maxY));
        ScreenRectangle rect = new ScreenRectangle(x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0))
                .transformMaxBounds(pose);
        return scissor != null ? scissor.intersection(rect) : rect;
    }

    public record CustomGuiElementState(
                                        GuiPipeline pipeline,
                                        TextureSetup textureSetup,
                                        Matrix3x2f pose,
                                        @Nullable ScreenRectangle scissorArea,
                                        @Nullable ScreenRectangle bounds,
                                        BiConsumer<VertexConsumer, Matrix3x2fc> vertexBuilder)
            implements GuiElementRenderState {

        @Override
        public void buildVertices(VertexConsumer vertexConsumer) {
            this.vertexBuilder.accept(vertexConsumer, this.pose);
        }
    }
}
