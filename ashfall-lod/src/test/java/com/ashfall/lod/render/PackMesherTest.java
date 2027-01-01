package com.ashfall.lod.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackMesherTest {

    /** The shader has the size of the atlas as numbers. */
    @Test
    void shaderKnowsTheAtlas() throws Exception {
        assertEquals(128, TileAtlas.PER_ROW);
        assertEquals(16, BakedBlock.TILE);
        int height = TileAtlas.PACK_TILES / TileAtlas.PER_ROW * BakedBlock.TILE;
        assertTrue(PackShaders.readUnpack().contains("/ vec2(" + TileAtlas.PER_ROW * BakedBlock.TILE + ".0, " + height + ".0)"));
    }

    @Test
    void packShadersReadQuads() {
        String patched = PackShaders.patch("""
                #version 460
                layout(location = 3) in ivec2 iris_UV2;
                in vec3 iris_Position;
                    in vec2 mc_midTexCoord, other;
                out vec4 color;
                float half_of(in float a) { return a / 2.0; }
                void main() {}
                """, "// unpack\n");
        assertEquals("""
                #version 460
                in uvec4 LodQuad;
                in uint LodQuadMore;
                // unpack
                ivec2 iris_UV2 = ivec2(vec4(lod_light(), 0.0, 1.0).xy);

                vec3 iris_Position = vec3(vec4(lod_position(), 1.0).xyz);

                vec2 mc_midTexCoord = vec2(vec4(lod_middle(), 0.0, 1.0).xy);
                vec2 other = vec2(0);

                out vec4 color;
                float half_of(in float a) { return a / 2.0; }
                void main() {}
                """, patched);
    }

    @Test
    void verticesStayCloseToTheirAnchor() {
        for (int block = -30_000_000; block < 30_000_000; block += 511) {
            assertTrue(Math.abs(block - PackMesher.anchor(block)) <= 4096);
        }
        // An area of the coarsest level never spans two anchors.
        assertEquals(PackMesher.anchor(8192 - 512), PackMesher.anchor(8191));
    }

    @Test
    void cellsAreUnique() {
        assertEquals(31 | 30 << 5 | 29 << 10, PackMesher.cell(31, 29, 30));
    }
}
