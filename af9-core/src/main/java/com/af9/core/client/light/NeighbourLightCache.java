package com.af9.core.client.light;

import com.af9.core.AF9Core;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Per chunk-build cache of the four per-position values Forge's {@code SmoothQuadLighter.computeLightingAt} reads for the 3x3x3 neighbourhood of every
 * block it lights (block state, light block, packed light colour, shade brightness).
 * <p>
 * With the Forge experimental light pipeline on, Embeddium lights every block through its own {@code SmoothQuadLighter}, which reads its
 * neighbourhood from the world afresh for each block: every position is read for up to 27 blocks. Inside one chunk build the world slice does
 * not change, so the values are computed once per position (by the same vanilla/Forge calls, with the same arguments) and then reused:
 * the lighting output is unchanged, only the repeated reads go away.
 * <p>
 * The cache is only active between Embeddium's per-build pipeline reset and the next one, for the lighter instance Embeddium owns
 * ({@link com.af9.core.mixin.client.EmbeddiumForgeLightPipelineMixin}); Forge's own lighters (block entities, moving blocks, ...) never
 * use it. Direct mapped over a 32x32x32 window: a build touches an 18 block span, so two live positions never share a slot; every hit
 * still compares the full position.
 * <p>
 * {@code -Daf9.forgeLightCache=false} turns it off; {@code -Daf9.forgeLightProfile=true} logs the time spent in computeLightingAt and the hit
 * rate every 10 seconds (for the on/off A/B).
 */
public final class NeighbourLightCache {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("af9.forgeLightCache", "true"));
    public static final boolean PROFILE = Boolean.getBoolean("af9.forgeLightProfile");

    /** implemented by the SmoothQuadLighter mixin */
    public interface Holder {
        void af9$beginBuild(BlockAndTintGetter level);
    }

    private static final int BITS = 5;
    private static final int MASK = (1 << BITS) - 1;
    private static final int SIZE = 1 << (BITS * 3);

    private final long[] keys = new long[SIZE];
    private final int[] gens = new int[SIZE];
    private final BlockState[] states = new BlockState[SIZE];
    private final int[] lightBlock = new int[SIZE];
    private final int[] lightColor = new int[SIZE];
    private final float[] shade = new float[SIZE];
    private int gen;
    private BlockAndTintGetter level;

    public void begin(BlockAndTintGetter level) {
        this.level = level;
        if (++this.gen == 0) {//wrapped: forget everything once
            Arrays.fill(this.gens, 0);
            Arrays.fill(this.states, null);
            this.gen = 1;
        }
    }

    private static int index(BlockPos pos) {
        return ((pos.getX() & MASK) << (BITS * 2)) | ((pos.getY() & MASK) << BITS) | (pos.getZ() & MASK);
    }

    /** slot of pos, filled by the calls Forge would make; -1 when the cache is not active for this level */
    private int slot(BlockAndTintGetter level, BlockPos pos) {
        if (level != this.level) return -1;
        int i = index(pos);
        long key = pos.asLong();
        if (this.gens[i] == this.gen && this.keys[i] == key) {
            if (PROFILE) HITS.increment();
            return i;
        }
        if (PROFILE) MISSES.increment();
        BlockState state = level.getBlockState(pos);
        this.states[i] = state;
        this.lightBlock[i] = state.getLightBlock(level, pos);
        this.lightColor[i] = LevelRenderer.getLightColor(level, state, pos);
        this.shade[i] = state.getShadeBrightness(level, pos);
        this.keys[i] = key;
        this.gens[i] = this.gen;
        return i;
    }

    public BlockState blockState(BlockAndTintGetter level, BlockPos pos) {
        int i = this.slot(level, pos);
        return i < 0 ? level.getBlockState(pos) : this.states[i];
    }

    //the remaining values are only taken from the cache for the state it holds at that position (always the case in computeLightingAt)
    public int lightBlock(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        int i = this.slot(level, pos);
        return i >= 0 && this.states[i] == state ? this.lightBlock[i] : state.getLightBlock(level, pos);
    }

    public int lightColor(BlockAndTintGetter level, BlockState state, BlockPos pos) {
        int i = this.slot(level, pos);
        return i >= 0 && this.states[i] == state ? this.lightColor[i] : LevelRenderer.getLightColor(level, state, pos);
    }

    public float shade(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        int i = this.slot(level, pos);
        return i >= 0 && this.states[i] == state ? this.shade[i] : state.getShadeBrightness(level, pos);
    }

    //---- profiling (-Daf9.forgeLightProfile=true) ----
    private static final LongAdder HITS = new LongAdder(), MISSES = new LongAdder(), NANOS = new LongAdder(), CALLS = new LongAdder();
    private static final AtomicLong LAST_LOG = new AtomicLong(System.nanoTime());

    public static void profile(long nanos) {
        NANOS.add(nanos);
        CALLS.increment();
        long now = System.nanoTime(), last = LAST_LOG.get();
        if (now - last > 10_000_000_000L && LAST_LOG.compareAndSet(last, now)) {
            long calls = CALLS.sumThenReset(), ns = NANOS.sumThenReset(), hits = HITS.sumThenReset(), misses = MISSES.sumThenReset();
            AF9Core.LOGGER.info("af9 forge light pipeline: {} blocks lit in 10 s, {} us total, {} ns per block, neighbourhood cache {} (hit rate {}%)",
                    calls, ns / 1000, calls == 0 ? 0 : ns / calls, ENABLED ? "on" : "off",
                    hits + misses == 0 ? 0 : Math.round(hits * 1000.0 / (hits + misses)) / 10.0);
        }
    }
}
