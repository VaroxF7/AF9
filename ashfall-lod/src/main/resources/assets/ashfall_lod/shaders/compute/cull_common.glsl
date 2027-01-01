// What the shaders that leave out hidden LOD share, see GpuCulling.

// Workgroups per row, because one dimension cannot hold them all.
#define ROW 1024u
// Partial sums are made in blocks of this size.
#define BLOCK 256u

#define KNOWN_DEPTH 1
#define PACK 2

#define MASKED 1
#define TRANSLUCENT 2
#define SEE_THROUGH 0x80000000u

layout(std140, binding = 0) uniform Projection {
    mat4 ProjMat;
};
layout(std140, binding = 1) uniform CullFrame {
    mat4 ViewMat;
    // Block of the camera, and 1 for the first run of the frame, 2 for the second
    ivec4 CameraBlock;
    // From the camera back to the corner of its block
    vec4 CameraPart;
    // As in lod_terrain.fsh
    ivec4 MaskCamera;
    ivec4 MaskLayout;
    // Width and height of the picture, pixels by which a shader may move things, depth levels
    vec4 Screen;
    // Runs of groups, lists, flags
    uvec4 Counts;
};

struct Cluster {
    uint first;
    uint box;
    uint size;
    // Which of its quads were seen in the last frame, one bit each
    uint seenLow;
    uint seenHigh;
};
struct Section {
    ivec3 origin;
    int level;
    int flags;
    int hiddenBelow;
    int unused0;
    int unused1;
};

layout(std430, binding = 2) buffer Clusters { Cluster clusters[]; };
layout(std430, binding = 3) readonly buffer Sections { Section sections[]; };
// First group, number of groups up to 32, section
layout(std430, binding = 4) readonly buffer Runs { uvec4 runs[]; };
// First and last + 1 run of each list
layout(std430, binding = 5) readonly buffer Lists { uvec2 lists[]; };
layout(std430, binding = 6) readonly buffer MaskBits { uint maskBits[]; };
// Which groups of a run, or which quads of a group, are drawn
layout(std430, binding = 7) buffer Kept { uint kept[]; };
layout(std430, binding = 8) buffer KeptCounts { uint keptCounts[]; };
layout(std430, binding = 9) buffer Before { uint before[]; };
layout(std430, binding = 10) buffer BlocksBefore { uint blocksBefore[]; };
// Group and section of each visible group. The top bit of the group says that one can see through it
layout(std430, binding = 11) buffer Visible { uvec2 visible[]; };
// For each list: an indirect draw, then the first visible group, their number, unused, workgroups for the mesh shader, unused,
// first visible quad, their number, unused
layout(std430, binding = 12) buffer Draws {
    uint visibleGroups;
    uint groupsX;
    uint groupsY;
    uint groupsZ;
    uint visibleQuads;
    uint blocksX;
    uint blocksY;
    uint blocksZ;
    uint draws[];
};
layout(binding = 13) uniform sampler2D DepthPyramid;
layout(std430, binding = 14) readonly buffer Quads { uint quads[]; };
// The quads that are drawn: for shader packs their data, otherwise their place and section
layout(std430, binding = 15) writeonly buffer QuadsOut { uint quadsOut[]; };
// One face of one block, see BlockTable. Not for shader packs
layout(std430, binding = 16) readonly buffer Faces { uint faces[]; };

const int DRAW_INTS = 16;

/** Number of things before this one, after both steps of the sum. */
uint sumBefore(uint index) {
    return before[index] + blocksBefore[index / BLOCK];
}

/** Whether the game itself draws a 16x16x16 section. The same as drawnByGame in lod_terrain.fsh. */
bool drawnByGame(ivec3 section) {
    ivec2 away = abs(section.xz - MaskCamera.xz);
    if (max(away.x, away.y) > MaskLayout.x >> 1) {
        return false;
    }
    if (MaskCamera.w > 0) {
        vec3 low = vec3((section << 4) - CameraBlock.xyz) + CameraPart.xyz;
        vec3 nearest = clamp(vec3(0.0), low, low + 16.0);
        float limit = float(MaskCamera.w) - 0.1;
        bool beyond = MaskLayout.w == 2 ? dot(nearest, nearest) >= limit * limit
            : dot(nearest.xz, nearest.xz) >= limit * limit || abs(nearest.y) >= limit;
        if (beyond) {
            return false;
        }
    } else {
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
    uint bits = maskBits[(cell.y * (MaskLayout.x + 1) + cell.x) * MaskLayout.y + (height >> 5)];
    return ((bits >> uint(height & 31)) & 1u) != 0u;
}

/** Whether the game draws everything between two blocks itself. */
bool drawnByGame(ivec3 low, ivec3 high) {
    ivec3 from = low >> 4;
    ivec3 to = high >> 4;
    if (any(greaterThan(to - from, ivec3(3)))) {
        return false;
    }
    for (int y = from.y; y <= to.y; y++) {
        for (int z = from.z; z <= to.z; z++) {
            for (int x = from.x; x <= to.x; x++) {
                if (!drawnByGame(ivec3(x, y, z))) {
                    return false;
                }
            }
        }
    }
    return true;
}

/** From where the picture is really taken. View bobbing moves it a little away from the camera. */
vec3 eye() {
    mat4 toClip = ProjMat * ViewMat;
    return -inverse(mat3(toClip[0].xyw, toClip[1].xyw, toClip[2].xyw)) * toClip[3].xyw;
}

/**
 * A box in front of the camera: whether it is in the picture at all, and not behind something that is already drawn.
 *
 * @param onPixel whether it also has to cover the middle of a pixel
 */
bool inPicture(vec3 low, vec3 high, bool knownDepth, bool onPixel) {
    // Faces reach a little beyond their voxels, see lod_terrain.vsh and lod_pack_quad.glsl.
    float more = (onPixel ? 1.0E-3 : 0.01) + 1.1E-4 * max(length(low), length(high));
    low -= more;
    high += more;
    mat4 toClip = ProjMat * ViewMat;
    vec4 corner = toClip * vec4(low, 1.0);
    vec4 alongX = toClip[0] * (high.x - low.x);
    vec4 alongY = toClip[1] * (high.y - low.y);
    vec4 alongZ = toClip[2] * (high.z - low.z);
    vec2 least = vec2(1.0E9);
    vec2 most = vec2(-1.0E9);
    float closest = 0.0;
    bool behind = false;
    // Bits of the sides of the picture that all corners are beyond
    int outside = 15;
    float border = Screen.z * 2.0;
    for (int i = 0; i < 8; i++) {
        vec4 at = corner;
        if ((i & 1) != 0) {
            at += alongX;
        }
        if ((i & 2) != 0) {
            at += alongY;
        }
        if ((i & 4) != 0) {
            at += alongZ;
        }
        vec2 limit = at.w * (1.0 + border / Screen.xy);
        outside &= (at.x < -limit.x ? 1 : 0) | (at.x > limit.x ? 2 : 0) | (at.y < -limit.y ? 4 : 0) | (at.y > limit.y ? 8 : 0);
        if (at.w < 0.05) {
            behind = true;
        } else {
            vec3 place = at.xyz / at.w;
            least = min(least, place.xy);
            most = max(most, place.xy);
            closest = max(closest, place.z);
        }
    }
    if (outside != 0) {
        return false;
    }
    if (behind) {
        return true;
    }
    if (onPixel) {
        // The hardware rounds places to a fraction of a pixel, at least 1/16.
        const float rounding = 1.0 / 16.0;
        vec2 first = (least * 0.5 + 0.5) * Screen.xy - 0.5 - rounding;
        vec2 last = (most * 0.5 + 0.5) * Screen.xy - 0.5 + rounding;
        if (any(greaterThan(ceil(first), floor(last)))) {
            return false;
        }
    }
    if (!knownDepth) {
        return true;
    }
    ivec2 size = ivec2(Screen.xy);
    ivec2 from = clamp(ivec2(floor((least * 0.5 + 0.5) * Screen.xy - Screen.z)), ivec2(0), size - 1);
    ivec2 to = clamp(ivec2(floor((most * 0.5 + 0.5) * Screen.xy + Screen.z)), ivec2(0), size - 1);
    int span = max(to.x - from.x, to.y - from.y) + 1;
    // Few enough texels that looking at all of them is quick. Level 0 of the pyramid has half the size of the picture.
    int level = clamp(findMSB(max(span - 1, 1)) - 1, 1, int(Screen.w));
    from >>= level;
    to >>= level;
    float farthest = 1.0;
    for (int y = from.y; y <= to.y; y++) {
        for (int x = from.x; x <= to.x; x++) {
            farthest = min(farthest, texelFetch(DepthPyramid, ivec2(x, y), level - 1).r);
        }
    }
    return closest * (1.0 + 1.0E-5) >= farthest;
}
