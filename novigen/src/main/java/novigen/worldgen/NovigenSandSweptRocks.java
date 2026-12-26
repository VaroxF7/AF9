package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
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
 * the world turned and mirrored. Great mesas stand on a coarse grid, buttes, arches and spires on a finer one, low desert rocks, ledges and fallen blocks between them.
 *
 * <p>Where a rock stands is a pure function of the seed: {@link #near} finds the rocks around a chunk from three grids, {@link #column} says what one column of them holds.
 * So it does not matter which chunk is made first, and Noviux SeedGen builds the same rocks.</p>
 */
final class NovigenSandSweptRocks {

    private NovigenSandSweptRocks() {}

    /** The highest rock over the ground of its column, in blocks. */
    static final int MAX_HEIGHT = 128;

    static final String[] LARGE = {"prow_mesa", "broken_table", "castle", "horseshoe", "window_mesa", "shelf", "leaning_mesa"};
    static final String[] MEDIUM = {"butte", "tower", "arch", "double_arch", "spires", "twin_spires", "balanced"};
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

    private static final int[] CROWNS = {0, 4, 5, 6}, MONUMENTS = {2, 3, 6, 5, 4};

    /** A rock that crowns a hill of desert rocks: a butte, spires, a balanced rock. */
    static NovigenPrefab crown(int drawn) {
        return Prefabs.MEDIUM[CROWNS[drawn % CROWNS.length]];
    }

    /** One of the great mesas. */
    static NovigenPrefab mesa(int drawn) {
        return Prefabs.LARGE[drawn % LARGE.length];
    }

    /** A landmark for empty sand: an arch, a balanced rock, spires. */
    static NovigenPrefab monument(int drawn) {
        return Prefabs.MEDIUM[MONUMENTS[drawn % MONUMENTS.length]];
    }

    /** A prefab in its place: its middle, the height of the ground there, how it is turned and which stone it is made of. */
    record Rock(NovigenPrefab prefab, int x, int z, int base, int turn, NovigenRockLook look) {
        Rock(NovigenPrefab prefab, int x, int z, int base, int turn) {
            this(prefab, x, z, base, turn, NovigenRockLook.PLAIN);
        }

        boolean touches(ChunkPos chunk) {
            int r = reach();
            return x + r >= chunk.getMinBlockX() && x - r <= chunk.getMaxBlockX() && z + r >= chunk.getMinBlockZ() && z - r <= chunk.getMaxBlockZ();
        }

        int reach() {
            return prefab.reach();
        }

        boolean covers(int wx, int wz) {
            return prefab.covers(turn, wx - x, wz - z);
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
    static List<Rock> set(NovigenPrefab prefab, NovigenBiomeSource biomes, Predicate<Holder<Biome>> country, Built built, int x, int z, int turn, int seaLevel, int spread) {
        float radius = prefab.reach() * 0.85f;
        int base = footing(biomes, country, x, z, radius, seaLevel, spread);
        return base == Integer.MIN_VALUE || built.near(x, z, (int) radius) || NovigenRockHills.hillNear(biomes, x, z, radius * 0.8f, seaLevel) ? List.of() : List.of(new Rock(prefab, x, z, base, turn));
    }

    /** A great mesa in most cells; where none of them fits, a smaller rock. */
    static List<Rock> mesasOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x3E5AL);
        if (r.nextDouble() > 0.92) return List.of();
        int first = r.nextInt(LARGE.length), other = r.nextInt(MEDIUM.length), turn = r.nextInt(NovigenPrefab.TURNS);
        int[] xs = new int[PLACES], zs = new int[PLACES];
        for (int i = 0; i < PLACES; i++) {
            xs[i] = cx * MESA_CELL + 60 + r.nextInt(MESA_CELL - 120);
            zs[i] = cz * MESA_CELL + 60 + r.nextInt(MESA_CELL - 120);
        }
        // the drawn mesa, then the others, each at the first of a few places that carries it, then a rock of the middle size
        for (int k = 0; k <= LARGE.length; k++) {
            NovigenPrefab prefab = k < LARGE.length ? Prefabs.LARGE[(first + k) % LARGE.length] : Prefabs.MEDIUM[other];
            for (int i = 0; i < PLACES; i++) {
                List<Rock> rock = set(prefab, biomes, NovigenSandSwept::is, built, xs[i], zs[i], turn, seaLevel, k < LARGE.length ? 18 : 12);
                if (!rock.isEmpty()) return rock;
            }
        }
        return List.of();
    }

    private static final int PLACES = 6;

    /** True where a rock of a coarser grid stands: the smaller rocks keep clear of its walls and its foot, else they grow into one heap. */
    private static boolean taken(NovigenBiomeSource biomes, Built built, long seed, int kinds, int x, int z, int radius, int seaLevel) {
        for (int kind = 0; kind < kinds; kind++) {
            if (taken(biomes, built, seed, kind, kind == 0 ? MESA_CELL : MID_CELL, kind == 0 ? LARGE_REACH : MEDIUM_REACH, x, z, radius, seaLevel)) return true;
        }
        return false;
    }

    /** The same for the rocks of one kind, whose cells are {@code cell} wide and whose rocks reach {@code reach} at most. */
    static boolean taken(NovigenBiomeSource biomes, Built built, long seed, int kind, int cell, int reach, int x, int z, int radius, int seaLevel) {
        int far = radius + reach;
        for (int cx = Math.floorDiv(x - far, cell); cx <= Math.floorDiv(x + far, cell); cx++) {
            for (int cz = Math.floorDiv(z - far, cell); cz <= Math.floorDiv(z + far, cell); cz++) {
                for (Rock rock : rocksOfCell(biomes, built, seed, kind, cx, cz, seaLevel)) {
                    if (Math.abs(rock.x - x) > rock.reach() + radius || Math.abs(rock.z - z) > rock.reach() + radius) continue;
                    for (int dx = -radius; dx <= radius; dx += 4) {
                        for (int dz = -radius; dz <= radius; dz += 4) {
                            if (dx * dx + dz * dz <= radius * radius && rock.covers(x + dx, z + dz)) return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Buttes, arches, balanced rocks and groups of spires. */
    static List<Rock> midOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, 0x3D1L);
        if (r.nextDouble() > 0.66) return List.of();
        int x = cx * MID_CELL + 24 + r.nextInt(MID_CELL - 48);
        int z = cz * MID_CELL + 24 + r.nextInt(MID_CELL - 48);
        NovigenPrefab prefab = Prefabs.MEDIUM[r.nextInt(MEDIUM.length)];
        int turn = r.nextInt(NovigenPrefab.TURNS);
        List<Rock> rock = set(prefab, biomes, NovigenSandSwept::is, built, x, z, turn, seaLevel, 11);
        return rock.isEmpty() || taken(biomes, built, seed, 1, x, z, prefab.reach() - 6, seaLevel) ? List.of() : rock;
    }

    /** The low desert rocks, ledges and fallen blocks, scattered over the sand. */
    static List<Rock> smallOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        List<Rock> rock = smallOfCell(biomes, NovigenSandSwept::is, built, seed, 0x5C4AL, 0.56, cx, cz, seaLevel);
        return rock.isEmpty() || taken(biomes, built, seed, 2, rock.get(0).x, rock.get(0).z, rock.get(0).reach(), seaLevel) ? List.of() : rock;
    }

    /** The desert rocks on the dunes of the sea islands with mesas ({@link NovigenIslands}). */
    static List<Rock> islandOfCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        if (biomes.islandAt(cx * SMALL_CELL + SMALL_CELL / 2, cz * SMALL_CELL + SMALL_CELL / 2) == null) return List.of();
        return smallOfCell(biomes, NovigenSandSweptRocks::dunes, built, seed, 0x151EL, 0.5, cx, cz, seaLevel);
    }

    static boolean dunes(Holder<Biome> biome) {
        return biome.is(Biomes.DESERT);
    }

    private static List<Rock> smallOfCell(NovigenBiomeSource biomes, Predicate<Holder<Biome>> country, Built built, long seed, long salt, double share, int cx, int cz, int seaLevel) {
        SplittableRandom r = random(seed, cx, cz, salt);
        if (r.nextDouble() > share) return List.of();
        int x = cx * SMALL_CELL + 10 + r.nextInt(SMALL_CELL - 20);
        int z = cz * SMALL_CELL + 10 + r.nextInt(SMALL_CELL - 20);
        int pick = r.nextDouble() < 0.8 ? r.nextInt(DESERT_ROCKS) : DESERT_ROCKS + r.nextInt(SMALL.length - DESERT_ROCKS);
        NovigenPrefab prefab = Prefabs.SMALL[pick];
        int turn = r.nextInt(NovigenPrefab.TURNS);
        return set(prefab, biomes, country, built, x, z, turn, seaLevel, 7);
    }

    /** No prefab of the size reaches farther (held by a test). */
    static final int LARGE_REACH = 96, MEDIUM_REACH = 56, SMALL_REACH = 32;

    /** All rocks that may touch the chunk. */
    static List<Rock> near(NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        List<Rock> out = new ArrayList<>();
        collect(out, biomes, built, seed, chunk, seaLevel, 0, MESA_CELL, LARGE_REACH);
        collect(out, biomes, built, seed, chunk, seaLevel, 1, MID_CELL, MEDIUM_REACH);
        collect(out, biomes, built, seed, chunk, seaLevel, 2, SMALL_CELL, SMALL_REACH);
        return out;
    }

    /** The kind of the rocks on the sea islands' dunes in the cache of cells; 3 to 5 are those of {@link NovigenRockHills}, 7 is {@link NovigenHighlandRocks}. */
    private static final int ISLAND = 6;

    /** The desert rocks of the sea islands that may touch the chunk. */
    static void nearOnIslands(List<Rock> out, NovigenBiomeSource biomes, Built built, long seed, ChunkPos chunk, int seaLevel) {
        collect(out, biomes, built, seed, chunk, seaLevel, ISLAND, SMALL_CELL, SMALL_REACH);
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
        for (Rock rock : near) rock.prefab.in(rock.look).column(rock.turn, wx - rock.x, wz - rock.z, rock.base, ground, out);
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
