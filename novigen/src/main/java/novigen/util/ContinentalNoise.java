package novigen.util;

import novigen.config.NovigenConfig;

/**
 * A continent distance field built from priority-sampled Voronoi cells. Land occupies the area around a cell's feature
 * point and ocean occupies its edge. The lookup coordinates are strongly domain-warped to keep the cell boundaries from
 * looking geometric.
 */
public class ContinentalNoise {

    /** Outer radii used for landmark blending and biome footprints. */
    public static final double VOLCANO_ISLAND_RADIUS = 160D;
    public static final double VOLCANO_RADIUS = 130D;
    public static final double LAVA_CAVE_INFLUENCE_RADIUS = 320D;
    /** Matches the legacy small-biome footprint so individual taint patches keep their familiar size. */
    public static final double TAINTED_LAND_RADIUS = 75D;
    private static final int POISSON_ROUNDS = 8;
    /**
     * The sea in blocks between the coasts of two continents that the separation aims for. At least 1500 blocks must stay open between the
     * outermost islands of two continents (ContinentGapTest). The archipelago ({@code NovigenArchipelago}) lets land reach at most
     * {@code OUTER_REACH} blocks out to sea from a coast and the ragged coast moves it out by 45 more at most places. The aim lies well above
     * 1500 because the coast distances are estimated from the local slope of the field and each coast draws back by a part of the shortfall only.
     * It works together with the spacing of the continents ({@code NovigenConfig.minimumOceanWidth}) and the warp: a longer or weaker warp
     * stretches the sea less. Measured on 23 seeds with the default settings, the next continent is 2480 blocks away on average, 1536 at least.
     */
    public static final double MIN_CONTINENT_GAP = 2550D + 2D * (130D + 45D);
    /** Most sea the small open-sea islands keep to a continent and to each other, so a wide ocean between continents still has islands in it. */
    private static final double MAX_ISLAND_CLEARANCE = 450D;
    /**
     * Largest field change per block the separation trusts. The domain warp stretches the field by about 4 at most; where the warp folds over itself
     * the measured slope runs to 100, and extrapolating it would claim a coast a few dozen blocks away and cut the continent in two.
     */
    private static final double MAX_FIELD_SLOPE = 4D;
    private static final double WARP_SCALE = 6400D;
    private static final double WARP_STRENGTH = 1800D;
    // Calibrated against preview-sized samples of the eight-round point field. This converts the second moment of
    // continent radii into approximate land coverage before overlapping continents begin to merge.
    private static final double LAND_COVERAGE_DENSITY = 1.82D;
    // Once radii cross the original ocean gap, neighboring continent discs overlap. Preview sweeps provide this small
    // nonlinear correction to the otherwise geometric estimate between roughly 50% and 30% ocean.
    private static final double OVERLAP_CORRECTION_BASE = .75D;
    private static final double OVERLAP_CORRECTION_SLOPE = .46D;
    private static final long CONTINENT_VOLCANO_SEED_SALT = 0x082EFA98EC4E6C89L;
    private static final long CONTINENT_LAVA_CAVE_SEED_SALT = 0x6A09E667F3BCC909L;
    private static final long CONTINENT_TAINTED_LAND_SEED_SALT = 0x3C6EF372FE94F82BL;

    private final long seed;
    private final PoissonPointNoise points;
    private final IslandPointNoise islands;
    private final ContinentLandmarkNoise continentVolcanoes;
    private final ContinentLandmarkNoise continentLavaCaves;
    private final ContinentLandmarkNoise continentTaintedLand;
    private final double minimumContinentWidth;
    private final double continentWidthRange;
    private final double maximumIslandWidth;
    private final double minimumIslandWidth;
    private final double islandWidthRange;
    private final double voronoiRadius;
    private final double continentDilation;
    private final NoiseGenerator warpX;
    private final NoiseGenerator warpY;
    private final double warpScale;
    private final double warpStrength;
    private final double offsetX;
    private final double offsetY;
    private final ThreadLocal<double[]> samples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[5];
        }
    };
    private final ThreadLocal<double[]> continentFields = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[8];
        }
    };
    private final ThreadLocal<double[]> warpSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[4];
        }
    };
    private final ThreadLocal<LandformSample> landformSamples = new ThreadLocal<LandformSample>() {

        @Override
        protected LandformSample initialValue() {
            return new LandformSample();
        }
    };
    private final ThreadLocal<double[]> islandCenterSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[] { Double.NaN, Double.NaN, 0D, 0D };
        }
    };
    private final ThreadLocal<double[]> continentVolcanoSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[6];
        }
    };
    private final ThreadLocal<double[]> continentLavaCaveSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[6];
        }
    };
    private final ThreadLocal<double[]> continentTaintedLandSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[6];
        }
    };
    private final ThreadLocal<double[]> volcanoCenterSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[] { Double.NaN, Double.NaN, 0D, 0D };
        }
    };
    private final ThreadLocal<double[]> lavaCaveCenterSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[] { Double.NaN, Double.NaN, 0D, 0D };
        }
    };
    private final ThreadLocal<double[]> taintedLandCenterSamples = new ThreadLocal<double[]>() {

        @Override
        protected double[] initialValue() {
            return new double[] { Double.NaN, Double.NaN, 0D, 0D };
        }
    };

    public ContinentalNoise(long seed) {
        this.seed = seed;
        minimumContinentWidth = Math
                .min(NovigenConfig.minimumContinentWidth, NovigenConfig.maximumContinentWidth);
        double maximumContinentWidth = Math
                .max(NovigenConfig.minimumContinentWidth, NovigenConfig.maximumContinentWidth);
        minimumIslandWidth = Math.min(NovigenConfig.minimumIslandWidth, NovigenConfig.maximumIslandWidth);
        maximumIslandWidth = Math.max(NovigenConfig.minimumIslandWidth, NovigenConfig.maximumIslandWidth);
        islandWidthRange = maximumIslandWidth - minimumIslandWidth;
        continentWidthRange = maximumContinentWidth - minimumContinentWidth;
        double averageContinentWidth = (minimumContinentWidth + maximumContinentWidth) * 0.5D;
        voronoiRadius = averageContinentWidth + NovigenConfig.averageOceanWidth;
        continentDilation = continentDilation(
                minimumContinentWidth,
                maximumContinentWidth,
                voronoiRadius,
                NovigenConfig.minimumOceanWidth,
                NovigenConfig.maximumOceanFraction);
        warpScale = WARP_SCALE;
        warpStrength = WARP_STRENGTH;
        warpX = new PerlinNoise(seed ^ 0x243F6A8885A308D3L);
        warpY = new PerlinNoise(seed ^ 0x13198A2E03707344L);
        // Prevent the largest two continents from overlapping; later rounds fill the remaining holes.
        points = new PoissonPointNoise(
                seed,
                maximumContinentWidth * 2D + NovigenConfig.minimumOceanWidth,
                POISSON_ROUNDS);
        islands = new IslandPointNoise(
                seed ^ 0xA4093822299F31D0L,
                points,
                maximumContinentWidth,
                NovigenConfig.minimumIslandWidth,
                NovigenConfig.maximumIslandWidth,
                Math.min(MAX_ISLAND_CLEARANCE, NovigenConfig.minimumOceanWidth),
                NovigenConfig.generateSeaIslands ? 0.0F : NovigenConfig.islandPlacementChance); // the islands of the open sea are landmasses of their own (NovigenIslands)
        continentVolcanoes = new ContinentLandmarkNoise(
                seed,
                seed ^ CONTINENT_VOLCANO_SEED_SALT,
                points,
                minimumContinentWidth,
                maximumContinentWidth,
                voronoiRadius,
                NovigenConfig.averageLandmarksPerTypeAndContinent,
                VOLCANO_ISLAND_RADIUS);
        continentLavaCaves = new ContinentLandmarkNoise(
                seed,
                seed ^ CONTINENT_LAVA_CAVE_SEED_SALT,
                points,
                minimumContinentWidth,
                maximumContinentWidth,
                voronoiRadius,
                NovigenConfig.averageLandmarksPerTypeAndContinent,
                LAVA_CAVE_INFLUENCE_RADIUS);
        continentTaintedLand = new ContinentLandmarkNoise(
                seed,
                seed ^ CONTINENT_TAINTED_LAND_SEED_SALT,
                points,
                minimumContinentWidth,
                maximumContinentWidth,
                voronoiRadius,
                NovigenConfig.averageTaintedLandPerContinent,
                TAINTED_LAND_RADIUS);

        double[] origin = new double[5];
        points.sample(0D, 0D, origin);
        offsetX = origin[3];
        offsetY = origin[4];
    }

    /** Returns distance from the shore in blocks: positive on land and negative at sea. */
    public float getValue(int x, int y) {
        return sampleLandform(x, y).value;
    }

    /** The point tables of a rectangle of query cells (inclusive), for the GPU continent kernel; see {@code continent.cl}. */
    public static final class GpuTables {
        public final int cellX0, cellZ0, nx, nz;
        /** Start of each cell's points (in points, three doubles each), with one extra entry at the end. */
        public final int[] continentOffsets, islandOffsets;
        public final double[] continents, islands;

        GpuTables(int cellX0, int cellZ0, int nx, int nz, int[] continentOffsets, double[] continents, int[] islandOffsets, double[] islands) {
            this.cellX0 = cellX0;
            this.cellZ0 = cellZ0;
            this.nx = nx;
            this.nz = nz;
            this.continentOffsets = continentOffsets;
            this.continents = continents;
            this.islandOffsets = islandOffsets;
            this.islands = islands;
        }
    }

    /** Size of the query cells of the point fields, in blocks of the warped plane. */
    public double gpuCellSize() {
        return points.getCellSize();
    }

    /** warpScale, warpStrength, offsetX, offsetY, cellSize, maximumIslandWidth, minimum gap between continents, steepest field slope: what the kernel needs besides the tables. */
    public double[] gpuParams() {
        return new double[] { warpScale, warpStrength, offsetX, offsetY, points.getCellSize(), maximumIslandWidth, MIN_CONTINENT_GAP, MAX_FIELD_SLOPE };
    }

    /** The largest distance the domain warp moves a position, in blocks (twice the strength times the noise's bound, with slack). */
    public double gpuWarpReach() {
        return warpStrength * 2D * 1.5D + 16D;
    }

    public PerlinNoise gpuWarpX() {
        return (PerlinNoise) warpX;
    }

    public PerlinNoise gpuWarpY() {
        return (PerlinNoise) warpY;
    }

    /** The point tables for query cells {@code cellX0..cellX1} by {@code cellZ0..cellZ1}, as the CPU path's own region lookups give them. */
    public GpuTables gpuTables(int cellX0, int cellZ0, int cellX1, int cellZ1) {
        int nx = cellX1 - cellX0 + 1, nz = cellZ1 - cellZ0 + 1;
        int[] contOff = new int[nx * nz + 1], islOff = new int[nx * nz + 1];
        java.util.ArrayList<double[]> conts = new java.util.ArrayList<>(), isls = new java.util.ArrayList<>();
        for (int cz = 0; cz < nz; cz++) {
            for (int cx = 0; cx < nx; cx++) {
                int cell = cz * nx + cx;
                double[] c = points.regionTable(cellX0 + cx, cellZ0 + cz, continentRadii);
                double[] i = islands.regionTable(cellX0 + cx, cellZ0 + cz);
                conts.add(c);
                isls.add(i);
                contOff[cell + 1] = contOff[cell] + c.length / 3;
                islOff[cell + 1] = islOff[cell] + i.length / 3;
            }
        }
        return new GpuTables(cellX0, cellZ0, nx, nz, contOff, flatten(conts, contOff[nx * nz]), islOff, flatten(isls, islOff[nx * nz]));
    }

    private static double[] flatten(java.util.List<double[]> parts, int points) {
        double[] all = new double[points * 3];
        int at = 0;
        for (double[] part : parts) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        return all;
    }

    /** Like {@link #getValue}, for the continents alone: the small open-sea islands are left out. */
    public float getContinentValue(int x, int y) {
        return sampleLandform(x, y).continent;
    }

    /** Returns the seed coordinates of the nearest continent, packed as two signed integers: the same for every column of one continent. */
    public long getContinentSeedCoordinates(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        return (long) sample.continentSeedX << 32 | sample.continentSeedZ & 0xffffffffL;
    }

    /** True when this land coordinate belongs to the smaller island field rather than a continent. */
    public boolean isIsland(int x, int y) {
        return sampleLandform(x, y).island;
    }

    /** Returns 0/1 for a small/large island, or -1 when the coordinate is not on an island. */
    public int getIslandSizeTier(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.island) return -1;
        double fraction = islandWidthRange == 0D ? 0D : (sample.islandWidth - minimumIslandWidth) / islandWidthRange;
        return fraction < .5D ? 0 : 1;
    }

    /** Returns the winning island seed coordinates, packed as two signed integers. */
    public long getIslandSeedCoordinates(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.island) return Long.MIN_VALUE;
        return (long) sample.islandSeedX << 32 | sample.islandSeedZ & 0xffffffffL;
    }

    /** Returns the approximate physical centre of the winning island after inverting the coastline warp. */
    public long getIslandCenterCoordinates(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.island) return Long.MIN_VALUE;
        double[] center = getIslandCenter(sample.islandSeedX, sample.islandSeedZ);
        return (long) Math.round(center[2]) << 32 | Math.round(center[3]) & 0xffffffffL;
    }

    private double[] getIslandCenter(int seedX, int seedZ) {
        double[] center = islandCenterSamples.get();
        if (center[0] == seedX && center[1] == seedZ) return center;
        double centerX = seedX - offsetX;
        double centerZ = seedZ - offsetY;
        for (int iteration = 0; iteration < 12; iteration++) {
            double noiseX = centerX / warpScale;
            double noiseZ = centerZ / warpScale;
            double warpedX = centerX + warpX.noise2((float) noiseX, (float) noiseZ) * warpStrength
                    + warpX.noise2((float) (noiseX * 2D), (float) (noiseZ * 2D)) * warpStrength
                    + offsetX;
            double warpedZ = centerZ + warpY.noise2((float) noiseX, (float) noiseZ) * warpStrength
                    + warpY.noise2((float) (noiseX * 2D), (float) (noiseZ * 2D)) * warpStrength
                    + offsetY;
            centerX -= (warpedX - seedX) * .5D;
            centerZ -= (warpedZ - seedZ) * .5D;
        }
        center[0] = seedX;
        center[1] = seedZ;
        center[2] = centerX;
        center[3] = centerZ;
        return center;
    }

    /**
     * The continent field (largest of radius - distance over the points near the position, in the warped plane) with every two continents drawn
     * apart to at least {@link #MIN_CONTINENT_GAP} blocks of sea between their coasts. A field value is a distance to a coast in the warped plane,
     * and the warp stretches or squeezes that by up to a factor of two or so, so the distance in blocks is the value over the field's slope per block
     * (a finite difference of the same two fields over a few blocks). Where the sea between the two coasts, in blocks, falls short, both coasts
     * draw back by half the shortfall: the field of the nearer one drops by that many blocks' worth. The shift is symmetric in the two fields (so it
     * is continuous where the nearer continent changes), zero wherever there is room, and below one block per block.
     */
    private double separatedContinent(int x, int y, double wx, double wz) {
        double[] f = continentFields.get();
        points.sampleMaxFieldTwo(wx, wz, continentRadii, f);
        double first = f[0];
        double second = f[4];
        if (!(second > Double.NEGATIVE_INFINITY)) return first;
        // cheap exit: with first + second below this the two coasts are far apart whatever the warp does
        if (first + second < -MIN_CONTINENT_GAP * 3D) return first;
        double h = 8D;
        double[] shifted = warpSamples.get();
        warp(x + h, y, shifted, 0);
        warp(x, y + h, shifted, 2);
        double slope1 = slope(f[1], f[2], f[3], first, wx, wz, shifted);
        double slope2 = slope(f[5], f[6], f[7], second, wx, wz, shifted);
        // blocks out to the coast, never negative: deep inside a continent the coast is behind it, which says nothing about the sea beyond
        double blocks1 = Math.max(0D, -first / slope1);
        double blocks2 = Math.max(0D, -second / slope2);
        double shortfall = MIN_CONTINENT_GAP * .5D - (blocks1 + blocks2) * .5D;
        if (shortfall <= 0D) return first;
        return first - shortfall * (slope1 + slope2) * .5D;
    }

    /** Blocks-to-field slope of one continent's field: how fast radius - distance changes per block step at the position. */
    private double slope(double cx, double cz, double radius, double value, double wx, double wz, double[] shifted) {
        double dx = radius - Math.hypot(shifted[0] + offsetX - cx, shifted[1] + offsetY - cz) - value;
        double dz = radius - Math.hypot(shifted[2] + offsetX - cx, shifted[3] + offsetY - cz) - value;
        return Math.min(MAX_FIELD_SLOPE, Math.max(.25D, Math.hypot(dx, dz) / 8D));
    }

    private void warp(double x, double y, double[] out, int at) {
        double noiseX = x / warpScale;
        double noiseY = y / warpScale;
        out[at] = x + warpX.noise2((float) noiseX, (float) noiseY) * warpStrength
                + warpX.noise2((float) (noiseX * 2D), (float) (noiseY * 2D)) * warpStrength;
        out[at + 1] = y + warpY.noise2((float) noiseX, (float) noiseY) * warpStrength
                + warpY.noise2((float) (noiseX * 2D), (float) (noiseY * 2D)) * warpStrength;
    }

    private LandformSample sampleLandform(int x, int y) {
        LandformSample result = landformSamples.get();
        if (result.valid && result.x == x && result.y == y) return result;

        double[] sample = samples.get();
        double noiseX = x / warpScale;
        double noiseY = y / warpScale;
        double warpedX = x + warpX.noise2((float) noiseX, (float) noiseY) * warpStrength
                + warpX.noise2((float) (noiseX * 2D), (float) (noiseY * 2D)) * warpStrength;
        double warpedY = y + warpY.noise2((float) noiseX, (float) noiseY) * warpStrength
                + warpY.noise2((float) (noiseX * 2D), (float) (noiseY * 2D)) * warpStrength;
        points.sample(warpedX + offsetX, warpedY + offsetY, sample);
        double continent = separatedContinent(x, y, warpedX + offsetX, warpedY + offsetY);
        double[] fields = continentFields.get();
        result.continent = (float) continent;
        result.continentSeedX = (int) Math.round(fields[1]);
        result.continentSeedZ = (int) Math.round(fields[2]);

        result.x = x;
        result.y = y;
        result.valid = true;
        result.island = false;
        result.islandWidth = 0D;
        result.islandSeedX = 0;
        result.islandSeedZ = 0;
        result.islandLocalX = 0f;
        result.islandLocalZ = 0f;
        result.volcano = false;
        result.volcanoIsland = false;
        result.volcanoKey = Long.MIN_VALUE;
        result.volcanoCenterX = 0D;
        result.volcanoCenterZ = 0D;
        result.lavaCave = false;
        result.lavaCaveKey = Long.MIN_VALUE;
        result.lavaCaveCenterX = 0D;
        result.lavaCaveCenterZ = 0D;
        result.lavaCaveLocalX = 0f;
        result.lavaCaveLocalZ = 0f;
        result.taintedLand = false;
        if (continent >= 0D && NovigenConfig.averageLandmarksPerTypeAndContinent > 0f) {
            double[] volcano = continentVolcanoSamples.get();
            continentVolcanoes.sample(warpedX + offsetX, warpedY + offsetY, volcano);
            if (Double.isFinite(volcano[0])) {
                double[] center = getVolcanoCenter(volcano[1], volcano[2]);
                double localX = x - center[2];
                double localZ = y - center[3];
                if (localX * localX + localZ * localZ <= VOLCANO_ISLAND_RADIUS * VOLCANO_ISLAND_RADIUS) {
                    result.volcano = true;
                    result.volcanoKey = ContinentLandmarkNoise.candidateKey(
                            seed ^ CONTINENT_VOLCANO_SEED_SALT,
                            (int) volcano[3],
                            (int) volcano[4],
                            (int) volcano[5]);
                    result.volcanoCenterX = center[2];
                    result.volcanoCenterZ = center[3];
                    result.islandLocalX = (float) localX;
                    result.islandLocalZ = (float) localZ;
                }
            }
            double[] lavaCave = continentLavaCaveSamples.get();
            continentLavaCaves.sample(warpedX + offsetX, warpedY + offsetY, lavaCave);
            if (Double.isFinite(lavaCave[0])) {
                double[] center = getLandmarkCenter(lavaCave[1], lavaCave[2], lavaCaveCenterSamples.get());
                double localX = x - center[2];
                double localZ = y - center[3];
                if (localX * localX + localZ * localZ <= LAVA_CAVE_INFLUENCE_RADIUS * LAVA_CAVE_INFLUENCE_RADIUS) {
                    result.lavaCave = true;
                    result.lavaCaveKey = ContinentLandmarkNoise.candidateKey(
                            seed ^ CONTINENT_LAVA_CAVE_SEED_SALT,
                            (int) lavaCave[3],
                            (int) lavaCave[4],
                            (int) lavaCave[5]);
                    result.lavaCaveCenterX = center[2];
                    result.lavaCaveCenterZ = center[3];
                    result.lavaCaveLocalX = (float) localX;
                    result.lavaCaveLocalZ = (float) localZ;
                }
            }
        }
        if (continent >= 0D && NovigenConfig.perContinentTaintedLand
                && NovigenConfig.averageTaintedLandPerContinent > 0f) {
            double[] taintedLand = continentTaintedLandSamples.get();
            continentTaintedLand.sample(warpedX + offsetX, warpedY + offsetY, taintedLand);
            if (Double.isFinite(taintedLand[0])) {
                double[] center = getLandmarkCenter(taintedLand[1], taintedLand[2], taintedLandCenterSamples.get());
                double localX = x - center[2];
                double localZ = y - center[3];
                result.taintedLand = localX * localX + localZ * localZ <= TAINTED_LAND_RADIUS * TAINTED_LAND_RADIUS;
            }
        }
        if (continent >= maximumIslandWidth) {
            result.value = (float) continent;
            return result;
        }

        islands.sample(warpedX + offsetX, warpedY + offsetY, sample);
        double island = sample[0];
        result.value = (float) Math.max(continent, island);
        result.island = island >= 0D && island > continent;
        if (result.island) {
            result.islandWidth = sample[1];
            result.islandSeedX = (int) Math.round(sample[2]);
            result.islandSeedZ = (int) Math.round(sample[3]);
            double[] center = getIslandCenter(result.islandSeedX, result.islandSeedZ);
            result.islandLocalX = (float) (x - center[2]);
            result.islandLocalZ = (float) (y - center[3]);
            result.volcano = getIslandSizeTier(result.islandWidth) == 1
                    && random01(result.islandSeedX, result.islandSeedZ, 17)
                            < NovigenConfig.largeIslandVolcanoChance;
            if (result.volcano) {
                result.volcanoIsland = true;
                result.volcanoKey = (long) result.islandSeedX << 32 | result.islandSeedZ & 0xffffffffL;
                result.volcanoCenterX = center[2];
                result.volcanoCenterZ = center[3];
            }
        }
        return result;
    }

    private final PoissonPointNoise.RadiusFunction continentRadii = new PoissonPointNoise.RadiusFunction() {

        @Override
        public double radius(int cellX, int cellY) {
            double width = minimumContinentWidth + random01(cellX, cellY, 0) * continentWidthRange;
            return Math.min(voronoiRadius, width) + continentDilation;
        }
    };

    private static double continentDilation(double minimumWidth, double maximumWidth, double radiusLimit,
            double minimumOceanWidth, double oceanLimit) {
        if (oceanLimit >= 1D) return 0D;

        double lowerRadius = Math.min(radiusLimit, minimumWidth);
        double upperRadius = Math.min(radiusLimit, maximumWidth);
        double meanRadius = (lowerRadius + upperRadius) * .5D;
        double meanSquaredRadius = (lowerRadius * lowerRadius + lowerRadius * upperRadius + upperRadius * upperRadius)
                / 3D;
        double pointSpacing = maximumWidth * 2D + minimumOceanWidth;
        double requestedLandFraction = 1D - oceanLimit;
        double overlapCorrection = OVERLAP_CORRECTION_BASE + OVERLAP_CORRECTION_SLOPE * requestedLandFraction;
        double desiredLandFraction = Math.min(1D, requestedLandFraction * overlapCorrection);
        double desiredMeanSquaredRadius = desiredLandFraction * pointSpacing * pointSpacing / LAND_COVERAGE_DENSITY;
        if (desiredMeanSquaredRadius <= meanSquaredRadius) return 0D;
        return Math.sqrt(meanRadius * meanRadius + desiredMeanSquaredRadius - meanSquaredRadius) - meanRadius;
    }

    private int getIslandSizeTier(double width) {
        double fraction = islandWidthRange == 0D ? 0D : (width - minimumIslandWidth) / islandWidthRange;
        return fraction < .5D ? 0 : 1;
    }

    public long getVolcanoCoordinates(int x, int y) {
        return getVolcanoCoordinates(x, y, VOLCANO_RADIUS);
    }

    public long getVolcanoVicinityCoordinates(int x, int y) {
        return getVolcanoCoordinates(x, y, VOLCANO_ISLAND_RADIUS);
    }

    private long getVolcanoCoordinates(int x, int y, double radius) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.volcano || sample.islandLocalX * sample.islandLocalX + sample.islandLocalZ * sample.islandLocalZ
                > radius * radius)
            return Long.MIN_VALUE;
        return (long) Float.floatToRawIntBits(sample.islandLocalX) << 32
                | Float.floatToRawIntBits(sample.islandLocalZ) & 0xffffffffL;
    }

    public static float unpackVolcanoX(long coordinates) {
        return Float.intBitsToFloat((int) (coordinates >>> 32));
    }

    public static float unpackVolcanoY(long coordinates) {
        return Float.intBitsToFloat((int) coordinates);
    }

    public long getVolcanoSeedKey(int x, int y) {
        return sampleLandform(x, y).volcanoKey;
    }

    public boolean isIslandVolcano(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        return sample.volcano && sample.volcanoIsland;
    }

    public long getVolcanoCenterCoordinates(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.volcano) return Long.MIN_VALUE;
        return (long) Math.round(sample.volcanoCenterX) << 32 | Math.round(sample.volcanoCenterZ) & 0xffffffffL;
    }

    public long getLavaCaveCoordinates(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.lavaCave) return Long.MIN_VALUE;
        return (long) Float.floatToRawIntBits(sample.lavaCaveLocalX) << 32
                | Float.floatToRawIntBits(sample.lavaCaveLocalZ) & 0xffffffffL;
    }

    public long getLavaCaveSeedKey(int x, int y) {
        return sampleLandform(x, y).lavaCaveKey;
    }

    public long getLavaCaveCenterCoordinates(int x, int y) {
        LandformSample sample = sampleLandform(x, y);
        if (!sample.lavaCave) return Long.MIN_VALUE;
        return (long) Math.round(sample.lavaCaveCenterX) << 32 | Math.round(sample.lavaCaveCenterZ) & 0xffffffffL;
    }

    /** True when this coordinate lies inside one of the Tainted Land patches allotted to a continent. */
    public boolean isTaintedLandAt(int x, int y) {
        return sampleLandform(x, y).taintedLand;
    }

    private double[] getVolcanoCenter(double seedX, double seedZ) {
        return getLandmarkCenter(seedX, seedZ, volcanoCenterSamples.get());
    }

    private double[] getLandmarkCenter(double seedX, double seedZ, double[] center) {
        if (center[0] == seedX && center[1] == seedZ) return center;
        double centerX = seedX - offsetX;
        double centerZ = seedZ - offsetY;
        for (int iteration = 0; iteration < 12; iteration++) {
            double noiseX = centerX / warpScale;
            double noiseZ = centerZ / warpScale;
            double warpedX = centerX + warpX.noise2((float) noiseX, (float) noiseZ) * warpStrength
                    + warpX.noise2((float) (noiseX * 2D), (float) (noiseZ * 2D)) * warpStrength
                    + offsetX;
            double warpedZ = centerZ + warpY.noise2((float) noiseX, (float) noiseZ) * warpStrength
                    + warpY.noise2((float) (noiseX * 2D), (float) (noiseZ * 2D)) * warpStrength
                    + offsetY;
            centerX -= (warpedX - seedX) * .5D;
            centerZ -= (warpedZ - seedZ) * .5D;
        }
        center[0] = seedX;
        center[1] = seedZ;
        center[2] = centerX;
        center[3] = centerZ;
        return center;
    }

    private double random01(int cellX, int cellY, int salt) {
        long value = seed;
        value ^= (long) cellX * 341873128712L;
        value ^= (long) cellY * 132897987541L;
        value ^= (long) salt * 42317861L;
        value ^= value >>> 33;
        value *= 0xff51afd7ed558ccdL;
        value ^= value >>> 33;
        value *= 0xc4ceb9fe1a85ec53L;
        value ^= value >>> 33;
        return (value >>> 11) * 0x1.0p-53;
    }

    private static final class LandformSample {

        private int x;
        private int y;
        private boolean valid;
        private float value;
        private float continent;
        private int continentSeedX;
        private int continentSeedZ;
        private boolean island;
        private double islandWidth;
        private int islandSeedX;
        private int islandSeedZ;
        private float islandLocalX;
        private float islandLocalZ;
        private boolean volcano;
        private boolean volcanoIsland;
        private long volcanoKey;
        private double volcanoCenterX;
        private double volcanoCenterZ;
        private boolean lavaCave;
        private long lavaCaveKey;
        private double lavaCaveCenterX;
        private double lavaCaveCenterZ;
        private float lavaCaveLocalX;
        private float lavaCaveLocalZ;
        private boolean taintedLand;
    }
}
