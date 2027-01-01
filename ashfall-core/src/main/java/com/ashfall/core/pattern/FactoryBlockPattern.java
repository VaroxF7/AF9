package com.ashfall.core.pattern;

import com.gregtechceu.gtceu.api.multiblock.MultiPredicate;
import com.gregtechceu.gtceu.api.multiblock.pattern.MultiblockPatternBuilder;
import com.gregtechceu.gtceu.api.multiblock.pattern.StructurePattern;
import com.gregtechceu.gtceu.api.multiblock.util.RelativeDirection;

import java.util.ArrayList;
import java.util.List;

/**
 * The structures of Ashfall's machines are written as they were for GregTech 7: aisles from the back to the front (the
 * controller's last), their rows from the bottom to the top, the characters of a row from left to right as seen from the
 * front. This puts them into GregTech 8's {@link MultiblockPatternBuilder}, which counts the other way round by default.
 */
public final class FactoryBlockPattern {

    private record Aisle(String[] rows, int[] repeats) {}

    private final MultiblockPatternBuilder builder;
    private final List<Aisle> aisles = new ArrayList<>();

    private FactoryBlockPattern(RelativeDirection chars, RelativeDirection rows, RelativeDirection aisles) {
        builder = MultiblockPatternBuilder.start(aisles, rows, chars);
    }

    public static FactoryBlockPattern start() {
        return start(RelativeDirection.LEFT, RelativeDirection.UP, RelativeDirection.FRONT);
    }

    /** The way the characters of a row, the rows of an aisle and the aisles go. */
    public static FactoryBlockPattern start(RelativeDirection chars, RelativeDirection rows, RelativeDirection aisles) {
        return new FactoryBlockPattern(chars, rows, aisles);
    }

    public FactoryBlockPattern aisle(String... rows) {
        aisles.add(new Aisle(rows, new int[] { 1, 1 }));
        return this;
    }

    /** How often the aisle before may stand in a row. */
    public FactoryBlockPattern setRepeatable(int min, int max) {
        int[] repeats = aisles.getLast().repeats;
        repeats[0] = min;
        repeats[1] = max;
        return this;
    }

    public FactoryBlockPattern setRepeatable(int count) {
        return setRepeatable(count, count);
    }

    public FactoryBlockPattern where(char symbol, MultiPredicate predicate) {
        builder.where(symbol, predicate);
        return this;
    }

    public StructurePattern build() {
        for (Aisle aisle : aisles) builder.sliceRepeatable(aisle.repeats[0], aisle.repeats[1], aisle.rows);
        return builder.build();
    }
}
