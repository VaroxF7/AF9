package me.cortex.voxy.seedgen.voxy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** What a fill builds, and what is left of that after the player stopped it. */
class RefineOnlyTest {
    private static final int NOT_STORED = new WrittenTiles().levelOf(0, 0, 5);

    @Test
    void aFillBuildsWhatIsMissingOrTooCoarse() {
        assertTrue(SeedFill.owes(NOT_STORED, 0, false));
        assertTrue(SeedFill.owes(NOT_STORED, 4, false));
        assertTrue(SeedFill.owes(1, 0, false));
        assertFalse(SeedFill.owes(1, 1, false));
        assertFalse(SeedFill.owes(0, 2, false));
    }

    @Test
    void aStoppedFillOnlyMakesFinerWhatIsStored() {
        assertFalse(SeedFill.owes(NOT_STORED, 0, true), "no new land");
        assertFalse(SeedFill.owes(NOT_STORED, 4, true), "no new land");
        for (int stored = 1; stored <= 4; stored++) assertTrue(SeedFill.owes(stored, 0, true), "level " + stored + " right in front of the player");
        assertFalse(SeedFill.owes(1, 1, true), "as fine as it is seen");
        assertFalse(SeedFill.owes(0, 0, true));
    }
}
