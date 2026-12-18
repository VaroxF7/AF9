// Novigen GPU climate kernel: NovigenBiomeSource.computeClimate(blockX, blockZ) = {temperature, rain, warped x, warped z}, ported line for line.
// Concatenated after noise2.cl (the Perlin noise2 of climateNoise). Same parity rules: FP_CONTRACT off, Java's evaluation order and types.
#pragma OPENCL EXTENSION cl_khr_fp64 : enable

// NovigenBiomeSource.smooth(float, float, float)
static inline float nov_climate_smooth(float edge0, float edge1, float v) {
    float t = (v - edge0) / (edge1 - edge0);
    t = t < 0.0f ? 0.0f : (t > 1.0f ? 1.0f : t);
    return t * t * (3.0f - 2.0f * t);
}

// params: biomeOffsetX, biomeOffsetZ, scale (max(0.25, biomeSizeMultiplier)), TEMP_STRETCH, RAIN_STRETCH, DRY_BELT, DRY_BELT_WARM0, DRY_BELT_WARM1
__kernel void climate_block(__global const int* p, __global const float* g2, __global const double* params,
                            const int x0, const int z0, const int w, __global double* out, const int count) {
    int gid = get_global_id(0);
    if (gid >= count) return;
    const int blockX = x0 + (gid % w);
    const int blockZ = z0 + (gid / w);
    const double offX = params[0], offZ = params[1], scale = params[2], tempStretch = params[3], rainStretch = params[4];
    const double dryBelt = params[5], warm0 = params[6], warm1 = params[7];

    double bx = blockX + offX;
    double bz = blockZ + offZ;
    double warpMacroX = nov_noise2(p, g2, (float) (bx / (520.0 * scale) + 17.3), (float) (bz / (520.0 * scale) - 41.7)) * (75.0 * scale);
    double warpMacroZ = nov_noise2(p, g2, (float) (bx / (520.0 * scale) - 89.1), (float) (bz / (520.0 * scale) + 63.2)) * (75.0 * scale);
    double warpMicroX = nov_noise2(p, g2, (float) (bx / 64.0 + 301.0), (float) (bz / 64.0 - 117.0)) * 10.0;
    double warpMicroZ = nov_noise2(p, g2, (float) (bx / 64.0 - 219.0), (float) (bz / 64.0 + 409.0)) * 10.0;
    double wbx = bx + warpMacroX + warpMicroX;
    double wbz = bz + warpMacroZ + warpMicroZ;

    double tempMacro = nov_noise2(p, g2, (float) (wbx / (1250.0 * scale)), (float) (wbz / (1250.0 * scale)));
    double tempMid = nov_noise2(p, g2, (float) ((wbx + 713.0) / (460.0 * scale)), (float) ((wbz - 391.0) / (460.0 * scale)));
    double temp = (tempMacro * 0.78 + tempMid * 0.22) * tempStretch;
    double rain = nov_noise2(p, g2, (float) ((wbx + 12345.0) / (850.0 * scale)), (float) ((wbz - 54321.0) / (850.0 * scale))) * rainStretch;
    double warm = nov_climate_smooth((float) warm0, (float) warm1, (float) temp);
    if (warm > 0.0) {
        double belt = nov_climate_smooth(-0.25f, 0.35f, nov_noise2(p, g2, (float) ((wbx - 7717.0) / (900.0 * scale)), (float) ((wbz + 3301.0) / (900.0 * scale))));
        double lowered = rain - dryBelt * warm * belt;
        rain = lowered > -1.0 ? lowered : -1.0; // Math.max(-1.0, x): x is never NaN here
    }
    out[gid * 4] = temp;
    out[gid * 4 + 1] = rain;
    out[gid * 4 + 2] = wbx;
    out[gid * 4 + 3] = wbz;
}
