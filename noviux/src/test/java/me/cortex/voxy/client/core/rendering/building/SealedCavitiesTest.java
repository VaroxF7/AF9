package me.cortex.voxy.client.core.rendering.building;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SealedCavitiesTest {
    private static boolean get(int[] m, int x, int y, int z) {
        return ((m[y * 32 + z] >>> x) & 1) != 0;
    }

    /** reference: plain breadth first search over non-opaque cells from every non-opaque border cell; what it does not reach is sealed */
    private static boolean[] reference(int[] opaque) {
        boolean[] reached = new boolean[32 * 32 * 32];
        var q = new ArrayDeque<int[]>();
        for (int y = 0; y < 32; y++) for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
            boolean border = x == 0 || x == 31 || y == 0 || y == 31 || z == 0 || z == 31;
            if (border && !get(opaque, x, y, z)) {
                reached[x + 32 * z + 1024 * y] = true;
                q.add(new int[]{x, y, z});
            }
        }
        int[][] d = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!q.isEmpty()) {
            int[] c = q.poll();
            for (int[] o : d) {
                int x = c[0] + o[0], y = c[1] + o[1], z = c[2] + o[2];
                if (x < 0 || y < 0 || z < 0 || x > 31 || y > 31 || z > 31) continue;
                if (get(opaque, x, y, z) || reached[x + 32 * z + 1024 * y]) continue;
                reached[x + 32 * z + 1024 * y] = true;
                q.add(new int[]{x, y, z});
            }
        }
        boolean[] sealed = new boolean[32 * 32 * 32];
        for (int y = 0; y < 32; y++) for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
            sealed[x + 32 * z + 1024 * y] = !get(opaque, x, y, z) && !reached[x + 32 * z + 1024 * y];
        }
        return sealed;
    }

    private static void check(int[] opaque) {
        int[] sealed = new int[1024];
        boolean found = SealedCavities.find(opaque, sealed);
        boolean[] ref = reference(opaque);
        boolean refAny = false;
        for (boolean b : ref) refAny |= b;
        if (!found) {
            //either nothing is sealed, or the search gave up: giving up must leave the output empty (no culling)
            for (int v : sealed) assertEquals(0, v);
            return;
        }
        assertTrue(refAny);
        for (int y = 0; y < 32; y++) for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
            assertEquals(ref[x + 32 * z + 1024 * y], get(sealed, x, y, z), "cell " + x + "," + y + "," + z);
        }
    }

    @Test
    void randomNoise() {
        var r = new Random(1234);
        for (int density = 20; density <= 95; density += 5) {
            for (int rep = 0; rep < 40; rep++) {
                int[] opaque = new int[1024];
                for (int i = 0; i < 1024; i++) {
                    int v = 0;
                    for (int b = 0; b < 32; b++) if (r.nextInt(100) < density) v |= 1 << b;
                    opaque[i] = v;
                }
                check(opaque);
            }
        }
    }

    @Test
    void solidWithPocketsAndWorms() {
        var r = new Random(99);
        for (int rep = 0; rep < 200; rep++) {
            int[] opaque = new int[1024];
            java.util.Arrays.fill(opaque, -1);
            int carved = 0;
            //random pockets
            for (int p = 0; p < 6; p++) {
                int cx = r.nextInt(32), cy = r.nextInt(32), cz = r.nextInt(32), rad = 1 + r.nextInt(4);
                for (int y = Math.max(0, cy - rad); y <= Math.min(31, cy + rad); y++)
                    for (int z = Math.max(0, cz - rad); z <= Math.min(31, cz + rad); z++)
                        for (int x = Math.max(0, cx - rad); x <= Math.min(31, cx + rad); x++) {
                            opaque[y * 32 + z] &= ~(1 << x);
                            carved++;
                        }
            }
            //a random walk worm, sometimes reaching the border
            int x = 1 + r.nextInt(30), y = 1 + r.nextInt(30), z = 1 + r.nextInt(30);
            int len = r.nextInt(400);
            for (int s = 0; s < len; s++) {
                opaque[y * 32 + z] &= ~(1 << x);
                switch (r.nextInt(6)) {
                    case 0 -> x = Math.min(31, x + 1);
                    case 1 -> x = Math.max(0, x - 1);
                    case 2 -> y = Math.min(31, y + 1);
                    case 3 -> y = Math.max(0, y - 1);
                    case 4 -> z = Math.min(31, z + 1);
                    default -> z = Math.max(0, z - 1);
                }
            }
            check(opaque);
        }
    }

    @Test
    void diagonalGapDoesNotConnect() {
        //two cells that only touch along an edge are not connected for visibility of faces (faces are 6-neighbour), the reference uses the same rule
        int[] opaque = new int[1024];
        java.util.Arrays.fill(opaque, -1);
        opaque[10 * 32 + 10] &= ~(1 << 10);
        opaque[11 * 32 + 11] &= ~(1 << 10);
        check(opaque);
        int[] sealed = new int[1024];
        assertTrue(SealedCavities.find(opaque, sealed));
        assertTrue(get(sealed, 10, 10, 10));
        assertTrue(get(sealed, 10, 11, 11));
    }

    @Test
    void openCaveToBorderIsNeverSealed() {
        int[] opaque = new int[1024];
        java.util.Arrays.fill(opaque, -1);
        for (int x = 0; x <= 20; x++) opaque[16 * 32 + 16] &= ~(1 << x);//tunnel from the -x border inwards
        int[] sealed = new int[1024];
        assertFalse(SealedCavities.find(opaque, sealed));
        check(opaque);
    }

    @Test
    void hiddenFaceCount() {
        int[] opaque = new int[1024];
        java.util.Arrays.fill(opaque, -1);
        opaque[10 * 32 + 10] &= ~(1 << 10);//one sealed cell: 6 faces
        int[] sealed = new int[1024];
        assertTrue(SealedCavities.find(opaque, sealed));
        assertEquals(6, SealedCavities.countHiddenFaces(opaque, sealed));
    }
}
