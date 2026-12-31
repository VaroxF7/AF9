package com.ashfall.terrain.worldgen;

import net.minecraft.server.Bootstrap;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.internal.Cache;

import java.lang.reflect.Field;
import java.util.function.Function;

/**
 * Bootstrap.bootStrap() for plain JUnit runs. From Forge 47.4 on, Bootstrap starts Forge's network handshake, which listens on NetworkEvent,
 * and the event bus only finds a constructor for that class after ModLauncher's event transformer has run (it has not in a unit test). So the
 * listener lists of NetworkEvent and its nested events are created up front, the way the transformer would have made it available.
 */
final class TestBootstrap {
    private TestBootstrap() {
    }

    @SuppressWarnings("unchecked")
    static void bootStrap() {
        try {
            Class<?> networkEvent = Class.forName("net.minecraftforge.network.NetworkEvent");
            Field f = EventListenerHelper.class.getDeclaredField("listeners");
            f.setAccessible(true);
            Cache<Class<?>, ListenerList> cache = (Cache<Class<?>, ListenerList>) f.get(null);
            cache.computeIfAbsent(networkEvent, (Function<Class<?>, ListenerList>) c -> new ListenerList());
            for (Class<?> nested : networkEvent.getDeclaredClasses()) {
                if (net.minecraftforge.eventbus.api.Event.class.isAssignableFrom(nested)) {
                    cache.computeIfAbsent(nested, (Function<Class<?>, ListenerList>) c -> new ListenerList());
                }
            }
        } catch (Throwable t) {
            //older Forge or a changed event bus: Bootstrap works without this
        }
        Bootstrap.bootStrap();
    }
}
