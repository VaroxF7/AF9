#version 460 core
#extension GL_GOOGLE_include_directive : require

#include "common_lod.glsl"

// Tier 3: Universal Vulkan 1.2 / MoltenVK indirect vertex shader decoding 8-byte quads from SSBO.

layout(std430, set = 0, binding = 1) readonly buffer MeshletBuffer {
    MeshletDesc meshlets[];
};

layout(std430, set = 0, binding = 2) readonly buffer QuadBuffer {
    uvec2 packedQuads[];
};

layout(std430, set = 0, binding = 3) readonly buffer SectionMetaBuffer {
    SectionMeta sections[];
};

layout(location = 0) out vec3 vWorldPos;
layout(location = 1) out vec3 vNormal;
layout(location = 2) out vec2 vLocalUV;
layout(location = 3) flat out uvec4 vQuadMeta;

void main() {
    uint meshletIdx = uint(gl_InstanceIndex);
    uint quadLocalIdx = uint(gl_VertexIndex) >> 2u;
    uint corner = uint(gl_VertexIndex) & 3u;

    MeshletDesc m = meshlets[meshletIdx];
    SectionMeta sec = sections[m.meta.z];
    UnpackedQuad q = unpackQuad(packedQuads[m.meta.x + quadLocalIdx]);

    vec2 localUv;
    vec3 wp = computeQuadCornerWorld(q, corner, sec.originAndScale.xyz, float(sec.originAndScale.w), localUv);

    gl_Position = uCam.viewProj * vec4(wp, 1.0);
    vWorldPos = wp;
    vNormal = faceNormal(q.face);
    vLocalUV = localUv;
    vQuadMeta = uvec4(q.modelId, q.face, q.blockLight | (q.skyLight << 4u), q.renderLayer);
}
