package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import net.minecraft.world.level.block.state.properties.DripstoneThickness;

/** The planning rules of the cave formations: always headroom, columns only where they fit, a tip at the free end and a base at the rock. */
class NovigenCaveFormationsTest {

    @Test
    void neverBlocksTheWalkway() {
        Random r = new Random(7);
        for (int gap = 4; gap <= 60; gap++) {
            for (int i = 0; i < 400; i++) {
                int[] p = NovigenCaveFormations.plan(gap, true, true, 1.0f, r);
                boolean column = p[0] > 0 && p[1] > 0 && p[0] + p[1] == gap;
                if (column) {
                    assertTrue(gap >= 6 && gap <= 20, "column in gap " + gap);
                } else {
                    assertTrue(p[0] + p[1] <= gap - NovigenCaveFormations.HEADROOM, "formations " + p[0] + "+" + p[1] + " in gap " + gap);
                }
                assertTrue(p[0] <= NovigenCaveFormations.MAX_LENGTH && p[1] <= NovigenCaveFormations.MAX_LENGTH);
            }
        }
    }

    @Test
    void bigCavernsGetLongFormationsAndSomeColumns() {
        Random r = new Random(11);
        int longest = 0;
        int columns = 0;
        for (int i = 0; i < 3000; i++) {
            int[] p = NovigenCaveFormations.plan(14, true, true, 1.0f, r);
            longest = Math.max(longest, Math.max(p[0], p[1]));
            if (p[0] > 0 && p[1] > 0 && p[0] + p[1] == 14) columns++;
        }
        assertTrue(columns > 300 && columns < 900, "columns " + columns);
        assertTrue(longest >= 5, "longest " + longest);
        // no ceiling: no stalactite; no floor: no stalagmite
        int[] floorOnly = NovigenCaveFormations.plan(20, false, true, 1.0f, new Random(1));
        assertEquals(0, floorOnly[0]);
        int[] ceilingOnly = NovigenCaveFormations.plan(20, true, false, 1.0f, new Random(1));
        assertEquals(0, ceilingOnly[1]);
    }

    @Test
    void thicknessRunsFromTipToBase() {
        assertEquals(DripstoneThickness.TIP, NovigenCaveFormations.thickness(0, 1, false));
        assertEquals(DripstoneThickness.TIP_MERGE, NovigenCaveFormations.thickness(0, 4, true));
        assertEquals(DripstoneThickness.FRUSTUM, NovigenCaveFormations.thickness(1, 2, false));
        assertEquals(DripstoneThickness.BASE, NovigenCaveFormations.thickness(2, 3, false));
        assertEquals(DripstoneThickness.MIDDLE, NovigenCaveFormations.thickness(2, 5, false));
        assertEquals(DripstoneThickness.BASE, NovigenCaveFormations.thickness(4, 5, false));
    }
}
