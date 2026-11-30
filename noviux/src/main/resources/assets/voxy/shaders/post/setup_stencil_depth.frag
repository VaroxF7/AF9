#version 330 core

layout(binding = 0) uniform sampler2D depthTex;
layout(location = 1) uniform vec2 scaleFactor;
//Noviux seam fade: inverse(vanilla projection * view) and (band start, band end, enabled): vanilla pixels in the band do not hide the LOD
layout(location = 2) uniform mat4 invVanillaVP;
layout(location = 3) uniform vec4 seamBand;

#import <voxy:util/depthutils.glsl>

in vec2 UV;
void main() {
    gl_FragDepth = NEAR;
    float vanillaDepth = texture(depthTex, UV*scaleFactor).r;
    if (vanillaDepth>=1.0) {//the game's own depth is always standard Z (1.0 = nothing drawn)
        discard;
    }
    //Noviux seam crack: a vanilla pixel that touches a pixel where vanilla drew nothing stays open for the LOD too (discard = stencil stays 1), so the LOD
    // overlaps the vanilla edge by one pixel instead of ending exactly on it. Where vanilla is nearer it still wins at the depth composite (the final blit,
    // or the shader pack's own depth comparison); the overlap only closes the 1-3 px gap that showed the sky along the seam.
    {
        ivec2 sz = textureSize(depthTex, 0);
        ivec2 c = ivec2(UV*scaleFactor*vec2(sz));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx == 0 && dy == 0) continue;
                if (texelFetch(depthTex, clamp(c + ivec2(dx, dy), ivec2(0), sz - 1), 0).r >= 1.0) {
                    discard;
                }
            }
        }
    }
    if (seamBand.z > 0.5) {
        vec4 p = invVanillaVP * vec4(UV*2.0-1.0, vanillaDepth*2.0-1.0, 1.0);
        float len = length(p.xz / p.w);
        if (len >= seamBand.x && len < seamBand.y) {
            discard;
        }
    }
}