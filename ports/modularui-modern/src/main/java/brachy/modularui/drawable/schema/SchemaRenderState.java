package brachy.modularui.drawable.schema;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.core.BlockPos;

import com.mojang.blaze3d.vertex.PoseStack;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Everything that is needed to draw a schema once.
 *
 * @param projection    projection with reversed depth, like the game uses it
 * @param view          the camera transformation
 * @param mesh          baked quads of all visible blocks
 * @param blockEntities visible block entities with a special renderer
 * @param overlays      highlights which are visible through blocks
 */
@ApiStatus.Internal
public record SchemaRenderState(int x0, int y0, int x1, int y1, Matrix3x2f pose,
                                @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds,
                                Matrix4f projection, Matrix4f view, boolean isometric,
                                SchemaMesh mesh, List<BlockEntityEntry> blockEntities,
                                List<Overlay> overlays)
        implements PictureInPictureRenderState {

    @Override
    public float scale() {
        return 1;
    }

    public record BlockEntityEntry(BlockPos pos, BlockEntityRenderState state) {}

    @FunctionalInterface
    public interface Overlay {

        void submit(PoseStack poseStack, SubmitNodeCollector collector);
    }
}
