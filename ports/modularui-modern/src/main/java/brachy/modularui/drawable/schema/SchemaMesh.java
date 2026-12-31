package brachy.modularui.drawable.schema;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The baked quads of all visible blocks and fluids of a schema.
 */
public final class SchemaMesh {

    private final Map<ChunkSectionLayer, List<Quad>> quads = new EnumMap<>(ChunkSectionLayer.class);
    private final List<BlockEntity> blockEntities = new ArrayList<>();

    public static SchemaMesh build(RenderLevel level, Iterable<BlockPos> positions) {
        return build(level, positions, true);
    }

    /**
     * @param cull whether to leave out the sides that are hidden by other blocks
     */
    public static SchemaMesh build(RenderLevel level, Iterable<BlockPos> positions, boolean cull) {
        SchemaMesh mesh = new SchemaMesh();
        Minecraft mc = Minecraft.getInstance();
        BlockStateModelSet models = mc.getModelManager().getBlockStateModelSet();
        ModelBlockRenderer blockRenderer = new ModelBlockRenderer(mc.options.ambientOcclusion().get(), cull,
                mc.getBlockColors());
        FluidRenderer fluidRenderer = new FluidRenderer(mc.getModelManager().getFluidStateModelSet());
        BlockQuadOutput output = (x, y, z, quad, instance) -> mesh.add(quad.materialInfo().layer(), x, y, z, quad,
                copy(instance));

        for (BlockPos pos : positions) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.getRenderShape() == RenderShape.MODEL) {
                blockRenderer.tesselateBlock(output, pos.getX(), pos.getY(), pos.getZ(), level, pos, state,
                        models.get(state), state.getSeed(pos));
            }
            FluidState fluid = level.getFluidState(pos);
            if (!fluid.isEmpty()) {
                // the fluid renderer works with positions inside a chunk section
                float ox = pos.getX() - SectionPos.sectionRelative(pos.getX());
                float oy = pos.getY() - SectionPos.sectionRelative(pos.getY());
                float oz = pos.getZ() - SectionPos.sectionRelative(pos.getZ());
                fluidRenderer.tesselate(level, pos, (layer, x, y, z, quad, color, brightness, lightCoords) -> {
                    QuadInstance instance = new QuadInstance();
                    instance.setColor(color);
                    instance.setBrightness((short) brightness);
                    instance.setLightCoords(lightCoords);
                    mesh.add(layer, x + ox, y + oy, z + oz, quad, instance);
                }, state, fluid);
            }
            BlockEntity blockEntity = level.getBlockEntity(pos);
            if (blockEntity != null) mesh.blockEntities.add(blockEntity);
        }
        return mesh;
    }

    private void add(ChunkSectionLayer layer, float x, float y, float z, BakedQuad quad, QuadInstance instance) {
        this.quads.computeIfAbsent(layer, l -> new ArrayList<>()).add(new Quad(x, y, z, quad, instance));
    }

    public List<BlockEntity> blockEntities() {
        return this.blockEntities;
    }

    public boolean hasLayer(ChunkSectionLayer layer) {
        return this.quads.containsKey(layer);
    }

    public void render(ChunkSectionLayer layer, PoseStack.Pose basePose, VertexConsumer buffer) {
        render(layer, basePose, buffer, 1);
    }

    /**
     * @param scale the size of each block, they stay centered in their position
     */
    public void render(ChunkSectionLayer layer, PoseStack.Pose basePose, VertexConsumer buffer, float scale) {
        PoseStack poseStack = new PoseStack();
        poseStack.last().set(basePose);
        for (Quad quad : this.quads.getOrDefault(layer, List.of())) {
            poseStack.pushPose();
            poseStack.translate(quad.x, quad.y, quad.z);
            if (scale != 1) {
                poseStack.translate(0.5f, 0.5f, 0.5f);
                poseStack.scale(scale, scale, scale);
                poseStack.translate(-0.5f, -0.5f, -0.5f);
            }
            buffer.putBakedQuad(poseStack.last(), quad.quad, quad.instance);
            poseStack.popPose();
        }
    }

    private static QuadInstance copy(QuadInstance instance) {
        QuadInstance copy = new QuadInstance();
        for (int i = 0; i < 4; i++) {
            copy.setBrightness(i, instance.getBrightness(i));
            copy.setLightCoords(i, instance.getLightCoords(i));
        }
        copy.setOverlayCoords(instance.overlayCoords());
        copy.setColor(instance.getColor());
        return copy;
    }

    private record Quad(float x, float y, float z, BakedQuad quad, QuadInstance instance) {}
}
