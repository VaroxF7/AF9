package com.ashfall.space;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import com.ashfall.space.world.CraterFunction;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

class CraterFunctionTest {
    private static JsonElement file() {
        return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(CraterFunctionTest.class.getResourceAsStream("/data/ashfall_space/worldgen/density_function/moon/craters.json"))));
    }

    private static CraterFunction moon() {
        return CraterFunction.CODEC.codec().parse(JsonOps.INSTANCE, file()).getOrThrow();
    }

    /** No cliff may run along the border of a grid cell: that happens when a crater reaches further than the nine nearest cells. */
    @Test
    void cratersHaveNoSeamsAndAreTheSameEveryTime() {
        float biggest = 0;
        float lowest = 0;
        for (long seed = 1; seed <= 3; seed++) {
            for (int z = -2000; z < 2000; z += 97) {
                float before = Float.NaN;
                for (int x = -2000; x < 2000; x++) {
                    float height = moon().heightFor(seed, x, z);
                    if (x == 0) {
                        assertEquals(height, moon().heightFor(seed, x, z));
                    }
                    if (!Float.isNaN(before)) {
                        biggest = Math.max(biggest, Math.abs(height - before));
                    }
                    lowest = Math.min(lowest, height);
                    before = height;
                }
            }
        }
        assertTrue(biggest < 4F, "step of " + biggest + " blocks between two columns");
        assertTrue(lowest < -10 && lowest > -95, "deepest crater " + lowest);
    }

    @Test
    void aCraterTooLargeForItsCellIsRefused() {
        JsonObject json = file().getAsJsonObject();
        json.getAsJsonArray("layers").get(0).getAsJsonObject().addProperty("max_radius", 20);
        assertTrue(CraterFunction.CODEC.codec().parse(JsonOps.INSTANCE, json).error().isPresent());
    }
}
