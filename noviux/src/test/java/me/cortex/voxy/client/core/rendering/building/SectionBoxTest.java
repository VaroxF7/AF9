package me.cortex.voxy.client.core.rendering.building;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The occlusion box of a section (RenderDataFactory.packAabb), read back the way section.glsl and raster.vert do. */
class SectionBoxTest {
    /** {first, last} block plane the drawn box covers on an axis (0 = x, 1 = y, 2 = z), with the margin of one block of raster.vert */
    private static int[] drawn(int aabb, int axis) {
        int offset = (aabb >> (5 * axis)) & 31;
        int size = ((aabb >> (15 + 5 * axis)) & 31) + 1;
        return new int[]{offset - 1, offset - 1 + size + 2};
    }

    @Test
    void everyBoxCoversItsFaces() {
        for (int min = 0; min <= 32; min++) {
            for (int max = min; max <= 32; max++) {
                for (int axis = 0; axis < 3; axis++) {
                    int[] lo = {0, 0, 0}, hi = {32, 32, 32};
                    lo[axis] = min;
                    hi[axis] = max;
                    int aabb = RenderDataFactory.packAabb(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]);
                    for (int other = 0; other < 3; other++) {
                        int[] box = drawn(aabb, other);
                        String what = "axis " + axis + " " + min + ".." + max + " seen on axis " + other;
                        assertTrue(box[0] <= lo[other] && box[1] >= hi[other], what);
                        //a box is never more than one block of margin plus the rounding of a flat side too big
                        assertTrue(box[0] >= lo[other] - 2 && box[1] <= hi[other] + 2, what);
                    }
                }
            }
        }
    }

    @Test
    void flatSectionDoesNotSpillIntoTheOtherAxes() {
        int aabb = RenderDataFactory.packAabb(3, 7, 5, 9, 7, 8);//one floor at y = 7
        assertEquals(3 | 7 << 5 | 5 << 10 | 5 << 15 | 2 << 25, aabb);
    }
}
