package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;

import novigen.util.NoiseGenerator;
import novigen.worldgen.NovigenRockLook.Country;
import novigen.worldgen.NovigenSandSweptRocks.Built;
import novigen.worldgen.NovigenSandSweptRocks.Rock;

/**
 * The rock prefabs at work in the land, in two ways:
 * <ul>
 * <li>together: a dozen of them grown into each other on a rise of the ground make a tor, a hill or a small mountain ({@link Hill}). The rise is part of the terrain
 * ({@link NovigenBiomeSource#heightFAt} adds it), so the biome's own rules cover it with their grass, scree, snow, strata or dune sand;</li>
 * <li>alone, as landmarks: a rock here and there in open land, and more and more of them where the land climbs towards mountains.</li>
 * </ul>
 * In every country they are made of its own stone ({@link NovigenRockLook}). Where all this stands is a pure function of the seed, the same for every chunk and for Noviux SeedGen
 * (see {@link NovigenSandSweptRocks}). A hill lies wholly inside its grid cell, so a column has one hill at most and finds it at once.
 */
final class NovigenRockHills {

    private NovigenRockHills() {}

    static final String[] MOSSY = IntStream.rangeClosed(1, 10).mapToObj(i -> "rock_" + i).toArray(String[]::new);
    /** No mossy rock reaches farther (held by a test). */
    static final int MOSSY_REACH = 42;

    /** Read when the first rock is needed. */
    private static final class Prefabs {
        static final NovigenPrefab[] MOSSY = Stream.of(NovigenRockHills.MOSSY).map(name -> NovigenPrefab.load("mossy_rocks/" + name)).toArray(NovigenPrefab[]::new);
    }

    // ------------------------------------------------------------------------------------------------------------ hills

    static final int CELL = 384;
    static final int MAX_RADIUS = 118;

    /**
     * A rise of the ground with rocks on it.
     *
     * @param radius how far it reaches at most, {@code height} what it adds in the middle, {@code ledge} height of the steps in its flanks (0: none)
     */
    record Hill(Country country, int x, int z, float radius, float height, float ledge, float salt, List<Rock> rocks) {

        /** What the hill adds to the height of a column. */
        float lift(NoiseGenerator noise, int wx, int wz) {
            float dx = wx - x, dz = wz - z;
            float d = (float) Math.sqrt(dx * dx + dz * dz) / radius;
            if (d >= 1.0f) return 0.0f;
            // spurs and hollows in its outline, fading out at the rim
            float n = noise.noise2(wx / 47.0f + salt, wz / 47.0f - salt) * 0.24f + noise.noise2(wx / 19.0f - salt, wz / 19.0f + salt) * 0.08f;
            float p = Math.max(0.0f, Math.min(1.0f, 1.0f - d * 1.06f + n * Math.min(1.0f, (1.0f - d) * 4.0f)));
            float h = height * (0.55f * p * p * (3.0f - 2.0f * p) + 0.45f * p * p) * Math.min(1.0f, (1.0f - d) * 8.0f);
            if (ledge <= 0.0f) return h;
            // here and there the slope breaks into a step of bare rock
            float broken = smooth(-0.1f, 0.35f, noise.noise2(wx / 31.0f + salt * 0.7f, wz / 31.0f + 11.0f)) * smooth(1.5f, 4.0f, h);
            float q = h / ledge + noise.noise2(wx / 60.0f - 7.0f, wz / 60.0f + salt) * 0.5f;
            float step = (float) Math.floor(q);
            float stepped = h + (smooth(0.80f, 1.0f, q - step) - (q - step)) * ledge;
            return Math.max(0.0f, h + (stepped - h) * broken);
        }
    }

    private static float smooth(float a, float b, float v) {
        float t = Math.max(0.0f, Math.min(1.0f, (v - a) / (b - a)));
        return t * t * (3.0f - 2.0f * t);
    }

    private static final Hill NONE = new Hill(null, 0, 0, 0.0f, 0.0f, 0.0f, 0.0f, List.of());

    /** The hill of a cell; one with radius 0 where there is none. */
    static Hill hillOfCell(NovigenBiomeSource biomes, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = NovigenSandSweptRocks.random(seed, cx, cz, 0x41C7L);
        double drawn = r.nextDouble(), size = r.nextDouble();
        if (drawn > 0.62) return NONE;
        float salt = (float) (r.nextDouble() * 400.0);
        long rocks = r.nextLong();
        for (int i = 0; i < 10; i++) {
            // the biggest that fits: a small mountain, a hill, a tor
            float radius = size < 0.3 ? 112.0f : size < 0.68 ? 78.0f : 52.0f;
            if (i >= 5) radius = Math.min(radius, i < 8 ? 78.0f : 52.0f);
            int x = cx * CELL + MAX_RADIUS + r.nextInt(CELL - 2 * MAX_RADIUS), z = cz * CELL + MAX_RADIUS + r.nextInt(CELL - 2 * MAX_RADIUS);
            Country country = hillCountry(biomes.getBiomeAtBlock(x, z));
            if (country == null || drawn > chance(country)) continue;
            if (country == Country.RED) radius = Math.min(radius, 78.0f); // it has great mesas already
            if (!carries(biomes, country, x, z, radius, seaLevel)) continue;
            float height = switch (country) {
                case GREEN -> radius * 0.30f;
                case EMERALD -> radius * 0.26f;
                case DUNES -> radius * 0.15f;
                case RED -> radius * 0.17f;
            };
            float ledge = switch (country) {
                case GREEN -> 5.0f;
                case EMERALD -> 6.0f;
                case DUNES -> 0.0f;
                case RED -> 4.0f;
            };
            Hill bare = new Hill(country, x, z, radius, height, ledge, salt, List.of());
            return new Hill(country, x, z, radius, height, ledge, salt, rocks(biomes, bare, new SplittableRandom(rocks), seaLevel));
        }
        return NONE;
    }

    private static double chance(Country country) {
        return country == Country.RED ? 0.34 : country == Country.DUNES ? 0.5 : 0.62;
    }

    /** The country a hill may stand in: open land, no wood. */
    private static Country hillCountry(Holder<Biome> biome) {
        Country country = Country.of(biome);
        return country != Country.GREEN || NovigenRockLook.OPEN_GREEN.contains(NovigenColumns.biomeId(biome)) ? country : null;
    }

    /** Dry land of the same kind all round, gentle enough (a mountain side may be steep). */
    private static boolean carries(NovigenBiomeSource biomes, Country country, int x, int z, float radius, int seaLevel) {
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE, other = 0, most = country == Country.GREEN ? 16 : 7; // a hill in the plains may lean into a wood
        for (int i = 0; i < 40; i++) {
            float d = radius * (float) Math.sqrt((i + 0.5) / 40.0);
            double a = i * 2.399963;
            int px = x + (int) Math.round(Math.cos(a) * d), pz = z + (int) Math.round(Math.sin(a) * d);
            if (hillCountry(biomes.getBiomeAtBlock(px, pz)) != country && ++other > most) return false;
            int h = biomes.naturalHeightAt(px, pz, seaLevel);
            min = Math.min(min, h);
            max = Math.max(max, h);
        }
        return min >= seaLevel + 3 && max - min <= (country == Country.EMERALD ? radius * 0.9f : 14 + radius * 0.18f);
    }

    /** The rocks of a hill: the highest in the middle, grown together, rings of others down its sides, the last ones loose round its foot. */
    private static List<Rock> rocks(NovigenBiomeSource biomes, Hill hill, SplittableRandom r, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        double turn = r.nextDouble() * Math.PI * 2.0;
        boolean small = hill.radius < 60.0f, great = hill.radius > 100.0f;
        // the crown: one rock raised over the others that hide its foot
        add(out, biomes, hill, crown(hill.country, r), 0.0, 0.0, small ? 5 : great ? 11 : 8, r, seaLevel);
        ring(out, biomes, hill, r, turn, small ? 3 : great ? 6 : 5, small ? 15.0 : great ? 21.0 : 17.0, small ? 1 : great ? 5 : 3, 1.0, seaLevel);
        if (!small) ring(out, biomes, hill, r, turn + 0.7, great ? 9 : 7, great ? 42.0 : 34.0, 0, 0.85, seaLevel);
        if (great) ring(out, biomes, hill, r, turn + 1.9, 8, 68.0, 0, 0.6, seaLevel);
        ring(out, biomes, hill, r, turn + 2.6, small ? 3 : great ? 7 : 5, hill.radius * (small ? 0.78 : 0.88), -1, 0.55, seaLevel);
        return List.copyOf(out);
    }

    private static void ring(List<Rock> out, NovigenBiomeSource biomes, Hill hill, SplittableRandom r, double turn, int count, double radius, int raise, double share, int seaLevel) {
        for (int i = 0; i < count; i++) {
            double a = turn + (i + (r.nextDouble() - 0.5) * 0.7) * Math.PI * 2.0 / count, d = radius * (0.86 + r.nextDouble() * 0.28);
            NovigenPrefab prefab = piece(hill.country, r);
            boolean there = r.nextDouble() < share;
            int way = r.nextInt(NovigenPrefab.TURNS);
            if (there) add(out, biomes, hill, prefab, Math.cos(a) * d, Math.sin(a) * d, raise, way, seaLevel);
        }
    }

    private static void add(List<Rock> out, NovigenBiomeSource biomes, Hill hill, NovigenPrefab prefab, double dx, double dz, int raise, SplittableRandom r, int seaLevel) {
        add(out, biomes, hill, prefab, dx, dz, raise, r.nextInt(NovigenPrefab.TURNS), seaLevel);
    }

    private static void add(List<Rock> out, NovigenBiomeSource biomes, Hill hill, NovigenPrefab prefab, double dx, double dz, int raise, int turn, int seaLevel) {
        int x = hill.x + (int) Math.round(dx), z = hill.z + (int) Math.round(dz);
        NoiseGenerator noise = biomes.getTerrainNoise();
        float sum = 0.0f, min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (int i = 0; i < 9; i++) {
            float d = i == 0 ? 0.0f : prefab.reach() * ((i & 1) == 0 ? 0.75f : 0.4f);
            int px = x + (int) Math.round(Math.cos(i * 0.785) * d), pz = z + (int) Math.round(Math.sin(i * 0.785) * d);
            float h = biomes.naturalHeightFAt(px, pz, seaLevel) + hill.lift(noise, px, pz);
            sum += h;
            min = Math.min(min, h);
            max = Math.max(max, h);
        }
        if (min < seaLevel + 2 || max - min > (hill.country == Country.EMERALD ? 22.0f : 15.0f)) return;
        int base = Math.round(sum / 9.0f) + raise;
        out.add(new Rock(prefab, x, z, base, turn, look(biomes, hill.country, x, z, base, seaLevel)));
    }

    /** How a rock looks at a place. */
    private static NovigenRockLook look(NovigenBiomeSource biomes, Country country, int x, int z, int base, int seaLevel) {
        return switch (country) {
            case EMERALD -> base >= NovigenColumns.emeraldSnowLine(biomes, x, z, seaLevel) - 5 ? NovigenRockLook.SNOWY : NovigenRockLook.EMERALD;
            case DUNES -> NovigenRockLook.DUNES;
            default -> NovigenRockLook.PLAIN;
        };
    }

    /** A rock of a country, for a place in a hill or for itself. */
    private static NovigenPrefab piece(Country country, SplittableRandom r) {
        int i = r.nextInt(1 << 20);
        return switch (country) {
            case GREEN, EMERALD -> Prefabs.MOSSY[i % Prefabs.MOSSY.length];
            default -> NovigenSandSweptRocks.desertRock(i);
        };
    }

    /** The rock on top of a hill. */
    private static NovigenPrefab crown(Country country, SplittableRandom r) {
        int i = r.nextInt(1 << 20);
        return country == Country.GREEN || country == Country.EMERALD ? Prefabs.MOSSY[i % Prefabs.MOSSY.length] : NovigenSandSweptRocks.crown(i);
    }

    /** True where a hill lies within {@code far} blocks: the rocks that stand alone, and the great mesas, keep clear of it. */
    static boolean hillNear(NovigenBiomeSource biomes, int x, int z, float far, int seaLevel) {
        int reach = (int) far + 1;
        for (int cx = Math.floorDiv(x - reach, CELL); cx <= Math.floorDiv(x + reach, CELL); cx++) {
            for (int cz = Math.floorDiv(z - reach, CELL); cz <= Math.floorDiv(z + reach, CELL); cz++) {
                Hill hill = biomes.rockHill(cx, cz, seaLevel);
                float dx = hill.x - x, dz = hill.z - z, d = hill.radius + far;
                if (hill.radius > 0.0f && dx * dx + dz * dz < d * d) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------------------ alone

    /** Kinds of the cells {@link NovigenBiomeSource#sandSweptRocks} keeps, after the three of the Sand Swept Savanna. */
    static final int LANDMARKS = 3, LEAD_IN = 4;
    static final int LANDMARK_CELL = 192, LEAD_IN_CELL = 88;
    private static final int PLACES = 8;

    static boolean country(Holder<Biome> biome) {
        return Country.of(biome) != null;
    }

    /** A rock in most cells, at the first of a few places where the ground is gentle enough. The Sand Swept Savanna has its own. */
    static List<Rock> landmarkOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = NovigenSandSweptRocks.random(seed, cx, cz, 0x6D55L);
        if (r.nextDouble() > 0.7) return List.of();
        int turn = r.nextInt(NovigenPrefab.TURNS), pick = r.nextInt(1 << 20);
        boolean monument = r.nextDouble() < 0.3;
        for (int i = 0; i < PLACES; i++) {
            int x = cx * LANDMARK_CELL + 30 + r.nextInt(LANDMARK_CELL - 60), z = cz * LANDMARK_CELL + 30 + r.nextInt(LANDMARK_CELL - 60);
            Country country = Country.of(biomes.getBiomeAtBlock(x, z));
            if (country == null || country == Country.RED) continue;
            NovigenPrefab prefab = country == Country.DUNES ? monument ? NovigenSandSweptRocks.monument(pick) : NovigenSandSweptRocks.desertRock(pick) : Prefabs.MOSSY[pick % MOSSY.length];
            List<Rock> rock = alone(biomes, built, country, prefab, x, z, turn, seaLevel);
            if (!rock.isEmpty()) return rock;
        }
        return List.of();
    }

    /** The rocks on the way to the mountains: none in flat land, one in every second cell where the land climbs high within a few hundred blocks. */
    static List<Rock> leadInOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = NovigenSandSweptRocks.random(seed, cx, cz, 0x7A1DL);
        double drawn = r.nextDouble();
        if (drawn > 0.6) return List.of();
        int x = cx * LEAD_IN_CELL + 14 + r.nextInt(LEAD_IN_CELL - 28), z = cz * LEAD_IN_CELL + 14 + r.nextInt(LEAD_IN_CELL - 28);
        int turn = r.nextInt(NovigenPrefab.TURNS), pick = r.nextInt(1 << 20);
        Country country = Country.of(biomes.getBiomeAtBlock(x, z));
        if (country == null || country == Country.RED || drawn > 0.6 * onTheWay(biomes, country, x, z, seaLevel)) return List.of();
        NovigenPrefab prefab = country == Country.DUNES ? NovigenSandSweptRocks.desertRock(pick) : Prefabs.MOSSY[pick % MOSSY.length];
        List<Rock> rock = alone(biomes, built, country, prefab, x, z, turn, seaLevel);
        return rock.isEmpty() || NovigenSandSweptRocks.taken(biomes, built, seed, LANDMARKS, LANDMARK_CELL, NovigenSandSweptRocks.MEDIUM_REACH, x, z, prefab.reach() - 4, seaLevel) ? List.of() : rock;
    }

    /** The share of the places that carry a rock: it grows with the climb, and the mountain sides themselves have some everywhere. */
    private static double onTheWay(NovigenBiomeSource biomes, Country country, int x, int z, int seaLevel) {
        float climb = climb(biomes, x, z, seaLevel);
        return country == Country.EMERALD ? 0.4 + 0.3 * climb : climb;
    }

    /** 0 to 1: how much higher the land gets within a few hundred blocks. */
    static float climb(NovigenBiomeSource biomes, int x, int z, int seaLevel) {
        int here = biomes.naturalHeightAt(x, z, seaLevel), most = here;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8.0;
            int d = i % 2 == 0 ? 130 : 260;
            most = Math.max(most, biomes.naturalHeightAt(x + (int) Math.round(Math.cos(a) * d), z + (int) Math.round(Math.sin(a) * d), seaLevel));
        }
        return smooth(12.0f, 48.0f, most - here);
    }

    private static List<Rock> alone(NovigenBiomeSource biomes, Built built, Country country, NovigenPrefab prefab, int x, int z, int turn, int seaLevel) {
        List<Rock> rock = NovigenSandSweptRocks.set(prefab, biomes, b -> Country.of(b) == country, built, x, z, turn, seaLevel, country == Country.EMERALD ? 15 : country == Country.GREEN ? 11 : 10);
        return rock.isEmpty() ? rock : List.of(new Rock(prefab, x, z, rock.get(0).base(), turn, look(biomes, country, x, z, rock.get(0).base(), seaLevel)));
    }

    // ------------------------------------------------------------------------------------------------------------ building

    /** All rocks of this class that may touch the chunk. */
    static List<Rock> near(NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        int minX = chunk.getMinBlockX(), minZ = chunk.getMinBlockZ();
        for (int cx = Math.floorDiv(minX, CELL); cx <= Math.floorDiv(minX + 15, CELL); cx++) {
            for (int cz = Math.floorDiv(minZ, CELL); cz <= Math.floorDiv(minZ + 15, CELL); cz++) {
                for (Rock rock : biomes.rockHill(cx, cz, seaLevel).rocks()) {
                    if (rock.touches(chunk) && !built.near(rock.x(), rock.z(), (int) (rock.reach() * 0.85f))) out.add(rock);
                }
            }
        }
        NovigenSandSweptRocks.collect(out, biomes, built, seed, chunk, seaLevel, LANDMARKS, LANDMARK_CELL, NovigenSandSweptRocks.MEDIUM_REACH);
        NovigenSandSweptRocks.collect(out, biomes, built, seed, chunk, seaLevel, LEAD_IN, LEAD_IN_CELL, MOSSY_REACH);
        return out;
    }

    /** Builds the rocks of one chunk, inside the chunk only; before the trees, which then grow round and on them. */
    static void populate(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, StructureManager structures, int seaLevel) {
        ServerLevel server = level.getLevel();
        Built places = server == null ? Built.NONE : (x, z, radius) -> NovigenSandSweptRocks
                .builtPlaces(server.getChunkSource().getGeneratorState(), NovigenRockHills::country).near(x, z, radius);
        NovigenSandSwept.build(level, chunk, near(biomes, places, level.getSeed(), chunk, seaLevel), structures, seaLevel);
    }
}
