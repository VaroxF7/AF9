// Shared uniforms, buffers, and quad decode helpers for Noviux Mesh Shader backend.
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
    vec2 _pad0;              // offset 120
};

struct MeshRun {
    uvec2 sPos;
    uint quadStart;
    uint quadCount;          // bits 0..30: quad count, bit 31: 1 = double-sided / translucent (skip backface cull)
};

#ifdef BLOCK_MODEL_TEXTURE_BINDING
layout(binding = BLOCK_MODEL_TEXTURE_BINDING) uniform sampler2D blockModelAtlas;
#endif

#ifndef Quad
#define Quad uvec2
#endif

#ifdef QUAD_BUFFER_BINDING
layout(binding = QUAD_BUFFER_BINDING, std430) readonly restrict buffer QuadBuffer {
    Quad quadData[];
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

#ifdef QUAD_BUFFER_BINDING
vec4 meshGetFaceSize(uint faceData) {
    const float EPSILON = 0.00005f;
    vec4 faceOffsetsSizes = extractFaceSizes(faceData);
    faceOffsetsSizes.xz -= vec2(EPSILON);
    faceOffsetsSizes.yw -= faceOffsetsSizes.xz;
    return faceOffsetsSizes;
}
#endif
