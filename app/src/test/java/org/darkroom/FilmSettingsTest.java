package org.darkroom;

import org.junit.Test;
import static org.junit.Assert.*;

public class FilmSettingsTest {
    @Test public void initialValuesReflectStockAndLegacyAdjustments() {
        FilmStock stock = new FilmStock("gold", "Gold", "");
        stock.grain = 0.45;
        stock.halation = 0.35;
        stock.contrast = 1.08;
        stock.sat = 1.14;
        DevelopSettings legacy = new DevelopSettings();
        legacy.halation = 40;
        DevelopSettings s = DevelopSettings.forStock(stock, legacy);
        assertEquals(23, s.grain);
        assertEquals(14, s.halation);
        assertEquals(54, s.contrast);
        assertEquals(57, s.saturation);
        assertEquals(50, s.highlightTone);
    }

    @Test public void grainSliderChangesActualOutput() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        int[] source = new int[256];
        java.util.Arrays.fill(source, 0xff808080);
        int[] clean = new int[256], grain = new int[256];
        new FilmLook(stock, s, 9, 16, 16).process(source, 16, 16, 0, 16, clean, 0);
        s.grain = 100;
        new FilmLook(stock, s, 9, 16, 16).process(source, 16, 16, 0, 16, grain, 0);
        assertFalse(java.util.Arrays.equals(clean, grain));
    }

    @Test public void blackAndWhiteStaysMonochromeAtMaximumSaturation() {
        FilmStock stock = new FilmStock("bw", "BW", "");
        stock.bw = true;
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        s.saturation = 100;
        int[] result = new int[1];
        new FilmLook(stock, s, 1, 1, 1).process(new int[] {0xffee3311}, 1, 1, 0, 1, result, 0);
        assertEquals((result[0] >> 16) & 255, (result[0] >> 8) & 255);
        assertEquals((result[0] >> 8) & 255, result[0] & 255);
    }

    @Test public void contrastAndSaturationControlsChangeOutput() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings s = new DevelopSettings();
        s.grain = 0;
        int[] source = { 0xffc86432 };
        int[] low = new int[1], high = new int[1];
        s.contrast = 25;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, low, 0);
        s.contrast = 75;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, high, 0);
        assertTrue(((high[0] >> 16) & 255) > ((low[0] >> 16) & 255));
        s.contrast = 50;
        s.saturation = 0;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, low, 0);
        s.saturation = 50;
        new FilmLook(stock, s, 1, 1, 1).process(source, 1, 1, 0, 1, high, 0);
        assertEquals((low[0] >> 16) & 255, low[0] & 255);
        assertTrue(((high[0] >> 16) & 255) > (high[0] & 255));
    }

    @Test public void zeroHalationDisablesGlow() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings s = new DevelopSettings();
        assertFalse(new FilmLook(stock, s, 1, 1, 1).wantsGlow());
        s.halation = 50;
        assertTrue(new FilmLook(stock, s, 1, 1, 1).wantsGlow());
    }
}
