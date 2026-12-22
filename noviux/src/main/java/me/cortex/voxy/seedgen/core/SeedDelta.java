package me.cortex.voxy.seedgen.core;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What the decoration of one chunk changed, in the chunk itself and in its eight neighbours, against the bare ground. A real world writes these on top of each other
 * in whatever order its chunks happen to be generated; kept apart they do not depend on any order, and a chunk is the ground with the nine that reach it.
 */
final class SeedDelta {
    /** per chunk of the 3 x 3 (index {@code (dz + 1) * 3 + dx + 1}): the places, section index and position in the section packed as {@code section << 12 | y << 8 | z << 4 | x} */
    final int[][] places = new int[9][];
    final BlockState[][] states = new BlockState[9][];
    /** the places in world coordinates that have to be fitted to their neighbours, see {@link SeedCore} */
    final long[][] marks = new long[9][];

    /** reads what was written into the working copy of the chunk at {@code slot} */
    void read(int slot, SeedChunk chunk) {
        int count = 0;
        int[] places = null;
        BlockState[] states = null;
        SeedSection[] ground = chunk.ground.sections;
        for (int s = 0; s < ground.length; s++) {
            long[] bits = chunk.touched(s);
            if (bits == null) continue;
            var before = ground[s].getStates();
            var after = chunk.look(s).getStates();
            for (int word = 0; word < 64; word++) {
                long left = bits[word];
                while (left != 0L) {
                    int at = word << 6 | Long.numberOfTrailingZeros(left);
                    left &= left - 1L;
                    int x = at & 15, z = at >> 4 & 15, y = at >> 8;
                    BlockState now = after.get(x, y, z);
                    if (now == before.get(x, y, z)) continue;
                    if (places == null) {
                        places = new int[256];
                        states = new BlockState[256];
                    } else if (count == places.length) {
                        places = java.util.Arrays.copyOf(places, count * 2);
                        states = java.util.Arrays.copyOf(states, count * 2);
                    }
                    places[count] = s << 12 | at;
                    states[count++] = now;
                }
            }
        }
        if (count > 0) {
            this.places[slot] = java.util.Arrays.copyOf(places, count);
            this.states[slot] = java.util.Arrays.copyOf(states, count);
        }
        if (chunk.marks() != null) this.marks[slot] = chunk.marks().toLongArray();
    }

    /** a rough size in bytes */
    int weight() {
        int bytes = 250;
        for (int[] some : this.places) {
            if (some != null) bytes += some.length * 8 + 32;
        }
        for (long[] some : this.marks) {
            if (some != null) bytes += some.length * 8 + 16;
        }
        return bytes;
    }

    /**
     * Which of two blocks stays when the decorations of two chunks want the same place: wood over anything, solid blocks over leaves, leaves over plants, anything
     * over a block that was taken away. That is what comes out in a real world too, where trees grow through leaves and plants but not through trunks.
     */
    static int rank(BlockState state) {
        if (state.isAir()) return 0;
        Block block = state.getBlock();
        if (state.is(BlockTags.LOGS) || isBranch(block)) return 5;
        if (block instanceof LeavesBlock || state.is(BlockTags.LEAVES)) return 3;
        if (state.canBeReplaced()) return 1;
        return state.blocksMotion() ? 4 : 2;
    }

    private static final ClassValue<Boolean> BRANCHES = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                if (c.getName().equals("com.ferreusveritas.dynamictrees.block.branch.BranchBlock")) return true;
            }
            return false;
        }
    };

    /** the trunks and branches of Dynamic Trees, which carry no tag that tells them from planks */
    private static boolean isBranch(Block block) {
        return BRANCHES.get(block.getClass());
    }
}
