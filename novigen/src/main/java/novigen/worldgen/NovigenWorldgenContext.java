package novigen.worldgen;

import net.minecraft.world.level.WorldGenLevel;

/**
 * The chunk decoration the current thread is running: which level, which seed, which biome source. Code that other mods call back into without telling where it is
 * (Dynamic Trees' tree spacing and its shared random) reads it here, so what it answers depends on the world and the place and not on what was generated before.
 */
public final class NovigenWorldgenContext {
    private static final ThreadLocal<NovigenWorldgenContext> CURRENT = new ThreadLocal<>();

    public final WorldGenLevel level;
    public final long seed;
    public final NovigenBiomeSource biomes;

    private NovigenWorldgenContext(WorldGenLevel level, long seed, NovigenBiomeSource biomes) {
        this.level = level;
        this.seed = seed;
        this.biomes = biomes;
    }

    /** the decoration running on this thread, or null */
    public static NovigenWorldgenContext current() {
        return CURRENT.get();
    }

    /** starts a decoration on this thread and returns the one that was running, to be handed to {@link #end} */
    static NovigenWorldgenContext begin(WorldGenLevel level, NovigenBiomeSource biomes) {
        NovigenWorldgenContext before = CURRENT.get();
        CURRENT.set(new NovigenWorldgenContext(level, level.getSeed(), biomes));
        return before;
    }

    static void end(NovigenWorldgenContext before) {
        if (before == null) CURRENT.remove();
        else CURRENT.set(before);
    }

    /** a well mixed 64 bit value of the seed and a place */
    static long mix(long seed, int x, int z, long salt) {
        long h = seed * 0x9E3779B97F4A7C15L ^ x * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt;
        h ^= h >>> 32;
        h *= 0xD6E8FEB86659FD93L;
        h ^= h >>> 32;
        h *= 0xD6E8FEB86659FD93L;
        return h ^ h >>> 32;
    }

    /**
     * Puts the region's shared random ({@code level.getRandom()}) into a state that only depends on the seed and the place. A tree that asks it for its shape then
     * grows the same way whatever was placed in the chunk before it.
     */
    static void seedRandomAt(WorldGenLevel level, long seed, int x, int z) {
        if (level instanceof net.minecraft.server.level.WorldGenRegion) level.getRandom().setSeed(mix(seed, x, z, 0x7265676E72616E64L));
    }
}
