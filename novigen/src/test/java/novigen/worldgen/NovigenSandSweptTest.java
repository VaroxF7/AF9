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

    @Test
    void landmarksAreDeterministicAndChunkIndependent() {
        int found = 0;
        for (int cx = -40; cx < 40 && found < 3; cx++) {
            for (int cz = -40; cz < 40 && found < 3; cz++) {
                List<NovigenSandSwept.Tower> a = NovigenSandSwept.towersOfCell(source, SEED, cx, cz, 63);
                List<NovigenSandSwept.Tower> b = NovigenSandSwept.towersOfCell(source, SEED, cx, cz, 63);
                assertEquals(a, b);
                if (a.isEmpty()) continue;
                found++;
                NovigenSandSwept.Tower t = a.get(0);
                // the same column asked through two different chunks' windows gives the same height
                var n1 = NovigenSandSwept.towersNear(source, SEED, new ChunkPos(t.x() >> 4, t.z() >> 4), 63);
                var n2 = NovigenSandSwept.towersNear(source, SEED, new ChunkPos((t.x() >> 4) + 1, t.z() >> 4), 63);
                int h1 = NovigenSandSwept.towerTop(source.getTerrainNoise(), n1, t.x() + 3, t.z());
                int h2 = NovigenSandSwept.towerTop(source.getTerrainNoise(), n2, t.x() + 3, t.z());
                assertEquals(h1, h2);
                assertTrue(NovigenSandSwept.profile(source.getTerrainNoise(), t, t.x(), t.z()) > 0, "the centre of a tower is rock");
            }
        }
        assertTrue(found >= 1, "no landmark in 6400 cells of the seed");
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
        assertTrue(flat / (double) inside > outsideFlat / (double) outside + 0.02, "terraced ground is not flatter than the rest");
    }
}
