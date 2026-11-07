/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.app.Service;
import android.app.ActivityManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Debug;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Watches DCIM (and its sub-folders, e.g. 100MSDCF) for NEW JPEG files, then develops them
 * one at a time into DRKxxxxx.JPG in the same folder. Uses polling (robust on SD cards).
 */
public class WatchService extends Service {
    // Simple shared state for the UI (read once a second)
    public static volatile boolean running;
    public static volatile boolean recoveryBlocked;
    public static volatile String status = "";
    public static volatile String last = "";
    public static volatile String lastError = "";
    public static volatile String info = "";
    public static volatile String diagnostic = "";
    public static volatile int done, percent, pendingCount;
    public static volatile int busyIndex, busyTotal;
    public static volatile boolean busy;

    private static final long POLL_MS = 3000;
    private static final long DCIM_WARNING_DELAY_MS = 30000;
    private static final long BETWEEN_PHOTOS_MS = 15000;
    private static final long CAPTURE_QUIET_MS = 15000;
    private static final long RETRY_DELAY_MS = 10000;
    private static final int MAX_ATTEMPTS = 3;
    private final Handler h = new Handler();
    private final BlockingQueue<File> queue = new LinkedBlockingQueue<File>();
    private final Set<String> seen = new HashSet<String>();
    private final Set<String> pending = new HashSet<String>();
    private final Set<String> queued = new HashSet<String>();
    private final Set<String> unreadableFolders = new HashSet<String>();
    private final Map<String, Long> sizes = new HashMap<String, Long>();
    private final Map<String, Long> modified = new HashMap<String, Long>();
    private final Object wakeGuard = new Object();
    private final CaptureQuietPeriod quiet = new CaptureQuietPeriod(CAPTURE_QUIET_MS, SystemClock.elapsedRealtime());
    private PowerManager.WakeLock wakeLock;
    private int outstanding;
    private long dcimUnreadableSince = -1;
    private volatile boolean stop;
    private Thread worker;
    private PendingPhotos journal;

    private final Runnable poll = new Runnable() {
        public void run() {
            scan(false);
            if (!stop) h.postDelayed(this, POLL_MS);
        }
    };

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (running) return START_STICKY;
        running = true; stop = false; done = 0; percent = 0; last = ""; lastError = ""; info = "";
        busy = false; busyIndex = 0; busyTotal = 0;
        SharedPreferences diagnostics = getSharedPreferences("processing-diagnostics", MODE_PRIVATE);
        diagnostic = diagnostics.getString("active", "");
        recoveryBlocked = diagnostic.length() > 0;
        if (Build.VERSION.SDK_INT >= 26) ForegroundHelper.start(this);
        if (recoveryBlocked) {
            diagnostic = "Previous attempt interrupted (cause unknown): " + diagnostic;
            status = "Safety stop: no photos will be developed. Review and acknowledge the interruption.";
            return START_NOT_STICKY;
        }
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Darkroom:watch-processing");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire();
        status = "Waiting for new photos";
        journal = new PendingPhotos(this);
        try {
            pending.addAll(journal.all());
            pendingCount = pending.size();
        } catch (RuntimeException e) {
            Log.e("Darkroom", "Cannot read pending photo journal", e);
            lastError = "Cannot read pending photo journal: " + e.getMessage();
            stopSelf();
            return START_NOT_STICKY;
        }
        scan(true); // everything already on the card is ignored
        h.postDelayed(poll, POLL_MS);
        worker = new Thread(new Runnable() { public void run() { work(); } });
        worker.start();
        return START_STICKY;
    }

    private List<File> dirs() {
        List<File> out = new ArrayList<File>();
        File dcim = new File(Environment.getExternalStorageDirectory(), "DCIM");
        out.add(dcim);
        File[] sub = dcim.listFiles();
        if (sub != null) for (File f : sub) if (f.isDirectory()) out.add(f);
        return out;
    }

    private boolean wanted(String name) {
        String n = name.toLowerCase();
        if (Pipeline.isOutputName(n)) return false;
        return n.endsWith(".jpg") || n.endsWith(".jpeg");
    }

    private void scan(boolean baseline) {
        List<File> ds = dirs();
        Set<String> unreadable = new HashSet<String>();
        Set<String> observed = new HashSet<String>();
        boolean writing = false;
        for (File d : ds) {
            File[] files = d.listFiles();
            if (files == null) {
                String path = d.getAbsolutePath();
                unreadable.add(path);
                if (!unreadableFolders.contains(path)) Log.w("Darkroom", "Cannot read photo folder: " + path);
                continue;
            }
            for (File f : files) {
                if (!f.isFile() || !wanted(f.getName())) continue;
                String path = f.getAbsolutePath();
                synchronized (wakeGuard) {
                    if (stop) continue;
                    if (seen.contains(path) && !pending.contains(path)) continue;
                    if (baseline && !pending.contains(path)) { seen.add(path); continue; }
                    if (!pending.contains(path)) {
                        quiet.activity(SystemClock.elapsedRealtime());
                        try {
                            journal.add(path);
                            pending.add(path);
                            pendingCount = pending.size();
                        } catch (RuntimeException e) {
                            Log.e("Darkroom", "Cannot save pending photo " + path, e);
                            lastError = "Cannot save pending photo " + f.getName() + ": " + e.getMessage();
                            continue;
                        }
                    }
                }
                long len = f.length();
                observed.add(path);
                synchronized (wakeGuard) {
                    if (stop) continue;
                    if (!wakeLock.isHeld()) wakeLock.acquire();
                    Long prev = sizes.get(path);
                    long mtime = f.lastModified();
                    Long oldTime = modified.get(path);
                    boolean changed = prev == null || prev.longValue() != len
                            || oldTime == null || oldTime.longValue() != mtime;
                    if (changed) quiet.activity(SystemClock.elapsedRealtime());
                    sizes.put(path, Long.valueOf(len));
                    modified.put(path, Long.valueOf(mtime));
                    if (len <= 0 || changed) writing = true;
                    if (len > 0 && !changed && !queued.contains(path)) {
                        seen.add(path);
                        queued.add(path);
                        if (outstanding == 0) { busyIndex = 1; busyTotal = 0; percent = 0; }
                        outstanding++;
                        busyTotal++;
                        queue.add(f);
                    }
                }
            }
        }
        synchronized (wakeGuard) {
            sizes.keySet().retainAll(observed);
            modified.keySet().retainAll(observed);
            releaseIfIdle();
        }
        unreadableFolders.clear();
        unreadableFolders.addAll(unreadable);
        quiet.scanFinished(writing || !unreadable.isEmpty(), SystemClock.elapsedRealtime());
        if (unreadable.contains(ds.get(0).getAbsolutePath())) {
            long now = SystemClock.elapsedRealtime();
            if (dcimUnreadableSince < 0) dcimUnreadableSince = now;
            info = now - dcimUnreadableSince >= DCIM_WARNING_DELAY_MS
                ? "Waiting for camera storage: DCIM has been unavailable for 30 seconds." : "";
        } else {
            dcimUnreadableSince = -1;
            info = "";
        }
    }

    private void work() {
        long nextPhotoAt = 0;
        try {
            while (!stop) {
                final File f = queue.take();
                long wait = nextPhotoAt - SystemClock.elapsedRealtime();
                if (wait > 0) {
                    status = "Pausing before " + f.getName();
                    Thread.sleep(wait);
                }
                status = "Developing " + f.getName();
                percent = 0;
                try {
                    final FilmStock jobStock = Prefs.stock(this);
                    final DevelopSettings jobSettings = Prefs.settings(this, jobStock);
                    for (int attempt = 1; attempt <= MAX_ATTEMPTS;) {
                        long remaining;
                        while ((remaining = quiet.remaining(SystemClock.elapsedRealtime())) > 0) {
                            if (stop) throw new InterruptedException("Watching stopped");
                            status = "Waiting for camera activity to settle before " + f.getName();
                            Thread.sleep(Math.min(remaining, 1000));
                        }
                        final long generation = quiet.readyGeneration(SystemClock.elapsedRealtime());
                        if (generation < 0) continue;
                        boolean clearDiagnostic = false;
                        try {
                            File output;
                            synchronized (Pipeline.class) {
                                if (stop || quiet.interrupted(generation)) throw new InterruptedException("Capture detected");
                                output = Pipeline.unusedOutputFor(f);
                                final String attemptDetails = recordAttempt(f, jobStock);
                                busy = true;
                                try {
                                    Pipeline.process(this, f, output, getExternalCacheDir(),
                                        jobStock, jobSettings,
                                        new Pipeline.Progress() {
                                            private int lastMilestone = -1;
                                            public void onStage(String stage, int pct) {
                                                status = "Developing " + f.getName() + " - " + stage;
                                                percent = pct;
                                                int milestone = pct / 10;
                                                if (milestone != lastMilestone) {
                                                    lastMilestone = milestone;
                                                    updateAttempt(attemptDetails, stage, pct);
                                                }
                                            }
                                            public boolean isCancelled() {
                                                return stop || quiet.interrupted(generation);
                                            }
                                        });
                                } finally {
                                    busy = false;
                                }
                            }
                            journal.remove(f.getAbsolutePath());
                            synchronized (wakeGuard) {
                                pending.remove(f.getAbsolutePath());
                                sizes.remove(f.getAbsolutePath());
                                modified.remove(f.getAbsolutePath());
                                pendingCount = pending.size();
                            }
                            done++;
                            last = output.getName();
                            clearDiagnostic = true;
                            break;
                        } catch (InterruptedException e) {
                            clearDiagnostic = true;
                            if (stop || Thread.currentThread().isInterrupted()) throw e;
                            percent = 0;
                            status = "Capture detected - waiting to restart " + f.getName();
                        } catch (IOException e) {
                            Log.w("Darkroom", "Attempt " + attempt + " failed for " + f.getName(), e);
                            if (e instanceof Pipeline.MemoryException) {
                                updateFailure("Not enough memory during development");
                                lastError = "Not enough memory; watching stopped for safety";
                                stop = true;
                                stopSelf();
                                break;
                            }
                            clearDiagnostic = true;
                            if (attempt == MAX_ATTEMPTS) {
                                lastError = "Error on " + f.getName() + ": " + e.getMessage();
                                break;
                            }
                            status = "Waiting to retry " + f.getName() + ": " + e.getMessage();
                            attempt++;
                            clearAttempt();
                            Thread.sleep(RETRY_DELAY_MS);
                        } finally {
                            if (clearDiagnostic) clearAttempt();
                        }
                    }
                } catch (RuntimeException e) {
                    Log.e("Darkroom", "Failed to develop " + f.getName(), e);
                    lastError = "Error on " + f.getName() + ": " + e.toString();
                    updateFailure("Unexpected application error: " + e.getClass().getSimpleName());
                    stop = true;
                    stopSelf();
                } finally {
                    nextPhotoAt = SystemClock.elapsedRealtime() + BETWEEN_PHOTOS_MS;
                    synchronized (wakeGuard) {
                        outstanding--;
                        if (outstanding == 0) busy = false;
                        else { busyIndex++; percent = 0; }
                        releaseIfIdle();
                    }
                }
                percent = 0;
                status = "Waiting for new photos";
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            synchronized (wakeGuard) {
                if (!stop) {
                    Log.e("Darkroom", "Photo processing worker stopped unexpectedly");
                    info = "Photo processing stopped unexpectedly.";
                    stop = true;
                    h.removeCallbacks(poll);
                    stopSelf();
                }
                queue.clear();
                sizes.clear();
                modified.clear();
                outstanding = 0;
                busy = false;
                releaseIfIdle();
            }

            if (journal != null) journal.close();
        }
    }

    private String recordAttempt(File file, FilmStock stock) throws IOException {
        String details = file.getName() + ", film " + stock.id
                + ", " + (Prefs.fullRes(this) ? "full" : "half") + " resolution";
        if (!saveAttempt(details + ", starting; " + memorySnapshot())) {
            throw new IOException("Cannot record processing diagnostic");
        }
        Log.i("Darkroom", "Development started: " + details);
        return details;
    }

    private String memorySnapshot() {
        Runtime runtime = Runtime.getRuntime();
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        manager.getMemoryInfo(memory);
        return "Java used " + (runtime.totalMemory() - runtime.freeMemory()) / 1048576
                + " MiB, max " + runtime.maxMemory() / 1048576
                + " MiB; native allocated " + Debug.getNativeHeapAllocatedSize() / 1048576
                + " MiB; system available " + memory.availMem / 1048576
                + " MiB, low memory " + memory.lowMemory;
    }

    private boolean saveAttempt(String details) {
        return getSharedPreferences("processing-diagnostics", MODE_PRIVATE).edit()
                .putString("active", details).commit();
    }

    private void updateAttempt(String details, String stage, int pct) {
        if (!saveAttempt(details + ", " + stage + " " + pct + "%; " + memorySnapshot())) {
            Log.e("Darkroom", "Could not update processing diagnostic");
            lastError = "Could not update processing diagnostic";
        }
    }

    private void updateFailure(String message) {
        SharedPreferences diagnostics = getSharedPreferences("processing-diagnostics", MODE_PRIVATE);
        String details = diagnostics.getString("active", "");
        if (!saveAttempt(details + "; " + message)) {
            Log.e("Darkroom", "Could not record processing failure");
        }
    }

    private void clearAttempt() {
        if (!getSharedPreferences("processing-diagnostics", MODE_PRIVATE).edit().remove("active").commit()) {
            Log.e("Darkroom", "Could not clear processing diagnostic");
            lastError = "Could not clear processing diagnostic";
        }
    }

    private void releaseIfIdle() {
        if (stop && outstanding == 0 && sizes.isEmpty() && wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    @Override public void onDestroy() {
        stop = true;
        running = false;
        recoveryBlocked = false;
        h.removeCallbacks(poll);
        synchronized (wakeGuard) {
            sizes.clear();
            if (worker == null) {
                outstanding = 0;
                releaseIfIdle();
                if (journal != null) journal.close();
            }
        }
        if (worker != null) worker.interrupt();
        status = "";
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
