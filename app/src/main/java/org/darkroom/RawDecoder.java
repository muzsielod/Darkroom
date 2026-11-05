/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
package org.darkroom;

import android.os.Build;

import java.io.File;
import java.io.IOException;

/** Full-resolution RAW decoder backed by LibRaw. */
final class RawDecoder {
    private static final boolean AVAILABLE;

    static {
        boolean loaded;
        try {
            System.loadLibrary("darkroom_raw");
            loaded = true;
        } catch (UnsatisfiedLinkError e) {
            loaded = false;
        }
        AVAILABLE = loaded;
    }

    private long handle;

    static boolean isAvailable() {
        return AVAILABLE;
    }

    RawDecoder(File file, boolean halfSize, Pipeline.Progress progress)
            throws IOException, InterruptedException {
        handle = nativeOpen(file.getAbsolutePath(), progress, halfSize);
        if (handle == 0) throw new IOException("Could not open RAW file");
    }

    int getWidth() {
        return nativeGetWidth(handle);
    }

    int getHeight() {
        return nativeGetHeight(handle);
    }

    void develop(Pipeline.Progress progress) throws IOException, InterruptedException {
        nativeDevelop(handle, progress);
    }

    void readRows(int top, int rows, int[] pixels) throws IOException {
        nativeReadRows(handle, top, rows, pixels);
    }

    void close() {
        if (handle != 0) {
            nativeClose(handle);
            handle = 0;
        }
    }

    private static native long nativeOpen(String path, Pipeline.Progress progress, boolean halfSize)
            throws IOException, InterruptedException;
    private static native int nativeGetWidth(long handle);
    private static native int nativeGetHeight(long handle);
    private static native void nativeDevelop(long handle, Pipeline.Progress progress)
            throws IOException, InterruptedException;
    private static native void nativeReadRows(long handle, int top, int rows, int[] pixels)
            throws IOException;
    private static native void nativeClose(long handle);
}
