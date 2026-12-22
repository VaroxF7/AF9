package novigen.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import it.unimi.dsi.fastutil.objects.ObjectLists;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;

/**
 * The game's caves and ravines near the surface, for far terrain: the same carvers with the same seeds as {@code NoiseBasedChunkGenerator.applyCarvers}, so a ravine
 * runs through the LODs where it runs through the world. What a real chunk pays for and this does not: the carvers of the 289 chunks around are looked up once and
 * remembered, the noise of the chunk (which only decides whether a cave holds water) is made when a carver first asks for it, and nothing is carved deeper than asked.
 */
final class NovigenSurfaceCarvers {
    private static final int RANGE = 8;

    /** a carver that starts in a chunk, with its place in the biome's list (which seeds it) */
    private record Start(ConfiguredWorldCarver<?> carver, int index) {}

    private static final Start[] NONE = new Start[0];

    private final NovigenChunkGenerator generator;
    private final NoiseBasedChunkGenerator vanilla;
    private final NovigenBiomeSource biomes;
    private final long seed;
    private final RandomState randomState;
    private final RegistryAccess access;
    private final Aquifer.FluidPicker fluids;
    /** the different carver lists the world's biomes have (nearly always one) */
    private final List<List<ConfiguredWorldCarver<?>>> lists = new ArrayList<>();
    private final ConcurrentHashMap<Long, Start[]> starts = new ConcurrentHashMap<>();

    NovigenSurfaceCarvers(NovigenChunkGenerator generator, NoiseBasedChunkGenerator vanilla, NovigenBiomeSource biomes, long seed, RandomState randomState, RegistryAccess access) {
        this.generator = generator;
        this.vanilla = vanilla;
        this.biomes = biomes;
        this.seed = seed;
        this.randomState = randomState;
        this.access = access;
        NoiseGeneratorSettings settings = vanilla.generatorSettings().value();
        // NoiseBasedChunkGenerator.createFluidPicker
        Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
        Aquifer.FluidStatus sea = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
        int lavaBelow = Math.min(-54, settings.seaLevel());
        this.fluids = (x, y, z) -> y < lavaBelow ? lava : sea;
        for (Holder<Biome> biome : biomes.possibleBiomes()) {
            List<ConfiguredWorldCarver<?>> carvers = carversOf(biome);
            if (!this.lists.contains(carvers)) this.lists.add(carvers);
        }
    }

    boolean isFor(long seed, RandomState randomState) {
        return this.seed == seed && this.randomState == randomState;
    }

    private List<ConfiguredWorldCarver<?>> carversOf(Holder<Biome> biome) {
        List<ConfiguredWorldCarver<?>> carvers = new ArrayList<>();
        for (Holder<ConfiguredWorldCarver<?>> holder : this.generator.getBiomeGenerationSettings(biome).getCarvers(GenerationStep.Carving.AIR)) carvers.add(holder.value());
        return carvers;
    }

    private Start[] startsIn(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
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
            List<ConfiguredWorldCarver<?>> carvers = this.lists.get(i);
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
            Holder<Biome> biome = this.biomes.getNoiseBiome(chunkX << 2, 0, chunkZ << 2, this.randomState.sampler());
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

    /** runs the carvers that reach the chunk, from {@code fromY} up */
    void carve(ProtoChunk chunk, BiomeManager biomeManager, int fromY) {
        ChunkPos pos = chunk.getPos();
        CarvingMask mask = chunk.getOrCreateCarvingMask(GenerationStep.Carving.AIR);
        mask.setAdditionalMask((x, y, z) -> y < fromY); // the carvers leave out what is carved already
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        LazyAquifer aquifer = new LazyAquifer(chunk);
        CarvingContext context = new Context(chunk, aquifer);
        for (int dx = -RANGE; dx <= RANGE; dx++) {
            for (int dz = -RANGE; dz <= RANGE; dz++) {
                Start[] starts = this.startsIn(pos.x + dx, pos.z + dz);
                if (starts.length == 0) continue;
                ChunkPos from = new ChunkPos(pos.x + dx, pos.z + dz);
                for (Start start : starts) {
                    random.setLargeFeatureSeed(this.seed + start.index, from.x, from.z);
                    start.carver.isStartChunk(random); // draws from the random the carver goes on with
                    start.carver.carve(context, chunk, biomeManager::getBiome, random, aquifer, from, mask);
                }
            }
        }
    }

    private final class LazyAquifer implements Aquifer {
        private final ChunkAccess chunk;
        private NoiseChunk noise;

        LazyAquifer(ChunkAccess chunk) {
            this.chunk = chunk;
        }

        NoiseChunk noise() {
            if (this.noise == null) {
                Beardifier none = new Beardifier(ObjectLists.<Beardifier.Rigid>emptyList().iterator(), ObjectLists.<net.minecraft.world.level.levelgen.structure.pools.JigsawJunction>emptyList().iterator());
                this.noise = NoiseChunk.forChunk(this.chunk, randomState, none, vanilla.generatorSettings().value(), fluids, Blender.empty());
            }
            return this.noise;
        }

        @Override
        public BlockState computeSubstance(DensityFunction.FunctionContext context, double density) {
            return this.noise().aquifer().computeSubstance(context, density);
        }

        @Override
        public boolean shouldScheduleFluidUpdate() {
            return this.noise != null && this.noise.aquifer().shouldScheduleFluidUpdate();
        }
    }

    private final class Context extends CarvingContext {
        private final LazyAquifer aquifer;
        private CarvingContext whole;
        private final ChunkAccess chunk;

        Context(ChunkAccess chunk, LazyAquifer aquifer) {
            super(vanilla, access, chunk.getHeightAccessorForGeneration(), null, randomState, vanilla.generatorSettings().value().surfaceRule());
            this.aquifer = aquifer;
            this.chunk = chunk;
        }

        @Override
        @Deprecated
        public Optional<BlockState> topMaterial(Function<BlockPos, Holder<Biome>> biomeAt, ChunkAccess access, BlockPos pos, boolean hasFluid) {
            if (this.whole == null) {
                this.whole = new CarvingContext(vanilla, this.registryAccess(), this.chunk.getHeightAccessorForGeneration(), this.aquifer.noise(), randomState,
                        vanilla.generatorSettings().value().surfaceRule());
            }
            return this.whole.topMaterial(biomeAt, access, pos, hasFluid);
        }
    }
}
