#version 460 core
#extension GL_ARB_gpu_shader_int64 : enable

#define QUAD_BUFFER_BINDING 1
#define MODEL_BUFFER_BINDING 3
#define MODEL_COLOUR_BUFFER_BINDING 4
#define POSITION_SCRATCH_BINDING 5
#define LIGHTING_SAMPLER_BINDING 1

#define USE_INTERPOLATED_UV

#import <voxy:lod/quad_format.glsl>
#import <voxy:lod/block_model.glsl>
#import <voxy:lod/gl46/bindings.glsl>
#import <voxy:lod/quad_util.glsl>

#ifdef SUPERBATCH
//Track B SuperBatchMDICBackend: the compacted vertex id indexes per-quad references (source quad, draw id) instead of
// baseVertex/baseInstance per section (SSBO 0 is free in this program)
layout(binding = 0, std430) readonly restrict buffer SuperBatchQuadRefs {
    uvec2 superQuadRefs[];
};
#endif

layout(location = 0) out flat uvec4 interData;
#ifdef VISBUFFER
// Visibility buffer: (quad index, (drawId << 1) | passBit | (hasAO << 31))
layout(location = 0) uniform uint visPassBit;
layout(location = 2) out flat uvec2 visId;
#endif
#ifdef USE_INTERPOLATED_UV
layout(location = 1) out vec2 uv;
#endif

#ifdef DEBUG_RENDER
layout(location = 7) out flat uint quadDebug;
#endif

vec2 taaShift();

//TODO: add a mechanism so that some quads can ignore backface culling
// this would help alot with stuff like crops as they would look kinda weird i think,
// same with flowers etc
void main() {
    taaOffset = taaShift();

    QuadData quad;
    #ifdef SUPERBATCH
    uvec2 superRef = superQuadRefs[uint(gl_VertexID)>>2];
    #define QUAD_INDEX superRef.x
    #define DRAW_INDEX superRef.y
    #else
    #define QUAD_INDEX (uint(gl_VertexID)>>2)
    #define DRAW_INDEX gl_BaseInstance
    #endif
    setupQuad(quad, quadData[QUAD_INDEX], positionBuffer[DRAW_INDEX], (gl_VertexID&3) == 1);

    uint cornerId = gl_VertexID&3;
    gl_Position = getQuadCornerPos(quad, cornerId);

    #ifdef USE_INTERPOLATED_UV
    uv = getCornerUV(quad, cornerId);
    #endif

    //Note: other data is automatically discarded as it is undefiend and has not been generated
    interData = quad.attributeData;
    #ifdef VISBUFFER
    uint hasAoBit = (quad.attributeData.w >> 6u) & 1u;
    visId = uvec2(QUAD_INDEX, ((DRAW_INDEX & 0x3FFFFFFFu) << 1u) | (visPassBit & 1u) | (hasAoBit << 31u));
    #endif


    #ifdef DEBUG_RENDER
    quadDebug = extractDetail(positionBuffer[DRAW_INDEX]);
    #endif
}

#ifndef TAA_PATCH
vec2 taaShift() {return vec2(0.0);}
#endif