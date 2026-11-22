package me.cortex.voxy.client.core.rendering.building;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SectionAabbPackingTest {

    @Test
    void flatSinglePlaneDoesNotCorruptUpperBits() {
        // Simulates a 1-voxel-thick flat ocean/plains slice at Y = 12 (minY=12, maxY=13), X=[2..10], Z=[5..20]
        int aabb = RenderDataFactory.packSectionAabb(2, 12, 5, 10, 13, 20);

        int minX = aabb & 31;
        int minY = (aabb >>> 5) & 31;
        int minZ = (aabb >>> 10) & 31;
        int sx = (aabb >>> 15) & 31;
        int sy = (aabb >>> 20) & 31;
        int sz = (aabb >>> 25) & 31;

        assertEquals(2, minX);
        assertEquals(12, minY);
        assertEquals(5, minZ);
        assertEquals(7, sx);
        assertEquals(0, sy);
        assertEquals(14, sz);
        assertEquals(0, aabb >>> 30);
    }

    @Test
    void degenerateEqualBoundsClampSafelyToZeroInsteadOfNegativeShift() {
        int aabb = RenderDataFactory.packSectionAabb(4, 12, 6, 4, 12, 6);

        assertEquals(4, aabb & 31);
        assertEquals(12, (aabb >>> 5) & 31);
        assertEquals(6, (aabb >>> 10) & 31);
        assertEquals(0, (aabb >>> 15) & 31);
        assertEquals(0, (aabb >>> 20) & 31);
        assertEquals(0, (aabb >>> 25) & 31);
        assertEquals(0, aabb >>> 30);
    }

    @Test
    void fullSectionPacksMaxExtents() {
        int aabb = RenderDataFactory.packSectionAabb(0, 0, 0, 32, 32, 32);

        assertEquals(0, aabb & 31);
        assertEquals(0, (aabb >>> 5) & 31);
        assertEquals(0, (aabb >>> 10) & 31);
        assertEquals(31, (aabb >>> 15) & 31);
        assertEquals(31, (aabb >>> 20) & 31);
        assertEquals(31, (aabb >>> 25) & 31);
    }

    @Test
    void noCutoutBit30PreservesAllAabbBoundsBits() {
        int solid = RenderDataFactory.packSectionAabb(3, 17, 29, 32, 32, 32, true);
        int cutout = RenderDataFactory.packSectionAabb(3, 17, 29, 32, 32, 32, false);

        assertNotEquals(0, solid & RenderDataFactory.AABB_NO_CUTOUT_BIT);
        assertEquals(0, cutout & RenderDataFactory.AABB_NO_CUTOUT_BIT);
        // Bits 0..29 must be bit-for-bit identical so extractAABBOffset/extractAABBSize never see bit 30
        assertEquals(cutout & 0x3FFFFFFF, solid & 0x3FFFFFFF);
        assertEquals(3, solid & 31);
        assertEquals(17, (solid >>> 5) & 31);
        assertEquals(29, (solid >>> 10) & 31);
        assertEquals(28, (solid >>> 15) & 31);
        assertEquals(14, (solid >>> 20) & 31);
        assertEquals(2, (solid >>> 25) & 31);
    }
}
