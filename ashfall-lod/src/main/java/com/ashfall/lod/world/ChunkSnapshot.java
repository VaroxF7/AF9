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
public record ChunkSnapshot(int chunkX, int chunkZ, int minY, LodWorld.BlockSource[] blocks, LodWorld.BiomeSource[] biomes, LightSource light) {

    public static ChunkSnapshot of(ChunkAccess chunk, LevelLightEngine lightEngine) {
        LevelChunkSection[] sections = chunk.getSections();
        LodWorld.BlockSource[] blocks = new LodWorld.BlockSource[sections.length];
        LodWorld.BiomeSource[] biomes = new LodWorld.BiomeSource[sections.length];
        DataLayer[] blockLight = new DataLayer[sections.length];
        DataLayer[] skyLight = new DataLayer[sections.length + 1];
        LayerLightEventListener blockLayer = lightEngine.getLayerListener(LightLayer.BLOCK);
        LayerLightEventListener skyLayer = lightEngine.getLayerListener(LightLayer.SKY);
        int minSection = chunk.getMinY() >> 4;
        for (int i = 0; i <= sections.length; i++) {
            SectionPos pos = SectionPos.of(chunk.getPos(), minSection + i);
            DataLayer sky = skyLayer.getDataLayerData(pos);
            skyLight[i] = sky != null ? sky.copy() : null;
            if (i == sections.length) {
                break;
            }
            DataLayer block = blockLayer.getDataLayerData(pos);
            blockLight[i] = block != null && !block.isDefinitelyFilledWith(0) ? block.copy() : null;
            LevelChunkSection section = sections[i];
            if (!section.hasOnlyAir()) {
                PalettedContainer<BlockState> states = section.getStates().copy();
                blocks[i] = states::get;
            }
            biomes[i] = section.getBiomes()::get;
        }
        return new ChunkSnapshot(chunk.getPos().x(), chunk.getPos().z(), chunk.getMinY(), blocks, biomes,
                new ChunkLight(chunk.getMinY(), blockLight, skyLight));
    }

    public void ingest(LodWorld world) {
        world.ingest(chunkX, chunkZ, minY, blocks, biomes, light, false);
    }
}
