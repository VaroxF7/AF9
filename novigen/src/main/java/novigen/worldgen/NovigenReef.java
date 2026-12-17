package novigen.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.RotatedPillarBlock;
import novigen.NovigenCorals;
import novigen.block.CoralSproutBlock;
import novigen.block.CoralStemBlock;
import novigen.util.NoiseGenerator;

/**
 * Coral reefs for warm oceans (idea: Hytale's lush reefs; own code). Reefs sit in broad patches picked by drift noise;
 * inside a patch two or three coral colours dominate (also by noise, so whole reef gardens share a palette) and the
 * floor is dressed with tree-like branching corals, table corals on stems, brain domes, fan sprays, sea pickles and
 * tall sea grass. Every structure is built from vanilla coral blocks, plants and fans, all waterlogged and only placed
 * where they touch water, so nothing dies. Lukewarm oceans get thin, sparse reefs. Decoration only: terrain and
 * SeedGen are untouched (LODs show the sea floor, which this does not change).
 */
public final class NovigenReef {

    private NovigenReef() {}

    /** One coral kind: full block, plant, fan and wall fan. */
    private record Coral(Block block, Block plant, Block fan, Block wallFan) {}

    private static Coral[] corals;

    private static synchronized Coral[] corals() {
        if (corals == null) {
            corals = new Coral[] {
                    new Coral(Blocks.TUBE_CORAL_BLOCK, Blocks.TUBE_CORAL, Blocks.TUBE_CORAL_FAN, Blocks.TUBE_CORAL_WALL_FAN),
                    new Coral(Blocks.BRAIN_CORAL_BLOCK, Blocks.BRAIN_CORAL, Blocks.BRAIN_CORAL_FAN, Blocks.BRAIN_CORAL_WALL_FAN),
                    new Coral(Blocks.BUBBLE_CORAL_BLOCK, Blocks.BUBBLE_CORAL, Blocks.BUBBLE_CORAL_FAN, Blocks.BUBBLE_CORAL_WALL_FAN),
                    new Coral(Blocks.FIRE_CORAL_BLOCK, Blocks.FIRE_CORAL, Blocks.FIRE_CORAL_FAN, Blocks.FIRE_CORAL_WALL_FAN),
                    new Coral(Blocks.HORN_CORAL_BLOCK, Blocks.HORN_CORAL, Blocks.HORN_CORAL_FAN, Blocks.HORN_CORAL_WALL_FAN),
            };
        }
        return corals;
    }

    private static float drift(NoiseGenerator noise, int x, int z, float scale, float off) {
        return noise.noise2(x / scale + off, z / scale - off) + noise.noise2(x / (scale * 0.4f) - off, z / (scale * 0.4f) + off) * 0.25f;
    }

    /** Reef strength 0..1 at a column: 0 outside reefs, rising to 1 in the middle of a reef. */
    static float reefStrength(NoiseGenerator noise, int x, int z) {
        float v = drift(noise, x, z, 110.0f, 211.0f);
        return Math.max(0.0f, Math.min(1.0f, (v + 0.05f) * 2.5f));
    }

    /** Index of the dominant coral at a column (slow noise: whole gardens share a colour). */
    static int dominant(NoiseGenerator noise, int x, int z, int salt) {
        float v = noise.noise2(x / 42.0f + salt * 17.0f, z / 42.0f - salt * 29.0f); // about -1..1
        int i = (int) Math.floor((Math.max(-1.0f, Math.min(1.0f, v * 1.5f)) * 0.5f + 0.5f) * 5.0f); // noise rarely reaches +-1, stretch it so every colour appears
        return Math.max(0, Math.min(4, i));
    }

    public static void populateChunk(WorldGenLevel level, ChunkPos chunkPos, NovigenBiomeSource biomes, int seaLevel, RandomSource rand) {
        NoiseGenerator noise = biomes.getTerrainNoise();
        int minX = chunkPos.getMinBlockX();
        int minZ = chunkPos.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Coral[] palette = corals();

        for (int i = 0; i < 90; i++) {
            int x = minX + rand.nextInt(16);
            int z = minZ + rand.nextInt(16);
            Holder<Biome> biome = biomes.getBiomeAtBlock(x, z);
            String path = biome.unwrapKey().map(k -> k.location().getPath()).orElse("");
            boolean warm = path.contains("warm") && !path.contains("lukewarm") && path.contains("ocean");
            boolean lukewarm = path.contains("lukewarm") && !path.contains("deep");
            if (!warm && !lukewarm) continue;

            float strength = reefStrength(noise, x, z) * (warm ? 1.0f : 0.35f);
            if (strength <= 0.0f || rand.nextFloat() > strength) continue;

            int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            int depth = seaLevel - floor + 1;
            if (depth < 2) continue;
            pos.set(x, floor, z);
            if (!level.getBlockState(pos).is(Blocks.WATER)) continue;
            BlockState bed = level.getBlockState(pos.below());
            if (!(bed.is(Blocks.SAND) || bed.is(Blocks.GRAVEL) || bed.is(Blocks.CLAY) || bed.is(Blocks.RED_SAND)
                    || bed.getBlock() instanceof net.minecraft.world.level.block.BaseCoralPlantTypeBlock
                    || bed.is(Blocks.SANDSTONE) || bed.is(Blocks.DIRT))) continue;

            // two main corals per garden plus one accent picked per spot
            Coral main = palette[dominant(noise, x, z, 1)];
            Coral second = palette[dominant(noise, x, z, 2)];
            Coral accent = palette[rand.nextInt(palette.length)];
            Coral c = rand.nextInt(10) < 5 ? main : rand.nextInt(10) < 7 ? second : accent;

            // about two thirds of the big structures are Novigen's own growing corals (same two dominant colours per garden)
            NovigenCorals.Species own = NovigenCorals.ALL.get(rand.nextInt(10) < 5 ? dominant(noise, x, z, 3) : dominant(noise, x, z, 4));
            boolean ownKind = rand.nextInt(3) != 0;

            float r = rand.nextFloat();
            BlockPos base = pos.immutable();
            if (r < 0.24f && depth >= 4) {
                if (ownKind) buildOwnTree(level, base, own, rand, Math.min(depth - 2, 10), true);
                else coralTree(level, base, c, accent, depth, rand);
            } else if (r < 0.36f && depth >= 4) {
                if (ownKind) ownTable(level, base, own, depth, rand);
                else tableCoral(level, base, c, depth, rand);
            } else if (r < 0.46f) {
                if (ownKind) ownDome(level, base, own, rand);
                else brainDome(level, base, c, rand);
            } else if (r < 0.56f) fanSpray(level, base, c, rand);
            else if (r < 0.64f) coralClump(level, base, c, rand);
            else if (r < 0.74f) sproutMeadow(level, base, own, rand);
            else if (r < 0.82f) anemones(level, base, rand);
            else if (r < 0.88f) seaPickles(level, base, rand);
            else tallSeagrass(level, base, depth, rand);
        }
    }

    private static boolean canWrite(LevelAccessor level, BlockPos p) {
        return level instanceof WorldGenLevel wg ? wg.ensureCanWrite(p) : level.hasChunkAt(p);
    }

    private static boolean inWater(LevelAccessor level, BlockPos p) {
        return canWrite(level, p) && level.getBlockState(p).is(Blocks.WATER);
    }

    /** open water, or a young coral that is about to be replaced by a tree */
    private static boolean free(LevelAccessor level, BlockPos p) {
        return canWrite(level, p) && (level.getBlockState(p).is(Blocks.WATER) || level.getBlockState(p).getBlock() instanceof CoralSproutBlock);
    }

    private static boolean put(LevelAccessor level, BlockPos p, BlockState s) {
        if (!free(level, p)) return false;
        level.setBlock(p, s, 2);
        return true;
    }

    private static BlockState waterlogged(Block b) {
        BlockState s = b.defaultBlockState();
        return s.hasProperty(BlockStateProperties.WATERLOGGED) ? s.setValue(BlockStateProperties.WATERLOGGED, true) : s;
    }

    /** A coral decoration on top of a coral block or on the floor: a plant, fan or sideways wall fan around the block. */
    private static void dressTop(LevelAccessor level, BlockPos blockPos, Coral c, RandomSource rand) {
        BlockPos up = blockPos.above();
        if (rand.nextInt(3) != 0 && inWater(level, up)) {
            Block b = rand.nextBoolean() ? c.plant() : c.fan();
            put(level, up, waterlogged(b));
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (rand.nextInt(4) != 0) continue;
            BlockPos side = blockPos.relative(d);
            put(level, side, waterlogged(c.wallFan()).setValue(net.minecraft.world.level.block.BaseCoralWallFanBlock.FACING, d));
        }
    }

    /** Branching coral tree: a leaning trunk of coral blocks with 2 to 4 forks that bend outwards and rise, tips dressed with plants/fans. */
    private static void coralTree(LevelAccessor level, BlockPos base, Coral c, Coral accent, int depth, RandomSource rand) {
        int maxH = Math.min(depth - 2, 9);
        if (maxH < 3) return;
        int height = 3 + rand.nextInt(maxH - 2);
        BlockState block = c.block().defaultBlockState();
        BlockPos.MutableBlockPos p = base.mutable();
        Direction lean = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
        int leanEvery = 3 + rand.nextInt(3);
        BlockPos top = base;
        for (int h = 0; h < height; h++) {
            if (h > 0 && h % leanEvery == 0) p.move(lean);
            if (!put(level, p, block)) break;
            top = p.immutable();
            p.move(Direction.UP);
        }
        int forks = 2 + rand.nextInt(3);
        for (int f = 0; f < forks; f++) {
            int startH = Math.max(1, height / 2 + rand.nextInt(Math.max(1, height / 2)) - 1);
            BlockPos start = base.above(startH).relative(lean, startH / leanEvery);
            Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            int len = 2 + rand.nextInt(3);
            BlockPos.MutableBlockPos q = start.mutable();
            BlockPos tip = start;
            Coral bc = rand.nextInt(4) == 0 ? accent : c;
            for (int k = 0; k < len; k++) {
                if (k % 2 == 0) q.move(out); else q.move(Direction.UP);
                if (!put(level, q, bc.block().defaultBlockState())) break;
                tip = q.immutable();
            }
            dressTop(level, tip, bc, rand);
        }
        dressTop(level, top, c, rand);
        // sprinkle low plants round the foot
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (rand.nextInt(2) == 0) {
                BlockPos foot = base.relative(d);
                if (level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) put(level, foot, waterlogged(c.plant()));
            }
        }
    }

    /** Table coral: a short stem and a flat disc of coral block, fringed with fans. */
    private static void tableCoral(LevelAccessor level, BlockPos base, Coral c, int depth, RandomSource rand) {
        int stem = 2 + rand.nextInt(Math.max(1, Math.min(4, depth - 3)));
        BlockState block = c.block().defaultBlockState();
        BlockPos.MutableBlockPos p = base.mutable();
        for (int h = 0; h < stem; h++) {
            if (!put(level, p, block)) return;
            p.move(Direction.UP);
        }
        BlockPos top = base.above(stem);
        int rad = 2 + rand.nextInt(2);
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dz = -rad; dz <= rad; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > rad * rad + 1) continue;
                if (d2 > (rad - 1) * (rad - 1) && rand.nextInt(3) == 0) continue; // ragged rim
                BlockPos t = top.offset(dx, 0, dz);
                put(level, t, block);
                if (d2 >= (rad - 1) * (rad - 1) && rand.nextInt(2) == 0) put(level, t.above(), waterlogged(c.fan()));
            }
        }
    }

    /** Brain dome: half sphere of coral block with plants on the shoulders. */
    private static void brainDome(LevelAccessor level, BlockPos base, Coral c, RandomSource rand) {
        int rad = 1 + rand.nextInt(3);
        BlockState block = c.block().defaultBlockState();
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dz = -rad; dz <= rad; dz++) {
                for (int dy = 0; dy <= rad; dy++) {
                    if (dx * dx + dz * dz + dy * dy * 1.6 > rad * rad + 0.6) continue;
                    BlockPos t = base.offset(dx, dy, dz);
                    BlockState below = level.getBlockState(t.below());
                    put(level, t, block);
                    // keep sand under the rim from floating: nothing to do, the dome rests on the floor or on itself
                    if (below.isAir()) continue;
                }
            }
        }
        dressTop(level, base.above(rad), c, rand);
    }

    /** A fan spray: several fans and short plants on the floor in one colour, a little bigger than vanilla patches. */
    private static void fanSpray(LevelAccessor level, BlockPos base, Coral c, RandomSource rand) {
        int n = 3 + rand.nextInt(6);
        for (int k = 0; k < n; k++) {
            BlockPos t = base.offset(rand.nextInt(5) - 2, 0, rand.nextInt(5) - 2);
            t = findFloor(level, t);
            if (t == null) continue;
            Block b = rand.nextInt(3) == 0 ? c.plant() : c.fan();
            put(level, t, waterlogged(b));
        }
    }

    /** A clump of short coral columns (tube-style) 1-3 blocks high topped with plants. */
    private static void coralClump(LevelAccessor level, BlockPos base, Coral c, RandomSource rand) {
        int n = 3 + rand.nextInt(4);
        for (int k = 0; k < n; k++) {
            BlockPos t = findFloor(level, base.offset(rand.nextInt(5) - 2, 0, rand.nextInt(5) - 2));
            if (t == null) continue;
            int h = 1 + rand.nextInt(3);
            BlockPos.MutableBlockPos p = t.mutable();
            BlockPos last = null;
            for (int y = 0; y < h; y++) {
                if (!put(level, p, c.block().defaultBlockState())) break;
                last = p.immutable();
                p.move(Direction.UP);
            }
            if (last != null && inWater(level, last.above())) put(level, last.above(), waterlogged(rand.nextBoolean() ? c.plant() : c.fan()));
        }
    }

    private static void seaPickles(LevelAccessor level, BlockPos base, RandomSource rand) {
        int n = 2 + rand.nextInt(5);
        for (int k = 0; k < n; k++) {
            BlockPos t = findFloor(level, base.offset(rand.nextInt(5) - 2, 0, rand.nextInt(5) - 2));
            if (t == null) continue;
            BlockState s = Blocks.SEA_PICKLE.defaultBlockState().setValue(SeaPickleBlock.PICKLES, 1 + rand.nextInt(4))
                    .setValue(SeaPickleBlock.WATERLOGGED, true);
            put(level, t, s);
        }
    }

    private static void tallSeagrass(LevelAccessor level, BlockPos base, int depth, RandomSource rand) {
        if (depth < 3) return;
        int n = 3 + rand.nextInt(5);
        for (int k = 0; k < n; k++) {
            BlockPos t = findFloor(level, base.offset(rand.nextInt(5) - 2, 0, rand.nextInt(5) - 2));
            if (t == null || !inWater(level, t.above())) continue;
            BlockState tall = Blocks.TALL_SEAGRASS.defaultBlockState();
            level.setBlock(t, tall.setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), 2);
            level.setBlock(t.above(), tall.setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
        }
    }

    // ---------------------------------------------------------------- own species

    private static BlockState stem(NovigenCorals.Species sp, Direction.Axis axis) {
        return sp.stem().get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis).setValue(CoralStemBlock.WATERLOGGED, true);
    }

    private static BlockState sprout(NovigenCorals.Species sp, int age) {
        return sp.sprout().get().defaultBlockState().setValue(CoralSproutBlock.AGE, age);
    }

    /** Called by a fully grown sprout: replaces it with a small coral tree when there is room, otherwise it keeps waiting. */
    public static boolean growCoralTree(LevelAccessor level, BlockPos pos, NovigenCorals.Species sp, RandomSource rand) {
        if (sp == null) return false;
        int room = 0;
        while (room < 8 && free(level, pos.above(room))) room++;
        if (room < 4) return false; // needs open water above
        return buildOwnTree(level, pos, sp, rand, room - 1, false);
    }

    /**
     * A tree-like coral of one species: a trunk of thin stems that leans now and then, 2-4 forking branches that bend outwards and
     * up, coral block bulbs at the tips. {@code worldgen} also dresses tips with sprouts that may grow on later.
     */
    static boolean buildOwnTree(LevelAccessor level, BlockPos base, NovigenCorals.Species sp, RandomSource rand, int maxH, boolean worldgen) {
        if (maxH < 3) return false;
        int height = 3 + rand.nextInt(maxH - 2);
        BlockState bulb = sp.block().get().defaultBlockState();
        Direction lean = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
        int leanEvery = 3 + rand.nextInt(3);
        BlockPos.MutableBlockPos p = base.mutable();
        java.util.List<BlockPos> trunk = new java.util.ArrayList<>();
        for (int h = 0; h < height; h++) {
            if (h > 0 && h % leanEvery == 0) {
                p.move(lean);
                if (!put(level, p, stem(sp, lean.getAxis()))) break;
                trunk.add(p.immutable());
                p.move(Direction.UP);
                if (!put(level, p, stem(sp, Direction.Axis.Y))) break;
                trunk.add(p.immutable());
                continue;
            }
            if (!put(level, p, stem(sp, Direction.Axis.Y))) break;
            trunk.add(p.immutable());
            p.move(Direction.UP);
        }
        if (trunk.size() < 2) return false;
        BlockPos top = trunk.get(trunk.size() - 1);
        int forks = 2 + rand.nextInt(3);
        for (int f = 0; f < forks; f++) {
            BlockPos from = trunk.get(Math.max(1, trunk.size() / 2) + rand.nextInt(Math.max(1, trunk.size() - trunk.size() / 2)) - (trunk.size() > 3 ? 1 : 0));
            Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(rand);
            int len = 2 + rand.nextInt(3);
            BlockPos.MutableBlockPos q = from.mutable();
            BlockPos tip = null;
            for (int k = 0; k < len; k++) {
                Direction step = k % 2 == 0 ? out : Direction.UP;
                q.move(step);
                if (!put(level, q, stem(sp, step.getAxis()))) break;
                tip = q.immutable();
            }
            if (tip != null) bulb(level, tip.above(), bulb, sp, rand, worldgen);
        }
        bulb(level, top.above(), bulb, sp, rand, worldgen);
        return true;
    }

    /** A coral block cap with a few blocks round it, optionally topped by a sprout. */
    private static void bulb(LevelAccessor level, BlockPos pos, BlockState block, NovigenCorals.Species sp, RandomSource rand, boolean worldgen) {
        put(level, pos, block);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (rand.nextInt(3) == 0) put(level, pos.relative(d), block);
        }
        if (rand.nextBoolean()) put(level, pos.above(), block);
        if (worldgen && rand.nextInt(3) == 0 && free(level, pos.above(2)) && level.getBlockState(pos.above()).is(Blocks.WATER)) {
            put(level, pos.above(), sprout(sp, rand.nextInt(4)));
        }
    }

    private static void ownTable(LevelAccessor level, BlockPos base, NovigenCorals.Species sp, int depth, RandomSource rand) {
        int stemH = 2 + rand.nextInt(Math.max(1, Math.min(4, depth - 3)));
        for (int h = 0; h < stemH; h++) {
            if (!put(level, base.above(h), stem(sp, Direction.Axis.Y))) return;
        }
        BlockPos top = base.above(stemH);
        BlockState block = sp.block().get().defaultBlockState();
        int rad = 2 + rand.nextInt(3);
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dz = -rad; dz <= rad; dz++) {
                int d2 = dx * dx + dz * dz;
                if (d2 > rad * rad + 1) continue;
                if (d2 > (rad - 1) * (rad - 1) && rand.nextInt(3) == 0) continue;
                BlockPos t = top.offset(dx, 0, dz);
                put(level, t, block);
                if (d2 > 2 && rand.nextInt(4) == 0) put(level, t.above(), sprout(sp, rand.nextInt(3)));
            }
        }
    }

    private static void ownDome(LevelAccessor level, BlockPos base, NovigenCorals.Species sp, RandomSource rand) {
        int rad = 1 + rand.nextInt(3);
        BlockState block = sp.block().get().defaultBlockState();
        for (int dx = -rad; dx <= rad; dx++) {
            for (int dz = -rad; dz <= rad; dz++) {
                for (int dy = 0; dy <= rad; dy++) {
                    if (dx * dx + dz * dz + dy * dy * 1.6 > rad * rad + 0.6) continue;
                    put(level, base.offset(dx, dy, dz), block);
                }
            }
        }
        if (rand.nextBoolean()) put(level, base.above(rad + 1), sprout(sp, rand.nextInt(4)));
    }

    /** A meadow of young corals of one species mixed with anemones and reef ferns. */
    private static void sproutMeadow(LevelAccessor level, BlockPos base, NovigenCorals.Species sp, RandomSource rand) {
        int n = 4 + rand.nextInt(6);
        for (int k = 0; k < n; k++) {
            BlockPos t = findFloor(level, base.offset(rand.nextInt(7) - 3, 0, rand.nextInt(7) - 3));
            if (t == null) continue;
            int pick = rand.nextInt(6);
            BlockState s = pick < 3 ? sprout(sp, rand.nextInt(4))
                    : pick == 3 ? NovigenCorals.REEF_FERN.get().defaultBlockState()
                    : pick == 4 ? NovigenCorals.ANEMONE_TEAL.get().defaultBlockState()
                    : NovigenCorals.ANEMONE_MAGENTA.get().defaultBlockState();
            put(level, t, s);
        }
    }

    private static void anemones(LevelAccessor level, BlockPos base, RandomSource rand) {
        boolean magenta = rand.nextBoolean();
        int n = 3 + rand.nextInt(5);
        for (int k = 0; k < n; k++) {
            BlockPos t = findFloor(level, base.offset(rand.nextInt(5) - 2, 0, rand.nextInt(5) - 2));
            if (t == null) continue;
            boolean m = rand.nextInt(4) == 0 ? !magenta : magenta;
            put(level, t, (m ? NovigenCorals.ANEMONE_MAGENTA : NovigenCorals.ANEMONE_TEAL).get().defaultBlockState());
        }
        for (int k = 0; k < 3; k++) {
            BlockPos t = findFloor(level, base.offset(rand.nextInt(7) - 3, 0, rand.nextInt(7) - 3));
            if (t != null) put(level, t, NovigenCorals.REEF_FERN.get().defaultBlockState());
        }
    }

    /** First water block above the sea floor at the given column, or null if the column has no open water floor. */
    private static BlockPos findFloor(LevelAccessor level, BlockPos near) {
        if (!canWrite(level, near)) return null;
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, near.getX(), near.getZ());
        BlockPos p = new BlockPos(near.getX(), y, near.getZ());
        if (!level.getBlockState(p).is(Blocks.WATER)) return null;
        BlockState below = level.getBlockState(p.below());
        if (!below.isFaceSturdy(level, p.below(), Direction.UP)) return null;
        return p;
    }
}
