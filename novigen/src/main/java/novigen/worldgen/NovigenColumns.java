package novigen.worldgen;

import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import novigen.config.NovigenConfig;
import novigen.util.ContinentalNoise;
import novigen.util.NoiseGenerator;

/**
 * The block-by-block build of one terrain column, written once and used by everything that has to agree with the world:
 * {@link NovigenChunkGenerator} (the real chunks) calls these methods on its chunk, and Noviux SeedGen (the far LODs, built from the seed on the
 * client without a server) calls the very same methods on an array. There is deliberately no second copy of any rule here or anywhere else,
 * so a change to the ground (a new surface rule, another canyon band) shows up in the real chunks and in the LODs at the same time.
 *
 * <p>The three steps follow the generator's own order: {@link #fillTerrain} (what {@code fillFromNoise} places), {@link #paintSurface} (what
 * {@code buildSurface} does to the top blocks) and the carver of the mountain rivers ({@link #carveMountainRiver}).
 */
public final class NovigenColumns {

    private NovigenColumns() {}

    /** One column of blocks, addressed by absolute world y. */
    public interface Column {
        BlockState get(int y);

        void set(int y, BlockState state);
    }

    public static final BlockState STONE = Blocks.STONE.defaultBlockState();
    public static final BlockState DEEPSLATE = Blocks.DEEPSLATE.defaultBlockState();
    public static final BlockState WATER = Blocks.WATER.defaultBlockState();
    public static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
    public static final BlockState AIR = Blocks.AIR.defaultBlockState();
    public static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    public static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    public static final BlockState SAND = Blocks.SAND.defaultBlockState();
    public static final BlockState SANDSTONE = Blocks.SANDSTONE.defaultBlockState();
    public static final BlockState SMOOTH_SANDSTONE = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
    public static final BlockState RED_SAND = Blocks.RED_SAND.defaultBlockState();
    public static final BlockState TERRACOTTA = Blocks.TERRACOTTA.defaultBlockState();
    public static final BlockState SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
    public static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    public static final BlockState BASALT = Blocks.BASALT.defaultBlockState();
    public static final BlockState COARSE_DIRT = Blocks.COARSE_DIRT.defaultBlockState();

    private static final BlockState[] CANYON_BANDS = {
            Blocks.TERRACOTTA.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState(),
            Blocks.RED_SANDSTONE.defaultBlockState(), Blocks.RED_TERRACOTTA.defaultBlockState(),
            Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.BROWN_TERRACOTTA.defaultBlockState()
    };

    /** A column kept in an array (index {@code y - minY}); heights outside it read as air and are not written. */
    public static final class ArrayColumn implements Column {
        private final BlockState[] states;
        private final int minY;

        public ArrayColumn(BlockState[] states, int minY) {
            this.states = states;
            this.minY = minY;
        }

        @Override
        public BlockState get(int y) {
            int i = y - this.minY;
            return i < 0 || i >= this.states.length ? AIR : this.states[i];
        }

        @Override
        public void set(int y, BlockState state) {
            int i = y - this.minY;
            if (i >= 0 && i < this.states.length) this.states[i] = state;
        }
    }

    /**
     * Builds the column a freshly generated chunk has after {@code fillFromNoise} and {@code buildSurface} (terrain, water, and the surface rules), from
     * nothing but the biome source: this is what Noviux SeedGen calls for every LOD column, so it needs no chunk, level or server. Structures'
     * foundations, the carvers and the features (trees, grass, ores) come after and are not part of it.
     *
     * @param biome  the biome at the column, or null to ask the biome source
     * @param states receives the column, index {@code y - minY}, {@code height} entries
     * @param maxDiffOut when not null, element 0 receives the biggest step to a neighbouring column that the surface rules saw (a slope measure)
     * @return the column's solid surface height (after the height clamp)
     */
    public static int buildColumn(NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int minY, int height, int seaLevel, BlockState[] states, int[] maxDiffOut) {
        return buildColumn(biomes, biome, wx, wz, minY, height, seaLevel, states, maxDiffOut, null, true);
    }

    private static int buildNaturalColumn(NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int minY, int height, int seaLevel, BlockState[] states, int[] maxDiffOut,
            boolean finished) {
        int maxY = minY + height - 1;
        for (int i = 0; i < height; i++) states[i] = AIR;
        ArrayColumn col = new ArrayColumn(states, minY);

        int surfaceY = clampSurface(rawHeight(biomes, wx, wz, seaLevel), minY, maxY);
        fillTerrain(col, wx, wz, surfaceY, minY, seaLevel);

        // buildSurface: the neighbour heights inside the chunk come off its heightmap (the clamped surface or the sea, minus one like selfH), over the chunk edge
        // the chunk cannot see the next one's heightmap and uses the raw height
        int topY = topY(surfaceY, seaLevel);
        int selfH = topY - 1;
        int hL = (wx & 15) > 0 ? topY(clampSurface(rawHeight(biomes, wx - 1, wz, seaLevel), minY, maxY), seaLevel) - 1 : rawHeight(biomes, wx - 1, wz, seaLevel);
        int hR = (wx & 15) < 15 ? topY(clampSurface(rawHeight(biomes, wx + 1, wz, seaLevel), minY, maxY), seaLevel) - 1 : rawHeight(biomes, wx + 1, wz, seaLevel);
        int hD = (wz & 15) > 0 ? topY(clampSurface(rawHeight(biomes, wx, wz - 1, seaLevel), minY, maxY), seaLevel) - 1 : rawHeight(biomes, wx, wz - 1, seaLevel);
        int hU = (wz & 15) < 15 ? topY(clampSurface(rawHeight(biomes, wx, wz + 1, seaLevel), minY, maxY), seaLevel) - 1 : rawHeight(biomes, wx, wz + 1, seaLevel);
        int maxDiff = maxDiff(selfH, hL, hR, hD, hU);
        paintSurface(col, biomes, biome != null ? biome : biomes.getBiomeAtBlock(wx, wz), wx, wz, topY, maxDiff, seaLevel, minY);
        // Ponds, lakes and rivers: mud, clay, moss and grass instead of bare stone and gravel on the bed and banks (same rule as the real chunks)
        NovigenWaterLife.applyEdges(col, biomes, biome != null ? biome : biomes.getBiomeAtBlock(wx, wz), wx, wz, surfaceY, seaLevel, minY, maxY);
        // Cave entrances open on the surface, so the LODs show them too (the real chunks run the same rule over the whole column)
        if (!finished) {
            if (maxDiffOut != null) maxDiffOut[0] = maxDiff;
            return surfaceY;
        }
        if (NovigenConfig.generateCaves) {
            int groundY = clampSurface(rawHeight(biomes, wx, wz, seaLevel), minY, maxY);
            carveSurfaceCaves(col, biomes, wx, wz, groundY, minY, seaLevel, null);
            dropFloatingLayers(col, groundY, maxY);
        }
        // Tectonic-style mountain river tunnels and arched portals (shared with real chunks so far LODs show the cave mouths and water)
        if (NovigenConfig.generateMountainRiverTunnels && !biomes.onOwnLand(wx, wz)) {
            carveMountainRiver(col, biomes.getTerrainNoise(), biomes.getContinents(), wx, wz, surfaceY, seaLevel);
            // a river tunnel that opens the ground under the snow or sand layers leaves them in the air; the real chunks clear them after the river carve
            dropFloatingLayers(col, clampSurface(rawHeight(biomes, wx, wz, seaLevel), minY, maxY), maxY);
        }
        // TFC-style rock layers on the stone the surface rules left (the real chunks do the same after their ores)
        NovigenRockLayers.applyColumn(col, biomes, wx, wz, surfaceY);
        if (maxDiffOut != null) maxDiffOut[0] = maxDiff;
        return surfaceY;
    }

    /**
     * {@link #buildColumn} for a column that structure foundations reach: the village plateau and its skirt, and the footprints of the other structures with a terrain adjustment
     * ({@code regions} as {@link StructureTerrainBlender#collectRegions} makes them for the chunk). Every step is the one a real chunk takes when structure starts reach it
     * ({@code fillTerrainChunk}, {@code buildSurface}, the carvers with the rock roof under the pieces kept, the river tunnels): the terrain is filled to the blended height,
     * the slope the surface rules see comes off the blended neighbours, the smooth sand and snow layers follow the blended ground, the cave entrances are measured from it.
     * With no regions this is exactly {@link #buildColumn}.
     */
    public static int buildColumn(NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int minY, int height, int seaLevel, BlockState[] states, int[] maxDiffOut,
            List<StructureTerrainBlender.FootprintRegion> regions) {
        return buildColumn(biomes, biome, wx, wz, minY, height, seaLevel, states, maxDiffOut, regions, true);
    }

    /**
     * As above; not {@code finished}, the column is what a real chunk holds before its carver step: terrain, water and surface, with neither caves nor rock layers. A caller
     * that decorates the ground carves it with {@link NovigenChunkGenerator#carveSurface} and lays the rock layers when the plants stand
     * ({@link NovigenRockLayers#applyColumn}), the order of a real chunk.
     */
    public static int buildColumn(NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int minY, int height, int seaLevel, BlockState[] states, int[] maxDiffOut,
            List<StructureTerrainBlender.FootprintRegion> regions, boolean finished) {
        if (regions == null || regions.isEmpty()) return buildNaturalColumn(biomes, biome, wx, wz, minY, height, seaLevel, states, maxDiffOut, finished);
        int maxY = minY + height - 1;
        for (int i = 0; i < height; i++) states[i] = AIR;
        ArrayColumn col = new ArrayColumn(states, minY);
        Holder<Biome> here = biome != null ? biome : biomes.getBiomeAtBlock(wx, wz);

        int surfaceY = StructureTerrainBlender.blendColumn(wx, wz, clampSurface(rawHeight(biomes, wx, wz, seaLevel), minY, maxY), minY, maxY, regions).surfaceY();
        fillTerrain(col, wx, wz, surfaceY, minY, seaLevel);

        // buildSurface: a neighbour inside the chunk is read off its heightmap (the blended surface, or the sea), over the chunk edge the blended natural height is used
        int topY = topY(surfaceY, seaLevel);
        int selfH = topY - 1;
        int hL = (wx & 15) > 0 ? topY(blendedGround(biomes, wx - 1, wz, minY, maxY, seaLevel, regions), seaLevel) - 1 : blendedGround(biomes, wx - 1, wz, minY, maxY, seaLevel, regions);
        int hR = (wx & 15) < 15 ? topY(blendedGround(biomes, wx + 1, wz, minY, maxY, seaLevel, regions), seaLevel) - 1 : blendedGround(biomes, wx + 1, wz, minY, maxY, seaLevel, regions);
        int hD = (wz & 15) > 0 ? topY(blendedGround(biomes, wx, wz - 1, minY, maxY, seaLevel, regions), seaLevel) - 1 : blendedGround(biomes, wx, wz - 1, minY, maxY, seaLevel, regions);
        int hU = (wz & 15) < 15 ? topY(blendedGround(biomes, wx, wz + 1, minY, maxY, seaLevel, regions), seaLevel) - 1 : blendedGround(biomes, wx, wz + 1, minY, maxY, seaLevel, regions);
        int maxDiff = maxDiff(selfH, hL, hR, hD, hU);
        boolean inStructureBlend = StructureTerrainBlender.blendColumn(wx, wz, rawHeight(biomes, wx, wz, seaLevel), minY, maxY, regions).blendWeight() > 0.15;
        int slope = (inStructureBlend && maxDiff <= 3) ? 1 : maxDiff;
        GroundField previous = GROUND_FIELD.get();
        setGroundField(structureGroundField(biomes, regions, minY, maxY, seaLevel));
        try {
            paintSurface(col, biomes, here, wx, wz, topY, slope, seaLevel, minY);
            NovigenWaterLife.applyEdges(col, biomes, here, wx, wz, blendedGround(biomes, wx, wz, minY, maxY, seaLevel, regions), seaLevel, minY, maxY);
        } finally {
            setGroundField(previous);
        }
        if (!finished) {
            if (maxDiffOut != null) maxDiffOut[0] = maxDiff;
            return surfaceY;
        }
        if (NovigenConfig.generateCaves) {
            int groundY = surfaceY;
            carveSurfaceCaves(col, biomes, wx, wz, groundY, minY, seaLevel, regions);
            dropFloatingLayers(col, groundY, maxY);
        }
        if (NovigenConfig.generateMountainRiverTunnels && !biomes.onOwnLand(wx, wz)) {
            carveMountainRiver(col, biomes.getTerrainNoise(), biomes.getContinents(), wx, wz, surfaceY, seaLevel);
            dropFloatingLayers(col, surfaceY, maxY); // see the other buildColumn
        }
        NovigenRockLayers.applyColumn(col, biomes, wx, wz, surfaceY);
        if (maxDiffOut != null) maxDiffOut[0] = maxDiff;
        return surfaceY;
    }

    /**
     * The caves of the zone under the surface. The rock that must stay ({@link NovigenBiomeSource#caveRoof}: under village pieces and the snow fields of the Arctic) is put
     * back where a carver hollowed it, as {@link NovigenChunkGenerator#restoreStructureRoof} does in a real chunk.
     */
    private static void carveSurfaceCaves(ArrayColumn col, NovigenBiomeSource biomes, int wx, int wz, int groundY, int minY, int seaLevel, List<StructureTerrainBlender.FootprintRegion> regions) {
        int roof = biomes.wholeRoof(wx, wz, groundY, regions);
        BlockState[] kept = roof > 0 ? new BlockState[roof] : null;
        for (int k = 0; k < roof && groundY - k >= minY + 5; k++) kept[k] = col.get(groundY - k);
        carveCaves(col, biomes.caveField(), wx, wz, groundY, groundY, minY, seaLevel, biomes.seedValue(), groundY - NovigenCaveField.ENTRANCE_DEPTH);
        if (NovigenConfig.generateCaveBiomes && NovigenConfig.generateIceCaverns) NovigenIceCaverns.carve(col, biomes, wx, wz, minY, true);
        for (int k = 0; k < roof; k++) {
            BlockState was = kept[k];
            if (was == null || was.isAir() || was.is(Blocks.WATER) || was.is(Blocks.LAVA)) continue;
            BlockState now = col.get(groundY - k);
            if (now.isAir() || now.is(Blocks.WATER) || now.is(Blocks.LAVA)) col.set(groundY - k, was);
        }
    }

    /** The natural height of a column (the clamped one the terrain fill uses) blended with the structure foundations: what {@code effectiveNeighborHeight} reads in a real chunk. */
    public static int blendedGround(NovigenBiomeSource biomes, int wx, int wz, int minY, int maxY, int seaLevel, List<StructureTerrainBlender.FootprintRegion> regions) {
        int base = Math.max(minY + 5, Math.min(maxY - 4, rawHeight(biomes, wx, wz, seaLevel)));
        return regions == null || regions.isEmpty() ? base : StructureTerrainBlender.blendColumn(wx, wz, base, minY, maxY, regions).surfaceY();
    }

    /** The natural height blended with the structure foundations, with its fraction, as the terrain was filled (memoised: the layers ask for the same columns often). */
    public static GroundField structureGroundField(NovigenBiomeSource biomes, List<StructureTerrainBlender.FootprintRegion> regions, int minY, int maxY, int seaLevel) {
        java.util.HashMap<Long, StructureTerrainBlender.BlendResult> memo = new java.util.HashMap<>();
        java.util.function.BiFunction<Integer, Integer, StructureTerrainBlender.BlendResult> blend = (wx, wz) ->
                memo.computeIfAbsent(((long) wx << 32) ^ (wz & 0xffffffffL), k -> {
                    float natural = biomes.heightFAt(wx, wz, seaLevel);
                    int base = clampSurface(rawHeight(biomes, wx, wz, seaLevel), minY, maxY);
                    // the whole block height is the very one the terrain fill used; its fraction comes from the float height where it is in range
                    double baseF = Math.abs(natural - base) <= 0.75f ? natural : base;
                    StructureTerrainBlender.BlendResult r = StructureTerrainBlender.blendColumn(wx, wz, baseF, minY, maxY, regions);
                    int y = StructureTerrainBlender.blendColumn(wx, wz, base, minY, maxY, regions).surfaceY();
                    return new StructureTerrainBlender.BlendResult(y, r.blendWeight(), Math.abs(r.surfaceF() - y) <= 0.75 ? r.surfaceF() : y);
                });
        return new GroundField() {
            @Override
            public float heightF(int wx, int wz) {
                return (float) blend.apply(wx, wz).surfaceF();
            }

            @Override
            public int height(int wx, int wz) {
                return blend.apply(wx, wz).surfaceY();
            }

            @Override
            public double weight(int wx, int wz) {
                return blend.apply(wx, wz).blendWeight();
            }
        };
    }

    /**
     * A cave entrance that cut the ground under the snow or sand layers leaves them in the air (the layers are painted before the caves, and can be a
     * whole block plus seven eighths). From the ground up, every snow or sand layer or whole snow or sand block with air under it is removed, as the
     * real chunks do in {@code NovigenChunkGenerator#clearFloatingLayers}.
     */
    static void dropFloatingLayers(Column col, int groundY, int maxY) {
        if (!col.get(groundY).isAir()) return;
        for (int y = groundY + 1; y <= Math.min(groundY + 3, maxY - 1); y++) {
            BlockState s = col.get(y);
            boolean layer = s.is(Blocks.SNOW) || s.getBlock() instanceof novigen.block.SandLayerBlock
                    || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(net.minecraft.tags.BlockTags.SAND);
            if (!layer) break;
            col.set(y, AIR);
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<Holder<Biome>, String> BIOME_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The registry name of a biome as a string ("" when it has none), built once per biome and not once per column. */
    public static String biomeId(Holder<Biome> biome) {
        String id = BIOME_IDS.get(biome);
        if (id == null) {
            id = biome.unwrapKey().map(k -> k.location().toString()).orElse("");
            BIOME_IDS.putIfAbsent(biome, id);
        }
        return id;
    }

    /** {@link NovigenTerrain#computeHeight} with the inputs the generator gives it (the biome layer's flatness and climate). */
    public static int rawHeight(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        return biomes.heightAt(wx, wz, seaLevel); // the same call as before, memoised per thread
    }

    // ------------------------------------------------------------------ terrain (fillFromNoise)

    /**
     * Places bedrock, stone/deepslate up to {@code surfaceY} and water from there up to the sea level.
     *
     * @param surfaceY the column's solid height after {@link NovigenTerrain#computeHeight} and the world-height clamp (and, in real chunks, structure foundations)
     */
    public static void fillTerrain(Column col, int wx, int wz, int surfaceY, int minY, int seaLevel) {
        // Bedrock floor
        for (int y = minY; y < minY + 5; y++) {
            boolean placeBedrock = y == minY || ((wx * 31 + wz * 17 + y * 13) & 3) == 0;
            col.set(y, placeBedrock ? BEDROCK : DEEPSLATE);
        }
        // Solid terrain
        for (int y = minY + 5; y <= surfaceY; y++) {
            col.set(y, y < 0 ? DEEPSLATE : STONE);
        }
        // Water fill up to seaLevel
        for (int y = surfaceY + 1; y <= seaLevel; y++) {
            col.set(y, WATER);
        }
    }

    /** The height {@code fillFromNoise} clamps a computed surface to, so it never touches the bedrock layer or the build limit. */
    public static int clampSurface(int surfaceY, int minY, int maxY) {
        return Math.max(minY + 5, Math.min(maxY - 4, surfaceY));
    }

    // ------------------------------------------------------------------ carvers

    private static final BlockState CAVE_AIR = Blocks.CAVE_AIR.defaultBlockState();
    private static final BlockState LAVA = Blocks.LAVA.defaultBlockState();

    /**
     * Caves and Cliffs style caves in one column (cheese, spaghetti, noodle, entrances; rules in {@link NovigenCaveField}). Real chunks call this
     * with {@code yFrom = minY}; SeedGen calls it with only the entrance zone under the surface, where the result is identical.
     *
     * @param groundY the column's solid ground height ({@link #clampSurface} of {@link #rawHeight}), the same value on both sides
     * @return how many blocks were carved
     */
    public static int carveCaves(Column col, NovigenCaveField field, int wx, int wz, int groundY, int minY, int seaLevel, long seed, int yFrom) {
        return carveCaves(col, field, wx, wz, groundY, groundY, minY, seaLevel, seed, yFrom);
    }

    /** As above; {@code roofY} is the surface height the cave depth is measured from (the column's own ground height). */
    public static int carveCaves(Column col, NovigenCaveField field, int wx, int wz, int groundY, int roofY, int minY, int seaLevel, long seed, int yFrom) {
        if (groundY < seaLevel + 3) return 0; // oceans, beaches and river beds: no caves, so no water can drain into them
        boolean lowland = groundY < seaLevel + 8;
        int carved = 0;
        for (int y = Math.max(yFrom, minY + NovigenCaveField.FLOOR_MARGIN); y <= groundY; y++) {
            if (lowland && y > groundY - 24) break; // next to the sea only deep caves, never near the water table
            if (!field.isCave(wx, y, wz, roofY, minY)) continue;
            if (NovigenConfig.generateCaveFluids && field.isFluidDam(wx, y, wz, seed)) continue; // rock wall where a fluid area ends in open cave
            BlockState cur = col.get(y);
            if (cur.isAir() || cur.is(Blocks.WATER) || cur.is(Blocks.BEDROCK)) continue;
            int fluid = field.fluidAt(wx, y, wz, seed);
            if (fluid != NovigenCaveField.AIR && !NovigenConfig.generateCaveFluids) fluid = NovigenCaveField.AIR; // cave water and lava are off for now
            if (fluid == NovigenCaveField.WATER && y > groundY - 14) fluid = NovigenCaveField.AIR; // no ponds spilling out of entrances
            col.set(y, fluid == NovigenCaveField.WATER ? WATER : fluid == NovigenCaveField.LAVA ? LAVA : CAVE_AIR);
            carved++;
            // a cave mouth opened under a Rocky Ridges slab lip: the slab would float, so it goes too
            if (y == groundY && NovigenRockyRidges.isLipSlab(col.get(y + 1))) col.set(y + 1, AIR);
        }
        return carved;
    }

    /** How far the widest cave of a mountain river reaches from the bank of its channel, in blocks. */
    static final float MOUNTAIN_RIVER_REACH = 34.0f;

    /**
     * Rivers that run into a mountain go on through it in a cave of their own, the whole way to the other side: the bed of the river is the same as outside, rock
     * ledges rise from the water to the walls, the roof is an arch and widens into halls with natural pillars under thick rock. Only ever takes rock away (and closes
     * hollows right under the bed). Where the roof would be too thin the river lies open in a gorge.
     */
    public static void carveMountainRiver(Column col, NoiseGenerator noise, ContinentalNoise continents, int wx, int wz, int surfaceY, int seaLevel) {
        if (surfaceY < seaLevel) return;
        NovigenRivers.Sample river = NovigenRivers.at(noise, continents, wx, wz);
        if (river.tunnel() <= 0.03f || river.bank() >= MOUNTAIN_RIVER_REACH) return;
        float half = river.half();
        float chamber = NovigenTerrain.caveChamber(noise, wx, wz);
        float hall = NovigenTerrain.smooth(4.0f, 18.0f, surfaceY - (seaLevel + 16));
        // the cave opens out of the channel's own width at the mouth
        float ledge = NovigenTerrain.smooth(0.03f, 0.6f, river.tunnel()) * (Math.max(2.5f, half * 0.35f) + hall * (4.0f + chamber * 17.0f));
        float wide = half + ledge;
        float d = Math.max(0.0f, half + river.bank()) / wide;
        if (d >= 1.0f) return;

        float s = (float) Math.sqrt(1.0f - d * d);
        float vaultH = 11.0f + Math.min(7.0f, half * 0.6f) + hall * (3.0f + chamber * 9.0f);
        float ceilRough = noise.noise2(wx / 22.0f + 131.0f, wz / 22.0f - 73.0f) * 2.4f
                + noise.noise2(wx / 8.5f - 17.0f, wz / 8.5f + 41.0f) * 1.1f;
        int archTop = seaLevel + Math.max(1, Math.round((float) Math.pow(s, 0.85) * vaultH + ceilRough * s));
        boolean channel = river.bank() < 0.0f;
        // the highest rock that stays: the river bed, or the ledge beside it
        int ground;
        if (channel) {
            ground = Math.round(seaLevel - NovigenTerrain.bedDepth(NovigenTerrain.riverMaxDepth(noise, wx, wz), river.bank(), half, river.bend()));
        } else {
            float rise = 0.2f + river.bank() * 0.30f + noise.noise2(wx / 11.0f - 41.0f, wz / 11.0f + 87.0f) * 1.3f * NovigenTerrain.smooth(1.0f, 5.0f, river.bank());
            ground = seaLevel + Math.max(0, Math.round(rise));
        }
        ground = Math.min(ground, surfaceY);

        final int minRoof = 5;
        boolean hasRoof = surfaceY >= archTop + minRoof;
        if (!hasRoof && d >= 0.65f && river.bank() >= 1.0f) {
            // the shoulders beside the mouth stay, so the mountainside arches over it
            return;
        }
        if (hasRoof && ground >= archTop) return;

        // the bed is real rock: a cave that comes up right under it is closed
        for (int y = ground; y > ground - 3; y--) {
            if (col.get(y).isAir()) col.set(y, y < 0 ? DEEPSLATE : STONE);
        }
        int top = hasRoof ? archTop : surfaceY;
        for (int y = ground + 1; y <= top; y++) {
            if (hasRoof && isTunnelPillar(noise, continents, wx, y, wz, ground, archTop, seaLevel)) continue;
            col.set(y, y <= seaLevel ? WATER : AIR);
        }
        // an open river mouth cut through a Rocky Ridges ramp: the slab lip on the old ground would float, so it goes too
        if (!hasRoof && NovigenRockyRidges.isLipSlab(col.get(surfaceY + 1))) col.set(surfaceY + 1, AIR);
    }

    /** Rock that was left standing between floor and roof of a mountain river's halls, on the ledges only: the river itself is always clear. */
    private static boolean isTunnelPillar(
            NoiseGenerator noise, ContinentalNoise continents, int wx, int y, int wz, int bottom, int archTop, int seaLevel) {
        if (archTop - seaLevel < 7) return false;
        final int cell = 18;
        int gx = Math.floorDiv(wx, cell);
        int gz = Math.floorDiv(wz, cell);
        float topT = NovigenTerrain.smooth(archTop - 6.0f, archTop, y);
        float botT = 1.0f - NovigenTerrain.smooth(bottom, seaLevel + 2.0f, y);
        float flare = 1.0f + 0.80f * topT * topT + 0.45f * botT;
        float rough = 1.0f + 0.24f * noise.noise2(wx * 0.37f + y * 0.19f, wz * 0.37f - y * 0.19f);

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = (gx + dx) * cell + cell / 2;
                int cz = (gz + dz) * cell + cell / 2;
                float chance = noise.noise2(cx * 0.137f + 503.0f, cz * 0.137f - 311.0f);
                if (chance <= -0.05f) continue;

                float px = cx + noise.noise2(cx * 0.21f - 17.0f, cz * 0.21f + 43.0f) * 4.5f;
                float pz = cz + noise.noise2(cx * 0.21f + 91.0f, cz * 0.21f - 67.0f) * 4.5f;
                // Cheap horizontal pre-filter before river distance check
                float ddx = wx - px;
                float ddz = wz - pz;
                if (ddx * ddx + ddz * ddz > 49.0f) continue;

                if (NovigenRivers.at(noise, continents, Math.round(px), Math.round(pz)).bank() < 3.5f) continue;
                float baseR = 1.35f + Math.max(0.0f, chance) * 1.15f;
                float swayAmp = 1.1f * (1.0f - 0.5f * topT);
                float sx = px + noise.noise2(y * 0.13f + px * 0.05f, pz * 0.05f) * swayAmp;
                float sz = pz + noise.noise2(px * 0.05f, y * 0.13f + pz * 0.05f + 41.0f) * swayAmp;
                double distSq = (double) (wx - sx) * (wx - sx) + (double) (wz - sz) * (wz - sz);
                double rad = baseR * flare * rough;
                if (distSq <= rad * rad) return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ surface (buildSurface)

    /** Always false: Novigen no longer has volcanoes (kept so callers and the parity test keep compiling). */
    public static boolean isNearVolcano(ContinentalNoise continents, int wx, int wz) {
        return false; // volcanoes were removed from the pack: no cone, no basalt cap, no volcano surface
    }

    /**
     * The column's world-surface height exactly as {@code ChunkAccess.getHeight(WORLD_SURFACE_WG, ..)} reports it while {@code buildSurface} runs: the y of the
     * highest block, which is the water level over an ocean and the ground elsewhere ({@code fillFromNoise} fills the sea up to {@code seaLevel}).
     */
    public static int topY(int surfaceY, int seaLevel) {
        return Math.max(surfaceY, seaLevel);
    }

    /**
     * What {@code buildSurface} reads off the heightmaps: the biggest height step to the four neighbours, where {@code selfH} is {@code topY - 1}, a
     * neighbour inside the chunk is its {@link #topY} minus one and a neighbour over the chunk edge is the raw {@link NovigenTerrain#computeHeight}
     * (a chunk cannot see the next one's heightmap).
     */
    public static int maxDiff(int selfH, int hL, int hR, int hD, int hU) {
        return Math.max(
                Math.max(Math.abs(selfH - hL), Math.abs(selfH - hR)),
                Math.max(Math.abs(selfH - hD), Math.abs(selfH - hU)));
    }

    /**
     * Replaces the top blocks of one column with the surface the biome and the slope ask for (grass on plains, sand in deserts, scree and snow on
     * peaks, banded terracotta in canyons, and so on).
     *
     * @param biome   the biome at the column ({@code biomes.getBiomeAtBlock(wx, wz)}; passed in so a caller that has it already does not pay for it twice)
     * @param topY    {@link #topY}
     * @param maxDiff {@link #maxDiff}
     */
    public static void paintSurface(Column col, NovigenBiomeSource biomes, Holder<Biome> biome, int wx, int wz, int topY, int maxDiff, int seaLevel, int minY) {
        if (topY <= minY) return;
        NoiseGenerator noise = biomes.getTerrainNoise();
        Holder<Biome> columnBiome = biome;
        biome = blendedSurfaceBiome(biomes, noise, biome, wx, wz);
        String biomeId = biomeId(biome);

        float detailNoise = noise.noise2(wx * 0.16f, wz * 0.16f);
        boolean isVolcano = isNearVolcano(biomes.getContinents(), wx, wz) || biomeId.equals("biomesoplenty:volcano");

        NovigenArctic.Site arcticSite = biomes.arcticAt(wx, wz);
        // no canyon under the open sea: its paint does nothing to ground under water and left the sea floor bare rock
        boolean openSea = topY <= seaLevel && col.get(topY).is(Blocks.WATER) && (biomeId(columnBiome).contains("ocean") || biomeId(columnBiome).contains("beach"));
        float canyonVal = arcticSite != null || openSea || biomes.acidicAt(wx, wz) != null || biomes.islandAt(wx, wz) != null ? 0.0f : NovigenTerrain.canyonMask(noise, wx, wz, biomes.climateAt(wx, wz)[0]);
        if (!isVolcano && topY >= seaLevel - 1
                && ((canyonVal + detailNoise * 0.16f > 0.48f) || (isBadlandsBiome(biome) && canyonVal > 0.28f))) {
            if (isBadlandsBiome(biome) && canyonVal < NovigenBadlandsLeadIn.CORE_START) {
                NovigenBadlandsLeadIn.paint(col, noise, wx, wz, topY, maxDiff, seaLevel, minY, canyonVal, detailNoise);
            } else {
                paintCanyon(col, noise, wx, wz, topY, maxDiff, seaLevel, minY, canyonVal);
            }
            return;
        }

        // The Acidic Plain, its red rivers and the floor of the shallows round it
        NovigenAcidicPlain.Site island = biomes.acidicAt(wx, wz);
        if (island != null && NovigenAcidicGround.paint(col, biomes, noise, biomes.acidicGround(island, wx, wz), wx, wz, topY, seaLevel, minY)) return;

        // Hot springs: the bands, the bed and the water, whatever biome the edge of a spring runs into, on the islands of the sea too
        if (topY > seaLevel && biomes.springsReach(wx, wz, 1, 1, seaLevel) && biomes.hotSprings().paint(col, wx, wz, topY, seaLevel, minY)) return;

        // The islands of the open sea: their rock, beaches and shoals. The rest of them follows the biome
        NovigenIslands.Site isle = biomes.islandAt(wx, wz);
        if (isle != null && NovigenIslandGround.paint(col, biomes, noise, isle, biomes.islandGround(isle, wx, wz), wx, wz, topY, seaLevel, minY)) return;

        // Ground under open water (lakes, ponds, the sea): the sea floor, never the grass/rock rules, which read the slope and
        // saw a false cliff at every chunk edge (the neighbour over the edge is its raw height, the ones inside are the water line)
        if (!isVolcano && topY <= seaLevel && col.get(topY).is(Blocks.WATER)) {
            NovigenSeabed.paint(col, noise, biomes, wx, wz, topY, seaLevel, minY);
            // polar seas: pack ice of many sizes (plates, floes, chunks) that thins out into the cold ocean, and the icebergs of Arctic Serene
            if (NovigenIce.carries(columnBiome)) {
                NovigenIce.apply(col, biomes, true, wx, wz, topY, seaLevel, minY);
            }
            return;
        }

        // The Arctic: glaciers, dark walls and tundra, by the ice thickness of its map
        if (arcticSite != null && topY >= seaLevel) {
            NovigenArctic.Ground arctic = biomes.arcticGround(arcticSite, wx, wz);
            if (arctic.land()) {
                NovigenArcticGround.paint(col, biomes, noise, arctic, wx, wz, topY, maxDiff, seaLevel, minY);
                return;
            }
        }

        // the forest ground between the hot springs
        if (biomeId.equals(NovigenHotSprings.ID) && topY >= seaLevel && NovigenHotSprings.paintForest(col, noise, wx, wz, topY, maxDiff, minY)) return;

        // Rocky Ridges: the bare granite skerry coast has rules of its own (bands at the water, soil only in hollows, slab lips on the ramps)
        if (!isVolcano && biomeId.equals(NovigenRockyRidges.ID) && topY >= seaLevel) {
            NovigenRockyRidges.paint(col, biomes, noise, wx, wz, topY, seaLevel, minY);
            return;
        }

        // Basalt Coast: hexagonal basalt columns over a black shingle beach
        if (!isVolcano && biomeId.equals(NovigenBasaltCoast.ID) && topY >= seaLevel) {
            NovigenBasaltCoast.paint(col, biomes, noise, wx, wz, topY, seaLevel, minY);
            return;
        }

        // Sand Swept Savanna: sand drifts, dry soil pockets and banded strata on every slope
        if (!isVolcano && biomeId.equals(NovigenSandSwept.ID) && topY >= seaLevel) {
            NovigenSandSwept.paint(col, biomes, noise, wx, wz, topY, seaLevel, minY);
            return;
        }

        BlockState topBlock = GRASS;
        BlockState fillerBlock = DIRT;
        boolean islandPlant = false; // grass cover (short grass and a few flowers) on an island's grass
        boolean rock = false; // paint a textured rock face (strata) instead of a plain surface layer
        boolean emeraldSnow = false;
        int snowDrop = 0; // how far the snow line of this biome lies under the ordinary one (dusting on rock faces)

        if (biome.is(BiomeTags.IS_OCEAN) && !isVolcano) {
            // shoals and mini islands in the shallows (land poking out of an ocean biome). Under water: sand with gravel patches. Above water an island
            // has a beach ring (the low rim) and a middle of grass with dirt patches; on stony islands the middle is stone all the way, with a few
            // sand spots on the beachfront.
            int above = topY - seaLevel;
            // the shore follows the water's temperature: warm seas have sand, cold and frozen seas shingle (gravel with pebbles)
            boolean coldSea = coldWater(biome);
            if (above <= 0) {
                boolean gravelBed = detailNoise < (coldSea ? 0.2f : -0.35f);
                topBlock = gravelBed ? GRAVEL : SAND;
                fillerBlock = gravelBed ? GRAVEL : SANDSTONE;
            } else {
                boolean stonyIsle = noise.noise2(wx / 110.0f + 19.0f, wz / 110.0f - 47.0f) > 0.3f;
                float spots = noise.noise2(wx / 6.0f + 3.0f, wz / 6.0f - 8.0f);
                if (stonyIsle) {
                    boolean sandSpot = above <= 1 && spots > 0.25f;
                    topBlock = sandSpot ? SAND : STONE;
                    fillerBlock = sandSpot ? SANDSTONE : STONE;
                } else if (above <= 1 && spots < 0.3f) {
                    // the beach ring: only the lowest rim is sand (a few grass tufts reach down to it); on a cold sea it is shingle
                    if (coldSea) {
                        topBlock = detailNoise > 0.45f ? ANDESITE : (detailNoise < -0.5f ? COBBLE : GRAVEL);
                        fillerBlock = GRAVEL;
                    } else {
                        topBlock = SAND;
                        fillerBlock = SANDSTONE;
                    }
                } else {
                    boolean dirtPatch = spots < -0.5f;
                    topBlock = dirtPatch ? (detailNoise > 0.0f ? COARSE_DIRT : DIRT) : GRASS;
                    fillerBlock = DIRT;
                    islandPlant = true;
                }
            }
        } else if (isVolcano && topY > seaLevel + 18) {
            topBlock = maxDiff >= 2 ? (detailNoise > 0.3f ? Blocks.BLACKSTONE.defaultBlockState() : BASALT) : GRAVEL;
            fillerBlock = BASALT;
        } else if (biomeId.equals("biomesoplenty:volcanic_plains")) {
            topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
            fillerBlock = BASALT;
        } else if (biomeId.startsWith("terralith:")) {
            String p = biomeId.substring("terralith:".length());
            if (p.equals("gravel_desert") || p.equals("gravel_beach")) {
                topBlock = GRAVEL;
                fillerBlock = GRAVEL;
            } else if (p.contains("desert") || p.contains("sands") || p.contains("oasis")
                    || p.equals("sandstone_valley")) {
                topBlock = SAND;
                fillerBlock = SANDSTONE;
            } else if (p.contains("mesa") || p.contains("bryce") || p.contains("badlands")) {
                topBlock = p.startsWith("white") ? SAND : RED_SAND;
                fillerBlock = TERRACOTTA;
            } else if (p.equals("yellowstone") || p.contains("volcanic") || p.equals("basalt_cliffs")) {
                topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                fillerBlock = BASALT;
            } else if (p.contains("glacial") || p.contains("frozen") || p.startsWith("snowy_") || p.startsWith("wintry_")
                    || p.startsWith("siberian_") || p.equals("alpine_grove") || p.equals("ice_marsh")) {
                topBlock = topY >= seaLevel ? SNOW_BLOCK : GRAVEL;
                fillerBlock = DIRT;
            } else if (p.contains("cliffs") || p.contains("spires") || p.contains("peaks")) {
                topBlock = maxDiff >= 2 ? STONE : GRAVEL;
                fillerBlock = STONE;
            } else if (p.contains("ashen") || p.equals("fractured_savanna")) {
                topBlock = COARSE_DIRT;
                fillerBlock = DIRT;
            }
        } else if (biome.is(Biomes.BEACH) || biome.is(Biomes.STONY_SHORE) || biomeId.equals("biomesoplenty:dune_beach")
                || biomeId.equals("biomesoplenty:gravel_beach")) {
            // Beach: sand and gravel mixed by noise (blobs and streaks, no seam where the biomes meet), pebbles and driftwood-coloured
            // patches, and the grass working its way down in tufts as the ground rises above the water
            float m = noise.noise2(wx / 38.0f + 17.0f, wz / 38.0f - 5.0f) + noise.noise2(wx / 9.0f, wz / 9.0f) * 0.35f;
            boolean stonyBeach = biome.is(Biomes.STONY_SHORE) || biomeId.equals("biomesoplenty:gravel_beach");
            boolean cliff = maxDiff >= 3 && topY > seaLevel + 3;
            float above = (topY - seaLevel) + noise.noise2(wx / 7.0f + 4.0f, wz / 7.0f - 8.0f) * 2.2f;
            if (cliff) {
                topBlock = STONE;
                fillerBlock = STONE;
                rock = true;
            } else if (stonyBeach && NovigenTerrain.stonyShore(noise, wx, wz) && NovigenTerrain.basaltShore(noise, wx, wz) && above < 6.5f) {
                // basalt formations: dark flat shelves of basalt with blackstone patches
                topBlock = detailNoise > 0.35f ? Blocks.BLACKSTONE.defaultBlockState() : (detailNoise < -0.5f ? SMOOTH_BASALT : BASALT);
                fillerBlock = BASALT;
            } else if (stonyBeach && NovigenTerrain.cliffStrength(noise, wx, wz) > 0.45f && !NovigenTerrain.stonyShore(noise, wx, wz)) {
                // sea cliff coast: bare rock at the water and on the faces, grass on the tableland top and on the tall stacks
                boolean cap = above > 5.0f && maxDiff < 3;
                topBlock = cap ? GRASS : (detailNoise > 0.45f ? ANDESITE : (detailNoise < -0.5f ? COBBLE : STONE));
                fillerBlock = cap ? DIRT : STONE;
                rock = !cap;
            } else if (above > (stonyBeach ? 6.0f : 3.4f) && topY > seaLevel) {
                topBlock = GRASS;
                fillerBlock = DIRT;
            } else if (m < (stonyBeach ? 0.45f : beachGravelShare(biomes, wx, wz))) {
                topBlock = detailNoise > 0.4f ? ANDESITE : (detailNoise < -0.45f ? COBBLE : GRAVEL);
                fillerBlock = GRAVEL;
            } else {
                topBlock = SAND;
                fillerBlock = SANDSTONE;
            }
        } else if (biome.is(Biomes.DESERT) || biomeId.equals("biomesoplenty:lush_desert")) {
            topBlock = SAND;
            fillerBlock = SANDSTONE;
        } else if (biome.is(Biomes.SNOWY_BEACH)) {
            // Snowy beach: snow (with the smooth snow layers) everywhere above the water; sand only on the bed under it
            topBlock = topY >= seaLevel ? SNOW_BLOCK : SAND;
            fillerBlock = SAND;
        } else if (biomeId.equals("biomesoplenty:cold_desert")) {
            topBlock = topY > seaLevel + 4 && maxDiff < 2 ? SNOW_BLOCK : SAND;
            fillerBlock = SAND;
        } else if (biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS)) {
            topBlock = RED_SAND;
            fillerBlock = TERRACOTTA;
        } else if (biome.is(Biomes.STONY_PEAKS)
                || biomeId.equals("biomesoplenty:crag")) {
            topBlock = maxDiff >= 2 || topY > seaLevel + 12 ? STONE : GRAVEL;
            fillerBlock = STONE;
            rock = maxDiff >= 2 || topY > seaLevel + 12;
        } else if (biomeId.equals("biomesoplenty:wasteland") || biomeId.equals("biomesoplenty:wasteland_steppe")) {
            topBlock = maxDiff >= 2 ? GRAVEL : COARSE_DIRT;
            fillerBlock = DIRT;
        } else if (biome.is(Biomes.JAGGED_PEAKS)) {
            float cirqueSnow = NovigenMountains.cirqueOrGullyFactor(noise, wx, wz);
            if ((topY > 125 + detailNoise * 8.0f && snowHolds(biomes, wx, wz, seaLevel, maxDiff)) || (cirqueSnow > 0.45f && topY > 88 && snowHolds(biomes, wx, wz, seaLevel, maxDiff))) {
                topBlock = SNOW_BLOCK;
                fillerBlock = STONE;
            } else {
                topBlock = maxDiff >= 3 ? DEEPSLATE
                        : (detailNoise > 0.1f ? Blocks.ANDESITE.defaultBlockState() : STONE);
                fillerBlock = STONE;
                rock = true;
            }
        } else if (biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.SNOWY_TAIGA) || biome.is(Biomes.ICE_SPIKES)
                || biomeId.startsWith("biomesoplenty:snowy_") || biomeId.equals("biomesoplenty:snowblossom_grove")
                || biomeId.equals("biomesoplenty:auroral_garden")
                || biomeId.equals("biomesoplenty:wintry_origin_valley")) {
            topBlock = topY >= seaLevel ? SNOW_BLOCK : GRAVEL;
            fillerBlock = DIRT;
        } else if ((biomeId.equals(EMERALD) || biomeId.equals(RUBY)) && topY >= seaLevel - 1) {
            // Emerald Mountains: grey rock on everything steep, snow on the upper slopes and on gentle ledges (a lower snow line than other
            // ranges), a belt of scree and snow patches under it, and grass only on the gentle ground at the foot
            emeraldSnow = true;
            snowDrop = emeraldSnowDrop(biomes, wx, wz, seaLevel);
            float gradient = broadGradient(biomes, wx, wz, seaLevel);
            float wander = noise.noise2(wx / 23.0f + 131.0f, wz / 23.0f - 59.0f) * 7.0f + detailNoise * 3.0f;
            float above = topY - (emeraldSnowLine(biomes, wx, wz, seaLevel) + wander);
            // higher up the snow also holds on steeper ground
            float holds = 0.98f + 0.35f * Math.max(0.0f, Math.min(1.0f, above / 60.0f))
                    + noise.noise2(wx / 11.0f - 7.0f, wz / 11.0f + 43.0f) * 0.2f;
            // Level ground (a foothill shelf or plateau) that merely lies over the line would turn into one white sheet with the contour as its
            // edge. There the snow comes in patches, thin at the line and closing up only well above it; slopes keep their solid cover.
            float flat = 1.0f - smoothstep(0.30f, 0.65f, gradient);
            float cover = 1.0f - flat * (1.0f - Math.max(0.0f, Math.min(1.0f, above / 45.0f)));
            float drift = noise.noise2(wx * 0.045f + 17.0f, wz * 0.045f - 83.0f) * 0.6f + noise.noise2(wx * 0.14f - 29.0f, wz * 0.14f + 61.0f) * 0.4f;
            boolean flatBare = above > 0.0f && gradient <= holds && maxDiff <= 3
                    && drift * 0.5f + 0.5f >= cover;
            if (above > 0.0f && gradient <= holds && maxDiff <= 3 && !flatBare) {
                topBlock = SNOW_BLOCK;
                fillerBlock = STONE;
            } else if (flatBare) {
                topBlock = rockSurface(noise, wx, wz, topY, seaLevel);
                fillerBlock = STONE;
            } else if (above > 0.0f || gradient > 0.95f || maxDiff >= 3) {
                rock = true;
            } else if (above > -10.0f && maxDiff <= 1 && beltSnow(noise, wx, wz, above)) {
                topBlock = SNOW_BLOCK;
                fillerBlock = STONE;
            } else if (above > -10.0f || gradient > 0.75f) {
                topBlock = rockSurface(noise, wx, wz, topY, seaLevel);
                fillerBlock = STONE;
            }
        } else if (topY < seaLevel - 1) {
            topBlock = detailNoise > 0.15f ? GRAVEL : SAND;
            fillerBlock = DIRT;
        } else if (topY > seaLevel + 40 && snowEdgeCovered(biomes, noise, wx, wz, topY, seaLevel, detailNoise, maxDiff)) {
            topBlock = SNOW_BLOCK;
            fillerBlock = STONE;
        } else if (maxDiff >= 3 || (topY > 92 + detailNoise * 7.0f && maxDiff >= 2) || topY > 136 + detailNoise * 10.0f) {
            // Exposed rocky mountain faces: tilted strata of tuff, andesite, calcite, cobble, granite and (in warm,
            // dry ranges) banded terracotta, painted down the face and not only on the top layer
            rock = true;
            if (maxDiff == 2 && topY < 130 && detailNoise < -0.15f) {
                rock = false;
                topBlock = GRAVEL;
                fillerBlock = STONE;
            }
        } else if (topY > seaLevel + 22 && maxDiff >= 2 && rockPatch(noise, wx, wz) > 0.12f
                && broadGradient(biomes, wx, wz, seaLevel) > 0.85f) {
            // Moderate slopes: grass breaks up into scree, bare patches and outcrops
            topBlock = rockSurface(noise, wx, wz, topY, seaLevel);
            fillerBlock = DIRT;
        } else if (topY > seaLevel + 55 && alpineMix(noise, wx, wz, topY, seaLevel) > 0.5f) {
            // Above the grass line: coarse dirt, gravel and bare rock mix in before the stone proper
            topBlock = rockSurface(noise, wx, wz, topY, seaLevel);
            fillerBlock = STONE;
        } else if (!biomeId.startsWith("minecraft:") && !biomeId.startsWith("terralith:") && !biomeId.startsWith("biomesoplenty:")) {
            String path = biomeId.contains(":") ? biomeId.substring(biomeId.indexOf(':') + 1) : biomeId;
            float baseTemp = biome.value().getBaseTemperature();
            if (biome.is(BiomeTags.IS_BADLANDS) || path.contains("badlands") || path.contains("mesa") || path.contains("canyon")) {
                topBlock = RED_SAND;
                fillerBlock = TERRACOTTA;
            } else if (biome.is(BiomeTags.IS_BEACH) || path.contains("desert") || path.contains("dunes")
                    || path.contains("sands") || path.contains("oasis")
                    || (baseTemp >= 1.5f && !biome.is(BiomeTags.IS_SAVANNA) && !biome.is(BiomeTags.IS_JUNGLE))) {
                topBlock = SAND;
                fillerBlock = SANDSTONE;
            } else if (path.contains("volcan") || path.contains("basalt") || path.contains("caldera")) {
                topBlock = maxDiff >= 2 ? BASALT : GRAVEL;
                fillerBlock = BASALT;
            } else if (path.contains("ashen") || path.contains("wasteland")) {
                topBlock = maxDiff >= 2 ? GRAVEL : COARSE_DIRT;
                fillerBlock = DIRT;
            } else if (baseTemp < 0.15f || path.contains("snow") || path.contains("frozen") || path.contains("glacial")
                    || path.contains("ice") || path.contains("tundra") || path.contains("wintry")) {
                topBlock = topY >= seaLevel ? SNOW_BLOCK : GRAVEL;
                fillerBlock = DIRT;
            } else if ((biome.is(BiomeTags.IS_MOUNTAIN) || path.contains("crag") || path.contains("cliffs")
                    || path.contains("peaks") || path.contains("spires")) && maxDiff >= 2) {
                topBlock = STONE;
                fillerBlock = STONE;
            }
        }

        // Mangrove swamp: mud banks (a little grass on the higher spots), mud under the water
        if (biomeId.contains("mangrove") && !rock && maxDiff < 3) {
            boolean grassy = topY > seaLevel + 1 && detailNoise > 0.25f;
            topBlock = grassy ? GRASS : MUD;
            fillerBlock = grassy ? DIRT : MUD;
        }

        // Emerald Mountains: lush grass with moss patches on the gentler green slopes (rock faces, scree and snow above are painted by the rules above)
        if (biomeId.equals(EMERALD) && topBlock == GRASS && maxDiff < 3) {
            float mossy = noise.noise2(wx / 13.0f + 5.0f, wz / 13.0f - 29.0f) + detailNoise * 0.4f;
            if (mossy > 0.35f) {
                topBlock = MOSS_BLOCK;
            } else if (mossy < -0.55f) {
                topBlock = COARSE_DIRT;
            }
        }

        if (islandPlant && col.get(topY + 1).isAir()) {
            float plant = noise.noise2(wx * 0.9f + 41.0f, wz * 0.9f - 17.0f) * 0.5f + 0.5f; // hashed per column, so real chunks and SeedGen agree
            if (plant > 0.97f) col.set(topY + 1, plant > 0.985f ? Blocks.DANDELION.defaultBlockState() : Blocks.AZURE_BLUET.defaultBlockState());
            else if (plant > 0.62f) col.set(topY + 1, Blocks.GRASS.defaultBlockState());
        }

        if (rock) {
            paintRockFace(col, biomes, noise, wx, wz, topY, maxDiff, minY, seaLevel, emeraldSnow, biomeId.equals(RUBY));
            dustRockSnow(col, biomes, noise, wx, wz, topY, maxDiff, seaLevel, detailNoise, snowDrop);
            NovigenRockyRidges.mountainSlabLip(col, biomes, wx, wz, topY, seaLevel);
            return;
        }

        // the sandstone under the dunes is smooth sandstone (the top few blocks of the ground in the desert dune biomes)
        if (fillerBlock == SANDSTONE && biomes.dunes(wx, wz) >= 0.5f) {
            fillerBlock = SMOOTH_SANDSTONE;
        }

        // Replace top 4 blocks with surface/filler
        int depth = 0;
        for (int y = topY; y >= Math.max(minY + 1, topY - 4); y--) {
            BlockState cur = col.get(y);
            if (cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE)) {
                col.set(y, depth == 0 ? topBlock : fillerBlock);
                depth++;
            }
        }

        if (topBlock == SNOW_BLOCK && topY >= seaLevel && (depth > 0 || col.get(topY).is(Blocks.SNOW_BLOCK))) {
            // every snow surface (plains, taigas, mountain snow, the Emerald Mountains) is smoothed the same way: layers fill the steps into ramps
            fractionalLayers(col, biomes, noise, wx, wz, topY, seaLevel, null, false);
            // A beach is flat and the layers above follow only the ground's own swell, so a snowy beach could stay bare block snow where the
            // fraction is small: it gets a continuous drift instead.
            if (biome.is(Biomes.SNOWY_BEACH) && topY >= seaLevel && col.get(topY + 1).isAir()) {
                float drift = noise.noise2(wx * 0.06f + 23.0f, wz * 0.06f - 11.0f) * 0.7f + noise.noise2(wx * 0.21f - 9.0f, wz * 0.21f + 4.0f) * 0.3f;
                col.set(topY + 1, snowLayer(drift > 0.25f ? 3 : (drift < -0.3f ? 1 : 2)));
            }
        }
        // Sand areas get layers of sand by the same rule as the snow: dunes and slopes soften from block steps into smooth ramps
        if ((topBlock == SAND || topBlock == RED_SAND) && topY > seaLevel && depth > 0) {
            // in the desert (dune) biomes the top is dune sand, the rippled sand of the dunes, with its own layer block
            boolean dune = topBlock == SAND && novigen.NovigenBlocks.duneSand() != null && biomes.dunes(wx, wz) >= 0.5f && col.get(topY).is(Blocks.SAND);
            if (dune) col.set(topY, novigen.NovigenBlocks.duneSand());
            smoothSand(col, biomes, noise, wx, wz, topY, seaLevel, topBlock == RED_SAND, dune);
        }
    }

    /** How far (blocks) the surface material of one biome reaches into its neighbour: borders dither over about twice this. */
    private static final float SURFACE_BLEND = 12.0f;

    /**
     * The biome whose surface rules paint this column. Each column reads the biome at a point nudged by fine noise (up to about
     * {@link #SURFACE_BLEND} blocks), so where two biomes meet their ground (grass, stone, sand, snow...) mixes in tufts and patches over
     * roughly 20 blocks instead of ending on a straight line. Only the ground material is blended; the real biome (and so its colours,
     * mobs and plants) is unchanged. Pure function of position and the biome source, so SeedGen paints the same.
     */
    static Holder<Biome> blendedSurfaceBiome(NovigenBiomeSource biomes, NoiseGenerator noise, Holder<Biome> biome, int wx, int wz) {
        float jx = noise.noise2(wx * 0.11f + 71.0f, wz * 0.11f - 13.0f) * 0.75f * SURFACE_BLEND
                + noise.noise2(wx * 0.31f - 5.0f, wz * 0.31f + 29.0f) * 0.35f * SURFACE_BLEND;
        float jz = noise.noise2(wx * 0.11f - 47.0f, wz * 0.11f + 83.0f) * 0.75f * SURFACE_BLEND
                + noise.noise2(wx * 0.31f + 17.0f, wz * 0.31f - 61.0f) * 0.35f * SURFACE_BLEND;
        return biomes.getBiomeAtBlock(wx + Math.round(jx), wz + Math.round(jz));
    }

    /**
     * Height of the permanent snow line at a column: about 84 blocks above sea level in a temperate range, 20 to 40
     * blocks lower where the climate is cold and higher where it is warm, with a little noise so the line wanders.
     */
    /** The tree line at a column: trees thin out below it and stop 10 blocks under the (noise-free) snow line, so none grow on snow or bare summit rock. */
    public static int treeLine(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        int line = snowLine(biomes, wx, wz, seaLevel, 0.0f);
        String here = biomeId(biomes.getBiomeAtBlock(wx, wz));
        if (here.equals(EMERALD) || here.equals(RUBY)) {
            return emeraldSnowLine(biomes, wx, wz, seaLevel) - 4; // the forest reaches up to the snow and thins out into it
        }
        return line - 10;
    }

    private static final String EMERALD = "novigen:emerald_mountains";
    private static final String RUBY = "novigen:ruby_ranges";
    /** The Emerald Mountains' snow starts about 155 blocks up (92 over sea level), a little lower in the cold and higher in the warm, so they read as real high mountains. */
    static int emeraldSnowLine(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        double temp = biomes.climateAt(wx, wz)[0];
        float t = (float) Math.max(-0.6, Math.min(0.2, temp));
        // the Ruby Ranges are lower, so their snow starts a little lower and the snow bowls between the spires stay white
        int line = seaLevel + 92 + Math.round(t * 10.0f);
        return biomeId(biomes.getBiomeAtBlock(wx, wz)).equals(RUBY) ? line - 8 : line;
    }

    /** How far the Emerald snow line lies under the ordinary one (negative where it lies above it). */
    private static int emeraldSnowDrop(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        return snowLine(biomes, wx, wz, seaLevel, 0.0f) - emeraldSnowLine(biomes, wx, wz, seaLevel);
    }

    /**
     * Whether a column above the snow line is under snow, with a ragged edge instead of one even contour. The line itself wanders by a few
     * blocks with broad tongues (snow reaching down the gullies, bare ground reaching up the spurs), and on gentle ground a little below the
     * line the snow block creeps on in patches next to the snow, so the edge is a scatter and not a ruled line. Steep ground stays bare as
     * before. Pure function of position and the biome source, so SeedGen paints the same.
     */
    static boolean snowEdgeCovered(NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, float detailNoise, int maxDiff) {
        int line = snowLine(biomes, wx, wz, seaLevel, detailNoise * 0.5f); // the fine wobble is halved: the broad tongues below take over, and snow still never reaches under the tree line
        float tongue = noise.noise2(wx * 0.037f + 411.0f, wz * 0.037f - 263.0f) * 0.7f + noise.noise2(wx * 0.11f - 71.0f, wz * 0.11f + 29.0f) * 0.3f;
        int ragged = line - Math.round(tongue * 4.0f);
        if (topY > ragged) return snowHolds(biomes, wx, wz, seaLevel, maxDiff);
        // creep: gentle ground up to 2 blocks under the edge (never below the tree line) takes snow in patches where the tongue noise is high
        if (topY > ragged - 2 && maxDiff <= 1 && tongue > 0.25f && noise.noise2(wx * 0.19f + 5.0f, wz * 0.19f - 17.0f) > 0.1f) {
            return snowHolds(biomes, wx, wz, seaLevel, maxDiff);
        }
        return false;
    }


    /**
     * Whether snowfall may whiten the ground and the crowns of this column: the game's freeze pass and the canopy snow decide by the biome's
     * temperature and height alone, so the Ruby Ranges and Pine Slopes (cold at every height) were snowed from the foot up, chunk by chunk
     * (the pass runs over a whole chunk when its corner lies in a biome that has it). Here the biomes that are cold by their own climate (base
     * temperature up to 0.05: snowy plains, taigas, groves, peaks) keep the game's snow; every other biome is only snowed from 20 blocks under
     * its snow line up (the Emerald and Ruby line for those two, the ordinary line elsewhere), the same line the surface rules use.
     *
     * @param groundY the terrain height of the column
     */
    public static boolean snowWeather(NovigenBiomeSource biomes, int wx, int wz, int groundY, int seaLevel) {
        if (biomes.inArctic(wx, wz)) return true;
        Holder<Biome> biome = biomes.getBiomeAtBlock(wx, wz);
        if (biome.value().getBaseTemperature() <= 0.05f) return true;
        String id = biomeId(biome);
        int line = id.equals(EMERALD) || id.equals(RUBY) ? emeraldSnowLine(biomes, wx, wz, seaLevel) : snowLine(biomes, wx, wz, seaLevel, 0.0f);
        return groundY >= line - 20;
    }

    /** Test hook for the coast notch depth. */
    static float coastNotchForTest(NoiseGenerator noise, int wx, int wz) {
        return NovigenTerrain.coastNotch(noise, wx, wz);
    }

    /** Cold and frozen oceans: their shores are shingle, not sand. */
    static boolean coldWater(Holder<Biome> biome) {
        return NovigenIce.carries(biome);
    }

    /**
     * The noise threshold under which a beach column is gravel: vanilla-like (a fifth of the ground) at temperate climate, most of the beach in
     * the cold, almost none in the heat.
     */
    static float beachGravelShare(NovigenBiomeSource biomes, int wx, int wz) {
        float temp = (float) biomes.climateAt(wx, wz)[0];
        // sand almost everywhere but the cold (gravel patches 3% in the warm, ~12% at temperate climate, most of the beach in the cold)
        return Math.max(-1.0f, Math.min(0.55f, -0.6f - 2.0f * temp));
    }

    /** The noise-free snow line of a column (what the cave biomes use to put ice caves under the high mountains). */
    static int snowLineAt(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        return snowLine(biomes, wx, wz, seaLevel, 0.0f);
    }

    private static int snowLine(NovigenBiomeSource biomes, int wx, int wz, int seaLevel, float detailNoise) {
        double temp = biomes.climateAt(wx, wz)[0];
        float t = (float) Math.max(-0.6, Math.min(0.8, temp));
        // Hot climates (desert, savanna, jungle ranges) have no permanent snow: the line runs up out of reach from about 0.2 on
        int hot = Math.round((float) Math.max(0.0, temp - 0.2) * 260.0f);
        // The snow on the tops of the high mountains is permanent in every climate: the line never lies above 140 blocks over the sea, so
        // even a hot desert or jungle range keeps a white cap (the highest summits are 200 or more above it)
        return Math.min(seaLevel + 84 + Math.round(t * 36.0f) + hot, seaLevel + 140) + Math.round(detailNoise * 8.0f);
    }

    /**
     * Snow on bare mountain rock above (and just below) the snow line, as accumulation and not a blanket: it collects in
     * hollows (neighbours higher), on ledges and flat tops and in gullies and cirques, thicker the deeper the hollow, and
     * leaves steep faces and convex ridges bare, so the rock shows through the way it does on real mountains.
     * Pure function of position and the biome source, so SeedGen paints the same.
     */
    private static void dustRockSnow(Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int maxDiff, int seaLevel, float detailNoise, int snowDrop) {
        if (topY <= seaLevel + 40 - snowDrop || maxDiff > 2) return; // steep faces stay bare
        int line = snowLine(biomes, wx, wz, seaLevel, detailNoise) - snowDrop;
        float over = Math.max(0.0f, Math.min(1.0f, (topY - (line - 18)) / 30.0f));
        if (over <= 0.0f) return;
        // hollow (+) or ridge (-): how far the four neighbours sit above this column
        int nb = rawHeight(biomes, wx - 1, wz, seaLevel) + rawHeight(biomes, wx + 1, wz, seaLevel)
                + rawHeight(biomes, wx, wz - 1, seaLevel) + rawHeight(biomes, wx, wz + 1, seaLevel);
        float hollow = Math.max(-1.0f, Math.min(2.5f, nb / 4.0f - topY));
        float patch = noise.noise2(wx * 0.07f + 301.0f, wz * 0.07f - 157.0f) * 0.5f + 0.5f;
        float gully = NovigenMountains.cirqueOrGullyFactor(noise, wx, wz);
        float flatBonus = maxDiff <= 1 ? 0.3f : 0.0f;
        float accum = over * 0.55f + hollow * 0.4f + flatBonus + gully * 0.2f + (patch - 0.5f) * 0.5f - maxDiff * 0.12f;
        if (accum < 0.6f) return;
        int layers = Math.max(1, Math.min(6, 1 + Math.round((accum - 0.6f) * 6.0f + Math.max(0.0f, hollow) * 1.2f)));
        if (col.get(topY + 1).isAir()) col.set(topY + 1, snowLayer(layers));
    }

    /**
     * Snow (or sand) that follows the real ground instead of the staircase of whole blocks, on every snow or sand surface in every biome.
     * The terrain function gives each column a height with a fraction ({@link NovigenTerrain#computeHeightF}); the block is that height rounded,
     * so the ground really lies {@code off = height - topY} (-0.5 to 0.5) blocks from the block's own level. The layers lift the surface to
     * {@code height + depth}: {@code depth} is half a block (so the fraction is never negative), plus drift that gathers in hollows (the ground
     * around it higher, up to about a block and a half more) and a little noise so a flat plain is not one even thickness. On a gentle slope the
     * fractions then run in a smooth ramp of eighths instead of one-block risers, and on a flat the layers just follow the swell.
     * Snow does not lie on steep ground: the layers fade out between about 1.3 and 1.9 blocks of fall per block, where the face is block snow or
     * rock as before. At most one full block plus seven layers. Pure function of the height field and noise (SeedGen paints the same).
     * The method (layer count = the fraction of the height in eighths) is the one TerraForged and ReTerraForged use for their smooth snow.
     *
     * @param sand null for snow, TRUE for red sand, FALSE for sand
     * @return whether a layer was placed
     */
    private static boolean fractionalLayers(Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, Boolean sand, boolean dune) {
        if (!col.get(topY + 1).isAir()) return false;
        // lay the layers only on the block this rule painted (never over water, rock or another surface)
        net.minecraft.world.level.block.Block full = sand == null ? Blocks.SNOW_BLOCK : (sand ? Blocks.RED_SAND : Blocks.SAND);
        BlockState fullState = full.defaultBlockState();
        if (dune) {
            fullState = novigen.NovigenBlocks.duneSand();
            if (fullState == null || novigen.NovigenBlocks.duneSandLayer(1) == null) return false;
            full = fullState.getBlock();
        }
        if (!col.get(topY).is(full)) return false;
        if (sand != null && novigen.NovigenBlocks.sandLayer(sand, 1) == null) return false;
        // a village plateau holds its own ground: no layers on it, and they thicken again over the skirt (below)
        double structure = groundWeight(wx, wz);
        if (structure >= 0.999) return false;
        float hf = heightF(biomes, wx, wz, seaLevel);
        float off = hf - topY;
        if (off < -0.75f || off > 0.75f) return false; // a clamped height or a structure's foundation: not this column's own ground
        // drift gathers where the ground around is higher: the mean of the four columns three blocks out against this one
        float around = (heightF(biomes, wx - 3, wz, seaLevel) + heightF(biomes, wx + 3, wz, seaLevel)
                + heightF(biomes, wx, wz - 3, seaLevel) + heightF(biomes, wx, wz + 3, seaLevel)) * 0.25f;
        float hollow = Math.max(0.0f, Math.min(2.5f, around - hf));
        float wander = noise.noise2(wx * 0.09f + 55.0f, wz * 0.09f - 21.0f) * 0.12f + noise.noise2(wx * 0.23f - 3.0f, wz * 0.23f + 9.0f) * 0.05f;
        float grad = broadGradient(biomes, wx, wz, seaLevel);
        float depth = 0.5f + hollow * 0.6f + wander;
        float sandSurface = 0.0f;
        // the thick smooth dune cover only belongs to desert (dune) biomes. Anywhere else sand is a shore, a river bank or a patch in other
        // ground, and a thick cover there stands up as walls and pillars beside the bare stone, so it keeps the thin layers (blended at the desert edge)
        float desertW = sand != null ? biomes.dunes(wx, wz) : 0.0f;
        if (sand != null && desertW > 0.0f) {
            // sand: the surface is NOT the ground plus noise. It is one smooth field: the ground averaged over a 12 block window (so no
            // per-block bump of the terrain shows), a margin that covers the bumps, and the large dune field. The layers are just what
            // fills the gap up to that surface, so neighbouring columns differ by a fraction of a layer, never by a speckle.
            float mean = 0.0f;
            for (int i = -2; i <= 2; i++) {
                for (int j = -2; j <= 2; j++) mean += heightF(biomes, wx + i * 3, wz + j * 3, seaLevel);
            }
            mean /= 25.0f;
            sandSurface = mean + 1.3f + duneDepth(noise, wx, wz) * (1.0f - smoothstep(0.5f, 1.8f, grad));
        }
        // sand lies on any ordinary slope (a ramp of layers there), so its fade only starts on cliffs; a fade at snow's 1.3 made hatched stripes
        float fade = sand != null ? 1.0f - smoothstep(2.6f, 3.6f, grad) : 1.0f - smoothstep(1.3f, 1.9f, grad);
        float thinFade = 1.0f - smoothstep(1.3f, 1.9f, grad);
        float thin = Math.min(1.875f, Math.max(0.0f, (off + depth) * thinFade * (float) (1.0 - structure)));
        float best = thin;
        if (desertW > 0.0f) {
            float thick = Math.min(3.875f, Math.max(0.0f, (sandSurface - topY) * fade * (float) (1.0 - structure)));
            best = thin + (thick - thin) * desertW;
        }
        int eighths = Math.round(best * 8.0f);
        if (eighths <= 0) return false;
        if (eighths >= 8) {
            // whole blocks first (sand can be up to three blocks and seven layers deep over a hollow), then the layers on top
            int blocks = eighths / 8, rest = eighths % 8, y = topY + 1;
            for (int i = 0; i < blocks && col.get(y).isAir(); i++) col.set(y++, fullState);
            if (rest > 0 && col.get(y).isAir()) col.set(y, dune ? novigen.NovigenBlocks.duneSandLayer(rest) : layerOf(sand, rest));
        } else {
            col.set(topY + 1, dune ? novigen.NovigenBlocks.duneSandLayer(eighths) : layerOf(sand, eighths));
        }
        return true;
    }

    /** The smooth snow layers of {@link #fractionalLayers} on a column whose top block is snow, for surface rules kept in classes of their own. */
    static void snowLayers(Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel) {
        fractionalLayers(col, biomes, noise, wx, wz, topY, seaLevel, null, false);
    }

    /** How far the ground four blocks around lies over a column (blocks): positive in hollows, negative on ridges. */
    static float hollow(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        return (heightF(biomes, wx - 4, wz, seaLevel) + heightF(biomes, wx + 4, wz, seaLevel) + heightF(biomes, wx, wz - 4, seaLevel)
                + heightF(biomes, wx, wz + 4, seaLevel)) * 0.25f - heightF(biomes, wx, wz, seaLevel);
    }

    /**
     * The ground of the chunk being painted where a structure (above all a village plateau and its skirt) reaches it: the natural height blended
     * with the structure foundations, as {@code fillFromNoise} fills it. The smooth sand and snow layers read it instead of the natural ground, so
     * the skirt around a village is a smooth ramp and not a staircase of whole blocks, and the layers do not guess at the levelled ground.
     */
    public interface GroundField {
        /** The blended ground height with its fraction. */
        float heightF(int wx, int wz);

        /** The blended ground height (whole blocks, as filled). */
        int height(int wx, int wz);

        /** How much a structure holds this column, 0 (natural ground) to 1 (the plateau itself). */
        double weight(int wx, int wz);
    }

    private static final ThreadLocal<GroundField> GROUND_FIELD = new ThreadLocal<>();

    /** Sets (or with null clears) the structure ground that {@link #paintSurface} reads on this thread. Always clear it in a finally block. */
    public static void setGroundField(GroundField field) {
        if (field == null) GROUND_FIELD.remove();
        else GROUND_FIELD.set(field);
    }

    private static float heightF(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        GroundField g = GROUND_FIELD.get();
        return g != null ? g.heightF(wx, wz) : biomes.heightFAt(wx, wz, seaLevel);
    }

    private static int groundHeight(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        GroundField g = GROUND_FIELD.get();
        return g != null ? g.height(wx, wz) : rawHeight(biomes, wx, wz, seaLevel);
    }

    private static double groundWeight(int wx, int wz) {
        GroundField g = GROUND_FIELD.get();
        return g != null ? g.weight(wx, wz) : 0.0;
    }

    /**
     * Sand layers: the same fractional layers as the snow ({@link #fractionalLayers}) with sand, plus one smooth dune field ({@link #duneDepth})
     * that raises the layers in large sweeping drifts, so open desert is not a flat sheet.
     */
    static void smoothSand(Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, boolean red) {
        smoothSand(col, biomes, noise, wx, wz, topY, seaLevel, red, false);
    }

    static void smoothSand(Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int seaLevel, boolean red, boolean dune) {
        if (novigen.NovigenBlocks.sandLayer(red, 1) == null || !col.get(topY + 1).isAir()) return;
        fractionalLayers(col, biomes, noise, wx, wz, topY, seaLevel, red ? Boolean.TRUE : Boolean.FALSE, dune);
    }

    /**
     * Extra sand depth in blocks (0 to about 1.1) from one smooth dune field. A warped, wind-stretched low-frequency noise is shaped with
     * smoothstep and read in eighths of a block by the caller, so every dune is a gradual ramp of 1, 2, 3 ... layers whose edges are long
     * contour lines, like the smooth snow layers on mountain tops. Pure function of position and seed noise (shared with SeedGen).
     */
    private static float duneDepth(NoiseGenerator noise, int wx, int wz) {
        float warpX = noise.noise2(wx / 170.0f + 31.0f, wz / 170.0f + 7.0f) * 55.0f;
        float warpZ = noise.noise2(wx / 170.0f - 19.0f, wz / 170.0f + 43.0f) * 55.0f;
        float x = wx + warpX, z = wz + warpZ;
        // dunes run along the wind: long in x, shorter across
        float broad = noise.noise2(x / 230.0f + 71.0f, z / 110.0f - 39.0f);
        float fine = noise.noise2(x / 90.0f - 5.0f, z / 45.0f + 13.0f);
        float v = broad * 0.85f + fine * 0.15f;
        return smoothstep(-0.45f, 0.35f, v) * 2.0f;
    }

    /**
     * The average slope (blocks of height per block) over a 7 block span, from the raw heights. Used so scree and bare rock appear only on
     * slopes that are steep as a whole; the one-block step measure alone draws long straight lines wherever a gentle diagonal slope
     * happens to step by two.
     */
    static float broadGradient(NovigenBiomeSource biomes, int wx, int wz, int seaLevel) {
        int dx = groundHeight(biomes, wx + 3, wz, seaLevel) - groundHeight(biomes, wx - 3, wz, seaLevel);
        int dz = groundHeight(biomes, wx, wz + 3, seaLevel) - groundHeight(biomes, wx, wz - 3, seaLevel);
        return (float) Math.sqrt((double) dx * dx + (double) dz * dz) / 6.0f;
    }

    /**
     * Whether snow lies on a column. The one-block step measure flips between 2 and 3 along a steep diagonal, which left a checker of
     * bare dark rock among the snow; the slope over a 7 block span does not flip, so a steep face is either all snow or all rock.
     */
    private static boolean snowHolds(NovigenBiomeSource biomes, int wx, int wz, int seaLevel, int maxDiff) {
        if (maxDiff <= 1) return true;
        return broadGradient(biomes, wx, wz, seaLevel) <= 1.6f;
    }

    private static BlockState layerOf(Boolean sand, int layers) {
        if (sand == null) return snowLayer(layers);
        BlockState b = novigen.NovigenBlocks.sandLayer(sand, layers);
        return b != null ? b : AIR;
    }

    private static BlockState snowLayer(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, Math.max(1, Math.min(8, layers)));
    }

    // ------------------------------------------------------------------------------------------------------------
    // Rivers: beds, banks and gravel bars. Pure functions of position and climate, shared with SeedGen.
    // ------------------------------------------------------------------------------------------------------------

    private static final BlockState CLAY = Blocks.CLAY.defaultBlockState();
    private static final BlockState MUD = Blocks.MUD.defaultBlockState();
    private static final BlockState PACKED_ICE = Blocks.PACKED_ICE.defaultBlockState();
    private static final BlockState MOSS_BLOCK = Blocks.MOSS_BLOCK.defaultBlockState();

    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<BlockState>> IW_BLOCKS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * An Immersive Weathering block by path, or {@code fallback} when the mod is absent (the real world and SeedGen
     * resolve it from the same registry, so they agree either way).
     */
    static BlockState iw(String path, BlockState fallback) {
        // the answer is remembered, not the fallback: another caller may want another block in its place
        java.util.Optional<BlockState> found = IW_BLOCKS.get(path);
        if (found == null) {
            found = java.util.Optional.empty();
            try {
                net.minecraft.resources.ResourceLocation id = new net.minecraft.resources.ResourceLocation("immersive_weathering", path);
                if (net.minecraftforge.registries.ForgeRegistries.BLOCKS.containsKey(id)) {
                    found = java.util.Optional.of(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(id).defaultBlockState());
                }
            } catch (RuntimeException | LinkageError ignored) {
                // registries not available (unit tests): keep the vanilla block
            }
            IW_BLOCKS.putIfAbsent(path, found);
        }
        return found.orElse(fallback);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float s = Math.max(0.0f, Math.min(1.0f, (x - edge0) / (edge1 - edge0)));
        return s * s * (3.0f - 2.0f * s);
    }

    // ------------------------------------------------------------------------------------------------------------
    // Textured mountain rock. Everything here is a pure function of (noise, world position, y), so the real chunks and
    // Noviux SeedGen paint exactly the same blocks.
    // ------------------------------------------------------------------------------------------------------------

    private static final BlockState ANDESITE = Blocks.ANDESITE.defaultBlockState();
    private static final BlockState TUFF = Blocks.TUFF.defaultBlockState();
    private static final BlockState CALCITE = Blocks.CALCITE.defaultBlockState();
    private static final BlockState COBBLE = Blocks.COBBLESTONE.defaultBlockState();
    private static final BlockState MOSSY_COBBLE = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final BlockState GRANITE = Blocks.GRANITE.defaultBlockState();
    private static final BlockState DIORITE = Blocks.DIORITE.defaultBlockState();
    private static final BlockState SMOOTH_BASALT = Blocks.SMOOTH_BASALT.defaultBlockState();
    private static final BlockState RED_TERRACOTTA = Blocks.RED_TERRACOTTA.defaultBlockState();
    private static final BlockState BROWN_TERRACOTTA = Blocks.BROWN_TERRACOTTA.defaultBlockState();
    private static final BlockState ORANGE_TERRACOTTA = Blocks.ORANGE_TERRACOTTA.defaultBlockState();
    private static final BlockState LIGHT_GRAY_TERRACOTTA = Blocks.LIGHT_GRAY_TERRACOTTA.defaultBlockState();
    private static final BlockState WHITE_TERRACOTTA = Blocks.WHITE_TERRACOTTA.defaultBlockState();
    private static final BlockState RED_SANDSTONE = Blocks.RED_SANDSTONE.defaultBlockState();

    // weighted palettes, each entry listed as many times as its weight (20 slots)
    private static final BlockState[] ROCK_TEMPERATE = {
            STONE, STONE, STONE, STONE, STONE, ANDESITE, ANDESITE, ANDESITE, ANDESITE, TUFF, TUFF, TUFF,
            CALCITE, CALCITE, COBBLE, COBBLE, GRANITE, DIORITE, SMOOTH_BASALT, STONE};
    private static final BlockState[] ROCK_COLD = {
            STONE, STONE, STONE, ANDESITE, ANDESITE, ANDESITE, CALCITE, CALCITE, CALCITE, CALCITE, TUFF, TUFF,
            DIORITE, DIORITE, SMOOTH_BASALT, SMOOTH_BASALT, STONE, STONE, COBBLE, ANDESITE};
    private static final BlockState[] ROCK_WARM = {
            TERRACOTTA, TERRACOTTA, TERRACOTTA, ORANGE_TERRACOTTA, ORANGE_TERRACOTTA, BROWN_TERRACOTTA,
            BROWN_TERRACOTTA, LIGHT_GRAY_TERRACOTTA, LIGHT_GRAY_TERRACOTTA, WHITE_TERRACOTTA, RED_SANDSTONE,
            STONE, STONE, ANDESITE, ANDESITE, TUFF, GRANITE, COBBLE, STONE, TERRACOTTA};

    private static int bandHash(int band, int salt) {
        int h = band * 0x27D4EB2F + salt * 0x165667B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        return h & 0x7fffffff;
    }

    // three-material palettes, so one range reads as one kind of rock: a base, a secondary and an accent band
    private static final BlockState[] ROCK_GREY = {STONE, ANDESITE, CALCITE};
    private static final BlockState[] ROCK_DARK = {ANDESITE, STONE, TUFF};
    private static final BlockState[] ROCK_PALE = {STONE, CALCITE, ANDESITE};
    private static final BlockState[] ROCK_RED = {TERRACOTTA, BROWN_TERRACOTTA, LIGHT_GRAY_TERRACOTTA};

    /**
     * One block of rock face at height y: broad strata (bands about 6 blocks thick that dip gently across the range) in a
     * palette of three materials chosen per region, a few large darker patches, and thick dark bands near the summits.
     * Terracotta only in hot, dry ranges ({@code warmRange}). No per-block speckle.
     */
    static BlockState rockBlock(NoiseGenerator noise, int wx, int wz, int y, int seaLevel, boolean warmRange) {
        float dip = noise.noise2(wx * 0.006f + 7.0f, wz * 0.006f - 3.0f) * 14.0f;
        int band = (int) Math.floor((y + dip) / 6.0f);
        float region = noise.noise2(wx / 600.0f + 31.0f, wz / 600.0f - 12.0f);
        BlockState[] palette = warmRange ? ROCK_RED : (region < -0.25f ? ROCK_DARK : (region > 0.3f ? ROCK_PALE : ROCK_GREY));
        int h = bandHash(band, 17) % 8;
        BlockState out = h < 5 ? palette[0] : (h < 7 ? palette[1] : palette[2]);
        // large soft patches of darker rock (about 15 blocks across), not single blocks
        if (!warmRange && noise.noise2(wx * 0.04f + y * 0.015f, wz * 0.04f - y * 0.015f) > 0.55f) {
            out = out == CALCITE ? STONE : (out == STONE ? ANDESITE : out);
        }
        if (y > seaLevel + 115 && bandHash(band, 5) % 3 == 0) out = DEEPSLATE;
        return out;
    }

    /**
     * The snow that creeps under the Emerald snow line onto gentle ground: only small scattered tufts (a few blocks across), thin ten blocks
     * under the line and denser towards it. Coarse noise here once joined into solid white sheets 100 blocks wide on the grass at the foot of the
     * range. Pure function of position (SeedGen paints the same).
     */
    private static boolean beltSnow(NoiseGenerator noise, int wx, int wz, float above) {
        float n = noise.noise2(wx * 0.19f + 211.0f, wz * 0.19f - 97.0f) * 0.6f + noise.noise2(wx * 0.37f - 15.0f, wz * 0.37f + 44.0f) * 0.4f;
        float share = 0.05f + 0.35f * Math.max(0.0f, Math.min(1.0f, (above + 10.0f) / 10.0f));
        return n * 0.5f + 0.5f < share;
    }

    private static float rockPatch(NoiseGenerator noise, int wx, int wz) {
        return noise.noise2(wx * 0.07f + 211.0f, wz * 0.07f - 97.0f);
    }

    /** 0..1: how far the grass line has given way to bare ground and rock at this height. */
    private static float alpineMix(NoiseGenerator noise, int wx, int wz, int topY, int seaLevel) {
        float a = (topY - (seaLevel + 55)) / 30.0f;
        a = Math.max(0.0f, Math.min(1.0f, a));
        return a * 0.75f + noise.noise2(wx * 0.06f - 40.0f, wz * 0.06f + 23.0f) * 0.45f;
    }

    /** A loose surface block for slopes and alpine ground: scree, coarse dirt, andesite, cobble outcrops. */
    private static BlockState rockSurface(NoiseGenerator noise, int wx, int wz, int topY, int seaLevel) {
        float n = noise.noise2(wx * 0.19f + 5.0f, wz * 0.19f - 61.0f);
        if (n > 0.45f) return COBBLE;
        if (n > 0.15f) return ANDESITE;
        if (n > -0.15f) return GRAVEL;
        if (n > -0.5f) return COARSE_DIRT;
        return STONE;
    }

    /**
     * Paints a textured rock face. Flat tops get the usual four layers; a cliff or steep slope is painted down as far as
     * it is exposed (about twice its height step to the neighbours, up to 26 blocks) so the strata run down the face and
     * the face is not plain stone under a thin skin.
     */
    private static void paintRockFace(Column col, NovigenBiomeSource biomes, NoiseGenerator noise, int wx, int wz, int topY, int maxDiff, int minY, int seaLevel, boolean greyOnly, boolean ruby) {
        int depthLimit = maxDiff >= 2 ? Math.min(26, 4 + maxDiff * 2) : 4;
        double[] climate = biomes.climateAt(wx, wz);
        boolean warmRange = climate[0] > 0.28 && climate[1] < 0.1;
        for (int y = topY; y >= Math.max(minY + 1, topY - depthLimit); y--) {
            BlockState cur = col.get(y);
            if (cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE)) {
                BlockState painted = rockBlock(noise, wx, wz, y, seaLevel, warmRange);
                if (greyOnly && painted == DEEPSLATE) painted = TUFF; // the Emerald Mountains stay grey up to the summits
                if (ruby) painted = rubyRock(noise, wx, wz, y, painted);
                col.set(y, painted);
            }
        }
    }

    /**
     * The dark rock of the Ruby Ranges: no white calcite, thin irregular ruby red veins that run tilted through the rock in patches (never even
     * stripes) and a few patches of granite. Pure function of the position, so SeedGen paints the same.
     */
    private static BlockState rubyRock(NoiseGenerator noise, int wx, int wz, int y, BlockState painted) {
        if (painted == CALCITE) painted = ANDESITE;
        float patch = noise.noise2(wx / 70.0f + 19.0f, wz / 70.0f - 5.0f);
        if (patch > -0.15f) {
            float v = noise.noise2((wx + y * 0.8f) / 15.0f + 3.0f, (wz - y * 0.55f) / 15.0f - 8.0f);
            if (Math.abs(v) < 0.05f + 0.05f * Math.max(0.0f, patch)) return RED_TERRACOTTA;
            float w = noise.noise2((wx - y * 0.6f) / 9.0f - 41.0f, (wz + y * 0.7f) / 9.0f + 27.0f);
            if (w > 0.80f) return GRANITE;
        }
        return painted;
    }

    private static boolean isBadlandsBiome(Holder<Biome> biome) {
        return biome.is(Biomes.BADLANDS) || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.WOODED_BADLANDS);
    }

    /** Banded terracotta layer for a Y, after Novigen's CanyonColor. */
    private static BlockState canyonBand(NoiseGenerator noise, int y) {
        float n = 3.0f + noise.noise1(y / 5.0f) * 8.0f;
        n = n < 0.0f ? 0.0f : n > 5.9f ? 5.9f : n;
        return CANYON_BANDS[(int) n];
    }

    /**
     * Novigen SurfaceCanyon: cliffs and deep layers are banded terracotta; flat mesa tops and gorge floors get grass
     * with the odd coarse-dirt patch. Edges fade depth so canyon walls never slice cleanly against stone hills.
     */
    private static void paintCanyon(Column col, NoiseGenerator noise, int wx, int wz, int topY,
            int maxDiff, int seaLevel, int minY, float canyonVal) {
        boolean cliff = maxDiff >= 2;
        boolean patch = ((wx * 73856093) ^ (wz * 19349663)) % 5 == 0;
        int maxPaintDepth = canyonVal >= 0.65f ? 48 : 8 + Math.round(Math.max(0.0f, canyonVal - 0.30f) * 40.0f);
        int depth = 0;
        for (int y = topY; y >= Math.max(minY + 1, Math.max(seaLevel - 2, topY - maxPaintDepth)); y--) {
            BlockState cur = col.get(y);
            if (!(cur.is(Blocks.STONE) || cur.is(Blocks.DEEPSLATE))) continue;
            BlockState out;
            if (cliff || depth > 4) {
                out = canyonBand(noise, y);
            } else if (topY < seaLevel + 1) {
                out = depth == 0 ? SAND : DIRT;
            } else if (depth == 0) {
                out = patch ? COARSE_DIRT : GRASS;
            } else {
                out = DIRT;
            }
            col.set(y, out);
            depth++;
        }
    }
}
