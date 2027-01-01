package com.ashfall.terrain.worldgen;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarverOutput;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import net.minecraft.world.level.levelgen.carver.WorldCarver;

import com.ashfall.terrain.util.GameMath;

/**
 * The game's caves and ravines, as the carver step of 1.20.1 cut them: the carvers the biomes name, with their seeds, their order and their sines (26.4 rounds the
 * angle of {@code Mth.sin} in another way, which moves a cave a little at every step). The real chunks use it whole and the far terrain near the surface only, so
 * a ravine runs through the LODs where it runs through the world. The carvers of the 289 chunks around are looked up once and remembered.
 *
 * <p>26.4 collects the carved places first and lets its surface rules build the ground around them. Terra fills and paints the ground itself, so here every place is
 * cut into the finished ground at once, by the rules of 1.20.1: only the natural blocks of {@link #REPLACEABLE} give way, lava fills the lowest 8 blocks, and
 * {@link TerraCarverAquifer} says what fills the rest. (1.20.1 also asked the surface rules for a new top where a carver bared dirt under grass. In a Terra world
 * they never had an answer above y 8, as the generator has no preliminary surface, so nothing stands here for it.)
 */
final class TerraSurfaceCarvers {
    private static final int RANGE = 8;
    /** a carved cave ends this many blocks under the top of the world */
    private static final int PROTECTED_ON_TOP = 7;
    /** up to this height above the bottom of the world the carvers leave lava */
    private static final int LAVA_ABOVE_BOTTOM = 8;
    /** the blocks a carver of 1.20.1 took away ({@code minecraft:overworld_carver_replaceables}, which 26.4 no longer has) */
    static final TagKey<Block> REPLACEABLE = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("ashfall_terrain", "carver_replaceables"));

    /** a carver that starts in a chunk, with its place in the biome's list (which seeds it) */
    private record Start(WorldCarver carver, int index) {}

    private static final Start[] NONE = new Start[0];

    private final TerraChunkGenerator generator;
    private final TerraBiomeSource biomes;
    private final long seed;
    private final PositionalRandomFactory aquiferRandom;
    private final VerticalAnchor.Context anchors;
    private final BlockState fluid;
    /** the different carver lists the world's biomes have (nearly always one) */
    private final List<List<WorldCarver>> lists = new ArrayList<>();
    private final ConcurrentHashMap<Long, Start[]> starts = new ConcurrentHashMap<>();

    TerraSurfaceCarvers(TerraChunkGenerator generator, TerraBiomeSource biomes, BlockState fluid, long seed) {
        this.generator = generator;
        this.biomes = biomes;
        this.seed = seed;
        this.fluid = fluid;
        this.aquiferRandom = new XoroshiroRandomSource(seed).forkPositional().fromHashOf(Identifier.withDefaultNamespace("aquifer")).forkPositional();
        this.anchors = new VerticalAnchor.Context(generator.getMinY(), generator.getGenDepth(), generator.getSeaLevel());
        for (Holder<Biome> biome : biomes.possibleBiomes()) {
            List<WorldCarver> carvers = carversOf(biome);
            if (!this.lists.contains(carvers)) this.lists.add(carvers);
        }
    }

    boolean isFor(long seed) {
        return this.seed == seed;
    }

    private List<WorldCarver> carversOf(Holder<Biome> biome) {
        List<WorldCarver> carvers = new ArrayList<>();
        for (Holder<WorldCarver> holder : this.generator.getBiomeGenerationSettings(biome).getCarvers()) carvers.add(holder.value());
        return carvers;
    }

    private Start[] startsIn(int chunkX, int chunkZ) {
        long key = ChunkPos.pack(chunkX, chunkZ);
        Start[] known = this.starts.get(key);
        if (known == null) {
            if (this.starts.size() > 400_000) this.starts.clear();
            known = this.findStarts(chunkX, chunkZ);
            this.starts.put(key, known);
        }
        return known;
    }

    private Start[] findStarts(int chunkX, int chunkZ) {
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        List<Start>[] perList = null;
        for (int i = 0; i < this.lists.size(); i++) {
            List<WorldCarver> carvers = this.lists.get(i);
            for (int index = 0; index < carvers.size(); index++) {
                random.setLargeFeatureSeed(this.seed + index, chunkX, chunkZ);
                if (!carvers.get(index).isStartChunk(random)) continue;
                if (perList == null) perList = newLists(this.lists.size());
                perList[i].add(new Start(carvers.get(index), index));
            }
        }
        if (perList == null) return NONE; // nothing starts here whatever the biome is: most chunks
        int list = 0;
        if (this.lists.size() > 1) {
            Holder<Biome> biome = this.biomes.getNoiseBiome(chunkX << 2, 0, chunkZ << 2);
            list = this.lists.indexOf(carversOf(biome));
            if (list < 0) return NONE;
        }
        return perList[list].isEmpty() ? NONE : perList[list].toArray(NONE);
    }

    @SuppressWarnings("unchecked")
    private static List<Start>[] newLists(int count) {
        List<Start>[] lists = new List[count];
        for (int i = 0; i < count; i++) lists[i] = new ArrayList<>(2);
        return lists;
    }

    /** Runs the carvers that reach the chunk, from {@code fromY} up, and tells which places they went through. */
    Carved carve(ChunkAccess chunk, int fromY) {
        ChunkPos pos = chunk.getPos();
        Carved carved = new Carved(chunk, fromY);
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        for (int dx = -RANGE; dx <= RANGE; dx++) {
            for (int dz = -RANGE; dz <= RANGE; dz++) {
                Start[] starts = this.startsIn(pos.x() + dx, pos.z() + dz);
                if (starts.length == 0) continue;
                ChunkPos from = new ChunkPos(pos.x() + dx, pos.z() + dz);
                for (Start start : starts) {
                    random.setLargeFeatureSeed(this.seed + start.index, from.x(), from.z());
                    start.carver.isStartChunk(random); // draws from the random the carver goes on with
                    switch (start.carver) {
                        case CaveWorldCarver cave -> this.cave(cave, random, pos, from, carved);
                        case CanyonWorldCarver canyon -> this.canyon(canyon, random, pos, from, carved);
                        case WorldCarver other -> other.carve(this.anchors, random, pos, from, carved);
                    }
                }
            }
        }
        return carved;
    }

    /** The places the carvers went through; each is cut into the chunk the first time a carver comes by. */
    final class Carved implements CarverOutput {
        private final ChunkAccess chunk;
        private final int fromY;
        private final int bottom;
        private final BitSet mask = new BitSet();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private TerraCarverAquifer aquifer;

        private Carved(ChunkAccess chunk, int fromY) {
            this.chunk = chunk;
            this.fromY = fromY;
            this.bottom = anchors.minY();
        }

        @Override
        public int minY() {
            return this.bottom + 1;
        }

        @Override
        public int maxY() {
            return anchors.maxY() - (this.chunk.isUpgrading() ? 0 : PROTECTED_ON_TOP);
        }

        @Override
        public void carve(int lx, int y, int lz) {
            if (y < this.fromY) return;
            int index = lx | lz << 4 | y - this.bottom << 8;
            if (this.mask.get(index)) return;
            this.mask.set(index);
            ChunkPos at = this.chunk.getPos();
            this.pos.set(at.getMinBlockX() + lx, y, at.getMinBlockZ() + lz);
            if (!this.chunk.getBlockState(this.pos).is(REPLACEABLE)) return;
            if (this.aquifer == null) this.aquifer = new TerraCarverAquifer(aquiferRandom, at, this.bottom, anchors.height(), anchors.seaLevel(), fluid);
            BlockState state = y <= this.bottom + LAVA_ABOVE_BOTTOM ? Blocks.LAVA.defaultBlockState() : this.aquifer.at(this.pos.getX(), y, this.pos.getZ());
            if (state == null) return;
            this.chunk.setBlockState(this.pos, state, 0);
            if (this.aquifer.flows() && !state.getFluidState().isEmpty()) this.chunk.markPosForPostProcessing(this.pos);
        }

        void forEach(PlaceVisitor visitor) {
            for (int i = this.mask.nextSetBit(0); i >= 0; i = this.mask.nextSetBit(i + 1)) visitor.visit(i & 15, (i >> 8) + this.bottom, i >> 4 & 15);
        }
    }

    @FunctionalInterface
    interface PlaceVisitor {
        void visit(int lx, int y, int lz);
    }

    // ---- the two carvers of the game, with the sines of 1.20.1 (their settings come from the game's data)

    private static final float PI = (float) Math.PI;

    private void cave(CaveWorldCarver cave, RandomSource random, ChunkPos chunk, ChunkPos from, CarverOutput output) {
        int longest = (cave.getRange() * 2 - 1) * 16;
        int count = cave.count().sample(random);
        for (int i = 0; i < count; i++) {
            double x = from.getBlockX(random.nextInt(16));
            double y = cave.y().sample(random, this.anchors);
            double z = from.getBlockZ(random.nextInt(16));
            double wide = cave.horizontalRadiusMultiplier().sample(random);
            double high = cave.verticalRadiusMultiplier().sample(random);
            double startHigh = cave.startVerticalRadiusMultiplier().sample(random);
            double floor = cave.floorLevel().sample(random);
            WorldCarver.CarveSkipChecker skip = (dx, dy, dz, wy) -> dy <= floor || dx * dx + dy * dy + dz * dz >= 1.0;
            int tunnels = 1;
            if (random.nextInt(4) == 0) {
                double flat = cave.roomVerticalRadiusMultiplier().sample(random);
                float size = 1.0F + random.nextFloat() * 6.0F;
                double radius = 1.5 + GameMath.sin(PI / 2.0F) * size;
                WorldCarver.carveEllipsoid(chunk, x + 1.0, y, z, radius, radius * flat, output, skip);
                tunnels += random.nextInt(4);
            }
            for (int t = 0; t < tunnels; t++) {
                float turn = random.nextFloat() * (PI * 2.0F);
                float pitch = (random.nextFloat() - 0.5F) / 4.0F;
                float thickness = cave.thickness().sample(random);
                if (cave.weirdThicknessBias() && random.nextInt(10) == 0) thickness *= random.nextFloat() * random.nextFloat() * 3.0F + 1.0F;
                int length = longest - random.nextInt(longest / 4);
                tunnel(chunk, random.nextLong(), x, y, z, wide, high, thickness, turn, pitch, 0, length, startHigh, output, skip);
            }
        }
    }

    private static void tunnel(ChunkPos chunk, long seed, double x, double y, double z, double wide, double high, float thickness, float turn, float pitch, int start,
            int length, double flat, CarverOutput output, WorldCarver.CarveSkipChecker skip) {
        RandomSource random = new LegacyRandomSource(seed);
        int fork = random.nextInt(length / 2) + length / 4;
        boolean steep = random.nextInt(6) == 0;
        float turning = 0.0F, pitching = 0.0F;
        for (int step = start; step < length; step++) {
            double radius = 1.5 + GameMath.sin(PI * step / length) * thickness;
            double radiusY = radius * flat;
            float along = GameMath.cos(pitch);
            x += GameMath.cos(turn) * along;
            y += GameMath.sin(pitch);
            z += GameMath.sin(turn) * along;
            pitch *= steep ? 0.92F : 0.7F;
            pitch += pitching * 0.1F;
            turn += turning * 0.1F;
            pitching *= 0.9F;
            turning *= 0.75F;
            pitching += (random.nextFloat() - random.nextFloat()) * random.nextFloat() * 2.0F;
            turning += (random.nextFloat() - random.nextFloat()) * random.nextFloat() * 4.0F;
            if (step == fork && thickness > 1.0F) {
                tunnel(chunk, random.nextLong(), x, y, z, wide, high, random.nextFloat() * 0.5F + 0.5F, turn - PI / 2.0F, pitch / 3.0F, step, length, 1.0, output, skip);
                tunnel(chunk, random.nextLong(), x, y, z, wide, high, random.nextFloat() * 0.5F + 0.5F, turn + PI / 2.0F, pitch / 3.0F, step, length, 1.0, output, skip);
                return;
            }
            if (random.nextInt(4) == 0) continue;
            if (!WorldCarver.canReach(chunk, x, z, step, length, thickness)) return;
            WorldCarver.carveEllipsoid(chunk, x, y, z, radius * wide, radiusY * high, output, skip);
        }
    }

    private void canyon(CanyonWorldCarver canyon, RandomSource random, ChunkPos chunk, ChunkPos from, CarverOutput output) {
        CanyonWorldCarver.Shape shape = canyon.shape();
        double x = from.getBlockX(random.nextInt(16));
        double y = canyon.y().sample(random, this.anchors);
        double z = from.getBlockZ(random.nextInt(16));
        float turn = random.nextFloat() * (PI * 2.0F);
        float pitch = canyon.verticalRotation().sample(random);
        double tall = shape.yScale().sample(random);
        float thickness = shape.thickness().sample(random);
        int length = (int) ((canyon.getRange() * 2 - 1) * 16 * shape.distanceFactor().sample(random));
        random = new LegacyRandomSource(random.nextLong());

        float[] widths = new float[this.anchors.height()];
        float width = 1.0F;
        for (int i = 0; i < widths.length; i++) {
            if (i == 0 || random.nextInt(shape.widthSmoothness()) == 0) width = 1.0F + random.nextFloat() * random.nextFloat();
            widths[i] = width * width;
        }
        int bottom = this.anchors.minY();
        WorldCarver.CarveSkipChecker skip = (dx, dy, dz, wy) -> (dx * dx + dz * dz) * widths[wy - bottom - 1] + dy * dy / 6.0 >= 1.0;

        float turning = 0.0F, pitching = 0.0F;
        for (int step = 0; step < length; step++) {
            double radius = 1.5 + GameMath.sin(step * PI / length) * thickness;
            double radiusY = radius * tall;
            radius *= shape.horizontalRadiusFactor().sample(random);
            float middle = 1.0F - Mth.abs(0.5F - (float) step / (float) length) * 2.0F;
            radiusY = (shape.verticalRadiusDefaultFactor() + shape.verticalRadiusCenterFactor() * middle) * radiusY * Mth.randomBetween(random, 0.75F, 1.0F);
            float along = GameMath.cos(pitch);
            x += GameMath.cos(turn) * along;
            y += GameMath.sin(pitch);
            z += GameMath.sin(turn) * along;
            pitch *= 0.7F;
            pitch += pitching * 0.05F;
            turn += turning * 0.05F;
            pitching *= 0.8F;
            turning *= 0.5F;
            pitching += (random.nextFloat() - random.nextFloat()) * random.nextFloat() * 2.0F;
            turning += (random.nextFloat() - random.nextFloat()) * random.nextFloat() * 4.0F;
            if (random.nextInt(4) == 0) continue;
            if (!WorldCarver.canReach(chunk, x, z, step, length, thickness)) return;
            WorldCarver.carveEllipsoid(chunk, x, y, z, radius, radiusY, output, skip);
        }
    }
}
