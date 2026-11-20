// Shared uniforms, buffers, and quad decode helpers for Noviux Mesh Shader backend.
// Strictly stays within Iris/Neovis binding ceilings: UBO 0..4, SSBO 0..5, Sampler 0..5.

layout(binding = 0, std140) uniform SceneUniform {
    mat4 MVP;
    ivec3 baseSectionPos;
    uint frameId;
    vec3 cameraSubPos;
    float dMaxBoundSq;
    vec2 invFaceAtlas;
    float atlasRows;
    float _pad0;
};

struct MeshRun {
    uvec2 sPos;
    uint quadStart;
    uint quadCount;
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
    uint cmdGenDispatchX;
    uint cmdGenDispatchY;
    uint cmdGenDispatchZ;

    uint farOpaqueRunCount;
    uint nearOpaqueRunCount;
    uint temporalFarRunCount;
    uint temporalNearRunCount;
    uint translucentDrawCount;

    uint cullCount;
    uint cullInstanceCount;
    uint cullFirstIndex;
    uint cullBaseVertex;
    uint cullBaseInstance;

    uint translucentDispatchX;
    uint translucentDispatchY;
    uint translucentDispatchZ;

    uint regionDrawCounts[5];
    uint _ctrlPad[3];

    // Up to 5 regions * 8 chunks * 3 uints = 120 uints
    // NV layout: region r at offset 96 + r*64 bytes -> uint idx r*16 + c*2 + {count, first}
    // EXT layout: region r at offset 96 + r*96 bytes -> uint idx r*24 + c*3 + {x, y, z}
    uint indirectCmds[120];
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

// Quad geometry decode helpers (self-contained so Track B's quad_util.glsl remains untouched)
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
