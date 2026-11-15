#version 330 core
// Noviux: adapted from Better Clouds 1.20.1 by Qendolin (MPL-2.0, https://github.com/Qendolin/better-clouds). Local use only.
// Changes: own projection with a larger far plane (u_proj), LOD depth texture instead of the Distant Horizons one.

#extension GL_ARB_separate_shader_objects : enable

layout(location = 0) in vec2 in_vert;

void main() {
    gl_Position = vec4(in_vert, 0.0, 1.0);
}
