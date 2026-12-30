package brachy.modularui.widget;

import brachy.modularui.api.GuiAxis;
import brachy.modularui.api.layout.IViewport;
import brachy.modularui.api.widget.IWidget;
import brachy.modularui.screen.viewport.ModularGuiContext;
import brachy.modularui.theme.WidgetThemeEntry;
import brachy.modularui.utils.Color;
import brachy.modularui.widget.sizer.ResizeNode;
import brachy.modularui.widgets.layout.IExpander;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import com.google.common.base.Joiner;
import org.jetbrains.annotations.Contract;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;

public class InternalWidgetTree {

    @Contract("_,_,_,_,false -> !null")
    @SuppressWarnings("unchecked")
    static <T extends IWidget> T findChildAt(IWidget parent, Class<T> type, String[] path, int index,
                                             boolean nullable) {
        String current = path[index];
        boolean isLast = index == path.length - 1;
        for (IWidget widget : parent.getChildren()) {
            if (widget.isName(current)) {
                if (isLast) {
                    if (!widget.isType(type)) {
                        if (nullable) return null;
                        throw new ClassCastException("Found widget at '" +
                                Joiner.on('/').join(Arrays.copyOfRange(path, 0, index + 1)) + "' with type '" +
                                widget.getClass().getName() + "', but expected type '" + type.getName() + "'.");
                    }
                    return (T) widget;
                }
                T result = findChildAt(widget, type, path, index + 1, nullable);
                if (result != null) return result;
            }
        }
        if (!nullable) {
            throw new NoSuchElementException("Expected to find widget at '" +
                    Joiner.on('/').join(Arrays.copyOfRange(path, 0, index + 1)) + "', but none was found.");
        }
        return null;
    }

    static void drawTree(IWidget parent, ModularGuiContext context, boolean ignoreEnabled,
                         boolean shouldDrawBackground) {
        if (!parent.isEnabled() && !ignoreEnabled) return;
        if (parent.requiresResize()) {
            WidgetTree.resizeInternal(parent.resizer(), false);
        }

        GuiGraphicsExtractor graphics = context.getGraphics();
        float alpha = parent.getPanel().getAlpha();
        IViewport viewport = parent instanceof IViewport ? (IViewport) parent : null;

        // transform stack according to the widget
        context.pushMatrix();
        parent.transform(context);

        boolean canBeSeen = parent.canBeSeen(context);

        // apply transformations to graphics pose
        graphics.pose().pushMatrix();
        context.applyTo(graphics.pose());

        if (canBeSeen) {
            // draw widget
            Color.setGlColor(Color.withAlpha(Color.WHITE.main, alpha));
            WidgetThemeEntry<?> widgetTheme = parent.getWidgetThemeEntry(parent.getTheme());
            if (shouldDrawBackground) parent.drawBackground(context, widgetTheme);
            parent.draw(context, widgetTheme);
            parent.drawOverlay(context, widgetTheme);
        }

        if (viewport != null) {
            if (canBeSeen) {
                Color.setGlColor(Color.withAlpha(Color.WHITE.main, alpha));
                viewport.preDraw(context, false);
                graphics.pose().popMatrix();
                context.pushViewport(viewport, parent.getArea());
                viewport.transformChildren(context);
                graphics.pose().pushMatrix();
                context.applyTo(graphics.pose());
                viewport.preDraw(context, true);
            } else {
                context.pushViewport(viewport, parent.getArea());
                viewport.transformChildren(context);
            }
        }
        graphics.pose().popMatrix();

        // render all children if there are any
        List<IWidget> children = parent.getChildren();
        if (!children.isEmpty()) {
            boolean backgroundSeparate = children.size() > 1;
            if (backgroundSeparate) children.forEach(widget -> drawBackground(widget, context, ignoreEnabled));
            children.forEach(widget -> drawTree(widget, context, false, !backgroundSeparate));
        }

        if (viewport != null) {
            if (canBeSeen) {
                Color.setGlColor(Color.withAlpha(Color.WHITE.main, alpha));
                graphics.pose().pushMatrix();
                context.applyTo(graphics.pose());
                viewport.postDraw(context, true);
                context.popViewport(viewport);
                graphics.pose().popMatrix();
                graphics.pose().pushMatrix();
                context.applyTo(graphics.pose());
                viewport.postDraw(context, false);
                graphics.pose().popMatrix();
            } else {
                context.popViewport(viewport);
            }
        }
        // remove all widget transformations
        context.popMatrix();
    }

    static void drawBackground(IWidget parent, ModularGuiContext context, boolean ignoreEnabled) {
        if (!parent.isEnabled() && !ignoreEnabled) return;

        GuiGraphicsExtractor graphics = context.getGraphics();
        float alpha = parent.getPanel().getAlpha();

        context.pushMatrix();
        parent.transform(context);

        boolean canBeSeen = parent.canBeSeen(context);
        if (!canBeSeen) {
            context.popMatrix();
            return;
        }

        graphics.pose().pushMatrix();
        context.applyTo(graphics.pose());

        Color.setGlColor(Color.withAlpha(Color.WHITE.main, alpha));
        WidgetThemeEntry<?> widgetTheme = parent.getWidgetThemeEntry(parent.getTheme());
        parent.drawBackground(context, widgetTheme);

        graphics.pose().popMatrix();
        context.popMatrix();
    }

    static void drawTreeForeground(IWidget parent, ModularGuiContext context) {
        IViewport viewport = parent instanceof IViewport viewport1 ? viewport1 : null;
        context.pushMatrix();
        parent.transform(context);

        Color.resetGlColor();
        parent.drawForeground(context);

        List<IWidget> children = parent.getChildren();
        if (!children.isEmpty()) {
            if (viewport != null) {
                context.pushViewport(viewport, parent.getArea());
                viewport.transformChildren(context);
            }
            children.forEach(widget -> drawTreeForeground(widget, context));
            if (viewport != null) context.popViewport(viewport);
        }
        context.popMatrix();
    }

    static boolean resize(ResizeNode resizer, boolean init, boolean onOpen, boolean isParentLayout) {
        boolean alreadyCalculated = false;
        // first try to resize this widget
        boolean isLayout = resizer.isLayout();
        if (init) {
            resizer.initResizing(onOpen);
            if (!isLayout) resizer.setLayoutDone(true);
        } else {
            // if this is not the first time check if this widget is already resized
            alreadyCalculated = resizer.isFullyCalculated(isParentLayout);
        }
        boolean selfFullyCalculated = resizer.isSelfFullyCalculated() || resizer.resize(isParentLayout);

        GuiAxis expandAxis = resizer instanceof IExpander expander ? expander.getExpandAxis() : null;
        // now resize all children and collect children which could not be fully calculated
        List<ResizeNode> anotherResize = Collections.emptyList();
        if (!resizer.areChildrenCalculated() && !resizer.getChildren().isEmpty()) {
            anotherResize = new ArrayList<>();
            for (ResizeNode child : resizer.getChildren()) {
                if (init) child.checkExpanded(expandAxis);
                if (!resize(child, init, onOpen, isLayout)) {
                    anotherResize.add(child);
                }
            }
        }

        boolean shouldLayout = init || !resizer.areChildrenCalculated() || !resizer.isLayoutDone();
        if (shouldLayout || !selfFullyCalculated) {
            boolean layoutSuccessful = true;
            // we need to keep track of which widgets are not yet fully calculated, so we can call onResized on those
            // which later are fully calculated
            BitSet state = getCalculatedState(anotherResize, isLayout);
            if (isLayout && shouldLayout) {
                layoutSuccessful = resizer.layoutChildren();
            }

            // post resize this widget if possible
            resizer.postResize();

            if (isLayout && shouldLayout) {
                layoutSuccessful &= resizer.postLayoutChildren();
                if (!selfFullyCalculated) resizer.postResize();
            }
            if (shouldLayout) resizer.setLayoutDone(layoutSuccessful);
            checkFullyCalculated(anotherResize, state, isLayout);
        }

        // now fully resize all children which needs it
        if (!anotherResize.isEmpty()) {
            for (int i = 0; i < anotherResize.size(); i++) {
                if (resize(anotherResize.get(i), false, onOpen, isLayout)) {
                    anotherResize.remove(i--);
                }
            }
        }
        resizer.setChildrenResized(anotherResize.isEmpty());
        selfFullyCalculated = resizer.isFullyCalculated(isParentLayout);

        if (selfFullyCalculated && !alreadyCalculated) resizer.onResized();

        return selfFullyCalculated;
    }

    private static BitSet getCalculatedState(List<ResizeNode> children, boolean isLayout) {
        if (children.isEmpty()) return null;
        BitSet state = new BitSet();
        for (int i = 0; i < children.size(); i++) {
            ResizeNode widget = children.get(i);
            if (widget.isFullyCalculated(isLayout)) {
                state.set(i);
            }
        }
        return state;
    }

    private static void checkFullyCalculated(List<ResizeNode> children, BitSet state, boolean isLayout) {
        if (children.isEmpty() || state == null) return;
        int j = 0;
        for (int i = 0; i < children.size(); i++) {
            ResizeNode widget = children.get(i);
            if (!state.get(j) && widget.isFullyCalculated(isLayout)) {
                widget.onResized();
                state.set(j);
                children.remove(i--);
            }
            j++;
        }
    }
}
