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

    @Test public void rolloffCompressesHighlightsWithoutChangingMidtones() {
        FilmStock stock = new FilmStock("test", "Test", "");
        DevelopSettings settings = new DevelopSettings();
        settings.grain = 0;
        int[] ramp = new int[256];
        for (int i = 0; i < ramp.length; i++) ramp[i] = 0xff000000 | i << 16 | i << 8 | i;
        int[] neutral = new int[256], soft = new int[256];
        new FilmLook(stock, settings, 1, 256, 1).process(ramp, 256, 1, 0, 1, neutral, 0);
        settings.highlightRolloff = 100;
        new FilmLook(stock, settings, 1, 256, 1).process(ramp, 256, 1, 0, 1, soft, 0);
        for (int i = 0; i <= 165; i++) assertEquals("midtone " + i, neutral[i], soft[i]);
        for (int i = 1; i < 256; i++) assertTrue("monotonic " + i, (soft[i] & 255) >= (soft[i - 1] & 255));
        assertTrue((soft[230] & 255) < (neutral[230] & 255));
        assertTrue(((soft[255] & 255) - (soft[230] & 255)) <
                   ((neutral[255] & 255) - (neutral[230] & 255)));
        assertTrue((soft[255] & 255) > (soft[230] & 255));
    }

    @Test public void rolloffDefaultsToStockAndPreservesLegacyWhenAbsent() {
        FilmStock stock = new FilmStock("test", "Test", "");
        assertEquals(0, DevelopSettings.forStock(stock, new DevelopSettings()).highlightRolloff);
        stock.highlightRolloff = 30;
        assertEquals(30, DevelopSettings.forStock(stock, new DevelopSettings()).highlightRolloff);
    }
}
