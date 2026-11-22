// Shared uniforms, buffers, meshlet AABB culler, and quad decode helpers for Noviux Mesh Shader backend.
// Strictly stays within Iris/Neovis binding ceilings: UBO 0..4, SSBO 0..5, Sampler 0..5.

layout(binding = 0, std140) uniform SceneUniform {
    mat4 MVP;                // offset   0
    ivec3 baseSectionPos;    // offset  64
    uint frameId;            // offset  76
    vec3 cameraSubPos;       // offset  80
    float vanillaCullRadius; // offset  92 (matches gl46/bindings.glsl for B19 + cull/raster.vert)
    vec2 invFaceAtlas;       // offset  96
    float atlasRows;         // offset 104
    float dMaxBoundSq;       // offset 108
    vec2 viewportSize;       // offset 112
    uint packedHizSize;      // offset 120 (0 = Hi-Z culling disabled on this pass; otherwise (w<<16)|h)
    uint hizMaxLevel;        // offset 124
};

struct MeshRun {
    uvec2 sPos;
    uint quadStart;
    uint quadCount;          // bits 0..30: quad count, bit 31: 1 = double-sided / translucent (skip backface cull)
};

#ifdef BLOCK_MODEL_TEXTURE_BINDING
layout(binding = BLOCK_MODEL_TEXTURE_BINDING) uniform sampler2D blockModelAtlas;
#endif

#ifdef HIZ_TEXTURE_BINDING
layout(binding = HIZ_TEXTURE_BINDING) uniform sampler2D meshHizTex;
#endif

#ifndef Quad
#define Quad uvec2
#endif

#ifdef QUAD_BUFFER_BINDING
layout(binding = QUAD_BUFFER_BINDING, std430) readonly restrict buffer QuadBuffer {
    Quad quadData[];
};
#endif

#ifdef MESHLET_AABB_BUFFER_BINDING
// 1 uint32 per 32-quad aligned block: bits 0..14 = min(x,y,z) [0..31], bits 15..29 = max(x,y,z)-1 [0..31]
layout(binding = MESHLET_AABB_BUFFER_BINDING, std430) readonly restrict buffer MeshletAabbBuffer {
    uint meshletAabbs[];
};
#endif

#ifdef MESH_CONTROL_BINDING
layout(binding = MESH_CONTROL_BINDING, std430) restrict buffer MeshControlBuffer {
    uint cmdGenDispatchX;          // offset   0
    uint cmdGenDispatchY;          // offset   4
    uint cmdGenDispatchZ;          // offset   8
    uint _padCmdGen;               // offset  12

    uint farSolidOpaqueRunCount;   // offset  16
    uint farCutoutOpaqueRunCount;  // offset  20
    uint nearOpaqueRunCount;       // offset  24
    uint temporalFarSolidRunCount; // offset  28
    uint temporalFarCutoutRunCount;// offset  32
    uint temporalNearRunCount;     // offset  36
    uint translucentDrawCount;     // offset  40
    uint _padCounts;               // offset  44

    uint cullCount;                // offset  48
    uint cullInstanceCount;        // offset  52
    uint cullFirstIndex;           // offset  56
    uint cullBaseVertex;           // offset  60
    uint cullBaseInstance;         // offset  64

    uint translucentDispatchX;     // offset  68
    uint translucentDispatchY;     // offset  72
    uint translucentDispatchZ;     // offset  76

    uint regionDrawCounts[7];      // offset  80..107
    uint _ctrlPad;                 // offset 108..111

    // 7 regions * 4 chunks * 3 uints = 84 uints (336 bytes) at byte offset 112..447
    // NV layout:  region r at byte offset 112 + r*32 -> uint idx r*8  + c*2 + {count, first}
    // EXT layout: region r at byte offset 112 + r*48 -> uint idx r*12 + c*3 + {x, y, z}
    uint indirectCmds[84];
};
#endif

#ifdef MESH_RUN_BUFFER_BINDING
#ifndef MESH_RUN_ACCESS
#define MESH_RUN_ACCESS readonly
#endif
layout(binding = MESH_RUN_BUFFER_BINDING, std430) MESH_RUN_ACCESS restrict buffer MeshRunBuffer {
    MeshRun meshRuns[];
};
#endif

#ifdef SECTION_METADATA_BUFFER_BINDING
layout(binding = SECTION_METADATA_BUFFER_BINDING, std430) readonly restrict buffer SectionBuffer {
    SectionMeta sectionData[];
};
#endif

#ifdef INDIRECT_SECTION_LOOKUP_BINDING
layout(binding = INDIRECT_SECTION_LOOKUP_BINDING, std430) readonly restrict buffer IndirectSectionLookupBuffer {
    uint sectionCount;
    uint indirectLookup[];
};
#endif

#ifndef VISIBILITY_ACCESS
#define VISIBILITY_ACCESS readonly
#endif
#ifdef VISIBILITY_BUFFER_BINDING
layout(binding = VISIBILITY_BUFFER_BINDING, std430) VISIBILITY_ACCESS restrict buffer VisibilityBuffer {
    uint visibilityData[];
};
#endif

#ifdef MODEL_BUFFER_BINDING
layout(binding = MODEL_BUFFER_BINDING, std430) readonly restrict buffer ModelBuffer {
    BlockModel modelData[];
};
#endif

#ifdef MODEL_COLOUR_BUFFER_BINDING
layout(binding = MODEL_COLOUR_BUFFER_BINDING, std430) readonly restrict buffer ModelColourBuffer {
    uint colourData[];
};
#endif

#ifdef LIGHTING_UBO_BINDING
layout(binding = LIGHTING_UBO_BINDING, std140) uniform LightmapLutBuffer {
    vec4 lightLut[256];
};

vec4 getLighting(uint index) {
    return lightLut[index & 0xFFu];
}
#endif

uint meshExtractDetail(uvec2 encPos) {
    return encPos.x >> 28u;
}

ivec3 meshExtractLoDPosition(uvec2 encPos) {
    int y = ((int(encPos.x) << 4) >> 24);
    int x = (int(encPos.y) << 4) >> 8;
    int z = int((encPos.x & ((1u << 20u) - 1u)) << 4);
    z |= int(encPos.y >> 28u);
    z <<= 8;
    z >>= 8;
    return ivec3(x, y, z);
}

vec3 meshSwizzleAxis(uint axis, vec3 data) {
    return mix(mix(data.zxy, data.xzy, bvec3(axis == 0u)), data, bvec3(axis == 1u));
}

vec4 meshGetFaceSize(uint faceData) {
    const float EPSILON = 0.00005f;
    vec4 faceOffsetsSizes = (vec4(faceData & 0xFu, (faceData >> 4u) & 0xFu, (faceData >> 8u) & 0xFu, (faceData >> 12u) & 0xFu) / 16.0)
            + vec4(0.0, 1.0 / 16.0, 0.0, 1.0 / 16.0);
    faceOffsetsSizes.xz -= vec2(EPSILON);
    faceOffsetsSizes.yw -= faceOffsetsSizes.xz;
    return faceOffsetsSizes;
}

#ifdef MESHLET_AABB_BUFFER_BINDING
ivec3 meshUnpackAabbMin(uint box) {
    return (ivec3(box) >> ivec3(0, 5, 10)) & 31;
}

ivec3 meshUnpackAabbMax(uint box) {
    return ((ivec3(box) >> ivec3(15, 20, 25)) & 31) + 1;
}

// Conservative 6-plane frustum + 1-tap hardware ARB_texture_filter_minmax Hi-Z cull for a meshlet AABB
bool meshAabbCulled(uint quadStart, uint quadCount, vec3 sectionOrigin, float lodScale) {
    uint b0 = quadStart >> 5u;
    uint b1 = (quadStart + quadCount - 1u) >> 5u;
    uint box0 = meshletAabbs[b0];
    ivec3 mnV = meshUnpackAabbMin(box0);
    ivec3 mxV = meshUnpackAabbMax(box0);
    if (b1 != b0) {
        uint box1 = meshletAabbs[b1];
        mnV = min(mnV, meshUnpackAabbMin(box1));
        mxV = max(mxV, meshUnpackAabbMax(box1));
    }

    vec3 lo = vec3(mnV) * lodScale + sectionOrigin;
    vec3 sz = vec3(mxV - mnV) * lodScale;
    vec4 p000 = MVP * vec4(lo, 1.0);
    vec4 ax = MVP[0] * sz.x;
    vec4 ay = MVP[1] * sz.y;
    vec4 az = MVP[2] * sz.z;
    vec4 p100 = p000 + ax;
    vec4 p010 = p000 + ay;
    vec4 p110 = p100 + ay;
    vec4 p001 = p000 + az;
    vec4 p101 = p100 + az;
    vec4 p011 = p010 + az;
    vec4 p111 = p110 + az;

    vec4 x0 = vec4(p000.x, p100.x, p010.x, p110.x);
    vec4 x1 = vec4(p001.x, p101.x, p011.x, p111.x);
    vec4 y0 = vec4(p000.y, p100.y, p010.y, p110.y);
    vec4 y1 = vec4(p001.y, p101.y, p011.y, p111.y);
    vec4 z0 = vec4(p000.z, p100.z, p010.z, p110.z);
    vec4 z1 = vec4(p001.z, p101.z, p011.z, p111.z);
    vec4 w0 = vec4(p000.w, p100.w, p010.w, p110.w);
    vec4 w1 = vec4(p001.w, p101.w, p011.w, p111.w);

    if ((all(lessThan(x0, -w0)) && all(lessThan(x1, -w1)))
     || (all(greaterThan(x0, w0)) && all(greaterThan(x1, w1)))
     || (all(lessThan(y0, -w0)) && all(lessThan(y1, -w1)))
     || (all(greaterThan(y0, w0)) && all(greaterThan(y1, w1)))
     #ifdef USE_REVERSE_Z
     || (all(greaterThan(z0, w0)) && all(greaterThan(z1, w1)))
     || (all(lessThan(z0, vec4(0.0))) && all(lessThan(z1, vec4(0.0))))
     #else
     || (all(lessThan(z0, -w0)) && all(lessThan(z1, -w1)))
     || (all(greaterThan(z0, w0)) && all(greaterThan(z1, w1)))
     #endif
     || (all(lessThanEqual(w0, vec4(0.0))) && all(lessThanEqual(w1, vec4(0.0))))) {
        return true;
    }

    #ifdef HIZ_TEXTURE_BINDING
    if (packedHizSize != 0u && all(greaterThan(w0, vec4(0.0))) && all(greaterThan(w1, vec4(0.0)))) {
        vec4 iw0 = 1.0 / w0;
        vec4 iw1 = 1.0 / w1;
        vec4 sx0 = x0 * iw0 * 0.5 + 0.5;
        vec4 sx1 = x1 * iw1 * 0.5 + 0.5;
        vec4 sy0 = y0 * iw0 * 0.5 + 0.5;
        vec4 sy1 = y1 * iw1 * 0.5 + 0.5;
        #ifdef USE_REVERSE_Z
        vec4 sz0 = z0 * iw0;
        vec4 sz1 = z1 * iw1;
        float nearestZ = max(max(max(sz0.x, sz0.y), max(sz0.z, sz0.w)), max(max(sz1.x, sz1.y), max(sz1.z, sz1.w)));
        #else
        vec4 sz0 = z0 * iw0 * 0.5 + 0.5;
        vec4 sz1 = z1 * iw1 * 0.5 + 0.5;
        float nearestZ = min(min(min(sz0.x, sz0.y), min(sz0.z, sz0.w)), min(min(sz1.x, sz1.y), min(sz1.z, sz1.w)));
        #endif

        vec2 minBB = vec2(
                min(min(min(sx0.x, sx0.y), min(sx0.z, sx0.w)), min(min(sx1.x, sx1.y), min(sx1.z, sx1.w))),
                min(min(min(sy0.x, sy0.y), min(sy0.z, sy0.w)), min(min(sy1.x, sy1.y), min(sy1.z, sy1.w)))
        );
        vec2 maxBB = vec2(
                max(max(max(sx0.x, sx0.y), max(sx0.z, sx0.w)), max(max(sx1.x, sx1.y), max(sx1.z, sx1.w))),
                max(max(max(sy0.x, sy0.y), max(sy0.z, sy0.w)), max(max(sy1.x, sy1.y), max(sy1.z, sy1.w)))
        );
        ivec2 hizSize = ivec2(packedHizSize >> 16u, packedHizSize & 0xFFFFu);
        #ifdef TAA_PATCH
        vec2 pad = 1.0 / vec2(hizSize);
        minBB -= pad;
        maxBB += pad;
        #endif
        minBB = clamp(minBB, vec2(0.0), vec2(1.0));
        maxBB = clamp(maxBB, vec2(0.0), vec2(1.0));

        vec2 pxSize = (maxBB - minBB) * vec2(hizSize);
        int maxLvl = int(hizMaxLevel);
        int ml = clamp(int(ceil(log2(max(max(pxSize.x, pxSize.y), 1.0)))) - 1, 0, maxLvl);
        ivec2 mipSize = max(ivec2(1), hizSize >> ml);
        ivec2 mn = clamp(ivec2(floor(minBB * vec2(mipSize))), ivec2(0), mipSize - 1);
        ivec2 mx = clamp(ivec2(floor(maxBB * vec2(mipSize))), ivec2(0), mipSize - 1);
        if (mx.x - mn.x > 1 || mx.y - mn.y > 1) {
            ml = min(ml + 1, maxLvl);
            mipSize = max(ivec2(1), hizSize >> ml);
            mn = clamp(ivec2(floor(minBB * vec2(mipSize))), ivec2(0), mipSize - 1);
            mx = clamp(ivec2(floor(maxBB * vec2(mipSize))), ivec2(0), mipSize - 1);
        }
        #ifdef USE_HIZ_MINMAX
        vec2 tapUv = (vec2(mn) + 0.5 + 0.5 * vec2(mx - mn)) / vec2(mipSize);
        float hizDepth = textureLod(meshHizTex, tapUv, float(ml)).r;
        #else
        #ifdef USE_REVERSE_Z
        float hizDepth = min(
                min(texelFetch(meshHizTex, mn, ml).r, texelFetch(meshHizTex, ivec2(mx.x, mn.y), ml).r),
                min(texelFetch(meshHizTex, ivec2(mn.x, mx.y), ml).r, texelFetch(meshHizTex, mx, ml).r)
        );
        #else
        float hizDepth = max(
                max(texelFetch(meshHizTex, mn, ml).r, texelFetch(meshHizTex, ivec2(mx.x, mn.y), ml).r),
                max(texelFetch(meshHizTex, ivec2(mn.x, mx.y), ml).r, texelFetch(meshHizTex, mx, ml).r)
        );
        #endif
        #endif
        #ifdef USE_REVERSE_Z
        if (hizDepth >= nearestZ) return true;
        #else
        if (hizDepth <= nearestZ) return true;
        #endif
    }
    #endif
    return false;
}
#endif
