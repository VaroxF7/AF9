#define Quad uvec2

vec3 extractPos(uvec2 quad) {
    return vec3(bitfieldExtract(quad.x, 21, 5), bitfieldExtract(quad.x, 16, 5), bitfieldExtract(quad.x, 11, 5));
}

ivec2 extractSize(uvec2 quad) {
    return ivec2(bitfieldExtract(quad.x, 3, 4), bitfieldExtract(quad.x, 7, 4)) + ivec2(1);
}

uint extractFace(uvec2 quad) {
    return bitfieldExtract(quad.x, 0, 3);
}

uint extractStateId(uvec2 quad) {
    return bitfieldExtract(quad.x, 26, 6) | (bitfieldExtract(quad.y, 0, 10) << 6u);
}

uint extractBiomeId(uvec2 quad) {
    return bitfieldExtract(quad.y, 14, 9);
}

uint extractLightId(uvec2 quad) {
    return bitfieldExtract(quad.y, 23, 8);
}

bool isQuadEmpty(uvec2 quad) {
    return (quad.x | quad.y) == 0u;
}
