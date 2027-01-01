package brachy.modularui.drawable.schema;

import net.minecraft.client.renderer.rendertype.RenderTypes;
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

    /**
     * Highlights a block. Only does something while a schema is drawn.
     */
    public void renderHighlight(PoseStack poseStack, BlockPos pos, Direction direction, Vector3f camera) {
        BlockPos immutablePos = pos.immutable();
        Vector3f cameraPos = new Vector3f(camera);
        Matrix4f transform = new Matrix4f(poseStack.last().pose());
        BaseSchemaRenderer.addOverlay((stack, collector) -> {
            stack.pushPose();
            stack.mulPose(transform);
            collector.submitCustomGeometry(stack, RenderTypes.debugQuads(), (pose, buffer) -> {
                PoseStack inner = new PoseStack();
                inner.last().set(pose);
                renderHighlight(inner, buffer, immutablePos, direction, cameraPos);
            });
            stack.popPose();
        });
    }

    /**
     * Writes the highlight into a buffer of quads with position and color.
     */
    public void renderHighlight(PoseStack poseStack, VertexConsumer consumer, BlockPos pos,
                                @Nullable Direction direction, Vector3f camera) {
        poseStack.pushPose();
        poseStack.translate(pos.getX(), pos.getY(), pos.getZ());
        if (this.allSides) direction = null;
        Matrix4f pose = poseStack.last().pose();
        if (this.thickness > 0) {
            // scale frame thickness with distance to camera
            float distance = camera.distance(pos.getX() + 0.5f, pos.getY() + 0.5f, pos.getZ() + 0.5f);
            float offset = (float) (this.thickness * (1 + Math.max(0, Math.sqrt(distance) - 3) / 5.0f));
            for (Direction dir : Direction.values()) {
                if (direction == null || direction == dir) buildFrameFace(pose, consumer, dir, offset, this.color);
            }
        } else {
            for (Direction dir : Direction.values()) {
                if (direction == null || direction == dir) buildFace(pose, consumer, dir, this.color);
            }
        }
        poseStack.popPose();
    }

    protected static void buildFrameFace(Matrix4f pose, VertexConsumer builder, @NotNull Direction side,
                                         float offset, int color) {
        float[] vert = vertices[side.get3DDataValue()];
        int last = 9;
        for (int i = 0; i < 12; i += 3) {
            // one quad along each edge
            buildVertex(pose, builder, vert, last, color);
            buildVertex(pose, builder, vert, i, color);
            buildInnerVertex(pose, builder, vert, i, side, offset, color);
            buildInnerVertex(pose, builder, vert, last, side, offset, color);
            last = i;
        }
    }

    private static void buildInnerVertex(Matrix4f pose, VertexConsumer builder, float[] vertices, int vertexIndex,
                                         @NotNull Direction side, float offset, int color) {
        float x = vertices[vertexIndex];
        float y = vertices[vertexIndex + 1];
        float z = vertices[vertexIndex + 2];
        if (side.getAxis() != Direction.Axis.X) x += x >= 1 ? -offset : offset;
        if (side.getAxis() != Direction.Axis.Y) y += y >= 1 ? -offset : offset;
        if (side.getAxis() != Direction.Axis.Z) z += z >= 1 ? -offset : offset;
        builder.addVertex(pose, x, y, z).setColor(color);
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
