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

    @Test
    void mortonSpatialClusteringPreservesAllQuadsAndGroupsBy3DOctants() {
        long[] input = new long[48];
        for (int i = 0; i < input.length; i++) {
            int x = (i * 7) & 31;
            int y = (i * 13) & 31;
            int z = (i * 19) & 31;
            long pos = ((long) x << 21) | ((long) y << 16) | ((long) z << 11) | (i & 7);
            long payload = ((long) (i + 1) << 32) | pos;
            input[i] = payload;
        }
        long srcBuf = org.lwjgl.system.MemoryUtil.nmemAlloc(input.length * 8L);
        long dstBuf = org.lwjgl.system.MemoryUtil.nmemAlloc(input.length * 8L);
        try {
            for (int i = 0; i < input.length; i++) {
                org.lwjgl.system.MemoryUtil.memPutLong(srcBuf + i * 8L, input[i]);
            }
            int[] scratch = new int[64];
            RenderDataFactory.scatterMortonSpatial(srcBuf, dstBuf, input.length, scratch);

            int prevBin = -1;
            java.util.HashSet<Long> expected = new java.util.HashSet<>();
            for (long v : input) expected.add(v);
            java.util.HashSet<Long> actual = new java.util.HashSet<>();
            for (int i = 0; i < input.length; i++) {
                long q = org.lwjgl.system.MemoryUtil.memGetLong(dstBuf + i * 8L);
                int bin = RenderDataFactory.quadMortonBin6(q);
                assertTrue(bin >= prevBin, "Morton bin order violated: " + bin + " < " + prevBin);
                prevBin = bin;
                actual.add(q);
            }
            assertEquals(expected, actual, "Morton scatter dropped or duplicated quads");
        } finally {
            org.lwjgl.system.MemoryUtil.nmemFree(srcBuf);
            org.lwjgl.system.MemoryUtil.nmemFree(dstBuf);
        }
    }
}
