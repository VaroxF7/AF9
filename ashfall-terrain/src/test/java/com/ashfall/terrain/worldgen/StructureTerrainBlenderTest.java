package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.IntBinaryOperator;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.worldgen.StructureTerrainBlender.AdjustmentMode;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.BlendResult;
import com.ashfall.terrain.worldgen.StructureTerrainBlender.FootprintRegion;

class StructureTerrainBlenderTest {

    @Test
    void downhillOutpostBlendsSmoothlyWithRoundedCornersAndNoMonolithWalls() {
        List<FootprintRegion> regions = List.of(
                new FootprintRegion(0, 15, 100, 130, 0, 15, 101, AdjustmentMode.BEARD_THIN, false)
        );

        // Directly under tower footprint stays pinned at groundY - 1 = 100
        BlendResult center = StructureTerrainBlender.blendColumn(8, 8, 86, -64, 319, regions);
        assertEquals(100, center.surfaceY());
        assertEquals(1.0, center.blendWeight(), 1e-6);

        // Outside the east wall on a 14-block dropoff: smoothly ramps down without a vertical cliff
        int prevY = center.surfaceY();
        int maxStep = 0;
        for (int wx = 16; wx <= 30; wx++) {
            BlendResult res = StructureTerrainBlender.blendColumn(wx, 8, 86, -64, 319, regions);
            int step = Math.abs(prevY - res.surfaceY());
            if (step > maxStep) {
                maxStep = step;
            }
            assertTrue(res.surfaceY() <= prevY, "Downhill skirt should descend monotonically at x=" + wx);
            prevY = res.surfaceY();
        }
        assertTrue(maxStep <= 3, "Expected smooth hillside slope without sheer cliffs, got maxStep=" + maxStep);

        // Verify circular/Euclidean corners: at (dx=9, dz=9), dist=12.73 >= 11.8 so untouched (not a square box)
        BlendResult farCorner = StructureTerrainBlender.blendColumn(24, 24, 86, -64, 319, regions);
        assertEquals(86, farCorner.surfaceY());
        assertEquals(0.0, farCorner.blendWeight(), 1e-6);

        // Verify old 11-block outer wall bug is gone: at dx=10, terrain has blended almost completely back to 86
        BlendResult outerMargin = StructureTerrainBlender.blendColumn(25, 8, 86, -64, 319, regions);
        assertTrue(outerMargin.surfaceY() < 90, "Outer 10-block margin should taper down, got " + outerMargin.surfaceY());
    }

    @Test
    void multiPieceHillsideOutpostBridgesSmoothlyAcrossDifferentElevations() {
        // Watchtower lower at y=148, uphill feature_targets higher at y=156, separated by a 10-block hillside gap
        List<FootprintRegion> regions = List.of(
                new FootprintRegion(0, 15, 149, 179, 0, 15, 149, AdjustmentMode.BEARD_THIN, false),
                new FootprintRegion(-14, -11, 157, 160, 2, 8, 157, AdjustmentMode.BEARD_THIN, false)
        );
        IntBinaryOperator slopeHeight = (wx, wz) -> (int) Math.round(148.0 - wx * 0.55);

        assertEquals(156, StructureTerrainBlender.blendColumn(-12, 5, slopeHeight.applyAsInt(-12, 5), -64, 319, regions).surfaceY());
        assertEquals(148, StructureTerrainBlender.blendColumn(5, 5, slopeHeight.applyAsInt(5, 5), -64, 319, regions).surfaceY());

        int prev = StructureTerrainBlender.blendColumn(-26, 5, slopeHeight.applyAsInt(-26, 5), -64, 319, regions).surfaceY();
        int maxStep = 0;
        for (int wx = -25; wx <= 28; wx++) {
            int cur = StructureTerrainBlender.blendColumn(wx, 5, slopeHeight.applyAsInt(wx, 5), -64, 319, regions).surfaceY();
            maxStep = Math.max(maxStep, Math.abs(cur - prev));
            prev = cur;
        }
        assertTrue(maxStep <= 3, "Cross-section across hillside outpost should stay walkable/smooth, maxStep=" + maxStep);
    }

    @Test
    void subterraneanStructuresNeverCarveSurfaceCraters() {
        List<FootprintRegion> regions = List.of(
                new FootprintRegion(-20, 20, -51, -20, -20, 20, -51, AdjustmentMode.BEARD_BOX, false),
                new FootprintRegion(-12, 12, -10, 18, -12, 12, -10, AdjustmentMode.BURY, false)
        );
        for (int x = -32; x <= 32; x += 4) {
            for (int z = -32; z <= 32; z += 4) {
                BlendResult res = StructureTerrainBlender.blendColumn(x, z, 70, -64, 319, regions);
                assertEquals(70, res.surfaceY(), "Underground structure must never alter overworld surface");
                assertEquals(0.0, res.blendWeight(), 1e-6);
            }
        }
    }

    @Test
    void influenceVanishesStrictlyBefore12BlockChunkReferenceMargin() {
        List<FootprintRegion> regions = List.of(
                new FootprintRegion(0, 15, 90, 110, 0, 15, 91, AdjustmentMode.BEARD_THIN, false)
        );
        // At wx = 27 (dx = 12), StructureStart's 12-block chunk margin ends -> blend must already be 0
        BlendResult boundary = StructureTerrainBlender.blendColumn(27, 8, 72, -64, 319, regions);
        assertEquals(72, boundary.surfaceY());
        assertEquals(0.0, boundary.blendWeight(), 1e-6);
    }

    @Test
    void outpostPieceGroundingAllowsGentleHillsAndRejectsRiversOrCliffs() {
        List<FootprintRegion> validOutpost = List.of(
                new FootprintRegion(0, 15, 72, 102, 0, 15, 72, AdjustmentMode.BEARD_THIN, false),
                new FootprintRegion(20, 26, 75, 79, 4, 10, 75, AdjustmentMode.BEARD_THIN, false)
        );
        IntBinaryOperator gentleHill = (x, z) -> 68 + Math.max(0, Math.min(8, x / 3));
        assertTrue(StructureTerrainBlender.arePieceBoundsGrounded(validOutpost, gentleHill, 62));

        // Peripheral cage submerged in river channel
        List<FootprintRegion> riverSubmerged = List.of(
                new FootprintRegion(0, 15, 65, 95, 0, 15, 65, AdjustmentMode.BEARD_THIN, false),
                new FootprintRegion(20, 26, 61, 65, 4, 10, 61, AdjustmentMode.BEARD_THIN, false)
        );
        IntBinaryOperator riverBank = (x, z) -> x >= 18 ? 58 : 65;
        assertFalse(StructureTerrainBlender.arePieceBoundsGrounded(riverSubmerged, riverBank, 62));

        // Sheer mountain cliff hanging one piece high above drop
        IntBinaryOperator sheerCliff = (x, z) -> x <= 5 ? 74 : 58;
        assertFalse(StructureTerrainBlender.arePieceBoundsGrounded(validOutpost, sheerCliff, 62));
    }

    @Test
    void mansionFootprintCheckRejectsRiversAndSteepCliffs() {
        IntBinaryOperator gentleForest = (x, z) -> 70 + (Math.abs(x) + Math.abs(z)) / 18;
        assertTrue(StructureTerrainBlender.isFootprintFlatDryGround(-32, 32, -32, 32, gentleForest, 62, 8, 12));

        // Narrow river channel cutting across one side of a 64x64 mansion footprint
        IntBinaryOperator riverGorge = (x, z) -> (x >= 10 && x <= 22) ? 58 : 74;
        assertFalse(StructureTerrainBlender.isFootprintFlatDryGround(-32, 32, -32, 32, riverGorge, 62, 8, 12));

        // Steep 24-block drop on dry hillside (would create a massive cobblestone wall)
        IntBinaryOperator steepSlope = (x, z) -> x < 0 ? 96 : 72;
        assertFalse(StructureTerrainBlender.isFootprintFlatDryGround(-32, 32, -32, 32, steepSlope, 62, 8, 12));
    }

    @Test
    void villagePlateauLevelsHighAndLowGroundToOneHeight() {
        // Two village pieces on the same ground level (y=70 -> surface block 69), padded by 3 blocks like the generator does.
        List<FootprintRegion> regions = List.of(
                new FootprintRegion(-3, 18, 70, 80, -3, 18, 70, AdjustmentMode.PLATEAU, false),
                new FootprintRegion(15, 36, 70, 80, -3, 18, 70, AdjustmentMode.PLATEAU, false)
        );

        // A 20-block high hill inside the plateau is cut down to the village level (the underground-structure
        // protection used for other adjustments must not keep the hill).
        assertEquals(69, StructureTerrainBlender.blendColumn(8, 8, 90, -64, 319, regions).surfaceY());
        // A hollow is filled up to it.
        assertEquals(69, StructureTerrainBlender.blendColumn(30, 8, 60, -64, 319, regions).surfaceY());
        // Far away the natural terrain is untouched.
        assertEquals(90, StructureTerrainBlender.blendColumn(80, 8, 90, -64, 319, regions).surfaceY());
    }

    @Test
    void villageSkirtRampsBackLikeAHillsideAndStaysInsideTheReferencedArea() {
        // a village floor at 69 cut 20 blocks into a hill at 89
        List<FootprintRegion> regions = List.of(new FootprintRegion(-3, 18, 70, 80, -3, 18, 70, AdjustmentMode.PLATEAU, false));
        int prev = StructureTerrainBlender.blendColumn(18, 8, 89, -64, 319, regions).surfaceY();
        assertEquals(69, prev);
        int maxStep = 0;
        for (int x = 19; x <= 18 + 40; x++) {
            int y = StructureTerrainBlender.blendColumn(x, 8, 89, -64, 319, regions).surfaceY();
            maxStep = Math.max(maxStep, Math.abs(y - prev));
            assertTrue(y >= prev, "the ramp only climbs back to the hill");
            prev = y;
        }
        assertEquals(89, prev, "the hill is untouched further out");
        assertTrue(maxStep <= 2, "a hillside, not a cliff wall: steepest step " + maxStep);
        // the skirt ends inside the area the generator references the village from (vanilla's 12 blocks plus the extra margin)
        int reach = 18 + StructureTerrainBlender.VILLAGE_REACH - StructureTerrainBlender.VILLAGE_PAD;
        assertEquals(89, StructureTerrainBlender.blendColumn(reach, 8, 89, -64, 319, regions).surfaceY());
        assertTrue(StructureTerrainBlender.VILLAGE_REACH <= 12 + StructureTerrainBlender.VILLAGE_REFERENCE_MARGIN);
        // and a filled hollow ramps down the same way
        int fillPrev = 69;
        for (int x = 19; x <= 18 + 40; x++) {
            int y = StructureTerrainBlender.blendColumn(x, 8, 49, -64, 319, regions).surfaceY();
            assertTrue(Math.abs(y - fillPrev) <= 2, "filled ground ramps down evenly at x " + x);
            fillPrev = y;
        }
        assertEquals(49, fillPrev);
    }

    @Test
    void rockRoofUnderVillagePiecesButNotUnderDeepOrBuriedStructures() {
        FootprintRegion village = new FootprintRegion(0, 15, 70, 80, 0, 15, 70, AdjustmentMode.PLATEAU, false);
        assertEquals(StructureTerrainBlender.STRUCTURE_CAVE_ROOF, StructureTerrainBlender.caveRoofDepth(8, 8, 69, List.of(village)));
        int beside = StructureTerrainBlender.caveRoofDepth(19, 8, 69, List.of(village));
        assertTrue(beside > 0 && beside < StructureTerrainBlender.STRUCTURE_CAVE_ROOF, "thins out beside the piece: " + beside);
        assertEquals(0, StructureTerrainBlender.caveRoofDepth(15 + 9, 8, 69, List.of(village)));
        // an Ancient City far under the ground and a buried stronghold keep the caves around them
        FootprintRegion deep = new FootprintRegion(0, 15, -51, -30, 0, 15, -51, AdjustmentMode.BEARD_BOX, false);
        assertEquals(0, StructureTerrainBlender.caveRoofDepth(8, 8, 90, List.of(deep)));
        FootprintRegion buried = new FootprintRegion(0, 15, 40, 60, 0, 15, 40, AdjustmentMode.BURY, false);
        assertEquals(0, StructureTerrainBlender.caveRoofDepth(8, 8, 70, List.of(buried)));
    }
}
