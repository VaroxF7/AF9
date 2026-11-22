#version 460 core
#ifdef USE_BARYCENTRIC_UV
#extension GL_NV_fragment_shader_barycentric : require
#endif

#if defined(FAR_SOLID_EARLYZ) && !defined(PATCHED_SHADER) && !defined(USE_SINGLE_TRI)
layout(early_fragment_tests) in;
#endif

layout(binding = 0) uniform sampler2D blockModelAtlas;
#ifdef CHECK_DEPTH_BOUND
layout(binding = 2) uniform sampler2D depthTex;
#endif

#ifdef USE_BARYCENTRIC_UV
layout(location = 0) in MeshOut {
    flat uvec4 interData;
} IN;
#else
layout(location = 0) in MeshOut {
    flat uvec4 interData;
    vec2 uv;
} IN;
#endif

#ifndef PATCHED_SHADER
layout(location = 0) out vec4 outColour;
#else
#define MODEL_BUFFER_BINDING 3
#import <voxy:lod/block_model.glsl>
#endif

#import <voxy:lod/mesh/mesh_bindings.glsl>

vec4 uint2vec4RGBA(uint colour) {
    return vec4((uvec4(colour) >> uvec4(24u, 16u, 8u, 0u)) & uvec4(0xFFu)) / 255.0;
}

bool useMipmaps() {
    return (IN.interData.x & 2u) == 0u;
}

uint tintingState() {
    return (IN.interData.x >> 2u) & 3u;
}

bool useCutout() {
    return (IN.interData.x & 1u) == 1u;
}

uint getFace() {
    return (IN.interData.x >> 4u) & 7u;
}

#ifdef PATCHED_SHADER
vec2 getLightmap() {
    return clamp(vec2((IN.interData.y >> 4u) & 0xFu, IN.interData.y & 0xFu) / 15.0, vec2(8.0f / 256.0), vec2(248.0f / 256.0));
}
#endif

uint getModelId() {
    return IN.interData.x >> 16u;
}

vec2 getBaseUV() {
    uint face = getFace();
    uint modelId = getModelId();
    vec2 atlasGrid = vec2(256.0, atlasRows);
    vec2 modelUV = vec2(modelId & 0xFFu, (modelId >> 8u) & 0xFFu) / atlasGrid;
    return modelUV + (vec2(face >> 1u, face & 1u) / (vec2(3.0, 2.0) * atlasGrid));
}

#ifdef PATCHED_SHADER
struct VoxyFragmentParameters {
    vec4 sampledColour;
    vec2 tile;
    vec2 uv;
    uint face;
    uint modelId;
    vec2 lightMap;
    vec4 tinting;
    uint customId;
};

void voxy_emitFragment(VoxyFragmentParameters parameters);
#else
vec4 computeColour(vec2 texturePos, vec4 colour, bool hadMipmaps) {
    uint tintingFunction = tintingState();
    bool doTint = tintingFunction == 2u;
    if (tintingFunction == 1u) {
        vec4 tintTest = hadMipmaps ? textureLod(blockModelAtlas, texturePos, 0.0) : colour;
        if (abs(tintTest.r - tintTest.g) < 0.02f && abs(tintTest.g - tintTest.b) < 0.02f) {
            doTint = true;
        }
    }
    if (doTint) {
        colour *= uint2vec4RGBA(IN.interData.z).yzwx;
    }
    return (colour * uint2vec4RGBA(IN.interData.y)) + vec4(0.0, 0.0, 0.0, float(IN.interData.w & 0xFFu) / 255.0);
}
#endif

void main() {
    vec2 maxTile = vec2((IN.interData.x >> 8u) & 0xFu, (IN.interData.x >> 12u) & 0xFu);

    #ifdef USE_BARYCENTRIC_UV
    #ifdef USE_SINGLE_TRI
    // Single-tri emits (v2=2*dv, v1=2*du, v0=p00), so (s, t) = 2.0 * gl_BaryCoordNV.yx
    vec2 st = 2.0 * gl_BaryCoordNV.yx;
    #else
    // Exact perspective-correct continuous (s, t) across both triangles of the quad with ZERO interpolated vec2 uv
    vec2 st = ((gl_PrimitiveID & 1) == 0) ? gl_BaryCoordNV.yx : (1.0 - gl_BaryCoordNV.yx);
    #endif
    vec4 faceSize = meshGetFaceSize(IN.interData.w >> 16u);
    vec2 quadSizeAddin = faceSize.yw + maxTile;
    vec2 fragUv = faceSize.xz + quadSizeAddin * st;
    #else
    vec2 fragUv = IN.uv;
    #endif

    // Compute screen-space derivatives in uniform control flow BEFORE any discard
    vec2 uvSmol = fragUv * invFaceAtlas;
    vec2 dx = dFdx(uvSmol);
    vec2 dy = dFdy(uvSmol);

    #ifndef PATCHED_SHADER_ALLOW_DERIVATIVES
    if (gl_HelperInvocation) {
        return;
    }
    #endif

    #ifdef USE_SINGLE_TRI
    if (any(greaterThan(st, vec2(1.0)))) {
        discard;
        return;
    }
    #endif

    // Reject fragments behind vanilla depth bound BEFORE sampling the block model atlas
    #ifdef CHECK_DEPTH_BOUND
    #ifdef USE_REVERSE_Z
    if (gl_FragCoord.z > texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r) {
    #else
    if (gl_FragCoord.z < texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r) {
    #endif
        discard;
        return;
    }
    #endif

    vec2 tile = clamp(floor(fragUv), vec2(0.0), maxTile);
    vec2 uvLocal = clamp(fragUv - tile, vec2(0.0), vec2(0.9999));
    vec2 texPos = uvLocal * invFaceAtlas + getBaseUV();

    bool mips = useMipmaps();
    vec4 colour = mips ? textureGrad(blockModelAtlas, texPos, dx, dy) : textureLod(blockModelAtlas, texPos, 0.0);

    #ifndef FAR_SOLID_EARLYZ
    if (useCutout()) {
        float alpha0 = mips ? textureLod(blockModelAtlas, texPos, 0.0).a : colour.a;
        if (alpha0 <= 0.1f) {
            discard;
            return;
        }
    }
    #endif

    #ifndef PATCHED_SHADER
    outColour = computeColour(texPos, colour, mips);
    #else
    uint modelId = getModelId();
    BlockModel model = modelData[modelId];
    uint tintingFunction = tintingState();
    bool doTint = tintingFunction == 2u;
    if (tintingFunction == 1u) {
        vec4 tintTest = texture(blockModelAtlas, texPos, -2.0);
        if (abs(tintTest.r - tintTest.g) < 0.02f && abs(tintTest.g - tintTest.b) < 0.02f) {
            doTint = true;
        }
    }
    vec4 tint = vec4(1.0);
    if (doTint) {
        tint = uint2vec4RGBA(IN.interData.z).yzwx;
    }

    uint face = getFace();
    face ^= uint((face & 1u) != uint(gl_FrontFacing != ((face >> 1u) != 0u)));
    voxy_emitFragment(VoxyFragmentParameters(colour, tile, texPos, face, modelId, getLightmap(), tint, getModelCustomId(model)));
    #endif
}
