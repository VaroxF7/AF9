#version 330 core
//Track B Reverse-Z: writes the FAR depth (0) under the vanilla mask after the LOD culling (AbstractRenderPipeline.resetVanillaMaskDepth).
// The standard Z path keeps noop.frag with fullscreen2.vert's z = 1; with GL_ZERO_TO_ONE that z would land on NEAR instead.
#import <voxy:util/depthutils.glsl>
out vec4 colour;
in vec2 UV;
void main() {
    gl_FragDepth = FAR;
    colour = vec4(0);
}
