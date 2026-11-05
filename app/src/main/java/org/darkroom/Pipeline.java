/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
package org.darkroom;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.net.Uri;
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
import java.io.RandomAccessFile;

public class Pipeline {
    public interface Progress {
        void onStage(String stage, int percent);
        boolean isCancelled();
    }
    public static final String PREFIX = "DRK";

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

    public static void process(Context context, File in, File out, File scratchDir, FilmStock stock,
            DevelopSettings s, Progress p)
            throws InterruptedException, IOException {
        if (scratchDir != null) ensureScratchDirectory(scratchDir);
        p.onStage("Reading RAW", 2);
        boolean raw = in.getName().toLowerCase().endsWith(".arw");
        boolean rawDecoderAvailable = raw && RawDecoder.isAvailable();
        boolean needsGlow = stock.halation > 0 && s.halation > 0;
        long[] jpegRange = raw && (!rawDecoderAvailable || needsGlow) ? findJpeg(in) : null;
        if (raw && !rawDecoderAvailable) {
            p.onStage("Using embedded JPEG preview (RAW decode needs Android 4.1+)", 2);
            developEmbeddedPreview(context, in, jpegRange, out, scratchDir, stock, s, p,
                    out.getName().hashCode());
        } else if (raw) {
            develop(context, in, needsGlow ? jpegRange : null, out, scratchDir, stock, s, p,
                    out.getName().hashCode());
        } else {
            develop(context, in, out, scratchDir, stock, s, p, out.getName().hashCode());
        }
    }

    private static void develop(Context context, File src, File out, File scratchDir, FilmStock st,
            DevelopSettings s, Progress p, int seed)
            throws IOException, InterruptedException {
        BitmapRegionDecoder dec = BitmapRegionDecoder.newInstance(src.getAbsolutePath(), false);
        try {
            developRows(context, src, null, null, out, scratchDir, st, s, p, seed, new PixelSource() {
                public int width() { return dec.getWidth(); }
                public int height() { return dec.getHeight(); }
                public void readRows(int top, int rows, int[] pixels) throws IOException {
                    Rect rect = new Rect(0, top, dec.getWidth(), top + rows);
                    Bitmap strip = dec.decodeRegion(rect, null);
                    if (strip == null || strip.getWidth() != dec.getWidth() || strip.getHeight() != rows) {
                        if (strip != null) strip.recycle();
                        throw new IOException("Decode failed");
                    }
                    try {
                        strip.getPixels(pixels, 0, dec.getWidth(), 0, 0, dec.getWidth(), rows);
                    } finally {
                        strip.recycle();
                    }
                }
            });
        } finally {
            dec.recycle();
        }
    }

    private static void developEmbeddedPreview(Context context, File raw, long[] jpegRange, File out, File scratchDir,
            FilmStock st, DevelopSettings s, Progress p, int seed)
            throws IOException, InterruptedException {
        InputStream input = new EmbeddedJpegInputStream(raw, jpegRange[0], jpegRange[1]);
        BitmapRegionDecoder dec;
        try {
            dec = BitmapRegionDecoder.newInstance(input, false);
        } finally {
            input.close();
        }
        try {
            developRows(context, null, raw, jpegRange, out, scratchDir, st, s, p, seed, new PixelSource() {
                public int width() { return dec.getWidth(); }
                public int height() { return dec.getHeight(); }
                public void readRows(int top, int rows, int[] pixels) throws IOException {
                    Rect rect = new Rect(0, top, dec.getWidth(), top + rows);
                    Bitmap strip = dec.decodeRegion(rect, null);
                    if (strip == null || strip.getWidth() != dec.getWidth() || strip.getHeight() != rows) {
                        if (strip != null) strip.recycle();
                        throw new IOException("Embedded JPEG decode failed");
                    }
                    try {
                        strip.getPixels(pixels, 0, dec.getWidth(), 0, 0, dec.getWidth(), rows);
                    } finally {
                        strip.recycle();
                    }
                }
            });
        } finally {
            dec.recycle();
        }
    }

    private static void develop(Context context, File raw, long[] jpegRange, File out, File scratchDir, FilmStock st,
            DevelopSettings s, Progress p, int seed) throws IOException, InterruptedException {
        final RawDecoder decoder = new RawDecoder(raw, Prefs.halfRes(context), p);
        try {
            decoder.develop(p);
            developRows(context, null, jpegRange == null ? null : raw, jpegRange, out, scratchDir,
                    st, s, p, seed, new PixelSource() {
                public int width() { return decoder.getWidth(); }
                public int height() { return decoder.getHeight(); }
                public void readRows(int top, int rows, int[] pixels) throws IOException {
                    decoder.readRows(top, rows, pixels);
                }
            });
        } finally {
            decoder.close();
        }
    }

    private interface PixelSource {
        int width();
        int height();
        void readRows(int top, int rows, int[] pixels) throws IOException;
    }

    private static void developRows(Context context, File glowFile, File glowRaw, long[] glowRange, File out,
            File scratchDir, FilmStock st, DevelopSettings s, Progress p, int seed, PixelSource source)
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
        boolean complete = false;
        try {
            int W = source.width(), H = source.height();
            if (W <= 0 || H <= 0) throw new IOException("Invalid image dimensions");
            FilmLook look = new FilmLook(st, s, seed, W, H);
            int margin = look.margin();

            if (look.wantsGlow()) {
                p.onStage("Halation", 6);
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                decodeGlow(bounds, glowFile, glowRaw, glowRange, 1);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 1;
                while (bounds.outWidth / o.inSampleSize > 800) o.inSampleSize *= 2;
                Bitmap g = decodeGlow(o, glowFile, glowRaw, glowRange, o.inSampleSize);
                if (g != null) {
                    int gw = g.getWidth(), gh = g.getHeight();
                    int[] px = new int[gw * gh];
                    g.getPixels(px, 0, gw, 0, 0, gw, gh);
                    g.recycle();
                    look.setGlow(px, gw, gh);
                }
            }

            target = openOutput(context, tmp);
            fo = new BufferedOutputStream(target.stream, 1 << 16);
            JpegWriter jw = new JpegWriter(fo, W, H, 92);
            int stripRows = Math.max(8, Math.min(64, 250000 / W)) & ~1; // must stay even
            int[] inBuf = null, outBuf = null;
            int r0 = 0;
            while (r0 < H) {
                if (p.isCancelled()) return;
                int rows = Math.min(stripRows, H - r0);
                int top = Math.max(0, r0 - margin), bottom = Math.min(H, r0 + rows + margin);
                int inRows = bottom - top;
                try {
                    if (inBuf == null || inBuf.length < W * inRows) { inBuf = new int[W * inRows]; outBuf = new int[W * rows]; }
                    source.readRows(top, inRows, inBuf);
                } catch (OutOfMemoryError e) {
                    if (stripRows <= 8) throw new IOException("Not enough memory");
                    stripRows = Math.max(8, stripRows / 2) & ~1;
                    inBuf = null; outBuf = null;
                    continue;
                }
                look.process(inBuf, W, inRows, r0 - top, rows, outBuf, r0);
                jw.writeRows(outBuf, 0, W, rows);
                r0 += rows;
                p.onStage("Film look " + W + "x" + H, 10 + (int) ((long) r0 * 85 / H));
            }

            p.onStage("Saving", 97);
            jw.finish();
            fo.close();
            fo = null;
            if (!directOutput) copyOutput(context, tmp, out);
            target.complete = true;
            p.onStage("Saving", 100);
            complete = true;
        } catch (IOException e) {
            if (directOutput) {
                File parent = out.getParentFile();
                throw new IOException("Could not write output " + out.getAbsolutePath()
                        + " (parent exists=" + (parent != null && parent.exists())
                        + ", directory=" + (parent != null && parent.isDirectory())
                        + ", writable=" + (parent != null && parent.canWrite())
                        + ", storage=" + Environment.getExternalStorageState()
                        + "): " + e.getMessage(), e);
            }
            throw scratchSpaceError(scratchDir, e);
        } finally {
            if (fo != null) { try { fo.close(); } catch (IOException e) { /* ignore */ } }
            if (!directOutput) tmp.delete();
            else if (!complete) out.delete();
            if (target != null) target.cleanup();
        }
    }

    private static Bitmap decodeGlow(BitmapFactory.Options options, File glowFile, File glowRaw,
            long[] glowRange, int sampleSize) throws IOException {
        options.inSampleSize = sampleSize;
        if (glowRaw == null) return BitmapFactory.decodeFile(glowFile.getAbsolutePath(), options);
        InputStream input = new EmbeddedJpegInputStream(glowRaw, glowRange[0], glowRange[1]);
        try {
            return BitmapFactory.decodeStream(input, null, options);
        } finally {
            input.close();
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

    private static void copyOutput(Context context, File staged, File out) throws IOException {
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
            while ((n = in.read(buf)) != -1) output.write(buf, 0, n);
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

    /** Returns {start, length} of the largest JPEG inside an ARW, or the whole file for a JPEG. */
    private static long[] findJpeg(File f) throws IOException {
        if (!f.getName().toLowerCase().endsWith(".arw")) return new long[] { 0, f.length() };
        InputStream is = new BufferedInputStream(new FileInputStream(f), 1 << 16);
        long pos = 0, open = -1, bestStart = -1, bestLen = 0;
        int p1 = 0, p2 = 0, b;
        try {
            while ((b = is.read()) != -1) {
                if (open < 0 && p2 == 0xFF && p1 == 0xD8 && b == 0xFF) open = pos - 2;
                else if (open >= 0 && p1 == 0xFF && b == 0xD9) {
                    long len = pos + 1 - open;
                    if (len > bestLen) { bestLen = len; bestStart = open; }
                    open = -1;
                }
                p2 = p1; p1 = b; pos++;
            }
        } finally { is.close(); }
        if (bestStart < 0) throw new IOException("No embedded JPEG found");
        return new long[] { bestStart, bestLen };
    }

    private static final class EmbeddedJpegInputStream extends InputStream {
        private final RandomAccessFile file;
        private long remaining;

        EmbeddedJpegInputStream(File raw, long start, long length) throws IOException {
            file = new RandomAccessFile(raw, "r");
            try {
                file.seek(start);
                remaining = length;
            } catch (IOException e) {
                file.close();
                throw e;
            }
        }

        @Override public int read() throws IOException {
            if (remaining <= 0) return -1;
            int value = file.read();
            if (value >= 0) remaining--;
            return value;
        }

        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            if (length == 0) return 0;
            if (remaining <= 0) return -1;
            int count = file.read(buffer, offset, (int) Math.min(length, remaining));
            if (count > 0) remaining -= count;
            return count;
        }

        @Override public void close() throws IOException {
            file.close();
        }
    }
}
