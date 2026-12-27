package novigen.worldgen;

import java.util.List;

import net.minecraft.SharedConstants;
import net.minecraft.core.Registry;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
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

    /** the great mesas within 5 km of the middle */
    private static List<NovigenSandSweptRocks.Rock> mesas() {
        List<NovigenSandSweptRocks.Rock> mesas = new java.util.ArrayList<>();
        for (int cx = -20; cx < 20; cx++) {
            for (int cz = -20; cz < 20; cz++) {
                NovigenSandSweptRocks.mesasOfCell(source, NovigenSandSweptRocks.Built.NONE, SEED, cx, cz, 63).stream().findFirst().ifPresent(mesas::add); // without the rocks at its foot
            }
        }
        java.util.Map<String, Long> kinds = mesas.stream().collect(java.util.stream.Collectors.groupingBy(m -> m.source() instanceof NovigenMountain ? "mountain" : m.prefab().name, java.util.TreeMap::new, java.util.stream.Collectors.counting()));
        System.out.println("MESA " + mesas.size() + " within 5 km: " + kinds);
        assertTrue(kinds.keySet().stream().filter(k -> k.contains("/large/")).count() >= 3, "the great mesas are all alike: " + kinds);
        for (var kind : kinds.entrySet()) assertTrue(kind.getValue() <= mesas.size() * 0.4, "one of them is everywhere: " + kinds);
        long own = mesas.stream().map(NovigenSandSweptRocks.Rock::source).filter(NovigenMountain.class::isInstance).distinct().count();
        assertEquals(kinds.getOrDefault("mountain", 0L), own, "two mountains are the same");
        assertTrue(own > 0, "no mountain: " + kinds);
        return mesas;
    }

    /** every rock of the savanna has another one against it (a great mesa may do without where there is no room) */
    @Test
    void noRockStandsAlone() {
        int groups = 0, rocks = 0, alone = 0, great = 0;
        for (int cx = -90; cx < 90; cx++) {
            for (int cz = -90; cz < 90; cz++) {
                for (int kind = 0; kind < 3; kind++) {
                    if (kind == 0 && Math.max(Math.abs(cx), Math.abs(cz)) > 20 || kind == 1 && Math.max(Math.abs(cx), Math.abs(cz)) > 45) continue;
                    List<NovigenSandSweptRocks.Rock> group = switch (kind) {
                        case 0 -> NovigenSandSweptRocks.mesasOfCell(source, NovigenSandSweptRocks.Built.NONE, SEED, cx, cz, 63);
                        case 1 -> NovigenSandSweptRocks.midOfCell(source, NovigenSandSweptRocks.Built.NONE, SEED, cx, cz, 63);
                        default -> NovigenSandSweptRocks.smallOfCell(source, NovigenSandSweptRocks.Built.NONE, SEED, cx, cz, 63);
                    };
                    if (group.isEmpty()) continue;
                    if (kind == 0) great++;
                    if (kind == 0 && group.size() == 1) {
                        alone++;
                        continue;
                    }
                    groups++;
                    rocks += group.size();
                    int reach = kind == 0 ? NovigenSandSweptRocks.GREAT_GROUP : kind == 1 ? NovigenSandSweptRocks.GROUP : NovigenSandSweptRocks.SMALL_GROUP;
                    touching(group, reach);
                }
            }
        }
        System.out.println("GROUP " + groups + " of " + rocks + " rocks, great ones alone " + alone + " of " + great);
        assertTrue(groups > 40 && alone <= great * 0.1, "groups " + groups + ", great ones alone " + alone + " of " + great);
    }

    /** at least two rocks, each against another one of them, none farther out than the chunks look for it */
    static void touching(List<NovigenSandSweptRocks.Rock> group, int reach) {
        assertTrue(group.size() >= 2, "alone: " + group);
        NovigenSandSweptRocks.Rock first = group.get(0);
        for (NovigenSandSweptRocks.Rock rock : group) {
            List<NovigenSandSweptRocks.Rock> others = new java.util.ArrayList<>(group);
            others.remove(rock);
            assertTrue(NovigenSandSweptRocks.shared(others, rock) > 0.0, "it touches no other: " + rock);
            assertTrue(Math.max(Math.abs(rock.x() - first.x()), Math.abs(rock.z() - first.z())) + rock.reach() <= reach, "too far out: " + rock);
        }
    }

    private static List<NovigenSandSweptRocks.Rock> near(int chunkX, int chunkZ) {
        return NovigenSandSweptRocks.near(source, NovigenSandSweptRocks.Built.NONE, SEED, new ChunkPos(chunkX, chunkZ), 63);
    }

    /** the lists in the code name the files there are, and no rock is bigger than the code thinks (else it would be cut off at a chunk border) */
    @Test
    void prefabsAreAsTheCodeExpects() throws java.io.IOException {
        java.nio.file.Path root = java.nio.file.Path.of("src/main/resources/data/novigen/prefabs");
        String[][] names = {NovigenSandSweptRocks.LARGE, NovigenSandSweptRocks.MEDIUM, NovigenSandSweptRocks.SMALL, NovigenRockHills.MOSSY};
        String[] sizes = {"sand_swept/large", "sand_swept/medium", "sand_swept/small", "mossy_rocks"};
        int[] reach = {NovigenSandSweptRocks.LARGE_REACH, NovigenSandSweptRocks.MEDIUM_REACH, NovigenSandSweptRocks.SMALL_REACH, NovigenRockHills.MOSSY_REACH};
        for (int k = 0; k < sizes.length; k++) {
            java.util.Set<String> files = new java.util.TreeSet<>();
            try (var list = java.nio.file.Files.list(root.resolve(sizes[k]))) {
                list.forEach(f -> files.add(f.getFileName().toString().replace(".schem", "")));
            }
            java.util.Set<String> known = new java.util.TreeSet<>(List.of(names[k]));
            if (k == 1) known.addAll(List.of(NovigenSandSweptRocks.ENTRANCES)); // not on the land, kept for the caves
            assertEquals(known, files);
            for (String name : names[k]) {
                NovigenPrefab prefab = NovigenPrefab.load(sizes[k] + "/" + name);
                assertTrue(prefab.reach() <= reach[k], prefab + " reaches too far");
                assertTrue(prefab.height - prefab.ground < NovigenSandSweptRocks.MAX_HEIGHT - 26, prefab + " is too high");
                assertTrue(prefab.ground > 0, prefab + " has no footing");
            }
        }
    }

    /** no rock is a tree: whatever is heavy stands on something about as broad. Only the window mesa stands on two legs. */
    @Test
    void noRockStandsOnAThinNeck() {
        List<NovigenPrefab> rocks = new java.util.ArrayList<>();
        for (String name : NovigenSandSweptRocks.LARGE) if (!name.contains("window")) rocks.add(NovigenPrefab.load("sand_swept/large/" + name));
        for (String name : NovigenSandSweptRocks.MEDIUM) rocks.add(NovigenPrefab.load("sand_swept/medium/" + name));
        for (String name : NovigenSandSweptRocks.SMALL) rocks.add(NovigenPrefab.load("sand_swept/small/" + name));
        for (String name : NovigenRockHills.MOSSY) rocks.add(NovigenPrefab.load("mossy_rocks/" + name));
        for (NovigenPrefab rock : rocks) assertTrue(neck(rock) >= 0.5, rock + " is top-heavy: " + neck(rock));
    }

    /** Janne: the rocks looked torn apart. On a slope every block of a rock stays beside its neighbour, and where the ground falls away the rock goes on down to it. */
    @Test
    void rocksStayInOnePieceOnASlope() {
        List<NovigenPrefab> rocks = new java.util.ArrayList<>(List.of(NovigenMountain.of(1L).get(), NovigenMountain.of(2L).get()));
        for (String name : NovigenSandSweptRocks.LARGE) rocks.add(NovigenPrefab.load("sand_swept/large/" + name));
        for (String name : NovigenSandSweptRocks.MEDIUM) rocks.add(NovigenPrefab.load("sand_swept/medium/" + name));
        for (String name : NovigenRockHills.MOSSY) rocks.add(NovigenPrefab.load("mossy_rocks/" + name));
        BlockState[] flat = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT], slope = new BlockState[flat.length];
        int loose = 13; // nothing that only lies on the ground is as high as this
        for (NovigenPrefab rock : rocks) {
            int r = rock.reach(), seen = 0;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    java.util.Arrays.fill(flat, null);
                    rock.column(0, x, z, 100, 100, flat);
                    int joined = 1;
                    while (joined < flat.length && flat[joined] != null && !NovigenPrefab.plant(flat[joined])) joined++;
                    for (int surface : new int[] {92, 106}) {
                        java.util.Arrays.fill(slope, null);
                        rock.column(0, x, z, 100, surface, slope);
                        for (int y = loose; y < flat.length; y++) {
                            int i = 100 + y - surface;
                            if (flat[y] == null || NovigenPrefab.plant(flat[y]) || i >= slope.length) continue;
                            assertEquals(flat[y], slope[i], rock + " moves apart at " + x + "," + y + "," + z);
                            seen++;
                        }
                        for (int i = 1; joined > loose && i <= 100 + loose - surface; i++) assertTrue(slope[i] != null, rock + " hangs over the slope at " + x + "," + i + "," + z);
                    }
                }
            }
            assertTrue(seen > 200, "only " + seen + " blocks of " + rock);
        }
    }

    /** the smallest share a layer has of the broadest layer above it, for all that is more than a few blocks */
    static double neck(NovigenPrefab prefab) {
        int r = prefab.reach();
        int[] area = new int[NovigenSandSweptRocks.MAX_HEIGHT];
        BlockState[] column = new BlockState[area.length];
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                java.util.Arrays.fill(column, null);
                prefab.column(0, x, z, 70, 70, column);
                for (int i = 1; i < column.length; i++) if (column[i] != null && !NovigenPrefab.plant(column[i])) area[i]++;
            }
        }
        double least = 1.0;
        int above = 0;
        for (int i = area.length - 1; i > 0; i--) {
            if (above >= 40) least = Math.min(least, area[i] / (double) above);
            above = Math.max(above, area[i]);
        }
        return least;
    }

    /** a turned prefab is the same rock: every way to set it covers the same columns with the same blocks, half blocks too (they make its smooth steps) */
    @Test
    void prefabsTurnWithTheirHalfSteps() {
        NovigenPrefab prefab = NovigenPrefab.load("sand_swept/small/desert_rock_4");
        int r = prefab.reach();
        BlockState[] plain = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT], turned = new BlockState[plain.length];
        net.minecraft.world.level.block.Rotation quarter = net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
        int halves = 0;
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                java.util.Arrays.fill(plain, null);
                java.util.Arrays.fill(turned, null);
                prefab.column(0, x, z, 70, 70, plain);
                prefab.column(1, -z, x, 70, 70, turned);
                for (int i = 0; i < plain.length; i++) {
                    assertEquals(plain[i] == null ? null : plain[i].rotate(quarter), turned[i]);
                    if (plain[i] != null && plain[i].getBlock() instanceof net.minecraft.world.level.block.SlabBlock) halves++;
                }
            }
        }
        assertTrue(halves > 20, "only " + halves + " half blocks");
    }

    /** neighbouring chunks see the same rocks in the columns between them, whatever the order they are made in */
    @Test
    void rocksDoNotDependOnTheChunkThatAsks() {
        NovigenSandSweptRocks.Rock m = mesas().stream().max(java.util.Comparator.comparingInt(NovigenSandSweptRocks.Rock::reach)).orElseThrow();
        BlockState[] a = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT], b = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT];
        int rock = 0;
        for (int x = m.x() - 150; x <= m.x() + 150; x += 5) {
            for (int z = m.z() - 150; z <= m.z() + 150; z += 5) {
                int ground = source.heightAt(x, z, 63);
                int top = NovigenSandSweptRocks.column(near(x >> 4, z >> 4), x, z, ground, a);
                // a chunk's own list, and one that holds the rocks of all chunks around it too
                java.util.LinkedHashSet<NovigenSandSweptRocks.Rock> more = new java.util.LinkedHashSet<>();
                for (int i = -1; i <= 1; i++) more.addAll(near((x >> 4) + i, (z >> 4) - i));
                more.addAll(near(x >> 4, z >> 4));
                NovigenSandSweptRocks.column(List.copyOf(more), x, z, ground, b);
                for (int i = 0; i < a.length; i++) assertEquals(a[i] != null, b[i] != null, "a rock reaches out of its reach at " + x + "," + (ground + i) + "," + z);
                if (top > 8) rock++;
                assertTrue(top < NovigenSandSweptRocks.MAX_HEIGHT - 1, "rock cut off at the top at " + x + "," + z);
            }
        }
        assertTrue(rock > 60, "the mesa is only " + rock + " samples big");
    }

    /** overhangs are wanted, rock hanging in the air is not: every block of a mesa and the rocks around it is joined to the ground */
    @Test
    void noRockFloats() {
        List<NovigenSandSweptRocks.Rock> mesas = mesas();
        List<String> floating = new java.util.ArrayList<>();
        for (NovigenSandSweptRocks.Rock m : mesas.subList(0, Math.min(14, mesas.size()))) {
            int n = floating(m);
            if (n > 0) floating.add(n + " blocks at " + m);
        }
        assertTrue(floating.isEmpty(), "rock floats: " + floating);
    }


    interface Near {
        List<NovigenSandSweptRocks.Rock> of(int chunkX, int chunkZ);
    }

    private static int floating(NovigenSandSweptRocks.Rock m) {
        return floating(source, m, NovigenSandSweptTest::near, 50);
    }

    /** undersides: how many blocks at least must have air below them; a steep grey crag has only holes and ledges, a mesa great overhangs */
    static int floating(NovigenBiomeSource source, NovigenSandSweptRocks.Rock m, Near around, int undersides) {
        int w = 256, h = 170, y0 = 50, x0 = m.x() - w / 2, z0 = m.z() - w / 2;
        boolean[] rock = new boolean[w * w * h];
        java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
        BlockState[] what = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT];
        int[] grounds = new int[w * w];
        int overhang = 0, placed = 0, lowest = 999, highest = -999;
        for (int cx = 0; cx < w; cx += 16) {
            for (int cz = 0; cz < w; cz += 16) {
                List<NovigenSandSweptRocks.Rock> near = around.of((x0 + cx) >> 4, (z0 + cz) >> 4), next = around.of(((x0 + cx) >> 4) + 1, (z0 + cz) >> 4),
                        south = around.of((x0 + cx) >> 4, ((z0 + cz) >> 4) + 1), both = around.of(((x0 + cx) >> 4) + 1, ((z0 + cz) >> 4) + 1);
                for (int x = cx; x < cx + 16; x++) {
                    for (int z = cz; z < cz + 16; z++) {
                        boolean e = (x0 + x) >> 4 != (x0 + cx) >> 4, s = (z0 + z) >> 4 != (z0 + cz) >> 4;
                        int ground = source.heightAt(x0 + x, z0 + z, 63);
                        int top = NovigenSandSweptRocks.column(e ? (s ? both : next) : (s ? south : near), x0 + x, z0 + z, ground, what);
                        grounds[z * w + x] = ground - y0;
                        if (top > 0) {
                            lowest = Math.min(lowest, ground);
                            highest = Math.max(highest, ground);
                        }
                        for (int i = 1; i <= top; i++) {
                            int y = ground + i - y0;
                            if (what[i] == null || NovigenPrefab.plant(what[i]) || y < 0 || y >= h) continue;
                            int at = (y * w + z) * w + x;
                            if (what[i - 1] == null && i > 1) overhang++;
                            placed++;
                            rock[at] = true;
                            if (i == 1 || x == 0 || z == 0 || x == w - 1 || z == w - 1) open.add(at); // rock at the edge of the picture may be held from outside it
                        }
                    }
                }
            }
        }
        for (int at = w * w; at < rock.length; at++) { // what leans on a slope beside it is held too
            int x = at % w, z = at / w % w, y = at / w / w;
            if (rock[at] && x > 0 && x < w - 1 && z > 0 && z < w - 1 && Math.max(Math.max(grounds[z * w + x - 1], grounds[z * w + x + 1]), Math.max(grounds[z * w - w + x], grounds[z * w + w + x])) >= y) open.add(at);
        }
        open.removeIf(at -> !rock[at]);
        java.util.Set<Integer> starts = new java.util.LinkedHashSet<>(open);
        open.clear();
        open.addAll(starts);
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
        System.out.println("MESA blocks " + placed + ", floating " + (placed - joined) + ", undersides " + overhang + ", ground " + lowest + ".." + highest + " (" + m + ")");
        assertTrue(overhang > undersides, "only " + overhang + " undersides");
        return placed - joined;
    }

    @Test
    void strataAreBandedNotSolid() {
        java.util.Set<BlockState> seen = new java.util.HashSet<>();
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
