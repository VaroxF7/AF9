package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import net.minecraft.world.level.block.state.properties.DripstoneThickness;

/** The rules of the cave spikes that do not need a world: TFC's size rolls and the thickness from the tip to the base. */
class TerraCaveFormationsTest {

    @Test
    void sizeRollsFollowTfc() {
        assertEquals(2, TerraCaveFormations.smallLength(0.0f));
        assertEquals(2, TerraCaveFormations.smallLength(0.19f));
        assertEquals(3, TerraCaveFormations.smallLength(0.2f));
        assertEquals(3, TerraCaveFormations.smallLength(0.99f));
        assertEquals(8, TerraCaveFormations.SMALL_RARITY);
        assertEquals(167, TerraCaveFormations.LARGE_RARITY);
    }

    @Test
    void thicknessRunsFromTipToBase() {
        assertEquals(DripstoneThickness.TIP, TerraCaveFormations.thickness(0, 1, false));
        assertEquals(DripstoneThickness.TIP_MERGE, TerraCaveFormations.thickness(0, 4, true));
        assertEquals(DripstoneThickness.FRUSTUM, TerraCaveFormations.thickness(1, 2, false));
        assertEquals(DripstoneThickness.BASE, TerraCaveFormations.thickness(2, 3, false));
        assertEquals(DripstoneThickness.MIDDLE, TerraCaveFormations.thickness(2, 5, false));
        assertEquals(DripstoneThickness.BASE, TerraCaveFormations.thickness(4, 5, false));
    }
}
