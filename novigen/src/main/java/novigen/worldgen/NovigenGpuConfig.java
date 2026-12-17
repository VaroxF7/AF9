package novigen.worldgen;

import novigen.config.NovigenConfig;

/**
 * The part of the terrain configuration the GPU kernels bake in at build time (a changed value means a rebuilt program): the tectonic switch and
 * style, the mega archipelago switch and Normal / Sparse mix, and the float constants and slope-limiter ring offsets that the CPU computes with {@code Math.cos/sin/round}, passed as the exact Java values so
 * the kernels never recompute them. Lives in this package because the sources of those values are package-private.
 */
public final class NovigenGpuConfig {

    private NovigenGpuConfig() {}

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
        sb.append("#define NOV_TECTONIC ").append(NovigenConfig.tectonicTerrain ? 1 : 0).append('\n');
        sb.append("#define NOV_STYLE ").append(NovigenTectonics.style).append('\n');
        // mega archipelago continents (NovigenArchipelago): the switch, the Normal / Sparse mix and the exact Java threshold for the mix
        float share = NovigenConfig.sparseArchipelagoShare;
        sb.append("#define NOV_ARCHIPELAGO ").append(NovigenConfig.archipelagoContinents ? 1 : 0).append('\n');
        sb.append("#define NOV_SPARSE_MODE ").append(share <= 0.0f ? 0 : share >= 1.0f ? 2 : 1).append('\n');
        sb.append("#define NOV_SPARSE_Q (").append(hex(share > 0.0f && share < 1.0f ? NovigenArchipelago.shareThreshold(share) : 0.0f)).append(")\n");
        sb.append("#define NOV_WIDEN ").append(hex(NovigenTectonics.WIDEN)).append('\n');
        sb.append("#define NOV_MASSIF_SCALE ").append(hex(NovigenTectonics.massifScale())).append('\n');
        sb.append("#define NOV_RANGE_SCALE ").append(hex(NovigenTectonics.rangeScale())).append('\n');
        sb.append("#define NOV_STYLE1_COS ").append(hex(NovigenTectonics.STYLE1_COS)).append('\n');
        sb.append("#define NOV_STYLE1_SIN ").append(hex(NovigenTectonics.STYLE1_SIN)).append('\n');
        int[] ringR = NovigenTerrain.RING_R_VALUES();
        StringBuilder dx = new StringBuilder("{"), dz = new StringBuilder("{");
        int ringN = NovigenTerrain.RING_N_VALUE();
        for (int k = 0; k < ringR.length; k++) {
            int r = ringR[k];
            for (int j = 0; j < ringN; j++) {
                double ang = (j + 0.5 * k) * (2.0 * Math.PI / ringN); // exactly the CPU's expression in NovigenTerrain.limitedMountainElevation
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
