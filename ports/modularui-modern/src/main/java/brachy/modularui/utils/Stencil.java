package brachy.modularui.utils;

import brachy.modularui.api.layout.IViewportStack;
import brachy.modularui.screen.viewport.GuiContext;
import brachy.modularui.widget.sizer.Area;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * A scissor-stack utility backed natively by MC 26.4 {@link GuiGraphicsExtractor#enableScissor(int, int, int, int)}
 * (zero legacy OpenGL stencil calls, fully Vulkan/Blaze3D compatible).
 */
public class Stencil {

    private static final ObjectArrayList<Area> stencils = new ObjectArrayList<>();

    private final GuiContext context;

    @ApiStatus.Internal
    public Stencil(GuiContext context) {
        this.context = context;
    }

    public static void reset() {
        stencils.clear();
    }

    public void push(@NotNull Rectangle area) {
        push(area.x, area.y, area.width, area.height);
    }

    public void pushAtZero(@NotNull Rectangle area) {
        push(0, 0, area.width, area.height);
    }

    public void push(float x, float y, float w, float h) {
        push(() -> {}, (int) Math.floor(x), (int) Math.floor(y), (int) Math.ceil(w), (int) Math.ceil(h));
    }

    public void push(Runnable stencilShape, boolean hideStencilShape) {
        push(stencilShape, 0, 0, 0, 0, hideStencilShape);
    }

    public void push(Runnable stencilShape, int x, int y, int w, int h) {
        push(stencilShape, x, y, w, h, true);
    }

    public void push(Runnable stencilShape, int x, int y, int w, int h, boolean hideStencilShape) {
        Area scissor = new Area(x, y, w, h);
        scissor.transformAndRectanglerize(this.context);
        if (!stencils.isEmpty()) {
            stencils.top().clamp(scissor);
        }
        stencils.add(scissor);
        GuiGraphicsExtractor graphics = this.context.getGraphics();
        if (graphics != null) {
            // the pose holds the position already, and in recipe viewers it also has the offset of the recipe
            graphics.enableScissor(x, y, x + w, y + h);
        }
    }

    public void pop() {
        if (stencils.isEmpty()) {
            throw new IllegalStateException("Tried to pop an empty stencil stack!");
        }
        stencils.pop();
        GuiGraphicsExtractor graphics = this.context.getGraphics();
        if (graphics != null) {
            graphics.disableScissor();
        }
    }

    public static boolean isInsideScissorArea(Area area, IViewportStack stack) {
        if (stencils.isEmpty()) return true;
        Area.SHARED.set(0, 0, area.width, area.height);
        Area.SHARED.transformAndRectanglerize(stack);
        return stencils.top().intersects(Area.SHARED);
    }
}
