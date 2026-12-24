package me.cortex.voxy.client.core.rendering.hierachical;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.cortex.voxy.common.world.WorldEngine;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;

/** The bit that keeps the renderer from asking for finer sections where there are none (hasNothingFiner in node.glsl). */
class NodeStoreTest {
    private static final int REQUESTED = 1, NOTHING_FINER = 2;

    private static int flags(NodeStore store, int node) {
        long at = MemoryUtil.nmemAlloc(16);
        try {
            store.writeNode(at, node);
            return MemoryUtil.memGetInt(at + 8) >>> 24 & (REQUESTED | NOTHING_FINER);
        } finally {
            MemoryUtil.nmemFree(at);
        }
    }

    private static int leaf(NodeStore store, int level, int children) {
        int node = store.allocate();
        store.setNodePosition(node, WorldEngine.getWorldSectionId(level, 3, 1, -5));
        store.setNodeGeometry(node, 7);
        store.setNodeChildExistence(node, (byte) children);
        return node;
    }

    @Test
    void aLeafStoredCoarseIsNotAskedForMore() {
        NodeStore store = new NodeStore(1 << 10);
        for (int level = 1; level < WorldEngine.MAX_LOD_LAYER; level++) assertEquals(NOTHING_FINER, flags(store, leaf(store, level, 0)), "level " + level);
    }

    @Test
    void itIsAskedAgainOnceSomethingFinerWasStored() {
        NodeStore store = new NodeStore(1 << 10);
        int node = leaf(store, 1, 0);
        store.setNodeChildExistence(node, (byte) 0b1000_0000);
        assertEquals(0, flags(store, node));
        store.markRequestInFlight(node);
        assertEquals(REQUESTED, flags(store, node));
    }

    @Test
    void nodesWithFinerSectionsBlocksAndTopLevelNodesAreLeftAlone() {
        NodeStore store = new NodeStore(1 << 10);
        assertEquals(0, flags(store, leaf(store, 2, 0b11)));
        assertEquals(0, flags(store, leaf(store, 0, 0)));
        assertEquals(0, flags(store, leaf(store, WorldEngine.MAX_LOD_LAYER, 0)), "a top level node waits for its first child with a request");
        int inner = leaf(store, 1, 0);
        store.setChildPtr(inner, 5);
        assertEquals(0, flags(store, inner));
    }
}
