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
#endif
#endif

#ifdef EMIT_COLOUR
//local port: LOD anti-aliasing (x = on/off, y = strength): luma edge detection + directional blur along the edge, on the LOD colour only
layout(location = 7) uniform vec2 aaParams;
float lodLuma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }

vec4 lodAA(vec2 uv) {
    vec2 px = 1.0 / vec2(textureSize(colourTex, 0));
    vec4 C = texture(colourTex, uv);
    vec4 N = texture(colourTex, uv + vec2(0, px.y));
    vec4 S = texture(colourTex, uv - vec2(0, px.y));
    vec4 E = texture(colourTex, uv + vec2(px.x, 0));
    vec4 W = texture(colourTex, uv - vec2(px.x, 0));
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
    vec4 a = texture(colourTex, uv + dir * px * 0.5);
    vec4 b = texture(colourTex, uv - dir * px * 0.5);
    vec4 c2 = texture(colourTex, uv + dir * px * 1.5);
    vec4 d = texture(colourTex, uv - dir * px * 1.5);
    if (a.a == 0.0) a = C; if (b.a == 0.0) b = C; if (c2.a == 0.0) c2 = C; if (d.a == 0.0) d = C;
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
    vec4 view = invProjMat * vec4(clip*2.0f-1.0f,1.0f);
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
        float fogLerp = clamp(fma(min(length(point.xyz), endParams.x),endParams.y,endParams.z),0,1);//512 is 32*16 which is the render distance in blocks
        colour.rgb = mix(colour.rgb, fogColour, fogLerp);
    }
    #endif
    #else
    colour = vec4(0);
    #endif

}