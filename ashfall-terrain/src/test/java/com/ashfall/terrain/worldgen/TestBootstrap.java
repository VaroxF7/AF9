package com.ashfall.terrain.worldgen;

import net.minecraft.server.Bootstrap;

/**
 * Minimal bootstrap helper for JUnit 5 tests running on Minecraft 26.4.1 NeoForge.
 */
final class TestBootstrap {
    private TestBootstrap() {}

    static void bootStrap() {
        Bootstrap.bootStrap();
    }
}
