package novigen.worldgen;

import novigen.config.NovigenConfig;

/**
 * The part of the terrain configuration the GPU kernels bake in at build time (a changed value means a rebuilt program): the tectonic switch and
 * style, and the float constants and slope-limiter ring offsets that the CPU computes with {@code Math.cos/sin/round}, passed as the exact Java values so
 * the kernels never recompute them. Lives in this package because the sources of those values are package-private.
 */
public final class NovigenGpuConfig {

    private NovigenGpuConfig() {}

    /** OpenCL C hex float literal for exactly this Java float. */
    private static String hex(float f) {
        return Float.toHexString(f) + "f";
    }

    /** {@code #define}s for {@code mountains.cl}. */
    public static String kernelDefines() {
        return kernelDefines(true);
    }

    /** @param continental true when the world has continents (the CPU's {@code continents != null}) */
    public static String kernelDefines(boolean continental) {
        StringBuilder sb = new StringBuilder();
        sb.append("#define NOV_CONTINENTAL ").append(continental ? 1 : 0).append('\n');
        sb.append("#define NOV_TECTONIC ").append(NovigenConfig.tectonicTerrain ? 1 : 0).append('\n');
        sb.append("#define NOV_STYLE ").append(NovigenTectonics.style).append('\n');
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
