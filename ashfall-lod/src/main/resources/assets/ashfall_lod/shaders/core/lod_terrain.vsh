#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

// Per draw: block position of the section, and its detail level in w.
layout(location = 0) in ivec4 SectionOrigin;

layout(std140) uniform LodFrame {
    mat4 LodModelView;
    // Brightness of a face by direction: up, down, south, north | east, west
    vec4 ShadeVertical;
    vec4 ShadeSideways;
    // Chunk of the camera, and the distance in blocks up to which built chunks are really drawn
    ivec4 MaskCamera;
    // Mask edge length - 1, ints per chunk, lowest chunk section, 0 = no mask
    ivec4 MaskLayout;
    // Tiles per atlas row, atlas height in tiles
    ivec4 AtlasLayout;
};

uniform sampler2D Sampler2;
// One quad per texel, see ColumnMesher
uniform usamplerBuffer LodQuads;
// One face of one block per texel, see BlockTable
uniform usamplerBuffer LodFaces;
// 16 colours per biome
uniform samplerBuffer LodBiomes;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec3 faceLight;
layout(location = 3) out vec2 tileCoord;
layout(location = 4) flat out vec4 biomeTint;
layout(location = 5) flat out int tileIndex;
layout(location = 6) out vec3 insidePosition;

void main() {
    uvec2 quad = texelFetch(LodQuads, gl_VertexIndex >> 2).rg;
    int corner = gl_VertexIndex & 3;
    ivec3 voxel = ivec3(int(quad.x & 31u), int((quad.x >> 10u) & 31u), int((quad.x >> 5u) & 31u));
    vec2 size = vec2(float((quad.x >> 15u) & 31u), float((quad.x >> 20u) & 31u)) + 1.0;
    int face = int((quad.x >> 25u) & 7u);
    int model = int(quad.y & 0xFFFFu);
    int biome = int((quad.y >> 24u) | ((quad.x >> 28u) << 8u));
    uint look = texelFetch(LodFaces, model * 6 + face).r;

    // Corners run counter-clockwise when the face is seen from outside.
    vec2 along = vec2(corner == 1 || corner == 2 ? 1.0 : 0.0, corner >= 2 ? 1.0 : 0.0);
    if (face == 0 || face == 3 || face == 4) {
        along = along.yx;
    }
    vec2 spread = along * size;

    float scale = float(1 << SectionOrigin.w);
    float inset = float((look >> 16u) & 63u) / 64.0;
    vec3 local = vec3(voxel);
    vec3 normal;
    if (face < 2) {
        normal = vec3(0.0, face == 0 ? 1.0 : -1.0, 0.0);
        local += vec3(spread.x, face == 0 ? 1.0 : 0.0, spread.y);
    } else if (face < 4) {
        normal = vec3(0.0, 0.0, face == 2 ? 1.0 : -1.0);
        local += vec3(spread.x, spread.y, face == 2 ? 1.0 : 0.0);
    } else {
        normal = vec3(face == 4 ? 1.0 : -1.0, 0.0, 0.0);
        local += vec3(face == 4 ? 1.0 : 0.0, spread.y, spread.x);
    }
    vec3 relative = vec3(SectionOrigin.xyz - CameraBlockPos) + local * scale - normal * inset;
    vec3 position = relative + CameraOffset;
    gl_Position = ProjMat * LodModelView * vec4(position, 1.0);

    sphericalVertexDistance = fog_spherical_distance(position);
    cylindricalVertexDistance = fog_cylindrical_distance(position);
    insidePosition = relative - normal * 0.05;

    float shade = face < 4 ? ShadeVertical[face] : ShadeSideways[face - 4];
    if (((look >> 26u) & 1u) != 0u) {
        shade = 1.0;
    }
    vec2 light = vec2(float((quad.y >> 16u) & 15u), float((quad.y >> 20u) & 15u)) / 16.0;
    faceLight = sample_lightmap(Sampler2, light).rgb * shade;

    int tint = int((look >> 22u) & 15u);
    biomeTint = tint == 0 ? vec4(1.0, 1.0, 1.0, 0.0) : vec4(texelFetch(LodBiomes, biome * 16 + tint).rgb, 1.0);
    tileIndex = int(look & 0xFFFFu);
    tileCoord = spread;
}
