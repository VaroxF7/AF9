#version 460 core
#extension GL_GOOGLE_include_directive : require

#include "common_lod.glsl"

// Shared Fragment Shader for Tier 1 (Mesh Shader) & Tier 3 (Indirect MultiDraw).
// Outputs linear shaded color + R8_UNORM reactive mask for ashfall-upscale (FSR/DLSS).

layout(std430, set = 0, binding = 6) readonly buffer MaterialBuffer {
    ModelMaterial materials[];
};

layout(set = 0, binding = 7) uniform sampler2D uBlockAtlas;
layout(set = 0, binding = 8) uniform sampler2D uWaterTintMap;
layout(set = 0, binding = 9) uniform sampler2D uFoliageTintMap;

layout(location = 0) in vec3 vWorldPos;
layout(location = 1) in vec3 vNormal;
layout(location = 2) in vec2 vLocalUV;
layout(location = 3) flat in uvec4 vQuadMeta; // x=modelId, y=face, z=(blockLight|skyLight<<4), w=renderLayer

layout(location = 0) out vec4 outColor;
layout(location = 1) out float outReactiveMask;

void main() {
    // 4-chunk smooth Bayer dither seam fade against vanilla terrain boundary
    float seamAlpha = computeSeamFade(vWorldPos);
    if (seamAlpha < 0.999 && seamAlpha < bayer4x4(ivec2(gl_FragCoord.xy))) {
        discard;
    }

    ModelMaterial mat = materials[vQuadMeta.x];
    vec4 uvRect = mat.faceUvRects[min(vQuadMeta.y, 5u)];
    vec2 tiledUv = uvRect.xy + fract(vLocalUV) * uvRect.zw;

    // Preserve mip continuity across greedy-merged quads via derivatives of untiled localUV
    vec2 duvdx = dFdx(vLocalUV) * uvRect.zw;
    vec2 duvdy = dFdy(vLocalUV) * uvRect.zw;
    vec4 texel = textureGrad(uBlockAtlas, tiledUv, duvdx, duvdy);

    uint matFlags = uint(mat.tintAndFlags.w + 0.5);
    bool isCutout = (vQuadMeta.w == 1u) || ((matFlags & 4u) != 0u);
    if (isCutout && texel.a < 0.35) {
        discard;
    }

    // Apply toroidal water/foliage biome tint
    vec3 tint = mat.tintAndFlags.rgb;
    if ((matFlags & 1u) != 0u) {
        tint *= sampleToroidalTint(uWaterTintMap, vWorldPos);
    } else if ((matFlags & 2u) != 0u) {
        tint *= sampleToroidalTint(uFoliageTintMap, vWorldPos);
    }

    float blockL = float(vQuadMeta.z & 0xFu) / 15.0;
    float skyL = float((vQuadMeta.z >> 4u) & 0xFu) / 15.0;

    float ndotl = max(dot(normalize(vNormal), normalize(uCam.sunDirAndIntensity.xyz)), 0.0);
    float directional = 0.45 + 0.55 * ndotl * uCam.sunDirAndIntensity.w;
    float hemi = mix(0.68, 1.0, vNormal.y * 0.5 + 0.5);
    float light = max(blockL * 0.95, skyL * directional * hemi);
    light = max(light, 0.08);
    if ((matFlags & 8u) != 0u || vQuadMeta.w == 3u) {
        light = 1.0; // Emissive blocks (lava, glowstone, GT reactors)
    }

    vec3 shaded = texel.rgb * tint * light;
    vec3 fogged = applyAtmosphericFog(shaded, vWorldPos);

    float alpha = (vQuadMeta.w == 2u) ? clamp(texel.a * 0.85, 0.25, 0.95) : 1.0;
    outColor = vec4(fogged, alpha);

    // Mark translucent fluids and cutout foliage in reactive mask to prevent FSR/DLSS ghosting
    outReactiveMask = (vQuadMeta.w == 2u) ? 0.85 : (isCutout ? 0.45 : 0.0);
}
