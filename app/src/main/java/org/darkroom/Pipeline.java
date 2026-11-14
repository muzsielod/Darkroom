/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.net.Uri;
import android.media.ExifInterface;
import android.graphics.Rect;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class Pipeline {
    public static final class MemoryException extends IOException {
        MemoryException(OutOfMemoryError cause) {
            super("Not enough memory to develop this photo", cause);
        }
    }

    public interface Progress {
        void onStage(String stage, int percent);
        boolean isCancelled();
    }
    public static final String PREFIX = "DRK";
    private static final long QUARTER_PAUSE_MS = 1000;

    // The camera card rejects long filenames, so outputs use 8.3 names such as DRK00123.JPG.
    public static File outputFor(File in) {
        String n = in.getName();
        int d = n.lastIndexOf('.');
        String stem = (d > 0 ? n.substring(0, d) : n).replaceAll("[^A-Za-z0-9_]", "");
        if (stem.length() > 5) stem = stem.substring(stem.length() - 5);
        while (stem.length() < 5) stem = "0" + stem;
        return new File(in.getParentFile(), PREFIX + stem.toUpperCase() + ".JPG");
    }

    public static boolean isOutputName(String name) {
        String n = name.toLowerCase();
        return n.startsWith("dark_") || n.startsWith(PREFIX.toLowerCase());
    }

    /** Pick a fresh 8.3 name, preserving any earlier complete or interrupted output. */
    public static File unusedOutputFor(File in) throws IOException {
        File parent = in.getParentFile();
        String[] files = parent == null ? null : parent.list();
        if (files == null) {
            throw new IOException("Cannot read photo folder: " + parent);
        }
        Set<String> names = new HashSet<String>();
        for (String file : files) names.add(file.toUpperCase(Locale.US));
        File preferred = outputFor(in);
        if (!names.contains(preferred.getName().toUpperCase(Locale.US))) return preferred;
        for (int i = 1; i <= 99999; i++) {
            String n = Integer.toString(i);
            while (n.length() < 5) n = "0" + n;
            File candidate = new File(parent, PREFIX + n + ".JPG");
            if (!names.contains(candidate.getName())) return candidate;
        }
        throw new IOException("No free DRK output name in " + parent);
    }

    /** Develops a JPEG into the film look. Full resolution unless the user chose half resolution. */
    public static synchronized void process(Context context, File in, File out, File scratchDir, FilmStock stock,
            DevelopSettings s, Progress p)
            throws InterruptedException, IOException {
        process(context, in, out, scratchDir, stock, s, p,
            context == null || Prefs.fullRes(context), context != null && Prefs.dateImprint(context));
    }

    static synchronized void process(Context context, File in, File out, File scratchDir, FilmStock stock,
            DevelopSettings s, Progress p, boolean fullRes, boolean dateImprint)
            throws InterruptedException, IOException {
        if (scratchDir != null) ensureScratchDirectory(scratchDir);
        checkCancelled(p);
        p.onStage("Reading JPEG", 2);
        int sample = fullRes ? 1 : 2;
        try {
            develop(context, in, out, scratchDir, stock, s, p, out.getName().hashCode(), sample, dateImprint);
        } catch (OutOfMemoryError e) {
            throw new MemoryException(e);
        }
    }

    private static void develop(Context context, final File src, File out, File scratchDir, FilmStock st,
            DevelopSettings s, Progress p, int seed, final int sample, boolean dateImprint)
            throws IOException, InterruptedException {
        final BitmapRegionDecoder dec = BitmapRegionDecoder.newInstance(src.getAbsolutePath(), false);
        final int w = dec.getWidth() / sample, h = dec.getHeight() / sample;
        final BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        try {
            developRows(context, src, out, scratchDir, st, s, p, seed, dateImprint, new PixelSource() {
                public int width() { return w; }
                public int height() { return h; }
                public void readRows(int top, int rows, int[] pixels) throws IOException {
                    Rect rect = new Rect(0, top * sample, w * sample, (top + rows) * sample);
                    Bitmap strip = dec.decodeRegion(rect, opts);
                    if (strip == null || strip.getWidth() != w || strip.getHeight() != rows) {
                        if (strip != null) strip.recycle();
                        throw new IOException("Decode failed");
                    }
                    try {
                        strip.getPixels(pixels, 0, w, 0, 0, w, rows);
                    } finally {
                        strip.recycle();
                    }
                }
            });
        } finally {
            dec.recycle();
        }
    }

    private interface PixelSource {
        int width();
        int height();
        void readRows(int top, int rows, int[] pixels) throws IOException;
    }

    private static void developRows(Context context, File glowFile, File out,
            File scratchDir, FilmStock st, DevelopSettings s, Progress p, int seed, boolean dateImprint, PixelSource source)
            throws IOException, InterruptedException {
        boolean directOutput = scratchDir == null;
        File tmp = out;
        if (!directOutput) {
            try {
                tmp = File.createTempFile("darkroom-output-", ".jpg", scratchDir);
            } catch (IOException e) {
                throw scratchSpaceError(scratchDir, e);
            }
        }
        OutputStream fo = null;
        OutputTarget target = null;
        try {
            int W = source.width(), H = source.height();
            if (W <= 0 || H <= 0) throw new IOException("Invalid image dimensions");
            DateImprint imprint = null;
            if (context != null && dateImprint) {
                ExifInterface exif = new ExifInterface(glowFile.getAbsolutePath());
                String date = DateImprint.format(exif.getAttribute("DateTimeOriginal"),
                    exif.getAttribute(ExifInterface.TAG_DATETIME));
                imprint = new DateImprint(date, W, H);
            }
            FilmLook look = new FilmLook(st, s, seed, W, H);
            int margin = look.margin();

            if (look.wantsGlow()) {
                checkCancelled(p);
                p.onStage("Halation", 6);
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(glowFile.getAbsolutePath(), bounds);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 1;
                while (bounds.outWidth / o.inSampleSize > 800) o.inSampleSize *= 2;
                Bitmap g = BitmapFactory.decodeFile(glowFile.getAbsolutePath(), o);
                if (g == null) throw new IOException("Could not decode halation preview");
                int gw = g.getWidth(), gh = g.getHeight();
                int[] px;
                try {
                    checkCancelled(p);
                    px = new int[gw * gh];
                    g.getPixels(px, 0, gw, 0, 0, gw, gh);
                } finally { g.recycle(); }
                checkCancelled(p);
                look.setGlow(px, gw, gh);
            }

            checkCancelled(p);
            String comment = filmComment(st, s, W, H);
            byte[] exif = JpegExif.create(glowFile, comment, W, H);
            target = openOutput(context, tmp);
            fo = new BufferedOutputStream(target.stream, 1 << 16);
            JpegWriter jw = new JpegWriter(fo, W, H, 92, comment, exif);
            int stripRows = Math.max(8, Math.min(32, 100000 / W)) & ~1; // must stay even
            int[] inBuf = null, outBuf = null;
            int r0 = 0;
            int nextPause = 1;
            while (r0 < H) {
                checkCancelled(p);
                int rows = Math.min(stripRows, H - r0);
                int top = Math.max(0, r0 - margin), bottom = Math.min(H, r0 + rows + margin);
                int inRows = bottom - top;
                try {
                    if (inBuf == null || inBuf.length < W * inRows) { inBuf = new int[W * inRows]; outBuf = new int[W * rows]; }
                    source.readRows(top, inRows, inBuf);
                } catch (OutOfMemoryError e) {
                    if (stripRows <= 8) throw new MemoryException(e);
                    stripRows = Math.max(8, stripRows / 2) & ~1;
                    inBuf = null; outBuf = null;
                    continue;
                }
                look.process(inBuf, W, inRows, r0 - top, rows, outBuf, r0);
                if (imprint != null) imprint.draw(outBuf, W, r0, rows);
                checkCancelled(p);
                jw.writeRows(outBuf, 0, W, rows);
                r0 += rows;
                p.onStage("Film look " + W + "x" + H, 10 + (int) ((long) r0 * 85 / H));
                if (r0 < H && nextPause < 4 && (long) r0 * 4 >= (long) H * nextPause) {
                    nextPause++;
                    p.onStage("Processing pause", 10 + (int) ((long) r0 * 85 / H));
                    for (int elapsed = 0; elapsed < QUARTER_PAUSE_MS; elapsed += 100) {
                        if (p.isCancelled()) throw new InterruptedException("Development cancelled");
                        Thread.sleep(100);
                    }
                }
            }

            p.onStage("Saving", 97);
            checkCancelled(p);
            jw.finish();
            fo.close();
            fo = null;
            if (!directOutput) copyOutput(context, tmp, out, p);
            target.complete = true;
            p.onStage("Saving", 100);
        } finally {
            if (fo != null) { try { fo.close(); } catch (IOException e) { /* ignore */ } }
            if (!directOutput) tmp.delete();
            if (target != null) target.cleanup();
        }
    }

    private static void ensureScratchDirectory(File dir) throws IOException {
        if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
            throw new IOException("External storage is not mounted; insert or mount the SD card");
        }
        if (dir == null) throw new IOException("External-storage cache is unavailable");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Could not create external-storage cache: " + dir.getAbsolutePath());
        }
        if (!dir.canWrite()) {
            throw new IOException("External-storage cache is not writable: " + dir.getAbsolutePath());
        }
    }

    private static IOException scratchSpaceError(File dir, IOException cause) {
        long free = dir == null ? 0 : dir.getUsableSpace();
        return new IOException("SD-card scratch storage (" + (dir == null ? "unavailable" : dir.getAbsolutePath())
                + ", " + free / (1024 * 1024) + " MiB free): " + cause.getMessage(), cause);
    }

    private static void checkCancelled(Progress progress) throws InterruptedException {
        if (progress.isCancelled()) throw new InterruptedException("Development paused or cancelled");
    }

    static String filmComment(FilmStock stock, DevelopSettings s, int width, int height) {
        return "Darkroom film=" + stock.id.replaceAll("[^A-Za-z0-9_.-]", "_")
                + "; name=" + stock.name.replaceAll("[\\p{Cntrl};]", " ")
                + "; revision=" + stock.profileRevision
                + "; highlightTone=" + s.highlightTone + "; shadowTone=" + s.shadowTone
                + "; grain=" + s.grain + "; detail=" + s.detail + "; halation=" + s.halation
                + "; contrast=" + s.contrast + "; saturation=" + s.saturation
                + "; highlightRolloff=" + s.highlightRolloff + "; size=" + width + "x" + height;
    }

    private static void copyOutput(Context context, File staged, File out, Progress progress)
            throws IOException, InterruptedException {
        File parent = out.getParentFile();
        if (parent == null || !parent.isDirectory()) {
            throw new IOException("Output folder is unavailable: " + parent);
        }
        InputStream in = new BufferedInputStream(new FileInputStream(staged), 1 << 16);
        OutputTarget target = null;
        OutputStream output = null;
        try {
            target = openOutput(context, out);
            output = new BufferedOutputStream(target.stream, 1 << 16);
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) != -1) {
                checkCancelled(progress);
                output.write(buf, 0, n);
            }
            checkCancelled(progress);
            output.flush();
            output.close();
            output = null;
            target.complete = true;
        } catch (IOException e) {
            throw new IOException("Could not write output " + out.getAbsolutePath()
                    + ": " + e.getMessage(), e);
        } finally {
            try {
                in.close();
            } finally {
                try {
                    if (output != null) output.close();
                } finally {
                    if (target != null) target.cleanup();
                }
            }
        }
    }

    private static final class OutputTarget {
        final OutputStream stream;
        final ContentResolver resolver;
        final Uri uri;
        final File file;
        boolean complete;

        OutputTarget(OutputStream stream, ContentResolver resolver, Uri uri, File file) {
            this.stream = stream;
            this.resolver = resolver;
            this.uri = uri;
            this.file = file;
        }

        void cleanup() {
            if (!complete) {
                if (uri != null) resolver.delete(uri, null, null);
                if (file.exists()) file.delete();
            }
        }
    }

    private static OutputTarget openOutput(Context context, File file) throws IOException {
        try {
            return new OutputTarget(new FileOutputStream(file), null, null, file);
        } catch (IOException fileError) {
            if (context == null) throw fileError;
            ContentResolver resolver = context.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DATA, file.getAbsolutePath());
            values.put(MediaStore.Images.Media.TITLE, file.getName());
            values.put(MediaStore.Images.Media.DISPLAY_NAME, file.getName());
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("File output failed (" + fileError.getMessage()
                        + ") and MediaStore could not create " + file.getAbsolutePath(), fileError);
            }
            try {
                OutputStream stream = resolver.openOutputStream(uri);
                if (stream == null) throw new IOException("MediaStore returned no output stream");
                return new OutputTarget(stream, resolver, uri, file);
            } catch (IOException e) {
                resolver.delete(uri, null, null);
                throw new IOException("File output failed (" + fileError.getMessage()
                        + ") and MediaStore could not write " + file.getAbsolutePath()
                        + ": " + e.getMessage(), e);
            } catch (RuntimeException e) {
                resolver.delete(uri, null, null);
                throw new IOException("File output failed (" + fileError.getMessage()
                        + ") and MediaStore could not write " + file.getAbsolutePath()
                        + ": " + e.getMessage(), e);
            }
        } catch (RuntimeException e) {
            throw new IOException("Could not open output " + file.getAbsolutePath()
                    + " through File or MediaStore: " + e.getMessage(), e);
        }
    }
}
