#version 460 core
#ifdef MESH_AMD
//Track B AMD mesh backend: the flat attributes come per primitive from meshamd/quads.mesh
#extension GL_EXT_mesh_shader : require
#endif
//Use quad shuffling to compute fragment mip
//#extension GL_KHR_shader_subgroup_quad: enable


#ifdef FAR_SOLID_EARLYZ
layout(early_fragment_tests) in;
#endif

layout(binding = 0) uniform sampler2D blockModelAtlas;
#if !defined(NO_BOUND_TEST) && !defined(FAR_SOLID_EARLYZ)
layout(binding = 2) uniform sampler2D depthTex;
#endif

//#define DEBUG_RENDER

//TODO: need to fix when merged quads have discardAlpha set to false but they span multiple tiles
// however they are not a full block

#ifdef MESH_AMD
layout(location = 0) perprimitiveEXT flat in uvec4 interData;
#else
layout(location = 0) in flat uvec4 interData;
#endif
layout(location = 1) in vec2 uv;

#ifdef DEBUG_RENDER
layout(location = 7) in flat uint quadDebug;
#endif


#ifdef VISBUFFER
//Track B DirectVisBufferBackend: only visibility (and the depth) is written here, FusedResolvePass (visbuf/resolve.comp) shades
layout(location = 2) in flat uvec2 visId;
layout(location = 0) out uvec2 outVis;
#elif !defined(PATCHED_SHADER)
layout(location = 0) out vec4 outColour;
#else

//Bind the model buffer and import the model system as we need it
#define MODEL_BUFFER_BINDING 3
#import <voxy:lod/block_model.glsl>

#endif

#import <voxy:lod/gl46/bindings.glsl>

vec4 uint2vec4RGBA(uint colour) {
    return vec4((uvec4(colour)>>uvec4(24,16,8,0))&uvec4(0xFF))/255.0;
}

bool useMipmaps() {
    return (interData.x&2u)==0u;
}

uint tintingState() {
    return (interData.x>>2)&3u;
}

bool useCutout() {
    return (interData.x&1u)==1u;
}

uint getFace() {
    return (interData.x>>4)&7u;
}

#ifdef PATCHED_SHADER
vec2 getLightmap() {
    return clamp(vec2((interData.y>>4)&0xFu, interData.y&0xFu)/15, vec2(8.0f/256), vec2(248.0f/256));
}
#endif

uint getModelId() {
    return interData.x>>16;
}

vec2 getAtlasGrid() {
    return vec2(256.0, float(textureSize(blockModelAtlas, 0).y >> 5));
}

vec2 getBaseUV(vec2 atlasGrid) {
    uint face = getFace();
    uint modelId = interData.x>>16;
    vec2 modelUV = vec2(modelId&0xFFu, (modelId>>8)&0xFFu) / atlasGrid;
    return modelUV + (vec2(face>>1, face&1u) / (vec2(3.0, 2.0) * atlasGrid));
}


#ifdef PATCHED_SHADER
struct VoxyFragmentParameters {
    //TODO: pass in derivative data
    vec4 sampledColour;
    vec2 tile;
    vec2 uv;
    uint face;
    uint modelId;
    vec2 lightMap;
    vec4 tinting;
    uint customId;//Same as iris's modelId
};

void voxy_emitFragment(VoxyFragmentParameters parameters);
#else

vec4 computeColour(vec2 texturePos, vec4 colour) {
    //Conditional tinting, TODO: FIXME: this is better but still not great, try encode data into the top bit of alpha so its per pixel

    uint tintingFunction = tintingState();
    bool doTint = tintingFunction==2;//Always tint if function == 2
    if (tintingFunction == 1) {//partial tint
        vec4 tintTest = textureLod(blockModelAtlas, texturePos, 0);
        if (abs(tintTest.r-tintTest.g) < 0.02f && abs(tintTest.g-tintTest.b) < 0.02f) {
            doTint = true;
        }
    }
    if (doTint) {
        colour *= uint2vec4RGBA(interData.z).yzwx;
    }
    return (colour * uint2vec4RGBA(interData.y)) + vec4(0,0,0,float(interData.w&0xFFu)/255);
}

#endif


void main() {
    //Tile is the tile of the merged quad we are in. floor + clamp instead of modf: avoids atlas bleed on start edge and end-edge discards.
    vec2 atlasGrid = getAtlasGrid();
    vec2 invFaceAtlas = 1.0 / (vec2(3.0, 2.0) * atlasGrid);
    vec2 maxTile = vec2((interData.x>>8)&0xFu, (interData.x>>12)&0xFu);
    vec2 tile = clamp(floor(uv), vec2(0), maxTile);
    vec2 uv2 = clamp(uv - tile, vec2(0), vec2(1.0-1.0e-5)) * invFaceAtlas;
    vec2 texPos = uv2 + getBaseUV(atlasGrid);
    //Derivatives first, in uniform control flow (the atlas read itself only happens for fragments that survive the tests below)
    vec2 uvSmol = uv * invFaceAtlas;
    vec2 dx = dFdx(uvSmol);
    vec2 dy = dFdy(uvSmol);

    #ifndef PATCHED_SHADER_ALLOW_DERIVATIVES
    if (gl_HelperInvocation) {
        return;
    }
    #endif

    //Check the minimum bounding texture BEFORE touching the block atlas
    #if !defined(NO_BOUND_TEST) && !defined(FAR_SOLID_EARLYZ)
    #ifdef USE_REVERSE_Z
    if (gl_FragCoord.z > texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r) {
    #else
    if (gl_FragCoord.z < texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r) {
    #endif
        discard;
        return;
    }
    #endif

    #ifdef VISBUFFER
    //the cut-out test must stay here so the depth buffer is exact; the colour is the resolve pass's job
    if (useCutout() && (textureLod(blockModelAtlas, texPos, 0).a <= 0.1f)) {
        discard;
        return;
    }
    outVis = visId;
    #else

    vec4 colour;
    bool mips = useMipmaps();
    if (mips) {
        colour = textureGrad(blockModelAtlas, texPos, dx, dy);
    } else {
        colour = textureLod(blockModelAtlas, texPos, 0);
    }

    #ifndef FAR_SOLID_EARLYZ
    //Sample mip 0 for alpha cutout so mipmapping never blurs leaves/foliage holes
    if (useCutout() && ((mips ? textureLod(blockModelAtlas, texPos, 0).a : colour.a) <= 0.1f)) {
        #ifndef DEBUG_RENDER
        discard;
        return;
        #endif
    }
    #endif

    #ifndef PATCHED_SHADER
    colour = computeColour(texPos, colour);
    outColour = colour;

    #ifdef DEBUG_RENDER
    uint hash = quadDebug*1231421+123141;
    hash ^= hash>>16;
    hash = hash*1231421+123141;
    hash ^= hash>>16;
    hash = hash * 1827364925 + 123325621;
    outColour = vec4(float(hash&15u)/15, float((hash>>4)&15u)/15, float((hash>>8)&15u)/15, 1);
    #endif

    #else
    uint modelId = getModelId();
    BlockModel model = modelData[modelId];
    uint tintingFunction = tintingState();
    bool doTint = tintingFunction==2;//Always tint if function == 2
    if (tintingFunction==1) {//Partial tint
        vec4 tintTest = texture(blockModelAtlas, texPos, -2);
        if (abs(tintTest.r-tintTest.g) < 0.02f && abs(tintTest.g-tintTest.b) < 0.02f) {
            doTint = true;
        }
    }
    vec4 tint = vec4(1);
    if (doTint) {
        tint = uint2vec4RGBA(interData.z).yzwx;
    }

    uint face = getFace();
    face ^= uint((face&1u)!=uint(gl_FrontFacing!=((face>>1)!=0u)));
    voxy_emitFragment(VoxyFragmentParameters(colour, tile, texPos, face, modelId, getLightmap(), tint, getModelCustomId(model)));

    #endif
    #endif //VISBUFFER
}



//#ifdef GL_KHR_shader_subgroup_quad
/*
uint hash = (uint(tile.x)*(1<<16))^uint(tile.y);
uint horiz = subgroupQuadSwapHorizontal(hash);
bool sameTile = horiz==hash;
uint sv = mix(uint(-1), hash, sameTile);
uint vert = subgroupQuadSwapVertical(sv);
sameTile = sameTile&&vert==hash;
mipBias = sameTile?0:-5.0;
*/
/*
vec2 uvSmol = uv*(1.0/(vec2(3.0,2.0)*256.0));
float lDx = subgroupQuadSwapHorizontal(uvSmol.x)-uvSmol.x;
float lDy = subgroupQuadSwapVertical(uvSmol.y)-uvSmol.y;
float dDx = subgroupQuadSwapDiagonal(lDx);
float dDy = subgroupQuadSwapDiagonal(lDy);
vec2 dx = vec2(lDx, dDx);
vec2 dy = vec2(lDy, dDy);
colour = textureGrad(blockModelAtlas, texPos, dx, dy);
*/
//#else
//colour = texture(blockModelAtlas, texPos);
//#endif

