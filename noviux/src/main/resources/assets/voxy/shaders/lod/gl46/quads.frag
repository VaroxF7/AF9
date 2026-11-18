#version 460 core
//Use quad shuffling to compute fragment mip
//#extension GL_KHR_shader_subgroup_quad: enable


layout(binding = 0) uniform sampler2D blockModelAtlas;
layout(binding = 2) uniform sampler2D depthTex;

#ifdef TRANSLUCENT
//LOD water is not drawn within the vanilla render distance: vanilla draws its own water there and the two layers produced a lighter band at the border
layout(location = 10) uniform mat4 invMVP;
layout(location = 11) uniform float noWaterDistance;
layout(location = 12) uniform vec4 waterOriginCam;
layout(location = 13) uniform int useWaterCols;
//texture unit 5: units 6 and up belong to the shader pack samplers of patched (Iris) LOD shaders, 0-2 to Voxy
layout(binding = 5) uniform sampler2D waterCols;
//user tuning of LOD water to match the vanilla water at the border: x brightness multiplier, y opacity multiplier
layout(location = 14) uniform vec2 waterTune;
//Noviux: world space map of the biome water colour (texture unit 4, bilinear, 16 block texels, wraps every 16384 blocks, premultiplied by the weight in alpha)
layout(binding = 4) uniform sampler2D waterTintMap;

//camera relative position of this fragment (same reconstruction as the vanilla water column test)
vec3 noviuxFragmentRel() {
    vec4 ndcPos = vec4(vec3(gl_FragCoord.xy / vec2(textureSize(depthTex, 0)), gl_FragCoord.z) * 2.0 - 1.0, 1.0);
    vec4 rel = invMVP * ndcPos;
    return rel.xyz / rel.w;
}

//smooth the per quad biome water colour across biome borders using the bilinear filtered map
vec4 noviuxSmoothWaterTint(vec4 tint) {
    vec3 relp = noviuxFragmentRel();
    vec2 wp = relp.xz + waterOriginCam.zw;
    vec4 s = textureLod(waterTintMap, wp * (1.0/16384.0), 0.0);
    if (s.a < 0.02) return tint;
    return vec4(clamp(s.rgb / s.a, 0.0, 1.0), tint.a);
}
#endif

//#define DEBUG_RENDER

//TODO: need to fix when merged quads have discardAlpha set to false but they span multiple tiles
// however they are not a full block

layout(location = 0) in flat uvec4 interData;
layout(location = 1) in vec2 uv;

#ifdef DEBUG_RENDER
layout(location = 7) in flat uint quadDebug;
#endif


#ifndef PATCHED_SHADER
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

vec2 getBaseUV() {
    uint face = getFace();
    uint modelId = interData.x>>16;
    vec2 modelUV = vec2(modelId&0xFFu, (modelId>>8)&0xFFu)*(1.0/(256.0));
    return modelUV + (vec2(face>>1, face&1u) * (1.0/(vec2(3.0, 2.0)*256.0)));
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
        vec4 tintColour = uint2vec4RGBA(interData.z).yzwx;
        #ifdef TRANSLUCENT
        if (tintingFunction == 2) tintColour = noviuxSmoothWaterTint(tintColour);
        #endif
        colour *= tintColour;
    }
    return (colour * uint2vec4RGBA(interData.y)) + vec4(0,0,0,float(interData.w&0xFFu)/255);
}

#endif


void main() {
#if defined(NOVIUX_TRIVIAL) && !defined(PATCHED_SHADER) && !defined(TRANSLUCENT)
    outColour = vec4(0.5, 0.5, 0.5, 1.0);
    return;
#endif
    //vec2 uv = vec2(0);
    //Tile is the tile we are in
    vec2 tile;
    vec2 uv2 = modf(uv, tile)*(1.0/(vec2(3.0,2.0)*256.0));
    vec4 colour;
    vec2 texPos = uv2 + getBaseUV();
    if (useMipmaps()) {
        vec2 uvSmol = uv*(1.0/(vec2(3.0,2.0)*256.0));
        vec2 dx = dFdx(uvSmol);//vec2(lDx, dDx);
        vec2 dy = dFdy(uvSmol);//vec2(lDy, dDy);
        colour = textureGrad(blockModelAtlas, texPos, dx, dy);
    } else {
        colour = textureLod(blockModelAtlas, texPos, 0);
    }

    //If we are in shaders and are a helper invocation, just exit, as it enables extra performance gains for small sized
    // fragments, we do this here after derivative computation
    //Trying it with all shaders
    //#ifdef PATCHED_SHADER
    #ifndef PATCHED_SHADER_ALLOW_DERIVATIVES
    if (gl_HelperInvocation) {
        return;
    }
    #endif
    //#endif

    if (any(notEqual(clamp(tile, vec2(0), vec2((interData.x>>8)&0xFu, (interData.x>>12)&0xFu)), tile))) {
        discard;
        return;
    }

    #ifdef TRANSLUCENT
    //keep waterTune an active uniform in every variant (patched shaders never read it otherwise and a glUniform call on an optimised away location is an error)
    if (waterTune.x < -1.0e30) {
        discard;
    }
    if (noWaterDistance > 0.0) {
        vec4 ndcPos = vec4(vec3(gl_FragCoord.xy / vec2(textureSize(depthTex, 0)), gl_FragCoord.z) * 2.0 - 1.0, 1.0);
        vec4 rel = invMVP * ndcPos;
        vec3 relp = rel.xyz / rel.w;
        if (useWaterCols != 0) {
            //exact: vanilla draws water in this chunk column, so LOD water would double it
            vec2 wp = relp.xz + waterOriginCam.zw;
            //vertical faces: test the column just outside the face, so a wall standing on the border of the vanilla area (that vanilla water continues) is removed completely
            {
                uint wf = getFace();
                float sgn = ((wf & 1u) != 0u) ? 0.3 : -0.3;
                if ((wf >> 1) == 2u) wp.x += sgn;
                else if ((wf >> 1) == 1u) wp.y += sgn;
            }
            ivec2 col = ivec2(floor(wp / 16.0)) - ivec2(waterOriginCam.xy);
            if (all(greaterThanEqual(col, ivec2(0))) && all(lessThan(col, ivec2(256))) && texelFetch(waterCols, col, 0).r > 0.5) {
                discard;
                return;
            }
        } else if (length(relp.xz) < noWaterDistance) {
            discard;
            return;
        }
    }
    #endif

    //Check the minimum bounding texture and ensure we are greater than it
    if (gl_FragCoord.z < texelFetch(depthTex, ivec2(gl_FragCoord.xy), 0).r) {
        discard;
        return;
    }


    //Also, small quad is really fking over the mipping level somehow
    if (useCutout() && (textureLod(blockModelAtlas, texPos, 0).a <= 0.1f)) {
        //This is stupidly stupidly bad for divergence
        //TODO: FIXME, basicly what this do is sample the exact pixel (no lod) for discarding, this stops mipmapping fucking it over
        #ifndef DEBUG_RENDER
        discard;
        return;
        #endif
    }

    #ifndef PATCHED_SHADER_ALLOW_DERIVATIVES
    if (gl_HelperInvocation) {
        return;
    }
    #endif

    #ifndef PATCHED_SHADER
    colour = computeColour(texPos, colour);
    #ifdef TRANSLUCENT
    colour.rgb *= waterTune.x;
    colour.a = clamp(colour.a * waterTune.y, 0.0, 1.0);
    //no Fresnel term: it made far water lighter and more opaque than the real water (Janne: LOD water must match the normal water 1 to 1)
    #endif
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
        #ifdef TRANSLUCENT
        if (tintingFunction == 2u) tint = noviuxSmoothWaterTint(tint);
        #endif
    }

    uint face = getFace();
    face ^= uint((face&1u)!=uint(gl_FrontFacing!=((face>>1)!=0u)));
    voxy_emitFragment(VoxyFragmentParameters(colour, tile, texPos, face, modelId, getLightmap(), tint, model.customId));

    #endif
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

