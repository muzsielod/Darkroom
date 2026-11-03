/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License v3 or later. See LICENSE. */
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
        s.denoise = p.getInt("denoise", s.denoise);
        s.grain = p.getInt("grain", s.grain);
        s.halation = p.getInt("halation", s.halation);
        s.strength = p.getInt("strength", s.strength);
        return s;
    }
    public static void save(Context c, DevelopSettings s) {
        sp(c).edit().putInt("denoise", s.denoise).putInt("grain", s.grain)
            .putInt("halation", s.halation).putInt("strength", s.strength).commit();
    }

    public static boolean jpeg(Context c) { return sp(c).getBoolean("jpeg", false); }
    public static void setJpeg(Context c, boolean v) { sp(c).edit().putBoolean("jpeg", v).commit(); }
}
