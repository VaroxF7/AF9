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
        for (int cx = -24; cx < 24; cx++) {
            for (int cz = -24; cz < 24; cz++) {
                Hill hill = source.rockHill(cx, cz, SEA);
                if (hill.radius() > 0.0f) HILLS.get(hill.country()).add(hill);
            }
        }
        HILLS.forEach((country, hills) -> System.out.println("HILL " + country + " " + hills.size() + " within 9 km, rocks " + hills.stream().mapToInt(h -> h.rocks().size()).sum()
                + ", the greatest " + hills.stream().mapToDouble(Hill::radius).max().orElse(0)));
    }

    private static List<Rock> near(int chunkX, int chunkZ) {
        return NovigenRockHills.near(source, Built.NONE, SEED, new ChunkPos(chunkX, chunkZ), SEA);
    }

    /** the hill with the most rocks of a country */
    private static Hill greatest(Country country) {
        return HILLS.get(country).stream().max(java.util.Comparator.comparingInt(h -> h.rocks().size())).orElseThrow();
    }

    @Test
    void everyCountryHasHillsOfManyRocks() {
        for (Country country : Country.values()) {
            assertTrue(HILLS.get(country).size() >= 4, country + " has only " + HILLS.get(country).size() + " hills within 9 km");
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
            assertEquals(country == Country.EMERALD, rock.look() == NovigenRockLook.EMERALD || rock.look() == NovigenRockLook.SNOWY);
        }
        System.out.println("LANDMARK " + count);
        for (Country country : new Country[] {Country.GREEN, Country.EMERALD, Country.DUNES}) assertTrue(count.getOrDefault(country, 0) >= 10, "landmarks: " + count);
    }

    /** the rocks on the way to the mountains stand where the land climbs, and only there */
    @Test
    void rocksLeadToTheMountains() {
        Map<Country, Integer> count = new EnumMap<>(Country.class);
        for (int cx = -80; cx <= 80; cx++) {
            for (int cz = -80; cz <= 80; cz++) {
                for (Rock rock : NovigenRockHills.leadInOfCell(source, Built.NONE, SEED, cx, cz, SEA)) {
                    assertTrue(rock.look() != NovigenRockLook.PLAIN && rock.look() != NovigenRockLook.DUNES || NovigenRockHills.climb(source, rock.x(), rock.z(), SEA) > 0.0f, "in flat land: " + rock);
                    assertTrue(rock.reach() <= NovigenRockHills.MOSSY_REACH, "too far: " + rock);
                    count.merge(Country.of(source.getBiomeAtBlock(rock.x(), rock.z())), 1, Integer::sum);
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
        for (Country country : Country.values()) {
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
        assertEquals(Blocks.SNOW_BLOCK, NovigenRockLook.SNOWY.dress(Blocks.MOSS_BLOCK.defaultBlockState()).getBlock());
        org.junit.jupiter.api.Assertions.assertNull(NovigenRockLook.SNOWY.dress(Blocks.GRASS.defaultBlockState()));
        assertEquals(Blocks.MOSS_BLOCK, NovigenRockLook.EMERALD.dress(Blocks.MOSS_BLOCK.defaultBlockState()).getBlock());
        assertEquals(Blocks.PACKED_MUD, NovigenRockLook.DUNES.dress(Blocks.BROWN_TERRACOTTA.defaultBlockState()).getBlock());
        BlockState half = Blocks.GRANITE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
        assertEquals(Blocks.ANDESITE_SLAB.withPropertiesOf(half), NovigenRockLook.EMERALD.dress(half));
        assertNotEquals(Blocks.GRANITE, NovigenRockLook.SNOWY.dress(Blocks.GRANITE.defaultBlockState()).getBlock());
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
