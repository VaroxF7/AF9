#version 460 core

#if defined(FAR_SOLID_EARLYZ) && !defined(PATCHED_SHADER)
layout(early_fragment_tests) in;
#endif

layout(binding = 0) uniform sampler2D blockModelAtlas;
#ifdef CHECK_DEPTH_BOUND
layout(binding = 2) uniform sampler2D depthTex;
#endif

layout(location = 0) in MeshOut {
    flat uvec4 interData;
    vec2 uv;
} IN;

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
    // Clamp tile bounds analytically instead of modf + edge discard
    vec2 maxTile = vec2((IN.interData.x >> 8u) & 0xFu, (IN.interData.x >> 12u) & 0xFu);
    vec2 tile = clamp(floor(IN.uv), vec2(0.0), maxTile);
    vec2 uvLocal = clamp(IN.uv - tile, vec2(0.0), vec2(0.9999));
    vec2 texPos = uvLocal * invFaceAtlas + getBaseUV();

    // Compute screen-space derivatives in uniform control flow BEFORE depth-bound discard
    vec2 uvSmol = IN.uv * invFaceAtlas;
    vec2 dx = dFdx(uvSmol);
    vec2 dy = dFdy(uvSmol);

    #ifndef PATCHED_SHADER_ALLOW_DERIVATIVES
    if (gl_HelperInvocation) {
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
