package com.ashfall.core.dynamic;

/**
 * The formulas of the dynamic-recipes system (docs/dynamic-recipes.md), as plain functions of numbers: no Minecraft, no
 * GT, so they can be run and tested on their own (tools/dynamic/DynMathCheck.java). Every constant is named in the doc
 * as [JANNE] (given) or [CHOICE] (a placeholder that can change; change it here and in the doc together).
 */
public final class DynMath {

    private DynMath() {}

    /** GT tier indices (ULV = 0). */
    public static final int LV = 1, EV = 4, LUV = 6, ZPM = 7, UV = 8, UHV = 9, UEV = 10, MAX = 14;

    /** The pack's V[tier] in EU/t: 8 * 4^tier (LuV 32,768, UHV 2,097,152). */
    public static long volt(int tier) {
        return 8L << (2 * tier);
    }

    /** The highest GT tier whose V[tier] is at most {@code voltage} (-1 below ULV). */
    public static int tierOfVoltage(long voltage) {
        int tier = -1;
        while (tier + 1 <= MAX && volt(tier + 1) <= voltage) tier++;
        return tier;
    }

    // ---- model score (section 2.6) ----

    public static final int MIN_VERSION = 1, MAX_VERSION = 10, MIN_EFFORT = 1, MAX_EFFORT = 5;
    /** The score a model needs before the Quantum Computer designs chips with it. [CHOICE] */
    public static final int APPROVED_SCORE = 300;

    /** The best score a version can reach: 1000 * (1 - 0.6^v). */
    public static double scoreMax(int version) {
        return 1000.0 * (1.0 - Math.pow(0.6, version));
    }

    /** The trained score of a model: Smax(v) * (1 - e^(-0.35 * effort)), rounded. */
    public static int score(int version, int effort) {
        return (int) Math.round(scoreMax(version) * (1.0 - Math.exp(-0.35 * effort)));
    }

    /** Highest version the Trainer offers at a casing level (LuV = 0): min(10, 2 * (L + 1)). */
    public static int maxVersionAtLevel(int level) {
        return Math.min(MAX_VERSION, 2 * (level + 1));
    }

    /** Badness of a model: ((1000 - S) / 700)^2 clamped to 0..1 (1 at the approval line, 0 at a perfect score). */
    public static double badness(int score) {
        double x = (1000.0 - score) / 700.0;
        return Math.min(1.0, Math.max(0.0, x * x));
    }

    /** The Matrix runs this many times faster with a model of this score. */
    public static double speed(int score) {
        return 1.0 + score / 500.0;
    }

    /** The Matrix's energy multiplier for a model of this score. */
    public static double costFactor(int score) {
        return 1.0 / (1.0 + score / 500.0);
    }

    // ---- AI Trainer (section 4) ----

    public static long trainTicks(int version, int effort) {
        double speedUp = 1.0 + 0.15 * (version - 1);
        return Math.round(400.0 * effort * Math.pow(1.25, version - 1) / speedUp);
    }

    public static long trainEut(int version, int effort) {
        double costDown = 1.0 / (1.0 + 0.10 * (version - 1));
        return Math.round(volt(LUV) * (double) effort * effort * Math.pow(1.3, version - 1) * costDown);
    }

    public static long trainCwut(int version, int effort) {
        return Math.round(8.0 * effort * Math.pow(1.5, version - 1));
    }

    // ---- AI Matrix (section 6) ----

    /** The Matrix's energy cap at a casing level (LuV = 0): 4 A of the casing tier. */
    public static long matrixCap(int level) {
        return 4L * volt(LUV + level);
    }

    /** EU/t of improvement step n (0-based). */
    public static long stepEut(int n, int score) {
        return Math.round(volt(LUV) * Math.pow(2.0, n) * costFactor(score));
    }

    public static long stepTicks(int n, int score) {
        return Math.round(600.0 * Math.pow(1.5, n) / speed(score));
    }

    /** Quality after step n (0-based) from quality q: q + (1000 - q) * 0.30 * 0.85^n * (0.5 + S/1000). */
    public static int stepQuality(int q, int n, int score, int affinityStep) {
        double bonus = 1.0 + (affinityStep - 500) / 500.0 * 0.15;
        double eta = 0.30 * Math.pow(0.85, n) * (0.5 + score / 1000.0) * bonus;
        eta = Math.min(0.95, eta);
        return (int) Math.min(1000, Math.round(q + (1000 - q) * eta));
    }

    /** How many improvement steps fit under the casing level's energy cap (counting from step 0). */
    public static int stepsUnderCap(int level, int score) {
        int n = 0;
        while (n < 64 && stepEut(n, score) <= matrixCap(level)) n++;
        return n;
    }

    // ---- blueprints (sections 2.2, 7) ----

    /** Q_eff = min(1000, Q * (1 + 0.05 * min(machineTier - blueprintTier, 6))). */
    public static int effectiveQuality(int q, int blueprintTier, int machineTier) {
        int over = Math.max(0, Math.min(machineTier - blueprintTier, 6));
        return (int) Math.min(1000, Math.round(q * (1.0 + 0.05 * over)));
    }

    /** Recipe time factor of a blueprint: 1 - 0.50 * q (+-5 points by affinity 0). */
    public static double blueprintTimeFactor(int qEff, int affinityTime) {
        double f = 1.0 - (0.50 + (affinityTime - 500) / 500.0 * 0.05) * (qEff / 1000.0);
        return Math.max(0.05, f);
    }

    /** Recipe fluid factor of a blueprint: 1 - 0.30 * q (+-3 points by affinity 1). */
    public static double blueprintFluidFactor(int qEff, int affinityFluid) {
        double f = 1.0 - (0.30 + (affinityFluid - 500) / 500.0 * 0.03) * (qEff / 1000.0);
        return Math.max(0.05, f);
    }

    public static final double MIN_TIME_FACTOR = 0.25, MIN_FLUID_FACTOR = 0.40;

    // ---- Quantum Computer tokens (section 8) ----

    /** Max throughput in tokens per second of a QC whose casing tier is {@code tier}: 100 * 2^(tier - ZPM). */
    public static long tokensPerSecond(int tier) {
        return tier < ZPM ? 0 : 100L << (tier - ZPM);
    }

    /** Time discount of a QC model run: 1 - 0.40 * (S/1000) * f. */
    public static double qcTimeFactor(int score, double tokenFill) {
        return 1.0 - 0.40 * (score / 1000.0) * Math.min(1.0, tokenFill);
    }

    public static double qcFluidFactor(int score, double tokenFill) {
        return 1.0 - 0.30 * (score / 1000.0) * Math.min(1.0, tokenFill);
    }

    // ---- chips (section 10) ----

    public static double chipMaterialFactor(double b) {
        return 1.0 + 9.0 * b;
    }

    public static double chipTimeFactor(double b) {
        return 1.0 + 3.0 * b;
    }

    /** Token rate a UHV chip craft needs: 50 * (1 + b) tokens/s. */
    public static double chipTokenDemand(double b) {
        return 50.0 * (1.0 + b);
    }

    /** base * m truncated, as GT scales recipe contents: a (near) perfect model gives the base amount, the approval line 10x. */
    public static long chipAmount(long base, double b) {
        return (long) Math.floor(base * chipMaterialFactor(b) + 1e-9);
    }

    /**
     * Run-fitting for a machine whose recipe wants more power than its hatches give: the EU/t is cut to the supply and the time
     * stretched by the same factor, so the energy of the run is the same (a slow run instead of a stalled one). 1 when it fits.
     */
    public static double supplyFit(long wantedEut, long supplyEut) {
        if (wantedEut <= 0 || supplyEut <= 0 || wantedEut <= supplyEut) return 1.0;
        return (double) supplyEut / wantedEut;
    }

    /** Token efficiency of the chip, permille: 1000 / (1 + b). */
    public static int chipTokenEfficiency(double b) {
        return (int) Math.round(1000.0 / (1.0 + b));
    }

    /** Energy-use value of the chip, permille: 1000 / (1 + 0.25 b). */
    public static int chipEnergyValue(double b) {
        return (int) Math.round(1000.0 / (1.0 + 0.25 * b));
    }

    // ---- seeds ----

    /** SplitMix64: the hidden numbers of a blueprint are derived from its seed with this. */
    public static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Affinity i (0..3) of a seed, 0..1000. */
    public static int affinity(long seed, int i) {
        return (int) Math.floorMod(mix(seed + i * 0x632BE59BD9B4E019L), 1001L);
    }
}
