package com.gregtechceu.gtceu.client.renderer;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * The render types used by GregTech's own drawing. All of them take quads.
 */
public final class GTRenderTypes {

    private static final Identifier WHITE = Identifier.fromNamespaceAndPath("neoforge", "textures/white.png");

    private GTRenderTypes() {}

    /**
     * Position and color.
     */
    public static RenderType lightRing() {
        return RenderTypes.debugQuads();
    }

    /**
     * Position and color, adds to the color behind it.
     */
    public static RenderType assemblyLine() {
        return RenderTypes.lightning();
    }

    /**
     * Position and color.
     */
    public static RenderType getMonitor() {
        return RenderTypes.debugQuads();
    }

    /**
     * Position, texture and color, visible through blocks.
     */
    public static RenderType seeThrough(Identifier texture) {
        return RenderTypes.textSeeThrough(texture);
    }

    /**
     * Color that is visible through blocks. The vertices have to be written with {@link #colored(VertexConsumer)}.
     */
    public static RenderType seeThroughColor() {
        return seeThrough(WHITE);
    }

    /**
     * @return a buffer that only needs position and color
     */
    public static VertexConsumer colored(VertexConsumer buffer) {
        return new ColorOnlyConsumer(buffer);
    }

    private record ColorOnlyConsumer(VertexConsumer parent) implements VertexConsumer {

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            parent.addVertex(x, y, z).setUv(0.5F, 0.5F);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            parent.setColor(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            parent.setColor(color);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
