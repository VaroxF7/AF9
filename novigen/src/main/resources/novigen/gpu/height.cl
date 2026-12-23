// Novigen GPU height kernel: NovigenTerrain.computeHeight(noise, continents, wx, wz, seaLevel, flat, lowland, flooded, temp, rain) for a tile of
// columns, ported line for line. Concatenated after simplex2.cl, terrain_parts.cl and mountains.cl (and the generated defines header).
//
// What the CPU still supplies per column (cheap, and it keeps the biome source and the continent point field out of the kernel): flat, lowland, flooded,
// temp and rain (the biome layer's inputs, temp and rain already cast to float as every use in Java does), and `raw`, the unblurred continent value
// continents.getValue(wx + offX, wz + offZ). The blurred continent field comes from `grid` (see nov_continent_value).
//
// NOV_CONTINENTAL: 1 when the world has continents (the CPU's `continents != null`). NOV_ARCHIPELAGO / NOV_SPARSE_*: see terrain_parts.cl.

static inline int nov_compute_height(NP, __global const float* grid, int gridX0, int gridZ0, int gridW, int offX, int offZ,
                                    int wx, int wz, int seaLevel, float flat, float lowland, float flooded, float terraced, float dunes, float temp, float rain, float raw) {
    float fx = nov_warp_x(NA, wx, wz, 0.0011f, 120.0f);
    float fz = nov_warp_z(NA, wx, wz, 0.0011f, 120.0f);

    float roughness = nov_smooth(-0.35f, 0.45f, NZ(wx / 900.0f + 17.0f, wz / 900.0f - 91.0f)) * (1.0f - flat);

    float hills = NZ(fx / 250.0f, fz / 250.0f) * 12.0f
            + NZ(fx / 88.0f, fz / 88.0f) * 5.5f
            + NZ(fx / 30.0f, fz / 30.0f) * 2.2f
            + NZ(fx / 14.0f, fz / 14.0f) * 0.25f;
    float baseline = (NZ(wx / 1500.0f, wz / 1500.0f) + 1.0f) * 0.5f * 14.0f;
    float landHeight = seaLevel + 4.0f + baseline * nov_tlerp(1.0f, 0.35f, flat)
            + hills * nov_tlerp(0.45f, 1.45f, roughness) * nov_tlerp(1.0f, 0.4f, flat);

    float flatness = 1.0f - nov_smooth(0.2f, 0.9f, roughness);
    float terr = (landHeight - seaLevel) / 2.0f;
    float tFrac = terr - (float) floor((double) terr);
    float stepped = ((float) floor((double) terr) + nov_smooth(0.25f, 0.75f, tFrac)) * 2.0f + seaLevel;
#if NOV_TECTONIC
    const float terraceStrength = 0.0f;
#else
    const float terraceStrength = 0.45f;
#endif
    landHeight = nov_tlerp(landHeight, stepped, terraceStrength * flatness * (1.0f - lowland) * (1.0f - nov_smooth(0.1f, 0.4f, nov_mountain_mask(NA, wx, wz))));

    float pondNoise = NZ(wx / 52.0f + 411.0f, wz / 52.0f - 173.0f)
            + NZ(wx / 19.0f - 53.0f, wz / 19.0f + 29.0f) * 0.12f;
    float pond = nov_smooth(0.50f, 0.68f, pondNoise) * (1.0f - nov_smooth(seaLevel + 3.0f, seaLevel + 6.0f, landHeight));
    if (pond > 0.0f) {
        float basin = seaLevel - 2.0f - pond * 1.5f;
        landHeight = nov_tlerp(landHeight, fmin(landHeight, basin), pond);
    }

    if (lowland > 0.0f) {
        float table = seaLevel + 1.5f + NZ(wx / 90.0f - 3.0f, wz / 90.0f + 12.0f) * 0.45f;
        landHeight = nov_tlerp(landHeight, fmin(landHeight, table), lowland * 0.9f);
    }

    float floodedFloor = 0.0f;
    if (flooded > 0.0f) {
        float bankMask = nov_smooth(0.46f, 0.62f, NZ(wx / 30.0f + 311.0f, wz / 30.0f - 129.0f) * 0.5f + 0.5f
                + NZ(wx / 11.0f - 7.0f, wz / 11.0f + 23.0f) * 0.07f);
        float bed = seaLevel - 2.2f + NZ(wx / 70.0f + 5.0f, wz / 70.0f - 31.0f) * 0.9f + NZ(wx / 9.0f, wz / 9.0f) * 0.3f;
        float bankTop = seaLevel + 0.5f + (NZ(wx / 16.0f - 3.0f, wz / 16.0f + 9.0f) * 0.5f + 0.5f) * 1.1f;
        floodedFloor = nov_tlerp(bed, bankTop, bankMask);
        landHeight = nov_tlerp(landHeight, floodedFloor, flooded);
    }

    if (terraced > 0.0f) {
        float rel = landHeight - seaLevel;
        float stepH = 3.0f + 1.5f * (NZ(wx / 310.0f + 211.0f, wz / 310.0f - 77.0f) * 0.5f + 0.5f);
        float warp = NZ(wx / 70.0f + 9.0f, wz / 70.0f - 31.0f) * 1.6f + NZ(wx / 23.0f - 4.0f, wz / 23.0f + 17.0f) * 0.5f;
        float q = (rel + warp) / stepH;
        float fl = (float) floor((double) q);
        float shelf = (fl + nov_smooth(0.70f, 0.94f, q - fl)) * stepH - warp;
        float k = terraced * nov_smooth(2.0f, 7.0f, rel);
        landHeight = nov_tlerp(landHeight, seaLevel + shelf, 0.9f * k);
    }

    if (dunes > 0.0f) {
        float rel = landHeight - seaLevel;
        float k = dunes * nov_smooth(2.0f, 6.0f, rel);
        float x = wx + NZ(wx / 210.0f + 3.0f, wz / 210.0f - 8.0f) * 70.0f;
        float z = wz + NZ(wx / 210.0f - 41.0f, wz / 210.0f + 17.0f) * 70.0f;
        float big = NZ(x / 300.0f + 7.0f, z / 140.0f - 13.0f);
        float mid = NZ(x / 120.0f - 29.0f, z / 60.0f + 5.0f);
        float body = nov_smooth(-0.45f, 0.5f, big * 0.8f + mid * 0.2f);
        float crest = 1.0f - fabs(NZ(x / 95.0f + 11.0f, z / 48.0f - 3.0f));
        float h = seaLevel + 5.0f + body * 14.0f + crest * crest * 3.0f * body;
        landHeight = nov_tlerp(landHeight, h, 0.95f * k);
    }

    float coastEff = FLT_MAX;
#if NOV_CONTINENTAL
    coastEff = nov_effective_coast(NA, nov_continent_value(grid, gridX0, gridZ0, gridW, wx + offX, wz + offZ), wx, wz);
#endif
    float mountains = nov_mountain_mask(NA, wx, wz) * nov_coast_fade(NA, wx, wz, coastEff);
#if NOV_TECTONIC
    {
        float hill = nov_hill_relief(NA, wx, wz);
        if (hill > 0.0f) {
            float damp = (1.0f - flat) * (1.0f - lowland) * nov_smooth(40.0f, 420.0f, coastEff) * (1.0f - 0.85f * nov_smooth(0.10f, 0.45f, mountains));
            landHeight += hill * damp;
        }
    }
#endif
    if (mountains > 0.0f) {
        landHeight += nov_limited_mountain_elevation(NA, grid, gridX0, gridZ0, gridW, offX, offZ, wx, wz, mountains, flat, temp, rain);
    }

    if (mountains > 0.05f) {
        float rel = landHeight - seaLevel;
        float stepH = 5.0f + 3.0f * (NZ(wx / 260.0f + 61.0f, wz / 260.0f - 17.0f) * 0.5f + 0.5f);
        float q = rel / stepH;
        float fl = (float) floor((double) q);
        float shelf = (fl + nov_smooth(0.55f, 0.95f, q - fl)) * stepH;
        float mid = nov_smooth(14.0f, 30.0f, rel) * (1.0f - nov_smooth(50.0f, 85.0f, rel));
#if NOV_TECTONIC
        const float shelfStrength = 0.0f;
#else
        const float shelfStrength = 0.28f;
#endif
        landHeight = nov_tlerp(landHeight, seaLevel + shelf, shelfStrength * mid * nov_smooth(0.05f, 0.45f, mountains));
    }

    float canyon = nov_canyon_mask(NA, wx, wz, temp);
    if (canyon > 0.0f) {
        landHeight = nov_tlerp(landHeight, nov_canyon_height(NA, wx, wz, seaLevel), canyon);
    }

    float riverD = nov_river_block_distance(NA, wx, wz);
    float channelWidth = nov_river_half_width(NA, wx, wz);
    float valley = 1.0f - nov_smooth(channelWidth * 1.15f, channelWidth * 1.15f + 64.0f, riverD);
    float rr = fmin(1.0f, riverD / fmax(1.0f, channelWidth));
    float riverBed = seaLevel - 0.4f - (nov_river_max_depth(NA, wx, wz) - 0.4f) * (1.0f - (float) pow((double) rr, 1.7));
    float bank = riverD < channelWidth + 300.0f ? 1.0f : 0.0f;

    float mountainTunnel = nov_smooth(0.16f, 0.38f, mountains);
    float surfaceAllowed = 1.0f - mountainTunnel;

    float valleyFloor = nov_glacial_valley_floor(NA, wx, wz, landHeight, riverD, channelWidth, seaLevel);
    landHeight = nov_tlerp(landHeight, valleyFloor, surfaceAllowed);

#if NOV_CONTINENTAL
    {
        float coastDist = coastEff;
        float rocky = nov_rocky_ridge_strength(NA, wx, wz, temp);
        if (coastDist < 0.0f) {
            float d = -coastDist;
            float shallow = seaLevel - 0.6f - fmin(3.0f, d * 0.12f);
            float deep = seaLevel - 4.0f - fmin(56.0f, d * 0.2f);
            float ragged = NZ(wx / 260.0f + 303.0f, wz / 260.0f - 211.0f) * 40.0f
                    + NZ(wx / 95.0f - 71.0f, wz / 95.0f + 19.0f) * 8.0f;
            float dn = fmax(0.0f, d + ragged);
            float calm = 1.0f - 0.7f * nov_smooth(150.0f, 400.0f, d);
            float undulation = (NZ(wx / 37.0f + 17.0f, wz / 37.0f - 9.0f) * 0.9f + NZ(wx / 400.0f - 57.0f, wz / 400.0f + 83.0f) * 2.2f)
                    * nov_smooth(12.0f, 80.0f, d) * calm;
            float floor_ = nov_tlerp(shallow, deep, nov_smoother(20.0f, 480.0f, dn)) + undulation
                    + NZ(wx / 150.0f, wz / 150.0f) * 1.5f
                    + NZ(wx / 9.0f + 5.0f, wz / 9.0f - 2.0f) * 0.6f * (1.0f - nov_smooth(60.0f, 160.0f, d));
            float cliff = nov_cliff_strength(NA, wx, wz) * (1.0f - rocky);
            float barZone = nov_smooth(18.0f, 34.0f, d) * (1.0f - nov_smooth(40.0f, 64.0f, d));
            float barGap = nov_smooth(-0.2f, 0.3f, NZ(wx / 70.0f + 41.0f, wz / 70.0f - 13.0f));
            floor_ += 1.4f * barZone * barGap * (1.0f - cliff);
            if (cliff > 0.0f) {
                float dd = d * 2.6f;
                float dnS = fmax(0.0f, dd + ragged);
                float shallowS = seaLevel - 0.6f - fmin(3.0f, dd * 0.12f);
                float deepS = seaLevel - 4.0f - fmin(56.0f, dd * 0.2f);
                float steep = floor_ + (nov_tlerp(shallowS, deepS, nov_smoother(20.0f, 480.0f, dnS)) - nov_tlerp(shallow, deep, nov_smoother(20.0f, 480.0f, dn)));
                float plat = seaLevel - 1.3f - 0.06f * d + NZ(wx / 6.0f + 23.0f, wz / 6.0f - 3.0f) * 0.4f;
                float platW = 1.0f - nov_smooth(8.0f, 22.0f, d);
                floor_ = floor_ + (nov_tlerp(steep, fmax(steep, plat), platW) - floor_) * cliff;
                float stack = nov_cliff_stack(NA, wx, wz, d, cliff);
                if (stack > 0.0f) floor_ = fmax(floor_, seaLevel - 1.5f + stack);
            }
            if (rocky > 0.0f && d < NOV_SKERRY_REACH) {
                floor_ = nov_tlerp(floor_, nov_rocky_shore(NA, wx, wz, coastDist, seaLevel), rocky * (1.0f - nov_smooth(60.0f, NOV_SKERRY_REACH, d)));
            }
            return nov_round(floor_);
        }
        float beachWidth = nov_beach_width(NA, wx, wz);
        if (coastDist < beachWidth) {
            float t = coastDist / beachWidth;
            t = t * t * (3.0f - 2.0f * t);
            float shoreHeight;
            if (nov_stony_shore(NA, wx, wz)) {
                float shelf = 2.4f + 2.2f * (NZ(wx / 60.0f + 5.0f, wz / 60.0f - 77.0f) * 0.5f + 0.5f);
                shoreHeight = seaLevel + shelf + NZ(wx / 9.0f, wz / 9.0f) * 0.5f;
                t = nov_smooth(0.35f, 1.0f, coastDist / beachWidth);
            } else {
                shoreHeight = seaLevel + nov_beach_profile(NA, wx, wz, coastDist);
                t = nov_smooth(0.35f, 1.0f, coastDist / beachWidth);
            }
            float inland = nov_tlerp(fmax(landHeight, shoreHeight), landHeight, flooded);
            landHeight = shoreHeight * (1.0f - t) + inland * t;
        }
        float cliffS = nov_cliff_strength(NA, wx, wz) * (1.0f - rocky);
        if (cliffS > 0.0f && coastDist < nov_cliff_width(NA, wx, wz) * 3.5f) {
            landHeight = nov_cliff_land(NA, wx, wz, coastDist, landHeight, seaLevel, cliffS);
        }
        if (rocky > 0.0f) {
            float width = nov_rocky_ridge_width(NA, wx, wz);
            if (coastDist < width) {
                float shore = nov_rocky_shore(NA, wx, wz, coastDist, seaLevel);
                float t = nov_smooth(0.45f, 1.0f, coastDist / width);
                landHeight = nov_tlerp(landHeight, nov_tlerp(shore, landHeight, t), rocky);
            }
        }

        float islandHills = coastDist > 0.0f ? nov_island_hill_weight(raw + nov_coast_ragged(NA, wx, wz)) : 0.0f;
        if (islandHills > 0.0f) {
            float ramp = nov_smooth(4.0f, 50.0f, coastDist);
            float rolling = (NZ(fx / 75.0f + 21.0f, fz / 75.0f - 9.0f) * 0.5f + 0.5f) * 9.0f
                    + NZ(wx / 28.0f - 5.0f, wz / 28.0f + 13.0f) * 2.5f;
            float big = nov_smooth(110.0f, 320.0f, coastDist);
            float tall = (NZ(fx / 120.0f - 77.0f, fz / 120.0f + 31.0f) * 0.5f + 0.5f) * 16.0f;
            landHeight += islandHills * (ramp * fmax(0.0f, rolling) + ramp * big * tall);
        }

        float riverH = nov_apply_river(landHeight, valley, bank, riverBed, seaLevel, riverD, channelWidth);
        landHeight = nov_tlerp(landHeight, riverH, surfaceAllowed);
    }
#else
    {
        float riverH = nov_apply_river(landHeight, valley, bank, riverBed, seaLevel, riverD, channelWidth);
        landHeight = nov_tlerp(landHeight, riverH, surfaceAllowed);
    }
#endif

#if NOV_TECTONIC
    {
        float w = nov_smooth(seaLevel + 2.0f, seaLevel + 6.0f, landHeight);
        if (w > 0.0f) {
            float fine = 0.12f * (1.0f - 0.8f * nov_smooth(0.10f, 0.50f, mountains));
            float jit = NZ(wx / 16.0f + 5.0f, wz / 16.0f - 41.0f) * 0.30f
                    + (NZ(wx / 7.0f + 211.0f, wz / 7.0f - 83.0f) * 0.60f
                    + NZ(wx / 3.1f - 17.0f, wz / 3.1f + 59.0f) * 0.35f) * fine;
            landHeight += w * jit * (1.0f - 0.6f * nov_smooth(0.10f, 0.50f, mountains)) * (1.0f - 0.85f * terraced);
        }
    }
#endif
    return nov_round(landHeight);
}

// One work item per column of a width x (count / width) tile whose first column is (tileX0, tileZ0).
__kernel void height_tile(__global const int* perm, __global const int* perm2d, __global const double* grad2d,
                          __global const float* flats, __global const float* lowlands, __global const float* floods,
                          __global const float* temps, __global const float* rains, __global const float* raws,
                          __global const float* grid, const int gridX0, const int gridZ0, const int gridW, const int offX, const int offZ,
                          const int tileX0, const int tileZ0, const int width, const int seaLevel,
                          __global int* out, const int count, __global const float* terraceds, __global const float* dunes) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    int wx = tileX0 + (gid % width);
    int wz = tileZ0 + (gid / width);
    out[gid] = nov_compute_height(NA, grid, gridX0, gridZ0, gridW, offX, offZ, wx, wz, seaLevel,
                                  flats[gid], lowlands[gid], floods[gid], terraceds[gid], dunes[gid], temps[gid], rains[gid], raws[gid]);
}
