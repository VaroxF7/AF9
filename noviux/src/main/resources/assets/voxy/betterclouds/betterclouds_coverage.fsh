#version 330 core
// Noviux: adapted from Better Clouds 1.20.1 by Qendolin (MPL-2.0, https://github.com/Qendolin/better-clouds). Local use only.
// Changes: own projection with a larger far plane (u_proj), LOD depth texture instead of the Distant Horizons one.

#extension GL_ARB_separate_shader_objects : enable

#define DISTANT_HORIZONS _DISTANT_HORIZONS_

const float dither_matrix[16] = float[](
    0.0, 0.5, 0.125, 0.625,
    0.75, 0.25, 0.875, 0.375,
    0.0625, 0.5625, 0.03125, 0.53125,
    0.8125, 0.4375, 0.78125, 0.40625
);


flat in float pass_opacity;
in vec3 pass_color;

layout (location=0) out vec3 out_color;
layout (location=1) out float out_one;

uniform sampler2D u_depth_texture;
// own near, own far, vanilla near, vanilla far (the clouds use a projection with a much larger far plane than vanilla)
uniform vec4 u_proj;
uniform vec4 u_lod;// x: LOD depth available, y: zero to one depth, z: reverse z, w: LOD depth size / screen size

float linearDepth(float d, float n, float f) {
    float z = d * 2.0 - 1.0;
    return 2.0 * n * f / (f + n - z * (f - n));
}

#if DISTANT_HORIZONS
uniform sampler2D u_dh_depth_texture;
noperspective in float pass_dh_depth;
#endif

void main() {
    // initialize out variables
    out_color = vec3(0.0);
    out_one = 0.0;

    float depth = texelFetch(u_depth_texture, ivec2(gl_FragCoord.xy), 0).r;
    // Noviux: the LOD blit writes the LOD into this depth buffer in the vanilla projection, clamped just below 1 beyond the vanilla far plane.
    // Such a pixel reads back as "terrain at the far plane" and cut every cloud beyond it off; with the LOD depth available it is left to the
    // LOD depth test below, which has the real distance.
    if(depth < 1.0) {
        float sceneLinear = linearDepth(depth, u_proj.z, u_proj.w);
        bool clampedLod = u_lod.x > 0.5 && sceneLinear > 0.98 * u_proj.w;
        if(!clampedLod && linearDepth(gl_FragCoord.z, u_proj.x, u_proj.y) > sceneLinear) discard;
    }

#if DISTANT_HORIZONS
    // pass_dh_depth is always 0 if the depth texture cloud not be set.
    // This is a "safety" check to prevent reading from an unbound texture
    if(u_lod.x > 0.5) {
        depth = texelFetch(u_dh_depth_texture, ivec2(gl_FragCoord.xy * u_lod.w), 0).r;
        // behind the LOD terrain: discard (reverse z: larger depth is nearer)
        if(u_lod.z > 0.5) { if(pass_dh_depth < depth) discard; }
        else { if(pass_dh_depth > depth) discard; }
    }
#endif

    int x = int(gl_FragCoord.x) % 4;
    int y = int(gl_FragCoord.y) % 4;
    int index = x + y * 4;

    if(pass_opacity <= dither_matrix[index]) {
        // TODO: Maybe there is a way to achieve the same without using discard, to enable the early z test
        // Just 'return' doesn't work because the color is still written, just as (0,0,0) and beaks near visibility
        discard;
    }

    out_color.r = 1.0;
    out_color.gb = pass_color.gb;
    out_one = 1.0 / 255.0;
}