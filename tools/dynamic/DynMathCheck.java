import com.af9.core.dynamic.DynMath;

/** Run: javac -d /tmp/dyn af9-core/src/main/java/com/af9/core/dynamic/DynMath.java tools/dynamic/DynMathCheck.java && java -cp /tmp/dyn DynMathCheck */
public final class DynMathCheck {
    static int fails = 0;

    static void eq(String what, long got, long want) {
        if (got != want) { fails++; System.out.println("FAIL " + what + ": got " + got + " want " + want); }
    }

    public static void main(String[] a) {
        eq("V[LuV]", DynMath.volt(6), 32768);
        eq("V[UHV]", DynMath.volt(9), 2097152);
        eq("Smax v1", Math.round(DynMath.scoreMax(1)), 400);
        eq("Smax v10", Math.round(DynMath.scoreMax(10)), 994);
        eq("v1 effort4 is approved", DynMath.score(1, 4), 301);
        eq("v1 effort3 below line", DynMath.score(1, 3), 260);
        eq("v5 effort5", DynMath.score(5, 5), 762);
        eq("v10 effort5", DynMath.score(10, 5), 821);
        eq("maxVersion LuV", DynMath.maxVersionAtLevel(0), 2);
        eq("maxVersion UEV", DynMath.maxVersionAtLevel(4), 10);
        eq("train ticks v1e4", DynMath.trainTicks(1, 4), 1600);
        eq("train eut v1e4", DynMath.trainEut(1, 4), 524288);
        eq("train ticks v5e5", DynMath.trainTicks(5, 5), 3052);
        eq("train cwut v5e5", DynMath.trainCwut(5, 5), 203);
        eq("steps S300 LuV", DynMath.stepsUnderCap(0, 300), 3);
        eq("steps S300 UV", DynMath.stepsUnderCap(2, 300), 7);
        eq("steps S994 UEV", DynMath.stepsUnderCap(4, 994), 12);
        eq("step1 eut S300", DynMath.stepEut(0, 300), 20480);
        eq("step1 ticks S300", DynMath.stepTicks(0, 300), 375);
        eq("step1 quality 260 S300", DynMath.stepQuality(260, 0, 300, 500), 438);
        eq("tokens ZPM", DynMath.tokensPerSecond(7), 100);
        eq("tokens UHV", DynMath.tokensPerSecond(9), 400);
        eq("tokens LuV", DynMath.tokensPerSecond(6), 0);
        double b = DynMath.badness(300);
        eq("b(300) tokens", Math.round(DynMath.chipTokenDemand(b)), 100);
        eq("RAM at 300", DynMath.chipAmount(128, b), 1280);
        eq("CPU at 300", DynMath.chipAmount(16, b), 160);
        eq("pallets at 300", DynMath.chipAmount(8, b), 80);
        double bp = DynMath.badness(994);
        eq("RAM at 994", DynMath.chipAmount(128, bp), 128);
        eq("CPU at 994", DynMath.chipAmount(16, bp), 16);
        eq("RAM at 650", DynMath.chipAmount(128, DynMath.badness(650)), 416);
        eq("CPU at 650", DynMath.chipAmount(16, DynMath.badness(650)), 52);
        eq("RAM at 400", DynMath.chipAmount(128, DynMath.badness(400)), 974);
        eq("effective quality +30% cap", DynMath.effectiveQuality(700, 3, 12), 910);
        for (int i = 0; i < 4; i++) {
            int x = DynMath.affinity(12345L, i);
            if (x < 0 || x > 1000) { fails++; System.out.println("FAIL affinity range " + x); }
        }
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
