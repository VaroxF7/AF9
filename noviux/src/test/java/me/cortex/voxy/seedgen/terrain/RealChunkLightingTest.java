package me.cortex.voxy.seedgen.terrain;

import me.cortex.voxy.common.voxelization.ILightingSupplier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RealChunkLightingTest {

    @Test
    void packLightUsesHighNibbleForBlockAndLowNibbleForSky() {
        byte packed = RealChunkLighting.LightVolume.packLight(12, 9);
        assertEquals((byte) 0xC9, packed);
        assertEquals((byte) 0x0F, RealChunkLighting.LightVolume.packLight(0, 15));
        assertEquals((byte) 0xF0, RealChunkLighting.LightVolume.packLight(15, 0));
    }

    @Test
    void openSkyDarkensBelowOpaqueRoofAndSpillsUnderOverhang() {
        RealChunkLighting.LightVolume vol = new RealChunkLighting.LightVolume();
        vol.reset(0, 1); // ySize = 32 (py = 0..31)

        // Place an opaque stone overhang across x = [0..8], z = [4..12] at py = 20.
        for (int z = 4; z <= 12; z++) {
            for (int x = 0; x <= 8; x++) {
                vol.setVoxel(x, 20, z, 15, 0);
            }
        }
        // Seal back/sides of an enclosed room from py = 0..19 at x = 0 and z = 4, z = 12,
        // leaving only x = 9 open to the sky at py = 19.
        for (int py = 0; py < 20; py++) {
            for (int z = 4; z <= 12; z++) {
                vol.setVoxel(0, py, z, 15, 0);
            }
            for (int x = 0; x <= 8; x++) {
                vol.setVoxel(x, py, 4, 15, 0);
                vol.setVoxel(x, py, 12, 15, 0);
            }
        }

        vol.compute(true);

        // Open sky column at (10, *, 8) stays 15 top-to-bottom.
        assertEquals(15, vol.getSkyLight(10, 31, 8));
        assertEquals(15, vol.getSkyLight(10, 20, 8));
        assertEquals(15, vol.getSkyLight(10, 0, 8));

        // Open sky adjacent to entrance (x = 9, py = 19, z = 8) is 15 -> spills into overhang:
        // x = 8 -> 14, x = 7 -> 13, x = 6 -> 12, x = 1 -> 7.
        assertEquals(15, vol.getSkyLight(9, 19, 8));
        assertEquals(14, vol.getSkyLight(8, 19, 8));
        assertEquals(13, vol.getSkyLight(7, 19, 8));
        assertEquals(12, vol.getSkyLight(6, 19, 8));
        assertEquals(7, vol.getSkyLight(1, 19, 8));

        // Solid stone itself stays at 0 light.
        assertEquals(0, vol.getSkyLight(5, 20, 8));
    }

    @Test
    void deepSealedCaveReceivesZeroSkyLightAndAttenuatesWaterLeaves() {
        RealChunkLighting.LightVolume vol = new RealChunkLighting.LightVolume();
        vol.reset(0, 1);

        // Build completely sealed stone box x=[2..6], z=[2..6], py=[2..8] (floor py=2, ceiling py=8).
        for (int py = 2; py <= 8; py++) {
            for (int z = 2; z <= 6; z++) {
                for (int x = 2; x <= 6; x++) {
                    boolean border = (py == 2 || py == 8 || x == 2 || x == 6 || z == 2 || z == 6);
                    if (border) {
                        vol.setVoxel(x, py, z, 15, 0);
                    }
                }
            }
        }

        // Water column (opacity = 1) at (12, 20..24, 12) over seafloor stone at (12, 19, 12).
        for (int py = 20; py <= 24; py++) {
            vol.setVoxel(12, py, 12, 1, 0);
        }
        vol.setVoxel(12, 19, 12, 15, 0);

        vol.compute(true);

        // Sealed cave interior is completely dark (0 sky light).
        assertEquals(0, vol.getSkyLight(4, 5, 4));
        assertEquals(0, vol.getSkyLight(3, 3, 3));

        // Above water is 15, top water at py=24 drops by 1 -> 14, then vertical column attenuates:
        // note lateral open-sky air at x=11/13 has 15, which spills sideways into water at 15 - 1 = 14!
        assertEquals(15, vol.getSkyLight(12, 25, 12));
        assertEquals(14, vol.getSkyLight(12, 24, 12));

        // Now test pure vertical attenuation inside a 5x5 water pool so horizontal neighbors are also water:
        RealChunkLighting.LightVolume pool = new RealChunkLighting.LightVolume();
        pool.reset(0, 1);
        for (int py = 10; py <= 15; py++) {
            for (int z = 5; z <= 9; z++) {
                for (int x = 5; x <= 9; x++) {
                    pool.setVoxel(x, py, z, 1, 0);
                }
            }
        }
        pool.compute(true);
        assertEquals(15, pool.getSkyLight(7, 16, 7));
        assertEquals(14, pool.getSkyLight(7, 15, 7));
        assertEquals(13, pool.getSkyLight(7, 14, 7));
        assertEquals(12, pool.getSkyLight(7, 13, 7));
    }

    @Test
    void blockEmittersPropagateAcrossChunkMarginAndRespectWallsAndNegativeSections() {
        RealChunkLighting.LightVolume vol = new RealChunkLighting.LightVolume();
        vol.reset(-4, -3); // py = 0..31; sy=-4 is py 0..15, sy=-3 is py 16..31

        // Place an opaque emitter (e.g. lit furnace/jack-o'-lantern: opacity=15, emission=15) across border at localX=-2!
        vol.setVoxel(-2, 18, 8, 15, 15);
        // Place an opaque wall at localX=1 blocking straight ray at py=18.
        vol.setVoxel(1, 18, 8, 15, 0);

        vol.compute(false); // Nether-like dimension: zero sky light everywhere.

        // Source block itself has blockLight = 15, skyLight = 0.
        assertEquals(15, vol.getBlockLight(-2, 18, 8));
        assertEquals(0, vol.getSkyLight(-2, 18, 8));

        // Crosses border cleanly into center chunk: localX=-1 -> 14, localX=0 -> 13.
        assertEquals(14, vol.getBlockLight(-1, 18, 8));
        assertEquals(13, vol.getBlockLight(0, 18, 8));
        // Blocked by wall at localX=1.
        assertEquals(0, vol.getBlockLight(1, 18, 8));
        // Goes around wall via py=19 (or z=7/9): (0,18,8)=13 -> (0,19,8)=12 -> (1,19,8)=11 -> (2,19,8)=10 -> (2,18,8)=9.
        assertEquals(9, vol.getBlockLight(2, 18, 8));

        // Verify negative section supplier alignment for sy = -3 -> pyBase = 16 -> ly = 2 == py = 18.
        ILightingSupplier supplier = vol.supplierForSection(-3);
        assertEquals(RealChunkLighting.LightVolume.packLight(13, 0), supplier.supply(0, 2, 8));
        assertEquals(RealChunkLighting.LightVolume.packLight(9, 0), supplier.supply(2, 2, 8));
    }
}
