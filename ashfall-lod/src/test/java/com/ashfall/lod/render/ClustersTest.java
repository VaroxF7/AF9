package com.ashfall.lod.render;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClustersTest {

    private static final int[] COUNTS = {130, 0, 64, 1, 0, 65, 3, 0, 0, 0, 0, 0, 200, 0, 0, 7, 0, 0, 0, 0, 5};

    private static int[] box(int words) {
        return new int[] {words & 31, words >> 5 & 31, words >> 10 & 31, words >> 15 & 31, words >> 20 & 31, words >> 25 & 31};
    }

    /** Everything that a quad covers, in voxels of its section. */
    private static int[] covered(int x, int y, int z, int a, int b, int face) {
        return new int[] {x, y, z, x + (face < 4 ? a : 0), y + (face < 2 ? 0 : b), z + (face < 2 ? b : face < 4 ? 0 : a)};
    }

    @Test
    void groupsContainEveryQuadOnce() {
        for (boolean pack : new boolean[] {false, true}) {
            int level = 3;
            int columnX = -5;
            int columnZ = 7;
            int sectionY = -1;
            int span = 32 << level;
            Random random = new Random(4);
            int perSection = 0;
            for (int count : COUNTS) {
                perSection += count;
            }
            int ints = pack ? PackMesher.QUAD_INTS : 2;
            int[] quads = new int[perSection * 2 * ints];
            int[][] boxes = new int[perSection * 2][];
            int[] faces = new int[perSection * 2];
            int at = 0;
            for (int s = 0; s < 2; s++) {
                for (int group = 0; group < COUNTS.length; group++) {
                    for (int i = 0; i < COUNTS[group]; i++, at++) {
                        int face = group < 12 ? group % 6 : random.nextInt(6);
                        int a = random.nextInt(8);
                        int b = random.nextInt(8);
                        int x = random.nextInt(24);
                        int y = random.nextInt(24);
                        int z = random.nextInt(24);
                        faces[at] = face;
                        boxes[at] = covered(x, y, z, a, b, face);
                        if (pack) {
                            int px = (x << level) + columnX * span - PackMesher.anchor(columnX * span) + 4096;
                            int pz = (z << level) + columnZ * span - PackMesher.anchor(columnZ * span) + 4096;
                            quads[at * ints] = px | pz << 13 | face << 29;
                            quads[at * ints + 1] = (y << level) + (sectionY + s) * span + 4096 | a << 13 | b << 18;
                        } else {
                            quads[at * ints] = x | z << 5 | y << 10 | a << 15 | b << 20 | face << 25;
                        }
                    }
                }
            }
            ColumnMesh.Section[] sections = {new ColumnMesh.Section(sectionY, 0, 0, 0, COUNTS, null), new ColumnMesh.Section(sectionY + 1, perSection, 0, 0, COUNTS, null)};
            Clusters clusters = Clusters.of(new ColumnMesh(quads, null, perSection * 2, sections, null), level, columnX, columnZ, pack);

            int quad = 0;
            int cluster = 0;
            for (int s = 0; s < 2; s++) {
                assertEquals(cluster, clusters.sections()[s][0]);
                for (int group = 0; group < COUNTS.length; group++) {
                    int left = COUNTS[group];
                    for (int c = 0; c < clusters.sections()[s][group + 1]; c++, cluster++) {
                        int[] words = clusters.words();
                        assertEquals(quad, words[cluster * Clusters.INTS]);
                        int[] box = box(words[cluster * Clusters.INTS + 1]);
                        int size = (words[cluster * Clusters.INTS + 2] & 63) + 1;
                        int face = words[cluster * Clusters.INTS + 2] >> 6;
                        for (int i = 0; i < size; i++, quad++) {
                            for (int side = 0; side < 3; side++) {
                                assertTrue(box[side] <= boxes[quad][side] && box[side + 3] >= boxes[quad][side + 3], "quad " + quad);
                            }
                            assertTrue(face == Clusters.ANY_FACE || face == faces[quad]);
                        }
                        left -= size;
                    }
                    assertEquals(0, left);
                }
            }
            assertEquals(clusters.count(), cluster);
            assertEquals(perSection * 2, quad);
        }
    }

    @Test
    void largeQuadsComeLast() {
        assertTrue(Clusters.order(0, 0, 0, 9, 1) > Clusters.order(31, 31, 31, 8, 8));
        assertEquals(Clusters.order(0, 0, 0, 1, 1), Clusters.order(3, 3, 3, 1, 1));
        assertTrue(Clusters.order(31, 31, 31, 32, 32) < 1 << 10);
    }
}
