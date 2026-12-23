package me.cortex.voxy.client.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VramBudgetTest {
    private static final int FIXED = 256;//64 MB atlas + 192 MB node, command and upload buffers
    private static final int FIXED_BEFORE = 704;//with the 512 MB atlas

    private static int budgetBefore(long detected) {
        return (int) Math.max(1536 + FIXED_BEFORE, Math.min(4096 + FIXED_BEFORE, detected / 4));
    }

    @Test
    void theFixedPartIsWhatTheTestAssumes() {
        assertEquals(FIXED, VramBudget.fixedLodMb(), 22);//the mips add a third to the atlas
    }

    @Test
    void theGeometryBufferKeepsItsSizeOnEveryCard() {
        for (long card : new long[]{4096, 6144, 8192, 12288, 16384, 20480, 24576, 32768}) {
            int before = budgetBefore(card) - FIXED_BEFORE, now = VramBudget.autoLodBudgetMb(card, FIXED) - FIXED;
            assertEquals(before, now, "card with " + card + " MB");
        }
    }

    @Test
    void unknownCardGetsOneGigabyte() {
        assertEquals(1024 + FIXED, VramBudget.autoLodBudgetMb(-1, FIXED));
    }
}
