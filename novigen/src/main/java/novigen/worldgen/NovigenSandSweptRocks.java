package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import novigen.NovigenRedRocks;
import novigen.util.NoiseGenerator;

/**
 * The red rock of the Sand Swept Savanna: prefabs ({@link NovigenPrefab}) carved after Janne's two reference builds of 2026-12-25 by {@code tools/sand_swept_prefabs}, set into
 * the world turned and mirrored. Great mesas stand on a coarse grid, buttes, tors and spires on a finer one, low desert rocks, ledges and fallen blocks between them. The castle rock among
 * the mesas is no prefab but a {@link NovigenMountain}, another one at every place. No rock stands by itself: {@link #group} sets one or more others against it.
 *
 * <p>Where a rock stands is a pure function of the seed: {@link #near} finds the rocks around a chunk from three grids, {@link #column} says what one column of them holds.
 * So it does not matter which chunk is made first, and Noviux SeedGen builds the same rocks.</p>
 */
final class NovigenSandSweptRocks {

    private NovigenSandSweptRocks() {}

    /** The highest rock over the ground of its column, in blocks. */
    static final int MAX_HEIGHT = 128;

    static final String[] LARGE = {"prow_mesa", "broken_table", "horseshoe", "window_mesa", "shelf", "leaning_mesa"};
    static final String[] MEDIUM = {"butte", "tower", "spires", "twin_spires", "tor"};
    /** Kept for the entrances of the great caves that are to come (Janne, 2026-12-26): no arch stands on the land by itself. */
    static final String[] ENTRANCES = {"arch", "double_arch"};
    /** The desert rocks first, then what lies about below the mesas. */
    static final int DESERT_ROCKS = 29;
    static final String[] SMALL = Stream.concat(IntStream.rangeClosed(1, DESERT_ROCKS).mapToObj(i -> "desert_rock_" + i),
            Stream.of("rubble_1", "rubble_2", "rubble_3", "ledges_1", "ledges_2")).toArray(String[]::new);

    /** Read when the first rock is needed, after the blocks are registered. */
    private static final class Prefabs {
        static final NovigenPrefab[] LARGE = load("large", NovigenSandSweptRocks.LARGE), MEDIUM = load("medium", NovigenSandSweptRocks.MEDIUM),
                SMALL = load("small", NovigenSandSweptRocks.SMALL);
    }

    private static NovigenPrefab[] load(String size, String[] names) {
        return Stream.of(names).map(name -> NovigenPrefab.load("sand_swept/" + size + "/" + name)).toArray(NovigenPrefab[]::new);
    }

    /** The desert rock that belongs to a drawn number. */
    static NovigenPrefab desertRock(int drawn) {
        return Prefabs.SMALL[drawn % DESERT_ROCKS];
    }

    private static final int[] CROWNS = {0, 2, 3, 4}, MONUMENTS = {2, 4, 1, 3, 0};

    /** A rock that crowns a hill of desert rocks: a butte, spires, a tor. */
    static NovigenPrefab crown(int drawn) {
        return Prefabs.MEDIUM[CROWNS[drawn % CROWNS.length]];
    }

    /** One of the great mesas, or a mountain of its own. */
    static NovigenRockSource mesa(int drawn) {
        return drawn % 2 == 0 ? NovigenMountain.of(drawn) : Prefabs.LARGE[drawn / 2 % LARGE.length];
    }

    /** A high rock for the side of a mountain or the middle of a cluster: spires, a tor, a tower, a butte. */
    static NovigenPrefab monument(int drawn) {
        return Prefabs.MEDIUM[MONUMENTS[drawn % MONUMENTS.length]];
    }

    /** A prefab in its place: its middle, the height of the ground there, how it is turned and which stone it is made of. */
    record Rock(NovigenRockSource source, int x, int z, int base, int turn, NovigenRockLook look) {
        Rock(NovigenRockSource source, int x, int z, int base, int turn) {
            this(source, x, z, base, turn, NovigenRockLook.PLAIN);
        }

        boolean touches(ChunkPos chunk) {
            int r = reach();
            return x + r >= chunk.getMinBlockX() && x - r <= chunk.getMaxBlockX() && z + r >= chunk.getMinBlockZ() && z - r <= chunk.getMaxBlockZ();
        }

        int reach() {
            return source.reach();
        }

        NovigenPrefab prefab() {
            return source.get();
        }

        boolean covers(int wx, int wz) {
            return prefab().covers(turn, wx - x, wz - z);
        }
    }

    // ------------------------------------------------------------------------------------------------------------ where they stand

    private static final int MESA_CELL = 272, MID_CELL = 128, SMALL_CELL = 60;

    /** Tells whether a circle (centre and radius in blocks) would come near a village or another built place that levels its ground. */
    interface Built {
        boolean near(int x, int z, int radius);

        Built NONE = (x, z, radius) -> false;
    }

    private static final int VILLAGE_RADIUS = 72;

    /**
     * The places of the structures that shape their own ground (villages, outposts): their start positions are a function of the seed, so a rock can keep clear of
     * them in every chunk alike. Other structures are left out here, {@link NovigenSandSwept#populateLandmarks} spares their blocks.
     */
    static Built builtPlaces(ChunkGeneratorStructureState state, Predicate<Holder<Biome>> country) {
        if (state == null) return Built.NONE;
        List<RandomSpreadStructurePlacement> places = new ArrayList<>();
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread) || spread.spacing() < 20) continue;
            boolean shapes = set.value().structures().stream().map(e -> e.structure().value()).anyMatch(structure -> shapesGround(structure, country));
            if (shapes) places.add(spread);
        }
        long seed = state.getLevelSeed();
        return (x, z, radius) -> {
            int reach = radius + VILLAGE_RADIUS;
            for (RandomSpreadStructurePlacement spread : places) {
                int spacing = spread.spacing();
                int cx0 = Math.floorDiv((x - reach) >> 4, spacing), cx1 = Math.floorDiv((x + reach) >> 4, spacing);
                int cz0 = Math.floorDiv((z - reach) >> 4, spacing), cz1 = Math.floorDiv((z + reach) >> 4, spacing);
                for (int cx = cx0; cx <= cx1; cx++) {
                    for (int cz = cz0; cz <= cz1; cz++) {
                        ChunkPos at = spread.getPotentialStructureChunk(seed, cx * spacing, cz * spacing);
                        long dx = at.getMiddleBlockX() - x, dz = at.getMiddleBlockZ() - z;
                        if (dx * dx + dz * dz < (long) reach * reach && spread.isStructureChunk(state, at.x, at.z)) return true;
                    }
                }
            }
            return false;
        };
    }

    private static boolean shapesGround(Structure s, Predicate<Holder<Biome>> country) {
        return s.step() == GenerationStep.Decoration.SURFACE_STRUCTURES && s.terrainAdaptation() != TerrainAdjustment.NONE
                && s.biomes().stream().anyMatch(country);
    }

    static SplittableRandom random(long seed, int cx, int cz, long salt) {
        return new SplittableRandom(seed * 0x9E3779B97F4A7C15L + cx * 341873128712L + cz * 132897987541L + salt);
    }

    /** The mean ground under a circle, or {@code Integer.MIN_VALUE} where it is no place for a rock: out of its biomes, at the water, or too steep. */
    private static int footing(NovigenBiomeSource biomes, Predicate<Holder<Biome>> country, int x, int z, float radius, int seaLevel, int spread) {
        if (!country.test(biomes.getBiomeAtBlock(x, z))) return Integer.MIN_VALUE;
        int g = NovigenColumns.rawHeight(biomes, x, z, seaLevel);
        int min = g, max = g, sum = g, out = 0;
        int points = radius > 30.0f ? 12 : 6;
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2.0 * i / points;
            float r = (i & 1) == 0 ? radius : radius * 0.6f;
            int px = x + (int) Math.round(Math.cos(a) * r), pz = z + (int) Math.round(Math.sin(a) * r);
            if (!country.test(biomes.getBiomeAtBlock(px, pz)) && ++out > points / 6) return Integer.MIN_VALUE;
            int h = NovigenColumns.rawHeight(biomes, px, pz, seaLevel);
            min = Math.min(min, h);
            max = Math.max(max, h);
            sum += h;
        }
        if (min < seaLevel + 2 || max - min > spread) return Integer.MIN_VALUE;
        return Math.round(sum / (float) (points + 1));
    }

    /** The prefab at this place if the ground carries it, else nothing. {@code spread}: how much the ground under it may rise and fall. */
    static List<Rock> set(NovigenRockSource prefab, NovigenBiomeSource biomes, Predicate<Holder<Biome>> country, Built built, int x, int z, int turn, int seaLevel, int spread) {
        float radius = prefab.reach() * 0.85f;
        int base = footing(biomes, country, x, z, radius, seaLevel, spread);
        return base == Integer.MIN_VALUE || built.near(x, z, (int) radius) || NovigenRockHills.hillNear(biomes, x, z, radius * 0.8f, seaLevel) ? List.of() : List.of(new Rock(prefab, x, z, base, turn));
    }

    /** A great mesa or a mountain in most cells, with desert rocks at its foot; where the drawn one does not fit, another one or a smaller rock. */
    static List<Rock> mesasOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x3E5AL);
        if (r.nextDouble() > 0.86) return List.of();
        int turn = r.nextInt(NovigenPrefab.TURNS), first = r.nextInt(LARGE.length), second = (first + 1 + r.nextInt(LARGE.length - 1)) % LARGE.length;
        boolean mountain = r.nextDouble() < MOUNTAINS;
        NovigenRockSource own = NovigenMountain.of(r.nextLong());
        // only two of the fixed mesas are tried: if all were, the narrowest would stand wherever no other fits and be seen everywhere
        NovigenRockSource[] kinds = {mountain ? own : Prefabs.LARGE[first], Prefabs.LARGE[second], mountain ? Prefabs.LARGE[first] : own, Prefabs.MEDIUM[r.nextInt(MEDIUM.length)]};
        int[] xs = new int[PLACES], zs = new int[PLACES];
        for (int i = 0; i < PLACES; i++) {
            xs[i] = cx * MESA_CELL + 60 + r.nextInt(MESA_CELL - 120);
            zs[i] = cz * MESA_CELL + 60 + r.nextInt(MESA_CELL - 120);
        }
        for (int k = 0; k < kinds.length; k++) {
            boolean great = k < kinds.length - 1;
            if (kinds[k] == own && !mountain && !r.nextBoolean()) continue;
            for (int i = 0; i < PLACES; i++) {
                List<Rock> rock = set(kinds[k], biomes, NovigenSandSwept::is, built, xs[i], zs[i], turn, seaLevel, great ? 18 : 12);
                if (!rock.isEmpty()) return group(rock.get(0), great ? 2 : 1, great ? 4 : 3, GREAT_SPREAD, true, r, drawn -> small(drawn), (stone, x, z, way) -> set(stone, biomes, NovigenSandSwept::is, built, x, z, way, seaLevel, 11));
            }
        }
        return List.of();
    }

    /** The share of the great rocks that is a mountain of its own. */
    private static final double MOUNTAINS = 0.3;

    /** Sets a rock at a place, or says that it cannot stand there. */
    interface Setter {
        List<Rock> set(NovigenRockSource rock, int x, int z, int turn);
    }

    /** No rock of a group stands farther from its first one than this; round the great ones, which are wide themselves, more. */
    static final int SPREAD = 60, GREAT_SPREAD = 104;

    /**
     * A rock and the others that stand with it, so none is ever alone: each is moved out from the first one until it only just touches the group.
     *
     * @param least how many others at least and {@code most} at most, {@code alone}: whether the first one may stay if there is no room for any (else the place stays empty)
     */
    static List<Rock> group(Rock first, int least, int most, int spread, boolean alone, SplittableRandom r, IntFunction<NovigenPrefab> kinds, Setter setter) {
        return group(first, least, most, spread, alone, Double.NaN, r, kinds, setter);
    }

    /** The same in a row: {@code along} is the direction of the ridge that the rocks are the rest of (not a number: on all sides). */
    static List<Rock> group(Rock first, int least, int most, int spread, boolean alone, double along, SplittableRandom r, IntFunction<NovigenPrefab> kinds, Setter setter) {
        List<Rock> out = new ArrayList<>();
        out.add(first);
        int want = least + r.nextInt(most - least + 1);
        double way = r.nextDouble() * Math.PI * 2.0;
        for (int tries = 0; out.size() <= want && tries < want * 4 + 4; tries++) {
            NovigenPrefab stone = kinds.apply(r.nextInt(1 << 20));
            int turn = r.nextInt(NovigenPrefab.TURNS);
            way += 0.7 + r.nextDouble() * 1.6;
            if (!Double.isNaN(along)) way = along + (r.nextBoolean() ? Math.PI : 0.0) + (r.nextDouble() - 0.5) * 1.3;
            double dx = StrictMath.cos(way), dz = StrictMath.sin(way);
            for (int d = 6; d <= spread; d += 2) {
                int x = first.x + (int) Math.round(dx * d), z = first.z + (int) Math.round(dz * d);
                double share = shared(out, new Rock(stone, x, z, first.base, turn));
                if (share > 0.16) continue;
                if (share > 0.0) out.addAll(setter.set(stone, x, z, turn));
                break;
            }
        }
        return out.size() > 1 || alone ? List.copyOf(out) : List.of();
    }

    /** The share of a rock's columns that others stand in already. */
    static double shared(List<Rock> others, Rock rock) {
        int all = 0, both = 0, reach = rock.reach();
        NovigenPrefab prefab = rock.prefab();
        NovigenPrefab[] there = others.stream().map(Rock::prefab).toArray(NovigenPrefab[]::new);
        for (int dx = -reach; dx <= reach; dx += 2) {
            for (int dz = -reach; dz <= reach; dz += 2) {
                if (!prefab.covers(rock.turn, dx, dz)) continue;
                all++;
                for (int i = 0; i < there.length; i++) {
                    Rock other = others.get(i);
                    if (there[i].covers(other.turn, rock.x + dx - other.x, rock.z + dz - other.z)) {
                        both++;
                        break;
                    }
                }
            }
        }
        return all == 0 ? 0.0 : both / (double) all;
    }

    /** One of the small rocks: mostly a desert rock, else ledges or fallen blocks. */
    private static NovigenPrefab small(int drawn) {
        return drawn % 5 > 0 ? desertRock(drawn / 5) : Prefabs.SMALL[DESERT_ROCKS + drawn / 5 % (SMALL.length - DESERT_ROCKS)];
    }

    private static final int PLACES = 6;

    /** True where a rock of a coarser grid stands: the smaller rocks keep clear of its walls and its foot, else they grow into one heap. */
    private static boolean taken(NovigenBiomeSource biomes, Built built, long seed, int kinds, int x, int z, int radius, int seaLevel) {
        for (int kind = 0; kind < kinds; kind++) {
            if (taken(biomes, built, seed, kind, kind == 0 ? MESA_CELL : MID_CELL, kind == 0 ? GREAT_GROUP : GROUP, x, z, radius, seaLevel)) return true;
        }
        return false;
    }

    /** The same for the rocks of one kind, whose cells are {@code cell} wide and whose groups reach {@code reach} at most. */
    static boolean taken(NovigenBiomeSource biomes, Built built, long seed, int kind, int cell, int reach, int x, int z, int radius, int seaLevel) {
        int far = radius + reach;
        for (int cx = Math.floorDiv(x - far, cell); cx <= Math.floorDiv(x + far, cell); cx++) {
            for (int cz = Math.floorDiv(z - far, cell); cz <= Math.floorDiv(z + far, cell); cz++) {
                for (Rock rock : rocksOfCell(biomes, built, seed, kind, cx, cz, seaLevel)) {
                    if (Math.abs(rock.x - x) > rock.reach() + radius || Math.abs(rock.z - z) > rock.reach() + radius) continue;
                    NovigenPrefab prefab = rock.prefab();
                    for (int dx = -radius; dx <= radius; dx += 4) {
                        for (int dz = -radius; dz <= radius; dz += 4) {
                            if (dx * dx + dz * dz <= radius * radius && prefab.covers(rock.turn, x + dx - rock.x, z + dz - rock.z)) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Buttes, towers, tors and spires, each with others beside it. */
    static List<Rock> midOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x3D1L);
        if (r.nextDouble() > 0.5) return List.of();
        int x = cx * MID_CELL + 24 + r.nextInt(MID_CELL - 48);
        int z = cz * MID_CELL + 24 + r.nextInt(MID_CELL - 48);
        NovigenPrefab prefab = Prefabs.MEDIUM[r.nextInt(MEDIUM.length)];
        int turn = r.nextInt(NovigenPrefab.TURNS);
        List<Rock> rock = set(prefab, biomes, NovigenSandSwept::is, built, x, z, turn, seaLevel, 11);
        if (rock.isEmpty() || taken(biomes, built, seed, 1, x, z, prefab.reach() - 6, seaLevel)) return List.of();
        boolean two = r.nextDouble() < 0.4; // sometimes a second one of its size
        return group(rock.get(0), 1, 3, SPREAD, false, r, drawn -> two && drawn % 3 == 0 ? Prefabs.MEDIUM[drawn / 3 % MEDIUM.length] : small(drawn / 3),
                (stone, px, pz, way) -> free(biomes, built, seed, 1, set(stone, biomes, NovigenSandSwept::is, built, px, pz, way, seaLevel, 11), seaLevel));
    }

    /** The rock, if it keeps clear of the rocks of the coarser grids. */
    private static List<Rock> free(NovigenBiomeSource biomes, Built built, long seed, int kinds, List<Rock> rock, int seaLevel) {
        return rock.isEmpty() || taken(biomes, built, seed, kinds, rock.get(0).x, rock.get(0).z, rock.get(0).reach() - (kinds == 1 ? 6 : 0), seaLevel) ? List.of() : rock;
    }

    /** The low desert rocks, ledges and fallen blocks, in groups on the sand. */
    static List<Rock> smallOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        return smallOfCell(biomes, NovigenSandSwept::is, built, seed, 0x5C4AL, 0.34, 2, 4, cx, cz, seaLevel);
    }

    /** The desert rocks on the dunes of the sea islands with mesas, many together like in every sand sea ({@link NovigenIslands}). */
    static List<Rock> islandOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        if (biomes.islandAt(cx * SMALL_CELL + SMALL_CELL / 2, cz * SMALL_CELL + SMALL_CELL / 2) == null) return List.of();
        return smallOfCell(biomes, NovigenSandSweptRocks::dunes, built, seed, 0x151EL, 0.3, 0, 6, cx, cz, seaLevel);
    }

    static boolean dunes(Holder<Biome> biome) {
        return biome.is(Biomes.DESERT);
    }

    private static List<Rock> smallOfCell(NovigenBiomeSource biomes, Predicate<Holder<Biome>> country, Built built, long seed, long salt, double share, int kinds, int most, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, salt);
        if (r.nextDouble() > share) return List.of();
        int x = cx * SMALL_CELL + 10 + r.nextInt(SMALL_CELL - 20);
        int z = cz * SMALL_CELL + 10 + r.nextInt(SMALL_CELL - 20);
        Setter setter = (stone, px, pz, way) -> free(biomes, built, seed, kinds, set(stone, biomes, country, built, px, pz, way, seaLevel, 8), seaLevel);
        List<Rock> rock = setter.set(small(r.nextInt(1 << 20)), x, z, r.nextInt(NovigenPrefab.TURNS));
        return rock.isEmpty() ? rock : group(rock.get(0), most / 3, most, SPREAD, false, r.nextDouble() * Math.PI, r, NovigenSandSweptRocks::small, setter);
    }

    /** No prefab of the size reaches farther (held by a test). */
    static final int LARGE_REACH = 96, MEDIUM_REACH = 56, SMALL_REACH = 32;
    /** How far a group reaches from its first rock, which stands in its cell. */
    static final int GREAT_GROUP = GREAT_SPREAD + MEDIUM_REACH, GROUP = SPREAD + MEDIUM_REACH, SMALL_GROUP = SPREAD + SMALL_REACH;

    /** All rocks that may touch the chunk. */
    static List<Rock> near(NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        collect(out, biomes, built, seed, chunk, seaLevel, 0, MESA_CELL, GREAT_GROUP);
        collect(out, biomes, built, seed, chunk, seaLevel, 1, MID_CELL, GROUP);
        collect(out, biomes, built, seed, chunk, seaLevel, 2, SMALL_CELL, SMALL_GROUP);
        return out;
    }

    /** The kind of the rocks on the sea islands' dunes in the cache of cells; 3 to 5 are those of {@link NovigenRockHills}, 7 is {@link NovigenHighlandRocks}. */
    private static final int ISLAND = 6;

    /** The desert rocks of the sea islands that may touch the chunk. */
    static void nearOnIslands(List<Rock> out, NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        collect(out, biomes, built, seed, chunk, seaLevel, ISLAND, SMALL_CELL, SMALL_GROUP);
    }

    private static List<Rock> rocksOfCell(NovigenBiomeSource biomes, Built built, long seed, int kind, int cx, int cz, int seaLevel) {
        return biomes.sandSweptRocks(kind, cx, cz, (k, x, z) -> switch (k) {
            case 0 -> mesasOfCell(biomes, built, seed, x, z, seaLevel);
            case 1 -> midOfCell(biomes, built, seed, x, z, seaLevel);
            case 2 -> smallOfCell(biomes, built, seed, x, z, seaLevel);
            case ISLAND -> islandOfCell(biomes, built, seed, x, z, seaLevel);
            case NovigenHighlandRocks.KIND -> NovigenHighlandRocks.rocksOfCell(biomes, built, seed, x, z, seaLevel);
            case NovigenRockHills.LANDMARKS -> NovigenRockHills.landmarkOfCell(biomes, built, seed, x, z, seaLevel);
            case NovigenRockHills.LEAD_IN -> NovigenRockHills.leadInOfCell(biomes, built, seed, x, z, seaLevel);
            default -> NovigenRockHills.tableOfCell(biomes, built, seed, x, z, seaLevel);
        });
    }

    static void collect(List<Rock> out, NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel, int kind, int cell, int reach) {
        int minX = chunk.getMinBlockX(), maxX = chunk.getMaxBlockX(), minZ = chunk.getMinBlockZ(), maxZ = chunk.getMaxBlockZ();
        for (int cx = Math.floorDiv(minX - reach, cell); cx <= Math.floorDiv(maxX + reach, cell); cx++) {
            for (int cz = Math.floorDiv(minZ - reach, cell); cz <= Math.floorDiv(maxZ + reach, cell); cz++) {
                for (Rock rock : rocksOfCell(biomes, built, seed, kind, cx, cz, seaLevel)) {
                    if (rock.touches(chunk)) out.add(rock);
                }
            }
        }
    }

    /** Makes the rocks of one grid cell (they are kept per cell, a mesa is asked for by some hundred chunks). */
    interface CellMaker {
        List<Rock> make(int kind, int cx, int cz);
    }

    /**
     * What all rocks around it put into one column: {@code out[i]} is the block {@code i} above the ground block (0 is the ground block itself), null where they put nothing.
     *
     * @return the highest index that holds something, or -1 where the column is untouched
     */
    static int column(List<Rock> near, int wx, int wz, int ground, BlockState[] out) {
        java.util.Arrays.fill(out, null);
        for (Rock rock : near) rock.prefab().in(rock.look).column(rock.turn, wx - rock.x, wz - rock.z, rock.base, ground, out);
        for (int i = out.length - 1; i >= 0; i--) {
            if (out[i] != null) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------------------------------------------------ the same stone in the ground

    /** The stones of {@link #red}: red, speckled, layered, dark. */
    private static volatile BlockState[] stones;

    /** The red rock of the slopes' beds: upright patches of the stones the prefabs are made of, no stripes. */
    static BlockState red(NoiseGenerator n, int x, int y, int z) {
        BlockState[] s = stones;
        if (s == null) {
            stones = s = new BlockState[] {NovigenRedRocks.or(NovigenRedRocks.RED, Blocks.TERRACOTTA.defaultBlockState()), NovigenRedRocks.or(NovigenRedRocks.SPECKLED, Blocks.GRANITE.defaultBlockState()),
                    NovigenRedRocks.or(NovigenRedRocks.LAYERED, Blocks.PACKED_MUD.defaultBlockState()), NovigenRedRocks.or(NovigenRedRocks.DARK, Blocks.BROWN_TERRACOTTA.defaultBlockState())};
        }
        float a = n.noise2((x + z * 0.4f) / 6.0f, y / 13.0f + z * 0.02f) + 0.6f * n.noise2((z - x * 0.4f) / 6.0f + 51.0f, y / 13.0f - 9.0f);
        return a > 0.42f ? s[1] : (a < -0.98f ? s[3] : (a < -0.66f ? s[2] : s[0]));
    }
}
