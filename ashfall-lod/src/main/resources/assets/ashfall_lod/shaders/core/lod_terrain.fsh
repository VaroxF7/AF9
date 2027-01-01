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
// One bit per 16x16x16 section that the game draws itself
uniform usamplerBuffer LodMask;
#endif
#ifdef IMPROVED_FOG
uniform sampler2D SkySampler;
#endif

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec3 faceLight;
layout(location = 3) in vec2 tileCoord;
layout(location = 4) flat in vec4 biomeTint;
layout(location = 5) flat in int tileIndex;
layout(location = 6) in vec3 insidePosition;
layout(location = 7) in vec2 inQuad;
layout(location = 8) flat in vec4 cornerLight;

layout(location = 0) out vec4 fragColor;

const float BACKGROUND_BLEND_START = 0.9;

#ifdef VANILLA_MASK
bool drawnByGame() {
    if (MaskLayout.w == 0) {
        return false;
    }
    ivec3 section = (CameraBlockPos + ivec3(floor(insidePosition))) >> 4;
    ivec2 away = abs(section.xz - MaskCamera.xz);
    if (max(away.x, away.y) > MaskLayout.x >> 1) {
        return false;
    }
    if (MaskCamera.w > 0) {
        // Sections further out can still be in memory, but Sodium only draws the ones inside the render distance.
        vec3 low = vec3((section << 4) - CameraBlockPos) + CameraOffset;
        vec3 nearest = clamp(vec3(0.0), low, low + 16.0);
        // Sodium rounds, always by less than one block per direction. In doubt the LOD is drawn as well.
        float limit = float(MaskCamera.w) - 0.1;
        // 2: a ball around the camera instead of a cylinder, a setting of Sodium.
        bool beyond = MaskLayout.w == 2 ? dot(nearest, nearest) >= limit * limit
            : dot(nearest.xz, nearest.xz) >= limit * limit || abs(nearest.y) >= limit;
        if (beyond) {
            return false;
        }
    } else {
        // The game counts in chunks, also upwards and downwards.
        int limit = -MaskCamera.w;
        ivec2 beyond = max(away - 1, ivec2(0));
        if (beyond.x * beyond.x + beyond.y * beyond.y >= limit * limit || abs(section.y - MaskCamera.y) > limit) {
            return false;
        }
    }
    int height = section.y - MaskLayout.z;
    if (height < 0 || height >= MaskLayout.y * 32) {
        return false;
    }
    ivec2 cell = section.xz & MaskLayout.x;
    uint bits = texelFetch(LodMask, (cell.y * (MaskLayout.x + 1) + cell.x) * MaskLayout.y + (height >> 5)).r;
    return ((bits >> uint(height & 31)) & 1u) != 0u;
}
#endif

vec4 sampleTile(vec2 inTile, ivec2 tile, int level) {
    int edge = 16 >> level;
    ivec2 texel = min(ivec2(inTile * float(edge)), ivec2(edge - 1));
    return texelFetch(LodAtlas, tile * edge + texel, level);
}

void main() {
    #ifdef VANILLA_MASK
    if (drawnByGame()) {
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
