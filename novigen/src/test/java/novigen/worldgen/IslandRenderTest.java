package novigen.worldgen;

import net.minecraft.SharedConstants;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** Manual: renders height maps (2000x2000 blocks) of ocean islands to /tmp/island-renders2. Not an assertion test. */
class IslandRenderTest {
    static final int SEA = 63;

    static int color(int h) {
        if (h < SEA) { // water, deeper = darker
            float d = Math.min(1f, (SEA - h) / 60f);
            return rgb(20 + (int) (30 * (1 - d)), 70 + (int) (110 * (1 - d)), 140 + (int) (100 * (1 - d)));
        }
        int a = h - SEA;
        if (a < 2) return rgb(235, 220, 160);
        if (a < 30) return rgb(60 + a, 150 - a, 60);
        if (a < 80) return rgb(120, 110 + (a - 30), 80);
        return rgb(Math.min(255, 150 + a), Math.min(255, 150 + a), Math.min(255, 150 + a));
    }
    static int rgb(int r, int g, int b) { return (r << 16) | (g << 8) | b; }

    @Test
    void render() throws Exception {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        NovigenBiomeSource src = new NovigenBiomeSource(ColumnParityTest.moddedBiomes().asLookup(), true);
        long[] seeds = {5807981371709050635L};
        File out = new File("/tmp/island-renders2");
        out.mkdirs();
        for (long seed : seeds) {
            src.initForSeed(seed);
            // overview 16000x16000 at 8 blocks/px -> find ocean tiles with islands
            int half = 8000, step = 8, n = 2 * half / step;
            int[][] hs = new int[n][n];
            BufferedImage ov = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
                int h = src.heightAt(-half + i * step, -half + j * step, SEA);
                hs[i][j] = h;
                ov.setRGB(i, j, color(h));
            }
            ImageIO.write(ov, "png", new File(out, "overview_16000_seed" + seed + ".png"));
            // candidate 2000-block tiles (250 px) : mostly ocean, some land
            int t = 250;
            java.util.List<int[]> cands = new java.util.ArrayList<>();
            for (int ti = 0; ti + t <= n; ti += t / 2) for (int tj = 0; tj + t <= n; tj += t / 2) {
                int land = 0;
                for (int i = ti; i < ti + t; i += 2) for (int j = tj; j < tj + t; j += 2) if (hs[i][j] >= SEA) land++;
                double frac = land / (double) (t * t / 4);
                if (frac > 0.02 && frac < 0.25) cands.add(new int[] {ti, tj, (int) (frac * 1000)});
            }
            cands.sort((a, b) -> b[2] - a[2]);
            int picked = 0;
            java.util.List<int[]> chosen = new java.util.ArrayList<>();
            for (int[] c : cands) {
                boolean ok = true;
                for (int[] p : chosen) if (Math.abs(p[0] - c[0]) < t && Math.abs(p[1] - c[1]) < t) ok = false;
                if (!ok) continue;
                chosen.add(c);
                if (++picked >= 4) break;
            }
            int k = 0;
            for (int[] c : chosen) {
                int x0 = -half + c[0] * step, z0 = -half + c[1] * step;
                BufferedImage img = new BufferedImage(2000, 2000, BufferedImage.TYPE_INT_RGB);
                for (int x = 0; x < 2000; x++) for (int z = 0; z < 2000; z++)
                    img.setRGB(x, z, color(src.heightAt(x0 + x, z0 + z, SEA)));
                ImageIO.write(img, "png", new File(out, "tile" + (++k) + "_seed" + seed + "_x" + x0 + "_z" + z0 + ".png"));
            }
        }
    }
}
