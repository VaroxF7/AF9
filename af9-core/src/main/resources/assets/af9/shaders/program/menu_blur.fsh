#version 150

// From the Blur mod by tterrag (MIT, licenses/Blur-MIT.txt): the average of the pixels along one direction, over a radius that grows while the blur fades in.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;
in vec2 oneTexel;

uniform vec2 BlurDir;
uniform float Radius;
uniform float Progress;

out vec4 fragColor;

void main() {
    vec4 sum = vec4(0.0);
    float radius = floor(Radius * Progress);
    for (float r = -radius; r <= radius; r += 1.0) {
        sum += texture(DiffuseSampler, texCoord + oneTexel * r * BlurDir);
    }
    fragColor = vec4(sum.rgb / (radius * 2.0 + 1.0), sum.a);
}
