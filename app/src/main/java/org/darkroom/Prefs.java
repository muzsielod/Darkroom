/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.content.SharedPreferences;

/** Saved choices, shared by the UI and the background service. */
public class Prefs {
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("darkroom", Context.MODE_PRIVATE); }

    public static FilmStock stock(Context c) {
        String id = sp(c).getString("stock", "gold200");
        for (FilmStock s : FilmStock.all(c)) if (s.id.equals(id)) return s;
        return FilmStock.all(c).get(0);
    }
    public static void setStock(Context c, String id) { sp(c).edit().putString("stock", id).commit(); }

    public static DevelopSettings settings(Context c) {
        return settings(c, stock(c));
    }

    public static DevelopSettings settings(Context c, FilmStock stock) {
        SharedPreferences p = sp(c);
        DevelopSettings legacy = new DevelopSettings();
        legacy.highlightTone = p.getInt("highlightTone", legacy.highlightTone);
        legacy.shadowTone = p.getInt("shadowTone", legacy.shadowTone);
        legacy.grain = p.getInt("grain", legacy.grain);
        legacy.detail = p.contains("detail") ? p.getInt("detail", legacy.detail)
            : Math.max(0, 50 - p.getInt("denoise", 0) / 2);
        legacy.halation = p.getInt("halation", legacy.halation);
        if (p.getInt("settingsVersion", 0) < 1 && legacy.halation == 25) legacy.halation = 0;
        DevelopSettings s = DevelopSettings.forStock(stock, legacy);
        String prefix = "film." + stock.id + ".";
        s.highlightTone = p.getInt(prefix + "highlightTone", s.highlightTone);
        s.shadowTone = p.getInt(prefix + "shadowTone", s.shadowTone);
        s.grain = p.getInt(prefix + "grain", s.grain);
        s.detail = p.getInt(prefix + "detail", s.detail);
        s.halation = p.getInt(prefix + "halation", s.halation);
        s.contrast = p.getInt(prefix + "contrast", s.contrast);
        s.saturation = p.getInt(prefix + "saturation", s.saturation);
        s.highlightRolloff = p.getInt(prefix + "highlightRolloff", s.highlightRolloff);
        return s;
    }
    public static void save(Context c, DevelopSettings s) {
        String prefix = "film." + stock(c).id + ".";
        sp(c).edit().putInt(prefix + "highlightTone", s.highlightTone)
            .putInt(prefix + "shadowTone", s.shadowTone).putInt(prefix + "grain", s.grain)
            .putInt(prefix + "detail", s.detail).putInt(prefix + "halation", s.halation)
            .putInt(prefix + "contrast", s.contrast).putInt(prefix + "saturation", s.saturation)
            .putInt(prefix + "highlightRolloff", s.highlightRolloff).commit();
    }

    public static boolean fullRes(Context c) { return sp(c).getBoolean("fullres", true); }
    public static void setFullRes(Context c, boolean v) { sp(c).edit().putBoolean("fullres", v).commit(); }
}
