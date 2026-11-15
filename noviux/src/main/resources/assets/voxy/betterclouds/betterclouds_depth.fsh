#version 330 core
// Noviux: adapted from Better Clouds 1.20.1 by Qendolin (MPL-2.0, https://github.com/Qendolin/better-clouds). Local use only.
// Changes: own projection with a larger far plane (u_proj), LOD depth texture instead of the Distant Horizons one.

uniform sampler2D u_depth_texture;

void main() {
    gl_FragDepth = texelFetch(u_depth_texture, ivec2(gl_FragCoord.xy), 0).r;
}