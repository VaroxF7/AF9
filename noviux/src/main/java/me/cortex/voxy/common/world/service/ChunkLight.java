package me.cortex.voxy.common.world.service;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * A chunk's light as the ingest needs it, from vanilla's light engine or from Starlight. Starlight removes both vanilla engines, so vanilla's
 * question "what does this section hold" ({@code getDebugSectionType}) answers EMPTY for every section there: asking only that left every chunk
 * waiting for light forever, and nothing a player was sent became LODs. With Starlight the light data itself says whether the chunk has light.
 */
public final class ChunkLight {
    private ChunkLight() {}

    private static final int LAYER_BYTES = 2048;
    /** one horizontal 16x16 plane of a light layer (a nibble per block, y is the highest index) */
    private static final int PLANE_BYTES = 128;

    private static final ClassValue<Boolean> STARLIGHT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                for (Class<?> i : c.getInterfaces()) {
                    if (i.getSimpleName().equals("StarLightLightingProvider")) return true;
                }
            }
            return false;
        }
    };

    /** true when this light engine is Starlight's (it marks the light engine with its own interface) */
    public static boolean isStarlight(Object lightEngine) {
        return STARLIGHT.get(lightEngine.getClass());
    }

    /** whether the light of at least one section of the chunk has arrived, so the chunk can be recorded */
    public static boolean hasArrived(LevelLightEngine engine, LevelChunk chunk) {
        boolean starlight = isStarlight(engine);
        // Starlight hands out sky light only once it has set the column up, a moment after the chunk arrived (block light is readable before that):
        // where there is a sky, only sky light shows that the light is complete
        var starlightLayer = starlight && chunk.getLevel().dimensionType().hasSkyLight() ? LightLayer.SKY : LightLayer.BLOCK;
        for (int i = 0, y = chunk.getMinSection(); i < chunk.getSections().length; i++, y++) {
            var pos = SectionPos.of(chunk.getPos(), y);
            if (starlight) {
                if (engine.getLayerListener(starlightLayer).getDataLayerData(pos) != null) return true;
            } else if (engine.getDebugSectionType(LightLayer.SKY, pos) == LayerLightSectionStorage.SectionType.LIGHT_AND_DATA
                    || engine.getDebugSectionType(LightLayer.BLOCK, pos) == LayerLightSectionStorage.SectionType.LIGHT_AND_DATA) {
                return true;
            }
        }
        return false;
    }

    /**
     * The sky light of the chunk's sections, bottom to top, as private copies. Starlight keeps no data for sections whose sky light follows from
     * what is above them (open sky): those are filled in, otherwise the air above the terrain would be recorded as dark.
     */
    public static DataLayer[] skyLayers(LevelLightEngine engine, LevelChunk chunk) {
        var listener = engine.getLayerListener(LightLayer.SKY);
        boolean fill = isStarlight(engine) && chunk.getLevel().dimensionType().hasSkyLight();
        // Starlight also lights one section above the world, which is where a column's sky light may start
        int count = chunk.getSections().length + (fill ? 1 : 0);
        var layers = new DataLayer[count];
        for (int i = 0; i < count; i++) {
            var data = listener.getDataLayerData(SectionPos.of(chunk.getPos(), chunk.getMinSection() + i));
            layers[i] = data == null ? null : data.copy();
        }
        if (!fill) return layers;
        fillFromAbove(layers);
        return Arrays.copyOf(layers, chunk.getSections().length);
    }

    /**
     * Gives every missing layer (bottom to top order) the light Starlight and vanilla read there: the bottom plane of the next layer above that
     * has data, repeated upwards, or full sky light when there is none above.
     */
    static void fillFromAbove(DataLayer[] layers) {
        byte[] above = null;
        for (int i = layers.length - 1; i >= 0; i--) {
            if (layers[i] != null) {
                above = layers[i].isEmpty() ? new byte[LAYER_BYTES] : layers[i].getData();
                continue;
            }
            var data = new byte[LAYER_BYTES];
            if (above == null) {
                Arrays.fill(data, (byte) 0xFF);
            } else {
                for (int at = 0; at < LAYER_BYTES; at += PLANE_BYTES) System.arraycopy(above, 0, data, at, PLANE_BYTES);
            }
            layers[i] = new DataLayer(data);
        }
    }

    /** a private copy of one section's block light, null when the engine has none */
    public static @Nullable DataLayer blockLayer(LevelLightEngine engine, SectionPos pos) {
        var data = engine.getLayerListener(LightLayer.BLOCK).getDataLayerData(pos);
        return data == null ? null : data.copy();
    }
}
