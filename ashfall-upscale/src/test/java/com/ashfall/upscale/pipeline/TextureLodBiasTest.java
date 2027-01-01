package com.ashfall.upscale.pipeline;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextureLodBiasTest {

    @Test
    void matchesAmdsTable() {
        assertEquals(-1.0f, WorldUpscaler.textureLodBias(2560, 2560, true), 0.01f);
        assertEquals(-1.58f, WorldUpscaler.textureLodBias(1706, 2560, true), 0.01f);
        assertEquals(-2.0f, WorldUpscaler.textureLodBias(1280, 2560, true), 0.01f);
        assertEquals(-1.0f, WorldUpscaler.textureLodBias(1280, 2560, false), 0.01f);
        assertEquals(0.0f, WorldUpscaler.textureLodBias(2560, 2560, false), 0.01f);
    }
}
