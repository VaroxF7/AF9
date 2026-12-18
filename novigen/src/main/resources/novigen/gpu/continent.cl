// Novigen GPU continent kernel: ContinentalNoise.getValue(x, y) for a block of columns. Concatenated after noise2.cl (the Perlin noise of the warp).
//
// The point fields (PoissonPointNoise, IslandPointNoise) are not run here. They are hashed, cached and recursive, and the points are few: the CPU
// computes, once per block, the points each query cell sees (exactly what the CPU path's own region() returns, in the same order) and passes them in
// as tables. The kernel does the part that costs per column: the domain warp, the nearest-field search over the table, the separation of two
// continents, and the island field. Every expression keeps Java's order and double/float types. FP_CONTRACT is off (noise2.cl).
//
// Anything the kernel cannot answer exactly returns NaN and the host gives the block back to the CPU: a query cell outside the tables, or a
// hypot operand outside the range the port covers (a ratio over 2^60, a magnitude over 2^500 or under 2^-500).

#pragma OPENCL EXTENSION cl_khr_fp64 : enable

static inline int nov_hi(double d) {
    return (int) (as_ulong(d) >> 32);
}

static inline double nov_with_hi(int hi) {
    return as_double(((ulong) (uint) hi) << 32);
}

// StrictMath.hypot (fdlibm e_hypot) for finite operands in the range described above; `bad` is set when the operands are out of that range.
static inline double nov_hypot(double x, double y, int* bad) {
    double a = fabs(x);
    double b = fabs(y);
    if (b > a) {
        double tmp = a;
        a = b;
        b = tmp;
    }
    int ha = nov_hi(a);
    int hb = nov_hi(b);
    if ((ha - hb) > 0x3c00000) return a + b;
    if (a > 1.0e150 || (b < 1.0e-150 && b != 0.0)) {
        *bad = 1;
        return 0.0;
    }
    if (b == 0.0) return a;
    double w = a - b;
    double t1, t2, y1, y2;
    if (w > b) {
        t1 = nov_with_hi(ha);
        t2 = a - t1;
        w = sqrt(t1 * t1 - (b * (-b) - t2 * (a + t1)));
    } else {
        a = a + a;
        y1 = nov_with_hi(hb);
        y2 = b - y1;
        t1 = nov_with_hi(ha + 0x00100000);
        t2 = a - t1;
        w = sqrt(t1 * y1 - (w * (-w) - (t1 * y2 + t2 * b)));
    }
    return w;
}

// Math.max / Math.min for doubles that are not NaN: they order -0.0 below 0.0, which fmax / fmin do not promise
static inline double nov_jmax(double a, double b) {
    if (a > b) return a;
    if (b > a) return b;
    return (as_ulong(a) >> 63) ? b : a;
}

static inline double nov_jmin(double a, double b) {
    if (a < b) return a;
    if (b < a) return b;
    return (as_ulong(a) >> 63) ? a : b;
}

static inline int nov_floor_d(double value) {
    int integer = (int) value;
    return value < (double) integer ? integer - 1 : integer;
}

// ContinentalNoise.warp(x, y): the warped plane position (before the offset is added)
static inline void nov_continent_warp(__global const int* px, __global const float* gx, __global const int* py, __global const float* gy,
                                      double x, double y, double warpScale, double warpStrength, double* outX, double* outY) {
    double noiseX = x / warpScale;
    double noiseY = y / warpScale;
    *outX = x + nov_noise2(px, gx, (float) noiseX, (float) noiseY) * warpStrength
            + nov_noise2(px, gx, (float) (noiseX * 2.0), (float) (noiseY * 2.0)) * warpStrength;
    *outY = y + nov_noise2(py, gy, (float) noiseX, (float) noiseY) * warpStrength
            + nov_noise2(py, gy, (float) (noiseX * 2.0), (float) (noiseY * 2.0)) * warpStrength;
}

// ContinentalNoise.slope(cx, cz, radius, value, wx, wz, shifted)
static inline double nov_continent_slope(double cx, double cz, double radius, double value, double offX, double offY,
                                         double s0, double s1, double s2, double s3, double maxSlope, int* bad) {
    double dx = radius - nov_hypot(s0 + offX - cx, s1 + offY - cz, bad) - value;
    double dz = radius - nov_hypot(s2 + offX - cx, s3 + offY - cz, bad) - value;
    return nov_jmin(maxSlope, nov_jmax(0.25, nov_hypot(dx, dz, bad) / 8.0));
}

// ContinentalNoise.getValue(x, y) as a float, or NaN when this column cannot be answered exactly.
// params: warpScale, warpStrength, offsetX, offsetY, cellSize, maximumIslandWidth, minContinentGap, maxFieldSlope
static inline float nov_continent_at(__global const int* px, __global const float* gx, __global const int* py, __global const float* gy,
                                     __global const int* contOff, __global const double* cont, __global const int* islOff, __global const double* isl,
                                     __global const double* params, int cx0, int cz0, int nx, int nz, int x, int y) {
    const double warpScale = params[0], warpStrength = params[1], offX = params[2], offY = params[3];
    const double cellSize = params[4], maxIsland = params[5], minGap = params[6], maxSlope = params[7];

    double warpedX, warpedY;
    nov_continent_warp(px, gx, py, gy, (double) x, (double) y, warpScale, warpStrength, &warpedX, &warpedY);
    const double wx = warpedX + offX;
    const double wz = warpedY + offY;

    // the query cell and its tables
    const int qx = nov_floor_d(wx / cellSize);
    const int qz = nov_floor_d(wz / cellSize);
    if (qx < cx0 || qz < cz0 || qx >= cx0 + nx || qz >= cz0 + nz) return NAN;
    const int cell = (qz - cz0) * nx + (qx - cx0);

    // PoissonPointNoise.sampleMaxFieldTwo with ContinentalNoise.continentRadii (the radius comes in the table)
    double best = -INFINITY, second = -INFINITY;
    double bx = 0, bz = 0, br = 0, sx = 0, sz = 0, sr = 0;
    for (int i = contOff[cell]; i < contOff[cell + 1]; i++) {
        double cx = cont[i * 3], cz = cont[i * 3 + 1], radius = cont[i * 3 + 2];
        double dx = cx - wx;
        double dz = cz - wz;
        double value = radius - sqrt(dx * dx + dz * dz);
        if (value > best) {
            second = best; sx = bx; sz = bz; sr = br;
            best = value; bx = cx; bz = cz; br = radius;
        } else if (value > second) {
            second = value; sx = cx; sz = cz; sr = radius;
        }
    }

    // ContinentalNoise.separatedContinent
    int bad = 0;
    double continent;
    if (!(second > -INFINITY)) {
        continent = best;
    } else if (best + second < -minGap * 3.0) {
        continent = best;
    } else {
        double h = 8.0;
        double s0, s1, s2, s3;
        nov_continent_warp(px, gx, py, gy, (double) x + h, (double) y, warpScale, warpStrength, &s0, &s1);
        nov_continent_warp(px, gx, py, gy, (double) x, (double) y + h, warpScale, warpStrength, &s2, &s3);
        double slope1 = nov_continent_slope(bx, bz, br, best, offX, offY, s0, s1, s2, s3, maxSlope, &bad);
        double slope2 = nov_continent_slope(sx, sz, sr, second, offX, offY, s0, s1, s2, s3, maxSlope, &bad);
        double blocks1 = nov_jmax(0.0, -best / slope1);
        double blocks2 = nov_jmax(0.0, -second / slope2);
        double shortfall = minGap * 0.5 - (blocks1 + blocks2) * 0.5;
        if (shortfall <= 0.0) continent = best;
        else continent = best - shortfall * (slope1 + slope2) * 0.5;
    }
    if (bad) return NAN;

    if (continent >= maxIsland) return (float) continent;

    // IslandPointNoise.sample
    double ibest = -DBL_MAX;
    for (int i = islOff[cell]; i < islOff[cell + 1]; i++) {
        double ix = isl[i * 3], iz = isl[i * 3 + 1], width = isl[i * 3 + 2];
        double dx = wx - ix;
        double dz = wz - iz;
        double distanceSquared = dx * dx + dz * dz;
        if (ibest != -DBL_MAX) {
            double improvementRadius = width - ibest;
            if (improvementRadius <= 0.0 || distanceSquared >= improvementRadius * improvementRadius) continue;
        }
        double value = width - sqrt(distanceSquared);
        if (value > ibest) ibest = value;
    }
    return (float) nov_jmax(continent, ibest);
}

// A w-wide block of columns whose first column is (x0, z0): out[row * w + col] = getValue(x0 + col, z0 + row)
__kernel void continent_value(__global const int* px, __global const float* gx, __global const int* py, __global const float* gy,
                              __global const int* contOff, __global const double* cont, __global const int* islOff, __global const double* isl,
                              __global const double* params,
                              const int x0, const int z0, const int w, const int cx0, const int cz0, const int nx, const int nz,
                              __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    out[gid] = nov_continent_at(px, gx, py, gy, contOff, cont, islOff, isl, params, cx0, cz0, nx, nz, x0 + (gid % w), z0 + (gid / w));
}

// NovigenTerrain.gridContinent for a gw-wide block of grid points whose first is (gx0, gz0) (16-block spacing): the blurred continent value, in the
// exact float order of Java: centre twice, the four axis neighbours at 40, the four diagonals at 28, summed left to right, over 10.
__kernel void continent_grid(__global const int* px, __global const float* gx, __global const int* py, __global const float* gy,
                             __global const int* contOff, __global const double* cont, __global const int* islOff, __global const double* isl,
                             __global const double* params,
                             const int gx0, const int gz0, const int gw, const int cx0, const int cz0, const int nx, const int nz,
                             __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    const int lx = (gx0 + (gid % gw)) * 16;
    const int lz = (gz0 + (gid / gw)) * 16;
    const int r = 40, d = 28;
#define V(ax, az) nov_continent_at(px, gx, py, gy, contOff, cont, islOff, isl, params, cx0, cz0, nx, nz, (ax), (az))
    float sum = V(lx, lz) * 2.0f
            + V(lx + r, lz) + V(lx - r, lz) + V(lx, lz + r) + V(lx, lz - r)
            + V(lx + d, lz + d) + V(lx - d, lz + d) + V(lx + d, lz - d) + V(lx - d, lz - d);
#undef V
    out[gid] = sum / 10.0f;
}

// Parity test support: StrictMath.hypot for pairs of doubles; NaN where the port does not cover the operands.
__kernel void hypot_batch(__global const double* xs, __global const double* ys, __global double* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    int bad = 0;
    double r = nov_hypot(xs[gid], ys[gid], &bad);
    out[gid] = bad ? NAN : r;
}
