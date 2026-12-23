package me.cortex.voxy.common.world;

import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import me.cortex.voxy.common.world.other.Mapper;

/**
 * Keeps the levels of detail complete when they are not all written at once.
 *
 * <p>The renderer replaces a section by its finer children as soon as it has one, and takes the children that are missing for empty. That is right for LODs made from
 * whole chunks, which write every level. SeedGen stores far terrain only from the level it is seen with: when a player then visits one chunk of it, that chunk alone
 * exists in full detail and everything else around it in the coarser section would vanish. So before a finer section is written into a coarser one, all the finer ones
 * the coarser one shows are made from it, block for block as they looked before. Better data replaces them whenever it comes.
 */
public final class LodPyramid {
    /** one lock for a column of the coarsest sections: writers of blocks share it, only making the finer sections of one excludes them */
    private static final ReadWriteLock[] LOCKS = new ReadWriteLock[64];

    static {
        for (int i = 0; i < LOCKS.length; i++) LOCKS[i] = new ReentrantReadWriteLock();
    }

    private LodPyramid() {}

    /** the lock of everything above and below this section */
    static ReadWriteLock lockFor(int lvl, int x, int z) {
        int up = WorldEngine.MAX_LOD_LAYER - lvl;
        return LOCKS[((x >> up) * 31 + (z >> up)) & LOCKS.length - 1];
    }

    /** Before blocks are written into this section: makes it, and the ones beside it, from the coarser section that stood for them until now. */
    public static void prepare(WorldEngine engine, int lvl, int x, int y, int z) {
        int top = lvl;
        while (top < WorldEngine.MAX_LOD_LAYER && !declared(engine, top, x >> top - lvl, y >> top - lvl, z >> top - lvl)) top++;
        for (int at = top; at > lvl; at--) complete(engine, at, x >> at - lvl, y >> at - lvl, z >> at - lvl, true);
    }

    /**
     * {@link #prepare}, and the coarser section knows this one from now on: nobody else will make it while the caller writes it piece by piece.
     *
     * @return whether the coarser section did not know it yet; it has to be marked as changed once the blocks are there
     */
    public static boolean open(WorldEngine engine, int lvl, int x, int y, int z) {
        if (lvl >= WorldEngine.MAX_LOD_LAYER) return false;
        prepare(engine, lvl, x, y, z);
        WorldSection parent = engine.acquire(lvl + 1, x >> 1, y >> 1, z >> 1);
        var lock = lockFor(lvl, x, z).writeLock();
        lock.lock();
        try {
            return parent.addNonEmptyChild(WorldSection.getChildIndex(x, y, z));
        } finally {
            lock.unlock();
            parent.release();
        }
    }

    /**
     * The voxels next to one side of this section, when the section there does not exist in this level: taken from the coarser one that is shown in its place.
     *
     * @param side 0 -x, 1 +x, 2 -y, 3 +y, 4 -z, 5 +z
     * @param into gets 32 x 32 voxels from {@code offset} on: by y and z for the x sides, by z and x for the y sides, by y and x for the z sides
     * @return false when there is a section of this level, or nothing at all; {@code into} is left alone then
     */
    public static boolean borderFromCoarser(WorldEngine engine, int lvl, int x, int y, int z, int side, long[] into, int offset) {
        int step = (side & 1) == 0 ? -1 : 1;
        int axis = side >> 1;
        if (axis == 0) x += step;
        else if (axis == 1) y += step;
        else z += step;
        int up = 0;
        while (lvl + up < WorldEngine.MAX_LOD_LAYER && !declared(engine, lvl + up, x >> up, y >> up, z >> up)) up++;
        if (up == 0) return false;
        WorldSection coarse = engine.acquireIfExists(lvl + up, x >> up, y >> up, z >> up);
        if (coarse == null) return false;
        try {
            int layer = step < 0 ? 31 : 0;
            for (int i = 0; i < 32 * 32; i++) {
                int a = i & 31, b = i >> 5;
                int vx = axis == 0 ? layer : a, vy = axis == 1 ? layer : b, vz = axis == 2 ? layer : axis == 0 ? a : b;
                into[offset + i] = coarse.data[((y << 5 | vy) >> up & 31) << 10 | ((z << 5 | vz) >> up & 31) << 5 | (x << 5 | vx) >> up & 31];
            }
            return true;
        } finally {
            coarse.release();
        }
    }

    private static boolean declared(WorldEngine engine, int lvl, int x, int y, int z) {
        WorldSection parent = engine.acquireIfExists(lvl + 1, x >> 1, y >> 1, z >> 1);
        if (parent == null) return false;
        try {
            return (parent.getNonEmptyChildren() >> WorldSection.getChildIndex(x, y, z) & 1) != 0;
        } finally {
            parent.release();
        }
    }

    /** Makes the finer sections that are missing in one that has others already. */
    static void complete(WorldEngine engine, int lvl, int x, int y, int z) {
        complete(engine, lvl, x, y, z, false);
    }

    /** @param split also when the section has no finer ones at all yet, because it is about to get one */
    private static void complete(WorldEngine engine, int lvl, int x, int y, int z, boolean split) {
        WorldSection section = engine.acquireIfExists(lvl, x, y, z);
        if (section == null) return;
        try {
            if (missing(section, split) == 0) return;
            var lock = lockFor(lvl, x, z).writeLock();
            lock.lock();
            try {
                int missing = missing(section, split);
                if (missing == 0) return;
                for (int child = 0; child < 8; child++) {
                    if ((missing >> child & 1) != 0) make(engine, section, child);
                }
                engine.markDirty(section, WorldEngine.UPDATE_TYPE_CHILD_EXISTENCE_BIT | WorldEngine.UPDATE_TYPE_STAND_IN, 0);
            } finally {
                lock.unlock();
            }
        } finally {
            section.release();
        }
    }

    /** the finer sections that would show something and do not exist, by child index */
    private static int missing(WorldSection section, boolean split) {
        int children = section.getNonEmptyChildren() & 0xFF;
        if (children == 0xFF || children == 0 && !split) return 0;
        int missing = 0;
        for (int child = 0; child < 8; child++) {
            if ((children >> child & 1) == 0 && showsSomething(section.data, corner(child))) missing |= 1 << child;
        }
        return missing;
    }

    /** the index of the first of the 16 x 16 x 16 voxels a finer section covers */
    private static int corner(int child) {
        return (child & 1) << 4 | (child >> 1 & 1) << 9 | (child >> 2 & 1) << 14;
    }

    private static boolean showsSomething(long[] voxels, int corner) {
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                int row = corner | y << 10 | z << 5;
                for (int x = 0; x < 16; x++) {
                    if (!Mapper.isAir(voxels[row | x])) return true;
                }
            }
        }
        return false;
    }

    private static void make(WorldEngine engine, WorldSection from, int child) {
        WorldSection into = engine.acquire(from.lvl - 1, from.x << 1 | child & 1, from.y << 1 | child >> 2 & 1, from.z << 1 | child >> 1 & 1);
        try {
            int corner = corner(child);
            long[] coarse = from.data;
            long[] fine = into.data;
            int solid = 0;
            for (int y = 0; y < 32; y += 2) {
                for (int z = 0; z < 32; z += 2) {
                    int row = corner | y << 9 | z << 4;
                    int at = y << 10 | z << 5;
                    for (int x = 0; x < 16; x++, at += 2) {
                        long voxel = coarse[row | x];
                        fine[at] = fine[at + 1] = voxel;
                        if (!Mapper.isAir(voxel)) solid += 8;
                    }
                    System.arraycopy(fine, at - 32, fine, at, 32);
                }
                System.arraycopy(fine, y << 10, fine, y + 1 << 10, 1024);
            }
            if (into.lvl == 0) {
                into.addNonEmptyBlockCount(solid - into.getNonEmptyBlockCount());
                into.updateLvl0State();
            }
            from.addNonEmptyChild(child);
            engine.markDirty(into, WorldEngine.DEFAULT_UPDATE_FLAGS | WorldEngine.UPDATE_TYPE_STAND_IN, 0b111111);
        } finally {
            into.release();
        }
    }
}
