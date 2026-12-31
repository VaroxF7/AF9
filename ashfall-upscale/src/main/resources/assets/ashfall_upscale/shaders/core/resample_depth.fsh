#version 330
#extension GL_ARB_separate_shader_objects : require

// Copies the low-resolution world depth into the native-resolution main depth buffer.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

void main() {
    ivec2 size = textureSize(InSampler, 0);
    gl_FragDepth = texelFetch(InSampler, min(ivec2(texCoord * vec2(size)), size - 1), 0).r;
}
