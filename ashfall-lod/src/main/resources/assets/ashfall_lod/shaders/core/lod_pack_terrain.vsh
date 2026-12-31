#version 330
#extension GL_ARB_separate_shader_objects : require

// Only stands in until the shader pack is ready: with a pack active, Iris draws these pipelines with the shaders of the pack.

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in uvec2 UV2;

uniform sampler2D Sampler2;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position + ModelOffset, 1.0);
    vertexColor = Color * vec4(sample_lightmap(Sampler2, vec2(UV2) / 256.0).rgb, 1.0);
    texCoord0 = UV0;
}
