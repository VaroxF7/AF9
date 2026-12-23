//Quads too small or too edge-on to touch the centre of a pixel draw nothing (the LOD targets have no MSAA), but the rasterizer still has to look at both
// of their triangles. Only compiled in with CULL_NO_PIXEL (-Dnoviux.mesh.smallQuadCull=true).
#ifdef CULL_NO_PIXEL
layout(location = 0) uniform vec2 viewportSize;//in pixels, the viewport starts at 0,0

//The rasterizer snaps vertices to 1/256 pixel or finer: the box is widened by more than that, so a quad that could reach a pixel centre always stays
#define SNAP_MARGIN (1.0/64.0)

bool coversNoPixelCentre(vec4 xs, vec4 ys, vec4 ws) {
    //a corner behind the camera has no position on the screen
    if (any(lessThanEqual(ws, vec4(1.0e-6)))) return false;
    vec4 px = (xs/ws*0.5 + 0.5)*viewportSize.x;
    vec4 py = (ys/ws*0.5 + 0.5)*viewportSize.y;
    vec2 lo = vec2(min(min(px.x, px.y), min(px.z, px.w)), min(min(py.x, py.y), min(py.z, py.w))) - SNAP_MARGIN;
    vec2 hi = vec2(max(max(px.x, px.y), max(px.z, px.w)), max(max(py.x, py.y), max(py.z, py.w))) + SNAP_MARGIN;
    //pixel centres are at n + 0.5: the first one at or after lo lies beyond hi, in x or in y
    return any(greaterThan(ceil(lo - 0.5), floor(hi - 0.5)));
}
#endif
