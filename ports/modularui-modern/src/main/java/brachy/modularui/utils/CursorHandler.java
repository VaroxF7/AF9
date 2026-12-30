package brachy.modularui.utils;

import brachy.modularui.api.widget.ResizeDragArea;

import net.minecraft.client.Minecraft;

import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

public class CursorHandler {

    public enum CursorIcon {

        DEFAULT,
        TEXT,
        POINTER,
        NOT_ALLOWED,
        CROSSHAIR,
        RESIZE_HORIZONTAL,
        RESIZE_VERTICAL,
        RESIZE_TL_BR,
        RESIZE_TR_BL,
        RESIZE_ALL,
    }

    // SDL3 standard cursor ids: 5 = SDL_SYSTEM_CURSOR_NWSE_RESIZE, 6 = SDL_SYSTEM_CURSOR_NESW_RESIZE
    private static final CursorType CURSOR_RESIZE_TL_BR = CursorType.createStandardCursor(5, "resize_nwse", CursorTypes.RESIZE_ALL);
    private static final CursorType CURSOR_RESIZE_TR_BL = CursorType.createStandardCursor(6, "resize_nesw", CursorTypes.RESIZE_ALL);

    public static void setCursorResizeIcon(@Nullable ResizeDragArea dragArea) {
        if (dragArea == null) {
            resetCursorIcon();
            return;
        }
        CursorIcon icon = switch (dragArea) {
            case TOP_LEFT, BOTTOM_RIGHT -> CursorIcon.RESIZE_TL_BR;
            case TOP_RIGHT, BOTTOM_LEFT -> CursorIcon.RESIZE_TR_BL;
            case TOP, BOTTOM -> CursorIcon.RESIZE_VERTICAL;
            case RIGHT, LEFT -> CursorIcon.RESIZE_HORIZONTAL;
        };
        setCursorIcon(icon);
    }

    public static void setCursorIcon(CursorIcon cursorIcon) {
        CursorType cursor = switch (cursorIcon) {
            case DEFAULT -> CursorTypes.ARROW;
            case TEXT -> CursorTypes.IBEAM;
            case POINTER -> CursorTypes.POINTING_HAND;
            case CROSSHAIR -> CursorTypes.CROSSHAIR;
            case RESIZE_HORIZONTAL -> CursorTypes.RESIZE_EW;
            case RESIZE_VERTICAL -> CursorTypes.RESIZE_NS;
            case RESIZE_TL_BR -> CURSOR_RESIZE_TL_BR;
            case RESIZE_TR_BL -> CURSOR_RESIZE_TR_BL;
            case RESIZE_ALL -> CursorTypes.RESIZE_ALL;
            case NOT_ALLOWED -> CursorTypes.NOT_ALLOWED;
        };
        Minecraft.getInstance().getWindow().selectCursor(cursor);
    }

    public static void resetCursorIcon() {
        setCursorIcon(CursorIcon.DEFAULT);
    }

    @ApiStatus.Internal
    public static void init() {
        // Cursors are managed natively via Blaze3D CursorTypes / SDL3 in MC 26.4
    }
}
