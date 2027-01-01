// Terra GPU kernels: PerlinNoise.noise2 (float), ported line for line from ashfall_terrain.util.PerlinNoise.
//
// Parity rules (the output must equal Java's bit for bit):
//  * no fused multiply-add: FP_CONTRACT is off, and the program is built without -cl-mad-enable / fast-math
//  * division and sqrt must be correctly rounded: build with -cl-fp32-correctly-rounded-divide-sqrt
//  * every expression keeps Java's evaluation order and float type (int operands convert to float first)
#pragma OPENCL FP_CONTRACT OFF

#define NOISE_N 4096.0f   // PerlinNoise.N (0x1000) as the float Java adds
#define NOISE_BM 255      // PerlinNoise.BM

static inline float nov_scurve(float t) {
    return (t * t * (3.0f - 2.0f * t));
}

static inline float nov_lerp(float t, float a, float b) {
    return a + t * (b - a);
}

// PerlinNoise.noise2(x, y)
static inline float nov_noise2(__global const int* p, __global const float* g2, float x, float y) {
    float t = x + NOISE_N;
    t = fabs(t);
    int bx0 = ((int) t) & NOISE_BM;
    int bx1 = (bx0 + 1) & NOISE_BM;
    float rx0 = t - (float) ((int) t);
    float rx1 = rx0 - 1.0f;

    t = y + NOISE_N;
    t = fabs(t);
    int by0 = ((int) t) & NOISE_BM;
    int by1 = (by0 + 1) & NOISE_BM;
    float ry0 = t - (float) ((int) t);
    float ry1 = ry0 - 1.0f;

    int i = p[bx0];
    int j = p[bx1];

    int b00 = p[i + by0];
    int b10 = p[j + by0];
    int b01 = p[i + by1];
    int b11 = p[j + by1];

    float sx = nov_scurve(rx0);
    float sy = nov_scurve(ry0);

    float u = rx0 * g2[b00 * 2] + ry0 * g2[b00 * 2 + 1];
    float v = rx1 * g2[b10 * 2] + ry0 * g2[b10 * 2 + 1];
    float a = nov_lerp(sx, u, v);

    u = rx0 * g2[b01 * 2] + ry1 * g2[b01 * 2 + 1];
    v = rx1 * g2[b11 * 2] + ry1 * g2[b11 * 2 + 1];
    float b = nov_lerp(sx, u, v);

    return nov_lerp(sy, a, b);
}

// One work item per point.
__kernel void noise2_batch(__global const int* p, __global const float* g2,
                           __global const float* xs, __global const float* ys,
                           __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    out[gid] = nov_noise2(p, g2, xs[gid], ys[gid]);
}
