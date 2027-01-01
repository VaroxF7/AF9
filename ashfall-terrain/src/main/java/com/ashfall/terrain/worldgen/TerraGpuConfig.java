package com.ashfall.terrain.worldgen;

import com.ashfall.terrain.config.TerraConfig;

/**
 * The part of the terrain configuration the GPU kernels bake in at build time (a changed value means a rebuilt program): the tectonic switch and
 * style, the mega archipelago switch and Normal / Sparse mix, and the float constants and slope-limiter ring offsets that the CPU computes with {@code Math.cos/sin/round}, passed as the exact Java values so
 * the kernels never recompute them. Lives in this package because the sources of those values are package-private.
 */
public final class TerraGpuConfig {

    private TerraGpuConfig() {}

    /** OpenCL C hex float literal for exactly this Java float. */
    private static String hex(float f) {
        return Float.toHexString(f) + "f";
    }

    /** {@code #define}s for {@code terrain_parts.cl} and {@code mountains.cl}. */
    public static String kernelDefines() {
        return kernelDefines(true);
    }

    /** @param continental true when the world has continents (the CPU's {@code continents != null}) */
    public static String kernelDefines(boolean continental) {
        StringBuilder sb = new StringBuilder();
        sb.append("#define NOV_CONTINENTAL ").append(continental ? 1 : 0).append('\n');
        sb.append("#define NOV_TECTONIC ").append(TerraConfig.tectonicTerrain ? 1 : 0).append('\n');
        sb.append("#define NOV_STYLE ").append(TerraTectonics.style).append('\n');
        // mega archipelago continents (TerraArchipelago): the switch, the Normal / Sparse mix and the exact Java threshold for the mix
        float share = TerraConfig.sparseArchipelagoShare;
        sb.append("#define NOV_ARCHIPELAGO ").append(TerraConfig.archipelagoContinents ? 1 : 0).append('\n');
        sb.append("#define NOV_SPARSE_MODE ").append(share <= 0.0f ? 0 : share >= 1.0f ? 2 : 1).append('\n');
        sb.append("#define NOV_SPARSE_Q (").append(hex(share > 0.0f && share < 1.0f ? TerraArchipelago.shareThreshold(share) : 0.0f)).append(")\n");
        sb.append("#define NOV_WIDEN ").append(hex(TerraTectonics.WIDEN)).append('\n');
        sb.append("#define NOV_MASSIF_SCALE ").append(hex(TerraTectonics.massifScale())).append('\n');
        sb.append("#define NOV_RANGE_SCALE ").append(hex(TerraTectonics.rangeScale())).append('\n');
        sb.append("#define NOV_STYLE1_COS ").append(hex(TerraTectonics.STYLE1_COS)).append('\n');
        sb.append("#define NOV_STYLE1_SIN ").append(hex(TerraTectonics.STYLE1_SIN)).append('\n');
        int[] ringR = TerraTerrain.RING_R_VALUES();
        StringBuilder dx = new StringBuilder("{"), dz = new StringBuilder("{");
        int ringN = TerraTerrain.RING_N_VALUE();
        for (int k = 0; k < ringR.length; k++) {
            int r = ringR[k];
            for (int j = 0; j < ringN; j++) {
                double ang = (j + 0.5 * k) * (2.0 * Math.PI / ringN); // exactly the CPU's expression in TerraTerrain.limitedMountainElevation
                if (k + j > 0) {
                    dx.append(',');
                    dz.append(',');
                }
                dx.append((int) Math.round(Math.cos(ang) * r));
                dz.append((int) Math.round(Math.sin(ang) * r));
            }
        }
        sb.append("#define NOV_RING_DX_INIT ").append(dx).append("}\n");
        sb.append("#define NOV_RING_DZ_INIT ").append(dz).append("}\n");
        return sb.toString();
    }
}
