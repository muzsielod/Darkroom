/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.util.List;

/** Manual mode: develops a chosen list of files. Callbacks run on the UI thread. */
public class DevelopQueue extends Thread {
    public interface Listener {
        void onProgress(int fileIndex, int fileCount, String fileName, String stage, int percent);
        void onFinished(boolean cancelled, int failures, String lastError);
    }

    private final List<File> files;
    private final Context context;
    private final File scratchDir;
    private final FilmStock stock;
    private final DevelopSettings settings;
    private Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean cancelled;
    private int progressIndex, progressPercent;
    private String progressName = "", progressStage = "";
    private boolean finished, finishedCancelled;
    private int finishedFailures;
    private String finishedError = "";

    public DevelopQueue(Context context, List<File> files, File scratchDir, FilmStock stock,
            DevelopSettings settings, Listener l) {
        this.context = context.getApplicationContext();
        this.files = files; this.scratchDir = scratchDir;
        this.stock = stock; this.settings = settings; this.listener = l;
    }

    public void cancel() { cancelled = true; }

    /** Called on the UI thread; retains progress and completion while no activity is visible. */
    public void setListener(Listener l) {
        listener = l;
        if (l == null) return;
        if (finished) l.onFinished(finishedCancelled, finishedFailures, finishedError);
        else l.onProgress(progressIndex, files.size(), progressName, progressStage, progressPercent);
    }

    public void clearListener(Listener l) {
        if (listener == l) listener = null;
    }

    private void reportProgress(final int index, final int count, final String name,
            final String stage, final int percent) {
        ui.post(new Runnable() { public void run() {
            progressIndex = index; progressName = name;
            progressStage = stage; progressPercent = percent;
            if (listener != null) listener.onProgress(index, count, name, stage, percent);
        } });
    }

    @Override public void run() {
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wakeLock = power.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "Darkroom:manual-processing");
        wakeLock.acquire();
        final int n = files.size();
        int failures = 0;
        String lastError = "";
        ManualCaptureMonitor monitor = null;
        try {
            monitor = new ManualCaptureMonitor();
            monitor.start();
            final ManualCaptureMonitor capture = monitor;
            for (int i = 0; i < n && !cancelled; i++) {
                if (i > 0) {
                    for (int elapsed = 0; elapsed < 15000 && !cancelled; elapsed += 100) {
                        Thread.sleep(100);
                    }
                    if (cancelled) break;
                }
                final int idx = i;
                final File f = files.get(i);
                try {
                    while (!cancelled) {
                        long remaining;
                        while (!cancelled && (remaining = capture.remaining()) > 0) {
                            Thread.sleep(Math.min(remaining, 1000));
                        }
                        if (cancelled) throw new InterruptedException("Cancelled");
                        final long generation = capture.readyGeneration();
                        if (generation < 0) continue;
                        try {
                            synchronized (Pipeline.class) {
                                if (cancelled || capture.interrupted(generation)) {
                                    throw new InterruptedException("Processing paused");
                                }
                                MemoryGuard.check(context, f);
                                WorkerClient.process(context, f, Pipeline.unusedOutputFor(f), scratchDir, stock, settings,
                                    new Pipeline.Progress() {
                                    public void onStage(final String stage, final int pct) {
                                        reportProgress(idx, n, f.getName(), stage, pct);
                                    }
                                    public boolean isCancelled() { return cancelled || capture.interrupted(generation); }
                                });
                            }
                            break;
                        } catch (InterruptedException e) {
                            if (cancelled || Thread.currentThread().isInterrupted()) throw e;
                            reportProgress(idx, n, f.getName(), "Waiting for camera", 0);
                        }
                    }
                } catch (final IOException e) {
                    failures++;
                    lastError = f.getName() + ": " + e.getMessage();
                    reportProgress(idx, n, f.getName(), "Error: " + e.getMessage(), 0);
                    if (e instanceof Pipeline.MemoryException || e instanceof MemoryGuard.LimitException
                            || e instanceof WorkerClient.WorkerFailure) {
                        Log.w("Darkroom", "Manual processing stopped: " + e.getMessage());
                        break;
                    }
                }
            }
        } catch (InterruptedException e) { cancelled = true; }
        catch (IOException e) { failures++; lastError = "Camera monitoring: " + e.getMessage(); }
        catch (RuntimeException e) {
            Log.e("Darkroom", "Manual development stopped unexpectedly", e);
            failures++; lastError = "Unexpected application error: " + e.toString();
        }
        finally {
            if (monitor != null) monitor.stopMonitor();
            wakeLock.release();
        }
        final boolean c = cancelled;
        final int failed = failures;
        final String error = lastError;
        ui.post(new Runnable() { public void run() {
            finished = true; finishedCancelled = c; finishedFailures = failed; finishedError = error;
            if (listener != null) listener.onFinished(c, failed, error);
        } });
    }
}
