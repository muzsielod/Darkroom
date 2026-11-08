/* Darkroom - GPL-2.0-or-later. */
package org.darkroom;

import android.os.Bundle;
import java.io.File;

/** Snapshot all processing inputs rather than sharing mutable preferences across processes. */
final class WorkerJob {
    static Bundle encode(File in, File out, File scratch, FilmStock f, DevelopSettings s,
            boolean full, boolean imprint) {
        Bundle b = new Bundle();
        b.putString("input", in.getAbsolutePath());
        b.putString("output", out.getAbsolutePath());
        if (scratch != null) b.putString("scratch", scratch.getAbsolutePath());
        b.putString("id", f.id); b.putString("name", f.name); b.putString("description", f.description);
        b.putDoubleArray("film", new double[] { f.contrast, f.black, f.white, f.sat,
            f.gammaR, f.gammaG, f.gammaB, f.shadowR, f.shadowG, f.shadowB,
            f.highR, f.highG, f.highB, f.grain, f.halation });
        b.putBoolean("bw", f.bw); b.putInt("grainSize", f.grainSize);
        b.putInt("revision", f.profileRevision);
        b.putIntArray("settings", new int[] { s.highlightTone, s.shadowTone, s.grain,
            s.detail, s.halation, s.contrast, s.saturation, s.highlightRolloff });
        b.putBoolean("full", full); b.putBoolean("imprint", imprint);
        return b;
    }

    static FilmStock film(Bundle b) {
        double[] a = b.getDoubleArray("film");
        if (a == null || a.length != 15 || b.getString("id") == null || b.getString("name") == null)
            throw new IllegalArgumentException("Invalid film snapshot");
        FilmStock f = new FilmStock(b.getString("id"), b.getString("name"), b.getString("description"));
        f.contrast=a[0]; f.black=a[1]; f.white=a[2]; f.sat=a[3];
        f.gammaR=a[4]; f.gammaG=a[5]; f.gammaB=a[6];
        f.shadowR=a[7]; f.shadowG=a[8]; f.shadowB=a[9];
        f.highR=a[10]; f.highG=a[11]; f.highB=a[12]; f.grain=a[13]; f.halation=a[14];
        f.bw=b.getBoolean("bw"); f.grainSize=b.getInt("grainSize");
        f.profileRevision=b.getInt("revision");
        return f;
    }

    static DevelopSettings settings(Bundle b) {
        int[] a = b.getIntArray("settings");
        if (a == null || a.length != 8) throw new IllegalArgumentException("Invalid settings snapshot");
        DevelopSettings s = new DevelopSettings();
        s.highlightTone=a[0]; s.shadowTone=a[1]; s.grain=a[2]; s.detail=a[3];
        s.halation=a[4]; s.contrast=a[5]; s.saturation=a[6]; s.highlightRolloff=a[7];
        return s;
    }

    private WorkerJob() {}
}
