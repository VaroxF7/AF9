package novigen.worldgen;

import java.util.List;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Sand Swept Savanna: where it turns up, and that its landmarks and strata are pure functions of the position (so SeedGen and any chunk order agree). */
class NovigenSandSweptTest {
    private static NovigenBiomeSource source;
    private static final long SEED = 5807981371709050635L;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        Registry<Biome> registry = ColumnParityTest.moddedBiomes(false);
        source = new NovigenBiomeSource(registry.asLookup(), true);
        source.initForSeed(SEED);
    }

    @Test
    void turnsUpInHotDryCountry() {
        int sand = 0, desert = 0, savanna = 0, total = 0;
        for (int x = -12000; x < 12000; x += 100) {
            for (int z = -12000; z < 12000; z += 100) {
                String id = source.getBiomeAtBlock(x, z).unwrapKey().map(k -> k.location().toString()).orElse("?");
                total++;
                if (id.equals(NovigenSandSwept.ID)) sand++;
                else if (id.equals("minecraft:desert")) desert++;
                else if (id.contains("savanna")) savanna++;
            }
        }
        System.out.println("Sand Swept Savanna columns " + sand + " of " + total + " (desert " + desert + ", savanna-named " + savanna + ")");
        assertTrue(sand > total * 0.004, "Sand Swept Savanna is too rare: " + sand + " of " + total);
        assertTrue(sand < total * 0.06, "Sand Swept Savanna is too common: " + sand + " of " + total);
    }

    /** the biggest great mesa within 5 km of the middle */
    private static NovigenSandSweptRocks.Mesa mesa() {
        return mesas().get(0);
    }

    /** the great mesas within 5 km of the middle, the biggest first */
    private static List<NovigenSandSweptRocks.Mesa> mesas() {
        List<NovigenSandSweptRocks.Mesa> mesas = new java.util.ArrayList<>();
        for (int cx = -24; cx < 24; cx++) {
            for (int cz = -24; cz < 24; cz++) {
                for (NovigenSandSweptRocks.Rock r : NovigenSandSweptRocks.mesasOfCell(source, NovigenSandSweptRocks.Built.NONE, SEED, cx, cz, 63)) {
                    if (r instanceof NovigenSandSweptRocks.Mesa m) mesas.add(m);
                }
            }
        }
        org.junit.jupiter.api.Assertions.assertFalse(mesas.isEmpty(), "no mesa within 5 km");
        mesas.sort(java.util.Comparator.comparingDouble(NovigenSandSweptRocks.Mesa::a).reversed());
        return mesas;
    }

    private static List<NovigenSandSweptRocks.Rock> near(int chunkX, int chunkZ) {
        return NovigenSandSweptRocks.near(source, NovigenSandSweptRocks.Built.NONE, SEED, new ChunkPos(chunkX, chunkZ), 63);
    }

    /** neighbouring chunks see the same rocks in the columns between them, whatever the order they are made in */
    @Test
    void rocksDoNotDependOnTheChunkThatAsks() {
        NovigenSandSweptRocks.Mesa m = mesa();
        byte[] a = new byte[NovigenSandSweptRocks.MAX_HEIGHT], b = new byte[NovigenSandSweptRocks.MAX_HEIGHT];
        int rock = 0;
        for (int x = m.x() - 150; x <= m.x() + 150; x += 5) {
            for (int z = m.z() - 150; z <= m.z() + 150; z += 5) {
                int ground = source.heightAt(x, z, 63);
                int top = NovigenSandSweptRocks.column(source.getTerrainNoise(), near(x >> 4, z >> 4), x, z, ground, a);
                // a chunk's own list, and one that holds the rocks of all chunks around it too
                java.util.LinkedHashSet<NovigenSandSweptRocks.Rock> more = new java.util.LinkedHashSet<>();
                for (int i = -1; i <= 1; i++) more.addAll(near((x >> 4) + i, (z >> 4) - i));
                more.addAll(near(x >> 4, z >> 4));
                NovigenSandSweptRocks.column(source.getTerrainNoise(), sorted(more), x, z, ground, b);
                for (int i = 0; i < a.length; i++) assertEquals(a[i] != 0, b[i] != 0, "a rock reaches out of its reach at " + x + "," + (ground + i) + "," + z);
                if (top > 8) rock++;
                assertTrue(top < NovigenSandSweptRocks.MAX_HEIGHT - 1, "rock cut off at the top at " + x + "," + z);
            }
        }
        assertTrue(rock > 200, "the mesa is only " + rock + " samples big");
    }

    private static List<NovigenSandSweptRocks.Rock> sorted(java.util.Collection<NovigenSandSweptRocks.Rock> rocks) {
        return rocks.stream().sorted(java.util.Comparator.comparing(Object::toString)).toList();
    }

    /** overhangs are wanted, rock hanging in the air is not: every block of a mesa and the rocks around it is joined to the ground */
    @Test
    void noRockFloats() {
        // the raw shape of some mesas has a slab cut off by its hollow, so look at more than one (at no fixed place: the map changes with the continents)
        List<NovigenSandSweptRocks.Mesa> mesas = mesas();
        for (NovigenSandSweptRocks.Mesa m : mesas.subList(0, Math.min(12, mesas.size()))) noRockFloats(m);
    }

    private static void noRockFloats(NovigenSandSweptRocks.Mesa m) {
        int w = 256, h = 150, y0 = 60, x0 = m.x() - w / 2, z0 = m.z() - w / 2;
        boolean[] rock = new boolean[w * w * h];
        java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
        byte[] what = new byte[NovigenSandSweptRocks.MAX_HEIGHT];
        int overhang = 0, placed = 0;
        long started = System.nanoTime();
        NovigenSandSweptRocks.settle(source.getTerrainNoise(), m);
        System.out.println("MESA settled in " + (System.nanoTime() - started) / 1000000 + " ms");
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < w; z++) {
                int ground = source.heightAt(x0 + x, z0 + z, 63);
                int top = NovigenSandSweptRocks.column(source.getTerrainNoise(), near((x0 + x) >> 4, (z0 + z) >> 4), x0 + x, z0 + z, ground, what);
                for (int i = 1; i <= top; i++) {
                    int y = ground + i - y0;
                    if (what[i] == 0 || y < 0 || y >= h) continue;
                    int at = (y * w + z) * w + x;
                    if (what[i - 1] == 0 && i > 1) overhang++;
                    placed++;
                    rock[at] = true;
                    if (i == 1 || x == 0 || z == 0 || x == w - 1 || z == w - 1) open.add(at); // rock at the edge of the picture may be held from outside it
                }
            }
        }
        for (int at : open) rock[at] = false;
        int joined = open.size();
        while (!open.isEmpty()) {
            int at = open.poll(), x = at % w, z = at / w % w, y = at / w / w;
            int[] next = {x > 0 ? at - 1 : -1, x < w - 1 ? at + 1 : -1, z > 0 ? at - w : -1, z < w - 1 ? at + w : -1, y > 0 ? at - w * w : -1, y < h - 1 ? at + w * w : -1};
            for (int k : next) {
                if (k < 0 || !rock[k]) continue;
                rock[k] = false;
                joined++;
                open.add(k);
            }
        }
        System.out.println("MESA blocks " + placed + ", floating " + (placed - joined) + ", undersides " + overhang + " (" + m + ")");
        assertTrue(overhang > 100, "no overhang anywhere");
        assertTrue(placed - joined == 0, (placed - joined) + " of " + placed + " blocks float");
    }

    @Test
    void strataAreBandedNotSolid() {
        java.util.Set<net.minecraft.world.level.block.state.BlockState> seen = new java.util.HashSet<>();
        for (int y = 60; y < 100; y++) seen.add(NovigenSandSwept.stratum(source.getTerrainNoise(), 100, y, 200));
        assertTrue(seen.size() >= 4, "only " + seen.size() + " kinds of rock in 40 blocks of strata");
        assertEquals(NovigenSandSwept.stratum(source.getTerrainNoise(), 100, 77, 200), NovigenSandSwept.stratum(source.getTerrainNoise(), 100, 77, 200));
    }

    @Test
    void groundIsTerracedInsideTheBiomeAndPlainOutside() {
        int sea = 63, inside = 0, flat = 0, risers = 0, outside = 0, outsideFlat = 0;
        java.util.Set<Integer> shelfLevels = new java.util.TreeSet<>();
        for (int x = -6000; x < 6000; x += 24) {
            for (int z = -6000; z < 6000; z += 24) {
                float t = source.terraced(x, z);
                int h = source.heightAt(x, z, sea);
                if (h < sea + 8) continue;
                boolean level = source.heightAt(x + 1, z, sea) == h && source.heightAt(x, z + 1, sea) == h;
                if (t >= 0.999f) {
                    inside++;
                    if (level) flat++;
                    if (Math.abs(source.heightAt(x + 1, z, sea) - h) >= 2 || Math.abs(source.heightAt(x, z + 1, sea) - h) >= 2) risers++;
                } else if (t == 0.0f) {
                    outside++;
                    if (level) outsideFlat++;
                }
            }
        }
        System.out.println("TERRACE inside " + inside + " (level " + flat + ", riser " + risers + "), outside " + outside + " (level " + outsideFlat + ")");
        assertTrue(inside > 20, "no terraced columns found, " + inside);
        assertTrue(flat > inside * 0.6, "the shelves are not flat: " + flat + " of " + inside);
        assertTrue(risers > 0, "no riser between the shelves");
        assertTrue(flat / (double) inside > outsideFlat / (double) outside, "terraced ground is not flatter than the rest");
    }
}
