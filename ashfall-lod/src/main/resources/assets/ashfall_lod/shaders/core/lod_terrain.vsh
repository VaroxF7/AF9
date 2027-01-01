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
    // Brightness of a face by direction: up, down, south, north | east, west, darkness per block next to a corner
    vec4 ShadeVertical;
    vec4 ShadeSideways;
    // Chunk of the camera, and the distance in blocks up to which built chunks are really drawn
    ivec4 MaskCamera;
    // Mask edge length - 1, ints per chunk, lowest chunk section, 0 = no mask, 2 = built chunks are drawn inside a ball
    ivec4 MaskLayout;
    // Tiles per atlas row, atlas height in tiles, sea level
    ivec4 AtlasLayout;
};

uniform sampler2D Sampler2;
// One quad per texel, see ColumnMesher
uniform usamplerBuffer LodQuads;
// How many blocks darken each corner of a quad, two bits per corner
uniform usamplerBuffer LodCorners;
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
layout(location = 7) out vec2 inQuad;
layout(location = 8) flat out vec4 cornerLight;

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
    if ((look >> 31u) != 0u && local.y > float(voxel.y)) {
        // Coarse voxels are taller than the water in them. At sea level the true height is known, so oceans stay flat.
        float top = float(SectionOrigin.y) + local.y * scale;
        float sea = float(AtlasLayout.z);
        if (top >= sea && top - scale < sea) {
            float surface = float((texelFetch(LodFaces, model * 6).r >> 16u) & 63u) / 64.0;
            local.y = (sea - (face == 0 ? 0.0 : surface) - float(SectionOrigin.y)) / scale;
        }
    }
    vec3 relative = vec3(SectionOrigin.xyz - CameraBlockPos) + local * scale - normal * inset;
    vec3 position = relative + CameraOffset;
    // Neighbouring rectangles of different size do not share all corners, which can leave single pixels open between
    // them. A tiny overlap, far below a pixel, closes these.
    #if defined(SEE_THROUGH) && !defined(ALPHA_CUTOUT)
    float overlap = 2.0E-5;
    #else
    float overlap = 1.0E-4;
    #endif
    vec2 outward = (along * 2.0 - 1.0) * overlap * length(position);
    position += face < 2 ? vec3(outward.x, 0.0, outward.y) : face < 4 ? vec3(outward, 0.0) : vec3(0.0, outward.yx);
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

    uint corners = texelFetch(LodCorners, gl_VertexIndex >> 2).r;
    cornerLight = 1.0 - vec4(corners & 3u, corners >> 2u & 3u, corners >> 4u & 3u, corners >> 6u & 3u) * ShadeSideways.z;
    inQuad = along;
}
