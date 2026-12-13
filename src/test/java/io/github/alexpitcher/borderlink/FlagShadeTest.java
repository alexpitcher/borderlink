package io.github.alexpitcher.borderlink;

import io.github.alexpitcher.borderlink.client.FlagGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Flag cloth must not dim its colours: a flat flag is exact, a fold never darkens below 72 % (Luxembourg's light blue must stay clearly lighter than a Dutch blue). */
class FlagShadeTest {
    @Test
    void flatClothKeepsItsExactColour() {
        assertEquals(255, FlagGeometry.shade(0.82F));
        assertEquals(255, FlagGeometry.shade(1F));
    }

    @Test
    void foldsDarkenButNeverBelowSeventyTwoPercent() {
        assertEquals(Math.round(255 * 0.72F), FlagGeometry.shade(0F));
        assertEquals(Math.round(255 * 0.72F), FlagGeometry.shade(-3F));
        for (float l = 0; l <= 1F; l += 0.05F) assertTrue(FlagGeometry.shade(l) >= 183);
    }

    @Test
    void lightBlueStaysLighterThanADutchBlueInTheWorstFold() {
        int lux = 0x00A1DE, nl = 0x21468B;
        int worst = FlagGeometry.shade(0F);
        int luxB = (lux & 0xFF) * worst / 255, nlB = (nl & 0xFF) * 255 / 255;
        assertTrue(luxB > nlB, "even the darkest fold of the light-blue stripe is brighter in blue than a flat Dutch blue");
        assertTrue((lux >> 8 & 0xFF) * worst / 255 > (nl >> 8 & 0xFF), "and much greener (cyan-ish)");
    }
}
