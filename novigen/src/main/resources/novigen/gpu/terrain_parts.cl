// Novigen GPU kernels: the building blocks of NovigenTerrain.computeHeight that need only the terrain noise (rivers, canyon, islands, coast, shore),
// ported line for line from novigen.worldgen.NovigenTerrain. Requires simplex2.cl to be concatenated before this file.
//
// Java float rules kept: int * float and int / float convert the int first; float literals carry f; Math.min/max/abs map to fmin/fmax/fabs;
// Math.round(float) is exact (see nov_round) and not floor(x + 0.5f), which is wrong for 0.49999997f.

#define NP __global const int* perm, __global const int* perm2d, __global const double* grad2d
#define NA perm, perm2d, grad2d
#define NZ(x, y) nov_simplex_noise2(NA, (x), (y))

static inline float nov_smooth(float edge0, float edge1, float x) {
    float t = fmax(0.0f, fmin(1.0f, (x - edge0) / (edge1 - edge0)));
    return t * t * (3.0f - 2.0f * t);
}

static inline float nov_smoother(float edge0, float edge1, float x) {
    float t = fmax(0.0f, fmin(1.0f, (x - edge0) / (edge1 - edge0)));
    return t * t * t * (t * (t * 6.0f - 15.0f) + 10.0f);
}

static inline float nov_tlerp(float a, float b, float t) {
    return a + (b - a) * t;
}

// Math.round(float): floor(x + 1/2) computed exactly
static inline int nov_round(float x) {
    float f = floor(x);
    int r = (int) f;
    return (x - f >= 0.5f) ? r + 1 : r;
}

static inline float nov_smin(float a, float b, float k) {
    float h = fmax(k - fabs(a - b), 0.0f) / k;
    return fmin(a, b) - h * h * k * 0.25f;
}

static inline float nov_warp_x(NP, int wx, int wz, float scale, float amp) {
    return wx + NZ(wx * scale + 713.0f, wz * scale - 291.0f) * amp;
}

static inline float nov_warp_z(NP, int wx, int wz, float scale, float amp) {
    return wz + NZ(wx * scale - 1337.0f, wz * scale + 4021.0f) * amp;
}

static inline float nov_canyon_height(NP, int wx, int wz, int seaLevel) {
    float fx = nov_warp_x(NA, wx, wz, 0.0016f, 60.0f);
    float fz = nov_warp_z(NA, wx, wz, 0.0016f, 60.0f);
    float q = fmin(1.0f, fabs(NZ((fx + 2000.0f) / 260.0f, (fz - 900.0f) / 260.0f)) * 3.2f);
    float r = fmax(-6.0f, fmin(6.0f, NZ(wx / 70.0f, wz / 70.0f) * 50.0f));
    float b = (14.0f + r) * q;
    float hn = NZ(wx / 12.0f, wz / 12.0f) * 0.5f;
    if (b > 0.0f) {
        b += hn * fmin(b, 6.0f);
    }
    float total = 0.0f;
    const float steps[3] = {4.0f, 10.0f, 15.5f};
    for (int i = 0; i < 3; i++) {
        float s = steps[i];
        if (b > s && q > 0.55f + s * 0.012f + hn * 0.2f) {
            total += fmin(b - s, 0.5f) * 13.0f;
        }
    }
    float h = seaLevel + 6.0f + b + total;
    float channel = 1.0f - nov_smooth(0.06f, 0.13f, q);
    return nov_tlerp(h, seaLevel - 2.5f, channel);
}

static inline float nov_river_field(NP, float wx, float wz) {
    float rx = wx
            + NZ(wx * 0.00055f + 11.3f, wz * 0.00055f - 7.1f) * 210.0f
            + NZ(wx * 0.0017f - 3.7f, wz * 0.0017f + 19.2f) * 65.0f;
    float rz = wz
            + NZ(wx * 0.00055f - 23.1f, wz * 0.00055f + 14.8f) * 210.0f
            + NZ(wx * 0.0017f + 8.9f, wz * 0.0017f - 12.4f) * 65.0f;
    rx += NZ(wx * 0.011f + 41.0f, wz * 0.011f - 17.0f) * 20.0f + NZ(wx * 0.04f - 5.0f, wz * 0.04f + 9.0f) * 3.0f;
    rz += NZ(wx * 0.011f - 29.0f, wz * 0.011f + 53.0f) * 20.0f + NZ(wx * 0.04f + 13.0f, wz * 0.04f - 21.0f) * 3.0f;
    return NZ((rx + 4096.0f) * 0.0011f, (rz - 4096.0f) * 0.0011f);
}

// Math.hypot(double, double): sqrt of the sum of squares in double (fdlibm's hypot agrees with it except in the last bit of rare doubles, which the
// (float) cast hides; the parity test counts any column where it does not)
static inline double nov_hypot(double a, double b) {
    return sqrt(a * a + b * b);
}

static inline float nov_river_block_distance(NP, int wx, int wz) {
    float v = nov_river_field(NA, wx, wz);
    float vx1 = nov_river_field(NA, wx + 6.0f, wz);
    float vx0 = nov_river_field(NA, wx - 6.0f, wz);
    float vz1 = nov_river_field(NA, wx, wz + 6.0f);
    float vz0 = nov_river_field(NA, wx, wz - 6.0f);
    float gx = (vx1 - vx0) / 12.0f;
    float gz = (vz1 - vz0) / 12.0f;
    float grad = (float) nov_hypot((double) gx, (double) gz);
    float d = fabs(v) / fmax(0.00055f, grad);
    d += NZ(wx / 9.0f + 61.0f, wz / 9.0f - 23.0f) * 0.9f + NZ(wx / 3.7f - 8.0f, wz / 3.7f + 44.0f) * 0.3f;
    return fmax(0.0f, d);
}

static inline float nov_river_pool(NP, int wx, int wz) {
    return nov_smooth(0.5f, 0.8f, NZ(wx / 90.0f + 5.0f, wz / 90.0f + 31.0f) * 0.5f + 0.5f);
}

static inline float nov_river_half_width(NP, int wx, int wz) {
    float region = NZ(wx / 520.0f + 99.0f, wz / 520.0f) * 0.5f + 0.5f;
    float base = 3.0f + 6.5f * region;
    float reach = 0.45f + 1.05f * (NZ(wx / 150.0f - 17.0f, wz / 150.0f + 43.0f) * 0.5f + 0.5f);
    float along = 0.7f + 0.6f * (NZ(wx / 38.0f + 13.0f, wz / 38.0f - 71.0f) * 0.5f + 0.5f);
    return base * reach * along + nov_river_pool(NA, wx, wz) * 5.0f;
}

static inline float nov_river_max_depth(NP, int wx, int wz) {
    float t = NZ(wx / 95.0f + 29.0f, wz / 95.0f - 53.0f) * 0.5f + 0.5f;
    float f = NZ(wx / 31.0f - 7.0f, wz / 31.0f + 11.0f) * 0.5f + 0.5f;
    float d = 1.0f + 5.5f * (float) pow((double) t, 1.5) + 1.5f * f + nov_river_pool(NA, wx, wz) * 2.0f;
    return fmax(1.0f, fmin(8.0f, d));
}

// Narrow coves and inlets cut into the coast (NovigenTerrain.coastNotch)
static inline float nov_coast_notch(NP, int wx, int wz) {
    float line = 1.0f - fabs(NZ(wx / 52.0f + 19.0f, wz / 52.0f - 61.0f));
    float where = nov_smooth(-0.1f, 0.4f, NZ(wx / 300.0f - 13.0f, wz / 300.0f + 37.0f));
    return 20.0f * nov_smooth(0.86f, 0.96f, line) * where;
}

// Regional hard-rock / soft coast noise (NovigenTerrain.cliffNoise)
static inline float nov_cliff_noise(NP, int wx, int wz) {
    return NZ(wx / 980.0f + 503.0f, wz / 980.0f - 261.0f) * 0.8f + NZ(wx / 300.0f - 29.0f, wz / 300.0f + 77.0f) * 0.25f;
}

static inline float nov_coast_ragged(NP, int wx, int wz) {
    float rug = nov_smooth(0.02f, 0.32f, nov_cliff_noise(NA, wx, wz));
    float fine = 0.55f + 1.9f * rug;
    float spike = 1.0f - fabs(NZ(wx / 29.0f + 61.0f, wz / 29.0f - 83.0f));
    return NZ(wx / 420.0f - 53.0f, wz / 420.0f + 91.0f) * 42.0f
            + NZ(wx / 150.0f + 31.0f, wz / 150.0f - 17.0f) * 24.0f
            + NZ(wx / 46.0f - 7.0f, wz / 46.0f + 23.0f) * 12.0f * fine
            + NZ(wx / 15.0f + 3.0f, wz / 15.0f - 41.0f) * 4.0f * fine
            + (spike * spike - 0.5f) * 18.0f * rug
            - nov_coast_notch(NA, wx, wz);
}

static inline float nov_blob_island_field(NP, int wx, int wz, float cell, float minR, float rangeR, float empty, float salt) {
    float fx = wx + NZ(wx / 260.0f + 83.0f, wz / 260.0f - 29.0f) * 55.0f + NZ(wx / 90.0f - 17.0f, wz / 90.0f + 61.0f) * 20.0f
            + NZ(wx / 33.0f + 5.0f, wz / 33.0f - 71.0f) * 7.0f;
    float fz = wz + NZ(wx / 260.0f - 47.0f, wz / 260.0f + 71.0f) * 55.0f + NZ(wx / 90.0f + 37.0f, wz / 90.0f - 13.0f) * 20.0f
            + NZ(wx / 33.0f - 29.0f, wz / 33.0f + 19.0f) * 7.0f;
    float gx = fx / cell - 0.5f;
    float gz = fz / cell - 0.5f;
    int ci = nov_round(gx);
    int cj = nov_round(gz);
    float best = -9999.0f;
    for (int dj = -1; dj <= 1; dj++) {
        for (int di = -1; di <= 1; di++) {
            int i = ci + di;
            int j = cj + dj;
            float jx = NZ(i * 61.7f + 11.3f + salt, j * 47.3f - 5.9f);
            float jz = NZ(i * 53.1f - 207.7f + salt, j * 71.9f + 93.1f);
            float u = NZ(i * 37.9f + 501.3f + salt, j * 43.7f - 311.9f) * 0.5f + 0.5f;
            if (u < empty) continue;
            float t = (u - empty) / (1.0f - empty);
            float radius = minR + t * t * rangeR;
            float cx = (i + 0.5f + jx * 0.3f) * cell;
            float cz = (j + 0.5f + jz * 0.3f) * cell;
            float dx = fx - cx;
            float dz = fz - cz;
            float v = radius - sqrt(dx * dx + dz * dz);
            if (v > best) best = v;
        }
    }
    return best;
}

static inline float nov_island_field(NP, int wx, int wz) {
    float region = NZ(wx / 1500.0f + 411.0f, wz / 1500.0f - 173.0f) * 0.5f + 0.5f;
    float cluster = nov_smooth(0.34f, 0.72f, region);
    if (cluster <= 0.02f) {
        return -9999.0f;
    }
    float variety = NZ(wx / 520.0f - 63.0f, wz / 520.0f + 207.0f) * 0.5f + 0.5f;
    float blob = nov_blob_island_field(NA, wx, wz, 1100.0f, 150.0f + 60.0f * variety, 230.0f, 0.4f, 4000.0f);
    if (blob <= -9000.0f) {
        return -9999.0f;
    }
    return blob / 0.3f - 700.0f * (1.0f - nov_smooth(0.02f, 0.70f, cluster));
}

static inline float nov_open_island_field(NP, int wx, int wz) {
    return nov_blob_island_field(NA, wx, wz, 1000.0f, 120.0f, 280.0f, 0.45f, 0.0f);
}

// ---- Mega archipelago continents: NovigenArchipelago and NovigenTerrain.archipelagoCoast / islandHillWeight, ported line for line ----
// NOV_ARCHIPELAGO: 1 when the continents are mega archipelagos (NovigenConfig.archipelagoContinents).
// NOV_SPARSE_MODE: 0 = every continent Normal (share <= 0), 2 = every continent Sparse (share >= 1), 1 = mixed by the regional noise against
// NOV_SPARSE_Q (NovigenArchipelago.shareThreshold(share), passed as the exact Java float). All three come from NovigenGpuConfig.kernelDefines.
#ifndef NOV_ARCHIPELAGO
#error "NOV_ARCHIPELAGO is not defined: prepend NovigenGpuConfig.kernelDefines() to the program source"
#endif

#define NOV_ARCH_G 1.67f
#define NOV_ARCH_REACH -600.0f
#define NOV_ARCH_OUTER_REACH 130.0f

static inline float nov_smax(float a, float b, float k) {
    return -nov_smin(-a, -b, k);
}

static inline float nov_arch_sound(NP, int wx, int wz, float lam, float warpLam, float warpAmp, float salt) {
    float fine = warpLam * 0.37f;
    float fx = wx + NZ(wx / warpLam + salt, wz / warpLam - 71.0f) * warpAmp
            + NZ(wx / fine - 13.0f, wz / fine + salt) * (warpAmp * 0.35f);
    float fz = wz + NZ(wx / warpLam - 301.0f, wz / warpLam + salt) * warpAmp
            + NZ(wx / fine + salt, wz / fine + 59.0f) * (warpAmp * 0.35f);
    return fabs(NZ(fx / lam + 37.0f, fz / lam - salt)) * lam / NOV_ARCH_G;
}

static inline float nov_arch_unit(NP, int wx, int wz, float lam, float salt) {
    return NZ(wx / lam + salt, wz / lam - salt * 0.5f) * 0.5f + 0.5f;
}

static inline float nov_arch_fine_ragged(NP, int wx, int wz) {
    return NZ(wx / 21.0f + 811.0f, wz / 21.0f - 377.0f) * 3.0f + NZ(wx / 7.0f - 97.0f, wz / 7.0f + 613.0f) * 1.2f;
}

static inline float nov_arch_hills(NP, int wx, int wz, float lam, float third, float salt) {
    float wl = lam * 1.4f;
    float wa = lam * 0.55f;
    float fx = wx + NZ(wx / wl + salt, wz / wl + 191.0f) * wa;
    float fz = wz + NZ(wx / wl - 487.0f, wz / wl + salt) * wa;
    float l2 = lam * 0.4f;
    float l3 = lam * 0.16f;
    return (NZ(fx / lam - salt, fz / lam + 23.0f)
            + NZ(fx / l2 + 71.0f, fz / l2 - salt) * 0.4f
            + NZ(fx / l3 - 5.0f, fz / l3 + salt) * third) / 1.15f;
}

static inline float nov_arch_normal(NP, float ac, float typeEdge, int wx, int wz) {
    float w1 = 22.0f + 70.0f * nov_arch_unit(NA, wx, wz, 405.0f, 911.0f) + 0.30f * fmax(0.0f, 450.0f - ac);
    float a = nov_smin(ac, nov_arch_sound(NA, wx, wz, 1035.0f, 540.0f, 440.0f, 1201.0f) - w1, 25.0f);
    float heart = fmin(ac, typeEdge + 500.0f);
    float core = nov_smooth(700.0f, 1300.0f, heart);
    if (core > 0.0f) a += (heart - a) * core;
    float z2 = nov_smooth(800.0f, 300.0f, ac);
    if (z2 > 0.0f) {
        float w2 = 10.0f + 30.0f * nov_arch_unit(NA, wx, wz, 225.0f, 1733.0f);
        float fine = nov_smin(a, nov_arch_sound(NA, wx, wz, 383.0f, 270.0f, 207.0f, 2459.0f) - w2, 25.0f);
        a += (fine - a) * z2;
    }
    if (a > 65.0f) return a;
    float m = nov_smooth(-260.0f, -60.0f, ac);
    if (m <= 0.0f) return a;
    float lam = 95.0f;
    float tIslet = 0.36f + 0.25f * nov_smooth(-60.0f, -300.0f, ac);
    float islet = (nov_arch_hills(NA, wx, wz, lam, 0.0f, 3371.0f) - tIslet) * lam / (NOV_ARCH_G * 1.05f) + nov_arch_fine_ragged(NA, wx, wz);
    return a + (nov_smax(a, islet, 10.0f) - a) * m;
}

static inline float nov_arch_sparse(NP, float ac, int wx, int wz) {
    float lam = 330.0f;
    float tIsland = 0.25f - 0.29f * nov_smooth(-200.0f, 1800.0f, ac);
    float island = (nov_arch_hills(NA, wx, wz, lam, 0.04f, 4127.0f) - tIsland) * lam / (NOV_ARCH_G * 1.05f);
    float split = nov_arch_sound(NA, wx, wz, 212.0f, 171.0f, 127.0f, 5303.0f) - (10.0f + 14.0f * nov_arch_unit(NA, wx, wz, 135.0f, 6151.0f));
    island = nov_smin(island, split, 12.0f) + nov_arch_fine_ragged(NA, wx, wz);
    float reach = NOV_ARCH_OUTER_REACH * nov_smooth(-500.0f, -100.0f, ac);
    return nov_smin(ac + reach, island, 40.0f);
}

static inline float nov_arch_coast(NP, float ac, int wx, int wz) {
    if (ac < NOV_ARCH_REACH) return ac;
    float t = 0.0f;
    float typeEdge = FLT_MAX;
#if NOV_SPARSE_MODE == 2
    t = 1.0f;
#elif NOV_SPARSE_MODE == 1
    {
        float s = NZ(wx / 3150.0f + 517.0f, wz / 3150.0f - 233.0f);
        t = nov_smooth(NOV_SPARSE_Q - 0.12f, NOV_SPARSE_Q + 0.12f, s);
        typeEdge = (NOV_SPARSE_Q - 0.12f - s) * (3150.0f / NOV_ARCH_G);
    }
#endif
    float normal = t < 1.0f ? nov_arch_normal(NA, ac, typeEdge, wx, wz) : 0.0f;
    float sparse = t > 0.0f ? nov_arch_sparse(NA, ac, wx, wz) : 0.0f;
    return normal + (sparse - normal) * t;
}

// NovigenTerrain.clusterIslandDistance: the islands of the archipelago regions as a distance field, capped at -520
static inline float nov_cluster_island_distance(NP, int wx, int wz) {
    float fx = wx + NZ(wx / 260.0f + 83.0f, wz / 260.0f - 29.0f) * 55.0f + NZ(wx / 90.0f - 17.0f, wz / 90.0f + 61.0f) * 20.0f
            + NZ(wx / 33.0f + 5.0f, wz / 33.0f - 71.0f) * 7.0f;
    float fz = wz + NZ(wx / 260.0f - 47.0f, wz / 260.0f + 71.0f) * 55.0f + NZ(wx / 90.0f + 37.0f, wz / 90.0f - 13.0f) * 20.0f
            + NZ(wx / 33.0f - 29.0f, wz / 33.0f + 19.0f) * 7.0f;
    float gx = fx / 1100.0f - 0.5f;
    float gz = fz / 1100.0f - 0.5f;
    int ci = nov_round(gx);
    int cj = nov_round(gz);
    float best = -520.0f;
    for (int dj = -1; dj <= 1; dj++) {
        for (int di = -1; di <= 1; di++) {
            int i = ci + di;
            int j = cj + dj;
            float u = NZ(i * 37.9f + 501.3f + 4000.0f, j * 43.7f - 311.9f) * 0.5f + 0.5f;
            if (u < 0.4f) continue;
            float jx = NZ(i * 61.7f + 11.3f + 4000.0f, j * 47.3f - 5.9f);
            float jz = NZ(i * 53.1f - 207.7f + 4000.0f, j * 71.9f + 93.1f);
            float cx = (i + 0.5f + jx * 0.3f) * 1100.0f;
            float cz = (j + 0.5f + jz * 0.3f) * 1100.0f;
            float cluster = nov_smooth(0.34f, 0.72f, NZ(cx / 1500.0f + 411.0f, cz / 1500.0f - 173.0f) * 0.5f + 0.5f);
            if (cluster < 0.25f) continue;
            float variety = NZ(cx / 520.0f - 63.0f, cz / 520.0f + 207.0f) * 0.5f + 0.5f;
            float t = (u - 0.4f) / (1.0f - 0.4f);
            float radius = (150.0f + 60.0f * variety + t * t * 230.0f) * (0.6f + 0.4f * nov_smooth(0.25f, 0.70f, cluster));
            float dx = fx - cx;
            float dz = fz - cz;
            float v = radius - sqrt(dx * dx + dz * dz);
            if (v > best) best = v;
        }
    }
    return best;
}

static inline float nov_archipelago_coast(NP, float ac, int wx, int wz) {
    float coast = nov_arch_coast(NA, ac, wx, wz);
    float near = 400.0f * nov_smooth(-1100.0f, -500.0f, ac);
    float clear1 = fmax(0.0f, 24.0f + near + coast);
    float i1 = fmax(nov_cluster_island_distance(NA, wx, wz), -520.0f) - clear1;
    if (i1 > coast) coast = i1;
    float clear2 = fmax(0.0f, 24.0f + 110.0f + near + coast);
    float i2 = fmax(nov_open_island_field(NA, wx, wz), -520.0f) - clear2;
    if (i2 > coast) coast = i2;
    return coast;
}

static inline float nov_island_hill_weight(float rc) {
#if NOV_ARCHIPELAGO
    return nov_smooth(-24.0f, -144.0f, rc);
#else
    return rc < -24.0f ? 1.0f : 0.0f;
#endif
}

static inline float nov_effective_coast(NP, float continentCoast, int wx, int wz) {
#if NOV_ARCHIPELAGO
    return nov_archipelago_coast(NA, continentCoast + nov_coast_ragged(NA, wx, wz), wx, wz);
#else
    float coast = continentCoast + nov_coast_ragged(NA, wx, wz);
    if (coast < -24.0f) {
        float island = nov_island_field(NA, wx, wz);
        if (island > 0.0f) {
            if (island * 0.3f > coast) coast = island * 0.3f;
        } else if (island > -9000.0f) {
            float dist = -island * 0.3f;
            if (-dist > coast) coast = -dist;
        }
    }
    if (coast < -24.0f - 110.0f) {
        float open = nov_open_island_field(NA, wx, wz);
        float room = -coast - 110.0f;
        if (room < open) open = room;
        if (open > coast) coast = open;
    }
    return coast;
#endif
}

static inline float nov_shore_noise(NP, int wx, int wz) {
    return NZ(wx / 640.0f + 211.0f, wz / 640.0f - 97.0f) * 0.8f + NZ(wx / 190.0f - 33.0f, wz / 190.0f + 58.0f) * 0.25f;
}

static inline bool nov_stony_shore(NP, int wx, int wz) {
    return nov_shore_noise(NA, wx, wz) < -0.32f;
}

// Basalt Coast (NovigenTerrain.basaltShore, NovigenBasaltCoast.band)
static inline bool nov_basalt_shore(NP, int wx, int wz) {
    return NZ(wx / 420.0f - 301.0f, wz / 420.0f + 163.0f) > 0.05f;
}

static inline float nov_basalt_band(NP, int wx, int wz) {
    return 70.0f + 50.0f * (NZ(wx / 150.0f + 91.0f, wz / 150.0f - 33.0f) * 0.5f + 0.5f);
}

static inline float nov_beach_width(NP, int wx, int wz) {
    float u = NZ(wx / 120.0f - 55.0f, wz / 120.0f + 14.0f) * 0.5f + 0.5f;
    float wide = nov_smooth(0.10f, 0.38f, nov_shore_noise(NA, wx, wz));
    float stony = nov_stony_shore(NA, wx, wz) ? 1.0f : 0.0f;
    return nov_tlerp(nov_tlerp(48.0f + 32.0f * u, 80.0f + 70.0f * u, wide), 45.0f + 30.0f * u, stony);
}

// ---- Sea cliffs and sand beaches (NovigenTerrain.cliffStrength / cliffHeight / cliffWidth / cliffLand / cliffStack / beachProfile), line for line
static inline float nov_cliff_strength(NP, int wx, int wz) {
    float notStony = nov_smooth(-0.30f, -0.15f, nov_shore_noise(NA, wx, wz));
    return nov_smooth(0.10f, 0.34f, nov_cliff_noise(NA, wx, wz)) * notStony;
}

static inline float nov_cliff_height(NP, int wx, int wz) {
    float u = NZ(wx / 340.0f + 17.0f, wz / 340.0f - 91.0f) * 0.5f + 0.5f;
    return 5.0f + 22.0f * u * u;
}

static inline float nov_cliff_width(NP, int wx, int wz) {
    return 40.0f + 45.0f * (NZ(wx / 210.0f - 71.0f, wz / 210.0f + 5.0f) * 0.5f + 0.5f);
}

static inline float nov_cliff_land(NP, int wx, int wz, float coastDist, float landHeight, int seaLevel, float strength) {
    float ch = nov_cliff_height(NA, wx, wz);
    float cw = nov_cliff_width(NA, wx, wz);
    float jit = NZ(wx / 11.0f + 7.0f, wz / 11.0f - 29.0f) * 2.6f + NZ(wx / 4.3f - 13.0f, wz / 4.3f + 41.0f) * 1.0f;
    float cc = coastDist + jit;
    float wallW = 6.0f + 6.0f * (NZ(wx / 90.0f + 43.0f, wz / 90.0f - 7.0f) * 0.5f + 0.5f);
    float lift = ch * 0.85f * (1.0f - nov_smooth(cw * 0.8f, cw * 3.5f, coastDist));
    float raised = landHeight + lift
            + NZ(wx / 17.0f - 3.0f, wz / 17.0f + 19.0f) * 0.9f * nov_smooth(0.0f, wallW, cc);
    float prof = ((float) seaLevel + 0.4f) + (raised - ((float) seaLevel + 0.4f)) * nov_smoother(0.0f, wallW, cc);
    return landHeight + (prof - landHeight) * strength;
}

static inline float nov_cliff_stack(NP, int wx, int wz, float seaDist, float strength) {
    if (strength <= 0.0f || seaDist < 8.0f || seaDist > 70.0f) return 0.0f;
    float b = NZ(wx / 23.0f + 131.0f, wz / 23.0f - 47.0f) + NZ(wx / 9.0f - 5.0f, wz / 9.0f + 77.0f) * 0.25f;
    float where = nov_smooth(-0.15f, 0.25f, NZ(wx / 160.0f - 301.0f, wz / 160.0f + 17.0f));
    float core = nov_smooth(0.55f, 0.85f, b) * where * strength * nov_smooth(8.0f, 16.0f, seaDist) * (1.0f - nov_smooth(48.0f, 70.0f, seaDist));
    if (core <= 0.0f) return 0.0f;
    return core * (4.0f + 0.55f * nov_cliff_height(NA, wx, wz));
}

static inline float nov_beach_profile(NP, int wx, int wz, float coastDist) {
    float berm = 1.6f + 1.8f * (NZ(wx / 260.0f + 91.0f, wz / 260.0f - 43.0f) * 0.5f + 0.5f);
    float slope = 0.07f + 0.07f * (NZ(wx / 330.0f - 17.0f, wz / 330.0f + 211.0f) * 0.5f + 0.5f);
    float bermDist = berm / slope;
    float face = berm * nov_smoother(0.0f, bermDist, coastDist);
    float duneAmp = 0.8f + 2.7f * nov_smooth(0.05f, 0.45f, NZ(wx / 400.0f + 23.0f, wz / 400.0f - 157.0f));
    float dunes = (NZ(wx / 17.0f + 5.0f, wz / 13.0f - 9.0f) * 0.5f + 0.5f) * duneAmp * nov_smooth(bermDist, bermDist + 20.0f, coastDist);
    return 0.3f + face + dunes + NZ(wx / 5.0f + 9.0f, wz / 5.0f - 3.0f) * 0.35f;
}

// ---- Rocky Ridges (NovigenTerrain.rockyRidgeStrength / rockyRidgeWidth / rockyRidgeRelief / rockyShore), line for line

#define NOV_SKERRY_REACH 96.0f

static inline float nov_rocky_ridge_strength(NP, int wx, int wz, float t) {
    float climate = nov_smooth(-0.44f, -0.38f, t) * (1.0f - nov_smooth(0.06f, 0.14f, t));
    if (climate <= 0.0f) return 0.0f;
    float region = NZ(wx / 760.0f + 911.0f, wz / 760.0f - 377.0f) * 0.8f
            + NZ(wx / 240.0f - 61.0f, wz / 240.0f + 143.0f) * 0.2f;
    return nov_smooth(0.30f, 0.70f, nov_smooth(0.0f, 0.26f, region) * climate);
}

static inline float nov_rocky_ridge_width(NP, int wx, int wz) {
    return 48.0f + 52.0f * (NZ(wx / 300.0f - 233.0f, wz / 300.0f + 71.0f) * 0.5f + 0.5f);
}

static inline float nov_rocky_knob(NP, float a, float b) {
    return NZ(a / 58.0f + 101.0f, b / 27.0f - 37.0f) * 0.75f + NZ(a / 22.0f - 11.0f, b / 12.0f + 59.0f) * 0.25f;
}

static inline float nov_rocky_cleft(NP, float u, float v, float su, float sv, float salt) {
    float f = NZ(u / su + salt, v / sv - salt) * 0.85f + NZ(u / 13.0f - salt, v / 17.0f + salt) * 0.15f;
    float w = 0.03f + 0.025f * (NZ(u / 27.0f + salt * 0.5f, v / 31.0f - 9.0f) * 0.5f + 0.5f);
    float d = fabs(f);
    if (d >= w) return 0.0f;
    float open = nov_smooth(-0.1f, 0.25f, NZ(u / 41.0f + salt * 0.3f, v / 37.0f + 33.0f));
    return (1.0f - d / w) * 3.0f * open;
}

static inline float nov_rocky_cracks(NP, float a, float b) {
    return fmax(nov_rocky_cleft(NA, a, b, 67.0f, 31.0f, 301.0f), nov_rocky_cleft(NA, a * 0.64f + b * 0.77f, b * 0.64f - a * 0.77f, 44.0f, 58.0f, -517.0f));
}

static inline float nov_rocky_ridge_relief(NP, int wx, int wz) {
    float px = wx + NZ(wx / 310.0f + 5.0f, wz / 310.0f - 9.0f) * 34.0f;
    float pz = wz + NZ(wx / 310.0f - 71.0f, wz / 310.0f + 3.0f) * 34.0f;
    float a = px * 0.602f + pz * 0.799f;
    float b = pz * 0.602f - px * 0.799f;
    float g1 = nov_rocky_knob(NA, a, b);
    float g = nov_rocky_knob(NA, a - 10.0f * g1, b);
    float dome = fmax(0.0f, fmin(1.0f, (g + 0.12f) / 0.95f));
    float shape = dome * dome * (1.5f - dome) + dome * (1.0f - 0.5f * dome);
    float rel = shape * 9.5f
            + NZ(a / 9.0f + 7.0f, b / 6.0f - 3.0f) * 0.9f * fmin(1.0f, dome * 4.0f);
    float cleft = nov_rocky_cracks(NA, a, b);
    rel -= cleft * fmin(1.0f, rel / 3.0f);
    return fmax(0.0f, rel);
}

static inline float nov_rocky_shore(NP, int wx, int wz, float coastDist, int seaLevel) {
    float rel = nov_rocky_ridge_relief(NA, wx, wz);
    if (coastDist >= 0.0f) {
        float base = seaLevel - 2.5f + fmin(coastDist, 120.0f) * 0.06f;
        return base + rel * (0.75f + 0.25f * nov_smooth(0.0f, 60.0f, coastDist));
    }
    float d = -coastDist;
    float base = seaLevel - 2.5f - d * 0.035f;
    return base + rel * (0.75f - 0.30f * nov_smooth(0.0f, NOV_SKERRY_REACH, d));
}

static inline float nov_glacial_valley_floor(NP, int wx, int wz, float landHeight, float riverD, float channelWidth, int seaLevel) {
    float floorW = 36.0f + 110.0f * nov_smooth(-0.2f, 0.6f, NZ(wx / 700.0f + 3.0f, wz / 700.0f - 29.0f));
    float edge = channelWidth + floorW;
    if (riverD >= edge + 300.0f) {
        return landHeight;
    }
    float floor_ = seaLevel + 1.6f + NZ(wx / 40.0f + 7.0f, wz / 40.0f - 3.0f) * 0.7f + (riverD / edge) * 2.2f;
    float wet = nov_smooth(0.35f, 0.62f, NZ(wx / 36.0f - 91.0f, wz / 36.0f + 57.0f) * 0.5f + 0.5f)
            * (1.0f - nov_smooth(0.55f * edge, 0.95f * edge, riverD));
    floor_ = nov_tlerp(floor_, seaLevel - 1.4f, wet);
    float wall = fmax(70.0f, fmin(290.0f, (landHeight - floor_) * 2.4f));
    float t = nov_smooth(edge, edge + wall, riverD);
    float cut = nov_tlerp(floor_, landHeight, t);
    return fmin(landHeight, cut);
}

static inline float nov_apply_river(float landHeight, float valley, float bank, float riverBed, int seaLevel, float riverD, float channelWidth) {
    if (bank <= 0.0f) {
        return landHeight;
    }
    float shore = seaLevel;
    if (riverD < channelWidth) {
        return riverBed;
    }
    if (landHeight <= shore) {
        return landHeight;
    }
    float reach = fmax(5.0f, fmin(270.0f, (landHeight - shore) * 2.4f));
    float u = fmax(0.0f, fmin(1.0f, (riverD - channelWidth) / reach));
    u = u * u * u * (u * (u * 6.0f - 15.0f) + 10.0f);
    return nov_tlerp(shore, landHeight, u);
}

// Test kernel: every part above for one column, 20 floats per column, for the parity test.
#define PARTS 21
__kernel void terrain_parts(__global const int* perm, __global const int* perm2d, __global const double* grad2d,
                            __global const int* wxs, __global const int* wzs, __global const float* coasts, __global const float* lands,
                            const int seaLevel, __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    int wx = wxs[gid], wz = wzs[gid];
    float land = lands[gid];
    __global float* o = out + gid * PARTS;
    float riverD = nov_river_block_distance(NA, wx, wz);
    float channelWidth = nov_river_half_width(NA, wx, wz);
    o[0] = nov_canyon_height(NA, wx, wz, seaLevel);
    o[1] = riverD;
    o[2] = channelWidth;
    o[3] = nov_river_max_depth(NA, wx, wz);
    o[4] = nov_coast_ragged(NA, wx, wz);
    o[5] = nov_island_field(NA, wx, wz);
    o[6] = nov_effective_coast(NA, coasts[gid], wx, wz);
    o[7] = nov_beach_width(NA, wx, wz);
    o[8] = nov_stony_shore(NA, wx, wz) ? 1.0f : 0.0f;
    o[9] = nov_glacial_valley_floor(NA, wx, wz, land, riverD, channelWidth, seaLevel);
    float valley = 1.0f - nov_smooth(channelWidth * 1.15f, channelWidth * 1.15f + 64.0f, riverD);
    float rr = fmin(1.0f, riverD / fmax(1.0f, channelWidth));
    float riverBed = seaLevel - 0.4f - (o[3] - 0.4f) * (1.0f - (float) pow((double) rr, 1.7));
    float bank = riverD < channelWidth + 300.0f ? 1.0f : 0.0f;
    o[10] = nov_apply_river(land, valley, bank, riverBed, seaLevel, riverD, channelWidth);
    o[11] = valley;
    o[12] = riverBed;
    o[13] = nov_smin(land, coasts[gid], 8.0f);
    o[14] = (float) nov_round(land);
    o[15] = nov_warp_x(NA, wx, wz, 0.0022f, 160.0f);
    o[16] = nov_rocky_ridge_strength(NA, wx, wz, (land - 170.0f) / 130.0f); // a climate temperature of about -1..1 from the land input
    o[17] = nov_rocky_ridge_width(NA, wx, wz);
    o[18] = nov_rocky_ridge_relief(NA, wx, wz);
    o[19] = nov_rocky_shore(NA, wx, wz, coasts[gid] * 0.25f, seaLevel); // about -145..155: the skerry belt and the land band
    o[20] = nov_cliff_land(NA, wx, wz, fabs(coasts[gid] * 0.25f), land, seaLevel, nov_cliff_strength(NA, wx, wz)) + nov_cliff_stack(NA, wx, wz, fabs(coasts[gid] * 0.25f), 1.0f) + nov_beach_profile(NA, wx, wz, fabs(coasts[gid] * 0.25f));
}
