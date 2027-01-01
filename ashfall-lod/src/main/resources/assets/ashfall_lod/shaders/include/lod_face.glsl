// The corners of a face, for the vertex shader and for the mesh shader. Both get the same numbers out of it.

layout(std140) uniform LodFrame {
    mat4 LodModelView;
    // Brightness of a face by direction: up, down, south, north | east, west, darkness per block next to a corner
    vec4 ShadeVertical;
    vec4 ShadeSideways;
    // Chunk of the camera, and the distance in blocks up to which built chunks are really drawn
    ivec4 MaskCamera;
    // Mask edge length - 1, ints per chunk, lowest chunk section, 0 = no mask, 2 = built chunks are drawn inside a ball
    ivec4 MaskLayout;
    // Tiles per atlas row, atlas height in tiles, sea level
    ivec4 AtlasLayout;
};

uniform sampler2D Sampler2;
#ifdef MESH_SHADER
// A mesh shader gets the same buffers in another way, see MeshDraws.
layout(std430) readonly buffer LodQuads { uvec2 quadData[]; };
layout(std430) readonly buffer LodCorners { uint cornerData[]; };
layout(std430) readonly buffer LodFaces { uint faceData[]; };
layout(std430) readonly buffer LodBiomes { uint biomeData[]; };
#define QUAD_AT(index) quadData[index]
#define CORNERS_AT(index) (cornerData[(index) >> 2] >> uint(((index) & 3) * 8) & 255u)
#define FACE_AT(index) faceData[index]
#define BIOME_AT(index) unpackUnorm4x8(biomeData[index])
#else
// One quad per texel, see ColumnMesher
uniform usamplerBuffer LodQuads;
// How many blocks darken each corner of a quad, two bits per corner
uniform usamplerBuffer LodCorners;
// One face of one block per texel, see BlockTable
uniform usamplerBuffer LodFaces;
// 16 colours per biome
uniform samplerBuffer LodBiomes;
#define QUAD_AT(index) texelFetch(LodQuads, index).rg
#define CORNERS_AT(index) texelFetch(LodCorners, index).r
#define FACE_AT(index) texelFetch(LodFaces, index).r
#define BIOME_AT(index) texelFetch(LodBiomes, index)
#endif

struct Face {
    ivec3 voxel;
    vec2 size;
    int direction;
    vec3 normal;
    int model;
    uint look;
    uvec2 quad;
    uint corners;
};

Face readFace(int index) {
    Face face;
    face.quad = QUAD_AT(index);
    face.corners = CORNERS_AT(index);
    face.voxel = ivec3(int(face.quad.x & 31u), int((face.quad.x >> 10u) & 31u), int((face.quad.x >> 5u) & 31u));
    face.size = vec2(float((face.quad.x >> 15u) & 31u), float((face.quad.x >> 20u) & 31u)) + 1.0;
    face.direction = int((face.quad.x >> 25u) & 7u);
    face.model = int(face.quad.y & 0xFFFFu);
    face.look = FACE_AT(face.model * 6 + face.direction);
    face.normal = face.direction < 2 ? vec3(0.0, face.direction == 0 ? 1.0 : -1.0, 0.0)
        : face.direction < 4 ? vec3(0.0, 0.0, face.direction == 2 ? 1.0 : -1.0)
        : vec3(face.direction == 4 ? 1.0 : -1.0, 0.0, 0.0);
    return face;
}

/** Where a corner lies within the face. They run counter-clockwise when the face is seen from outside. */
vec2 cornerOf(Face face, int corner) {
    vec2 along = vec2(corner == 1 || corner == 2 ? 1.0 : 0.0, corner >= 2 ? 1.0 : 0.0);
    return face.direction == 0 || face.direction == 3 || face.direction == 4 ? along.yx : along;
}

/** Place of a corner seen from the block of the camera. origin: block position of the section, and its detail level in w */
vec3 placeOf(Face face, vec2 along, ivec4 origin) {
    vec2 spread = along * face.size;
    float scale = float(1 << origin.w);
    float inset = float((face.look >> 16u) & 63u) / 64.0;
    vec3 local = vec3(face.voxel);
    if (face.direction < 2) {
        local += vec3(spread.x, face.direction == 0 ? 1.0 : 0.0, spread.y);
    } else if (face.direction < 4) {
        local += vec3(spread.x, spread.y, face.direction == 2 ? 1.0 : 0.0);
    } else {
        local += vec3(face.direction == 4 ? 1.0 : 0.0, spread.y, spread.x);
    }
    if ((face.look >> 31u) != 0u && local.y > float(face.voxel.y)) {
        // Coarse voxels are taller than the water in them. At sea level the true height is known, so oceans stay flat.
        float top = float(origin.y) + local.y * scale;
        float sea = float(AtlasLayout.z);
        if (top >= sea && top - scale < sea) {
            float surface = float((FACE_AT(face.model * 6) >> 16u) & 63u) / 64.0;
            local.y = (sea - (face.direction == 0 ? 0.0 : surface) - float(origin.y)) / scale;
        }
    }
    return vec3(origin.xyz - CameraBlockPos) + local * scale - face.normal * inset;
}

/** From the camera itself. */
vec3 fromCamera(Face face, vec2 along, vec3 relative) {
    vec3 position = relative + CameraOffset;
    // Neighbouring rectangles of different size do not share all corners, which can leave single pixels open between
    // them. A tiny overlap, far below a pixel, closes these.
    #if defined(SEE_THROUGH) && !defined(ALPHA_CUTOUT)
    float overlap = 2.0E-5;
    #else
    float overlap = 1.0E-4;
    #endif
    vec2 outward = (along * 2.0 - 1.0) * overlap * length(position);
    return position + (face.direction < 2 ? vec3(outward.x, 0.0, outward.y) : face.direction < 4 ? vec3(outward, 0.0) : vec3(0.0, outward.yx));
}

vec3 lightOf(Face face) {
    float shade = face.direction < 4 ? ShadeVertical[face.direction] : ShadeSideways[face.direction - 4];
    if (((face.look >> 26u) & 1u) != 0u) {
        shade = 1.0;
    }
    vec2 light = vec2(float((face.quad.y >> 16u) & 15u), float((face.quad.y >> 20u) & 15u)) / 16.0;
    return sample_lightmap(Sampler2, light).rgb * shade;
}

vec4 tintOf(Face face) {
    int biome = int((face.quad.y >> 24u) | ((face.quad.x >> 28u) << 8u));
    int tint = int((face.look >> 22u) & 15u);
    return tint == 0 ? vec4(1.0, 1.0, 1.0, 0.0) : vec4(BIOME_AT(biome * 16 + tint).rgb, 1.0);
}

vec4 cornerLightOf(Face face) {
    return 1.0 - vec4(face.corners & 3u, face.corners >> 2u & 3u, face.corners >> 4u & 3u, face.corners >> 6u & 3u) * ShadeSideways.z;
}
