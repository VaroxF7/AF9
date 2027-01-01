// Unpacks a face for shader packs, see PackMesher. Expects the inputs "uvec4 LodQuad" and "uint LodQuadMore", one value per
// face, and draws with the indices 0 to 3. Also goes into the shaders of packs, see PackShaders, so every name starts with lod_.

uint lod_face() {
    return LodQuad.x >> 29;
}

// A quad of a far mesh: the same everywhere, or, if it is upright, along its whole width.
bool lod_far() {
    return (LodQuad.y >> 23 & 1u) != 0u;
}

// Place of the vertex along both axes of the face, 0 or 1. Counter-clockwise when the face is seen from outside.
vec2 lod_corner() {
    int corner = gl_VertexIndex & 3;
    vec2 place = vec2(corner == 1 || corner == 2 ? 1.0 : 0.0, corner >= 2 ? 1.0 : 0.0);
    uint face = lod_face();
    return face == 0u || face == 3u || face == 4u ? place.yx : place;
}

vec3 lod_position() {
    uint face = lod_face();
    vec2 corner = lod_corner();
    float scale = float(1u << (LodQuad.x >> 26 & 7u));
    vec3 origin = vec3(float(LodQuad.x & 8191u), float(LodQuad.y & 8191u), float(LodQuad.x >> 13 & 8191u)) - 4096.0;
    vec2 size = vec2(float((LodQuad.y >> 13 & 31u) + 1u), float((LodQuad.y >> 18 & 31u) + 1u)) * scale;
    float inset = float(LodQuad.y >> 25) / 64.0;
    float height = (face <= 1u ? scale : size.y) - float(LodQuadMore >> 8 & 2047u) / 64.0;
    // Far faces reach a small fraction of a pixel under their neighbours. Without it single pixels stay open where
    // corners do not meet. Less on water, where it can be seen.
    float overlap = lod_far() ? ((LodQuad.y >> 24 & 1u) != 0u ? 0.005 : 0.02) * scale : 0.0;
    float a = corner.x > 0.5 ? size.x + overlap : -overlap;
    float b = corner.y > 0.5 ? (face <= 1u ? size.y : height) + overlap : -overlap;
    if (face == 0u) {
        return origin + vec3(a, height - inset, b);
    }
    if (face == 1u) {
        return origin + vec3(a, inset, b);
    }
    float depth = face == 2u || face == 4u ? scale - inset : inset;
    return origin + (face <= 3u ? vec3(a, b, depth) : vec3(depth, b, a));
}

vec4 lod_color() {
    vec3 color = vec3(float(LodQuad.z & 255u), float(LodQuad.z >> 8 & 255u), float(LodQuad.z >> 16 & 255u)) / 255.0;
    uint corners = LodQuad.z >> 24;
    vec2 corner = lod_corner();
    float blocks = lod_far() ? float(corners >> (corner.y > 0.5 ? 4 : 0) & 15u) / 4.0 : float(corners >> ((corner.x > 0.5 ? 2 : 0) + (corner.y > 0.5 ? 4 : 0)) & 3u);
    float light = 1.0 - blocks * float(LodQuadMore >> 20) / 4095.0;
    return (LodQuadMore >> 19 & 1u) != 0u ? vec4(color, light) : vec4(color * light, 1.0);
}

vec2 lod_place_at(vec2 place) {
    uint tile = LodQuad.w >> 16;
    // A sixteenth of a texel away from the border, so that rounding never reaches the next picture. 128 pictures a row, 256 rows.
    return (vec2(float(tile & 127u), float(tile >> 7)) * 16.0 + 0.0625 + place * 15.875) / vec2(2048.0, 4096.0);
}

vec2 lod_place() {
    return lod_place_at(lod_far() && lod_face() <= 1u ? vec2(0.5) : lod_corner());
}

vec2 lod_middle() {
    return lod_place_at(vec2(0.5));
}

// Block light and sky light, 0 to 240.
vec2 lod_light() {
    return vec2(float(LodQuadMore & 15u), float(LodQuadMore >> 4 & 15u)) * 16.0;
}

// The pack's number of the block, -1 if it has none.
float lod_block() {
    uint number = LodQuad.w & 65535u;
    return float(number) - (number >= 32768u ? 65536.0 : 0.0);
}

vec3 lod_normal() {
    uint face = lod_face();
    float side = (face & 1u) == 0u ? 1.0 : -1.0;
    return face <= 1u ? vec3(0.0, side, 0.0) : face <= 3u ? vec3(0.0, 0.0, side) : vec3(side, 0.0, 0.0);
}

// Direction of the first axis of the face. The fourth number tells on which side the second one is.
vec4 lod_tangent() {
    uint face = lod_face();
    float side = (face & 1u) == 0u ? 1.0 : -1.0;
    return face >= 4u ? vec4(0.0, 0.0, 1.0, side) : vec4(1.0, 0.0, 0.0, face >= 2u ? -side : side);
}
