package novigen.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ContinentSizeUpgradeTest {

    private static String file(String min, String max, String avgOcean, String minOcean, String fraction) {
        return "[continental_novigen]\n\t#Range: 1.0 ~ 100000.0\n\tminimumContinentWidth = " + min + "\n\tmaximumContinentWidth = " + max
                + "\n\taverageOceanWidth = " + avgOcean + "\n\tminimumOceanWidth = " + minOcean + "\n\tmaximumOceanFraction = " + fraction
                + "\n\tminimumIslandWidth = 300.0\n";
    }

    private static String current() {
        return file("" + (double) NovigenConfig.minimumContinentWidth, "" + (double) NovigenConfig.maximumContinentWidth,
                "" + (double) NovigenConfig.averageOceanWidth, "" + (double) NovigenConfig.minimumOceanWidth, "" + (double) NovigenConfig.maximumOceanFraction);
    }

    @Test
    void shippedSizesMoveToTheCurrentDefaults() {
        assertEquals(current(), ContinentSizeUpgrade.upgrade(file("2700.0", "2700.0", "100.0", "50.0", "0.4000000059604645")));
        assertEquals(current(), ContinentSizeUpgrade.upgrade(file("1350.0", "2200.0", "700.0", "450.0", "0.55")));
        assertEquals(current(), ContinentSizeUpgrade.upgrade(file("1350.0", "2200.0", "700.0", "450.0", "0.4000000059604645")));
        assertEquals(current(), ContinentSizeUpgrade.upgrade(file("4500.0", "5700.0", "3000.0", "3000.0", "1.0")));
    }

    @Test
    void ownSizesAndCurrentSizesStay() {
        String own = file("2700.0", "3000.0", "100.0", "50.0", "0.4000000059604645");
        assertEquals(own, ContinentSizeUpgrade.upgrade(own));
        assertEquals(current(), ContinentSizeUpgrade.upgrade(current()));
        assertEquals("", ContinentSizeUpgrade.upgrade(""));
    }
}
