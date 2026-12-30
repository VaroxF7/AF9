#ifndef ASHFALL_COMMON_LOD_GLSL
#define ASHFALL_COMMON_LOD_GLSL

// Clean-room Ashfall Vulkan 1.2+ shared LOD structures & math helpers.
// Matches Java layout in PackedQuad.java, Meshlet.java, and LodDepthProvider.java 1:1.

struct MeshletDesc {
    vec4 aabbMinAndLevel;  // xyz = world AABB min, w = float(lodLevel)
    vec4 aabbMaxAndLayer;  // xyz = world AABB max, w = float(renderLayer)
    vec4 normalCone;       // xyz = cone axis, w = sin(halfAngle) or < 0 if disabled
    uvec4 meta;            // x = quadOffset, y = quadCount, z = sectionMetaIdx, w = faceMask
};

struct SectionMeta {
    ivec4 originAndScale;  // xyz = minBlockX/Y/Z, w = voxelSizeBlocks (1,2,4,8,16)
    uvec4 flagsAndMask;    // x = sodiumVisibleMaskBit, y = chunkX, z = chunkZ, w = lodLevel
};

struct ModelMaterial {
    vec4 faceUvRects[6];   // xy = u0,v0; zw = uSize,vSize in atlas UV space
    vec4 tintAndFlags;     // rgb = base tint; w = bitmask (1=waterTint,2=foliageTint,4=cutout,8=emissive)
};

struct UnpackedQuad {
    uvec3 pos;             // local 0..31
    uint face;             // 0..5 (+Y,-Y,+Z,-Z,+X,-X)
    uint width;            // 1..32
    uint height;           // 1..32
    uint modelId;          // 0..65535
    uint blockLight;       // 0..15
    uint skyLight;         // 0..15
    uint biomeTintId;      // 0..1023
    uint renderLayer;      // 0=OPAQUE, 1=CUTOUT, 2=TRANSLUCENT, 3=EMISSIVE
};

layout(std140, set = 0, binding = 0) uniform LodCameraUBO {
    mat4 viewProj;
    mat4 invViewProj;
    mat4 prevViewProj;
    vec4 cameraPosAndTime;       // xyz = world camera pos, w = elapsed seconds
    vec4 fogColorAndDensity;     // rgb = fog color, w = fog density
    vec4 sunDirAndIntensity;     // xyz = normalized sun dir, w = sun intensity
    vec4 frustumPlanes[6];       // xyz = inward unit normal, w = plane offset
    vec4 viewportAndNearFar;     // x = width, y = height, z = nearPlane, w = farPlane
    vec4 seamFadeParams;         // x = vanillaRadiusBlocks, y = fadeWidthBlocks, z = lodMaxDist, w = ditherPhase
    vec4 tintMapParams;          // x = centerCellX, y = centerCellZ, z = cellSizeBlocks, w = mapSize
    vec4 cloudParams;            // x = cloudBaseY, y = cloudTopY, z = cloudCoverage, w = windSpeed
} uCam;

// Unpacks 8-byte little-endian quad stored as uvec2(lo, hi) matching PackedQuad.java
UnpackedQuad unpackQuad(uvec2 raw) {
    UnpackedQuad q;
    uint lo = raw.x;
    uint hi = raw.y;
    q.pos.x       =  lo        & 31u;
    q.pos.y       = (lo >> 5u) & 31u;
    q.pos.z       = (lo >> 10u) & 31u;
    q.face        = (lo >> 15u) & 7u;
    q.width       = ((lo >> 18u) & 31u) + 1u;
    q.height      = ((lo >> 23u) & 31u) + 1u;
    // modelId spans bits [28..43]: low 4 bits in lo[28..31], high 12 bits in hi[0..11]
    q.modelId     = ((lo >> 28u) & 0xFu) | ((hi & 0xFFFu) << 4u);
    q.blockLight  = (hi >> 12u) & 0xFu;
    q.skyLight    = (hi >> 16u) & 0xFu;
    q.biomeTintId = (hi >> 20u) & 0x3FFu;
    q.renderLayer = (hi >> 30u) & 0x3u;
    return q;
}

vec3 faceNormal(uint face) {
    const vec3 normals[6] = vec3[6](
        vec3( 0.0,  1.0,  0.0), // 0: +Y
        vec3( 0.0, -1.0,  0.0), // 1: -Y
        vec3( 0.0,  0.0,  1.0), // 2: +Z
        vec3( 0.0,  0.0, -1.0), // 3: -Z
        vec3( 1.0,  0.0,  0.0), // 4: +X
        vec3(-1.0,  0.0,  0.0)  // 5: -X
    );
    return normals[min(face, 5u)];
}

// Returns world-space corner position for quad corner 0..3 (CCW when viewed from outside)
vec3 computeQuadCornerWorld(UnpackedQuad q, uint corner, ivec3 secOrigin, float voxelScale, out vec2 localUV) {
    float u = ((corner == 1u) || (corner == 2u)) ? float(q.width) : 0.0;
    float v = ((corner == 2u) || (corner == 3u)) ? float(q.height) : 0.0;
    localUV = vec2(u, v);

    vec3 base = vec3(q.pos);
    vec3 p = base;
    if (q.face == 0u) {        // +Y
        p = base + vec3(u, 1.0, v);
    } else if (q.face == 1u) { // -Y (reverse winding via swap)
        p = base + vec3(u, 0.0, float(q.height) - v);
    } else if (q.face == 2u) { // +Z
        p = base + vec3(u, v, 1.0);
    } else if (q.face == 3u) { // -Z
        p = base + vec3(float(q.width) - u, v, 0.0);
    } else if (q.face == 4u) { // +X
        p = base + vec3(1.0, v, float(q.width) - u);
    } else {                   // -X
        p = base + vec3(0.0, v, u);
    }
    return vec3(secOrigin) + p * voxelScale;
}

bool isAabbInFrustum(vec3 bmin, vec3 bmax) {
    for (int i = 0; i < 6; i++) {
        vec4 p = uCam.frustumPlanes[i];
        vec3 posVertex = vec3(
            p.x >= 0.0 ? bmax.x : bmin.x,
            p.y >= 0.0 ? bmax.y : bmin.y,
            p.z >= 0.0 ? bmax.z : bmin.z
        );
        if (dot(p.xyz, posVertex) + p.w < 0.0) {
            return false;
        }
    }
    return true;
}

bool isConeBackfacing(vec3 bmin, vec3 bmax, vec4 normalCone) {
    if (normalCone.w < 0.0) {
        return false;
    }
    vec3 center = 0.5 * (bmin + bmax);
    vec3 viewDir = normalize(center - uCam.cameraPosAndTime.xyz);
    return dot(viewDir, normalCone.xyz) >= normalCone.w;
}

// Conservative Reverse-Z Hi-Z occlusion test (near = 1.0, far = 0.0)
bool isAabbOccludedHiZ(vec3 bmin, vec3 bmax, sampler2D hiZPyramid, uint hiZLevels) {
    if (hiZLevels == 0u) {
        return false;
    }
    vec3 corners[8] = vec3[8](
        vec3(bmin.x, bmin.y, bmin.z), vec3(bmax.x, bmin.y, bmin.z),
        vec3(bmin.x, bmax.y, bmin.z), vec3(bmax.x, bmax.y, bmin.z),
        vec3(bmin.x, bmin.y, bmax.z), vec3(bmax.x, bmin.y, bmax.z),
        vec3(bmin.x, bmax.y, bmax.z), vec3(bmax.x, bmax.y, bmax.z)
    );
    vec2 minUv = vec2(1.0);
    vec2 maxUv = vec2(0.0);
    float closestZ = 0.0; // Reverse-Z: larger Z is closer to camera

    for (int i = 0; i < 8; i++) {
        vec4 clip = uCam.viewProj * vec4(corners[i], 1.0);
        if (clip.w <= 0.0001) {
            return false; // Intersects near plane -> conservatively visible
        }
        vec3 ndc = clip.xyz / clip.w;
        vec2 uv = ndc.xy * 0.5 + 0.5;
        minUv = min(minUv, uv);
        maxUv = max(maxUv, uv);
        closestZ = max(closestZ, ndc.z);
    }

    minUv = clamp(minUv, vec2(0.0), vec2(1.0));
    maxUv = clamp(maxUv, vec2(0.0), vec2(1.0));
    vec2 rectPx = (maxUv - minUv) * uCam.viewportAndNearFar.xy;
    float maxExtent = max(rectPx.x, rectPx.y);
    float mip = clamp(ceil(log2(max(maxExtent, 1.0))), 0.0, float(hiZLevels - 1u));
    vec2 sampleUv = 0.5 * (minUv + maxUv);
    float hiZMinDepth = textureLod(hiZPyramid, sampleUv, mip).r;

    // In Reverse-Z, if our closest corner is strictly farther (<) than the farthest occluder in the tile -> occluded!
    return closestZ < hiZMinDepth;
}

// 4x4 Bayer ordered dither threshold in [0, 1)
float bayer4x4(ivec2 px) {
    const float m[16] = float[16](
         0.0/16.0,  8.0/16.0,  2.0/16.0, 10.0/16.0,
        12.0/16.0,  4.0/16.0, 14.0/16.0,  6.0/16.0,
         3.0/16.0, 11.0/16.0,  1.0/16.0,  9.0/16.0,
        15.0/16.0,  7.0/16.0, 13.0/16.0,  5.0/16.0
    );
    return m[((px.y & 3) << 2) | (px.x & 3)];
}

// Smooth 4-chunk seam fade factor between vanilla render distance and LOD meshlets
float computeSeamFade(vec3 worldPos) {
    float horizDist = length(worldPos.xz - uCam.cameraPosAndTime.xz);
    float vanillaRadius = uCam.seamFadeParams.x;
    float fadeWidth = max(uCam.seamFadeParams.y, 1.0);
    // Fade in LOD smoothly over [vanillaRadius - fadeWidth, vanillaRadius]
    return smoothstep(vanillaRadius - fadeWidth, vanillaRadius, horizDist);
}

vec3 applyAtmosphericFog(vec3 color, vec3 worldPos) {
    float dist = length(worldPos - uCam.cameraPosAndTime.xyz);
    float density = uCam.fogColorAndDensity.w;
    float maxDist = max(uCam.seamFadeParams.z, 256.0);
    float expFog = 1.0 - exp(-dist * density);
    float horizonFog = smoothstep(maxDist * 0.72, maxDist, dist);
    float fogFactor = clamp(max(expFog, horizonFog), 0.0, 1.0);
    return mix(color, uCam.fogColorAndDensity.rgb, fogFactor);
}

// Samples toroidal WaterTintMap or FoliageTintMap
vec3 sampleToroidalTint(sampler2D tintTex, vec3 worldPos) {
    float cellSize = max(uCam.tintMapParams.z, 1.0);
    float mapSize = max(uCam.tintMapParams.w, 1.0);
    vec2 cellCoord = floor(worldPos.xz / cellSize);
    vec2 uv = fract((cellCoord + 0.5) / mapSize);
    return textureLod(tintTex, uv, 0.0).rgb;
}

#endif // ASHFALL_COMMON_LOD_GLSL
