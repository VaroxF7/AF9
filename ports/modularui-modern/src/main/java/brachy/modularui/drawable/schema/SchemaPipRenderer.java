package brachy.modularui.drawable.schema;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.ApiStatus;

/**
 * Draws a schema into a texture, which is then placed into the gui.
 */
@ApiStatus.Internal
public class SchemaPipRenderer extends PictureInPictureRenderer<SchemaRenderState> {

    private final ProjectionMatrixBuffer projectionBuffer = new ProjectionMatrixBuffer("ModularUI schema");

    @Override
    public Class<SchemaRenderState> getRenderStateClass() {
        return SchemaRenderState.class;
    }

    @Override
    protected void renderToTexture(SchemaRenderState state, PoseStack unused, SubmitNodeCollector collector) {
        // the default projection is flat, schemas have a real camera
        RenderSystem.setProjectionMatrix(this.projectionBuffer.getBuffer(state.projection()),
                state.isometric() ? ProjectionType.ORTHOGRAPHIC : ProjectionType.PERSPECTIVE);
        Minecraft mc = Minecraft.getInstance();
        mc.gameRenderer.lighting().setupFor(Lighting.Entry.LEVEL);

        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(state.view());

        for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
            if (!state.mesh().hasLayer(layer)) continue;
            RenderType type = switch (layer) {
                case SOLID -> RenderTypes.solidMovingBlock();
                case CUTOUT -> RenderTypes.cutoutMovingBlock();
                case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
            };
            collector.submitCustomGeometry(poseStack, type,
                    (pose, buffer) -> state.mesh().render(layer, pose, buffer));
        }

        CameraRenderState camera = new CameraRenderState();
        camera.viewRotationMatrix.set(state.view());
        for (SchemaRenderState.BlockEntityEntry entry : state.blockEntities()) {
            poseStack.pushPose();
            poseStack.translate(entry.pos().getX(), entry.pos().getY(), entry.pos().getZ());
            mc.getBlockEntityRenderDispatcher().submit(entry.state(), poseStack, collector, camera);
            poseStack.popPose();
        }

        if (!state.overlays().isEmpty()) {
            // Highlights are visible through other blocks. Everything is moved very close to the camera, which doesn't
            // change where it is on the screen but puts it in front of everything else.
            PoseStack overlayPose = new PoseStack();
            if (state.isometric()) {
                overlayPose.translate(0, 0, 500);
            } else {
                overlayPose.scale(0.02f, 0.02f, 0.02f);
            }
            overlayPose.mulPose(state.view());
            for (SchemaRenderState.Overlay overlay : state.overlays()) {
                overlay.submit(overlayPose, collector);
            }
        }
    }

    @Override
    protected String getTextureLabel() {
        return "modularui schema";
    }

    @Override
    public void close() {
        super.close();
        this.projectionBuffer.close();
    }
}
