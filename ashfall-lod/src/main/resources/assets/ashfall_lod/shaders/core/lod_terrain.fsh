#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>

layout(std140) uniform LodFrame {
    mat4 LodModelView;
    vec4 ShadeVertical;
    vec4 ShadeSideways;
    ivec4 MaskCamera;
    ivec4 MaskLayout;
    ivec4 AtlasLayout;
};

uniform sampler2D LodAtlas;
#ifdef VANILLA_MASK
#include <ashfall_lod:lod_mask.glsl>
#endif
#ifdef IMPROVED_FOG
uniform sampler2D SkySampler;
#endif

#ifdef MESH_SHADER
#define PER_FACE perprimitiveEXT flat
#else
#define PER_FACE flat
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) PER_FACE in vec3 faceLight;
layout(location = 3) in vec2 tileCoord;
layout(location = 4) PER_FACE in vec4 biomeTint;
layout(location = 5) PER_FACE in int tileIndex;
layout(location = 6) in vec3 insidePosition;
layout(location = 7) in vec2 inQuad;
layout(location = 8) PER_FACE in vec4 cornerLight;

layout(location = 0) out vec4 fragColor;

const float BACKGROUND_BLEND_START = 0.9;

vec4 sampleTile(vec2 inTile, ivec2 tile, int level) {
    int edge = 16 >> level;
    ivec2 texel = min(ivec2(inTile * float(edge)), ivec2(edge - 1));
    return texelFetch(LodAtlas, tile * edge + texel, level);
}

void main() {
    #ifdef VANILLA_MASK
    if (drawnByGame((CameraBlockPos + ivec3(floor(insidePosition))) >> 4)) {
        discard;
    }
    #endif

    vec2 dx = dFdx(tileCoord) * 16.0;
    vec2 dy = dFdy(tileCoord) * 16.0;
    float level = clamp(0.5 * log2(max(max(dot(dx, dx), dot(dy, dy)), 1.0E-6)), 0.0, 4.0);
    int sharp = int(level);
    vec2 inTile = fract(tileCoord);
    ivec2 tile = ivec2(tileIndex % AtlasLayout.x, tileIndex / AtlasLayout.x);
    vec4 fine = sampleTile(inTile, tile, sharp);
    vec4 coarse = sampleTile(inTile, tile, min(sharp + 1, 4));
    vec4 color = mix(fine, coarse, level - float(sharp));
    #ifdef ALPHA_CUTOUT
    // Holes have no colour, and must not darken the plant around them.
    color.rgb = mix(fine.rgb * fine.a, coarse.rgb * coarse.a, level - float(sharp)) / max(color.a, 1.0E-3);
    #endif

    #ifdef SEE_THROUGH
    color.rgb *= biomeTint.rgb;
    #ifdef ALPHA_CUTOUT
    // Small pictures average holes away, so far plants need less alpha to stay visible.
    if (color.a < mix(ALPHA_CUTOUT, 0.25, level / 4.0)) {
        discard;
    }
    color.a = 1.0;
    #endif
    #else
    // Alpha of an opaque picture says how much of the biome colour a texel takes, as on the side of a grass block.
    color.rgb *= mix(vec3(1.0), biomeTint.rgb, color.a * biomeTint.a);
    color.a = 1.0;
    #endif
    // Between the four corners, so that the two triangles of a quad never show.
    vec2 lowHigh = mix(cornerLight.xz, cornerLight.yw, inQuad.x);
    color.rgb *= faceLight * mix(lowHigh.x, lowHigh.y, inQuad.y);

    float environmental = linear_fog_value(sphericalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd);
    float distant = linear_fog_value(cylindricalVertexDistance, FogRenderDistanceStart, FogRenderDistanceEnd);
    float fog = max(environmental, distant);
    #ifdef IMPROVED_FOG
    float background = max(smoothstep(BACKGROUND_BLEND_START, 1.0, environmental), distant);
    vec3 fogColor = background > 0.0
        ? mix(FogColor.rgb, texelFetch(SkySampler, ivec2(gl_FragCoord.xy), 0).rgb, background)
        : FogColor.rgb;
    #else
    vec3 fogColor = FogColor.rgb;
    #endif
    fragColor = vec4(mix(color.rgb, fogColor, fog), color.a);
}
