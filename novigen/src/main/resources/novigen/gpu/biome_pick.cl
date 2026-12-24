// Novigen GPU biome pick, part 1: the climate and the noise inputs of NovigenBiomeSource.computeBiomeUnshrunk (pickInputs), ported line for line.
// Concatenated after noise2.cl and climate.cl. Same parity rules: FP_CONTRACT off, Java's evaluation order and types.
#pragma OPENCL EXTENSION cl_khr_fp64 : enable

#define NOV_CELL_RING 16

// CellNoise.valueNoise2D: int arithmetic wraps like Java (done unsigned, which has the same bits)
static inline double nov_value_noise2d(const int x, const int z, const long seed) {
    int lin = (int) ((uint) 1619 * (uint) x + (uint) 6971 * (uint) z);
    ulong n = ((ulong) (long) lin + (ulong) 1013 * (ulong) seed) & (ulong) 0x7fffffff;
    n = (n >> 13) ^ n;
    ulong m = (n * (n * n * (ulong) 60493 + (ulong) 19990303) + (ulong) 1376312589) & (ulong) 0x7fffffff;
    return 1.0 - ((double) m / 1073741824.0);
}

// CellNoise.noise(x, z, frequency = 1.0) with jitter != 1 and no distance output: the value noise of the nearest feature point's cell
static inline float nov_cell_noise(const long seed, const long seedOffset, const double jitter, double x, double z) {
    int xInt = x > 0.0 ? (int) x : (int) x - 1;
    int zInt = z > 0.0 ? (int) z : (int) z - 1;
    double minDist = 32000000.0;
    int cellX = 0;
    int cellZ = 0;
    for (int zCur = zInt - 2; zCur <= zInt + 2; zCur++) {
        for (int xCur = xInt - 2; xCur <= xInt + 2; xCur++) {
            double xPos = xCur + nov_value_noise2d(xCur, zCur, seed) * jitter;
            double zPos = zCur + nov_value_noise2d(xCur, zCur, seedOffset) * jitter;
            double xDist = xPos - x;
            double zDist = zPos - z;
            double dist = xDist * xDist + zDist * zDist;
            if (dist < minDist) {
                minDist = dist;
                cellX = xCur;
                cellZ = zCur;
            }
        }
    }
    return (float) nov_value_noise2d(cellX, cellZ, seed);
}

// NovigenBiomeSource.roundedCellValue; ring = the 16 (cos, sin) pairs of CELL_RING, seed and seedOffset = the two hash seeds of the biome cell CellNoise
static inline float nov_rounded_cell_value(__global const int* p, __global const float* g2, __global const double* ring, const long seed, const long seedOffset,
                                           const double jitter, const double sizeFactor, const double roundRadius, const double x, const double z, const double scale) {
    double cell = 190.0 * scale * sizeFactor;
    double wx = x + nov_noise2(p, g2, (float) (x / (cell * 0.58) + 7.7), (float) (z / (cell * 0.58) - 3.1)) * (cell * 0.23);
    double wz = z + nov_noise2(p, g2, (float) (x / (cell * 0.58) - 55.5), (float) (z / (cell * 0.58) + 21.9)) * (cell * 0.23);
    float centre = nov_cell_noise(seed, seedOffset, jitter, wx / cell, wz / cell);
    double rr = cell * roundRadius;
    float best = centre;
    float bestW = 4.0f;
    float ids[NOV_CELL_RING];
    float ws[NOV_CELL_RING];
    int n = 0;
    for (int r = 0; r < NOV_CELL_RING; r++) {
        float v = nov_cell_noise(seed, seedOffset, jitter, (wx + ring[r * 2] * rr) / cell, (wz + ring[r * 2 + 1] * rr) / cell);
        int k = 0;
        while (k < n && ids[k] != v) k++;
        if (k == n) {
            ids[n] = v;
            ws[n] = 0.0f;
            n++;
        }
        ws[k] += 1.0f;
    }
    for (int k = 0; k < n; k++) {
        float w = ws[k] + (ids[k] == centre ? 4.0f : 0.0f);
        if (w > bestW) {
            bestW = w;
            best = ids[k];
        }
    }
    return best;
}

static inline double nov_clamp01d(const double v) {
    double a = v < 0.999999 ? v : 0.999999; // Math.min(0.999999, v)
    return 0.0 > a ? 0.0 : a;               // Math.max(0.0, .)
}

// NovigenBiomeSource.pickInputs(wbx, wbz, scale) -> {detail, subDetail, flavT, flavR, tPick}
static inline void nov_pick_inputs(__global const int* p, __global const float* g2, __global const double* ring, const long seed, const long seedOffset,
                                   const double jitter, const double sizeFactor, const double roundRadius, const double wbx, const double wbz, const double scale, double* out) {
    double edgeX = (nov_noise2(p, g2, (float) (wbx / 24.0 + 41.0), (float) (wbz / 24.0 - 73.0)) * 0.75
            + nov_noise2(p, g2, (float) (wbx / 9.0 - 5.0), (float) (wbz / 9.0 + 19.0)) * 0.25) * 14.0;
    double edgeZ = (nov_noise2(p, g2, (float) (wbx / 24.0 - 97.0), (float) (wbz / 24.0 + 13.0)) * 0.75
            + nov_noise2(p, g2, (float) (wbx / 9.0 + 29.0), (float) (wbz / 9.0 - 61.0)) * 0.25) * 14.0;
    double detail = nov_clamp01d((nov_rounded_cell_value(p, g2, ring, seed, seedOffset, jitter, sizeFactor, roundRadius, wbx + edgeX, wbz + edgeZ, scale) + 1.0) * 0.5);
    double subDetail = nov_clamp01d((nov_noise2(p, g2, (float) (wbx / (170.0 * scale)), (float) (wbz / (170.0 * scale))) + 1.0) * 0.5);
    double flavT = nov_noise2(p, g2, (float) ((wbx + 4421.0) / 650.0), (float) ((wbz - 9137.0) / 650.0));
    double flavR = nov_noise2(p, g2, (float) ((wbx - 2203.0) / 950.0), (float) ((wbz + 6329.0) / 950.0));
    double pickNoise = nov_noise2(p, g2, (float) (wbx / 700.0 + 77.0), (float) (wbz / 700.0 - 29.0));
    double pickShift = 9.0 + fmin(4.0, floor((pickNoise + 1.0) * 2.5)) * 0.23;
    double tPick = nov_clamp01d(detail + pickShift - floor(detail + pickShift));
    out[0] = detail;
    out[1] = subDetail;
    out[2] = flavT;
    out[3] = flavR;
    out[4] = tPick;
}

// cellParams: {jitter, CELL_SIZE_FACTOR, CELL_ROUND_RADIUS, scale}. out per column: temp, rain, wbx, wbz, detail, subDetail, flavT, flavR, tPick
__kernel void pick_inputs_block(__global const int* p, __global const float* g2, __global const double* climateParams, __global const double* ring,
                                __global const double* cellParams, const long seed, const long seedOffset,
                                const int x0, const int z0, const int w, __global double* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    double c[4];
    nov_climate_at(p, g2, climateParams, x0 + (gid % w), z0 + (gid / w), c);
    double in[5];
    nov_pick_inputs(p, g2, ring, seed, seedOffset, cellParams[0], cellParams[1], cellParams[2], c[2], c[3], cellParams[3], in);
    for (int k = 0; k < 4; k++) out[gid * 9 + k] = c[k];
    for (int k = 0; k < 5; k++) out[gid * 9 + 4 + k] = in[k];
}
