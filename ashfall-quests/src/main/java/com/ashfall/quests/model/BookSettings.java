package com.ashfall.quests.model;

import java.util.Map;

/**
 * Settings of the whole quest book.
 *
 * @param langRemaps  old to new prefixes of translation keys; the old key is used where the new one has no text
 * @param texts       translations that came with the quest files, used where the game has none
 * @param description where the book was read from, for log and chat messages
 */
public record BookSettings(
        boolean pauseGame,
        boolean disableGui,
        String lockMessage,
        int detectionDelay,
        boolean showLockIcons,
        boolean hideExcludedQuests,
        Map<String, String> langRemaps,
        Map<String, String> texts,
        String description
) {
    public static final BookSettings DEFAULT =
            new BookSettings(false, false, "", 20, true, false, Map.of(), Map.of(), "");

    public BookSettings {
        lockMessage = lockMessage == null ? "" : lockMessage;
        detectionDelay = Math.clamp(detectionDelay, 1, 200);
        langRemaps = langRemaps == null ? Map.of() : Map.copyOf(langRemaps);
        texts = texts == null ? Map.of() : Map.copyOf(texts);
    }
}
