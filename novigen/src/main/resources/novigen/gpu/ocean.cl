// The sea floors: NovigenOcean, ported line for line (see there for what each landscape is). Concatenated after terrain_parts.cl. Change the two together;
// GpuHeightTileParityTest compares them over every ocean.

#define NOV_WARM_FROM 0.30f
#define NOV_LUKEWARM_FROM 0.10f
#define NOV_OCEAN_FROM (-0.10f)
#define NOV_COLD_FROM (-0.36f)
#define NOV_BREAKAWAY_FROM (-0.48f)
#define NOV_OCEAN_BLEND 0.045f

__constant float NOV_OCEAN_DEEP[6] = {62.0f, 72.0f, 86.0f, 110.0f, 96.0f, 104.0f};
__constant float NOV_OCEAN_SHELF[6] = {7.0f, 11.0f, 14.0f, 18.0f, 18.0f, 21.0f};

static inline float nov_ocean_descent(NP, int wx, int wz, float dn) {
    float shelf = 70.0f + NZ(wx / 610.0f + 77.0f, wz / 610.0f - 219.0f) * 42.0f;
    float slope = 175.0f + NZ(wx / 480.0f - 133.0f, wz / 480.0f + 61.0f) * 35.0f;
    return nov_smoother(shelf, shelf + slope, dn);
}

static inline float nov_ocean_base(int ocean, float f) {
    return nov_tlerp(NOV_OCEAN_SHELF[ocean], NOV_OCEAN_DEEP[ocean], f);
}

static inline float nov_ocean_pinnacle(NP, int wx, int wz, float cell, float share, float r0, float r1, float salt) {
    float px = wx + NZ(wx / 21.0f + salt, wz / 21.0f - 7.0f) * 3.5f;
    float pz = wz + NZ(wx / 21.0f - 53.0f, wz / 21.0f + salt) * 3.5f;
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
            if (t > best) best = t;
        }
    }
    // a flat top over the inner 45 percent, then a wall that eases out at the foot
    return best <= 0.0f ? 0.0f : nov_smooth(0.0f, 0.55f, best);
}

// ------------------------------------------------------------------ Warm Ocean: coral gardens

static inline float nov_ocean_warm(NP, int wx, int wz, float dn, float f, float off) {
    float depth = nov_ocean_base(0, f) + NZ(wx / 120.0f + 21.0f, wz / 120.0f - 7.0f) * nov_tlerp(1.5f, 5.0f, f);
    // platforms: on the shelf and over the upper half of the slope, fewer further out
    float x = wx + NZ(wx / 60.0f - 31.0f, wz / 60.0f + 5.0f) * 16.0f;
    float z = wz + NZ(wx / 60.0f + 87.0f, wz / 60.0f - 43.0f) * 16.0f;
    float p = NZ(x / 118.0f + 3.0f, z / 118.0f + 57.0f) * 0.75f + NZ(x / 41.0f - 19.0f, z / 41.0f + 11.0f) * 0.25f;
    // spurs and grooves: the edge of a platform is cut into fingers
    p += NZ(wx / 13.0f + 9.0f, wz / 13.0f - 71.0f) * 0.09f;
    float need = nov_tlerp(-0.12f, 0.40f, f);
    float plat = nov_smooth(need, need + 0.15f, p) * off * (1.0f - nov_smooth(0.75f, 0.95f, f));
    float top = 5.5f + 2.5f * (NZ(wx / 75.0f - 5.0f, wz / 75.0f + 29.0f) * 0.5f + 0.5f) + 9.0f * f + NZ(wx / 9.0f + 77.0f, wz / 9.0f - 3.0f) * 0.9f;
    // the channels between the platforms are scooped a little deeper than the shelf
    depth += 4.5f * off * (1.0f - f) * (1.0f - nov_smooth(-0.35f, 0.0f, p));
    depth = nov_tlerp(depth, fmin(depth, top), plat);
    if (f > 0.25f) {
        float outer = nov_smooth(0.25f, 0.6f, f);
        // patch reefs off the shelf: broad tables, the largest of them rings with a lagoon in the middle (small atolls)
        float t = NZ(x / 205.0f - 77.0f, z / 205.0f + 163.0f) * 0.85f + NZ(wx / 37.0f + 5.0f, wz / 37.0f + 27.0f) * 0.12f + NZ(wx / 13.0f + 9.0f, wz / 13.0f - 71.0f) * 0.05f;
        float table = nov_smooth(0.34f, 0.44f, t) * outer;
        if (table > 0.0f) {
            float rim = 9.0f + 5.0f * (NZ(wx / 90.0f + 13.0f, wz / 90.0f - 55.0f) * 0.5f + 0.5f);
            float lagoon = 11.0f * nov_smooth(0.52f, 0.62f, t);
            depth = nov_tlerp(depth, fmin(depth, rim + lagoon), table);
        }
        // pinnacles (bommies) climbing out of the deep, in groups, no two of a height
        float group = nov_smooth(-0.10f, 0.35f, NZ(wx / 190.0f + 233.0f, wz / 190.0f - 31.0f));
        if (group > 0.0f) {
            float rise = nov_ocean_pinnacle(NA, wx, wz, 72.0f, 0.55f, 4.0f, 11.0f, 700.0f) * group * outer;
            if (rise > 0.0f) {
                float tip = 24.0f + 26.0f * NZ(wx / 64.0f + 41.0f, wz / 64.0f + 13.0f);
                depth = nov_tlerp(depth, fmin(depth, fmax(8.0f, tip)), rise);
            }
        }
        // low coral ridges and sand waves on the open floor
        float wave = 1.0f - fabs(NZ(x / 52.0f + 301.0f, z / 52.0f - 21.0f));
        depth -= nov_smooth(0.70f, 0.95f, wave) * 5.0f * nov_smooth(-0.1f, 0.3f, NZ(wx / 170.0f - 5.0f, wz / 170.0f + 91.0f)) * outer * (1.0f - table);
    }
    // blue holes in the shelf
    if (f < 0.35f && dn > 40.0f) {
        float hole = nov_ocean_pinnacle(NA, wx, wz, 520.0f, 0.30f, 15.0f, 13.0f, -900.0f);
        if (hole > 0.0f) {
            float gate = nov_smooth(40.0f, 75.0f, dn) * (1.0f - nov_smooth(0.10f, 0.30f, f));
            float rim = nov_smooth(0.0f, 0.10f, hole) * (1.0f - nov_smooth(0.10f, 0.30f, hole));
            depth = nov_tlerp(depth, fmin(depth, 4.5f), rim * gate);
            depth = nov_tlerp(depth, fmax(depth, 58.0f), nov_smooth(0.22f, 0.62f, hole) * gate);
        }
    }
    return depth;
}

// ------------------------------------------------------------------ Lukewarm Ocean: grassy plateaus

static inline float nov_ocean_lukewarm(NP, int wx, int wz, float dn, float f, float off) {
    float x = wx + NZ(wx / 90.0f + 15.0f, wz / 90.0f - 83.0f) * 26.0f;
    float z = wz + NZ(wx / 90.0f - 67.0f, wz / 90.0f + 37.0f) * 26.0f;
    float q = NZ(x / 230.0f + 171.0f, z / 230.0f - 9.0f) * 0.72f + NZ(x / 84.0f - 3.0f, z / 84.0f + 141.0f) * 0.28f;
    // how high the plateau country stands over the open floor: 0 in the channels, up to 42 blocks on the highest tables
    float lift = nov_smooth(-0.30f, 0.62f, q) * nov_tlerp(9.0f, 42.0f, f) * off;
    float depth = nov_ocean_base(1, f) - lift;
    // steps: the ground is drawn onto shelves; where the edges run is bent by a slow and a fine wave, so no two steps lie side by side in parallel
    float step = 11.0f + 2.0f * NZ(wx / 300.0f - 41.0f, wz / 300.0f + 111.0f);
    float bend = NZ(wx / 105.0f + 33.0f, wz / 105.0f - 57.0f) * 5.0f + NZ(wx / 17.0f - 21.0f, wz / 17.0f + 3.0f) * 0.9f;
    float s = (depth + bend) / step;
    float fl = (float) floor(s);
    float stepped = (fl + nov_smooth(0.30f, 0.70f, s - fl)) * step - bend * 0.35f;
    depth = nov_tlerp(depth, stepped, 0.92f * off);
    return fmax(5.0f, depth + NZ(wx / 26.0f + 61.0f, wz / 26.0f + 19.0f) * 0.7f);
}

// ------------------------------------------------------------------ Ocean: kelp banks

static inline float nov_ocean_kelp(NP, int wx, int wz, float dn, float f, float off) {
    float depth = nov_ocean_base(2, f);
    float hills = NZ(wx / 150.0f - 101.0f, wz / 150.0f + 43.0f) * 10.0f + NZ(wx / 58.0f + 7.0f, wz / 58.0f - 129.0f) * 4.5f;
    depth += hills * nov_tlerp(0.35f, 1.0f, f) * off;
    // banks: their tops lie 20 to 32 blocks under the water, so the kelp reaches the surface from them
    float bank = nov_smooth(-0.02f, 0.42f, NZ(wx / 285.0f + 203.0f, wz / 285.0f - 77.0f) * 0.85f + NZ(wx / 88.0f - 9.0f, wz / 88.0f + 51.0f) * 0.15f);
    float bankTop = 26.0f + hills * 0.45f;
    depth = nov_tlerp(depth, fmin(depth, bankTop), bank * nov_smooth(0.1f, 0.5f, f));
    // craggy reefs: masses of broken rock 6 to 18 blocks high, cut by gullies
    float mass = NZ(wx / 105.0f + 5.0f, wz / 105.0f + 311.0f) * 0.62f + NZ(wx / 43.0f - 59.0f, wz / 43.0f - 17.0f) * 0.30f + NZ(wx / 16.0f + 47.0f, wz / 16.0f - 23.0f) * 0.14f;
    float reef = nov_smooth(0.20f, 0.36f, mass) * off;
    if (reef > 0.0f) {
        float gully = nov_smooth(0.02f, 0.16f, fabs(NZ(wx / 47.0f + 311.0f, wz / 47.0f + 7.0f)));
        float crag = 0.62f + 0.55f * nov_smooth(0.25f, 0.65f, mass) + 0.22f * NZ(wx / 7.0f - 3.0f, wz / 7.0f + 81.0f);
        depth -= reef * (0.25f + 0.75f * gully) * crag * nov_tlerp(5.0f, 17.0f, f);
    }
    // ravines: narrow, winding, 20 to 30 blocks deep
    float line = fabs(NZ(wx / 340.0f - 401.0f, wz / 340.0f + 19.0f) + NZ(wx / 70.0f + 13.0f, wz / 70.0f - 37.0f) * 0.10f);
    float open = nov_smooth(0.0f, 0.3f, NZ(wx / 430.0f + 61.0f, wz / 430.0f + 131.0f));
    float cut = (1.0f - nov_smooth(0.012f, 0.042f, line)) * open * nov_smooth(0.25f, 0.6f, f);
    depth += cut * 26.0f;
    return fmax(5.0f, depth);
}

static inline float nov_ocean_spire(NP, int wx, int wz) {
    const float cell = 33.0f;
    float px = wx + NZ(wx / 12.0f + 17.0f, wz / 12.0f - 91.0f) * 2.2f;
    float pz = wz + NZ(wx / 12.0f - 67.0f, wz / 12.0f + 35.0f) * 2.2f;
    int ci = (int) floor(px / cell - 0.5f);
    int cj = (int) floor(pz / cell - 0.5f);
    float best = 0.0f;
    for (int j = cj; j <= cj + 1; j++) {
        for (int i = ci; i <= ci + 1; i++) {
            float u = NZ(i * 39.1f + 607.0f, j * 27.7f - 45.1f) * 0.5f + 0.5f;
            if (u < 0.52f - 0.34f * NZ((i * cell) / 120.0f + 83.0f, (j * cell) / 120.0f - 19.0f)) continue;
            float jx = NZ(i * 57.7f - 3.1f, j * 33.1f + 401.3f) * 0.27f;
            float jz = NZ(i * 43.3f + 19.7f, j * 63.9f - 307.9f) * 0.27f;
            float v = NZ(i * 21.1f - 509.0f, j * 51.7f + 13.1f) * 0.5f + 0.5f;
            float r = 4.0f + 8.5f * v;
            float dx = px - (i + 0.5f + jx) * cell;
            float dz = pz - (j + 0.5f + jz) * cell;
            float dist = (float) sqrt((double) (dx * dx + dz * dz));
            // leaning: the side toward one direction is drawn out by up to 35 percent
            float lean = dist > 0.01f ? (dx * jx + dz * jz) / (dist * 0.38f) : 0.0f;
            float t = 1.0f - dist / (r * (1.0f + 0.35f * lean));
            if (t <= 0.0f) continue;
            float h = (10.0f + 58.0f * v) * (0.35f * t + 0.65f * t * t * (1.6f - 0.6f * t));
            if (h > best) best = h;
        }
    }
    return best;
}

// ------------------------------------------------------------------ Cold Ocean: the crags

static inline float nov_ocean_crags(NP, int wx, int wz, float dn, float f, float off) {
    float x = wx + NZ(wx / 170.0f + 91.0f, wz / 170.0f + 27.0f) * 38.0f;
    float z = wz + NZ(wx / 170.0f - 13.0f, wz / 170.0f - 117.0f) * 38.0f;
    float r1 = 1.0f - fabs(NZ(x / 205.0f + 19.0f, z / 205.0f - 63.0f));
    float r2 = 1.0f - fabs(NZ(x / 78.0f - 45.0f, z / 78.0f + 9.0f));
    float r3 = 1.0f - fabs(NZ(wx / 31.0f + 4.0f, wz / 31.0f + 93.0f));
    float ridge = r1 * r1 * (30.0f + 13.0f * r2 * r2) + r2 * r2 * 7.0f * r1 + r3 * r3 * 3.0f * r1;
    float depth = nov_ocean_base(3, f) + 9.0f * f - ridge * nov_tlerp(0.16f, 1.0f, f) * off;
    // spires: groves of them, 15 to 55 blocks tall, thin and steep, their tips well under the water
    float grove = nov_smooth(-0.05f, 0.22f, NZ(wx / 370.0f - 211.0f, wz / 370.0f + 157.0f));
    if (grove > 0.0f && f > 0.3f) {
        float s = nov_ocean_spire(NA, wx, wz) * grove * nov_smooth(0.3f, 0.7f, f);
        if (s > 0.0f) depth = fmax(fmin(depth, 13.0f), depth - s);
    }
    // trenches
    float line = fabs(NZ(wx / 940.0f + 33.0f, wz / 940.0f - 271.0f) + NZ(wx / 160.0f - 77.0f, wz / 160.0f + 23.0f) * 0.05f);
    float deep = nov_smooth(0.80f, 1.0f, f) * (1.0f - nov_smooth(0.030f, 0.075f, line));
    if (deep > 0.0f) {
        float bed = 139.0f + NZ(wx / 46.0f + 29.0f, wz / 46.0f - 11.0f) * 3.0f;
        depth = nov_tlerp(depth, bed, deep);
    }
    return depth;
}

// ------------------------------------------------------------------ Breakaway Ocean: where the ice breaks up

static inline float nov_ocean_breakaway(NP, int wx, int wz, float dn, float f, float off) {
    float swell = NZ(wx / 330.0f - 21.0f, wz / 330.0f + 303.0f);
    float depth = nov_ocean_base(4, f) + swell * nov_tlerp(3.0f, 15.0f, f) * off;
    // banks that lie 34 to 44 blocks deep
    float bank = nov_smooth(0.12f, 0.50f, NZ(wx / 410.0f + 71.0f, wz / 410.0f + 87.0f));
    depth = nov_tlerp(depth, fmin(depth, 39.0f + swell * 5.0f), bank * nov_smooth(0.15f, 0.6f, f));
    // moraines: single rounded ridges in long bows
    float bow = fabs(NZ(wx / 290.0f + 501.0f, wz / 290.0f - 33.0f) + NZ(wx / 62.0f + 3.0f, wz / 62.0f + 45.0f) * 0.07f);
    float moraine = (1.0f - nov_smooth(0.0f, 0.10f, bow)) * nov_smooth(-0.25f, 0.2f, NZ(wx / 260.0f - 7.0f, wz / 260.0f - 191.0f));
    depth -= moraine * nov_tlerp(3.0f, 13.0f, f) * off;
    // furrows: two sets, nearly straight, each a rounded trough of two to four blocks with a low lip; none on the deepest ground
    float shallowEnough = 1.0f - nov_smooth(58.0f, 80.0f, depth);
    if (shallowEnough > 0.0f) {
        float a = wx * 0.819f + wz * 0.574f, b = wz * 0.819f - wx * 0.574f;
        float bend = NZ(wx / 210.0f - 3.0f, wz / 210.0f + 91.0f) * 24.0f;
        float g1 = fabs(NZ(a / 260.0f + 9.0f, (b + bend) / 47.0f - 5.0f));
        float g2 = fabs(NZ((a * 0.9f + b * 0.44f) / 230.0f - 77.0f, (b * 0.9f - a * 0.44f + bend) / 58.0f + 13.0f));
        float g = fmin(g1, g2 + 0.03f);
        // a berg touches ground, digs in, lifts off again: the furrows come and go along their length
        float dug = nov_smooth(-0.05f, 0.35f, NZ(wx / 120.0f + 61.0f, wz / 120.0f - 29.0f));
        float furrow = (3.6f * (1.0f - nov_smooth(0.0f, 0.15f, g)) - 1.0f * nov_smooth(0.12f, 0.20f, g) * (1.0f - nov_smooth(0.20f, 0.36f, g))) * dug;
        depth += furrow * shallowEnough * off;
    }
    return fmax(5.0f, depth);
}

// ------------------------------------------------------------------ Arctic Serene: glacial troughs

static inline float nov_ocean_arctic(NP, int wx, int wz, float dn, float f, float off) {
    float depth = nov_ocean_base(5, f);
    float x = wx + NZ(wx / 260.0f + 65.0f, wz / 260.0f - 149.0f) * 45.0f;
    float z = wz + NZ(wx / 260.0f - 39.0f, wz / 260.0f + 211.0f) * 45.0f;
    float v = fabs(NZ(x / 880.0f + 121.0f, z / 880.0f - 87.0f) + NZ(x / 310.0f - 57.0f, z / 310.0f + 5.0f) * 0.16f);
    // 1 on the banks, 0 on a trough's floor, a smooth U-shaped wall between; troughs open into wide basins where no bank stands
    float country = nov_smooth(-0.35f, 0.15f, NZ(wx / 1250.0f + 31.0f, wz / 1250.0f + 173.0f));
    float bank = nov_smoother(0.05f, 0.27f, v) * country;
    float bankDepth = 50.0f + NZ(wx / 380.0f - 15.0f, wz / 380.0f - 51.0f) * 12.0f;
    depth = nov_tlerp(depth, nov_tlerp(depth + 5.0f * f, fmin(depth, bankDepth), bank), nov_smooth(0.1f, 0.6f, f));
    // whalebacks: rounded rock backs, twice as long as wide, on the banks
    float a = wx * 0.602f + wz * 0.799f, b = wz * 0.602f - wx * 0.799f;
    float g = NZ(a / 130.0f + 11.0f, b / 60.0f - 27.0f);
    float back = nov_smooth(0.05f, 0.75f, g);
    depth -= back * 10.0f * fmax(bank, 1.0f - f) * off;
    return fmax(5.0f, depth + NZ(wx / 70.0f + 23.0f, wz / 70.0f + 67.0f) * 1.2f);
}

static inline float nov_ocean_depth(NP, int wx, int wz, float dn, float temp) {
    float f = nov_ocean_descent(NA, wx, wz, dn);
    float off = nov_smooth(24.0f, 90.0f, dn); // landscapes start past the beach's own shallows
    if (temp > NOV_WARM_FROM + NOV_OCEAN_BLEND) return nov_ocean_warm(NA, wx, wz, dn, f, off);
    if (temp > NOV_WARM_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_lukewarm(NA, wx, wz, dn, f, off), nov_ocean_warm(NA, wx, wz, dn, f, off), nov_smooth(NOV_WARM_FROM - NOV_OCEAN_BLEND, NOV_WARM_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_LUKEWARM_FROM + NOV_OCEAN_BLEND) return nov_ocean_lukewarm(NA, wx, wz, dn, f, off);
    if (temp > NOV_LUKEWARM_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_kelp(NA, wx, wz, dn, f, off), nov_ocean_lukewarm(NA, wx, wz, dn, f, off), nov_smooth(NOV_LUKEWARM_FROM - NOV_OCEAN_BLEND, NOV_LUKEWARM_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_OCEAN_FROM + NOV_OCEAN_BLEND) return nov_ocean_kelp(NA, wx, wz, dn, f, off);
    if (temp > NOV_OCEAN_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_crags(NA, wx, wz, dn, f, off), nov_ocean_kelp(NA, wx, wz, dn, f, off), nov_smooth(NOV_OCEAN_FROM - NOV_OCEAN_BLEND, NOV_OCEAN_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_COLD_FROM + NOV_OCEAN_BLEND) return nov_ocean_crags(NA, wx, wz, dn, f, off);
    if (temp > NOV_COLD_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_breakaway(NA, wx, wz, dn, f, off), nov_ocean_crags(NA, wx, wz, dn, f, off), nov_smooth(NOV_COLD_FROM - NOV_OCEAN_BLEND, NOV_COLD_FROM + NOV_OCEAN_BLEND, temp));
    if (temp > NOV_BREAKAWAY_FROM + NOV_OCEAN_BLEND) return nov_ocean_breakaway(NA, wx, wz, dn, f, off);
    if (temp > NOV_BREAKAWAY_FROM - NOV_OCEAN_BLEND) return nov_tlerp(nov_ocean_arctic(NA, wx, wz, dn, f, off), nov_ocean_breakaway(NA, wx, wz, dn, f, off), nov_smooth(NOV_BREAKAWAY_FROM - NOV_OCEAN_BLEND, NOV_BREAKAWAY_FROM + NOV_OCEAN_BLEND, temp));
    return nov_ocean_arctic(NA, wx, wz, dn, f, off);
}
