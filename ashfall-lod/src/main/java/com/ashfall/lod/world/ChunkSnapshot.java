package com.ashfall.lod.world;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;

/**
 * Blocks and light of a loaded chunk, copied on the thread that owns the chunk so that a worker can read them in peace.
 */
public final class ChunkSnapshot implements LightSource {

    private final int chunkX;
    private final int chunkZ;
    private final int minY;
    private final LodWorld.BlockSource[] blocks;
    private final LodWorld.BiomeSource[] biomes;
    private final DataLayer[] blockLight;
    private final DataLayer[] skyLight;

    private ChunkSnapshot(int chunkX, int chunkZ, int minY, int sections) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.minY = minY;
        this.blocks = new LodWorld.BlockSource[sections];
        this.biomes = new LodWorld.BiomeSource[sections];
        this.blockLight = new DataLayer[sections];
        // One more: sections without sky light data take it from the ones above.
        this.skyLight = new DataLayer[sections + 1];
    }

    public static ChunkSnapshot of(ChunkAccess chunk, LevelLightEngine light) {
        LevelChunkSection[] sections = chunk.getSections();
        ChunkSnapshot out = new ChunkSnapshot(chunk.getPos().x(), chunk.getPos().z(), chunk.getMinY(), sections.length);
        LayerLightEventListener blockLayer = light.getLayerListener(LightLayer.BLOCK);
        LayerLightEventListener skyLayer = light.getLayerListener(LightLayer.SKY);
        int minSection = chunk.getMinY() >> 4;
        for (int i = 0; i <= sections.length; i++) {
            SectionPos pos = SectionPos.of(chunk.getPos(), minSection + i);
            DataLayer sky = skyLayer.getDataLayerData(pos);
            out.skyLight[i] = sky != null ? sky.copy() : null;
            if (i == sections.length) {
                break;
            }
            DataLayer block = blockLayer.getDataLayerData(pos);
            out.blockLight[i] = block != null && !block.isDefinitelyFilledWith(0) ? block.copy() : null;
            LevelChunkSection section = sections[i];
            if (!section.hasOnlyAir()) {
                PalettedContainer<BlockState> states = section.getStates().copy();
                out.blocks[i] = states::get;
            }
            out.biomes[i] = section.getBiomes()::get;
        }
        return out;
    }

    @Override
    public int light(int x, int y, int z) {
        int slot = y - minY >> 4;
        DataLayer block = blockLight[slot];
        int packed = block != null ? block.get(x & 15, y & 15, z & 15) : 0;
        for (int above = slot; above < skyLight.length; above++) {
            DataLayer sky = skyLight[above];
            if (sky != null) {
                return packed | sky.get(x & 15, above == slot ? y & 15 : 0, z & 15) << 4;
            }
        }
        return packed | 15 << 4;
    }

    public void ingest(LodWorld world) {
        world.ingest(chunkX, chunkZ, minY, blocks, biomes, this, false);
    }
}
