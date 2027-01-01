// Which 16x16x16 sections the game draws itself. Needs the uniform block LodFrame and the globals of the game.

#ifdef MESH_SHADER
layout(std430) readonly buffer LodMask { uint maskData[]; };
#define MASK_AT(index) maskData[index]
#else
// One bit per section
uniform usamplerBuffer LodMask;
#define MASK_AT(index) texelFetch(LodMask, index).r
#endif

bool drawnByGame(ivec3 section) {
    if (MaskLayout.w == 0) {
        return false;
    }
    ivec2 away = abs(section.xz - MaskCamera.xz);
    if (max(away.x, away.y) > MaskLayout.x >> 1) {
        return false;
    }
    if (MaskCamera.w > 0) {
        // Sections further out can still be in memory, but Sodium only draws the ones inside the render distance.
        vec3 low = vec3((section << 4) - CameraBlockPos) + CameraOffset;
        vec3 nearest = clamp(vec3(0.0), low, low + 16.0);
        // Sodium rounds, always by less than one block per direction. In doubt the LOD is drawn as well.
        float limit = float(MaskCamera.w) - 0.1;
        // 2: a ball around the camera instead of a cylinder, a setting of Sodium.
        bool beyond = MaskLayout.w == 2 ? dot(nearest, nearest) >= limit * limit
            : dot(nearest.xz, nearest.xz) >= limit * limit || abs(nearest.y) >= limit;
        if (beyond) {
            return false;
        }
    } else {
        // The game counts in chunks, also upwards and downwards.
        int limit = -MaskCamera.w;
        ivec2 beyond = max(away - 1, ivec2(0));
        if (beyond.x * beyond.x + beyond.y * beyond.y >= limit * limit || abs(section.y - MaskCamera.y) > limit) {
            return false;
        }
    }
    int height = section.y - MaskLayout.z;
    if (height < 0 || height >= MaskLayout.y * 32) {
        return false;
    }
    ivec2 cell = section.xz & MaskLayout.x;
    uint bits = MASK_AT((cell.y * (MaskLayout.x + 1) + cell.x) * MaskLayout.y + (height >> 5));
    return ((bits >> uint(height & 31)) & 1u) != 0u;
}
