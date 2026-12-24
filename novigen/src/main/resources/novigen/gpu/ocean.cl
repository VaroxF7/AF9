// Written by tools/ocean_cl.py from NovigenOcean.java: change that file and run the script. Concatenated after terrain_parts.cl.

#define NOV_WARM_FROM (0.30f)
#define NOV_LUKEWARM_FROM (0.10f)
#define NOV_OCEAN_FROM (-0.10f)
#define NOV_COLD_FROM (-0.36f)
#define NOV_BREAKAWAY_FROM (-0.48f)
#define NOV_OCEAN_BLEND (0.045f)
__constant float NOV_OCEAN_SHELF[6] = {12.0f, 13.0f, 15.0f, 18.0f, 18.0f, 20.0f};
__constant float NOV_OCEAN_DEEP[6] = {34.0f, 38.0f, 44.0f, 52.0f, 48.0f, 50.0f};
__constant float NOV_OCEAN_BASIN[6] = {56.0f, 72.0f, 77.0f, 84.0f, 76.0f, 78.0f};

static inline float nov_ocean_softness(NP, int wx, int wz) {
    return nov_smooth(-0.12f, 0.30f, NZ(wx / 370.0f + 77.0f, wz / 370.0f - 219.0f));
}

static inline float nov_ocean_storeys(float t) {
    return 0.5f * nov_smooth(0.0f, 0.40f, t) + 0.5f * nov_smooth(0.56f, 1.0f, t);
}

static inline float nov_ocean_shelfEdge(NP, int wx, int wz) {
    return 86.0f + NZ(wx / 480.0f - 133.0f, wz / 480.0f + 61.0f) * 42.0f + NZ(wx / 140.0f + 31.0f, wz / 140.0f + 47.0f) * 18.0f;
}

static inline float nov_ocean_descent(NP, int wx, int wz, float dn, float soft, float bank) {
    float rough = NZ(wx / 17.0f + 5.0f, wz / 17.0f - 9.0f) * 3.5f * (1.0f - soft);
    float edge = nov_ocean_shelfEdge(NA, wx, wz) + rough;
    return nov_ocean_storeys(nov_smooth(edge, edge + nov_tlerp(10.0f, 125.0f, soft), dn)) * (1.0f - 0.92f * nov_ocean_storeys(nov_smooth(0.34f, 0.34f + nov_tlerp(0.050f, 0.36f, soft), bank + rough * 0.004f)));
}

static inline float nov_ocean_bank(NP, int wx, int wz) {
    return NZ(wx / 430.0f + 203.0f, wz / 430.0f - 77.0f) * 0.82f + NZ(wx / 110.0f - 9.0f, wz / 110.0f + 51.0f) * 0.18f;
}

static inline float nov_ocean_basin(NP, int wx, int wz, float dn, float soft, float bank) {
    float c = NZ(wx / 520.0f + 33.0f, wz / 520.0f - 271.0f) * 0.86f + NZ(wx / 120.0f - 77.0f, wz / 120.0f + 23.0f) * 0.14f;
    c += NZ(wx / 17.0f + 5.0f, wz / 17.0f - 9.0f) * 0.014f * (1.0f - soft);
    float g = nov_ocean_storeys(nov_smooth(0.20f, 0.20f + nov_tlerp(0.050f, 0.24f, soft), c));
    return g * nov_smooth(190.0f, 330.0f, dn) * (1.0f - nov_smooth(-0.05f, 0.24f, bank));
}

static inline float nov_ocean_level(int ocean, float f, float g) {
    return nov_tlerp(nov_tlerp(NOV_OCEAN_SHELF[ocean], NOV_OCEAN_DEEP[ocean], f), NOV_OCEAN_BASIN[ocean], g * f);
}

static inline float nov_ocean_raise(float depth, float high, float top) {
    return high <= 0.0f ? depth : fmax(fmin(depth, top), depth - high);
}

static inline float nov_ocean_pillar(NP, int wx, int wz, float cell, float share, float r0, float r1, float h0, float h1, float salt) {
    float px = wx + NZ(wx / 15.0f + salt, wz / 15.0f - 7.0f) * 3.0f;
    float pz = wz + NZ(wx / 15.0f - 53.0f, wz / 15.0f + salt) * 3.0f;
    int ci = (int) floor(px / cell - 0.5f);
    int cj = (int) floor(pz / cell - 0.5f);
    float best = 0.0f;
    for (int j = cj; j <= cj + 1; j++) {
        for (int i = ci; i <= ci + 1; i++) {
            float u = NZ(i * 31.7f + salt, j * 47.9f - 113.3f) * 0.5f + 0.5f;
            if (u > share + 0.12f) continue; // the noise gathers around the middle; the share is a rough one
            float jx = NZ(i * 53.3f - 17.1f + salt, j * 29.9f + 71.7f) * 0.25f;
            float jz = NZ(i * 41.9f + 97.3f, j * 61.1f - 23.9f + salt) * 0.25f;
            float v = NZ(i * 23.3f + 211.9f + salt, j * 37.1f + 5.3f) * 0.5f + 0.5f;
            float dx = px - (i + 0.5f + jx) * cell;
            float dz = pz - (j + 0.5f + jz) * cell;
            float r = r0 + r1 * v;
            float t = 1.0f - (float) sqrt((double) (dx * dx + dz * dz)) / r;
            if (t <= 0.0f) continue;
            float ledge = 0.40f + 0.8f * jx; // how high up the ledge runs differs from pillar to pillar
            float h = 0.20f * nov_smooth(0.0f, 0.34f, t) + ledge * nov_smooth(0.30f, 0.44f, t) + (0.80f - ledge) * nov_smooth(0.50f, 0.64f, t);
            h *= h0 + h1 * (2.0f * u);
            if (h > best) best = h;
        }
    }
    return best;
}

// ------------------------------------------------------------------ Warm Ocean: reefs on white sand

static inline float nov_ocean_reefRock(NP, int ocean, int wx, int wz) {
    float rare = ocean == 0 ? 1.0f : nov_smooth(0.18f, 0.42f, NZ(wx / 330.0f - 61.0f, wz / 330.0f + 37.0f)); // the lukewarm seas have few
    if (rare <= 0.0f) return 0.0f;
    float group = nov_smooth(-0.26f, 0.06f, NZ(wx / 190.0f + 211.0f, wz / 190.0f - 211.0f));
    float r = NZ(wx / 47.0f + 3.0f, wz / 47.0f + 57.0f) * 0.76f + NZ(wx / 18.0f - 19.0f, wz / 18.0f + 11.0f) * 0.24f;
    return rare * group * nov_smooth(-0.08f, 0.52f, r);
}

static inline float nov_ocean_warm(NP, int wx, int wz, float dn, float soft, float f, float g, float off) {
    float depth = nov_ocean_level(0, f, g) + (NZ(wx / 115.0f + 21.0f, wz / 115.0f - 7.0f) * 2.4f + NZ(wx / 40.0f - 5.0f, wz / 40.0f + 29.0f) * 0.7f) * off;
    float mound = nov_ocean_reefRock(NA, 0, wx, wz) * (6.5f + 3.0f * NZ(wx / 90.0f + 13.0f, wz / 90.0f - 55.0f));
    depth = nov_ocean_raise(depth, mound * off, 8.0f);
    if (f > 0.5f) {
        float lone = nov_ocean_pillar(NA, wx, wz, 118.0f, 0.36f, 11.0f, 8.0f, 13.0f, 9.0f, 700.0f);
        depth = nov_ocean_raise(depth, lone * nov_smooth(0.5f, 0.9f, f), 10.0f);
    }
    if (f < 0.35f && dn > 40.0f) {
        float hole = nov_ocean_pillar(NA, wx, wz, 520.0f, 0.30f, 16.0f, 12.0f, 1.0f, 0.0f, -900.0f);
        depth = nov_tlerp(depth, fmax(depth, 47.0f), hole * nov_smooth(40.0f, 75.0f, dn) * (1.0f - nov_smooth(0.10f, 0.30f, f)));
    }
    return depth;
}

// ------------------------------------------------------------------ Lukewarm Ocean: sand terraces

static inline float nov_ocean_lukewarm(NP, int wx, int wz, float dn, float soft, float f, float g, float off) {
    float x = wx + NZ(wx / 90.0f + 15.0f, wz / 90.0f - 83.0f) * 18.0f;
    float z = wz + NZ(wx / 90.0f - 67.0f, wz / 90.0f + 37.0f) * 18.0f;
    float swell = NZ(wx / 160.0f + 171.0f, wz / 160.0f - 9.0f) * nov_tlerp(2.5f, 6.0f, f) + NZ(wx / 50.0f - 3.0f, wz / 50.0f + 141.0f) * 0.9f;
    float depth = nov_ocean_level(1, f, g) + swell * off;
    float bar = nov_smooth(0.74f, 1.0f, 1.0f - fabs(NZ((x * 0.8f + z * 0.6f) / 175.0f + 33.0f, (z * 0.8f - x * 0.6f) / 62.0f - 57.0f)));
    depth = nov_ocean_raise(depth, bar * 3.6f * nov_smooth(-0.05f, 0.25f, NZ(wx / 210.0f - 41.0f, wz / 210.0f + 111.0f)) * off, 7.0f);
    float rock = nov_ocean_reefRock(NA, 1, wx, wz);
    return nov_ocean_raise(depth, rock * 5.5f * off, 9.0f);
}

// ------------------------------------------------------------------ Ocean: gravel plains and kelp

static inline float nov_ocean_kelp(NP, int wx, int wz, float dn, float soft, float f, float g, float off) {
    float depth = nov_ocean_level(2, f, g) + (NZ(wx / 135.0f - 101.0f, wz / 135.0f + 43.0f) * 3.6f + NZ(wx / 45.0f + 7.0f, wz / 45.0f - 129.0f) * 1.0f) * off;
    float mound = nov_smooth(0.14f, 0.74f, NZ(wx / 76.0f + 5.0f, wz / 76.0f + 311.0f) * 0.84f + NZ(wx / 25.0f - 59.0f, wz / 25.0f - 17.0f) * 0.16f);
    depth = nov_ocean_raise(depth, mound * 9.0f * off, 9.0f);
    if (f > 0.5f) {
        float lone = nov_ocean_pillar(NA, wx, wz, 150.0f, 0.24f, 11.0f, 9.0f, 11.0f, 9.0f, 300.0f);
        depth = nov_ocean_raise(depth, lone * nov_smooth(0.5f, 0.9f, f), 12.0f);
    }
    float line = fabs(NZ(wx / 340.0f - 401.0f, wz / 340.0f + 19.0f) + NZ(wx / 70.0f + 13.0f, wz / 70.0f - 37.0f) * 0.08f + NZ(wx / 17.0f + 5.0f, wz / 17.0f - 9.0f) * 0.006f);
    float open = nov_smooth(0.0f, 0.2f, NZ(wx / 430.0f + 61.0f, wz / 430.0f + 131.0f)) * nov_smooth(0.6f, 1.0f, f) * (1.0f - g);
    return depth + nov_ocean_storeys(1.0f - nov_smooth(0.040f, 0.075f, line)) * open * 19.0f;
}

// ------------------------------------------------------------------ Cold Ocean: cliffs

static inline float nov_ocean_crags(NP, int wx, int wz, float dn, float soft, float f, float g, float off) {
    float depth = nov_ocean_level(3, f, g) + (NZ(wx / 120.0f + 91.0f, wz / 120.0f + 27.0f) * 3.8f + NZ(wx / 42.0f - 13.0f, wz / 42.0f - 117.0f) * 1.2f) * off;
    float q = NZ(wx / 215.0f + 19.0f, wz / 215.0f - 63.0f) * 0.80f + NZ(wx / 66.0f - 45.0f, wz / 66.0f + 9.0f) * 0.20f + NZ(wx / 15.0f + 4.0f, wz / 15.0f + 93.0f) * 0.035f;
    float wall = nov_tlerp(0.055f, 0.16f, soft);
    float country = (nov_smooth(0.02f, 0.02f + wall, q) * 13.0f + nov_smooth(0.32f, 0.32f + wall, q) * 11.0f) * nov_tlerp(0.25f, 1.0f, f) * (1.0f - g);
    depth = nov_ocean_raise(depth, country * off, 13.0f);
    float grove = nov_smooth(-0.12f, 0.08f, NZ(wx / 330.0f - 211.0f, wz / 330.0f + 157.0f));
    if (grove > 0.0f && f > 0.5f) {
        float stack = nov_ocean_pillar(NA, wx, wz, 86.0f, 0.50f, 8.0f, 8.0f, 13.0f, 13.0f, 1100.0f);
        depth = nov_ocean_raise(depth, stack * grove * nov_smooth(0.5f, 0.9f, f), 12.0f);
    }
    float line = fabs(NZ(wx / 700.0f + 33.0f, wz / 700.0f - 271.0f) + NZ(wx / 130.0f - 77.0f, wz / 130.0f + 23.0f) * 0.05f + NZ(wx / 15.0f + 4.0f, wz / 15.0f + 93.0f) * 0.004f);
    float cut = nov_ocean_storeys(1.0f - nov_smooth(0.045f, 0.075f, line)) * nov_smooth(0.8f, 1.0f, f) * nov_smooth(-0.1f, 0.1f, NZ(wx / 520.0f + 61.0f, wz / 520.0f + 131.0f));
    return nov_tlerp(depth, fmax(depth, 88.0f + NZ(wx / 60.0f + 29.0f, wz / 60.0f - 11.0f) * 1.6f), cut);
}

// ------------------------------------------------------------------ Breakaway Ocean: where the ice breaks up

static inline float nov_ocean_breakaway(NP, int wx, int wz, float dn, float soft, float f, float g, float off) {
    float depth = nov_ocean_level(4, f, g) + (NZ(wx / 150.0f - 21.0f, wz / 150.0f + 303.0f) * 4.0f + NZ(wx / 48.0f + 3.0f, wz / 48.0f + 45.0f) * 1.0f) * off;
    float q = NZ(wx / 240.0f + 71.0f, wz / 240.0f + 87.0f) * 0.84f + NZ(wx / 70.0f - 7.0f, wz / 70.0f - 191.0f) * 0.16f + NZ(wx / 15.0f + 4.0f, wz / 15.0f + 93.0f) * 0.035f;
    float step = nov_smooth(0.24f, 0.24f + nov_tlerp(0.055f, 0.22f, soft), q) * 12.0f * f * (1.0f - g);
    float bow = fabs(NZ(wx / 200.0f + 501.0f, wz / 200.0f - 33.0f) + NZ(wx / 62.0f + 3.0f, wz / 62.0f + 45.0f) * 0.07f);
    float moraine = (1.0f - nov_smooth(0.0f, 0.24f, bow)) * nov_smooth(0.0f, 0.35f, NZ(wx / 260.0f - 7.0f, wz / 260.0f - 191.0f));
    return nov_ocean_raise(depth, (step + moraine * 5.5f) * off, 13.0f);
}

// ------------------------------------------------------------------ Arctic Serene: bare and wide

static inline float nov_ocean_arctic(NP, int wx, int wz, float dn, float soft, float f, float g, float off) {
    float depth = nov_ocean_level(5, f, g) + (NZ(wx / 260.0f + 65.0f, wz / 260.0f - 149.0f) * 5.0f + NZ(wx / 72.0f + 23.0f, wz / 72.0f + 67.0f) * 1.2f) * off;
    float a = wx * 0.602f + wz * 0.799f, b = wz * 0.602f - wx * 0.799f;
    float back = nov_smooth(0.18f, 0.80f, NZ(a / 125.0f + 11.0f, b / 58.0f - 27.0f));
    return nov_ocean_raise(depth, back * 9.0f * off, 14.0f);
}
static inline float nov_ocean_depth(NP, int wx, int wz, float dn, float temp) {
    float soft = nov_ocean_softness(NA, wx, wz);
    float bank = nov_ocean_bank(NA, wx, wz);
    float f = nov_ocean_descent(NA, wx, wz, dn, soft, bank);
    float g = nov_ocean_basin(NA, wx, wz, dn, soft, bank);
    float off = nov_smooth(24.0f, 90.0f, dn); // landscapes start past the beach's own shallows
    if (temp > NOV_WARM_FROM + NOV_OCEAN_BLEND) return nov_ocean_warm(NA, wx, wz, dn, soft, f, g, off);
    if (temp > NOV_WARM_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_lukewarm(NA, wx, wz, dn, soft, f, g, off), nov_ocean_warm(NA, wx, wz, dn, soft, f, g, off), nov_smooth(NOV_WARM_FROM - NOV_OCEAN_BLEND, NOV_WARM_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_LUKEWARM_FROM + NOV_OCEAN_BLEND) return nov_ocean_lukewarm(NA, wx, wz, dn, soft, f, g, off);
    if (temp > NOV_LUKEWARM_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_kelp(NA, wx, wz, dn, soft, f, g, off), nov_ocean_lukewarm(NA, wx, wz, dn, soft, f, g, off), nov_smooth(NOV_LUKEWARM_FROM - NOV_OCEAN_BLEND, NOV_LUKEWARM_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_OCEAN_FROM + NOV_OCEAN_BLEND) return nov_ocean_kelp(NA, wx, wz, dn, soft, f, g, off);
    if (temp > NOV_OCEAN_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_crags(NA, wx, wz, dn, soft, f, g, off), nov_ocean_kelp(NA, wx, wz, dn, soft, f, g, off), nov_smooth(NOV_OCEAN_FROM - NOV_OCEAN_BLEND, NOV_OCEAN_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_COLD_FROM + NOV_OCEAN_BLEND) return nov_ocean_crags(NA, wx, wz, dn, soft, f, g, off);
    if (temp > NOV_COLD_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_breakaway(NA, wx, wz, dn, soft, f, g, off), nov_ocean_crags(NA, wx, wz, dn, soft, f, g, off), nov_smooth(NOV_COLD_FROM - NOV_OCEAN_BLEND, NOV_COLD_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_BREAKAWAY_FROM + NOV_OCEAN_BLEND) return nov_ocean_breakaway(NA, wx, wz, dn, soft, f, g, off);
    if (temp > NOV_BREAKAWAY_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_arctic(NA, wx, wz, dn, soft, f, g, off), nov_ocean_breakaway(NA, wx, wz, dn, soft, f, g, off), nov_smooth(NOV_BREAKAWAY_FROM - NOV_OCEAN_BLEND, NOV_BREAKAWAY_FROM + NOV_OCEAN_BLEND, temp));
    return nov_ocean_arctic(NA, wx, wz, dn, soft, f, g, off);
}
