package novigen.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import novigen.config.NovigenConfig;
import novigen.util.OpenSimplexNoise;

/** Janne 2026-12-20: sand caves 1.2x wider tunnels, small surface entrances, one longer interlinked cave system. */
class NovigenCaveNetworkTest {
    @org.junit.jupiter.api.BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
    }

    private static final int MIN_Y = -96, SURFACE = 100;
    private boolean shafts, links;
    private boolean caves;

    @BeforeEach
    void save() {
        this.shafts = NovigenConfig.generateCaveShafts;
        this.links = NovigenConfig.caveLinkTunnels;
        this.caves = NovigenConfig.generateCaves;
        NovigenConfig.generateCaves = true;
    }

    @AfterEach
    void restore() {
        NovigenConfig.generateCaveShafts = this.shafts;
        NovigenConfig.caveLinkTunnels = this.links;
        NovigenConfig.generateCaves = this.caves;
    }

    private static NovigenCaveField field(long seed, float sand) {
        NovigenCaveField f = new NovigenCaveField(new OpenSimplexNoise(seed), seed);
        if (sand >= 0f) f.setZones((x, y, z) -> sand);
        return f;
    }

    @Test
    void sandCaveTunnelsAreAboutTwentyPercentWider() {
        NovigenConfig.generateCaveShafts = false;
        double plain = 0, wide = 0;
        for (long seed : new long[] {1L, 2L, 3L}) {
            NovigenCaveField a = field(seed, 0f);
            NovigenCaveField b = field(seed, 1f);
            for (int x = 0; x < 256; x++) {
                for (int z = 0; z < 256; z++) {
                    for (int y = -30; y <= 60; y++) {
                        if (a.isCave(x, y, z, SURFACE + 20, MIN_Y)) plain++;
                        if (b.isCave(x, y, z, SURFACE + 20, MIN_Y)) wide++;
                    }
                }
            }
        }
        double ratio = wide / plain;
        System.out.println("sand widening: cave volume ratio " + ratio + " (tunnel diameter ratio about " + Math.sqrt(ratio) + ")");
        // a tunnel 1.2x wider holds 1.44x the air; the big halls grow a little too
        assertTrue(ratio > 1.3 && ratio < 1.7, "volume ratio " + ratio);
    }

    @Test
    void entrancesAreSmallAndReachTheCaves() {
        int w = 640;
        boolean[] off = new boolean[w * w];
        boolean[] on = new boolean[w * w];
        NovigenConfig.generateCaveShafts = false;
        NovigenCaveField fo = field(11L, -1f);
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) off[x * w + z] = fo.isCave(x, SURFACE - 1, z, SURFACE, MIN_Y);
        NovigenConfig.generateCaveShafts = true;
        NovigenCaveField fn = field(11L, -1f);
        for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) on[x * w + z] = fn.isCave(x, SURFACE - 1, z, SURFACE, MIN_Y);
        boolean[] added = new boolean[w * w];
        for (int i = 0; i < added.length; i++) added[i] = on[i] && !off[i];
        int[] sizes = components(added, w);
        int count = 0, max = 0;
        for (int s : sizes) {
            if (s >= 3) count++;
            max = Math.max(max, s);
        }
        System.out.println("new small entrances in " + w + "x" + w + ": " + count + ", biggest opening " + max + " columns");
        assertTrue(count >= 40, "entrances " + count);
        assertTrue(max <= 60, "no giant openings: " + max);
        // every ramp leads down: 12 blocks below an opening there is still cave air nearby
        int down = 0, checked = 0;
        for (int x = 4; x < w - 4; x += 2) {
            for (int z = 4; z < w - 4; z += 2) {
                if (!added[x * w + z]) continue;
                checked++;
                boolean found = false;
                for (int dx = -9; dx <= 9 && !found; dx++) for (int dz = -9; dz <= 9 && !found; dz++) found = fn.isCave(x + dx, SURFACE - 12, z + dz, SURFACE, MIN_Y);
                if (found) down++;
            }
        }
        assertTrue(checked > 0 && down >= checked * 0.8, "ramps going down " + down + "/" + checked);
    }

    @Test
    void theCaveSystemIsLongerAndMoreConnected() {
        long[] result = new long[4];
        for (int mode = 0; mode < 2; mode++) {
            NovigenConfig.generateCaveShafts = mode == 1;
            NovigenConfig.caveLinkTunnels = mode == 1;
            long total = 0, biggest = 0;
            for (long seed : new long[] {21L, 22L}) {
                NovigenCaveField f = field(seed, -1f);
                int w = 160, h = 100, y0 = -40;
                boolean[] cave = new boolean[w * w * h];
                for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) for (int y = 0; y < h; y++) cave[(x * w + z) * h + y] = f.isCave(x, y0 + y, z, SURFACE, MIN_Y);
                int[] sizes = components3d(cave, w, h);
                for (int s : sizes) {
                    total += s;
                    biggest = Math.max(biggest, s);
                }
            }
            result[mode * 2] = total;
            result[mode * 2 + 1] = biggest;
        }
        System.out.printf("cave air before %d (largest connected %d = %.1f%%), after %d (largest %d = %.1f%%)%n", result[0], result[1],
                100.0 * result[1] / result[0], result[2], result[3], 100.0 * result[3] / result[2]);
        assertTrue(result[2] > result[0] * 1.3, "the cave system should be clearly bigger");
        assertTrue((double) result[3] / result[2] > (double) result[1] / result[0] + 0.1 || (double) result[3] / result[2] > 0.6, "more of it should be one connected system");
    }

    @Test
    void sameAnswerOnEveryField() {
        NovigenCaveField a = field(5L, -1f);
        for (int i = 0; i < 4000; i++) {
            int x = (i * 37) % 700 - 200, z = (i * 91) % 700 - 300, y = -60 + (i * 13) % 150;
            NovigenCaveField b = field(5L, -1f);
            assertEquals(b.isCave(x, y, z, 110, MIN_Y), a.isCave(x, y, z, 110, MIN_Y), "at " + x + " " + y + " " + z);
        }
    }

    private static int[] components(boolean[] g, int w) {
        boolean[] seen = new boolean[g.length];
        java.util.ArrayList<Integer> sizes = new java.util.ArrayList<>();
        ArrayDeque<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < g.length; i++) {
            if (!g[i] || seen[i]) continue;
            int n = 0;
            q.add(i);
            seen[i] = true;
            while (!q.isEmpty()) {
                int c = q.poll();
                n++;
                int x = c / w, z = c % w;
                int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int[] e : d) {
                    int nx = x + e[0], nz = z + e[1];
                    if (nx < 0 || nz < 0 || nx >= w || nz >= w) continue;
                    int j = nx * w + nz;
                    if (g[j] && !seen[j]) {
                        seen[j] = true;
                        q.add(j);
                    }
                }
            }
            sizes.add(n);
        }
        return sizes.stream().mapToInt(Integer::intValue).toArray();
    }

    private static int[] components3d(boolean[] g, int w, int h) {
        boolean[] seen = new boolean[g.length];
        java.util.ArrayList<Integer> sizes = new java.util.ArrayList<>();
        int[] stack = new int[g.length];
        for (int i = 0; i < g.length; i++) {
            if (!g[i] || seen[i]) continue;
            int sp = 0, n = 0;
            stack[sp++] = i;
            seen[i] = true;
            while (sp > 0) {
                int c = stack[--sp];
                n++;
                int y = c % h, z = (c / h) % w, x = c / (h * w);
                for (int k = 0; k < 6; k++) {
                    int nx = x + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = z + (k == 2 ? 1 : k == 3 ? -1 : 0), ny = y + (k == 4 ? 1 : k == 5 ? -1 : 0);
                    if (nx < 0 || nz < 0 || ny < 0 || nx >= w || nz >= w || ny >= h) continue;
                    int j = (nx * w + nz) * h + ny;
                    if (g[j] && !seen[j]) {
                        seen[j] = true;
                        stack[sp++] = j;
                    }
                }
            }
            sizes.add(n);
        }
        return sizes.stream().mapToInt(Integer::intValue).toArray();
    }
}
