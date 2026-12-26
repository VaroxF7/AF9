// Novigen GPU kernels: the building blocks of NovigenTerrain.computeHeight that need only the terrain noise (rivers, Highland Savanna, islands, coast, shore),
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

// ---- Highland Savanna (NovigenHighlands.height)

#define NOV_HIGHLAND_WALL 57.0f
#define NOV_HIGHLAND_BED 11.0f
#define NOV_HIGHLAND_SHELF 4.5f
#define NOV_HIGHLAND_PLATE 15.0f
#define NOV_HIGHLAND_FACET 0.4f
#define NOV_HIGHLAND_SQUARE 3

// NovigenTerrain.highlandRegion
static inline float nov_highland_region(NP, int wx, int wz) {
    float cx = nov_warp_x(NA, wx, wz, 0.0022f, 160.0f);
    float cz = nov_warp_z(NA, wx, wz, 0.0022f, 160.0f);
    cx += NZ(wx * 0.018f + 19.0f, wz * 0.018f - 43.0f) * 28.0f;
    cz += NZ(wx * 0.018f - 71.0f, wz * 0.018f + 91.0f) * 28.0f;
    return NZ(cx / 1250.0f + 300.0f, cz / 1250.0f - 700.0f);
}

static inline float nov_highland_core(NP, float fx, float fz, float region, float coast, float bank) {
    float c = 290.0f * (NZ(fx / 380.0f + 41.0f, fz / 380.0f - 87.0f) + 0.02f) + 330.0f * (region - 0.40f);
    c = fmin(c, 640.0f * (region - 0.35f));
    c = fmin(c, coast - 175.0f);
    c = fmin(c, (bank - 130.0f) * (1.0f + 4.0f * nov_smooth(200.0f, 320.0f, bank)));
    return c < 34.0f ? c : 34.0f + (c - 34.0f) * 0.22f; // the gullies reach through to the middle of a wide one
}

static inline float nov_highland_dip(NP, int wx, int wz) {
    return NZ(wx / 420.0f - 9.0f, wz / 420.0f + 27.0f) * 15.0f + NZ(wx / 85.0f + 3.0f, wz / 85.0f + 71.0f) * 2.6f;
}

static inline float nov_highland_bed(NP, float y, float dip) {
    float s = y + dip;
    return (s + 2.6f * NZ(s / 21.0f + 5.0f, 0.5f)) / NOV_HIGHLAND_BED;
}

static inline float nov_highland_basin(NP, int wx, int wz, float fx, float fz, float region, float core, float bank) {
    float b = 150.0f * (NZ(fx / 210.0f - 63.0f, fz / 210.0f + 19.0f) - 0.27f);
    b = fmin(b, -0.8f * (core + 84.0f)); // none under a massif or its apron
    b = fmin(b, fmin(640.0f * (region - 0.27f), 0.8f * (bank - 85.0f))); // nor at the edge of the biome or in a river valley
    return b + NZ(wx / 31.0f + 8.0f, wz / 31.0f - 2.0f) * 4.0f;
}

static inline float nov_highland_fault(NP, int wx, int wz) {
    return 190.0f * NZ(wx / 270.0f + 137.0f, wz / 270.0f - 55.0f) + NZ(wx / 38.0f - 4.0f, wz / 38.0f + 15.0f) * 5.0f;
}

static inline float nov_pow15(float x) {
    return (float) (x * sqrt((double) x));
}

static inline float nov_highland_bowl(float x) {
    float a = fabs(x);
    return a < 0.16f ? (a * a / 0.16f + 0.16f) * 0.5f : a;
}

static inline float nov_highland_plate(float v) {
    float q = v / NOV_HIGHLAND_PLATE, i = floor(q), f = q - i;
    float g = fmax(0.0f, fmin(1.0f, (f - 0.5f) / 0.36f + 0.5f));
    return NOV_HIGHLAND_PLATE * (i + f + (g - f) * NOV_HIGHLAND_FACET);
}

static inline int nov_highland_square(int v) { // Math.floorDiv(v, SQUARE) * SQUARE
    int r = v % NOV_HIGHLAND_SQUARE;
    return v - (r < 0 ? r + NOV_HIGHLAND_SQUARE : r);
}

static inline float nov_highland_shelf(float part, float face) {
    return part < face ? 0.06f * part / face : 1.0f;
}

static inline float nov_highland_plateau(NP, int wx, int wz, float fx, float fz) {
    return 18.0f + NZ(fx / 170.0f + 2.0f, fz / 170.0f - 6.0f) * 4.0f + NZ(wx / 44.0f, wz / 44.0f + 9.0f) * 1.8f;
}

static inline float nov_highland_apron(float core) {
    return 22.0f * nov_smooth(-104.0f, 30.0f, core);
}

static inline float nov_highland_height(NP, int wx, int wz, float region, float room, float coast, float bank) {
    float fx = nov_warp_x(NA, wx, wz, 0.0021f, 46.0f);
    float fz = nov_warp_z(NA, wx, wz, 0.0021f, 46.0f);
    float core = nov_highland_core(NA, fx, fz, region * room, coast, bank);
    float land = nov_highland_plateau(NA, wx, wz, fx, fz);

    // sunken basins: two sheer steps down with a shelf between them, the floor broken by broad mounds
    float basin = nov_highland_basin(NA, wx, wz, fx, fz, region * room, core, bank);
    if (basin > 0.0f) {
        float mounds = fmax(0.0f, NZ(wx / 24.0f - 77.0f, wz / 24.0f + 33.0f)) * 4.0f;
        float bottom = 9.0f + NZ(wx / 60.0f, wz / 60.0f) * 1.2f + mounds * nov_smooth(4.0f, 12.0f, basin);
        float down = basin > NOV_HIGHLAND_SHELF ? 1.0f : 0.55f;
        land = nov_tlerp(land, fmin(land, bottom), down);
    }
    if (core < -150.0f) return land;
    land += nov_highland_apron(core);

    // low outcrops on the way up: steps of three to four blocks, in patches
    float ledges = nov_smooth(0.34f, 0.54f, NZ(wx / 64.0f + 33.0f, wz / 64.0f + 12.0f)) * nov_smooth(-100.0f, -70.0f, core);
    if (ledges > 0.0f) {
        float s = land / 4.2f + NZ(wx / 70.0f, wz / 70.0f - 5.0f) * 1.2f;
        float part = s - floor(s);
        land += (nov_highland_shelf(part, 0.80f) - part) * 4.2f * ledges;
    }

    // from here on everything belongs to the square the column lies in, so a massif is built of flat pieces three blocks wide and more
    int sx = nov_highland_square(wx), sz = nov_highland_square(wz);
    fx = nov_warp_x(NA, sx, sz, 0.0021f, 46.0f);
    fz = nov_warp_z(NA, sx, sz, 0.0021f, 46.0f);
    float px = nov_highland_plate(fx), pz = nov_highland_plate(fz);
    core = nov_highland_core(NA, px, pz, nov_highland_region(NA, sx, sz) * room, coast, bank);

    // buttresses: lobes with gullies between them, in two sizes, and hollows bitten out of the walls
    float big = fmin(1.0f, nov_highland_bowl(NZ(px / 165.0f + 19.0f, pz / 165.0f + 44.0f)) * 2.3f);
    float lesser = fmin(1.0f, nov_highland_bowl(NZ(px / 68.0f - 13.0f, pz / 68.0f + 7.0f)) * 2.4f);
    float lobes = 50.0f * (big - 0.62f) + 20.0f * (lesser - 0.62f);
    float hollow = 22.0f * nov_smooth(0.26f, 0.62f, NZ(px / 46.0f - 45.0f, pz / 46.0f - 28.0f)) * (1.0f - nov_smooth(24.0f, 48.0f, core + lobes));
    float in = core + lobes - hollow;
    if (in <= 0.0f) return land;

    // the wall: steep at the foot and rounding off at the top, of another height and steepness from buttress to buttress
    float tall = 52.0f + 10.0f * NZ(px / 310.0f + 6.0f, pz / 310.0f + 51.0f) + 15.0f * NZ(px / 140.0f - 23.0f, pz / 140.0f + 60.0f);
    float t = fmin(1.0f, in / (NOV_HIGHLAND_WALL + 18.0f * NZ(px / 190.0f + 73.0f, pz / 190.0f - 36.0f)));
    float wall = tall * (1.0f - nov_pow15(1.0f - t));

    // a block thrown up along a fault: a sheer wall on one side, a long slope back on the other
    float f = nov_highland_fault(NA, sx, sz);
    if (f > 0.0f && f < 130.0f) {
        float throwUp = nov_smooth(-0.05f, 0.25f, NZ(sx / 130.0f - 7.0f, sz / 130.0f - 118.0f)) * nov_smooth(10.0f, 40.0f, in) * (1.0f - f / 130.0f);
        wall += 30.0f * throwUp;
    }
    float top = nov_highland_plateau(NA, sx, sz, fx, fz) + nov_highland_apron(core) + wall + NZ(sx / 75.0f - 5.0f, sz / 75.0f + 23.0f) * 3.0f * t;

    // the beds: a level shelf, then a sheer face; the lowest one comes out of the apron where it is higher
    float q = nov_highland_bed(NA, top, nov_highland_dip(NA, sx, sz));
    float at = q - floor(q);
    float strength = 0.90f + 0.10f * nov_smooth(-0.35f, 0.35f, NZ(sx / 90.0f + 27.0f, sz / 90.0f - 14.0f));
    top += (nov_highland_shelf(at, 0.82f) - at) * NOV_HIGHLAND_BED * strength;
    return top <= land ? land : top;
}

// Math.hypot(double, double): sqrt of the sum of squares in double (fdlibm's hypot agrees with it except in the last bit of rare doubles, which the
// (float) cast hides; the parity test counts any column where it does not)
static inline double nov_hypot(double a, double b) {
    return sqrt(a * a + b * b);
}

static inline float nov_river_pool(NP, int wx, int wz) {
    return nov_smooth(0.5f, 0.8f, NZ(wx / 90.0f + 5.0f, wz / 90.0f + 31.0f) * 0.5f + 0.5f);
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

// ---- Mega archipelago continents: NovigenArchipelago and NovigenTerrain.mainlandCoast / islandHillWeight, ported line for line ----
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
        float s = NZ(wx / 6800.0f + 517.0f, wz / 6800.0f - 233.0f);
        t = nov_smooth(NOV_SPARSE_Q - 0.12f, NOV_SPARSE_Q + 0.12f, s);
        typeEdge = (NOV_SPARSE_Q - 0.12f - s) * (6800.0f / NOV_ARCH_G);
    }
#endif
    float normal = t < 1.0f ? nov_arch_normal(NA, ac, typeEdge, wx, wz) : 0.0f;
    float sparse = t > 0.0f ? nov_arch_sparse(NA, ac, wx, wz) : 0.0f;
    return normal + (sparse - normal) * t;
}

static inline float nov_island_hill_weight(float rc) {
#if NOV_ARCHIPELAGO
    return nov_smooth(-24.0f, -144.0f, rc);
#else
    return rc < -24.0f ? 1.0f : 0.0f;
#endif
}

static inline float nov_effective_coast(NP, float continentCoast, int wx, int wz) {
    float coast = continentCoast + nov_coast_ragged(NA, wx, wz);
#if NOV_ARCHIPELAGO
    coast = nov_arch_coast(NA, coast, wx, wz);
#endif
    return fmax(coast, -520.0f);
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
    return 42.0f + 30.0f * (NZ(wx / 150.0f + 91.0f, wz / 150.0f - 33.0f) * 0.5f + 0.5f);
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

// The rivers themselves (NovigenRivers: a network of curves) are traced on the CPU, which gives the kernels four floats per column: the distance to the
// bank, half the channel's width, the bend and the tunnel. What the ground does with them is ported here.
#define NOV_RIVER_REACH 320.0f

// NovigenTerrain.closedGround
static inline float nov_closed_ground(float bank, float tunnel, float landHeight, float range, int seaLevel) {
    float over = nov_smooth(0.05f, 0.9f, tunnel) * nov_smooth(seaLevel + 20.0f, seaLevel + 34.0f, landHeight);
    return nov_tlerp(over, fmax(over, range), nov_smooth(4.0f, 60.0f, bank));
}

// NovigenTerrain.carveValley
static inline float nov_carve_valley(NP, int wx, int wz, float landHeight, float bank, float half_, int seaLevel) {
    if (bank >= NOV_RIVER_REACH) return landHeight;
    float broad = nov_smooth(-0.4f, 0.6f, NZ(wx / 700.0f + 3.0f, wz / 700.0f - 29.0f));
    float plain = 5.0f + fmin(12.0f, half_) * (0.8f + 3.7f * broad);
    float out = fmax(0.0f, bank);
    float floor_ = seaLevel + 1.3f + NZ(wx / 40.0f + 7.0f, wz / 40.0f - 3.0f) * 0.7f + fmin(1.0f, out / plain) * 2.4f;
    float wet = nov_smooth(0.74f, 0.86f, NZ(wx / 36.0f - 91.0f, wz / 36.0f + 57.0f) * 0.5f + 0.5f)
            * nov_smooth(9.0f, 16.0f, bank) * (1.0f - nov_smooth(0.6f * plain, plain, bank));
    floor_ = nov_tlerp(floor_, seaLevel - 1.6f, wet);
    float wall = fmax(40.0f, fmin(250.0f, (landHeight - floor_) * 2.4f));
    return fmin(landHeight, nov_tlerp(floor_, landHeight, nov_smooth(plain, plain + wall, out)));
}

// NovigenTerrain.bedDepth
static inline float nov_bed_depth(float maxDepth, float bank, float half_, float bend) {
    if (bank >= 0.0f) return 0.0f;
    float deepest = fmin(maxDepth, 1.0f + half_ * 0.6f) * (1.0f + 0.4f * bend);
    float r = fmax(0.0f, 1.0f + bank / half_);
    return 0.55f + deepest * (1.0f - (float) pow((double) r, 1.7));
}

// NovigenTerrain.carveChannel
static inline float nov_carve_channel(float landHeight, float maxDepth, float bank, float half_, float bend, int seaLevel) {
    if (bank < 0.0f) return fmin(landHeight, seaLevel - nov_bed_depth(maxDepth, bank, half_, bend));
    if (landHeight <= seaLevel) return landHeight;
    float reach = fmax(5.0f, fmin(250.0f, (landHeight - seaLevel) * 2.4f)) * (1.0f - 0.3f * bend);
    float u = fmin(1.0f, bank / reach);
    u = u * u * u * (u * (u * 6.0f - 15.0f) + 10.0f);
    return nov_tlerp(seaLevel, landHeight, u);
}

// NovigenTerrain.carveMouth
static inline float nov_carve_mouth(float seaFloor, float4 river, float maxDepth, float coastDist, int seaLevel) {
    if (river.x >= 0.0f) return seaFloor;
    float bed = seaLevel - nov_bed_depth(maxDepth, river.x, river.y, river.z);
    return bed >= seaFloor ? seaFloor : nov_tlerp(bed, seaFloor, nov_smooth(20.0f, 110.0f, -coastDist));
}

// Test kernel: every part above for one column, 20 floats per column, for the parity test.
#define PARTS 21
__kernel void terrain_parts(__global const int* perm, __global const int* perm2d, __global const double* grad2d,
                            __global const int* wxs, __global const int* wzs, __global const float* coasts, __global const float* lands,
                            const int seaLevel, __global float* out, const int count, __global const float* rivers) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    int wx = wxs[gid], wz = wzs[gid];
    float land = lands[gid];
    __global float* o = out + gid * PARTS;
    float4 river = vload4(gid, rivers);
    o[0] = nov_highland_height(NA, wx, wz, land / 520.0f, 2.0f, fabs(coasts[gid]), 6.0f * fabs(river.x)); // twice the room there is, so many columns are in and round the massifs
    o[1] = nov_closed_ground(river.x, river.w, land, 0.5f, seaLevel);
    o[2] = nov_carve_mouth(land - 110.0f, river, nov_river_max_depth(NA, wx, wz), -fabs(coasts[gid] * 0.25f), seaLevel);
    o[3] = nov_river_max_depth(NA, wx, wz);
    o[4] = nov_coast_ragged(NA, wx, wz);
    o[5] = nov_coast_notch(NA, wx, wz);
    o[6] = nov_effective_coast(NA, coasts[gid], wx, wz);
    o[7] = nov_beach_width(NA, wx, wz);
    o[8] = nov_stony_shore(NA, wx, wz) ? 1.0f : 0.0f;
    o[9] = nov_carve_valley(NA, wx, wz, land, river.x, river.y, seaLevel);
    o[10] = nov_carve_channel(land, o[3], river.x, river.y, river.z, seaLevel);
    o[11] = nov_bed_depth(o[3], river.x, river.y, river.z);
    o[12] = nov_river_pool(NA, wx, wz);
    o[13] = nov_smin(land, coasts[gid], 8.0f);
    o[14] = (float) nov_round(land);
    o[15] = nov_warp_x(NA, wx, wz, 0.0022f, 160.0f);
    o[16] = nov_rocky_ridge_strength(NA, wx, wz, (land - 170.0f) / 130.0f); // a climate temperature of about -1..1 from the land input
    o[17] = nov_rocky_ridge_width(NA, wx, wz);
    o[18] = nov_rocky_ridge_relief(NA, wx, wz);
    o[19] = nov_rocky_shore(NA, wx, wz, coasts[gid] * 0.25f, seaLevel); // about -145..155: the skerry belt and the land band
    o[20] = nov_cliff_land(NA, wx, wz, fabs(coasts[gid] * 0.25f), land, seaLevel, nov_cliff_strength(NA, wx, wz)) + nov_cliff_stack(NA, wx, wz, fabs(coasts[gid] * 0.25f), 1.0f) + nov_beach_profile(NA, wx, wz, fabs(coasts[gid] * 0.25f));
}
