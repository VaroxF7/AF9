package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;

import novigen.worldgen.NovigenSandSweptRocks.Built;
import novigen.worldgen.NovigenSandSweptRocks.Rock;

/**
 * Great mossy boulders in the green, temperate country: grey crags with cracks through them, moss and grass on every ledge, small stones round their foot. They are prefabs
 * like the desert rocks ({@link NovigenSandSweptRocks}, which also says why a rock is the same in every chunk and in Noviux SeedGen), carved by
 * {@code tools/sand_swept_prefabs}. Their biomes are the tag {@code novigen:mossy_rocks}.
 */
final class NovigenMossyRocks {

    private NovigenMossyRocks() {}

    static final TagKey<Biome> BIOMES = TagKey.create(Registries.BIOME, new ResourceLocation("novigen", "mossy_rocks"));

    static final String[] ROCKS = IntStream.rangeClosed(1, 10).mapToObj(i -> "rock_" + i).toArray(String[]::new);
    private static final int CELL = 192;
    /** No rock reaches farther (held by a test). */
    static final int REACH = 42;

    /** Read when the first rock is needed. */
    private static final class Prefabs {
        static final NovigenPrefab[] ALL = Stream.of(ROCKS).map(name -> NovigenPrefab.load("mossy_rocks/" + name)).toArray(NovigenPrefab[]::new);
    }

    static boolean country(Holder<Biome> biome) {
        return biome.is(BIOMES);
    }

    private static final int PLACES = 8;

    /** A rock in most cells, at the first of a few places where the ground is gentle enough. */
    static List<Rock> ofCell(NovigenBiomeSource biomes, Built built, long seed, int cx, int cz, int seaLevel) {
        return ofCell(biomes, NovigenMossyRocks::country, built, seed, cx, cz, seaLevel);
    }

    static List<Rock> ofCell(NovigenBiomeSource biomes, Predicate<Holder<Biome>> country, Built built, long seed, int cx, int cz, int seaLevel) {
        SplittableRandom r = NovigenSandSweptRocks.random(seed, cx, cz, 0x6D55L);
        if (r.nextDouble() > 0.7) return List.of();
        NovigenPrefab prefab = Prefabs.ALL[r.nextInt(ROCKS.length)];
        int turn = r.nextInt(NovigenPrefab.TURNS);
        for (int i = 0; i < PLACES; i++) {
            int x = cx * CELL + 30 + r.nextInt(CELL - 60);
            int z = cz * CELL + 30 + r.nextInt(CELL - 60);
            List<Rock> rock = NovigenSandSweptRocks.set(prefab, biomes, country, built, x, z, turn, seaLevel, 10);
            if (!rock.isEmpty()) return rock;
        }
        return List.of();
    }

    /** Builds the rocks of one chunk, inside the chunk only; before the trees, which then grow round and on them. */
    static void populate(WorldGenLevel level, ChunkPos chunk, NovigenBiomeSource biomes, StructureManager structures, int seaLevel) {
        ServerLevel server = level.getLevel();
        Built places = server == null ? Built.NONE : (x, z, radius) -> NovigenSandSweptRocks
                .builtPlaces(server.getChunkSource().getGeneratorState(), NovigenMossyRocks::country).near(x, z, radius);
        List<Rock> near = new ArrayList<>();
        NovigenSandSweptRocks.collect(near, biomes, places, level.getSeed(), chunk, seaLevel, 3, CELL, REACH);
        NovigenSandSwept.build(level, chunk, near, structures, seaLevel);
    }
}
