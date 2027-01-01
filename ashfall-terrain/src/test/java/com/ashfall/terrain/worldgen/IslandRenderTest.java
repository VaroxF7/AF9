package com.ashfall.terrain.worldgen;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.ashfall.terrain.util.OpenSimplexNoise;

/** Manual (ISLAND_SHEET=1): a sheet of islands of the open sea seen from above, each at its own scale, in a warm wet, a hot dry and a cool climate. Written to /tmp/island-sheets. */
class IslandRenderTest {

    @Test
    void sheets() throws Exception {
        assumeTrue("1".equals(System.getenv("ISLAND_SHEET")));
        double[][] climates = {{0.5, 0.4}, {0.5, -0.4}, {0.0, 0.1}};
        String[] names = {"wet", "dry", "cool"};
        new File("/tmp/island-sheets").mkdirs();
        for (int c = 0; c < climates.length; c++) {
            double[] climate = climates[c];
            TerraIslands islands = new TerraIslands(77L + c, new OpenSimplexNoise(5L), 1.0f, new TerraIslands.Sea() {
                @Override
                public float coast(int x, int z) {
                    return -5000.0f;
                }

                @Override
                public double[] climate(int x, int z) {
                    return climate;
                }

                @Override
                public boolean taken(int x, int z) {
                    return false;
                }
            });
            int across = 5, down = 4, tile = 380;
            BufferedImage sheet = new BufferedImage(across * tile, down * tile, BufferedImage.TYPE_INT_RGB);
            Graphics2D pen = sheet.createGraphics();
            int k = 0;
            long spent = 0;
            for (int i = 0; k < across * down; i++) {
                TerraIslands.Site s = islands.site(k < 13 ? 0 : k < 18 ? 1 : 2, i, 3);
                if (s == null) continue;
                long t0 = System.nanoTime();
                islands.shape(s);
                spent += System.nanoTime() - t0;
                float step = s.radius * 2.9f / tile;
                int px = k % across * tile, pz = k / across * tile;
                float[][] h = new float[tile + 1][tile + 1];
                for (int a = 0; a <= tile; a++) for (int b = 0; b <= tile; b++) h[a][b] = islands.height(s, at(s.x, a, tile, step), at(s.z, b, tile, step), 30.0f, 63) - 63.0f;
                for (int a = 0; a < tile; a++) {
                    for (int b = 0; b < tile; b++) {
                        TerraIslands.Ground g = islands.ground(s, at(s.x, a, tile, step), at(s.z, b, tile, step));
                        float light = Math.max(0.45f, Math.min(1.35f, 1.0f + (h[a][b] - h[a + 1][b] + h[a][b] - h[a][b + 1]) * -0.22f / Math.max(1.0f, step)));
                        sheet.setRGB(px + a, pz + b, colour(g, h[a][b], light));
                    }
                }
                pen.drawString(s.outline + " " + java.util.Arrays.toString(s.reliefs) + " r" + Math.round(s.radius), px + 6, pz + 14);
                k++;
            }
            System.out.println("shapes: " + spent / 1_000_000 / k + " ms each");
            ImageIO.write(sheet, "png", new File("/tmp/island-sheets/" + names[c] + ".png"));
        }
    }

    private static int at(int middle, int pixel, int tile, float step) {
        return middle + Math.round((pixel - tile / 2.0f) * step);
    }

    private static int colour(TerraIslands.Ground g, float h, float light) {
        float r, e, b;
        if (h < 0.0f) {
            float d = Math.min(1.0f, -h / 28.0f), k = (float) Math.exp(h / 5.0f);
            return rgb(30 + 150 * k, 90 - 40 * d + 110 * k, 170 - 60 * d + 40 * k);
        }
        if (g.rock) {
            boolean red = g.relief == TerraIslands.Relief.MESAS, pale = g.relief == TerraIslands.Relief.TABLE || g.relief == TerraIslands.Relief.STEPPED;
            r = red ? 165 : pale ? 200 : 115;
            e = red ? 85 : pale ? 195 : 110;
            b = red ? 50 : pale ? 180 : 106;
        } else if (g.beach || g.dune) {
            r = 232;
            e = 218;
            b = 165;
        } else {
            r = 70 + h * 0.9f;
            e = 125 + h * 0.6f;
            b = 48 + h * 0.4f;
        }
        return rgb(r * light, e * light, b * light);
    }

    private static int rgb(float r, float g, float b) {
        return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    private static int clamp(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }
}
