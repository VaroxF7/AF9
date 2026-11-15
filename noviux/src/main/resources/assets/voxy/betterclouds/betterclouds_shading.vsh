#version 330 core
// Noviux: adapted from Better Clouds 1.20.1 by Qendolin (MPL-2.0, https://github.com/Qendolin/better-clouds). Local use only.
// Changes: own projection with a larger far plane (u_proj), LOD depth texture instead of the Distant Horizons one.

#extension GL_ARB_separate_shader_objects : enable

layout(location = 0) in vec3 in_vert;

out vec3 pass_dir;

uniform mat4 u_vp_matrix;

void main() {
    pass_dir = in_vert;

    gl_Position = u_vp_matrix * vec4(in_vert, 1.0);
    gl_Position.z = gl_Position.w;
}
