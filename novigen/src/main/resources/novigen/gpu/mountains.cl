// Novigen GPU kernels: mountains, hill relief, Highland Savanna mask, continent grid lookup and the mountain slope limiter, ported line for line from
// NovigenMountains, NovigenTectonics and NovigenTerrain. Concatenated after simplex2.cl and terrain_parts.cl, behind a generated header that
// defines NOV_TECTONIC (0/1), NOV_STYLE, NOV_WIDEN, NOV_MASSIF_SCALE, NOV_RANGE_SCALE, NOV_STYLE1_COS, NOV_STYLE1_SIN (exact Java floats, hex literals)
// and the ring offset tables NOV_RING_DX / NOV_RING_DZ (the CPU's own Math.round(cos * r), computed once on the host).
//
// Math.pow/cos/sin/sqrt are evaluated in double like Java; the parity test counts any column where that ever shows in a float.

static inline float nov_clamp01(float x) {
    return fmax(0.0f, fmin(1.0f, x));
}

static inline float nov_ridged(NP, float x, float z) {
    float v = NZ(x, z);
    return 1.0f - (float) sqrt((double) (v * v + 0.0144f)) + 0.04f;
}

#define NOV_EMERALD_EDGE0 0.12f
#define NOV_EMERALD_EDGE1 0.40f
// gentle Emerald flanks: the same numbers as the constants in NovigenMountains
#define NOV_EMERALD_BREADTH 3.4f
#define NOV_EMERALD_APRON 0.19f
#define NOV_EMERALD_SHAPE_EDGE1 0.30f
#define NOV_EMERALD_SHAPE_COLD 0.115f
#define NOV_EMERALD_REGION_SCALE 1900.0f
#define NOV_EMERALD_MASSIF 0.34f
#define NOV_EMERALD_COLD_EDGE0 0.20f
#define NOV_EMERALD_COLD_EDGE1 0.06f
#define NOV_EMERALD_COAST_NEAR 40.0f
#define NOV_EMERALD_COAST_FULL 480.0f
#define NOV_EMERALD_EVEN 0.0f
#define NOV_EMERALD_EVEN_LEVEL 0.26f
#define NOV_EMERALD_FLOOR_CLIMB 0.32f
#define NOV_EMERALD_TOOTH_FINENESS 2.0f
#define NOV_EMERALD_TOOTH_HEIGHT 0.12f
#define NOV_EMERALD_LIFT 1.0f
#define NOV_EMERALD_RAMP 0.12f
#define NOV_EMERALD_CREST_ALLOWANCE 4.0f

static inline float nov_emerald_region(NP, int wx, int wz) {
    return NZ(wx / NOV_EMERALD_REGION_SCALE + 233.0f, wz / NOV_EMERALD_REGION_SCALE - 417.0f);
}

// Ruby Ranges (NovigenMountains.RUBY_*)
#define NOV_RUBY_REGION_SCALE 1500.0f
#define NOV_RUBY_EDGE0 0.04f
#define NOV_RUBY_EDGE1 0.28f
#define NOV_RUBY_MASSIF 0.30f
#define NOV_RUBY_APRON 0.12f
#define NOV_RUBY_WARM_EDGE0 0.34f
#define NOV_RUBY_WARM_EDGE1 0.18f
#define NOV_RUBY_LIFT 0.45f
#define NOV_RUBY_CREST_ALLOWANCE 7.0f

static inline float nov_ruby_region(NP, int wx, int wz) {
    return NZ(wx / NOV_RUBY_REGION_SCALE + 611.0f, wz / NOV_RUBY_REGION_SCALE - 179.0f);
}

static inline float nov_ruby_region_weight(NP, int wx, int wz) {
    float r = nov_smooth(NOV_RUBY_EDGE0, NOV_RUBY_EDGE1, nov_ruby_region(NA, wx, wz));
    if (r <= 0.0f) return 0.0f;
    return r * (1.0f - nov_smooth(NOV_EMERALD_EDGE0, NOV_EMERALD_SHAPE_EDGE1, nov_emerald_region(NA, wx, wz)));
}

static inline float nov_ruby_weight(NP, int wx, int wz, float temp) {
    return nov_ruby_region_weight(NA, wx, wz) * nov_smooth(NOV_RUBY_WARM_EDGE0, NOV_RUBY_WARM_EDGE1, temp);
}

static inline float nov_emerald_weight(NP, int wx, int wz, float temp) {
    return nov_smooth(NOV_EMERALD_EDGE0, NOV_EMERALD_EDGE1, nov_emerald_region(NA, wx, wz)) * nov_smooth(NOV_EMERALD_COLD_EDGE0, NOV_EMERALD_COLD_EDGE1, temp);
}

static inline float nov_arete(NP, float x, float z) {
    float v = NZ(x, z);
    return fmax(0.0f, 1.0f - ((float) sqrt((double) (v * v + 0.0009f)) - 0.03f) * 1.35f);
}

static inline float nov_emerald_skeleton(NP, float x, float z) {
    float a = nov_arete(NA, x / 235.0f + 503.0f, z / 235.0f - 211.0f);
    float u = x * 0.8f + z * 0.6f;
    float v = z * 0.8f - x * 0.6f;
    float b = nov_arete(NA, u / 105.0f - 87.0f, v / 150.0f + 391.0f);
    float main_ = a * a * (0.45f + 0.55f * a);
    float spur = b * b * (0.35f + 0.65f * b) * nov_smooth(0.05f, 0.75f, a);
    float floor_ = 0.07f + 0.045f * NZ(x / 83.0f + 61.0f, z / 83.0f - 17.0f) + 0.015f * NZ(x / 27.0f - 5.0f, z / 27.0f + 71.0f);
    float prox = 1.0f - nov_smooth(0.0f, 1.0f, fabs(NZ(x / 235.0f + 503.0f, z / 235.0f - 211.0f)));
    floor_ += NOV_EMERALD_FLOOR_CLIMB * prox * (1.0f - main_);
    return floor_ + 0.58f * main_ + 0.30f * spur * (1.0f - 0.55f * main_);
}

static inline uint nov_gully_hash(int ix, int iz, int salt) {
    uint h = (as_uint(ix) * 0x27d4eb2du) ^ (as_uint(iz) * 0x165667b1u) ^ as_uint(salt);
    h ^= h >> 15;
    h *= 0x2c1b3c6du;
    h ^= h >> 12;
    h *= 0x297a2d39u;
    return h ^ (h >> 15);
}

static inline void nov_gullies(float px, float pz, float dx, float dz, int salt, float* out) {
    int cx = (int) floor(px);
    int cz = (int) floor(pz);
    float sum = 0.0f, sx = 0.0f, sz = 0.0f, weights = 0.0f;
    for (int j = -1; j <= 2; j++) {
        for (int i = -1; i <= 2; i++) {
            uint h = nov_gully_hash(cx + i, cz + j, salt);
            float ox = px - (cx + i) - (h & 1023u) / 1024.0f;
            float oz = pz - (cz + j) - ((h >> 10) & 1023u) / 1024.0f;
            float w = 1.0f - (ox * ox + oz * oz) / 2.25f;
            if (w <= 0.0f) continue;
            w = w * w * w;
            float t = ox * dx + oz * dz;
            float f = t - (float) floor(t);
            float q = fabs(f - 0.5f) * 2.0f;
            float wave = q * q * (2.0f - q * q * 0.35f) * 1.2f - 0.9f;
            float slope = (f < 0.5f ? -2.0f : 2.0f) * q * (4.0f - 1.4f * q * q) * 1.2f;
            sum += wave * w;
            sx += slope * dx * w;
            sz += slope * dz * w;
            weights += w;
        }
    }
    out[0] = sum / weights;
    out[1] = sx / weights;
    out[2] = sz / weights;
}


// ---- NovigenAlpine (pointed alpine massifs of the Emerald Mountains), line for line from NovigenAlpine.java ----
#define NOV_ALP_NOMINAL 300.0f
#define NOV_ALP_CELL 940.0f
#define NOV_ALP_REACH 450.0f
#define NOV_ALP_PEAK_POWER 1.8f
#define NOV_ALP_SPINE_K 4.0f
#define NOV_ALP_PRESENT 0.85f
#define NOV_ALP_CELL2 325.0f
#define NOV_ALP_REACH2 206.0f
#define NOV_ALP_POWER2 1.3f
#define NOV_ALP_PRESENT2 0.65f
#define NOV_ALP_SPINE_K2 4.0f
#define NOV_ALP_GULLY_DEPTH (44.0f / 285.0f)
#define NOV_ALP_CREST0 0.35f
#define NOV_ALP_CREST1 0.65f
#define NOV_ALP_SPINE_FLAT 0.7f
#define NOV_ALP_CALM0 0.12f
#define NOV_ALP_CALM1 0.40f
#define NOV_ALP_LEDGE_ALT0 0.14f
#define NOV_ALP_LEDGE_ALT1 0.30f
#define NOV_ALP_RUBBLE_ALT0 0.25f
#define NOV_ALP_RUBBLE_ALT1 0.50f
#define NOV_ALP_WEATHER 0.4f
// Ruby Ranges (variant 1), see NovigenAlpine.R_*
#define NOV_ALP_R_CELL 440.0f
#define NOV_ALP_R_REACH 270.0f
#define NOV_ALP_R_PEAK_POWER 1.15f
#define NOV_ALP_R_SPINE_K 6.0f
#define NOV_ALP_R_PRESENT 0.95f
#define NOV_ALP_R_CELL2 180.0f
#define NOV_ALP_R_REACH2 120.0f
#define NOV_ALP_R_POWER2 1.1f
#define NOV_ALP_R_PRESENT2 0.8f
#define NOV_ALP_R_SPINE_K2 6.0f
#define NOV_ALP_R_GULLY_DEPTH (58.0f / 285.0f)
#define NOV_ALP_R_WEATHER 0.55f

static inline int nov_alp_hash(int a, int b, int s) {
    uint h = as_uint(a) * 374761393u + as_uint(b) * 668265263u + as_uint(s) * 2147483647u;
    h = (h ^ (h >> 13)) * 1274126177u;
    return as_int(h ^ (h >> 16));
}

static inline float nov_alp_unit(int a, int b, int s) {
    return (float) (as_uint(nov_alp_hash(a, b, s)) & 0xffffu) / 65535.0f;
}

static inline void nov_alp_massifs(NP, float px0, float pz0, float cell, float reach, float power, float present, float spineK,
        bool gullies, float gullyDepth, int seed, float* out) {
    float x = px0 + NZ(px0 / 190.0f + 7.0f, pz0 / 190.0f - 3.0f) * 70.0f;
    float z = pz0 + NZ(px0 / 190.0f - 51.0f, pz0 / 190.0f + 19.0f) * 70.0f;
    int ci = (int) floor((double) (x / cell));
    int cj = (int) floor((double) (z / cell));
    float gw1 = gullies ? NZ(px0 / 44.0f + 13.0f, pz0 / 44.0f - 29.0f) * 2.2f : 0.0f;
    float gw2 = gullies ? NZ(px0 / 17.0f - 71.0f, pz0 / 17.0f + 41.0f) * 2.2f : 0.0f;
    float best = 0.0f, bestCrest = 0.0f;
    for (int dj = -1; dj <= 1; dj++) {
        for (int di = -1; di <= 1; di++) {
            int gi = ci + di, gj = cj + dj;
            if (nov_alp_unit(gi, gj, seed + 14) >= present) continue;
            float cx = (gi + 0.25f + 0.5f * nov_alp_unit(gi, gj, seed + 11)) * cell;
            float cz = (gj + 0.25f + 0.5f * nov_alp_unit(gi, gj, seed + 12)) * cell;
            float hp = 0.7f + 0.3f * nov_alp_unit(gi, gj, seed + 13);
            float ph = nov_alp_unit(gi, gj, seed + 15) * 6.28f;
            float rp = reach * (0.8f + 0.4f * nov_alp_unit(gi, gj, seed + 17));
            float dx = x - cx, dz = z - cz;
            float d = (float) sqrt((double) (dx * dx + dz * dz)) + 1.0e-3f;
            if (d >= rp * 1.05f) continue;
            float th = (float) atan2((double) dz, (double) dx);
            float thw = th + 0.20f * (float) sin((double) (d / 107.0f + ph)) + 0.10f * (float) sin((double) (d / 40.0f + 2.0f * ph));
            float sp = 0.5f + 0.5f * (float) cos((double) (spineK * thw + ph));
            float sp2 = 0.5f + 0.5f * (float) cos((double) (2.3f * spineK * thw + 3.0f * ph));
            float ridge = 0.62f * sp + 0.38f * sp2;
            float rr = (float) pow((double) ridge, 0.85);
            rr = rr * (1.0f - NOV_ALP_SPINE_FLAT) + nov_smooth(0.30f, 0.75f, ridge) * NOV_ALP_SPINE_FLAT;
            float rch = rp * (0.50f + 0.50f * rr);
            float prof = fmax(0.0f, fmin(1.0f, 1.0f - d / rch));
            float base = hp * (float) pow((double) prof, (double) power);
            float val = base;
            float crest = 1.0f;
            if (gullies && prof > 0.0f) {
                float gsum = 0.0f, wsum = 0.0f;
                for (int j = 0; j < 4; j++) {
                    float nn = 8.0f * (float) (1 << j);
                    float center = 56.0f * (float) (1 << j);
                    float lg = (float) log((double) (d / center));
                    float wj = (float) exp((double) (-(lg * lg) / 1.1f));
                    float phase = nn * thw + 0.9f * gw1 + 0.5f * gw2 + ph * (float) (j + 1);
                    float u = phase / 6.2831853f;
                    float s = 1.0f - 2.0f * fabs(u - (float) floor((double) (u + 0.5f))) * 2.0f;
                    s = fmax(-1.0f, fmin(1.0f, s));
                    float g = nov_smooth(NOV_ALP_CREST0, NOV_ALP_CREST1, 0.5f + 0.5f * s);
                    gsum += wj * g;
                    wsum += wj;
                }
                float g = gsum / (wsum + 1.0e-3f);
                float amask = nov_smooth(NOV_ALP_CALM0, NOV_ALP_CALM1, prof) * (1.0f - 0.75f * nov_smooth(0.78f, 1.0f, prof));
                float depth = gullyDepth * amask * fmin(1.0f, wsum) * (float) sqrt((double) base);
                val = base - depth * (1.0f - g);
                crest = g;
            }
            if (val > best) {
                best = val;
                bestCrest = crest;
            }
        }
    }
    out[0] = best;
    out[1] = bestCrest;
}

static inline float nov_alp_core(NP, float x, float z, int variant, float* out) {
    float a[2];
    float b[2];
    if (variant == 0) {
        nov_alp_massifs(NA, x, z, NOV_ALP_CELL, NOV_ALP_REACH, NOV_ALP_PEAK_POWER, NOV_ALP_PRESENT, NOV_ALP_SPINE_K, true, NOV_ALP_GULLY_DEPTH, 1021, a);
        nov_alp_massifs(NA, x, z, NOV_ALP_CELL2, NOV_ALP_REACH2, NOV_ALP_POWER2, NOV_ALP_PRESENT2, NOV_ALP_SPINE_K2, false, NOV_ALP_GULLY_DEPTH, 2077, b);
    } else {
        nov_alp_massifs(NA, x, z, NOV_ALP_R_CELL, NOV_ALP_R_REACH, NOV_ALP_R_PEAK_POWER, NOV_ALP_R_PRESENT, NOV_ALP_R_SPINE_K, true, NOV_ALP_R_GULLY_DEPTH, 3041, a);
        nov_alp_massifs(NA, x, z, NOV_ALP_R_CELL2, NOV_ALP_R_REACH2, NOV_ALP_R_POWER2, NOV_ALP_R_PRESENT2, NOV_ALP_R_SPINE_K2, false, NOV_ALP_R_GULLY_DEPTH, 4093, b);
    }
    float rel = a[0] + 0.20f * b[0] * nov_smooth(0.12f, 0.45f, a[0]) * (1.0f - 0.5f * nov_smooth(0.7f, 1.0f, a[0]));
    out[0] = rel;
    out[1] = a[1];
    return rel;
}

static inline float nov_alp_shape(NP, float x, float z, int variant) {
    const float weather = variant == 0 ? NOV_ALP_WEATHER : NOV_ALP_R_WEATHER;
    float c[2];
    float rel = nov_alp_core(NA, x, z, variant, c);
    if (rel <= 0.0f) return 0.0f;
    float t[2];
    float ex = nov_alp_core(NA, x + 3.0f, z, variant, t);
    float ez = nov_alp_core(NA, x, z + 3.0f, variant, t);
    float gx = (ex - rel) * NOV_ALP_NOMINAL / 4.8f;
    float gz = (ez - rel) * NOV_ALP_NOMINAL / 4.8f;
    float slope = (float) sqrt((double) (gx * gx + gz * gz));
    float steep = nov_smooth(0.5f, 1.0f, slope);
    float hb = rel * NOV_ALP_NOMINAL;
    float ledgeMask = steep * nov_smooth(NOV_ALP_LEDGE_ALT0, NOV_ALP_LEDGE_ALT1, rel);
    if (ledgeMask > 0.0f) {
        float tt = 8.0f * NZ(x / 37.0f + 101.0f, z / 37.0f - 17.0f) * 2.2f + 3.5f * NZ(x / 11.0f - 43.0f, z / 11.0f + 61.0f) * 2.2f
                + 1.8f * NZ(x / 4.0f + 9.0f, z / 4.0f - 77.0f) * 2.2f + 6.0f * NZ(x / 300.0f + 5.0f, z / 300.0f + 8.0f) * 2.2f;
        float ledge = 5.0f + 4.0f * nov_smooth(-1.0f, 1.0f, NZ(x / 88.0f - 33.0f, z / 88.0f + 12.0f) * 2.2f);
        float u = (hb + tt) / ledge;
        float fl = (float) floor((double) u);
        float fr = u - fl;
        float f = (fl + 0.15f * fr + 0.85f * nov_smooth(0.62f, 0.95f, fr)) * ledge;
        hb += (f - tt - hb) * ledgeMask * fmin(1.0f, 0.95f * weather * 2.5f);
    }
    float rubbleMask = fmax(steep, c[1]) * nov_smooth(NOV_ALP_RUBBLE_ALT0, NOV_ALP_RUBBLE_ALT1, rel);
    if (rubbleMask > 0.0f) {
        float r = NZ(x / 4.4f + 3.0f, z / 4.4f - 9.0f) * 2.2f + 0.7f * NZ(x / 1.9f - 6.0f, z / 1.9f + 14.0f) * 2.2f;
        hb += rubbleMask * weather * (float) floor((double) (r * 0.9f + 0.5f)) * 1.0f;
    }
    if (variant == 1) {
        float spireMask = nov_smooth(0.22f, 0.65f, rel);
        if (spireMask > 0.0f) {
            float s1 = nov_ridged(NA, x / 62.0f + 31.0f, z / 62.0f - 17.0f);
            float s2 = nov_ridged(NA, x / 26.0f - 9.0f, z / 26.0f + 44.0f);
            hb = hb * (1.0f - 0.12f * spireMask) + spireMask * (s1 * s1 * s1 * 95.0f + s2 * s2 * 30.0f);
        }
    }
    return fmax(0.0f, hb / NOV_ALP_NOMINAL);
}

static inline float nov_emerald_ridges(NP, float fx, float fz, float eroded, float peaks, float crease) {
    return nov_clamp01(nov_alp_shape(NA, fx, fz, 0));
}

static inline float nov_mountain_mask(NP, int wx, int wz) {
#if NOV_TECTONIC
    const float k = NOV_MASSIF_SCALE;
#else
    const float k = 1.0f;
#endif
    float wx1 = wx + NZ(wx * 0.00095f / k + 311.0f, wz * 0.00095f / k - 197.0f) * 180.0f * k;
    float wz1 = wz + NZ(wx * 0.00095f / k - 523.0f, wz * 0.00095f / k + 743.0f) * 180.0f * k;
#if NOV_TECTONIC
    wx1 += NZ(wx / (170.0f * k) + 53.0f, wz / (170.0f * k) - 29.0f) * 75.0f * k;
    wz1 += NZ(wx / (170.0f * k) - 97.0f, wz / (170.0f * k) + 61.0f) * 75.0f * k;
#endif
    float blob = NZ(wx1 / (480.0f * k) + 41.0f, wz1 / (480.0f * k) - 83.0f) * 0.74f + NZ(wx1 / (200.0f * k) - 9.0f, wz1 / (200.0f * k) + 61.0f) * 0.26f;
#if NOV_TECTONIC
    blob += NZ(wx1 / (95.0f * k) - 301.0f, wz1 / (95.0f * k) + 17.0f) * 0.11f;
    float eg = nov_smooth(NOV_EMERALD_EDGE0, NOV_EMERALD_EDGE1, nov_emerald_region(NA, wx, wz));
    blob += NOV_EMERALD_MASSIF * eg;
    float rg = nov_ruby_region_weight(NA, wx, wz);
    blob += NOV_RUBY_MASSIF * rg;
    return nov_smooth(0.40f - (0.07f + NOV_EMERALD_APRON) * eg - NOV_RUBY_APRON * rg, 0.62f - 0.05f * eg - 0.03f * rg, blob);
#else
    return nov_smooth(0.40f, 0.62f, blob);
#endif
}

static inline float nov_eroded_relief(NP, float x, float z) {
    float sum = 0.0f;
    float norm = 0.0f;
    float amp = 0.5f;
    float freq = 1.0f / 330.0f;
    float gxAcc = 0.0f;
    float gzAcc = 0.0f;
    float ox = 0.0f;
    float oz = 0.0f;
    for (int o = 0; o < 5; o++) {
        float px = x * freq + ox;
        float pz = z * freq + oz;
        float v = nov_ridged(NA, px, pz);
        float e = 0.07f;
        float gx = (nov_ridged(NA, px + e, pz) - nov_ridged(NA, px - e, pz)) / (2.0f * e);
        float gz = (nov_ridged(NA, px, pz + e) - nov_ridged(NA, px, pz - e)) / (2.0f * e);
        gxAcc += gx * amp;
        gzAcc += gz * amp;
        float damp = 1.0f / (1.0f + 1.6f * (gxAcc * gxAcc + gzAcc * gzAcc));
        sum += amp * v * v * damp;
        norm += amp;
        freq *= 2.07f;
        amp *= 0.52f;
        ox += 17.3f;
        oz -= 11.9f;
    }
    return nov_clamp01(sum / norm * 1.55f);
}

static inline float nov_peak_field(NP, float x, float z) {
    float a = nov_ridged(NA, x / 140.0f + 301.0f, z / 140.0f - 157.0f);
    float b = nov_ridged(NA, x / 71.0f - 43.0f, z / 71.0f + 229.0f);
    float p = nov_clamp01(a * 0.72f + b * 0.28f);
    return nov_smooth(0.45f, 0.95f, p * p);
}

static inline float nov_gorge_crease(NP, float x, float z) {
    float wx = x + NZ(x / 210.0f + 5.0f, z / 210.0f - 9.0f) * 70.0f;
    float wz = z + NZ(x / 210.0f - 31.0f, z / 210.0f + 17.0f) * 70.0f;
    float v = NZ(wx / 150.0f + 77.0f, wz / 150.0f - 41.0f);
    float a = (float) sqrt((double) (v * v + 0.0064f)) - 0.08f;
    return 1.0f - nov_smooth(0.0f, 0.30f, a);
}

// ---- NovigenTectonics

__constant float NOV_PV_X[7] = {-1.0f, -0.78f, -0.35f, 0.0f, 0.38f, 0.74f, 1.0f};
__constant float NOV_PV_Y[7] = {0.00f, 0.05f, 0.22f, 0.42f, 0.68f, 0.92f, 1.00f};
__constant float NOV_PV_Y_TECTONIC[7] = {0.00f, 0.04f, 0.15f, 0.34f, 0.64f, 0.90f, 1.00f};
__constant float NOV_HILL_X[6] = {-1.0f, -0.6f, -0.1f, 0.35f, 0.8f, 1.0f};
__constant float NOV_HILL_Y[6] = {0.00f, 0.10f, 0.34f, 0.66f, 0.92f, 1.00f};

static inline float nov_tangent(__constant const float* xs, __constant const float* ys, int n, int k) {
    if (k == 0) return (ys[1] - ys[0]) / (xs[1] - xs[0]);
    if (k == n - 1) return (ys[n - 1] - ys[n - 2]) / (xs[n - 1] - xs[n - 2]);
    float a = (ys[k] - ys[k - 1]) / (xs[k] - xs[k - 1]);
    float b = (ys[k + 1] - ys[k]) / (xs[k + 1] - xs[k]);
    if (a * b <= 0.0f) return 0.0f;
    return 2.0f * a * b / (a + b);
}

static inline float nov_spline(float x, __constant const float* xs, __constant const float* ys, int n) {
    if (x <= xs[0]) return ys[0];
    if (x >= xs[n - 1]) return ys[n - 1];
    int i = 0;
    while (x > xs[i + 1]) i++;
    float m0 = nov_tangent(xs, ys, n, i);
    float m1 = nov_tangent(xs, ys, n, i + 1);
    float h = xs[i + 1] - xs[i];
    float t = (x - xs[i]) / h;
    float t2 = t * t, t3 = t2 * t;
    return (2 * t3 - 3 * t2 + 1) * ys[i] + (t3 - 2 * t2 + t) * h * m0 + (-2 * t3 + 3 * t2) * ys[i + 1] + (t3 - t2) * h * m1;
}

static inline float nov_weirdness(NP, float x, float z, float scale, float seedX, float seedZ) {
    float wx = x + NZ(x / 310.0f + seedX, z / 310.0f - seedZ) * 70.0f;
    float wz = z + NZ(x / 310.0f - seedZ, z / 310.0f + seedX) * 70.0f;
    float w = NZ(wx / scale + seedX * 0.37f, wz / scale + seedZ * 0.21f) * 0.78f
            + NZ(wx / (scale * 0.43f) - seedZ * 0.11f, wz / (scale * 0.43f) + seedX * 0.17f) * 0.22f;
    return fmax(-1.0f, fmin(1.0f, w * 1.45f));
}

static inline float nov_peaks_valleys(float w) {
    return -3.0f * (fabs(fabs(w) - 2.0f / 3.0f) - 1.0f / 3.0f);
}

static inline float nov_align_u(float fx, float fz) {
    return (fx * NOV_STYLE1_COS + fz * NOV_STYLE1_SIN) * 0.55f;
}

static inline float nov_align_v(float fx, float fz) {
    return -fx * NOV_STYLE1_SIN + fz * NOV_STYLE1_COS;
}

static inline float nov_mountain_shape(NP, float fx, float fz, float mountains) {
    float gx = fx, gz = fz;
#if NOV_STYLE == 1
    gx = nov_align_u(fx, fz);
    gz = nov_align_v(fx, fz);
#endif
#if NOV_STYLE == 1
    float s1 = 190.0f;
    float s2 = 330.0f;
#elif NOV_STYLE == 2
    float s1 = 170.0f;
    float s2 = 300.0f;
#else
    float s1 = 150.0f;
    float s2 = 270.0f;
#endif
    float pv = nov_peaks_valleys(nov_weirdness(NA, gx, gz, s1, 13.0f, 29.0f));
#if NOV_STYLE == 1
    float base = nov_spline(pv, NOV_PV_X, NOV_PV_Y_TECTONIC, 7);
#else
    float base = nov_spline(pv, NOV_PV_X, NOV_PV_Y, 7);
#endif
    float pv2 = nov_peaks_valleys(nov_weirdness(NA, gx, gz, s2, 71.0f, 5.0f));
    float summit = nov_smooth(0.25f, 0.95f, pv2) * nov_smooth(0.45f, 1.0f, base);
#if NOV_STYLE == 0
    float height = nov_clamp01(base * (0.86f + 0.14f * summit) + 0.10f * summit * summit);
#else
    float height = nov_clamp01(base * (0.86f + 0.14f * summit) + 0.16f * summit * summit);
#endif
#if NOV_STYLE == 2
    float bands = 6.0f;
    float tb = height * bands;
    float fl = (float) floor((double) tb);
    float face = fl + nov_smooth(0.50f, 0.80f, tb - fl);
    float stepped = nov_clamp01(face / bands);
    height = nov_tlerp(height, stepped, 0.62f * nov_smooth(0.12f, 0.45f, height));
#endif
    float jag = NZ(fx / 21.0f + 211.0f, fz / 21.0f - 97.0f) * 0.55f + NZ(fx / 9.0f - 33.0f, fz / 9.0f + 140.0f) * 0.25f
            + NZ(fx / 47.0f + 8.0f, fz / 47.0f + 61.0f) * 0.20f;
#if NOV_STYLE == 2
    float jagAmp = 0.115f;
#elif NOV_STYLE == 1
    float jagAmp = 0.075f;
#else
    float jagAmp = 0.05f;
#endif
    float amp = jagAmp * nov_smooth(0.40f, 0.95f, height) * nov_smooth(0.35f, 0.9f, mountains);
    return nov_clamp01(height + jag * amp);
}

static inline float nov_crest_agreement(NP, float fx, float fz) {
    float gx = fx, gz = fz;
#if NOV_STYLE == 1
    gx = nov_align_u(fx, fz);
    gz = nov_align_v(fx, fz);
    float s1 = 190.0f;
#elif NOV_STYLE == 2
    float s1 = 170.0f;
#else
    float s1 = 150.0f;
#endif
    return nov_smooth(-0.55f, 0.70f, nov_peaks_valleys(nov_weirdness(NA, gx, gz, s1, 13.0f, 29.0f)));
}

static inline float nov_hill_relief(NP, int wx, int wz) {
    float region = NZ(wx / 1100.0f + 57.0f, wz / 1100.0f - 123.0f) * 0.5f + 0.5f;
    float weight = nov_smooth(0.22f, 0.50f, region);
    if (weight <= 0.0f) return 0.0f;
    float fx = wx + NZ(wx / 240.0f + 5.0f, wz / 240.0f - 61.0f) * 55.0f;
    float fz = wz + NZ(wx / 240.0f - 91.0f, wz / 240.0f + 13.0f) * 55.0f;
    float pv = nov_peaks_valleys(nov_weirdness(NA, fx, fz, 460.0f, 41.0f, 17.0f));
    float shape = nov_spline(pv, NOV_HILL_X, NOV_HILL_Y, 6);
    float amp = 28.0f + 46.0f * nov_smooth(0.40f, 0.90f, NZ(wx / 760.0f - 211.0f, wz / 760.0f + 311.0f) * 0.5f + 0.5f);
    float rough = (NZ(fx / 23.0f + 71.0f, fz / 23.0f - 5.0f) * 0.6f + NZ(fx / 10.0f - 19.0f, fz / 10.0f + 83.0f) * 0.25f) * 1.6f * shape;
    float pv2 = nov_peaks_valleys(nov_weirdness(NA, fx, fz, 170.0f, 97.0f, 61.0f));
    float flank = nov_spline(pv2, NOV_HILL_X, NOV_HILL_Y, 6) * 0.55f * (0.35f + 0.65f * shape) * 8.0f;
    return weight * (shape * amp + flank + rough);
}

// ---- NovigenMountains.mountainElevation

static inline float nov_mountain_elevation(NP, int wxReal, int wzReal, float mountains, float flat, float temp, float rain) {
    if (mountains <= 0.0f) {
        return 0.0f;
    }
#if NOV_TECTONIC
    const float widen = NOV_WIDEN;
#else
    const float widen = 1.0f;
#endif
    const float wx = wxReal / widen, wz = wzReal / widen;

    float fx = wx + NZ(wx * 0.0014f + 713.0f, wz * 0.0014f - 291.0f) * 135.0f;
    float fz = wz + NZ(wx * 0.0014f - 1337.0f, wz * 0.0014f + 4021.0f) * 135.0f;
    float gx = fx + NZ(wx * 0.0055f + 97.0f, wz * 0.0055f + 211.0f) * 28.0f;
    float gz = fz + NZ(wx * 0.0055f - 313.0f, wz * 0.0055f - 89.0f) * 28.0f;

    float r1 = nov_ridged(NA, fx / 195.0f, fz / 195.0f);
    float r2 = nov_ridged(NA, gx / 88.0f + 55.0f, gz / 88.0f - 23.0f);
    float r3 = nov_ridged(NA, gx / 38.0f - 7.0f, gz / 38.0f + 19.0f);
    float flutes = nov_ridged(NA, gx / 17.0f + 131.0f, gz / 17.0f - 67.0f);

    float gully = fabs(NZ(gx / 28.0f + 401.0f, gz / 28.0f - 277.0f));
    float gullyCarve = (1.0f - nov_smooth(0.0f, 0.35f, gully)) * 0.18f;

    float alpineShape = (r1 * r1 * 0.56f + r2 * r2 * 0.28f * (0.35f + r1) + r3 * r3 * 0.11f + flutes * 0.05f);
    alpineShape = fmax(0.0f, alpineShape - gullyCarve * (1.0f - r1 * 0.5f));

    float spirePeak = (float) pow((double) nov_clamp01(r1 * 0.68f + r2 * 0.32f), 1.95)
            + flutes * flutes * 0.13f * nov_smooth(0.35f, 0.85f, r1);
    float cirqueRaw = nov_clamp01(0.5f + 0.5f * NZ(fx / 150.0f - 210.0f, fz / 150.0f + 330.0f));
    float cirqueBowl = nov_smooth(0.52f, 0.88f, cirqueRaw) * nov_smooth(0.25f, 0.70f, mountains) * (1.0f - r1 * 0.55f);
    float spireShape = fmax(0.12f, spirePeak - cirqueBowl * 0.38f);

    float arete = fmin(r1, r2) * 0.55f + (r1 * r2) * 0.45f;
    float hornShape = (float) pow((double) nov_clamp01(arete * 0.78f + r3 * 0.22f), 1.35)
            + flutes * 0.06f - gullyCarve * 0.65f;
    hornShape = fmax(0.0f, hornShape);

    float rawMesa = nov_clamp01(r1 * 0.65f + r2 * 0.25f + r3 * 0.10f);
    float mesaSteps = 3.5f;
    float scaledMesa = rawMesa * mesaSteps;
    float floorMesa = (float) floor((double) scaledMesa);
    float fracMesa = scaledMesa - floorMesa;
    float steppedMesa = (floorMesa + nov_smooth(0.18f, 0.52f, fracMesa)) / mesaSteps;
    float mesaShape = nov_tlerp(rawMesa, steppedMesa, 0.72f) + flutes * 0.05f * (1.0f - fracMesa);

    float dirAngle = NZ(wx / 1100.0f + 88.0f, wz / 1100.0f - 44.0f) * 3.14159f;
    float dx = (float) cos((double) dirAngle);
    float dz = (float) sin((double) dirAngle);
    float asym = NZ((fx + dx * 28.0f) / 180.0f, (fz + dz * 28.0f) / 180.0f)
            - NZ((fx - dx * 28.0f) / 180.0f, (fz - dz * 28.0f) / 180.0f);
    float scarpDrop = nov_smooth(-0.10f, 0.35f, asym);
    float faultShape = nov_tlerp(alpineShape * 0.75f, fmax(0.0f, r1 * 0.70f + r2 * 0.22f - scarpDrop * 0.48f), 0.85f)
            + flutes * 0.07f * scarpDrop;

    float style = nov_clamp01(0.5f + 0.5f * NZ(wx / 1400.0f + 19.0f, wz / 1400.0f - 73.0f));
    float coldBias = nov_smooth(-0.05f, -0.40f, temp);
    float aridBias = nov_smooth(0.15f, 0.50f, temp) * (1.0f - nov_smooth(-0.10f, 0.25f, rain));

    float tempBlend = nov_tlerp(alpineShape, hornShape, nov_smooth(0.20f, 0.60f, style));
    tempBlend = nov_tlerp(tempBlend, faultShape, nov_smooth(0.65f, 0.92f, style));
    float coldBlend = nov_tlerp(hornShape, spireShape, 0.65f + 0.35f * style);
    float cone = (float) pow((double) nov_clamp01(r1 * 0.62f + r2 * 0.38f), 1.7);
    float rim = 0.74f;
    float volcanicShape = cone > rim ? fmax(0.30f, rim - (cone - rim) * 1.5f) : cone;
    float aridBlend = nov_tlerp(volcanicShape, nov_tlerp(mesaShape, faultShape, nov_smooth(0.45f, 0.85f, style)), 0.25f);

    float shape = nov_tlerp(tempBlend, coldBlend, coldBias);
    shape = nov_tlerp(shape, aridBlend, aridBias);

    float eroded = nov_eroded_relief(NA, fx, fz);
    float peaks = nov_peak_field(NA, fx, fz);
    float body = (float) pow((double) eroded, 1.25);
    eroded = nov_clamp01(body * (0.80f + 0.55f * peaks) + 0.22f * peaks * nov_smooth(0.30f, 0.75f, eroded));
    float crease = nov_gorge_crease(NA, fx, fz) * nov_smooth(0.12f, 0.55f, mountains);
    float northern = nov_clamp01(eroded) - crease * (0.04f + 0.12f * (1.0f - eroded));
    shape = nov_tlerp(shape, fmax(0.0f, northern), 0.90f * (1.0f - aridBias));

    float tectonicEnvelope = 1.0f;
#if NOV_TECTONIC
    {
        float tectonic = nov_mountain_shape(NA, fx, fz, mountains);
        float share = 0.85f * (1.0f - 0.7f * aridBias);
        shape = nov_tlerp(shape, tectonic * 0.85f + nov_clamp01(eroded) * 0.15f, share);
        tectonicEnvelope = 1.0f - 0.7f * (1.0f - mountains) * (1.0f - nov_crest_agreement(NA, fx, fz));
    }
#endif

    float emerald = nov_smooth(NOV_EMERALD_EDGE0, NOV_EMERALD_SHAPE_EDGE1, nov_emerald_region(NA, wxReal, wzReal))
            * nov_smooth(NOV_EMERALD_COLD_EDGE0, NOV_EMERALD_SHAPE_COLD, temp);
    if (emerald > 0.0f) {
        float emeraldShape = nov_emerald_ridges(NA, fx, fz, nov_clamp01(eroded), peaks, crease);
        shape = nov_tlerp(shape, emeraldShape, 0.95f * emerald);
        shape = nov_tlerp(shape, NOV_EMERALD_EVEN_LEVEL, NOV_EMERALD_EVEN * emerald);
    }

    float ruby = nov_ruby_region_weight(NA, wxReal, wzReal) * nov_smooth(NOV_RUBY_WARM_EDGE0, NOV_RUBY_WARM_EDGE1, temp);
    if (ruby > 0.0f) {
        float rubyShape = nov_clamp01(nov_alp_shape(NA, fx, fz, 1));
        shape = nov_tlerp(shape, rubyShape, 0.95f * ruby);
    }

    float rangeHeight = 128.0f + (NZ(wx / 680.0f - 4.0f, wz / 680.0f + 8.0f) * 0.5f + 0.5f) * 92.0f;
    rangeHeight *= 1.0f + NOV_EMERALD_LIFT * emerald + NOV_RUBY_LIFT * ruby;
#if NOV_TECTONIC
    rangeHeight *= NOV_RANGE_SCALE;
#endif
    float m = (float) pow((double) (mountains * tectonicEnvelope), 1.18);
    if (emerald > 0.0f) m = (float) pow((double) m, (double) (1.0f - NOV_EMERALD_RAMP * emerald));
#if NOV_TECTONIC
    const float foot = 0.07f;
#else
    const float foot = 0.20f;
#endif
    return m * (foot + (1.0f - foot) * shape) * rangeHeight * (1.0f - 0.78f * flat);
}

// ---- Highland Savanna region and mask (NovigenTerrain.highlandRegion, highlandRoom, highlandMask)

static inline float nov_highland_region(NP, int wx, int wz) {
    float cx = nov_warp_x(NA, wx, wz, 0.0022f, 160.0f);
    float cz = nov_warp_z(NA, wx, wz, 0.0022f, 160.0f);
    cx += NZ(wx * 0.018f + 19.0f, wz * 0.018f - 43.0f) * 28.0f;
    cz += NZ(wx * 0.018f - 71.0f, wz * 0.018f + 91.0f) * 28.0f;
    return NZ(cx / 1250.0f + 300.0f, cz / 1250.0f - 700.0f);
}

static inline float nov_highland_climate(float temp) {
    return nov_smooth(0.26f, 0.38f, temp);
}

static inline float nov_highland_inside(float region) {
    return nov_smooth(0.13f, 0.35f, region);
}

static inline float nov_highland_room(NP, int wx, int wz, float temp) {
    float climate = nov_highland_climate(temp);
    return climate <= 0.0f ? 0.0f : climate * (1.0f - nov_smooth(0.02f, 0.45f, nov_mountain_mask(NA, wx, wz)));
}

static inline float nov_highland_mask(NP, int wx, int wz, float temp) {
    if (nov_highland_climate(temp) <= 0.0f) return 0.0f;
    float inside = nov_highland_inside(nov_highland_region(NA, wx, wz));
    return inside <= 0.0f ? 0.0f : inside * nov_highland_room(NA, wx, wz, temp);
}

// ---- continent grid lookup (NovigenTerrain.continentValue on a grid the CPU computed)
//
// grid[(gz - gridZ0) * gridW + (gx - gridX0)] holds NovigenTerrain.gridContinent(gx, gz), the 16-block grid of the blurred continent field.

static inline int nov_floor_div(int a, int b) {
    int q = a / b;
    return ((a % b != 0) && ((a < 0) != (b < 0))) ? q - 1 : q;
}

static inline float nov_continent_value(__global const float* grid, int gridX0, int gridZ0, int gridW, int lx, int lz) {
    int gx = nov_floor_div(lx, 16), gz = nov_floor_div(lz, 16);
    float fx = (lx - gx * 16) / (float) 16;
    float fz = (lz - gz * 16) / (float) 16;
    int i = (gz - gridZ0) * gridW + (gx - gridX0);
    float v00 = grid[i], v10 = grid[i + 1];
    float v01 = grid[i + gridW], v11 = grid[i + gridW + 1];
    return (v00 + (v10 - v00) * fx) * (1.0f - fz) + (v01 + (v11 - v01) * fx) * fz;
}

static inline float nov_coast_fade_base(float coastDist) {
    return nov_smooth(60.0f, 800.0f, coastDist);
}

// NovigenTerrain.coastFade(n, wx, wz, coastDist): the Emerald region's ranges climb nearer the water
static inline float nov_coast_fade(NP, int wx, int wz, float coastDist) {
    float base = nov_coast_fade_base(coastDist);
#if NOV_TECTONIC
    if (base >= 1.0f) return base;
    float eg = nov_smooth(NOV_EMERALD_EDGE0, NOV_EMERALD_EDGE1, nov_emerald_region(NA, wx, wz));
    if (eg <= 0.0f) return base;
    float em = nov_smooth(NOV_EMERALD_COAST_NEAR, NOV_EMERALD_COAST_FULL, coastDist);
    return nov_tlerp(base, em * em, eg);
#else
    return base;
#endif
}

// ---- slope limiter (NovigenTerrain.limitedMountainElevation)

__constant int NOV_RING_R[3] = {6, 16, 40};
__constant float NOV_RING_S[3] = {0.45f, 0.40f, 0.35f};
__constant int NOV_RING_DX[36] = NOV_RING_DX_INIT;
__constant int NOV_RING_DZ[36] = NOV_RING_DZ_INIT;
#define NOV_SMIN_K 8.0f

static inline float nov_mountain_relief_at(NP, __global const float* grid, int gridX0, int gridZ0, int gridW, int offX, int offZ,
                                          int x, int z, float flat, float temp, float rain) {
    float m = nov_mountain_mask(NA, x, z);
    if (m <= 0.0f) return 0.0f;
#if NOV_CONTINENTAL
    m *= nov_coast_fade(NA, x, z, nov_effective_coast(NA, nov_continent_value(grid, gridX0, gridZ0, gridW, x + offX, z + offZ), x, z));
#endif
    return m > 0.0f ? nov_mountain_elevation(NA, x, z, m, flat, temp, rain) : 0.0f;
}

static inline float nov_limited_mountain_elevation(NP, __global const float* grid, int gridX0, int gridZ0, int gridW, int offX, int offZ,
                                                  int wx, int wz, float mountains, float flat, float temp, float rain) {
    float e = nov_mountain_elevation(NA, wx, wz, mountains, flat, temp, rain);
    // the Emerald Mountains keep their knife-edge crests (see NovigenTerrain.limitedMountainElevation)
    float sharp = 1.0f + NOV_EMERALD_CREST_ALLOWANCE * nov_emerald_weight(NA, wx, wz, temp)
            + NOV_RUBY_CREST_ALLOWANCE * nov_ruby_weight(NA, wx, wz, temp);
    float ceil_ = FLT_MAX;
    for (int k = 0; k < 3; k++) {
        int r = NOV_RING_R[k];
        float allow = NOV_RING_S[k] * r * sharp;
        if (e + NOV_SMIN_K <= allow) continue;
        float sum = 0.0f;
        for (int j = 0; j < 12; j++) {
            sum += nov_mountain_relief_at(NA, grid, gridX0, gridZ0, gridW, offX, offZ, wx + NOV_RING_DX[k * 12 + j], wz + NOV_RING_DZ[k * 12 + j], flat, temp, rain);
        }
        float c = sum / 12 + allow;
        ceil_ = ceil_ == FLT_MAX ? c : nov_smin(ceil_, c, NOV_SMIN_K);
    }
    return ceil_ == FLT_MAX ? e : fmax(0.0f, nov_smin(e, ceil_, NOV_SMIN_K));
}

// Test kernel: per column 8 floats. wxs/wzs/flats/temps/rains per column, and the shared continent grid.
#define MPARTS 9
__kernel void mountain_parts(__global const int* perm, __global const int* perm2d, __global const double* grad2d,
                             __global const int* wxs, __global const int* wzs, __global const float* flats, __global const float* temps,
                             __global const float* rains, __global const float* grid,
                             const int gridX0, const int gridZ0, const int gridW, const int offX, const int offZ,
                             __global float* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    int wx = wxs[gid], wz = wzs[gid];
    float flat = flats[gid], temp = temps[gid], rain = rains[gid];
    __global float* o = out + gid * MPARTS;
    float mask = nov_mountain_mask(NA, wx, wz);
    o[0] = mask;
    o[1] = nov_hill_relief(NA, wx, wz);
    o[2] = nov_highland_mask(NA, wx, wz, temp);
    float coastEff = nov_effective_coast(NA, nov_continent_value(grid, gridX0, gridZ0, gridW, wx + offX, wz + offZ), wx, wz);
    o[3] = coastEff;
    float mountains = mask * nov_coast_fade(NA, wx, wz, coastEff);
    o[4] = mountains;
    o[5] = nov_mountain_elevation(NA, wx, wz, mountains, flat, temp, rain);
    o[6] = mountains > 0.0f
            ? nov_limited_mountain_elevation(NA, grid, gridX0, gridZ0, gridW, offX, offZ, wx, wz, mountains, flat, temp, rain) : 0.0f;
    o[7] = nov_emerald_weight(NA, wx, wz, temp);
    o[8] = nov_ruby_weight(NA, wx, wz, temp);
}
