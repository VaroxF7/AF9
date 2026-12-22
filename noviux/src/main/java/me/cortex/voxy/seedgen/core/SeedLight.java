package me.cortex.voxy.seedgen.core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;

/**
 * The light a feature is told about while a chunk is decorated. Nothing is lit at that point, but the answer is not the same everywhere: the light engine makes its
 * data for a chunk and the chunks around it as soon as the chunk's blocks stand, dark until the light is worked out. So a chunk next to one that was finished before
 * it reads darkness up to one section above that chunk's highest one, and full sky light above. Dynamic Trees thins its crowns by it, mushrooms look at it.
 * A chunk nearly always has a finished neighbour; here every neighbour counts as one.
 */
final class SeedLight extends LevelLightEngine {
    interface Tops {
        /** the y of the first section above the light data of a chunk, in sections */
        int at(int chunkX, int chunkZ);
    }

    private final LayerLightEventListener sky;

    SeedLight(LightChunkGetter chunks, Tops tops) {
        super(chunks, false, false);
        this.sky = new Sky(tops);
    }

    @Override
    public LayerLightEventListener getLayerListener(LightLayer type) {
        return type == LightLayer.SKY ? this.sky : LayerLightEventListener.DummyLightLayerEventListener.INSTANCE;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int darkening) {
        return Math.max(0, this.sky.getLightValue(pos) - darkening);
    }

    private record Sky(Tops tops) implements LayerLightEventListener {
        @Override
        public int getLightValue(BlockPos pos) {
            return pos.getY() >> 4 < this.tops.at(pos.getX() >> 4, pos.getZ() >> 4) ? 0 : 15;
        }

        @Override public DataLayer getDataLayerData(SectionPos section) { return null; }
        @Override public void checkBlock(BlockPos pos) {}
        @Override public boolean hasLightWork() { return false; }
        @Override public int runLightUpdates() { return 0; }
        @Override public void updateSectionStatus(SectionPos pos, boolean isEmpty) {}
        @Override public void setLightEnabled(ChunkPos chunk, boolean enabled) {}
        @Override public void propagateLightSources(ChunkPos chunk) {}
    }
}
