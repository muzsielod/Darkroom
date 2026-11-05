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
        String id = sp(c).getString("stock", "a");
        for (FilmStock s : FilmStock.defaults()) if (s.id.equals(id)) return s;
        return FilmStock.defaults().get(0);
    }
    public static void setStock(Context c, String id) { sp(c).edit().putString("stock", id).commit(); }

    public static DevelopSettings settings(Context c) {
        SharedPreferences p = sp(c);
        DevelopSettings s = new DevelopSettings();
        s.highlightTone = p.getInt("highlightTone", s.highlightTone);
        s.shadowTone = p.getInt("shadowTone", s.shadowTone);
        s.grain = p.getInt("grain", s.grain);
        s.detail = p.contains("detail") ? p.getInt("detail", s.detail)
            : Math.max(0, 50 - p.getInt("denoise", 0) / 2);
        s.halation = p.getInt("halation", s.halation);
        if (p.getInt("settingsVersion", 0) < 1 && s.halation == 25) s.halation = 0;
        return s;
    }
    public static void save(Context c, DevelopSettings s) {
        sp(c).edit().putInt("highlightTone", s.highlightTone).putInt("shadowTone", s.shadowTone)
            .putInt("grain", s.grain).putInt("detail", s.detail).putInt("halation", s.halation)
            .putInt("settingsVersion", 1).remove("denoise").remove("strength").commit();
    }

    public static boolean jpeg(Context c) { return sp(c).getBoolean("jpeg", false); }
    public static boolean halfRes(Context c) { return sp(c).getBoolean("halfres", true); }
    public static void setHalfRes(Context c, boolean v) { sp(c).edit().putBoolean("halfres", v).commit(); }
    public static void setJpeg(Context c, boolean v) { sp(c).edit().putBoolean("jpeg", v).commit(); }
}
