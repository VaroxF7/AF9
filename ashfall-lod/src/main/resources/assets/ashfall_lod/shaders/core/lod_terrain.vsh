#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <ashfall_lod:lod_face.glsl>

#ifdef CHOSEN
// The graphics card chose what to draw, see GpuCulling. Each instance is 64 quads that follow each other in a list.
// Place of the quad, and its section
uniform usamplerBuffer LodVisible;
// Two texels per section: block position and detail level, unused
uniform isamplerBuffer LodSections;
// See cull_common.glsl
uniform usamplerBuffer LodDraws;
#else
// Per draw: block position of the section, and its detail level in w.
layout(location = 0) in ivec4 SectionOrigin;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) flat out vec3 faceLight;
layout(location = 3) out vec2 tileCoord;
layout(location = 4) flat out vec4 biomeTint;
layout(location = 5) flat out int tileIndex;
layout(location = 6) out vec3 insidePosition;
layout(location = 7) out vec2 inQuad;
layout(location = 8) flat out vec4 cornerLight;

// Rounded in exactly the same way as in the mesh shader. Otherwise single texture pixels near the camera differ.
invariant gl_Position;

void main() {
    int index = gl_VertexIndex >> 2;
    #ifdef CHOSEN
    // First quad of the list, and their number
    uvec2 list = texelFetch(LodDraws, 2 + (gl_InstanceIndex >> 24) * 4 + 3).rg;
    index += (gl_InstanceIndex & 0xFFFFFF) * 64;
    // The last instance is not full. All outputs get a value, which compilers want to see. The position makes the quad vanish.
    bool unused = index >= int(list.y);
    uvec2 chosen = texelFetch(LodVisible, int(list.x) + min(index, int(list.y) - 1)).rg;
    index = int(chosen.x);
    ivec4 origin = texelFetch(LodSections, int(chosen.y) * 2);
    #else
    ivec4 origin = SectionOrigin;
    #endif
    Face face = readFace(index);
    vec2 along = cornerOf(face, gl_VertexIndex & 3);
    vec3 relative = placeOf(face, along, origin);
    vec3 position = fromCamera(face, along, relative);
    gl_Position = ProjMat * (LodModelView * vec4(position, 1.0));
    #ifdef CHOSEN
    if (unused) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    }
    #endif

    sphericalVertexDistance = fog_spherical_distance(position);
    cylindricalVertexDistance = fog_cylindrical_distance(position);
    insidePosition = relative - face.normal * 0.05;
    faceLight = lightOf(face);
    biomeTint = tintOf(face);
    tileIndex = int(face.look & 0xFFFFu);
    tileCoord = along * face.size;
    cornerLight = cornerLightOf(face);
    inQuad = along;
}
