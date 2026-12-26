// Novigen GPU biome pick, part 2: NovigenBiomeSource.computeBiome (rare patches, ice spikes and muskeg masks included) and computeBiomeUnshrunk (coast, rivers,
// canyons, mountains, climate pools), ported line for line. The kernel returns an index into the host's biome palette, never a biome.
// Concatenated after the generated defines, simplex2.cl, terrain_parts.cl, ocean.cl, mountains.cl, noise2.cl, climate.cl, the generated slot defines and biome_pick.cl.
//
// MIRROR RULE: any change to computeBiome / computeBiomeUnshrunk / pickByClimate / rarePatch in NovigenBiomeSource.java must be made here too; the
// parity test GpuBiomeTreeParityTest fails when the two disagree.
#pragma OPENCL FP_CONTRACT OFF

#define NOV_FLAVOUR_TEMP 0.16
#define NOV_FLAVOUR_RAIN 0.50
#define NOV_ARID_POOL_DETAIL 0.55
#define NOV_PICK_TEMP_WINDOW 0.22f
#define NOV_PICK_RAIN_WINDOW 0.60f
#define NOV_RARE_PATCH_MIN 0.50f
#define NOV_MUSKEG_MASK_MIN 0.45f
#define NOV_EMERALD_BIOME_RIDGE 0.18f
#define NOV_EMERALD_BIOME_MAX_TEMP 0.16f
#define NOV_EMERALD_BIOME_MIN 0.22f
#define NOV_RUBY_BIOME_RIDGE 0.18f
#define NOV_RUBY_BIOME_MAX_TEMP 0.26f
#define NOV_RUBY_BIOME_MIN 0.12f

// pools (index into poolStart)
#define NOV_POOL_ARID 0
#define NOV_POOL_SAVANNA 1
#define NOV_POOL_HOT_WET 2
#define NOV_POOL_SWAMP 3
#define NOV_POOL_TEMPERATE 4
#define NOV_POOL_COLD 5
#define NOV_POOL_SNOW 6
#define NOV_POOL_MOUNTAIN 7
#define NOV_POOL_RARE 8

// Everything the pick reads besides the noise: the continent grid (landmass coordinates), the slot -> palette map, the pools and the rare-patch flags.
// entFlags: bit 0 = has a climate (BIOME_CLIMATE), bit 1 = hill only.
#define BP __global const int* pp, __global const float* pg2, NP, __global const float* grid, int gridX0, int gridZ0, int gridW, \
           __global const int* slots, __global const int* poolStart, __global const int* entIdx, __global const float* entT, __global const float* entR, \
           __global const int* entFlags, __global const int* rareOk
#define BA pp, pg2, NA, grid, gridX0, gridZ0, gridW, slots, poolStart, entIdx, entT, entR, entFlags, rareOk

static inline bool nov_fits(const int flags, const float ct, const float cr, const double temp, const double rain, const bool hilly) {
    if (!hilly && (flags & 2)) return false;
    if (!(flags & 1)) return true;
    return fabs((double) ct - temp) <= (double) NOV_PICK_TEMP_WINDOW && fabs((double) cr - rain) <= (double) NOV_PICK_RAIN_WINDOW;
}

static inline bool nov_any_fits(__global const int* poolStart, __global const float* entT, __global const float* entR, __global const int* entFlags,
                                const int pool, const double temp, const double rain) {
    for (int e = poolStart[pool]; e < poolStart[pool + 1]; e++) {
        if (nov_fits(entFlags[e], entT[e], entR[e], temp, rain, true)) return true;
    }
    return false;
}

static inline bool nov_pool_empty(__global const int* poolStart, const int pool) {
    return poolStart[pool + 1] == poolStart[pool];
}

// NovigenBiomeSource.pickByClimate: returns the palette index
static inline int nov_pick_by_climate(__global const int* poolStart, __global const int* entIdx, __global const float* entT, __global const float* entR,
                                      __global const int* entFlags, const int pool, const double temp, const double rain, const double t, const bool hilly) {
    const int s = poolStart[pool], e = poolStart[pool + 1];
    int fit = 0;
    for (int k = s; k < e; k++) {
        if (nov_fits(entFlags[k], entT[k], entR[k], temp, rain, hilly)) fit++;
    }
    if (fit == 0) {
        int best = -1;
        double bestD = DBL_MAX;
        for (int k = s; k < e; k++) {
            if (!hilly && (entFlags[k] & 2)) continue;
            double d = (entFlags[k] & 1) ? fabs((double) entT[k] - temp) + 0.3 * fabs((double) entR[k] - rain) : 0.0;
            if (d < bestD) {
                bestD = d;
                best = k;
            }
        }
        if (best >= 0) return entIdx[best];
        return e > s ? entIdx[s] : -1;
    }
    // stable ring choice (see NovigenBiomeSource.pickByClimate)
    int bestK = -1;
    double bestKey = DBL_MAX;
    for (int k = s; k < e; k++) {
        if (!nov_fits(entFlags[k], entT[k], entR[k], temp, rain, hilly)) continue;
        const double v = (double) (k - s) * 0.6180339887498949 - t;
        const double key = v - floor(v);
        if (key < bestKey) {
            bestKey = key;
            bestK = k;
        }
    }
    return bestK >= 0 ? entIdx[bestK] : (e > s ? entIdx[s] : -1);
}

static inline bool nov_arid_climate(const double temp, const double rain) {
    if (temp >= 0.38) return rain < -0.05;
    return temp >= 0.26 && rain < -0.05 - (0.38 - temp) * 1.5;
}

static inline int nov_arid_biome(BP, const int pool, const double temp, const double rain, const double detail, const double subDetail, const bool rolling, const float canyon) {
    if (!nov_pool_empty(poolStart, NOV_POOL_ARID) && subDetail > NOV_ARID_POOL_DETAIL) {
        return nov_pick_by_climate(poolStart, entIdx, entT, entR, entFlags, NOV_POOL_ARID, temp, rain, detail, rolling);
    }
    if (detail > 0.68 && canyon > 0.12f) {
        return detail > 0.84 ? slots[NOV_SLOT_ERODED_BADLANDS] : slots[NOV_SLOT_BADLANDS];
    }
    return slots[NOV_SLOT_DESERT];
}

// NovigenBiomeSource.sandSweptRegion
static inline bool nov_sand_swept_region(NP, const int blockX, const int blockZ, const double temp, const double rain) {
    if (temp < 0.15 || rain > 0.12) return false;
    float n = NZ(blockX / 1900.0f + 613.0f, blockZ / 1900.0f - 347.0f)
            + NZ(blockX / 420.0f - 83.0f, blockZ / 420.0f + 129.0f) * 0.16f
            + NZ(blockX / 41.0f + 27.0f, blockZ / 41.0f - 14.0f) * 0.035f
            + NZ(blockX / 13.0f - 5.0f, blockZ / 13.0f + 88.0f) * 0.015f;
    return n > (rain < -0.15 ? 0.7f : temp > 0.26 ? -0.25f : -0.8f);
}

// NovigenBiomeSource.rockyWater
static inline bool nov_rocky_water(NP, const int blockX, const int blockZ, const float coastDist) {
    float band = 44.0f + NZ(blockX / 31.0f + 407.0f, blockZ / 31.0f - 91.0f) * 14.0f + NZ(blockX / 9.0f - 33.0f, blockZ / 9.0f + 17.0f) * 4.0f;
    if (-coastDist < band) return true;
    return nov_rocky_shore(NA, blockX, blockZ, coastDist, 0) > -1.0f;
}

// NovigenBiomeSource.hotSpringPatch
#define NOV_SPRINGS_PATCH_MIN (-0.12f)
#define NOV_SPRINGS_ALPINE_MASK 0.15f
#define NOV_SPRINGS_ALPINE_REACH 320
#define NOV_SPRINGS_MAX_TEMP (-0.1)
static inline bool nov_hot_spring_patch(__global const int* pp, __global const float* pg2, NP, const int blockX, const int blockZ) {
    float n = nov_noise2(pp, pg2, (float) (blockX / 640.0 - 733.0), (float) (blockZ / 640.0 + 519.0)) * 0.85f
            + nov_noise2(pp, pg2, (float) (blockX / 90.0 + 57.0), (float) (blockZ / 90.0 - 211.0)) * 0.15f;
    if (n < NOV_SPRINGS_PATCH_MIN) return false;
    const int r = NOV_SPRINGS_ALPINE_REACH;
    return nov_mountain_mask(NA, blockX + r, blockZ) > NOV_SPRINGS_ALPINE_MASK || nov_mountain_mask(NA, blockX - r, blockZ) > NOV_SPRINGS_ALPINE_MASK
            || nov_mountain_mask(NA, blockX, blockZ + r) > NOV_SPRINGS_ALPINE_MASK || nov_mountain_mask(NA, blockX, blockZ - r) > NOV_SPRINGS_ALPINE_MASK;
}

// NovigenBiomeSource.computeBiomeUnshrunk
static inline int nov_biome_unshrunk(BP, const int blockX, const int blockZ, const double temp, const double rain, const double detail, const double subDetail,
                                     const double ft, const double fr, const double tPick, const int continental, const int offX, const int offZ, const float riverChannel) {
    const __global int* ps = poolStart;
    float coastForMountains = FLT_MAX;
    if (continental) {
        const int lx = blockX + offX;
        const int lz = blockZ + offZ;
        float coastDist = nov_effective_coast(NA, nov_continent_value(grid, gridX0, gridZ0, gridW, lx, lz), blockX, blockZ);
        coastForMountains = coastDist;
        float rocky = slots[NOV_SLOT_ROCKY_RIDGES] >= 0 ? nov_rocky_ridge_strength(NA, blockX, blockZ, (float) temp) : 0.0f;
        if (coastDist < 0.0f) {
            if (rocky > 0.5f && coastDist > -NOV_SKERRY_REACH && nov_rocky_water(NA, blockX, blockZ, coastDist)) {
                if (riverChannel > 0.5f) return temp < -0.38 ? slots[NOV_SLOT_FROZEN_RIVER] : slots[NOV_SLOT_RIVER];
                return slots[NOV_SLOT_ROCKY_RIDGES];
            }
            if (coastDist > -70.0f && coastDist < -8.0f) {
                float cliffSea = nov_cliff_strength(NA, blockX, blockZ) * (1.0f - rocky);
                if (cliffSea > 0.3f && nov_cliff_stack(NA, blockX, blockZ, -coastDist, cliffSea) > 1.6f) return slots[NOV_SLOT_STONY_SHORE];
            }
            float feather = NZ(blockX / 13.0f + 17.0f, blockZ / 13.0f - 53.0f) * 26.0f
                    + NZ(blockX / 5.0f - 9.0f, blockZ / 5.0f + 31.0f) * 10.0f
                    + NZ(blockX / 37.0f + 3.0f, blockZ / 37.0f - 11.0f) * 14.0f;
            float shallow = 300.0f + NZ(blockX / 420.0f + 131.0f, blockZ / 420.0f - 77.0f) * 90.0f + NZ(blockX / 130.0f - 9.0f, blockZ / 130.0f + 45.0f) * 30.0f;
            const float sea = (float) temp + feather * 0.0002f;
            const bool far_ = coastDist + feather < -shallow;
            if (sea > NOV_WARM_FROM) return slots[NOV_SLOT_WARM_OCEAN];
            if (sea > NOV_LUKEWARM_FROM) return far_ ? slots[NOV_SLOT_DEEP_LUKEWARM_OCEAN] : slots[NOV_SLOT_LUKEWARM_OCEAN];
            if (sea >= NOV_OCEAN_FROM) return far_ ? slots[NOV_SLOT_DEEP_OCEAN] : slots[NOV_SLOT_OCEAN];
            if (sea >= NOV_COLD_FROM) return far_ ? slots[NOV_SLOT_DEEP_COLD_OCEAN] : slots[NOV_SLOT_COLD_OCEAN];
            const int icy = sea >= NOV_BREAKAWAY_FROM ? slots[NOV_SLOT_BREAKAWAY_OCEAN] : slots[NOV_SLOT_ARCTIC_SERENE];
            if (icy >= 0) return icy;
            return far_ ? slots[NOV_SLOT_DEEP_FROZEN_OCEAN] : slots[NOV_SLOT_FROZEN_OCEAN];
        }

        // rivers down to the sea (NovigenTerrain.riverChannel, from the CPU: the river network is traced there)
        if (riverChannel > 0.5f) return temp < -0.38 ? slots[NOV_SLOT_FROZEN_RIVER] : slots[NOV_SLOT_RIVER];

        float mangroveStretch = nov_noise2(pp, pg2, (float) (blockX / 800.0 + 211.0), (float) (blockZ / 800.0 - 97.0));
        float mangroveBelt = 110.0f + 170.0f * (float) nov_clamp01d((nov_noise2(pp, pg2, (float) (blockX / 260.0 - 41.0), (float) (blockZ / 260.0 + 7.0)) + 1.0) * 0.5);
        float cliffLand = nov_cliff_strength(NA, blockX, blockZ) * (1.0f - rocky);
        if (temp >= 0.24 && rain > 0.0 && coastDist < mangroveBelt && !nov_stony_shore(NA, blockX, blockZ) && mangroveStretch > -0.15f && cliffLand < 0.3f) {
            if (coastDist < 20.0f) return slots[NOV_SLOT_BEACH];
            return slots[NOV_SLOT_MANGROVE_SWAMP];
        }

        if (rocky > 0.5f && coastDist < nov_rocky_ridge_width(NA, blockX, blockZ)) {
            return slots[NOV_SLOT_ROCKY_RIDGES];
        }

        if (cliffLand > 0.5f && coastDist < nov_cliff_width(NA, blockX, blockZ) * 0.6f) {
            return slots[NOV_SLOT_STONY_SHORE];
        }

        float beachBand = fmax(28.0f, fmin(150.0f, nov_beach_width(NA, blockX, blockZ) * 0.8f));
        if (nov_arid_climate(temp, rain)) {
            beachBand = fmin(beachBand, 17.0f + NZ(blockX / 23.0f - 61.0f, blockZ / 23.0f + 47.0f) * 5.0f);
        }
        // Basalt Coast: columns of basalt on the stony basalt stretches of coast, in place of the plain stony shore (NovigenBiomeSource)
        if (slots[NOV_SLOT_BASALT_COAST] >= 0 && temp >= -0.35 && nov_stony_shore(NA, blockX, blockZ)
                && nov_basalt_shore(NA, blockX, blockZ) && coastDist < nov_basalt_band(NA, blockX, blockZ)) {
            return slots[NOV_SLOT_BASALT_COAST];
        }
        if (coastDist < beachBand && cliffLand <= 0.5f) {
            if (temp < -0.35) return slots[NOV_SLOT_SNOWY_BEACH];
            if (nov_stony_shore(NA, blockX, blockZ)) {
                return slots[NOV_SLOT_BOP_GRAVEL_BEACH] >= 0 && subDetail > 0.40 ? slots[NOV_SLOT_BOP_GRAVEL_BEACH] : slots[NOV_SLOT_STONY_SHORE];
            }
            if (detail > 0.85) {
                return slots[NOV_SLOT_BOP_GRAVEL_BEACH] >= 0 && subDetail > 0.40 ? slots[NOV_SLOT_BOP_GRAVEL_BEACH] : slots[NOV_SLOT_STONY_SHORE];
            }
            if (slots[NOV_SLOT_BOP_DUNE_BEACH] >= 0 && subDetail > 0.55) {
                return slots[NOV_SLOT_BOP_DUNE_BEACH];
            }
            return slots[NOV_SLOT_BEACH];
        }
    }

    float canyon = continental ? nov_canyon_mask(NA, blockX, blockZ, (float) temp) : 0.0f;
    if (canyon > 0.3f) {
        if (detail > 0.82) return slots[NOV_SLOT_ERODED_BADLANDS];
        return rain > 0.05 ? slots[NOV_SLOT_WOODED_BADLANDS] : slots[NOV_SLOT_BADLANDS];
    }

    float ridge = nov_mountain_mask(NA, blockX, blockZ) * nov_coast_fade(NA, blockX, blockZ, coastForMountains);
    bool hilly = ridge > 0.10f;
    bool rolling = hilly || NZ(blockX / 900.0f + 17.0f, blockZ / 900.0f - 91.0f) > 0.15f;
    if (ridge > NOV_EMERALD_BIOME_RIDGE && slots[NOV_SLOT_EMERALD_MOUNTAINS] >= 0
            && (temp < (double) NOV_EMERALD_BIOME_MAX_TEMP && nov_emerald_region(NA, blockX, blockZ) > NOV_EMERALD_BIOME_MIN)) {
        return slots[NOV_SLOT_EMERALD_MOUNTAINS];
    }
    // Ruby Ranges: the pre-emerald class (NovigenMountains.isRubyRanges), also covering the upper foothills
    if (ridge > NOV_RUBY_BIOME_RIDGE && slots[NOV_SLOT_RUBY_RANGES] >= 0
            && (temp < (double) NOV_RUBY_BIOME_MAX_TEMP && nov_ruby_region_weight(NA, blockX, blockZ) > 0.5f && nov_ruby_region(NA, blockX, blockZ) > NOV_RUBY_BIOME_MIN)) {
        return slots[NOV_SLOT_RUBY_RANGES];
    }
    if (ridge > 0.30f) {
        // NovigenMountains.dominantArchetype, reduced to "is it PYRAMIDAL_ARETES or ESCARPMENT_MESA"
        float style = NZ(blockX / 1400.0f + 19.0f, blockZ / 1400.0f - 73.0f);
        bool aretesOrMesa;
        if (temp < -0.22) aretesOrMesa = !(style > -0.15f);
        else if (temp > 0.32 && rain < 0.05) aretesOrMesa = style > 0.10f;
        else if (style < -0.35f) aretesOrMesa = false;
        else if (style < 0.05f) aretesOrMesa = false;
        else if (style < 0.45f) aretesOrMesa = true;
        else aretesOrMesa = rain < 0.0;
        if (!nov_pool_empty(ps, NOV_POOL_MOUNTAIN) && subDetail > 0.35 && temp >= -0.22 && nov_any_fits(ps, entT, entR, entFlags, NOV_POOL_MOUNTAIN, ft, fr)) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_MOUNTAIN, ft, fr, tPick, true);
        }
        if (temp >= 0.38) {
            if (rain > 0.35) return detail > 0.5 ? slots[NOV_SLOT_SPARSE_JUNGLE] : slots[NOV_SLOT_JUNGLE];
            if (rain > -0.05) return slots[NOV_SLOT_WINDSWEPT_SAVANNA];
            return slots[NOV_SLOT_STONY_PEAKS];
        }
        if (temp < -0.22) {
            return slots[NOV_SLOT_JAGGED_PEAKS];
        }
        if (aretesOrMesa) {
            return slots[NOV_SLOT_STONY_PEAKS];
        }
        return detail > 0.55 ? slots[NOV_SLOT_STONY_PEAKS] : slots[NOV_SLOT_WINDSWEPT_HILLS];
    }

    if (slots[NOV_SLOT_SAND_SWEPT_SAVANNA] >= 0 && nov_sand_swept_region(NA, blockX, blockZ, temp, rain)) return slots[NOV_SLOT_SAND_SWEPT_SAVANNA];

    // Snow / Polar
    if (temp < -0.40) {
        if (!nov_pool_empty(ps, NOV_POOL_SNOW) && subDetail > 0.30) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_SNOW, ft, fr, tPick, rolling);
        }
        if (detail > 0.78) return slots[NOV_SLOT_ICE_SPIKES];
        if (rain > 0.1) return slots[NOV_SLOT_SNOWY_TAIGA];
        return slots[NOV_SLOT_SNOWY_PLAINS];
    }

    // Cold / Boreal
    if (temp < -0.15) {
        if (!nov_pool_empty(ps, NOV_POOL_COLD) && subDetail > 0.25) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_COLD, ft, fr, tPick, rolling);
        }
        if (rain > 0.25) return slots[NOV_SLOT_OLD_GROWTH_PINE_TAIGA];
        if (rain > -0.15) return slots[NOV_SLOT_TAIGA];
        return detail > 0.5 ? slots[NOV_SLOT_MEADOW] : slots[NOV_SLOT_PLAINS];
    }

    // Cool / Temperate
    if (temp < 0.14) {
        if (rain > 0.37 && !hilly) {
            if (!nov_pool_empty(ps, NOV_POOL_SWAMP) && subDetail > 0.25) {
                return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_SWAMP, ft, fr, tPick, false);
            }
            return slots[NOV_SLOT_SWAMP];
        }
        if (!nov_pool_empty(ps, NOV_POOL_TEMPERATE) && subDetail > 0.22) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_TEMPERATE, ft, fr, tPick, rolling);
        }
        if (rain > 0.37) return slots[NOV_SLOT_DARK_FOREST];
        if (rain > 0.15) {
            if (detail > 0.68) return slots[NOV_SLOT_DARK_FOREST];
            return detail > 0.35 ? slots[NOV_SLOT_BIRCH_FOREST] : slots[NOV_SLOT_FOREST];
        }
        return detail > 0.7 ? slots[NOV_SLOT_SUNFLOWER_PLAINS] : slots[NOV_SLOT_PLAINS];
    }

    // Warm transition band
    if (temp < 0.38) {
        if (nov_arid_climate(temp, rain)) {
            return nov_arid_biome(BA, NOV_POOL_ARID, temp, rain, detail, subDetail, rolling, canyon);
        }
        if (temp > 0.18 && rain > 0.1 && !hilly && !nov_pool_empty(ps, NOV_POOL_HOT_WET) && subDetail > 0.1) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_HOT_WET, ft, fr, tPick, false);
        }
        if (rain > 0.38) {
            return detail > 0.55 ? slots[NOV_SLOT_SPARSE_JUNGLE] : slots[NOV_SLOT_FOREST];
        }
        if (rain > -0.05) {
            if (temp > 0.26 && !nov_pool_empty(ps, NOV_POOL_SAVANNA) && subDetail > 0.45) {
                return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_SAVANNA, ft, fr, tPick, rolling);
            }
            if (!nov_pool_empty(ps, NOV_POOL_TEMPERATE) && subDetail > 0.35) {
                return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_TEMPERATE, ft, fr, tPick, rolling);
            }
            return detail > 0.55 ? slots[NOV_SLOT_SUNFLOWER_PLAINS] : (detail > 0.25 ? slots[NOV_SLOT_FOREST] : slots[NOV_SLOT_PLAINS]);
        }
        if (temp > 0.28) {
            if (!nov_pool_empty(ps, NOV_POOL_SAVANNA) && subDetail > 0.25) {
                return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_SAVANNA, ft, fr, tPick, rolling);
            }
            return detail > 0.60 ? slots[NOV_SLOT_SAVANNA] : slots[NOV_SLOT_SUNFLOWER_PLAINS];
        }
        return detail > 0.5 ? slots[NOV_SLOT_SUNFLOWER_PLAINS] : slots[NOV_SLOT_PLAINS];
    }

    // Hot
    if (rain > 0.1) {
        if (!nov_pool_empty(ps, NOV_POOL_HOT_WET) && subDetail > 0.1) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_HOT_WET, ft, fr, tPick, rolling);
        }
        return detail > 0.6 && !hilly ? slots[NOV_SLOT_MANGROVE_SWAMP] : (detail > 0.25 ? slots[NOV_SLOT_JUNGLE] : slots[NOV_SLOT_SPARSE_JUNGLE]);
    }
    if (rain > -0.05) {
        if (!nov_pool_empty(ps, NOV_POOL_SAVANNA) && subDetail > 0.25) {
            return nov_pick_by_climate(ps, entIdx, entT, entR, entFlags, NOV_POOL_SAVANNA, ft, fr, tPick, rolling);
        }
        return detail > 0.72 || hilly ? slots[NOV_SLOT_WINDSWEPT_SAVANNA] : slots[NOV_SLOT_SAVANNA];
    }
    return nov_arid_biome(BA, NOV_POOL_ARID, temp, rain, detail, subDetail, rolling, canyon);
}

// NovigenBiomeSource.computeBiome(blockX, blockZ) -> palette index. climateParams / ring / cellParams / seeds as in pick_inputs_block;
// biomeScale = max(0.25, biomeSizeMultiplier) is cellParams[3].
static inline int nov_biome_at(BP, __global const double* climateParams, __global const double* ring, __global const double* cellParams, const long seed,
                               const long seedOffset, const int continental, const int offX, const int offZ, const int blockX, const int blockZ, const float riverChannel) {
    double c[4];
    // edge fade (NovigenBiomeSource.borderFadeX / borderFadeZ): the climate is read at a shifted column
    const double fadeNx = nov_noise2(pp, pg2, (float) (blockX / 40.0 + 233.0), (float) (blockZ / 40.0 - 61.0)) * 0.5
            + nov_noise2(pp, pg2, (float) (blockX / 17.0 - 71.0), (float) (blockZ / 17.0 + 137.0)) * 0.3
            + nov_noise2(pp, pg2, (float) (blockX / 7.0 + 19.0), (float) (blockZ / 7.0 - 307.0)) * 0.2;
    const double fadeNz = nov_noise2(pp, pg2, (float) (blockX / 40.0 - 149.0), (float) (blockZ / 40.0 + 83.0)) * 0.5
            + nov_noise2(pp, pg2, (float) (blockX / 17.0 + 211.0), (float) (blockZ / 17.0 - 29.0)) * 0.3
            + nov_noise2(pp, pg2, (float) (blockX / 7.0 - 113.0), (float) (blockZ / 7.0 + 53.0)) * 0.2;
    nov_climate_at(pp, pg2, climateParams, blockX + (int) floor(fadeNx * 44.0 + 0.5), blockZ + (int) floor(fadeNz * 44.0 + 0.5), c);
    const double temp = c[0], rain = c[1];
    double in[5];
    nov_pick_inputs(pp, pg2, ring, seed, seedOffset, cellParams[0], cellParams[1], cellParams[2], c[2], c[3], cellParams[3], in);
    const double detail = in[0], subDetail = in[1], flavT = in[2], flavR = in[3], tPick = in[4];
    const double ft = temp + flavT * NOV_FLAVOUR_TEMP;
    const double fr = rain + flavR * NOV_FLAVOUR_RAIN;
    int picked = nov_biome_unshrunk(BA, blockX, blockZ, temp, rain, detail, subDetail, ft, fr, tPick, continental, offX, offZ, riverChannel);

    // NovigenBiomeSource.rarePatch
    if (!nov_pool_empty(poolStart, NOV_POOL_RARE) && picked >= 0 && (rareOk[picked] & 1)) {
        float n = nov_noise2(pp, pg2, (float) (blockX / 300.0 + 611.0), (float) (blockZ / 300.0 - 288.0)) * 0.8f
                + nov_noise2(pp, pg2, (float) (blockX / 100.0 - 19.0), (float) (blockZ / 100.0 + 73.0)) * 0.2f;
        if (!(n < NOV_RARE_PATCH_MIN)) {
            double t = nov_clamp01d((nov_noise2(pp, pg2, (float) (blockX / 300.0 + 31.0), (float) (blockZ / 300.0 + 8.0)) + 1.0) * 0.5);
            int rare = nov_pick_by_climate(poolStart, entIdx, entT, entR, entFlags, NOV_POOL_RARE, temp, rain, t, false);
            // fitsClimate(rare, temp, rain, false): the rare biome is in the rare pool, so find its entry
            bool fits = false;
            for (int e = poolStart[NOV_POOL_RARE]; e < poolStart[NOV_POOL_RARE + 1]; e++) {
                if (entIdx[e] == rare) {
                    fits = nov_fits(entFlags[e], entT[e], entR[e], temp, rain, false);
                    break;
                }
            }
            if (fits) picked = rare;
        }
    }

    // computeBiome's masks (bit 1 of rareOk: a spruce forest, see NovigenBiomeSource.isSpruceForest)
    if (slots[NOV_SLOT_HOT_SPRINGS] >= 0 && picked >= 0 && (rareOk[picked] & 2) && temp < NOV_SPRINGS_MAX_TEMP
            && nov_hot_spring_patch(pp, pg2, NA, blockX, blockZ)) {
        return slots[NOV_SLOT_HOT_SPRINGS];
    }
    const double s = cellParams[3];
    if (slots[NOV_SLOT_ICE_SPIKES] >= 0 && picked == slots[NOV_SLOT_ICE_SPIKES]) {
        if (nov_simplex_noise2(NA, (float) (blockX / (150.0 * s) + 131.0), (float) (blockZ / (150.0 * s) - 57.0)) < 0.05f) {
            return slots[NOV_SLOT_SNOWY_PLAINS];
        }
    }
    if (slots[NOV_SLOT_BOP_MUSKEG] >= 0 && picked == slots[NOV_SLOT_BOP_MUSKEG]) {
        if (nov_simplex_noise2(NA, (float) (blockX / (110.0 * s) + 77.0), (float) (blockZ / (110.0 * s) - 203.0)) < NOV_MUSKEG_MASK_MIN) {
            return slots[NOV_SLOT_BOP_CONIFEROUS_FOREST] >= 0 ? slots[NOV_SLOT_BOP_CONIFEROUS_FOREST] : slots[NOV_SLOT_TAIGA];
        }
    }
    return picked;
}

// One work item per column of a width-wide block starting at (x0, z0); out = palette index per column.
__kernel void biome_block(__global const int* pp, __global const float* pg2, __global const int* perm, __global const int* perm2d, __global const double* grad2d,
                          __global const float* grid, const int gridX0, const int gridZ0, const int gridW,
                          __global const int* slots, __global const int* poolStart, __global const int* entIdx, __global const float* entT, __global const float* entR,
                          __global const int* entFlags, __global const int* rareOk,
                          __global const double* climateParams, __global const double* ring, __global const double* cellParams, const long seed, const long seedOffset,
                          const int continental, const int offX, const int offZ, const int x0, const int z0, const int w, __global int* out, const int count,
                          __global const float* riverChannels) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    out[gid] = nov_biome_at(BA, climateParams, ring, cellParams, seed, seedOffset, continental, offX, offZ, x0 + (gid % w), z0 + (gid / w), riverChannels[gid]);
}
