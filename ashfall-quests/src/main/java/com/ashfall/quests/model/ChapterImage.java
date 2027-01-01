package com.ashfall.quests.model;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Decorative or informational image rendered on a chapter canvas.
 *
 * @param order         images with a higher number are drawn on top of those with a lower one
 * @param alignToCorner x and y are the top left corner instead of the centre
 * @param click         a web address, a quest or chapter id, or {@code command:...}; empty for nothing
 * @param dependency    the image is only shown once this quest is complete
 */
public record ChapterImage(
        String image,
        double x,
        double y,
        double width,
        double height,
        double rotation,
        List<String> hover,
        int color,
        int alpha,
        int order,
        boolean alignToCorner,
        String click,
        @Nullable String dependency
) {
    public ChapterImage {
        Objects.requireNonNull(image, "image");
        hover = hover == null ? List.of() : List.copyOf(hover);
        click = click == null ? "" : click;
    }

    public ChapterImage(String image, double x, double y, double width, double height, double rotation, List<String> hover) {
        this(image, x, y, width, height, rotation, hover, 0xFFFFFF, 255, 0, false, "", null);
    }
}
