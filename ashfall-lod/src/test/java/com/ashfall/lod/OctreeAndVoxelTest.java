package com.ashfall.lod;

import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OctreeAndVoxelTest {

    @Test
    void packedVoxelRoundTripAllFields() {
        int fluidFlags = PackedVoxel.FLUID_IS_FLUID | PackedVoxel.FLUID_IS_FALLING
                | (5 << PackedVoxel.FLUID_FLOW_SHIFT) | PackedVoxel.FLUID_IS_WATER;
        int faceMask = PackedVoxel.FACE_UP | PackedVoxel.FACE_EAST | PackedVoxel.FACE_WEST;
        int matFlags = PackedVoxel.MAT_TRANSLUCENT | PackedVoxel.MAT_TINTABLE | PackedVoxel.MAT_DOUBLE_SIDED;

        long v = PackedVoxel.pack(43210, 2047, 11, 14, fluidFlags, faceMask, matFlags, 199);

        assertFalse(PackedVoxel.isAir(v));
        assertEquals(43210, PackedVoxel.modelId(v));
        assertEquals(2047, PackedVoxel.biomeId(v));
        assertEquals(11, PackedVoxel.blockLight(v));
        assertEquals(14, PackedVoxel.skyLight(v));
        assertEquals(fluidFlags, PackedVoxel.fluidFlags(v));
        assertTrue(PackedVoxel.isFluid(v));
        assertTrue(PackedVoxel.isFallingFluid(v));
        assertEquals(5, PackedVoxel.fluidFlowLevel(v));
        assertEquals(faceMask, PackedVoxel.faceMask(v));
        assertEquals(matFlags, PackedVoxel.materialFlags(v));
        assertEquals(199, PackedVoxel.metadata(v));

        assertTrue(PackedVoxel.isAir(PackedVoxel.pack(0, 12, 15, 15, 0, 0x3F, 1, 0)));
    }

    @Test
    void sectionKeySupportsNegativeCoordsAnd512ChunkReach() {
        for (int lvl = SectionKey.LEVEL_MIN; lvl <= SectionKey.LEVEL_MAX; lvl++) {
            long key = SectionKey.pack(lvl, -1234, -17, 5678);
            assertEquals(lvl, SectionKey.level(key));
            assertEquals(-1234, SectionKey.x(key));
            assertEquals(-17, SectionKey.y(key));
            assertEquals(5678, SectionKey.z(key));
        }

        // Verify L4 span: 32 voxels * 16 blocks = 512 blocks = 32 chunks per section -> 16 sections = 512 chunks!
        assertEquals(1, SectionKey.voxelSizeBlocks(0));
        assertEquals(16, SectionKey.voxelSizeBlocks(4));
        assertEquals(512, SectionKey.sectionSpanBlocks(4));
        assertEquals(512 * 16, 16 * SectionKey.sectionSpanBlocks(4)); // 8192 blocks = 512 chunks

        // Parent / child symmetry for negative coordinates
        long child = SectionKey.pack(0, -1, -2, 3);
        long parent = SectionKey.parent(child);
        assertEquals(1, SectionKey.level(parent));
        assertEquals(-1, SectionKey.x(parent));
        assertEquals(-1, SectionKey.y(parent));
        assertEquals(1, SectionKey.z(parent));
        assertEquals(child, SectionKey.child(parent, 1, 0, 1));
    }

    @Test
    void octreeMipPropagationReachesAllFiveLevels() {
        LodOctree octree = new LodOctree();
        long stone = PackedVoxel.packOpaque(10, 3, 2, 15);
        long grass = PackedVoxel.packOpaque(11, 4, 0, 15);

        // Fill a 16x16x16 solid stone block at L0 (0..15, 0..15, 0..15) with grass cap on y=15
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                for (int y = 0; y < 15; y++) {
                    octree.setBlockAndPropagate(x, y, z, stone);
                }
                Set<Long> mods = octree.setBlockAndPropagate(x, 15, z, grass);
                assertFalse(mods.isEmpty());
            }
        }

        // Every level L0..L4 must now have non-empty propagated voxels!
        for (int lvl = 0; lvl <= SectionKey.LEVEL_MAX; lvl++) {
            long key = SectionKey.pack(lvl, 0, 0, 0);
            VoxelSection sec = octree.getSection(key);
            assertNotNull(sec, "Expected propagated section at L" + lvl);
            assertFalse(sec.isEmpty(), "Expected non-empty voxels at L" + lvl);
        }

        // At L4 (1 voxel = 16 blocks), our 16x16x16 cube maps cleanly to local (0,0,0)
        VoxelSection l4 = octree.getSection(SectionKey.pack(4, 0, 0, 0));
        long rootVoxel = l4.get(0, 0, 0);
        assertFalse(PackedVoxel.isAir(rootVoxel));
        assertEquals(15, PackedVoxel.skyLight(rootVoxel));
        assertEquals(2, PackedVoxel.blockLight(rootVoxel));

        // Verify cross-section neighbor lookup
        long l0NegX = SectionKey.pack(0, -1, 0, 0);
        VoxelSection neighbor = octree.getOrCreateSection(l0NegX);
        neighbor.set(31, 5, 5, grass);
        assertEquals(grass, octree.getNeighborVoxel(SectionKey.pack(0, 0, 0, 0), -1, 5, 5));
    }
}
