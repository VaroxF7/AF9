#version 450 core

layout(binding = 0) uniform sampler2D depthTex;
layout(location = 1) uniform mat4 invProjMat;
layout(location = 2) uniform mat4 projMat;

#ifdef EMIT_COLOUR
layout(binding = 3) uniform sampler2D colourTex;
#ifdef HAS_FADE
layout(location = 6) uniform vec4 fadeParams;
#endif
#ifdef USE_ENV_FOG
layout(location = 4) uniform vec3 endParams;
layout(location = 5) uniform vec3 fogColour;
layout(location = 9) uniform vec3 fogExtra;//x: 1 = vanilla style cylinder distance (else sphere), y: 1 = colour above the horizon turns into the sky colour, z: fog thinning for terrain above the camera (0..1)
layout(location = 10) uniform vec3 skyColour;
layout(location = 8) uniform vec2 fogCurve;//x: exponent on the 0..1 fog ramp (2: LOD haze, 1: vanilla fluid fog), y: fog fraction at the start of the ramp (the haze the vanilla chunks end with)
#endif
#endif

#ifdef EMIT_COLOUR
//local port: LOD anti-aliasing (x = on/off, y = strength): luma edge detection + directional blur along the edge, on the LOD colour only
layout(location = 7) uniform vec2 aaParams;
float lodLuma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }

//Bilinear tap at uv over the LOD colour that only weighs texels with LOD colour (alpha != 0); falls back to C when none of the four has any.
// colourTex is GL_NEAREST (the SSAO and the final blit read it texel exact), so the half pixel taps of the edge blur filter by hand: plain
// texture() on a nearest texture snapped them to a single texel and the "blur" degenerated. Filtering in hardware instead would also blend in
// the empty texels outside the LOD silhouette, which must not take part.
vec4 lodTap(vec2 uv, ivec2 size, vec4 C) {
    vec2 t = uv*vec2(size) - 0.5;
    ivec2 b = ivec2(floor(t));
    vec2 f = t - vec2(b);
    vec4 acc = vec4(0);
    float wsum = 0.0;
    for (int j = 0; j < 2; j++) {
        for (int i = 0; i < 2; i++) {
            vec4 s = texelFetch(colourTex, clamp(b + ivec2(i, j), ivec2(0), size-1), 0);
            float w = (i == 0 ? 1.0-f.x : f.x) * (j == 0 ? 1.0-f.y : f.y);
            if (s.a != 0.0 && w > 0.0) {
                acc += s*w;
                wsum += w;
            }
        }
    }
    return wsum > 0.0 ? acc/wsum : C;
}

vec4 lodAA(vec2 uv) {
    ivec2 size = textureSize(colourTex, 0);
    vec2 px = 1.0 / vec2(size);
    ivec2 p = clamp(ivec2(uv*vec2(size)), ivec2(0), size-1);
    vec4 C = texelFetch(colourTex, p, 0);
    vec4 N = texelFetch(colourTex, min(p + ivec2(0, 1), size-1), 0);
    vec4 S = texelFetch(colourTex, max(p - ivec2(0, 1), ivec2(0)), 0);
    vec4 E = texelFetch(colourTex, min(p + ivec2(1, 0), size-1), 0);
    vec4 W = texelFetch(colourTex, max(p - ivec2(1, 0), ivec2(0)), 0);
    //neighbours without LOD colour do not take part (the LOD silhouette against vanilla terrain is handled by the depth blit)
    if (N.a == 0.0) N = C; if (S.a == 0.0) S = C; if (E.a == 0.0) E = C; if (W.a == 0.0) W = C;
    float lC = lodLuma(C.rgb), lN = lodLuma(N.rgb), lS = lodLuma(S.rgb), lE = lodLuma(E.rgb), lW = lodLuma(W.rgb);
    float lMin = min(lC, min(min(lN, lS), min(lE, lW)));
    float lMax = max(lC, max(max(lN, lS), max(lE, lW)));
    float range = lMax - lMin;
    if (range < max(0.03, lMax * 0.1)) return C;//no edge
    //edge direction from the luma gradient, blur along it (two taps each way) so thin lines and stair steps are smoothed
    float gx = (lE - lW), gy = (lN - lS);
    vec2 dir = normalize(vec2(-gy, gx) + vec2(1e-5));
    vec2 centre = (vec2(p) + 0.5) * px;
    vec4 a = lodTap(centre + dir * px * 0.5, size, C);
    vec4 b = lodTap(centre - dir * px * 0.5, size, C);
    vec4 c2 = lodTap(centre + dir * px * 1.5, size, C);
    vec4 d = lodTap(centre - dir * px * 1.5, size, C);
    vec4 wide = (a + b + c2 + d) * 0.25;
    vec4 narrow = (a + b) * 0.5;
    float lw = lodLuma(wide.rgb);
    vec4 res = (lw < lMin || lw > lMax) ? narrow : wide;
    //also soften isolated sub-pixel detail (single bright/dark pixel against all four neighbours)
    float avg = (lN + lS + lE + lW) * 0.25;
    float sub = clamp(abs(avg - lC) / max(range, 1e-4), 0.0, 1.0);
    vec4 neigh = (N + S + E + W) * 0.25;
    vec4 outc = mix(C, res, 0.85);
    outc = mix(outc, mix(outc, neigh, 0.5), sub * 0.5);
    return mix(C, outc, aaParams.y);
}
#endif


out vec4 colour;
in vec2 UV;

vec3 rev3d(vec3 clip) {
    #ifdef USE_REVERSE_Z
    //Track B Reverse-Z: the LOD depth is zero to one (near 1, far 0); the depth written below stays the game's standard Z
    vec4 view = invProjMat * vec4(clip.xy*2.0f-1.0f, clip.z, 1.0f);
    #else
    vec4 view = invProjMat * vec4(clip*2.0f-1.0f,1.0f);
    #endif
    return view.xyz/view.w;
}
float projDepth(vec3 pos) {
    vec4 view = projMat * vec4(pos, 1);
    return view.z/view.w;
}

void main() {
    float depth = texture(depthTex, UV.xy).r;
    if (depth == 0.0f || depth == 1.0) {
        discard;
    }

    vec3 point = rev3d(vec3(UV.xy, depth));
    depth = projDepth(point);
    depth = min(1.0f-(2.0f/((1<<24)-1)), depth);
    depth = depth * 0.5f + 0.5f;
    depth = gl_DepthRange.diff * depth + gl_DepthRange.near;
    gl_FragDepth = depth;

    #ifdef EMIT_COLOUR
    colour = aaParams.x > 0.5 ? lodAA(UV.xy) : texture(colourTex, UV.xy);
    if (colour.a == 0.0) {
        discard;
    }
    #ifdef HAS_FADE
    if (fadeParams.x>0) {//Noviux world edge fade (off by default)
        float len = fadeParams.x>1.5?length(point.xyz):length(point.xz);
        colour.a *= 1-clamp(fma(len, fadeParams.z, fadeParams.y), 0,1);
    }
    #endif
    #ifdef USE_ENV_FOG
    {
        float fogDist = fogExtra.x > 0.5 ? max(length(point.xz), abs(point.y)) : length(point.xyz);
        float fogLerp = clamp(fma(min(fogDist, endParams.x),endParams.y,endParams.z),0,1);
        fogLerp = mix(fogCurve.y, 1.0, pow(fogLerp, fogCurve.x));
        //terrain higher than the camera sits in thinner fog (gone 192 blocks above), so peaks stand out of the haze
        fogLerp *= 1.0 - fogExtra.z * clamp(point.y * (1.0 / 192.0), 0.0, 1.0);
        vec3 fc = fogColour;
        if (fogExtra.y > 0.5) {
            float elev = point.y / max(length(point.xyz), 1e-3);
            fc = mix(fogColour, skyColour, smoothstep(0.0, 0.4, elev));
        }
        colour.rgb = mix(colour.rgb, fc, fogLerp);
    }
    #endif
    #else
    colour = vec4(0);
    #endif

}