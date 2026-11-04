/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
package org.darkroom;

import java.util.ArrayList;
import java.util.List;

/**
 * A film look: tone curve, colour response, grain and halation parameters.
 * Phase 3 will load these from data files so rolls can be added without recompiling.
 */
public class FilmStock {
    public final String id, name, description;
    public double contrast = 1.0, black = 0.0, white = 1.0, sat = 1.0;
    public double gammaR = 1.0, gammaG = 1.0, gammaB = 1.0;      // <1 brightens that channel
    public double shadowR, shadowG, shadowB;                       // tint added in shadows (0..1 scale)
    public double highR, highG, highB;                             // tint added in highlights
    public boolean bw;
    public double grain = 0.4;       // 0..1 base strength
    public int grainSize = 1;        // grain cell in pixels (at ~3MP working size)
    public double halation = 0.3;    // 0..1 base strength
    public String logo;              // short text shown in the logo badge (1-3 characters)
    public int accent = 0xFFC8A04A;  // colour of the film box card

    public FilmStock(String id, String name, String description) {
        this.id = id; this.name = name; this.description = description;
        this.logo = name.length() > 0 ? name.substring(name.length() - 1).toUpperCase() : "?";
    }

    public static List<FilmStock> defaults() {
        List<FilmStock> l = new ArrayList<FilmStock>();

        FilmStock a = new FilmStock("a", "Stock A", "Warm, soft contrast, lifted blacks");
        a.contrast = 0.92; a.black = 0.04; a.white = 0.97; a.sat = 0.92;
        a.gammaR = 0.95; a.gammaB = 1.08;
        a.shadowG = 0.005; a.shadowB = 0.012; a.highR = 0.015; a.highG = 0.008; a.highB = -0.01;
        a.grain = 0.35; a.grainSize = 1; a.halation = 0.35;
        a.accent = 0xFFE0A030;
        l.add(a);

        FilmStock b = new FilmStock("b", "Stock B", "Cool, punchy colour, teal shadows");
        b.contrast = 1.18; b.black = 0.02; b.sat = 1.15;
        b.gammaR = 1.04; b.gammaG = 0.98; b.gammaB = 0.96;
        b.shadowR = -0.01; b.shadowG = 0.01; b.shadowB = 0.025; b.highG = 0.01;
        b.grain = 0.45; b.grainSize = 1; b.halation = 0.2;
        b.accent = 0xFF2F86B0;
        l.add(b);

        FilmStock c = new FilmStock("c", "Stock C", "Black & white, contrasty, heavy grain");
        c.bw = true; c.contrast = 1.25; c.black = 0.03; c.white = 0.98; c.sat = 0;
        c.grain = 0.8; c.grainSize = 2; c.halation = 0.3;
        c.accent = 0xFFB9B9B9;
        l.add(c);
        return l;
    }
}
