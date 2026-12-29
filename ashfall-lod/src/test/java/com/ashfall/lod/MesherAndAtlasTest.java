package com.ashfall.lod;

import com.ashfall.lod.client.ModelAtlasBakery;
import com.ashfall.lod.core.LodOctree;
import com.ashfall.lod.core.Meshlet;
import com.ashfall.lod.core.MortonCode;
import com.ashfall.lod.core.PackedQuad;
import com.ashfall.lod.core.PackedVoxel;
import com.ashfall.lod.core.ParallelGreedyMesher;
import com.ashfall.lod.core.SectionKey;
import com.ashfall.lod.core.VoxelSection;
import com.ashfall.lod.core.WaterTintMap;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class MesherAndAtlasTest {

    @Test
    void packedQuadFitsInExactly8BytesAndRoundTrips() {
        assertEquals(8, PackedQuad.BYTES);
        long q = PackedQuad.pack(31, 17, 4, PackedQuad.FACE_EAST, 32, 19, 65000, 12, 15, 777, PackedQuad.LAYER_TRANSLUCENT);

        assertEquals(31, PackedQuad.x(q));
        assertEquals(17, PackedQuad.y(q));
        assertEquals(4, PackedQuad.z(q));
        assertEquals(PackedQuad.FACE_EAST, PackedQuad.face(q));
        assertEquals(32, PackedQuad.width(q));
        assertEquals(19, PackedQuad.height(q));
        assertEquals(65000, PackedQuad.modelId(q));
        assertEquals(12, PackedQuad.blockLight(q));
        assertEquals(15, PackedQuad.skyLight(q));
        assertEquals(777, PackedQuad.biomeTintId(q));
        assertEquals(PackedQuad.LAYER_TRANSLUCENT, PackedQuad.renderLayer(q));
    }

    @Test
    void mortonCodeIsBijectiveOverSectionCoords() {
        for (int x = 0; x < 32; x += 5) {
            for (int y = 0; y < 32; y += 7) {
                for (int z = 0; z < 32; z += 3) {
                    int m = MortonCode.encode3D(x, y, z);
                    assertEquals(x, MortonCode.decodeX(m));
                    assertEquals(y, MortonCode.decodeY(m));
                    assertEquals(z, MortonCode.decodeZ(m));
                }
            }
        }
    }

    @Test
    void greedyMesherCompressesSolidSlabAndPreservesFallingFluidSideFaces() {
        LodOctree octree = new LodOctree();
        long key = SectionKey.pack(0, 0, 0, 0);
        VoxelSection sec = octree.getOrCreateSection(key);

        // Full 32x1x32 opaque stone slab at y = 0 -> should greedy-merge into exactly 6 quads!
        long stone = PackedVoxel.packOpaque(1, 0, 0, 15);
        sec.fillBox(0, 0, 0, 31, 0, 31, stone);

        try (ParallelGreedyMesher mesher = new ParallelGreedyMesher(2, 32, true)) {
            ParallelGreedyMesher.MeshResult slabRes = mesher.meshSection(octree, key);
            assertEquals(6, slabRes.totalQuads(), "32x1x32 slab must greedy-merge to 6 quads");
            assertEquals(1, slabRes.meshlets().size());

            Meshlet m = slabRes.meshlets().getFirst();
            ByteBuffer gpuBuf = ByteBuffer.allocate(Meshlet.GPU_DESC_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            m.writeGpuDescriptor(gpuBuf, 0, 0);
            assertEquals(Meshlet.GPU_DESC_BYTES, gpuBuf.position());

            // Now add a falling waterfall column adjacent to still water -> side faces MUST be preserved!
            long stillWater = PackedVoxel.packFluid(2, 1, 0, 15, true, false, 0);
            long fallingWater = PackedVoxel.packFluid(2, 1, 0, 15, true, true, 0);
            sec.fillBox(10, 5, 10, 10, 15, 10, fallingWater);
            sec.fillBox(11, 5, 10, 11, 15, 10, stillWater);

            ParallelGreedyMesher.MeshResult fluidRes = mesher.meshSection(octree, key);
            boolean foundFallingSideFace = fluidRes.meshlets().stream()
                    .filter(ml -> ml.renderLayer() == PackedQuad.LAYER_TRANSLUCENT)
                    .flatMapToLong(ml -> java.util.Arrays.stream(ml.quads()))
                    .anyMatch(q -> PackedQuad.face(q) == PackedQuad.FACE_EAST && PackedQuad.x(q) == 10);
            assertTrue(foundFallingSideFace, "Falling fluid must preserve vertical side face next to still fluid");
        }
    }

    @Test
    void mesherRespects16And32QuadMeshletLimits() {
        LodOctree octree = new LodOctree();
        long key = SectionKey.pack(0, 0, 0, 0);
        VoxelSection sec = octree.getOrCreateSection(key);
        // Checkerboard of distinct models so greedy merging cannot collapse them -> > 40 quads
        for (int z = 0; z < 8; z++) {
            for (int x = 0; x < 8; x++) {
                sec.set(x * 2, 0, z * 2, PackedVoxel.packOpaque(1 + ((x + z) & 1), 0, 0, 15));
            }
        }
        try (ParallelGreedyMesher mesher16 = new ParallelGreedyMesher(2, 16, true);
             ParallelGreedyMesher mesher32 = new ParallelGreedyMesher(2, 32, true)) {
            var r16 = mesher16.meshSection(octree, key);
            var r32 = mesher32.meshSection(octree, key);
            assertTrue(r16.totalQuads() > 32);
            assertEquals(r16.totalQuads(), r32.totalQuads());
            assertTrue(r16.meshlets().stream().allMatch(m -> m.quadCount() <= 16));
            assertTrue(r32.meshlets().stream().allMatch(m -> m.quadCount() <= 32));
            assertTrue(r16.meshlets().size() >= r32.meshlets().size());
        }
    }

    @Test
    void waterTintMapWrapsToroidallyAndRecentersIncrementally() {
        WaterTintMap map = new WaterTintMap(32, 16);
        WaterTintMap.TintSampler sampler = new WaterTintMap.TintSampler() {
            @Override public int sampleWaterRgb(int x, int z) { return ((x & 0xFF) << 16) | (z & 0xFF); }
            @Override public int sampleFoliageRgb(int x, int z) { return 0x0022AA33; }
        };

        int initialUpdated = map.recenter(0, 0, sampler);
        assertEquals(32 * 32, initialUpdated);
        map.clearDirty();

        // Moving 1 cell east should update only a 1-cell strip (32 cells), not all 1024!
        int stripUpdated = map.recenter(16, 0, sampler);
        assertEquals(32, stripUpdated);
        assertTrue(map.isDirty());
        assertEquals(0xFF000000 | 0x0022AA33, map.getFoliageTintAtWorld(16, 0));
    }

    @Test
    void modelAtlasBakeryAppliesLeafHoleFillAndGeneratesMipChain() {
        ModelAtlasBakery bakery = new ModelAtlasBakery(16, true);
        int[] leafTile = new int[16 * 16];
        // Half opaque green leaves, half transparent cutouts (holes)
        for (int i = 0; i < leafTile.length; i++) {
            leafTile[i] = (i % 2 == 0) ? 0xFF2E8B57 : 0x00000000;
        }
        int leafId = bakery.registerCubeAll("minecraft:oak_leaves", leafTile, 0x48B518,
                ModelAtlasBakery.FLAG_CUTOUT_LEAF | ModelAtlasBakery.FLAG_FOLIAGE_TINT);
        assertEquals(1, leafId);

        ModelAtlasBakery.BakedAtlas atlas = bakery.bake();
        assertTrue(atlas.atlasSize() >= 64);
        assertTrue(atlas.mipCount() >= 6);
        assertEquals(2 * ModelAtlasBakery.MATERIAL_GPU_BYTES, atlas.materialSsboBytes().length);

        // Verify leaf hole-fill made transparent interior pixels opaque green
        int[] filled = ModelAtlasBakery.applyLeafHoleFill(leafTile, 16);
        for (int px : filled) {
            assertEquals(0xFF, (px >>> 24) & 0xFF, "Leaf hole-fill should eliminate interior alpha holes");
        }
    }
}
