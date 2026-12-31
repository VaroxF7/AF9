package com.ashfall.upscale.pipeline;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShaderPackPatchesTest {

    @Test
    void takesOverComplementary() {
        ShaderPackPatches patches = new ShaderPackPatches();
        String jitter = patches.patch("vec2 TAAJitter(vec2 coord, float w) {\n    return coord;\n}\n");
        assertTrue(jitter.contains("uniform vec4 ashfallUpscaleJitter;"));
        assertTrue(jitter.contains("w) {\n    if (ashfallUpscaleJitter.z > 0.5) return coord + "));
        assertNull(patches.style());
        String taa = patches.patch("void DoTAA(inout vec3 color, inout vec3 temp, float z1) {\n}\n");
        assertTrue(taa.contains("{ temp = color; return; }"));
        assertEquals(ShaderPackPatches.Style.COMPLEMENTARY, patches.style());
    }

    @Test
    void takesOverPacksBuiltOnChocapic() {
        ShaderPackPatches patches = new ShaderPackPatches();
        String vertex = patches.patch("\tconst vec2[8] offsets = vec2[8](vec2(0.));\n"
                + "a += offsets[framemod8] * w; b = bokeh_offsets[framemod8];\n");
        assertTrue(vertex.indexOf("uniform vec4 ashfallUpscaleJitter;") < vertex.indexOf("const vec2[8] offsets"));
        assertTrue(vertex.contains(
                "a += (ashfallUpscaleJitter.z > 0.5 ? ashfallUpscaleJitter.xy : offsets[framemod8]) * w;"));
        assertTrue(vertex.contains("b = bokeh_offsets[framemod8];"));
        patches.patch("vec4 computeTAA(vec2 texcoord, bool hand){\n}\n");
        assertEquals(ShaderPackPatches.Style.CHOCAPIC, patches.style());
    }

    @Test
    void leavesOtherFilesAlone() {
        ShaderPackPatches patches = new ShaderPackPatches();
        String source = "void main() {}\n";
        assertSame(source, patches.patch(source));
        assertNull(patches.style());
    }
}
