package com.ashfall.quests.search;

import com.ashfall.quests.model.ChapterDefinition;
import com.ashfall.quests.model.QuestBook;
import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * Fast, allocation-light fuzzy search engine across quest titles, subtitles, chapter names,
 * item/fluid task targets, and descriptions.
 */
public final class QuestFuzzySearch {

    private QuestFuzzySearch() {
    }

    public record SearchResult(
            ChapterDefinition chapter,
            QuestDefinition quest,
            int score,
            String matchedField
    ) {
    }

    public static List<SearchResult> search(
            QuestBook book,
            String query,
            Function<String, String> textResolver,
            int maxResults
    ) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String normQuery = query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = normQuery.split("\\s+");

        List<SearchResult> results = new ArrayList<>();
        for (ChapterDefinition ch : book.chapters()) {
            String chTitle = resolve(textResolver, ch.title()).toLowerCase(Locale.ROOT);
            for (QuestDefinition q : ch.quests()) {
                int bestScore = 0;
                String matchedField = "";

                String title = resolve(textResolver, q.displayTitle()).toLowerCase(Locale.ROOT);
                int s = scoreField(title, normQuery, tokens, 100);
                if (s > bestScore) {
                    bestScore = s;
                    matchedField = "title";
                }

                if (q.subtitle() != null) {
                    String sub = resolve(textResolver, q.subtitle()).toLowerCase(Locale.ROOT);
                    s = scoreField(sub, normQuery, tokens, 75);
                    if (s > bestScore) {
                        bestScore = s;
                        matchedField = "subtitle";
                    }
                }

                for (QuestTask t : q.tasks()) {
                    String target = switch (t) {
                        case QuestTask.ItemTask it -> it.matcher().primaryItemId() != null ? it.matcher().primaryItemId() : "";
                        case QuestTask.FluidTask ft -> ft.fluidId();
                        case QuestTask.DimensionTask dt -> dt.dimensionId();
                        case QuestTask.AdvancementTask at -> at.advancementId();
                        case QuestTask.CustomTask ct -> ct.customKey();
                        case QuestTask.WorldTask world -> world.target();
                        case QuestTask.CheckmarkTask ck -> ck.title() != null ? resolve(textResolver, ck.title()) : "";
                    };
                    if (!target.isEmpty()) {
                        s = scoreField(target.toLowerCase(Locale.ROOT), normQuery, tokens, 85);
                        if (s > bestScore) {
                            bestScore = s;
                            matchedField = "task";
                        }
                    }
                }

                s = scoreField(chTitle, normQuery, tokens, 45);
                if (s > bestScore) {
                    bestScore = s;
                    matchedField = "chapter";
                }

                if (bestScore == 0 && !q.description().isEmpty()) {
                    for (String line : q.description()) {
                        String resolvedLine = resolve(textResolver, line).toLowerCase(Locale.ROOT);
                        s = scoreField(resolvedLine, normQuery, tokens, 35);
                        if (s > bestScore) {
                            bestScore = s;
                            matchedField = "description";
                        }
                    }
                }

                if (bestScore > 0) {
                    results.add(new SearchResult(ch, q, bestScore, matchedField));
                }
            }
        }

        results.sort(Comparator.comparingInt(SearchResult::score).reversed()
                .thenComparing(r -> r.quest().displayTitle()));
        if (maxResults > 0 && results.size() > maxResults) {
            return List.copyOf(results.subList(0, maxResults));
        }
        return List.copyOf(results);
    }

    private static String resolve(Function<String, String> resolver, String raw) {
        if (raw == null) {
            return "";
        }
        return resolver == null ? raw : resolver.apply(raw);
    }

    static int scoreField(String text, String fullQuery, String[] tokens, int weight) {
        if (text.isEmpty()) {
            return 0;
        }
        if (text.equals(fullQuery)) {
            return weight * 4;
        }
        if (text.startsWith(fullQuery)) {
            return weight * 3;
        }
        int idx = text.indexOf(fullQuery);
        if (idx >= 0) {
            int boundaryBonus = (idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1))) ? 30 : 0;
            return weight * 2 + boundaryBonus - Math.min(idx, 25);
        }
        // Multi-token AND match
        if (tokens.length > 1) {
            int matched = 0;
            for (String tok : tokens) {
                if (text.contains(tok)) {
                    matched++;
                }
            }
            if (matched == tokens.length) {
                return (int) (weight * 1.5);
            }
        }
        // Ordered subsequence fuzzy match
        int subScore = subsequenceScore(text, fullQuery);
        if (subScore > 0) {
            return Math.max(1, (weight * subScore) / 100);
        }
        return 0;
    }

    private static int subsequenceScore(String text, String query) {
        int qi = 0;
        int consecutive = 0;
        int maxConsecutive = 0;
        int firstMatch = -1;
        for (int ti = 0; ti < text.length() && qi < query.length(); ti++) {
            if (text.charAt(ti) == query.charAt(qi)) {
                if (firstMatch < 0) {
                    firstMatch = ti;
                }
                qi++;
                consecutive++;
                if (consecutive > maxConsecutive) {
                    maxConsecutive = consecutive;
                }
            } else {
                consecutive = 0;
            }
        }
        if (qi < query.length()) {
            return 0;
        }
        int compactness = Math.max(10, 60 - Math.min(50, firstMatch));
        int streakBonus = (maxConsecutive * 40) / Math.max(1, query.length());
        return Math.min(95, compactness + streakBonus);
    }
}
