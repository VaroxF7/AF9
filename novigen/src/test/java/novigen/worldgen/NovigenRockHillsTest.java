package novigen.worldgen;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.SharedConstants;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import novigen.worldgen.NovigenRockHills.Hill;
import novigen.worldgen.NovigenRockLook.Country;
import novigen.worldgen.NovigenSandSweptRocks.Built;
import novigen.worldgen.NovigenSandSweptRocks.Rock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The hills the rock prefabs form together and the rocks that stand alone: where they turn up, that nothing floats, and that every chunk sees the same. */
class NovigenRockHillsTest {
    private static NovigenBiomeSource source;
    private static final long SEED = 5807981371709050635L;
    private static final int SEA = 63;
    private static final Map<Country, List<Hill>> HILLS = new EnumMap<>(Country.class);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        TestBootstrap.bootStrap();
        source = new NovigenBiomeSource(NovigenLandmarkShareTest.packBiomes().asLookup(), true);
        source.initForSeed(SEED);
        for (Country country : Country.values()) HILLS.put(country, new ArrayList<>());
        // outwards from the origin until every country has some: how far that is depends on the size of the continents
        int reach = 0;
        while (reach < 24 || reach < 90 && COMMON.stream().anyMatch(country -> HILLS.get(country).size() < 4)) {
            reach++;
            for (int cx = -reach; cx < reach; cx++) {
                for (int cz = -reach; cz < reach; cz++) {
                    if (cx != -reach && cx != reach - 1 && cz != -reach && cz != reach - 1) continue; // the ring only
                    Hill hill = source.rockHill(cx, cz, SEA);
                    if (hill.radius() > 0.0f) HILLS.get(hill.country()).add(hill);
                }
            }
        }
        String far = " within " + reach * NovigenRockHills.CELL + " blocks";
        HILLS.forEach((country, hills) -> System.out.println("HILL " + country + " " + hills.size() + far + ", rocks " + hills.stream().mapToInt(h -> h.rocks().size()).sum()
                + ", the greatest " + hills.stream().mapToDouble(Hill::radius).max().orElse(0)));
    }

    private static List<Rock> near(int chunkX, int chunkZ) {
        return NovigenRockHills.near(source, Built.NONE, SEED, new ChunkPos(chunkX, chunkZ), SEA);
    }

    /** all but the icy peaks and spikes: the pack's own mountains stand where they would, so there are hardly any */
    private static final java.util.Set<Country> COMMON = java.util.EnumSet.complementOf(java.util.EnumSet.of(Country.ICE));

    /** the hill with the most rocks of a country */
    private static Hill greatest(Country country) {
        return HILLS.get(country).stream().max(java.util.Comparator.comparingInt(h -> h.rocks().size())).orElseThrow();
    }

    @Test
    void everyCountryHasHillsOfManyRocks() {
        for (Country country : COMMON) {
            assertTrue(HILLS.get(country).size() >= 4, country + " has only " + HILLS.get(country).size() + " hills");
            assertTrue(greatest(country).rocks().size() >= 8, country + ": " + greatest(country));
        }
    }

    /** a hill ends inside its cell (a column looks for it there only), rises without a jump from the land round it and is ground, not only rock on it */
    @Test
    void hillsAreRisesOfTheGround() {
        for (List<Hill> hills : HILLS.values()) {
            for (Hill hill : hills) {
                assertTrue(hill.radius() <= NovigenRockHills.MAX_RADIUS, hill.toString());
                int cx = Math.floorDiv(hill.x(), NovigenRockHills.CELL), cz = Math.floorDiv(hill.z(), NovigenRockHills.CELL);
                int r = (int) Math.ceil(hill.radius());
                assertEquals(cx, Math.floorDiv(hill.x() - r, NovigenRockHills.CELL));
                assertEquals(cx, Math.floorDiv(hill.x() + r, NovigenRockHills.CELL));
                assertEquals(cz, Math.floorDiv(hill.z() - r, NovigenRockHills.CELL));
                assertEquals(cz, Math.floorDiv(hill.z() + r, NovigenRockHills.CELL));
                float most = 0.0f;
                for (int i = -r - 3; i <= r + 3; i++) {
                    float lift = source.heightFAt(hill.x() + i, hill.z(), SEA) - source.naturalHeightFAt(hill.x() + i, hill.z(), SEA);
                    float next = source.heightFAt(hill.x() + i + 1, hill.z(), SEA) - source.naturalHeightFAt(hill.x() + i + 1, hill.z(), SEA);
                    assertTrue(lift >= 0.0f && lift <= hill.height() * 1.4f + hill.ledge(), lift + " at " + i + " of " + hill);
                    if (Math.abs(i) >= r) assertEquals(0.0f, lift);
                    if (Math.abs(i) > r * 0.92f) assertTrue(lift < 1.5f, "a wall round " + hill + ": " + lift);
                    assertTrue(Math.abs(next - lift) < Math.max(1.6f, hill.ledge()), "a wall in " + hill + ": " + lift + " to " + next);
                    assertEquals(Math.round(source.heightFAt(hill.x() + i, hill.z(), SEA)), source.heightAt(hill.x() + i, hill.z(), SEA));
                    most = Math.max(most, lift);
                }
                assertTrue(most > hill.height() * 0.5f, "only " + most + " high: " + hill);
            }
        }
    }

    /** hills and landmarks alike: every block is joined to the ground */
    @Test
    void noRockFloats() {
        List<String> floating = new ArrayList<>();
        for (Country country : Country.values()) {
            List<Hill> hills = HILLS.get(country);
            for (Hill hill : hills.subList(0, Math.min(3, hills.size()))) {
                Rock middle = hill.rocks().stream().findFirst().orElseThrow();
                int n = NovigenSandSweptTest.floating(source, middle, NovigenRockHillsTest::near, 5);
                if (n > 0) floating.add(n + " blocks at " + hill);
            }
        }
        List<Rock> alone = landmarks();
        for (int i = 0; i < alone.size(); i += Math.max(1, alone.size() / 14)) {
            Rock rock = alone.get(i);
            int n = NovigenSandSweptTest.floating(source, rock, (cx, cz) -> List.of(rock), 5);
            if (n > 0) floating.add(n + " blocks at " + rock);
        }
        assertTrue(floating.isEmpty(), "rock floats: " + floating);
    }

    private static List<Rock> landmarks() {
        List<Rock> rocks = new ArrayList<>();
        for (int cx = -24; cx <= 24; cx++) {
            for (int cz = -24; cz <= 24; cz++) rocks.addAll(NovigenRockHills.landmarkOfCell(source, Built.NONE, SEED, cx, cz, SEA));
        }
        return rocks;
    }

    /** a single rock wears the stone of its country and keeps clear of the hills */
    @Test
    void landmarksFitTheirCountry() {
        Map<Country, Integer> count = new EnumMap<>(Country.class);
        for (Rock rock : landmarks()) {
            Country country = Country.of(source.getBiomeAtBlock(rock.x(), rock.z()));
            count.merge(country, 1, Integer::sum);
            assertTrue(rock.reach() <= NovigenSandSweptRocks.MEDIUM_REACH, "too far: " + rock);
            assertTrue(!NovigenRockHills.hillNear(source, rock.x(), rock.z(), 0.0f, SEA), "in a hill: " + rock);
            assertEquals(country == Country.DUNES, rock.look() == NovigenRockLook.DUNES);
            assertEquals(country == Country.GREEN || country == Country.RED, rock.look() == NovigenRockLook.PLAIN);
        }
        System.out.println("LANDMARK " + count);
        for (Country country : new Country[] {Country.GREEN, Country.EMERALD, Country.DUNES, Country.SNOW, Country.COLD}) assertTrue(count.getOrDefault(country, 0) >= (country == Country.SNOW || country == Country.COLD ? 5 : 10), "landmarks: " + count);
    }

    /** Janne's rules for where rocks stand: many together in the dunes, two to four in the green and seldom one, in the mountains and the cold on the slopes or at their foot */
    @Test
    void rocksStandWhereAMountainWas() {
        Map<Country, int[]> count = new EnumMap<>(Country.class); // groups, rocks, single ones
        for (int cx = -60; cx <= 60; cx++) {
            for (int cz = -60; cz <= 60; cz++) {
                for (List<Rock> group : List.of(NovigenRockHills.landmarkOfCell(source, Built.NONE, SEED, cx, cz, SEA), NovigenRockHills.leadInOfCell(source, Built.NONE, SEED, cx, cz, SEA))) {
                    if (group.isEmpty()) continue;
                    Rock first = group.get(0);
                    Country country = Country.of(source.getBiomeAtBlock(first.x(), first.z()));
                    int[] n = count.computeIfAbsent(country, c -> new int[3]);
                    n[0]++;
                    n[1] += group.size();
                    if (group.size() == 1) n[2]++;
                    assertEquals(1, group.stream().map(Rock::look).distinct().count(), "stones of two countries: " + group);
                    if (group.size() > 1 || country != Country.GREEN) NovigenSandSweptTest.touching(group, NovigenSandSweptRocks.GROUP);
                    if (NovigenRockHills.mountainous(country)) assertTrue(NovigenRockHills.brokenOut(source, country, first.x(), first.z(), SEA), "on a summit or in flat land: " + first);
                    for (Rock rock : group) assertTrue(!rock.prefab().name.contains("arch"), "an arch on the land: " + rock);
                }
            }
        }
        count.forEach((country, n) -> System.out.println("GROUP " + country + " " + n[0] + " groups of " + n[1] / (double) n[0] + " rocks, single " + n[2]));
        int[] dunes = count.get(Country.DUNES), green = count.get(Country.GREEN);
        assertTrue(dunes[1] >= dunes[0] * 3.0, "too few together in the dunes: " + dunes[1] + " rocks in " + dunes[0]);
        assertTrue(green[2] > 0 && green[2] < green[0] * 0.4, "single rocks in the green: " + green[2] + " of " + green[0]);
        for (Country country : COMMON) if (country != Country.RED) assertTrue(count.containsKey(country) && count.get(country)[0] >= (country == Country.SNOW ? 4 : 10), "hardly any in " + country);
    }

    /** Janne: no snowy or pale rocks in the brown tundra, those of the land beside it do not reach into it either */
    @Test
    void theTundraHasNoRocks() {
        List<Rock> rocks = new ArrayList<>(landmarks());
        for (List<Hill> hills : HILLS.values()) for (Hill hill : hills) rocks.addAll(hill.rocks());
        for (int cx = -16; cx <= 16; cx++) for (int cz = -16; cz <= 16; cz++) rocks.addAll(NovigenRockHills.tableOfCell(source, Built.NONE, SEED, cx, cz, SEA));
        for (Rock rock : rocks) assertTrue(!NovigenRockHills.inTundra(source, rock.x(), rock.z(), rock.reach()), "in the tundra: " + rock);
        assertTrue(rocks.size() > 100, "only " + rocks.size());
    }

    /** the rocks on the way to the mountains stand where the land climbs, and only there */
    @Test
    void rocksLeadToTheMountains() {
        Map<Country, Integer> count = new EnumMap<>(Country.class);
        // at least 7 km each way, and further where the mountains by the origin are few
        for (int reach = 0; reach <= 80 || reach <= 200 && (count.getOrDefault(Country.GREEN, 0) < 10 || count.getOrDefault(Country.EMERALD, 0) < 10); reach++) {
            for (int i = 0; i < (2 * reach + 1) * (2 * reach + 1); i++) {
                int cx = i / (2 * reach + 1) - reach, cz = i % (2 * reach + 1) - reach;
                if (Math.max(Math.abs(cx), Math.abs(cz)) != reach) continue; // the ring only
                for (Rock rock : NovigenRockHills.leadInOfCell(source, Built.NONE, SEED, cx, cz, SEA).stream().limit(1).toList()) {
                    Country country = Country.of(source.getBiomeAtBlock(rock.x(), rock.z()));
                    assertTrue(country == Country.EMERALD || country == Country.ICE || country == Country.COLD || NovigenRockHills.climb(source, rock.x(), rock.z(), SEA) > 0.0f, "in flat land: " + rock);
                    assertTrue(rock.reach() <= NovigenRockHills.MOSSY_REACH, "too far: " + rock);
                    count.merge(country, 1, Integer::sum);
                }
            }
        }
        System.out.println("LEAD-IN " + count);
        assertTrue(count.getOrDefault(Country.GREEN, 0) >= 10 && count.getOrDefault(Country.EMERALD, 0) >= 10, "on the way to the mountains: " + count);
    }

    /** neighbouring chunks see the same rocks, whatever the order they are made in, and so does a second source of the same seed */
    @Test
    void hillsDoNotDependOnTheChunkThatAsks() {
        NovigenBiomeSource other = new NovigenBiomeSource(NovigenLandmarkShareTest.packBiomes().asLookup(), true);
        other.initForSeed(SEED);
        BlockState[] a = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT], b = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT];
        for (Country country : COMMON) {
            Hill hill = greatest(country);
            int rock = 0, r = (int) hill.radius() + 40;
            for (int x = hill.x() + r; x >= hill.x() - r; x -= 5) {
                for (int z = hill.z() - r; z <= hill.z() + r; z += 5) {
                    int ground = source.heightAt(x, z, SEA);
                    assertEquals(ground, other.heightAt(x, z, SEA));
                    if (NovigenSandSweptRocks.column(near(x >> 4, z >> 4), x, z, ground, a) > 4) rock++;
                    NovigenSandSweptRocks.column(NovigenRockHills.near(other, Built.NONE, SEED, new ChunkPos(x >> 4, z >> 4), SEA), x, z, ground, b);
                    assertTrue(java.util.Arrays.equals(a, b), "another rock at " + x + "," + z);
                    // the rocks of the chunks around it do not reach into this one unseen
                    List<Rock> more = new ArrayList<>(near(x >> 4, z >> 4));
                    for (int i = 0; i < 4; i++) {
                        for (Rock far : near((x >> 4) + (i & 1) * 2 - 1, (z >> 4) + (i >> 1) * 2 - 1)) if (!more.contains(far)) more.add(far);
                    }
                    NovigenSandSweptRocks.column(more, x, z, ground, b);
                    for (int i = 0; i < a.length; i++) assertEquals(a[i] != null, b[i] != null, "a rock reaches out of its reach at " + x + "," + (ground + i) + "," + z);
                }
            }
            assertTrue(rock > 60, "only " + rock + " samples of rock on " + hill);
        }
    }

    /** the stone of one country does not turn up in another */
    @Test
    void stonesFitTheCountry() {
        assertEquals(Blocks.GRANITE, NovigenRockLook.PLAIN.dress(Blocks.GRANITE.defaultBlockState()).getBlock());
        assertEquals(Blocks.SNOW_BLOCK, NovigenRockLook.SNOWY_GREY.dress(Blocks.MOSS_BLOCK.defaultBlockState()).getBlock());
        org.junit.jupiter.api.Assertions.assertNull(NovigenRockLook.SNOWY_GREY.dress(Blocks.GRASS.defaultBlockState()));
        assertEquals(Blocks.MOSS_BLOCK, NovigenRockLook.EMERALD.dress(Blocks.MOSS_BLOCK.defaultBlockState()).getBlock());
        assertEquals(Blocks.PACKED_MUD, NovigenRockLook.DUNES.dress(Blocks.BROWN_TERRACOTTA.defaultBlockState()).getBlock());
        BlockState half = Blocks.GRANITE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
        assertEquals(Blocks.ANDESITE_SLAB.withPropertiesOf(half), NovigenRockLook.EMERALD.dress(half));
        assertNotEquals(Blocks.GRANITE, NovigenRockLook.SNOWY_GREY.dress(Blocks.GRANITE.defaultBlockState()).getBlock());
    }

    private static List<NovigenPrefab> everyRock() {
        List<NovigenPrefab> rocks = new ArrayList<>();
        for (String name : NovigenRockHills.MOSSY) rocks.add(NovigenPrefab.load("mossy_rocks/" + name));
        for (String name : NovigenSandSweptRocks.LARGE) rocks.add(NovigenPrefab.load("sand_swept/large/" + name));
        for (String name : NovigenSandSweptRocks.MEDIUM) rocks.add(NovigenPrefab.load("sand_swept/medium/" + name));
        for (String name : NovigenSandSweptRocks.SMALL) rocks.add(NovigenPrefab.load("sand_swept/small/" + name));
        return rocks;
    }

    /** every rock comes in four cold stones, each of them bare, under snow and frozen; the snow lies on something, and nothing of the warm rock is left */
    @Test
    void everyRockHasItsColdVariants() {
        java.util.Set<net.minecraft.world.level.block.Block> warm = java.util.Set.of(Blocks.MOSS_BLOCK, Blocks.MOSS_CARPET, Blocks.GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.SAND, Blocks.GRASS_BLOCK,
                Blocks.TERRACOTTA, Blocks.LIGHT_GRAY_TERRACOTTA, Blocks.BROWN_TERRACOTTA, Blocks.GRANITE, Blocks.GRANITE_SLAB, Blocks.PACKED_MUD, Blocks.DEAD_BUSH,
                Blocks.CACTUS, Blocks.DEAD_BUBBLE_CORAL_BLOCK, Blocks.DEAD_FIRE_CORAL);
        BlockState[] column = new BlockState[NovigenSandSweptRocks.MAX_HEIGHT];
        double least = 1.0;
        for (NovigenPrefab rock : everyRock()) {
            for (NovigenRockCover.Cover cover : NovigenRockCover.Cover.values()) {
                for (int stone = 0; stone < 4; stone++) {
                    NovigenRockLook look = NovigenRockLook.cold(cover, stone);
                    assertEquals(cover, look.cover);
                    NovigenPrefab cold = rock.in(look);
                    int r = cold.reach(), tops = 0, white = 0;
                    if (rock.reach() > 60 && stone > 0) continue; // the great ones once per cover
                    for (int x = -r; x <= r; x++) {
                        for (int z = -r; z <= r; z++) {
                            java.util.Arrays.fill(column, null);
                            cold.column(0, x, z, 70, 70, column);
                            int top = -1;
                            for (int i = 1; i < column.length; i++) {
                                BlockState s = column[i];
                                if (s == null) continue;
                                top = i;
                                if (stone == 0) assertTrue(!warm.contains(s.getBlock()), s + " in " + cold);
                                if (s.is(Blocks.SNOW)) {
                                    assertTrue(cover != NovigenRockCover.Cover.NONE, "snow on " + cold);
                                    assertTrue(s.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) >= 2);
                                    BlockState under = column[i - 1];
                                    assertTrue(under != null && !NovigenPrefab.plant(under) && !(under.getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                                            && under.getValue(net.minecraft.world.level.block.SlabBlock.TYPE) == net.minecraft.world.level.block.state.properties.SlabType.BOTTOM), "snow on " + under + " in " + cold);
                                }
                            }
                            if (top < 1) continue;
                            tops++;
                            if (column[top].is(Blocks.SNOW) || column[top].is(Blocks.SNOW_BLOCK)) white++;
                        }
                    }
                    if (cover == NovigenRockCover.Cover.SNOW) least = Math.min(least, white / (double) tops);
                    if (cover == NovigenRockCover.Cover.NONE) assertEquals(0, white, cold.toString());
                }
            }
        }
        System.out.println("COLD ROCKS snow on at least " + least);
        assertTrue(least > 0.2, "a snowy rock with snow on only " + least + " of it");
    }

    /** every stone and slab of the prefabs that has another stone in a country keeps its shape there */
    @Test
    void slabsStaySlabs() {
        for (NovigenRockLook look : NovigenRockLook.values()) {
            for (net.minecraft.world.level.block.Block block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
                BlockState dressed = look.dress(block.defaultBlockState());
                if (dressed == null || !(block instanceof net.minecraft.world.level.block.SlabBlock)) continue;
                assertTrue(dressed.getBlock() instanceof net.minecraft.world.level.block.SlabBlock || dressed.is(Blocks.SNOW), look + ": " + block + " to " + dressed);
            }
        }
    }

    @Test
    void mossyRocksHaveGreenBiomes() throws java.io.IOException {
        String tag = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/data/novigen/tags/worldgen/biome/mossy_rocks.json"));
        for (com.google.gson.JsonElement value : com.google.gson.JsonParser.parseString(tag).getAsJsonObject().getAsJsonArray("values")) {
            if (value.isJsonObject()) { // of another mod: the tag must load without it
                assertTrue(!value.getAsJsonObject().get("required").getAsBoolean(), value.toString());
                continue;
            }
            String id = value.getAsString();
            assertTrue(!id.contains("snowy") && !id.contains("desert") && !id.contains("savanna"), id);
            assertTrue(net.minecraft.data.registries.VanillaRegistries.createLookup().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME)
                    .get(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME, new net.minecraft.resources.ResourceLocation(id))).isPresent(), id);
        }
    }

}
