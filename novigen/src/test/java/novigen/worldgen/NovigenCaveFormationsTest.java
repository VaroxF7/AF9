package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import net.minecraft.world.level.block.state.properties.DripstoneThickness;

/** The rules of the cave spikes that do not need a world: TFC's size rolls and the thickness from the tip to the base. */
class NovigenCaveFormationsTest {

    @Test
    void sizeRollsFollowTfc() {
        assertEquals(2, NovigenCaveFormations.smallLength(0.0f));
        assertEquals(2, NovigenCaveFormations.smallLength(0.19f));
        assertEquals(3, NovigenCaveFormations.smallLength(0.2f));
        assertEquals(3, NovigenCaveFormations.smallLength(0.99f));
        assertEquals(5, NovigenCaveFormations.SMALL_RARITY);
        assertEquals(167, NovigenCaveFormations.LARGE_RARITY);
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
