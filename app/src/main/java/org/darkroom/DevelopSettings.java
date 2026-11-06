/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
package org.darkroom;

/** All values 0..100. */
public class DevelopSettings {
    public int highlightTone = 50;
    public int shadowTone = 50;
    public int grain = 50;
    public int detail = 50;
    public int halation = 0;
    public int contrast = 50;
    public int saturation = 50;
    public int highlightRolloff = 0;

    public static DevelopSettings forStock(FilmStock stock, DevelopSettings legacy) {
        DevelopSettings s = new DevelopSettings();
        s.highlightTone = legacy.highlightTone;
        s.shadowTone = legacy.shadowTone;
        s.detail = legacy.detail;
        s.grain = clamp((int) Math.round(stock.grain * legacy.grain));
        s.halation = clamp((int) Math.round(stock.halation * legacy.halation));
        s.contrast = clamp((int) Math.round(stock.contrast * 50));
        s.saturation = clamp((int) Math.round(stock.sat * 50));
        s.highlightRolloff = clamp(stock.highlightRolloff);
        return s;
    }

    private static int clamp(int value) { return Math.max(0, Math.min(100, value)); }
}
