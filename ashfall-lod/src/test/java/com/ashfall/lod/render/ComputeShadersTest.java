package com.ashfall.lod.render;

import com.ashfall.lod.vk.ShaderCompiler;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ComputeShadersTest {

    /** The part of the game's own shaders that the LOD uses. */
    private static final Map<String, String> OF_THE_GAME = Map.of(
            "fog", """
                    layout(std140) uniform Fog {
                        vec4 FogColor;
                        float FogEnvironmentalStart;
                        float FogEnvironmentalEnd;
                        float FogRenderDistanceStart;
                        float FogRenderDistanceEnd;
                    };
                    float linear_fog_value(float away, float start, float end) { return clamp((away - start) / (end - start), 0.0, 1.0); }
                    float fog_spherical_distance(vec3 pos) { return length(pos); }
                    float fog_cylindrical_distance(vec3 pos) { return max(length(pos.xz), abs(pos.y)); }
                    """,
            "globals", "layout(std140) uniform Globals { ivec3 CameraBlockPos; float GlintAlpha; vec3 CameraOffset; };\n",
            "projection", "layout(std140) uniform Projection { mat4 ProjMat; };\n",
            "sample_lightmap", "vec4 sample_lightmap(sampler2D map, vec2 uv) { return texture(map, uv); }\n");

    private static String read(String namespace, String path) throws IOException {
        if (namespace.equals("minecraft")) {
            return OF_THE_GAME.get(path.replace("include/", "").replace(".glsl", ""));
        }
        try (var in = ComputeShadersTest.class.getResourceAsStream("/assets/" + namespace + "/shaders/" + path)) {
            if (in == null) {
                throw new IOException("Missing " + namespace + ":" + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Turns the shaders of the game's pipelines into those for {@link MeshDraws}. */
    @Test
    void meshShadersCompile() throws Exception {
        try (ShaderCompiler compiler = new ShaderCompiler()) {
            int list = 0;
            for (LodPipelines.Kind kind : LodPipelines.Kind.values()) {
                for (boolean masked : new boolean[] {false, true}) {
                    for (boolean fog : new boolean[] {false, true}) {
                        List<String> defines = MeshDraws.defines(list, kind, masked, fog);
                        for (String part : new String[] {"msh", "fsh"}) {
                            String source = MeshDraws.translate(read("ashfall_lod", "core/lod_terrain." + part), ComputeShadersTest::read, defines);
                            assertTrue(compiler.compileTerrain(part + kind + masked + fog, source, part.equals("msh")).length > 0);
                        }
                    }
                    list++;
                }
            }
        }
    }

    @Test
    void allCompile() throws Exception {
        try (ShaderCompiler compiler = new ShaderCompiler()) {
            for (String name : new String[] {"cull_clusters", "sum_blocks", "sum_total", "list_clusters", "list_draws", "cull_quads", "list_quads"}) {
                for (Map<String, String> macros : List.of(Map.<String, String>of(), Map.of("QUADS", "1"), Map.of("FOR_PACKS", "1"), Map.of("QUADS", "1", "FOR_PACKS", "1"))) {
                    assertTrue(compiler.compileCompute("compute/" + name + ".comp", macros).length > 0);
                }
            }
            for (Map<String, String> macros : List.of(Map.<String, String>of(), Map.of("FROM_LEVEL", "1"))) {
                assertTrue(compiler.compileCompute("compute/depth_pyramid.comp", macros).length > 0);
            }
        }
    }
}
