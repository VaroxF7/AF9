package me.cortex.voxy.seedgen.core;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sky and block light of a whole tile, worked out in one go over the tile's 8 x 8 chunks and the ring of chunks around them: light reaches 15 blocks, so with a ring
 * of 16 every block of the tile gets exactly the light the game would give it. The rules are the game's: 15 straight down through what lets sky light pass, one level
 * lost per block, more in leaves and water, nothing through solid blocks and through the closed faces of slabs and stairs.
 *
 * <p>The volume is kept between tiles; one per thread.
 */
final class SeedLighting {
    /** blocks along one side: ten chunks */
    static final int SIDE = 160;
    static final int LAYER = SIDE * SIDE;
    /** in a block's properties: how much light it takes (0..15), how much it gives (0..15), and which of its faces let none through (a bit per {@link Direction}) */
    private static final int GIVES_SHIFT = 4;
    private static final int FACES_SHIFT = 8;
    /** a solid block that gives no light */
    static final short SOLID = 15;

    private static volatile int[] known = new int[1 << 15];

    private short[] blocks = new short[0];
    private byte[] sky = new byte[0];
    private byte[] glow = new byte[0];
    private int layers;
    private boolean anyGlow;
    private final int[][] queues = new int[16][1024];
    private final int[] queued = new int[16];

    /** the properties of a state, see {@link #GIVES_SHIFT}; looked up once per state */
    static short properties(BlockState state) {
        int id = Block.getId(state);
        int[] table = known;
        if (id >= table.length) table = grow(id);
        int found = table[id];
        if (found == 0) table[id] = found = 1 << 16 | measure(state);
        return (short) found;
    }

    private static synchronized int[] grow(int id) {
        if (id >= known.length) known = Arrays.copyOf(known, Math.max(known.length * 2, id + 1));
        return known;
    }

    private static int measure(BlockState state) {
        if (state.isAir()) return 0;
        int takes = Math.min(15, Math.max(0, state.getLightBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
        int gives = Math.min(15, Math.max(0, state.getLightEmission(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)));
        int faces = 0;
        if (takes < 15 && state.canOcclude() && state.useShapeForLightOcclusion()) {
            for (Direction side : Direction.values()) {
                if (Block.isShapeFullBlock(state.getFaceOcclusionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, side))) faces |= 1 << side.ordinal();
            }
        }
        return takes | gives << GIVES_SHIFT | faces << FACES_SHIFT;
    }

    /** starts a new tile: {@code layers} blocks high, all air */
    void begin(int layers) {
        int volume = layers * LAYER;
        this.layers = layers;
        this.anyGlow = false;
        if (this.blocks.length < volume) {
            this.blocks = new short[volume];
            this.sky = new byte[volume];
            this.glow = new byte[volume];
        } else {
            Arrays.fill(this.blocks, 0, volume, (short) 0);
        }
    }

    /** one chunk section of blocks with the same properties */
    void fill(int x, int layer, int z, short properties) {
        for (int y = layer; y < layer + 16; y++) {
            int at = y * LAYER + z * SIDE + x;
            for (int row = 0; row < 16; row++, at += SIDE) Arrays.fill(this.blocks, at, at + 16, properties);
        }
        this.anyGlow |= (properties >> GIVES_SHIFT & 15) != 0;
    }

    /** the array blocks are written to, index {@code layer * LAYER + z * SIDE + x} */
    short[] blocks() {
        return this.blocks;
    }

    /** a block that gives light was written */
    void sawGlow() {
        this.anyGlow = true;
    }

    static boolean gives(short properties) {
        return (properties >> GIVES_SHIFT & 15) != 0;
    }

    /** the light of the block, block light in the high four bits and sky light in the low ones, as Voxy keeps it */
    byte at(int index) {
        return this.anyGlow ? (byte) (this.glow[index] << 4 | this.sky[index]) : this.sky[index];
    }

    void compute(boolean hasSky) {
        int volume = this.layers * LAYER;
        if (hasSky) this.computeSky();
        else Arrays.fill(this.sky, 0, volume, (byte) 0);
        if (this.anyGlow) this.computeGlow(volume);
    }

    private void computeSky() {
        short[] blocks = this.blocks;
        byte[] sky = this.sky;
        // straight down, layer by layer
        int above = -1;
        for (int y = this.layers - 1; y >= 0; y--) {
            int from = y * LAYER;
            if (above < 0) {
                for (int i = 0; i < LAYER; i++) {
                    int takes = blocks[from + i] & 15;
                    sky[from + i] = (byte) (takes == 0 ? 15 : Math.max(0, 15 - takes));
                }
            } else {
                for (int i = 0; i < LAYER; i++) {
                    int light = sky[above + i];
                    int block = blocks[from + i];
                    if (light != 0 && !(light == 15 && block == 0 && blocks[above + i] >> FACES_SHIFT == 0)) {
                        int takes = block & 15;
                        if (closed(blocks[above + i], block, Direction.DOWN.ordinal(), Direction.UP.ordinal())) light = 0;
                        else if (light != 15 || takes != 0) light = Math.max(0, light - Math.max(1, takes));
                    }
                    sky[from + i] = (byte) light;
                }
            }
            above = from;
        }
        // and sideways, from every block that is brighter than what a neighbour gets from above
        Arrays.fill(this.queued, 0);
        for (int y = 0; y < this.layers; y++) {
            for (int z = 0; z < SIDE; z++) {
                int row = (y * SIDE + z) * SIDE;
                for (int x = 0; x < SIDE; x++) {
                    int at = row + x;
                    int light = sky[at];
                    if (light < 2) continue;
                    int below = light - 1;
                    if (x > 0 && sky[at - 1] < below && (blocks[at - 1] & 15) < light
                            || x < SIDE - 1 && sky[at + 1] < below && (blocks[at + 1] & 15) < light
                            || z > 0 && sky[at - SIDE] < below && (blocks[at - SIDE] & 15) < light
                            || z < SIDE - 1 && sky[at + SIDE] < below && (blocks[at + SIDE] & 15) < light) {
                        this.queue(light, at);
                    }
                }
            }
        }
        this.spread(sky);
    }

    private void computeGlow(int volume) {
        Arrays.fill(this.glow, 0, volume, (byte) 0);
        Arrays.fill(this.queued, 0);
        for (int at = 0; at < volume; at++) {
            int gives = this.blocks[at] >> GIVES_SHIFT & 15;
            if (gives == 0) continue;
            this.glow[at] = (byte) gives;
            if (gives > 1) this.queue(gives, at);
        }
        this.spread(this.glow);
    }

    /** whether no light passes from a block to the one on its {@code side}, whose side {@code back} faces it */
    private static boolean closed(int from, int to, int side, int back) {
        return (from >> FACES_SHIFT & 1 << side | to >> FACES_SHIFT & 1 << back) != 0;
    }

    private void queue(int light, int at) {
        int[] queue = this.queues[light];
        int size = this.queued[light]++;
        if (size == queue.length) this.queues[light] = queue = Arrays.copyOf(queue, size * 2);
        queue[size] = at;
    }

    /** from the brightest blocks to the dimmest, so every block gets its final light the first time it is reached with it */
    private void spread(byte[] light) {
        int volume = this.layers * LAYER;
        for (int level = 15; level > 1; level--) {
            for (int i = 0; i < this.queued[level]; i++) {
                int at = this.queues[level][i];
                if (light[at] != level) continue;
                int x = at % SIDE;
                int z = at / SIDE % SIDE;
                if (at >= LAYER) this.reach(light, at, at - LAYER, level, 0, 1);
                if (at < volume - LAYER) this.reach(light, at, at + LAYER, level, 1, 0);
                if (z > 0) this.reach(light, at, at - SIDE, level, 2, 3);
                if (z < SIDE - 1) this.reach(light, at, at + SIDE, level, 3, 2);
                if (x > 0) this.reach(light, at, at - 1, level, 4, 5);
                if (x < SIDE - 1) this.reach(light, at, at + 1, level, 5, 4);
            }
        }
    }

    private void reach(byte[] light, int from, int to, int level, int side, int back) {
        int block = this.blocks[to];
        int left = level - Math.max(1, block & 15);
        if (left <= light[to] || closed(this.blocks[from], block, side, back)) return;
        light[to] = (byte) left;
        if (left > 1) this.queue(left, to);
    }
}
