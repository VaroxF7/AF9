package com.gregtechceu.gtceu.client.renderer;

import com.gregtechceu.gtceu.client.util.RenderBufferHelper;
import com.gregtechceu.gtceu.client.renderer.buffer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import lombok.experimental.Tolerate;

import java.util.List;

@OnlyIn(Dist.CLIENT)
@NoArgsConstructor
public class AABBHighlightRenderer {

    public static final AABBHighlightRenderer INSTANCE = new AABBHighlightRenderer();

    private final List<AABBHighlight> highlights = new ObjectArrayList<>();

    /**
     * @param stack a pose stack at the origin of the world
     */
    public void render(PoseStack stack, MultiBufferSource bufferSource) {
        if (highlights.isEmpty()) return;
        long time = System.currentTimeMillis();
        highlights.removeIf(highlight -> highlight.isExpired(time));

        VertexConsumer buffer = GTRenderTypes.colored(bufferSource.getBuffer(GTRenderTypes.seeThroughColor()));
        highlights.forEach(highlight -> highlight.render(buffer, stack, time));
    }

    public void addHighlight(AABBHighlight highlight) {
        highlights.add(highlight);
    }

    public record AABBHighlight(AABB aabb, int colorARGB,
                                long startMillis, long durationMillis, long phaseMillis,
                                double thickness) {

        public boolean isExpired(long currentTimeMillis) {
            return currentTimeMillis - startMillis >= durationMillis;
        }

        public void render(VertexConsumer buffer, PoseStack poseStack, long currentTimeMillis) {
            if (currentTimeMillis < startMillis || isExpired(currentTimeMillis)) return;
            if ((currentTimeMillis - startMillis) / phaseMillis % 2 == 1) return;

            float red = ARGB.redFloat(colorARGB), green = ARGB.greenFloat(colorARGB);
            float blue = ARGB.blueFloat(colorARGB), alpha = ARGB.alphaFloat(colorARGB);
            // the twelve edges of the box
            for (int i = 0; i < 4; i++) {
                double x = (i & 1) == 0 ? aabb.minX : aabb.maxX;
                double y = (i & 1) == 0 ? aabb.minY : aabb.maxY, y2 = (i & 2) == 0 ? aabb.minY : aabb.maxY;
                double z = (i & 2) == 0 ? aabb.minZ : aabb.maxZ;
                AABB alongX = new AABB(aabb.minX, y, z, aabb.maxX, y, z);
                AABB alongY = new AABB(x, aabb.minY, z, x, aabb.maxY, z);
                AABB alongZ = new AABB(x, y2, aabb.minZ, x, y2, aabb.maxZ);
                RenderBufferHelper.renderColorCube(poseStack, buffer, alongX.inflate(thickness),
                        red, green, blue, alpha, false);
                RenderBufferHelper.renderColorCube(poseStack, buffer, alongY.inflate(thickness),
                        red, green, blue, alpha, false);
                RenderBufferHelper.renderColorCube(poseStack, buffer, alongZ.inflate(thickness),
                        red, green, blue, alpha, false);
            }
        }
    }

    public static AABBHighlightBuilder builder() {
        return new AABBHighlightBuilder();
    }

    @Accessors(chain = true, fluent = true)
    public static class AABBHighlightBuilder {

        @Setter
        private AABB aabb = null;
        @Setter
        private int colorARGB = 0xFFFFFFFF;
        @Setter
        private long startMillis = -1;
        @Setter
        private long durationMillis = 10000;
        @Setter
        private long phaseMillis = 300;
        @Setter
        private double thickness = 0.01D;

        @Tolerate
        public AABBHighlightBuilder aabb(BlockPos pos) {
            this.aabb = new AABB(pos);
            return this;
        }

        public AABBHighlightBuilder colorARGB(int alpha, int red, int green, int blue) {
            this.colorARGB = ARGB.color(alpha, red, green, blue);
            return this;
        }

        public AABBHighlight build() {
            if (aabb == null) {
                throw new IllegalArgumentException("AABB can't be null in AABBHighlightBuilder");
            }
            if (startMillis == -1) {
                startMillis = System.currentTimeMillis();
            }
            return new AABBHighlight(aabb, colorARGB, startMillis, durationMillis, phaseMillis, thickness);
        }
    }
}
