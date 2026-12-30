package brachy.modularui.drawable.schema;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@Accessors(fluent = true, chain = true)
public class BlockHighlight {

    protected static final float[][] vertices = new float[6][12];

    static {
        int[][] intVertices = {
                { 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 0, 0 },
                { 0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0 },
                { 0, 1, 0, 1, 1, 0, 1, 0, 0, 0, 0, 0 },
                { 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1 },
                { 0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0 },
                { 1, 1, 0, 1, 1, 1, 1, 0, 1, 1, 0, 0 }
        };
        for (int i = 0; i < 6; i++) {
            for (int j = 0; j < 12; j++) {
                int v = intVertices[i][j];
                vertices[i][j] = v == 1 ? 1.005f : -0.005f;
            }
        }
    }

    @Getter
    @Setter
    private int color;

    @Getter
    @Setter
    private boolean allSides;

    @Getter
    @Setter
    private float thickness;

    public BlockHighlight(int color) {
        this(color, true);
    }

    public BlockHighlight(int color, float frameThickness) {
        this(color, true, frameThickness);
    }

    public BlockHighlight(int color, boolean allSides) {
        this(color, allSides, 0.0f);
    }

    public BlockHighlight(int color, boolean allSides, float frameThickness) {
        this.color = color;
        this.allSides = allSides;
        this.thickness = frameThickness;
    }

    public final void renderHighlight(PoseStack pose, @Nullable BlockHitResult result, Vector3f camera) {
        if (result != null && result.getType() == HitResult.Type.BLOCK) {
            renderHighlight(pose, result.getBlockPos(), result.getDirection(), camera);
        }
    }

    public void renderHighlight(PoseStack poseStack, BlockPos pos, Direction direction, Vector3f camera) {
        // Rendered via Blaze3D pipeline when a VertexConsumer is provided via renderHighlight(poseStack, consumer, ...)
    }

    public void renderHighlight(PoseStack poseStack, VertexConsumer consumer, BlockPos pos,
                                @Nullable Direction direction, Vector3f camera) {
        poseStack.pushPose();
        poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
        if (this.allSides) direction = null;
        Matrix4f pose = poseStack.last().pose();
        if (direction == null) {
            for (Direction dir : Direction.values()) {
                buildFace(pose, consumer, dir, this.color);
            }
        } else {
            buildFace(pose, consumer, direction, this.color);
        }
        poseStack.popPose();
    }

    protected static void buildVertex(Matrix4f pose, VertexConsumer builder, float[] vertices, int vertexIndex,
                                      int color) {
        float x = vertices[vertexIndex];
        float y = vertices[vertexIndex + 1];
        float z = vertices[vertexIndex + 2];
        builder.addVertex(pose, x, y, z).setColor(color);
    }

    protected static void buildFace(Matrix4f pose, VertexConsumer builder, @NotNull Direction side, int color) {
        float[] vert = vertices[side.ordinal()];
        buildVertex(pose, builder, vert, 0, color);
        buildVertex(pose, builder, vert, 3, color);
        buildVertex(pose, builder, vert, 6, color);
        buildVertex(pose, builder, vert, 9, color);
    }
}
