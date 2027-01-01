#version 330
#extension GL_ARB_separate_shader_objects : require

// Only stands in until the shader pack is ready: with a pack active, Iris draws these pipelines with the shaders of the pack.

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in uvec4 LodQuad;
layout(location = 1) in uint LodQuadMore;

#include <ashfall_lod:lod_pack_quad.glsl>

uniform sampler2D Sampler2;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(lod_position() + ModelOffset, 1.0);
    vertexColor = lod_color() * vec4(sample_lightmap(Sampler2, lod_light() / 256.0).rgb, 1.0);
    texCoord0 = lod_place();
}
