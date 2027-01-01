package com.ashfall.quests.client;

import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.ChapterImage;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestLink;

import java.util.DoubleSummaryStatistics;

/**
 * Pure-math 2D pan/zoom camera for the Ashfall Quests graph canvas with smooth exponential damping.
 */
public final class QuestGraphCamera {

    /** Size of one step of the quest coordinates at normal zoom. */
    public static final double BASE_GRID_PIXELS = 28.0;
    public static final double MIN_ZOOM = 0.25;
    public static final double MAX_ZOOM = 1.75;

    private double centerX;
    private double centerY;
    private double targetCenterX;
    private double targetCenterY;

    private double zoom = 1.0;
    private double targetZoom = 1.0;

    public double centerX() {
        return centerX;
    }

    public double centerY() {
        return centerY;
    }

    public double zoom() {
        return zoom;
    }

    public double targetZoom() {
        return targetZoom;
    }

    public void snapTo(double worldX, double worldY, double newZoom) {
        double clamped = clampZoom(newZoom);
        this.centerX = this.targetCenterX = worldX;
        this.centerY = this.targetCenterY = worldY;
        this.zoom = this.targetZoom = clamped;
    }

    public void focusOn(double worldX, double worldY, double desiredZoom) {
        this.targetCenterX = worldX;
        this.targetCenterY = worldY;
        this.targetZoom = clampZoom(desiredZoom);
    }

    public void panByScreenPixels(double deltaScreenX, double deltaScreenY) {
        double scale = BASE_GRID_PIXELS * zoom;
        if (scale <= 0.0001) {
            return;
        }
        double dx = -deltaScreenX / scale;
        double dy = -deltaScreenY / scale;
        centerX += dx;
        centerY += dy;
        targetCenterX = centerX;
        targetCenterY = centerY;
    }

    /**
     * Smoothly zooms around the cursor position so the world point under the mouse stays anchored.
     */
    public void zoomAtScreenPoint(double scrollDelta, double mouseX, double mouseY,
                                  int viewportX, int viewportY, int viewportW, int viewportH) {
        double worldBeforeX = screenToWorldX(mouseX, viewportX, viewportW);
        double worldBeforeY = screenToWorldY(mouseY, viewportY, viewportH);

        double factor = Math.pow(1.16, scrollDelta);
        double nextZoom = clampZoom(targetZoom * factor);
        targetZoom = nextZoom;

        double nextScale = BASE_GRID_PIXELS * nextZoom;
        double relX = (mouseX - (viewportX + viewportW * 0.5)) / nextScale;
        double relY = (mouseY - (viewportY + viewportH * 0.5)) / nextScale;
        targetCenterX = worldBeforeX - relX;
        targetCenterY = worldBeforeY - relY;
    }

    public void step(float partialTick) {
        double alpha = Math.min(1.0, Math.max(0.08, partialTick * 0.45));
        centerX += (targetCenterX - centerX) * alpha;
        centerY += (targetCenterY - centerY) * alpha;
        zoom += (targetZoom - zoom) * alpha;
    }

    public double worldToScreenX(double worldX, int viewportX, int viewportW) {
        return viewportX + viewportW * 0.5 + (worldX - centerX) * BASE_GRID_PIXELS * zoom;
    }

    public double worldToScreenY(double worldY, int viewportY, int viewportH) {
        return viewportY + viewportH * 0.5 + (worldY - centerY) * BASE_GRID_PIXELS * zoom;
    }

    public double screenToWorldX(double screenX, int viewportX, int viewportW) {
        return centerX + (screenX - (viewportX + viewportW * 0.5)) / (BASE_GRID_PIXELS * zoom);
    }

    public double screenToWorldY(double screenY, int viewportY, int viewportH) {
        return centerY + (screenY - (viewportY + viewportH * 0.5)) / (BASE_GRID_PIXELS * zoom);
    }

    /** Shows the middle of a chapter without changing the zoom. */
    public void centerOn(ChapterDefinition chapter) {
        double[] box = bounds(chapter);
        snapTo((box[0] + box[1]) * 0.5, (box[2] + box[3]) * 0.5, targetZoom);
    }

    /** Shows a whole chapter, as far as the smallest zoom allows. */
    public void fitChapter(ChapterDefinition chapter, int viewportW, int viewportH) {
        double[] box = bounds(chapter);
        for (ChapterImage image : chapter.images()) {
            double left = image.alignToCorner() ? image.x() : image.x() - image.width() / 2;
            double top = image.alignToCorner() ? image.y() : image.y() - image.height() / 2;
            box[0] = Math.min(box[0], left);
            box[1] = Math.max(box[1], left + image.width());
            box[2] = Math.min(box[2], top);
            box[3] = Math.max(box[3], top + image.height());
        }
        double spanX = Math.max(4.0, box[1] - box[0] + 3.0);
        double spanY = Math.max(4.0, box[3] - box[2] + 3.0);
        double fitZoom = Math.min(viewportW * 0.95 / (spanX * BASE_GRID_PIXELS),
                viewportH * 0.95 / (spanY * BASE_GRID_PIXELS));
        snapTo((box[0] + box[1]) * 0.5, (box[2] + box[3]) * 0.5, Math.min(1.2, fitZoom));
    }

    /** Smallest and largest x, then smallest and largest y of all quests and links. */
    private static double[] bounds(ChapterDefinition chapter) {
        DoubleSummaryStatistics x = new DoubleSummaryStatistics();
        DoubleSummaryStatistics y = new DoubleSummaryStatistics();
        for (QuestDefinition quest : chapter.quests()) {
            x.accept(quest.x());
            y.accept(quest.y());
        }
        for (QuestLink link : chapter.questLinks()) {
            x.accept(link.x());
            y.accept(link.y());
        }
        return x.getCount() == 0 ? new double[4] : new double[]{x.getMin(), x.getMax(), y.getMin(), y.getMax()};
    }

    private static double clampZoom(double z) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, z));
    }
}
