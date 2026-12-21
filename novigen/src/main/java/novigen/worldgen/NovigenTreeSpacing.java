package novigen.worldgen;

import com.ferreusveritas.dynamictrees.api.worldgen.PoissonDiscProvider;
import com.ferreusveritas.dynamictrees.api.worldgen.RadiusCoordinator;
import com.ferreusveritas.dynamictrees.event.PoissonDiscProviderCreateEvent;
import com.ferreusveritas.dynamictrees.systems.poissondisc.LevelPoissonDiscProvider;
import com.ferreusveritas.dynamictrees.systems.poissondisc.PoissonDisc;
import com.ferreusveritas.dynamictrees.systems.poissondisc.PoissonDiscChunkSet;
import com.ferreusveritas.dynamictrees.util.RandomXOR;
import com.ferreusveritas.dynamictrees.worldgen.BiomeDatabase;
import com.ferreusveritas.dynamictrees.worldgen.BiomeDatabases;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraftforge.common.MinecraftForge;
import org.slf4j.Logger;

/**
 * Makes the trees of Dynamic Trees a function of the world seed and the place.
 *
 * <p>As shipped, Dynamic Trees spaces its trees with discs that are solved chunk by chunk in whatever order the chunks happen to be generated, each chunk around the
 * discs of the neighbours that exist already, and picks species with one random shared by the whole game. Two worlds with the same seed get different forests, and
 * far terrain drawn from the seed can never show the trees the real chunks will get. Here both parts are replaced through the mod's own hooks (its
 * {@link PoissonDiscProviderCreateEvent}) and one random object, in Novigen worlds only:
 * <ul>
 *   <li>the chunks are coloured in a 2 x 2 pattern and every chunk solves its discs around those of its neighbours of a lower colour only, by Dynamic Trees' own
 *       solver. The answer never depends on what was generated before, and neighbouring chunks still respect each other;</li>
 *   <li>the shared random restarts from the seed and the position at every tree.</li>
 * </ul>
 * The look of a forest (spacing, density, species) stays Dynamic Trees' own. Discs saved with chunks of older worlds are respected.
 */
final class NovigenTreeSpacing implements PoissonDiscProvider {
    private static final Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final PerlinSimplexNoise DENSITY = new PerlinSimplexNoise(new WorldgenRandom(new LegacyRandomSource(96L)), List.of(1));
    private static final int MAX_KNOWN = 1 << 17;

    private final ResourceLocation dimension;
    private final long seed;
    private final NovigenBiomeSource biomes;
    private final ConcurrentHashMap<Long, byte[]> solved = new ConcurrentHashMap<>();
    /** the discs that came with chunks loaded from disk */
    private final ConcurrentHashMap<Long, byte[]> saved = new ConcurrentHashMap<>();
    /** Dynamic Trees keeps one provider per dimension name; far terrain of a server with another seed gets its own discs */
    private final ConcurrentHashMap<Long, NovigenTreeSpacing> otherSeeds = new ConcurrentHashMap<>();

    private NovigenTreeSpacing(ResourceLocation dimension, long seed, NovigenBiomeSource biomes) {
        this.dimension = dimension;
        this.seed = seed;
        this.biomes = biomes;
    }

    /** hooks into Dynamic Trees; called once, only when the mod is installed */
    static void install() {
        MinecraftForge.EVENT_BUS.addListener(NovigenTreeSpacing::onCreate);
        try {
            Field field = com.ferreusveritas.dynamictrees.worldgen.DynamicTreeFeature.class.getDeclaredField("RANDOM");
            Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            unsafe.ensureClassInitialized(com.ferreusveritas.dynamictrees.worldgen.DynamicTreeFeature.class);
            unsafe.putObjectVolatile(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field), new PlacedRandom());
            LOGGER.info("Novigen: Dynamic Trees grows from the world seed (same seed, same forests)");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            LOGGER.warn("Novigen: Dynamic Trees keeps its own random ({}), its species can differ between two worlds of one seed", e.toString());
        }
    }

    private static void onCreate(PoissonDiscProviderCreateEvent event) {
        LevelAccessor accessor = event.getLevel();
        ServerLevel level = accessor instanceof ServerLevelAccessor server ? server.getLevel() : null;
        if (level == null || !(level.getChunkSource().getGenerator() instanceof NovigenChunkGenerator generator)) return;
        event.setPoissonDiscProvider(new NovigenTreeSpacing(level.dimension().location(), level.getSeed(), generator.getNovigenBiomeSource()));
    }

    /**
     * Looks every biome up once on one thread: Dynamic Trees fills its table of biomes at the first lookup of each, in a map that is not made for several threads.
     */
    static void warmUp(NovigenBiomeSource biomes, ResourceLocation dimension) {
        BiomeDatabase database = BiomeDatabases.getDimensionalOrDefault(dimension);
        synchronized (NovigenTreeSpacing.class) {
            for (Holder<Biome> biome : biomes.possibleBiomes()) {
                database.getEntry(biome);
                BiomeDatabases.getDefault().getEntry(biome);
            }
        }
    }

    // ---- the discs

    private static int colour(int chunkX, int chunkZ) {
        return (chunkX & 1) | (chunkZ & 1) << 1;
    }

    /** the provider for the seed of the world this thread is generating */
    private NovigenTreeSpacing ofCurrentWorld() {
        NovigenWorldgenContext context = NovigenWorldgenContext.current();
        if (context == null || context.seed == this.seed) return this;
        return this.otherSeeds.computeIfAbsent(context.seed, s -> new NovigenTreeSpacing(this.dimension, s, context.biomes));
    }

    private byte[] discs(int chunkX, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
        byte[] known = this.saved.get(key);
        if (known == null) known = this.solved.get(key);
        if (known != null) return known;
        byte[] made = this.solve(chunkX, chunkZ);
        if (this.solved.size() > MAX_KNOWN) this.solved.clear(); // they are only a cache
        this.solved.put(key, made);
        return made;
    }

    private byte[] solve(int chunkX, int chunkZ) {
        int colour = colour(chunkX, chunkZ);
        LevelPoissonDiscProvider solver = new LevelPoissonDiscProvider(new Radii()).setSeed(NovigenWorldgenContext.mix(this.seed, chunkX, chunkZ, 0x6469736373L));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (colour(chunkX + dx, chunkZ + dz) < colour) {
                    solver.setChunkPoissonData(chunkX + dx, 0, chunkZ + dz, this.discs(chunkX + dx, chunkZ + dz));
                }
            }
        }
        solver.getPoissonDiscs(chunkX, 0, chunkZ);
        return solver.getChunkPoissonData(chunkX, 0, chunkZ).clone();
    }

    @Override
    public List<PoissonDisc> getPoissonDiscs(int chunkX, int chunkY, int chunkZ) {
        return new PoissonDiscChunkSet(this.ofCurrentWorld().discs(chunkX, chunkZ)).getDiscs(new ArrayList<>(16), chunkX, chunkZ);
    }

    @Override
    public byte[] getChunkPoissonData(int chunkX, int chunkY, int chunkZ) {
        long key = ChunkPos.asLong(chunkX, chunkZ);
        byte[] known = this.saved.get(key);
        if (known == null) known = this.solved.get(key);
        return known == null ? new byte[16] : known.clone();
    }

    @Override
    public void setChunkPoissonData(int chunkX, int chunkY, int chunkZ, byte[] circleData) {
        if (circleData == null || circleData.length != 16) return;
        for (byte b : circleData) {
            if (b != 0) {
                this.saved.put(ChunkPos.asLong(chunkX, chunkZ), circleData.clone());
                return;
            }
        }
        // no disc saved: the chunk had none yet, its discs follow from the seed
    }

    @Override
    public void unloadChunkPoissonData(int chunkX, int chunkY, int chunkZ) {
        this.saved.remove(ChunkPos.asLong(chunkX, chunkZ));
    }

    /** The disc radius at a place, by Dynamic Trees' own rule ({@code BiomeRadiusCoordinator}), with the biome asked from the generator and a random that belongs to the place. */
    private final class Radii implements RadiusCoordinator {
        private Function<Integer, Integer> passes;
        private int pass;

        private Holder<Biome> biome(int x, int z) {
            return NovigenTreeSpacing.this.biomes.getBiomeAtBlock(x >> 2 << 2, z >> 2 << 2);
        }

        @Override
        public int getRadiusAtCoords(int x, int z) {
            int fixed = this.passes.apply(this.pass);
            if (fixed >= 2 && fixed <= 8) return fixed;
            double noise = (DENSITY.getValue(x / 128.0, z / 128.0, false) + 1.0) / 2.0;
            double density = BiomeDatabases.getDimensionalOrDefault(NovigenTreeSpacing.this.dimension).getDensitySelector(this.biome(x + 8, z + 8))
                    .getDensity(new LegacyRandomSource(NovigenWorldgenContext.mix(NovigenTreeSpacing.this.seed, x, z, 0x64656E73L)), noise);
            double size = (1.0 - density) * 9.0;
            int shake = x * 674365771 ^ z * 254326997;
            shake >>= 4;
            return Mth.clamp((int) size, 2 + (shake & 0x3) % 3, 8 - (shake & 0xc) % 3);
        }

        @Override
        public boolean runPass(int chunkX, int chunkZ, int pass) {
            this.pass = pass;
            if (pass == 0) {
                this.passes = BiomeDatabases.getDimensionalOrDefault(NovigenTreeSpacing.this.dimension).getMultipass(this.biome((chunkX << 4) + 8, (chunkZ << 4) + 8));
            }
            return this.passes.apply(pass) >= 0;
        }
    }

    // ---- the random

    /** Dynamic Trees' shared random with a state per thread that starts anew at every tree. */
    private static final class PlacedRandom extends RandomXOR {
        private static final long MULTIPLIER = 0x5DEECE66DL;
        private static final long MASK = (1L << 48) - 1;
        // not a field initialiser: the parent's constructor may already ask for numbers
        private static final ThreadLocal<long[]> STATE = ThreadLocal.withInitial(() -> new long[] {MULTIPLIER});

        @Override
        public void setXOR(BlockPos pos) {
            NovigenWorldgenContext context = NovigenWorldgenContext.current();
            long seed = context == null ? 0L : context.seed;
            STATE.get()[0] = NovigenWorldgenContext.mix(seed, pos.getX(), pos.getZ(), 0x74726565L) & MASK;
            if (context != null) NovigenWorldgenContext.seedRandomAt(context.level, seed, pos.getX(), pos.getZ());
        }

        @Override
        public int next(int bits) {
            long[] state = STATE.get();
            state[0] = state[0] * MULTIPLIER + 11L & MASK;
            return (int) (state[0] >> 48 - bits);
        }
    }
}
