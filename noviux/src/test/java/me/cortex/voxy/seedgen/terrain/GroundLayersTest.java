package me.cortex.voxy.seedgen.terrain;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.internal.Cache;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * The smooth snow novigen lays over the ground (a snow layer, or a whole block with a layer on it) must reach the spans of a far LOD column: the column of
 * spans used to end at the ground block, so snowy plains showed bare full blocks in the distance.
 */
class GroundLayersTest {
    // set after the bootstrap (the blocks cannot be read before it)
    private static BlockState AIR;
    private static BlockState SNOW_BLOCK;
    private static BlockState DIRT;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void boot() {
        SharedConstants.tryDetectVersion();
        try { // Forge 47.4: Bootstrap starts the network handshake, whose events need listener lists the event transformer would have made
            Class<?> networkEvent = Class.forName("net.minecraftforge.network.NetworkEvent");
            Field f = EventListenerHelper.class.getDeclaredField("listeners");
            f.setAccessible(true);
            Cache<Class<?>, ListenerList> cache = (Cache<Class<?>, ListenerList>) f.get(null);
            cache.computeIfAbsent(networkEvent, (Function<Class<?>, ListenerList>) c -> new ListenerList());
            for (Class<?> nested : networkEvent.getDeclaredClasses()) {
                if (Event.class.isAssignableFrom(nested)) cache.computeIfAbsent(nested, (Function<Class<?>, ListenerList>) c -> new ListenerList());
            }
        } catch (Throwable ignored) {
        }
        Bootstrap.bootStrap();
        AIR = Blocks.AIR.defaultBlockState();
        SNOW_BLOCK = Blocks.SNOW_BLOCK.defaultBlockState();
        DIRT = Blocks.DIRT.defaultBlockState();
    }

    private static BlockState layer(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
    }

    /** a column of 12 blocks: dirt and a snow block up to index 4, then what the test puts from index 5 on */
    private static BlockState[] column(BlockState... above) {
        BlockState[] states = new BlockState[12];
        for (int i = 0; i < states.length; i++) states[i] = AIR;
        for (int i = 0; i <= 3; i++) states[i] = DIRT;
        states[4] = SNOW_BLOCK; // the ground block
        for (int i = 0; i < above.length; i++) states[5 + i] = above[i];
        return states;
    }

    @Test
    void aLayerOnTheGroundIsOneBlockOfLayers() {
        assertEquals(1, GroundLayers.count(column(layer(3)), 5));
        assertEquals(1, GroundLayers.count(column(layer(7)), 5));
    }

    @Test
    void aWholeSnowBlockWithALayerOnTopIsTwoBlocks() {
        assertEquals(2, GroundLayers.count(column(SNOW_BLOCK, layer(4)), 5));
        assertEquals(1, GroundLayers.count(column(SNOW_BLOCK), 5), "exactly one block over the ground");
        assertEquals(1, GroundLayers.count(column(Blocks.SAND.defaultBlockState()), 5));
    }

    @Test
    void bareGroundPlantsAndTheTopOfTheWorldHaveNoLayers() {
        assertEquals(0, GroundLayers.count(column(), 5));
        assertEquals(0, GroundLayers.count(column(Blocks.GRASS.defaultBlockState()), 5));
        assertEquals(0, GroundLayers.count(column(Blocks.DANDELION.defaultBlockState()), 5));
        assertEquals(0, GroundLayers.count(column(), 12), "past the end of the column");
        assertEquals(0, GroundLayers.count(column(layer(2)), -1));
        // a layer that does not touch the ground (cut by a cave entrance) is not a ground layer
        assertEquals(0, GroundLayers.count(column(AIR, layer(2)), 5));
        // a layer with a whole block of another kind under it is not a stack
        assertEquals(1, GroundLayers.count(column(SNOW_BLOCK, Blocks.GRASS.defaultBlockState()), 5));
    }

    @Test
    void theSpansGetTheLayersLitFromAbove() {
        BlockState[] states = column(SNOW_BLOCK, layer(5));
        ColumnSpans spans = new ColumnSpans(0, 15, 12);
        spans.add(0, 5, DIRT, null, 0, 0); // the ground as the terrain builder adds it
        int top = GroundLayers.add(spans, states, 5, null);
        assertEquals(7, top);
        // the whole snow block merges with nothing (different state), the layer comes after it
        int n = spans.count();
        assertEquals(3, n);
        assertEquals(5, spans.bottom(1));
        assertEquals(6, spans.top(1));
        assertSame(states[5], spans.state(1));
        assertEquals(6, spans.bottom(2));
        assertEquals(7, spans.top(2));
        assertSame(states[6], spans.state(2));
        assertEquals(15, spans.light(2) & 15, "sky light of the layer");
    }

    @Test
    void noLayersNoSpans() {
        BlockState[] states = column();
        ColumnSpans spans = new ColumnSpans(0, 15, 12);
        assertEquals(5, GroundLayers.add(spans, states, 5, null));
        assertEquals(0, spans.count());
    }
}
