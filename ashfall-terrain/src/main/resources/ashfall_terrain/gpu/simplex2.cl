// Terra GPU kernels: OpenSimplexNoise.noise(x, y) (double) and its float wrapper noise2, ported line for line from ashfall_terrain.util.OpenSimplexNoise.
// This is the noise TerraTerrain.computeHeight really samples (terrainNoise), so it is the base of the GPU height field.
//
// Parity rules: FP_CONTRACT off (no fused multiply-add), no fast-math, expressions keep Java's order and types (int * double promotes to double).
#pragma OPENCL EXTENSION cl_khr_fp64 : enable
#pragma OPENCL FP_CONTRACT OFF

#define STRETCH_2D (-0.211324865405187)
#define SQUISH_2D (0.366025403784439)

static inline int nov_fast_floor(double x) {
    int xi = (int) x;
    return x < xi ? xi - 1 : xi;
}

static inline double nov_extrapolate2d(__global const int* perm, __global const int* perm2d, __global const double* grad2d, int xsb, int ysb, double dx, double dy) {
    int index = perm2d[(perm[xsb & 0xFF] + ysb) & 0xFF];
    return grad2d[index] * dx + grad2d[index + 1] * dy;
}

// OpenSimplexNoise.noise(double x, double y)
static inline double nov_simplex2(__global const int* perm, __global const int* perm2d, __global const double* grad2d, double x, double y) {
    double stretchOffset = (x + y) * STRETCH_2D;
    double xs = x + stretchOffset;
    double ys = y + stretchOffset;

    int xsb = nov_fast_floor(xs);
    int ysb = nov_fast_floor(ys);

    double squishOffset = (xsb + ysb) * SQUISH_2D;
    double xb = xsb + squishOffset;
    double yb = ysb + squishOffset;

    double xins = xs - xsb;
    double yins = ys - ysb;

    double inSum = xins + yins;

    double dx0 = x - xb;
    double dy0 = y - yb;

    double dx_ext, dy_ext;
    int xsv_ext, ysv_ext;

    double value = 0;

    double dx1 = dx0 - 1 - SQUISH_2D;
    double dy1 = dy0 - 0 - SQUISH_2D;
    double attn1 = 2 - dx1 * dx1 - dy1 * dy1;
    if (attn1 > 0) {
        attn1 *= attn1;
        value += attn1 * attn1 * nov_extrapolate2d(perm, perm2d, grad2d, xsb + 1, ysb + 0, dx1, dy1);
    }

    double dx2 = dx0 - 0 - SQUISH_2D;
    double dy2 = dy0 - 1 - SQUISH_2D;
    double attn2 = 2 - dx2 * dx2 - dy2 * dy2;
    if (attn2 > 0) {
        attn2 *= attn2;
        value += attn2 * attn2 * nov_extrapolate2d(perm, perm2d, grad2d, xsb + 0, ysb + 1, dx2, dy2);
    }

    if (inSum <= 1) {
        double zins = 1 - inSum;
        if (zins > xins || zins > yins) {
            if (xins > yins) {
                xsv_ext = xsb + 1;
                ysv_ext = ysb - 1;
                dx_ext = dx0 - 1;
                dy_ext = dy0 + 1;
            } else {
                xsv_ext = xsb - 1;
                ysv_ext = ysb + 1;
                dx_ext = dx0 + 1;
                dy_ext = dy0 - 1;
            }
        } else {
            xsv_ext = xsb + 1;
            ysv_ext = ysb + 1;
            dx_ext = dx0 - 1 - 2 * SQUISH_2D;
            dy_ext = dy0 - 1 - 2 * SQUISH_2D;
        }
    } else {
        double zins = 2 - inSum;
        if (zins < xins || zins < yins) {
            if (xins > yins) {
                xsv_ext = xsb + 2;
                ysv_ext = ysb + 0;
                dx_ext = dx0 - 2 - 2 * SQUISH_2D;
                dy_ext = dy0 + 0 - 2 * SQUISH_2D;
            } else {
                xsv_ext = xsb + 0;
                ysv_ext = ysb + 2;
                dx_ext = dx0 + 0 - 2 * SQUISH_2D;
                dy_ext = dy0 - 2 - 2 * SQUISH_2D;
            }
        } else {
            dx_ext = dx0;
            dy_ext = dy0;
            xsv_ext = xsb;
            ysv_ext = ysb;
        }
        xsb += 1;
        ysb += 1;
        dx0 = dx0 - 1 - 2 * SQUISH_2D;
        dy0 = dy0 - 1 - 2 * SQUISH_2D;
    }

    double attn0 = 2 - dx0 * dx0 - dy0 * dy0;
    if (attn0 > 0) {
        attn0 *= attn0;
        value += attn0 * attn0 * nov_extrapolate2d(perm, perm2d, grad2d, xsb, ysb, dx0, dy0);
    }

    double attn_ext = 2 - dx_ext * dx_ext - dy_ext * dy_ext;
    if (attn_ext > 0) {
        attn_ext *= attn_ext;
        value += attn_ext * attn_ext * nov_extrapolate2d(perm, perm2d, grad2d, xsv_ext, ysv_ext, dx_ext, dy_ext);
    }

    return value;
}

// OpenSimplexNoise.noise2(float, float) = (float) noise(x, y)
static inline float nov_simplex_noise2(__global const int* perm, __global const int* perm2d, __global const double* grad2d, float x, float y) {
    return (float) nov_simplex2(perm, perm2d, grad2d, (double) x, (double) y);
}

__kernel void simplex2_batch(__global const int* perm, __global const int* perm2d, __global const double* grad2d,
                             __global const float* xs, __global const float* ys, __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    out[gid] = nov_simplex_noise2(perm, perm2d, grad2d, xs[gid], ys[gid]);
}

// Benchmark kernel (go/no-go for the height port): one work item per column of a width x width block, summing `samples` simplex noise2 values the way
// computeHeight does (wx / scale + offset, float division), so the transfer per sample is one column's worth, as in a real height kernel.
__kernel void simplex_sum_columns(__global const int* perm, __global const int* perm2d, __global const double* grad2d,
                                  __global const float* scales, __global const float* offX, __global const float* offZ,
                                  const int samples, const int wx0, const int wz0, const int width,
                                  __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    int wx = wx0 + (gid % width);
    int wz = wz0 + (gid / width);
    float sum = 0.0f;
    for (int k = 0; k < samples; k++) {
        sum += nov_simplex_noise2(perm, perm2d, grad2d, wx / scales[k] + offX[k], wz / scales[k] + offZ[k]) * (float) (k + 1);
    }
    out[gid] = sum;
}
