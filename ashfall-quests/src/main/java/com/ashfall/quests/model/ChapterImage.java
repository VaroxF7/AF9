package com.ashfall.quests.model;

import java.util.List;
import java.util.Objects;

/**
 * Decorative or informational image rendered on a chapter canvas.
 */
public record ChapterImage(
        String image,
        double x,
        double y,
        double width,
        double height,
        double rotation,
        List<String> hover
) {
    public ChapterImage {
        Objects.requireNonNull(image, "image");
        hover = hover == null ? List.of() : List.copyOf(hover);
    }
}
