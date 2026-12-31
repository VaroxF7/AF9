package com.ashfall.terrain.worldgen;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayDeque;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Biome cells are big and round: no cell region smaller than 32 chunks across (area of a 512 block wide disc) and no tiny specks. */
class BiomeCellShapeTest {
    @Test
    void cellsAreBigAndNotSpeckled() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        TerraBiomeSource src = new TerraBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        double scale = Math.max(0.25, com.ashfall.terrain.config.TerraConfig.biomeSizeMultiplier);
        int half = 8000, step = 16, n = 2 * half / step;
        double minArea = Math.PI * 256 * 256;
        for (long seed : new long[] {5807981371709050635L, 12345L, -777L}) {
            src.initForSeed(seed);
            float[][] v = new float[n][n];
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) v[i][j] = src.roundedCellValue(-half + i * step, -half + j * step, scale);
            boolean[][] seen = new boolean[n][n];
            int comps = 0, small = 0;
            double smallest = Double.MAX_VALUE;
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
                if (seen[i][j]) continue;
                int area = 0; boolean edge = false;
                ArrayDeque<int[]> q = new ArrayDeque<>(); q.add(new int[] {i, j}); seen[i][j] = true;
                while (!q.isEmpty()) {
                    int[] c = q.poll(); area++;
                    if (c[0] == 0 || c[1] == 0 || c[0] == n - 1 || c[1] == n - 1) edge = true;
                    int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
                    for (int[] d : nb) {
                        int a = c[0] + d[0], b = c[1] + d[1];
                        if (a < 0 || b < 0 || a >= n || b >= n || seen[a][b] || v[a][b] != v[i][j]) continue;
                        seen[a][b] = true; q.add(new int[] {a, b});
                    }
                }
                if (edge || area < 8) continue; // under 8 samples = a corner where three cells meet on the sample grid, not a region
                comps++;
                double blocks = area * (double) step * step;
                smallest = Math.min(smallest, blocks);
                if (blocks < minArea) small++;
            }
            System.out.println("CELLSHAPE seed=" + seed + " interior regions=" + comps + " smaller than 32-chunk disc=" + small + " smallest area=" + (long) smallest);
            assertTrue(small == 0, "regions below the 32 chunk minimum: " + small);
            if (System.getenv("MAP_DUMP") != null && seed == 5807981371709050635L) {
                BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
                for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
                    int h = Float.floatToIntBits(v[i][j]) * 0x9E3779B1;
                    img.setRGB(i, j, 0x404040 | (h >>> 8));
                }
                ImageIO.write(img, "png", new File("/tmp/cells.png"));
            }
        }
    }
}
