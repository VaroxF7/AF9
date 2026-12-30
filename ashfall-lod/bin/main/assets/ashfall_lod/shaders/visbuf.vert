#version 460 core
#extension GL_GOOGLE_include_directive : require

#include "common_lod.glsl"

// Tier 2: Visibility Buffer Vertex Shader (minimal footprint for AMD RDNA 4 64MB Infinity Cache).

layout(std430, set = 0, binding = 1) readonly buffer MeshletBuffer {
    MeshletDesc meshlets[];
};

layout(std430, set = 0, binding = 2) readonly buffer QuadBuffer {
    uvec2 packedQuads[];
};

layout(std430, set = 0, binding = 3) readonly buffer SectionMetaBuffer {
    SectionMeta sections[];
};

layout(location = 0) flat out uint vVisId;

void main() {
    uint meshletIdx = uint(gl_InstanceIndex);
    uint quadLocalIdx = uint(gl_VertexIndex) >> 2u;
    uint corner = uint(gl_VertexIndex) & 3u;

    MeshletDesc m = meshlets[meshletIdx];
    SectionMeta sec = sections[m.meta.z];

    uvec2 rawQuad = packedQuads[m.meta.x + quadLocalIdx];
    UnpackedQuad q = unpackQuad(rawQuad);
    vec2 unusedUv;
    vec3 wp = computeQuadCornerWorld(q, corner, sec.originAndScale.xyz, float(sec.originAndScale.w), unusedUv);

    gl_Position = uCam.viewProj * vec4(wp, 1.0);
    // Pack 24-bit meshlet index + 8-bit local quad index into R32_UINT (1-based so 0 = sky/empty)
    vVisId = ((meshletIdx + 1u) << 8u) | (quadLocalIdx & 0xFFu);
}
