/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

/**
 * A film look: tone curve, colour response, grain and halation parameters.
 * Profiles are loaded from built-in assets and optional files on the card.
 */
public class FilmStock {
    public final String id, name, description;
    public double contrast = 1.0, black = 0.0, white = 1.0, sat = 1.0;
    public double gammaR = 1.0, gammaG = 1.0, gammaB = 1.0;      // <1 brightens that channel
    public double shadowR, shadowG, shadowB;                       // tint added in shadows (0..1 scale)
    public double highR, highG, highB;                             // tint added in highlights
    public boolean bw;
    public boolean builtIn;
    public double grain = 0.4;       // 0..1 base strength
    public int grainSize = 1;        // grain cell in pixels (at ~3MP working size)
    public double halation = 0.3;    // 0..1 base strength
    public int highlightRolloff = 0; // 0..100; older custom films retain their existing look
    public int profileRevision = 1;
    public int order = 100;          // position in the film carousel
    public String logo;              // short text shown in the logo badge (1-3 characters)
    public String artwork;           // optional built-in card artwork
    public int accent = 0xFFC8A04A;  // colour of the film box card

    public FilmStock(String id, String name, String description) {
        this.id = id; this.name = name; this.description = description;
        this.logo = name.length() > 0 ? name.substring(name.length() - 1).toUpperCase() : "?";
    }

    private static List<FilmStock> cache;

    /**
     * All films, loaded from assets/films/*.film and, so rolls can be added without recompiling,
     * from the Darkroom/films folder on the card. Sorted by "order", then name.
     */
    public static synchronized List<FilmStock> all(Context c) {
        if (cache != null) return cache;
        List<FilmStock> l = new ArrayList<FilmStock>();
        try {
            String[] names = c.getAssets().list("films");
            for (int i = 0; names != null && i < names.length; i++) {
                if (!names[i].endsWith(".film")) continue;
                InputStream in = c.getAssets().open("films/" + names[i]);
                try { add(l, names[i], in, true); } finally { in.close(); }
            }
        } catch (IOException e) {
            Log.e("Darkroom", "Could not load built-in films", e);
        }
        File folder = new File(Environment.getExternalStorageDirectory(), "Darkroom/films");
        File[] files = folder.listFiles();
        if (files == null && folder.exists()) Log.w("Darkroom", "Cannot read film folder: " + folder);
        for (int i = 0; files != null && i < files.length; i++) {
            if (!files[i].getName().endsWith(".film")) continue;
            try {
                InputStream in = new FileInputStream(files[i]);
                try { add(l, files[i].getName(), in, false); } finally { in.close(); }
            } catch (IOException e) {
                Log.w("Darkroom", "Could not read film file: " + files[i], e);
            }
        }
        if (l.isEmpty()) {
            Log.e("Darkroom", "No film profiles could be loaded; using neutral fallback");
            l.add(new FilmStock("neutral", "Neutral", "No film look"));
        }
        Collections.sort(l, new Comparator<FilmStock>() {
            public int compare(FilmStock a, FilmStock b) {
                return a.order != b.order ? (a.order < b.order ? -1 : 1) : a.name.compareTo(b.name);
            }
        });
        cache = l;
        return l;
    }

    private static void add(List<FilmStock> l, String file, InputStream in, boolean builtIn) {
        try {
            Properties p = new Properties();
            p.load(in);
            String id = file.substring(0, file.length() - 5);
            String name = p.getProperty("name", id).trim();
            FilmStock s = new FilmStock(id, name, p.getProperty("description", "").trim());
            s.builtIn = builtIn;
            s.order = (int) num(p, "order", 100);
            s.contrast = num(p, "contrast", s.contrast); s.black = num(p, "black", s.black);
            s.white = num(p, "white", s.white); s.sat = num(p, "sat", s.sat);
            s.gammaR = num(p, "gammaR", 1); s.gammaG = num(p, "gammaG", 1); s.gammaB = num(p, "gammaB", 1);
            s.shadowR = num(p, "shadowR", 0); s.shadowG = num(p, "shadowG", 0); s.shadowB = num(p, "shadowB", 0);
            s.highR = num(p, "highR", 0); s.highG = num(p, "highG", 0); s.highB = num(p, "highB", 0);
            s.bw = "true".equalsIgnoreCase(p.getProperty("bw", "false").trim());
            s.grain = num(p, "grain", s.grain); s.grainSize = (int) num(p, "grainSize", s.grainSize);
            s.halation = num(p, "halation", s.halation);
            double revision = num(p, "profileRevision", 1);
            if (Double.isNaN(revision) || Double.isInfinite(revision)
                    || revision < 1 || revision > Integer.MAX_VALUE || revision != Math.floor(revision)) {
                throw new IllegalArgumentException("profileRevision must be a positive integer");
            }
            s.profileRevision = (int) revision;
            double rolloff = num(p, "highlightRolloff", 0);
            if (Double.isNaN(rolloff) || Double.isInfinite(rolloff)
                    || rolloff < 0 || rolloff > 100 || rolloff != Math.floor(rolloff)) {
                throw new IllegalArgumentException("highlightRolloff must be an integer from 0 to 100");
            }
            s.highlightRolloff = (int) rolloff;
            String logo = p.getProperty("logo");
            if (logo != null && logo.trim().length() > 0) s.logo = logo.trim();
            s.artwork = p.getProperty("artwork", "").trim();
            String accent = p.getProperty("accent");
            if (accent != null) s.accent = 0xFF000000 | (int) Long.parseLong(accent.trim(), 16);
            for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) l.remove(i--); // card files override built-ins
            l.add(s);
        } catch (IOException e) {
            Log.w("Darkroom", "Could not read film profile: " + file, e);
        } catch (IllegalArgumentException e) {
            Log.w("Darkroom", "Invalid film profile: " + file, e);
        }
    }

    private static double num(Properties p, String key, double def) {
        String v = p.getProperty(key);
        return v == null ? def : Double.parseDouble(v.trim());
    }
}
