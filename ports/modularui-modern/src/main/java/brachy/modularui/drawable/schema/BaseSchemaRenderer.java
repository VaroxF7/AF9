package brachy.modularui.drawable.schema;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Matrix3x2f;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import brachy.modularui.api.drawable.IDrawable;
import brachy.modularui.drawable.GuiDraw;
import brachy.modularui.drawable.Icon;
import brachy.modularui.screen.viewport.GuiContext;
import brachy.modularui.theme.WidgetTheme;
import brachy.modularui.utils.Color;
import brachy.modularui.utils.MatrixUtils;
import brachy.modularui.widget.sizer.Area;
import brachy.modularui.widgets.SchemaWidget;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.mojang.blaze3d.vertex.PoseStack;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 3D schema preview renderer ported to MC 26.4 Blaze3D (zero legacy OpenGL / GL11 calls).
 * Maintains full camera, projection, bounding-box, and block raytrace support for {@link SchemaWidget}.
 */
@Accessors(fluent = true)
public class BaseSchemaRenderer implements IDrawable {

    private static @Nullable List<SchemaRenderState.Overlay> currentOverlays = null;

    @Getter
    private final ISchema schema;
    private final RenderLevel renderLevel;
    private final Viewport viewport = new Viewport();
    @Getter
    private final Camera camera = new Camera();
    @Getter
    private BlockHitResult lastRayTrace = null;
    @Getter
    private RenderFilter renderFilter = RenderFilter.ALL;

    private final AtomicReference<CompileStatus> compileStatus = new AtomicReference<>(CompileStatus.CANCELED);
    private final AtomicReference<RenderCompileResults> compiledRenderResult = new AtomicReference<>();
    private boolean dirty = true;

    @Getter
    private final Matrix4f projection = new Matrix4f();
    private final Matrix4f view = new Matrix4f();
    private final Matrix4f renderProjection = new Matrix4f();
    @Getter
    @Setter
    private boolean captureDebugInfo;
    @Getter
    private final Vector3f openGLMousePos = new Vector3f();
    private final List<Vector3f> pos = new ArrayList<>();

    public BaseSchemaRenderer(ISchema schema) {
        this.schema = schema;
        this.renderLevel = new RenderLevel(schema, (pos, state) -> this.renderFilter.shouldRender(pos, state));
    }

    public void notifyRecompile() {
        this.dirty = true;
    }

    protected void cancelCompilation() {
        this.compileStatus.set(CompileStatus.CANCELED);
    }

    public boolean isCompiling() {
        return this.compileStatus.get() == CompileStatus.COMPILING;
    }

    public boolean isCompleted() {
        return this.compileStatus.get() == CompileStatus.SUCCESS;
    }

    public boolean isCanceled() {
        return this.compileStatus.get() == CompileStatus.CANCELED;
    }

    protected void recompile() {
        this.compileStatus.set(CompileStatus.COMPILING);
        RenderCompileResults result = new RenderCompileResults();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        boolean any = false;
        List<BlockPos> visible = new ArrayList<>();
        for (var entry : this.schema) {
            BlockPos p = entry.getKey();
            BlockState state = entry.getValue();
            if (!state.isAir() && this.renderFilter.shouldRender(p, state)) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                minZ = Math.min(minZ, p.getZ());
                maxX = Math.max(maxX, p.getX() + 1);
                maxY = Math.max(maxY, p.getY() + 1);
                maxZ = Math.max(maxZ, p.getZ() + 1);
                any = true;
                visible.add(p.immutable());
            }
        }
        result.bounds = any ? new AABB(minX, minY, minZ, maxX, maxY, maxZ) : null;
        result.mesh = SchemaMesh.build(this.renderLevel, visible);
        result.status = CompileStatus.SUCCESS;
        this.compiledRenderResult.set(result);
        this.compileStatus.set(CompileStatus.SUCCESS);
        onCompiled();
    }

    public void dispose() {
        cancelCompilation();
        this.compiledRenderResult.set(null);
        this.compileStatus.set(CompileStatus.DISABLED);
    }

    @Override
    public SchemaWidget asWidget() {
        return new SchemaWidget(this);
    }

    @Override
    public Icon asIcon() {
        return IDrawable.super.asIcon().size(50);
    }

    @Override
    public void draw(GuiContext context, int x, int y, int width, int height, WidgetTheme widgetTheme) {
        if (this.dirty) {
            this.dirty = false;
            recompile();
        }
        int mouseX = context.getMouseX();
        int mouseY = context.getMouseY();

        Matrix3x2fc pose = context.getLastGraphicsPose();
        Vector2f min = pose.transformPosition(x, y, new Vector2f());
        Vector2f max = pose.transformPosition(x + width, y + height, new Vector2f());
        int vx = Mth.floor(Math.min(min.x, max.x));
        int vy = Mth.floor(Math.min(min.y, max.y));
        int vw = Mth.ceil(Math.abs(max.x - min.x));
        int vh = Mth.ceil(Math.abs(max.y - min.y));
        this.viewport.calculateOpenGLViewportFromRectangle(vx, vy, vw, vh);

        onCameraSetup();
        setupCamera(width, height);

        int bg = getClearColor();
        if (bg != 0) {
            GuiDraw.drawRect(context.getGraphics(), x, y, width, height, bg);
        }

        // highlights which are drawn by the callbacks below end up in this list
        List<SchemaRenderState.Overlay> overlays = new ArrayList<>();
        currentOverlays = overlays;
        try {
            drawOverlays(x, y, width, height, mouseX, mouseY);
        } finally {
            currentOverlays = null;
        }
        submitSchema(context.getGraphics(), x, y, width, height, overlays);
    }

    /**
     * Adds something that is drawn over the schema which is currently drawn. Does nothing outside of schemas.
     */
    @ApiStatus.Internal
    public static void addOverlay(SchemaRenderState.Overlay overlay) {
        if (currentOverlays != null) currentOverlays.add(overlay);
    }

    private void submitSchema(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                              List<SchemaRenderState.Overlay> overlays) {
        RenderCompileResults results = this.compiledRenderResult.get();
        if (results == null || results.mesh == null || width <= 0 || height <= 0) return;

        List<SchemaRenderState.BlockEntityEntry> blockEntities = new ArrayList<>();
        if (isBEREnabled()) {
            Minecraft mc = Minecraft.getInstance();
            BlockEntityRenderDispatcher dispatcher = mc.getBlockEntityRenderDispatcher();
            Vec3 cameraPos = new Vec3(this.camera.pos());
            dispatcher.prepare(cameraPos);
            float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            for (BlockEntity blockEntity : results.mesh.blockEntities()) {
                BlockEntityRenderState state = dispatcher.tryExtractRenderState(blockEntity, partialTick, null, false);
                if (state == null) state = dispatcher.tryExtractRenderState(blockEntity, partialTick, null, true);
                if (state != null) {
                    blockEntities.add(new SchemaRenderState.BlockEntityEntry(blockEntity.getBlockPos(), state));
                }
            }
            dispatcher.prepare(mc.gameRenderer.mainCamera().position());
        }

        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        ScreenRectangle scissor = graphics.peekScissorStack();
        graphics.submitPictureInPictureRenderState(new SchemaRenderState(x, y, x + width, y + height, pose, scissor,
                PictureInPictureRenderState.getBounds(x, y, x + width, y + height, pose, scissor),
                new Matrix4f(this.renderProjection), new Matrix4f(this.view), isIsometric(), results.mesh,
                blockEntities, overlays));
    }

    private void drawOverlays(int x, int y, int width, int height, int mouseX, int mouseY) {
        if (doRayTrace() || captureDebugInfo()) {
            BlockHitResult result = null;
            if (Area.isInside(x, y, width, height, mouseX, mouseY)) {
                result = rayTrace(mouseX - x, mouseY - y, width, height);
            }
            if (result == null || result.getType() != HitResult.Type.BLOCK) {
                if (this.lastRayTrace != null) {
                    onRayTraceFailed();
                }
                this.lastRayTrace = null;
            } else {
                this.lastRayTrace = result;
                onSuccessfulRayTrace(new PoseStack(), result);
            }
        }
        drawAdditional(new PoseStack());
    }

    protected void setupCamera(int width, int height) {
        float aspect = height > 0 ? (float) width / (float) height : 1.0f;
        // the depth range of the game goes from 1 (near) to 0 (far)
        boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
        Matrix4f proj;
        if (isIsometric()) {
            float halfH = Math.max(1f, this.camera.dist() * 0.5f);
            float halfW = halfH * aspect;
            proj = new Matrix4f().ortho(-halfW, halfW, -halfH, halfH, -1000f, 1000f);
            this.renderProjection.setOrtho(-halfW, halfW, -halfH, halfH, 1000f, -1000f, zeroToOne);
        } else {
            proj = new Matrix4f().perspective((float) Math.toRadians(60.0), aspect, 0.05f, 1000f);
            this.renderProjection.setPerspective((float) Math.toRadians(60.0), aspect, 1000f, 0.05f, zeroToOne);
        }
        this.view.set(MatrixUtils.lookAt(this.camera.pos(), this.camera.lookAt()));
        proj.mul(this.view, this.projection);
    }

    protected BlockHitResult rayTrace(int mouseX, int mouseY, int width, int height) {
        var m = projection();
        if (this.captureDebugInfo) {
            int i = 0;
            for (var e : this.schema) {
                if (!e.getValue().isAir()) {
                    var p = e.getKey();
                    boolean reuseVec = this.pos.size() > i;
                    var vec = reuseVec ? this.pos.get(i) : new Vector3f();
                    vec = m.project(p.getX() + 0.5f, p.getY() + 0.5f, p.getZ() + 0.5f, this.viewport.getViewport(),
                            vec);
                    if (reuseVec) this.pos.set(i, vec);
                    else this.pos.add(vec);
                    i++;
                }
            }
            while (i < this.pos.size()) this.pos.remove(i);
        }
        screenToOpenGLPos(mouseX, mouseY, width, height, 0, this.openGLMousePos);
        Vector3f worldPos = screenToWorldPos(m, this.openGLMousePos);
        this.openGLMousePos.z = 1;
        Vector3f target = screenToWorldPos(m, this.openGLMousePos);

        Vec3 from = new Vec3(worldPos);
        Vec3 to = new Vec3(target);

        RenderCompileResults results = this.compiledRenderResult.get();
        AABB bounds = results != null ? results.bounds : null;
        if (bounds != null) {
            bounds = bounds.inflate(1);
            Optional<Vec3> entry = bounds.contains(from) ? Optional.of(from) : bounds.clip(from, to);
            Optional<Vec3> exit = bounds.contains(to) ? Optional.of(to) : bounds.clip(to, from);
            if (entry.isEmpty() || exit.isEmpty()) {
                Vec3 dir = to.subtract(from);
                return BlockHitResult.miss(to, Direction.getApproximateNearest(dir), BlockPos.containing(to));
            }
            from = entry.get();
            to = exit.get();
        }

        FilteredClipContext clipContext = new FilteredClipContext(from, to,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.ANY);
        return this.renderLevel.clip(clipContext);
    }

    public Vector3f screenToOpenGLPos(int x, int y, int width, int height, Vector3f dest) {
        return screenToOpenGLPos(x, y, width, height, 0, dest);
    }

    public Vector3f screenToOpenGLPos(int x, int y, int width, int height, float depth, Vector3f dest) {
        this.viewport.rescaleToViewport(x, y, width, height, dest);
        dest.z = depth;
        return dest;
    }

    public Vector3f screenToWorldPos(int x, int y, int screenWidth, int screenHeight) {
        return screenToWorldPos(projection(), screenToOpenGLPos(x, y, screenWidth, screenHeight, new Vector3f()),
                new Vector3f());
    }

    private Vector3f screenToWorldPos(Matrix4f projection, Vector3f openGLPos) {
        return screenToWorldPos(projection, openGLPos, new Vector3f());
    }

    private Vector3f screenToWorldPos(Matrix4f projection, Vector3f openGLPos, Vector3f dest) {
        return projection.unproject(openGLPos, this.viewport.getViewport(), dest);
    }

    @ApiStatus.OverrideOnly
    protected void onCameraSetup() {}

    @ApiStatus.OverrideOnly
    protected void onCompiled() {}

    @ApiStatus.OverrideOnly
    protected void drawAdditional(PoseStack poseStack) {}

    @ApiStatus.OverrideOnly
    protected boolean validateRayIntersection(BlockPos pos, BlockState blockState, @Nullable FluidState fluidState) {
        return schema.containsPos(pos);
    }

    @ApiStatus.OverrideOnly
    protected void onSuccessfulRayTrace(PoseStack poseStack, @NotNull BlockHitResult result) {}

    @ApiStatus.OverrideOnly
    protected void onRayTraceFailed() {}

    public boolean doRayTrace() {
        return false;
    }

    public int getClearColor() {
        return Color.withAlpha(Color.WHITE.main, 0.5f);
    }

    public boolean isIsometric() {
        return false;
    }

    public boolean isBEREnabled() {
        return true;
    }

    public void updateRenderFilter(RenderFilter renderFilter) {
        notifyRecompile();
        this.renderFilter = renderFilter != null ? renderFilter : RenderFilter.ALL;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof BaseSchemaRenderer that)) return false;
        return this.schema.equals(that.schema) && this.renderLevel.equals(that.renderLevel) &&
                this.camera.equals(that.camera) &&
                Objects.equals(this.viewport, that.viewport) && Objects.equals(this.renderFilter, that.renderFilter);
    }

    @Override
    public int hashCode() {
        int result = this.schema.hashCode();
        result = 31 * result + this.renderLevel.hashCode();
        result = 31 * result + this.camera.hashCode();
        result = 31 * result + Objects.hashCode(this.viewport);
        result = 31 * result + Objects.hashCode(this.renderFilter);
        return result;
    }

    protected enum CompileStatus {
        DISABLED,
        COMPILING,
        SUCCESS,
        CANCELED
    }

    protected static class RenderCompileResults {

        protected CompileStatus status = CompileStatus.CANCELED;
        protected @Nullable AABB bounds = null;
        protected @Nullable SchemaMesh mesh = null;
    }

    protected class FilteredClipContext extends ClipContext {

        public FilteredClipContext(Vec3 from, Vec3 to, Block block, Fluid fluid) {
            super(from, to, block, fluid, CollisionContext.empty());
        }

        @Override
        public VoxelShape getBlockShape(BlockState blockState, BlockGetter level, BlockPos pos) {
            if (!validateRayIntersection(pos, blockState, null)) {
                return Shapes.empty();
            }
            return super.getBlockShape(blockState, level, pos);
        }

        @Override
        public VoxelShape getFluidShape(FluidState state, BlockGetter level, BlockPos pos) {
            if (!validateRayIntersection(pos, level.getBlockState(pos), state)) {
                return Shapes.empty();
            }
            return super.getFluidShape(state, level, pos);
        }
    }
}
