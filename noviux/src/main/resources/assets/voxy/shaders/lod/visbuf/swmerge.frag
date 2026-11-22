#version 460 core
#extension GL_ARB_gpu_shader_int64 : require
// Phase 3 Tier 3B merge pass: writes SW-rasterized 64-bit depth+visId winners into hardware depthTex + visTex
// with hardware depth test (GL_LEQUAL / GL_GEQUAL) and stencil == 1 (vanilla terrain mask).
layout(binding = 4, std430) readonly restrict buffer SwDepthVisBuffer {
    uint64_t swDepthVisBuf[];
};

layout(binding = 6, std430) readonly restrict buffer SwQuadTable {
    uvec2 swQuadTable[];
};

layout(location = 0) uniform ivec2 screenSize;
layout(location = 0) out uvec2 outVis;

void main() {
    ivec2 pix = ivec2(gl_FragCoord.xy);
    if (any(greaterThanEqual(pix, screenSize))) {
        discard;
        return;
    }
    uint64_t val = swDepthVisBuf[uint(pix.y) * uint(screenSize.x) + uint(pix.x)];
    if (val == 0ul) {
        discard;
        return;
    }
    uint zKey = uint(val >> 32ul);
    uint swSlot = uint(val & 0xFFFFFFFFul);
    #ifdef USE_REVERSE_Z
    gl_FragDepth = uintBitsToFloat(zKey);
    #else
    gl_FragDepth = uintBitsToFloat(~zKey);
    #endif
    outVis = swQuadTable[swSlot];
}
