package com.ashfall.lod.seedgen;

import java.util.Arrays;

import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

/**
 * The biomes of a chunk whose generator gives one biome per column: the same blurred borders as in the game, but only worked
 * out where something can be seen. Sections far above and below the ground share the nearest section that was worked out.
 */
final class SeedBiomes implements BiomeResolver {

    /** The chunk's four cells in each direction and one more on every side. */
    static final int WIDTH = 6;
    private static final int NEAR = 6;

    private final Holder<Biome>[] columns;
    private final long seed;
    private final int lowest;
    private final int highest;
    private final int biomes;
    private PalettedContainer<Holder<Biome>> filled;
    private int filledY = Integer.MIN_VALUE;
    /** The game's random shift of each cell corner, for the corners of one section; NaN where not asked yet. */
    private final double[] shifts = new double[WIDTH * WIDTH * NEAR * 3];

    /**
     * @param columns the biomes of the cells, x + z * {@link #WIDTH}, from one cell before the chunk
     * @param seed    the world seed as the game scrambles it for biome borders
     */
    SeedBiomes(Holder<Biome>[] columns, long seed, int lowestY, int highestY) {
        this.columns = columns;
        this.seed = seed;
        this.lowest = lowestY >> 4 << 4;
        this.highest = highestY >> 4 << 4;
        this.biomes = (int) Arrays.stream(columns).distinct().count();
    }

    @Override
    public PalettedContainer<Holder<Biome>> fillSection(PalettedContainerRO<Holder<Biome>> old, int minX, int minY, int minZ) {
        int y = biomes == 1 ? lowest : Math.clamp(minY, lowest, highest);
        if (y != filledY) {
            filledY = y;
            filled = old.recreate(columns[WIDTH + 1], Mth.ceillog2(biomes));
            if (biomes > 1) {
                fill(minX, y, minZ);
            }
        }
        return filled;
    }

    private void fill(int minX, int minY, int minZ) {
        Arrays.fill(shifts, Double.NaN);
        for (int z = 0; z < 16; z++) {
            int cellZ = z + 2 >> 2;
            for (int x = 0; x < 16; x++) {
                int cell = cellZ * WIDTH + (x + 2 >> 2);
                Holder<Biome> biome = columns[cell];
                boolean same = biome == columns[cell + 1] && biome == columns[cell + WIDTH] && biome == columns[cell + WIDTH + 1];
                for (int y = 0; y < 16; y++) {
                    filled.setUnchecked(x, y, z, same ? biome : nearest(minX, minY, minZ, x, y, z));
                }
            }
        }
    }

    @Override
    public Holder<Biome> getBiome(int x, int y, int z) {
        throw new UnsupportedOperationException("only whole sections");
    }

    /** The biome of the nearest of the eight cell corners around a block, each moved a little. The game decides ties by the same order. */
    private Holder<Biome> nearest(int minX, int minY, int minZ, int x, int y, int z) {
        int best = 0;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int corner = 0; corner < 8; corner++) {
            int right = corner >> 2;
            int up = corner >> 1 & 1;
            int back = corner & 1;
            int cellX = (x + 2 >> 2) + right;
            int cellY = (y + 2 >> 2) + up;
            int cellZ = (z + 2 >> 2) + back;
            int at = shift(minX, minY, minZ, cellX, cellY, cellZ);
            double distance = Mth.square((x + 2 & 3) / 4.0 - right + shifts[at])
                    + Mth.square((y + 2 & 3) / 4.0 - up + shifts[at + 1])
                    + Mth.square((z + 2 & 3) / 4.0 - back + shifts[at + 2]);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = cellZ * WIDTH + cellX;
            }
        }
        return columns[best];
    }

    private int shift(int minX, int minY, int minZ, int cellX, int cellY, int cellZ) {
        int at = ((cellY * WIDTH + cellZ) * WIDTH + cellX) * 3;
        if (Double.isNaN(shifts[at])) {
            Shift.fill(shifts, at, seed, (minX >> 2) + cellX - 1, (minY >> 2) + cellY - 1, (minZ >> 2) + cellZ - 1);
        }
        return at;
    }

    /** Reaches the game's own random numbers for the borders, which only its biome manager may call. */
    private static final class Shift extends BiomeManager {

        private Shift() {
            super(null, 0);
        }

        static void fill(double[] shifts, int at, long seed, int cellX, int cellY, int cellZ) {
            long random = prepareFiddleSeed(seed, cellX, cellY, cellZ);
            shifts[at] = getFiddle(random);
            random = nextFiddleSeed(seed, random);
            shifts[at + 1] = getFiddle(random);
            random = nextFiddleSeed(seed, random);
            shifts[at + 2] = getFiddle(random);
        }
    }
}
