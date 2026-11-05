/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 only. See LICENSE. */
package org.darkroom;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Flow: swipe / wheel to a film -> OK loads it and starts watching -> minimize (MENU) -> shoot RAW.
 * Down = options, up = pick existing files.
 * The WatchService develops each new RAW into dark_NAME.jpg. A manual mode is also available.
 * Navigation is focus-based (D-pad / dial / buttons); touch works too.
 */
public class MainActivity extends Activity {
    private static final int HOME = 0, SETTINGS = 1, WATCH = 2, BROWSE = 3, PROGRESS = 4;
    private static final int[] WATCH_CONTROLS = { R.id.minimize, R.id.stop, R.id.exit };
    private static final int[] SETTING_CONTROLS = {
        R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.jpeg, R.id.start
    };

    private int screen = HOME;
    private File root, dir;
    private final List<File> selected = new ArrayList<File>();
    private final List<FilmStock> stocks = FilmStock.defaults();
    private FilmStock stock;
    private DevelopSettings settings;
    private DevelopQueue queue;
    private final Handler ui = new Handler();
    private final Runnable refresh = new Runnable() {
        public void run() { updateWatch(); ui.postDelayed(this, 1000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = Environment.getExternalStorageDirectory();
        dir = root;
        stock = Prefs.stock(this);
        settings = Prefs.settings(this);
        if (Build.VERSION.SDK_INT >= 23 && !hasStoragePermission()) {
            requestPermissions(new String[] {
                Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE }, 1);
        } else begin();
    }

    private boolean hasStoragePermission() {
        return Build.VERSION.SDK_INT < 23
                || (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != 1) return;
        if (!hasStoragePermission()) {
            Toast.makeText(this, "Storage permission is required to develop photos in DCIM",
                    Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        begin();
    }

    private void begin() { if (WatchService.running) showWatch(); else showHome(); }

    // ---------- Home: film carousel ----------
    private int indexOfStock() {
        for (int i = 0; i < stocks.size(); i++) if (stocks.get(i).id.equals(stock.id)) return i;
        return 0;
    }

    private void showHome() {
        screen = HOME;
        CameraBackView v = new CameraBackView(this);
        v.setStocks(stocks, indexOfStock());
        v.setListener(new CameraBackView.Listener() {
            public void onIndexChanged(int i) {
                stock = stocks.get(i);
                Prefs.setStock(MainActivity.this, stock.id);
            }
            public void onSelect(int i) { startWatching(); }
            public void onOptions(int i) { showSettings(); slideIn(-1f); }
            public void onFiles(int i) { showBrowse(0); slideIn(1f); }
        });
        setContentView(v);
        v.requestFocus();
    }

    /** Slides the new screen in from the top (-1) or bottom (1). */
    private void slideIn(float fromY) {
        TranslateAnimation a = new TranslateAnimation(Animation.RELATIVE_TO_PARENT, 0, Animation.RELATIVE_TO_PARENT, 0,
            Animation.RELATIVE_TO_PARENT, fromY, Animation.RELATIVE_TO_PARENT, 0);
        a.setDuration(220);
        findViewById(android.R.id.content).startAnimation(a);
    }

    // ---------- Optional settings ----------
    private void showSettings() {
        screen = SETTINGS;
        setContentView(R.layout.screen_settings);
        ((TextView) findViewById(R.id.title)).setText(stock.name + " - optional settings");
        bind(R.id.s0, R.id.l0, "Highlight Tone (H-Tone, 50 neutral)", settings.highlightTone, 0);
        bind(R.id.s1, R.id.l1, "Shadow Tone (S-Tone, 50 neutral)", settings.shadowTone, 1);
        bind(R.id.s2, R.id.l2, "Grain Effect (0 off)", settings.grain, 2);
        bind(R.id.s3, R.id.l3,
            "Sharpness & Noise Reduction (50 neutral; below = denoise, above = sharpen)",
            settings.detail, 3);
        bind(R.id.s4, R.id.l4, "Halation (0 off)", settings.halation, 4);
        CheckBox cb = (CheckBox) findViewById(R.id.jpeg);
        cb.setChecked(Prefs.jpeg(this));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Prefs.setJpeg(MainActivity.this, v); }
        });
        findViewById(R.id.settings_instructions).setFocusable(false);
        ((Button) findViewById(R.id.start)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startWatching(); }
        });
        findViewById(R.id.s0).post(new Runnable() {
            public void run() { findViewById(R.id.s0).requestFocus(); }
        });
    }

    private void bind(int seekId, int labelId, final String name, int value, final int which) {
        final TextView label = (TextView) findViewById(labelId);
        final SeekBar bar = (SeekBar) findViewById(seekId);
        bar.setFocusable(true);
        bar.setFocusableInTouchMode(true);
        label.setText(name + ": " + value);
        bar.setProgress(value);
        bar.setKeyProgressIncrement(5);
        bar.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean focused) {
                label.setTextColor(focused ? 0xFFFFB52E : 0xFFFFFFFF);
            }
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                label.setText(name + ": " + v);
                if (which == 0) settings.highlightTone = v;
                else if (which == 1) settings.shadowTone = v;
                else if (which == 2) settings.grain = v;
                else if (which == 3) settings.detail = v;
                else settings.halation = v;
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
    }

    private void moveSettingFocus(int direction) {
        int current = 0;
        for (int i = 0; i < SETTING_CONTROLS.length; i++) {
            if (findViewById(SETTING_CONTROLS[i]).hasFocus()) { current = i; break; }
        }
        int next = (current + direction + SETTING_CONTROLS.length) % SETTING_CONTROLS.length;
        findViewById(SETTING_CONTROLS[next]).requestFocus();
    }

    private boolean handleSettingDialKey(int keyCode) {
        View focused = getCurrentFocus();
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            moveSettingFocus(keyCode == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (focused instanceof SeekBar) {
                SeekBar bar = (SeekBar) focused;
                int step = Math.max(1, bar.getKeyProgressIncrement());
                bar.setProgress(bar.getProgress()
                    + (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? step : -step));
                return true;
            }
            return false;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (focused instanceof CheckBox) {
                CheckBox checkBox = (CheckBox) focused;
                checkBox.setChecked(!checkBox.isChecked());
                return true;
            }
            if (focused instanceof Button) {
                focused.performClick();
                return true;
            }
        }
        return false;
    }

    private void moveWatchFocus(int direction) {
        int current = 0;
        for (int i = 0; i < WATCH_CONTROLS.length; i++) {
            if (findViewById(WATCH_CONTROLS[i]).hasFocus()) { current = i; break; }
        }
        int next = (current + direction + WATCH_CONTROLS.length) % WATCH_CONTROLS.length;
        findViewById(WATCH_CONTROLS[next]).requestFocus();
    }

    private boolean handleWatchDialKey(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            moveWatchFocus(-1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            moveWatchFocus(1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            View focused = getCurrentFocus();
            if (focused != null && focused.isClickable()) {
                focused.performClick();
                return true;
            }
        }
        return false;
    }

    private boolean handleBrowseDialKey(int keyCode) {
        ListView list = (ListView) findViewById(R.id.list);
        View testWrite = findViewById(R.id.test_write);
        View next = findViewById(R.id.next);
        if (list == null || testWrite == null || next == null) return false;
        if (next.hasFocus()) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                testWrite.requestFocus();
                return true;
            }
            return false;
        }
        if (testWrite.hasFocus()) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                list.requestFocus();
                if (list.getCount() > 0) list.setSelection(list.getCount() - 1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                next.requestFocus();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                testWrite.performClick();
                return true;
            }
            return false;
        }
        if (!list.hasFocus()) {
            list.requestFocus();
            return false;
        }
        int count = list.getCount();
        int position = list.getSelectedItemPosition();
        if (position < 0) position = 0;
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            if (position == 0) return true;
            list.setSelection(position - 1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (position >= count - 1) {
                testWrite.requestFocus();
                return true;
            }
            list.setSelection(position + 1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (!dir.equals(root)) { dir = dir.getParentFile(); showBrowse(0); }
            else showHome();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (position >= 0 && position < count) list.performItemClick(
                    list.getChildAt(position - list.getFirstVisiblePosition()), position,
                    list.getItemIdAtPosition(position));
            return true;
        }
        return false;
    }

    private void testWriteAccess() {
        String directResult = testDirectFileWrite();
        String mediaStoreResult = testMediaStoreWrite();
        String result = "Direct file API:\n" + directResult
                + "\n\nMediaStore API:\n" + mediaStoreResult
                + "\n\nFolder:\n" + dir.getAbsolutePath()
                + "\n\nProbe:\n" + storageProbe();
        new AlertDialog.Builder(this)
                .setTitle("Storage test")
                .setMessage(result)
                .setPositiveButton("OK", null)
                .show();
    }

    private String storageProbe() {
        StringBuilder sb = new StringBuilder();
        sb.append("state=").append(Environment.getExternalStorageState());
        sb.append("\nsdk=").append(Build.VERSION.SDK_INT);
        sb.append("\nuid=").append(android.os.Process.myUid());
        sb.append("\nREAD perm=").append(getPackageManager().checkPermission(
                Manifest.permission.READ_EXTERNAL_STORAGE, getPackageName()) == PackageManager.PERMISSION_GRANTED);
        sb.append("\nWRITE perm=").append(getPackageManager().checkPermission(
                Manifest.permission.WRITE_EXTERNAL_STORAGE, getPackageName()) == PackageManager.PERMISSION_GRANTED);
        File ext = Environment.getExternalStorageDirectory();
        sb.append("\next=").append(ext).append(" w=").append(ext.canWrite());
        sb.append("\nfolder exists=").append(dir.exists()).append(" r=").append(dir.canRead())
                .append(" w=").append(dir.canWrite());
        try {
            android.os.StatFs fs = new android.os.StatFs(ext.getPath());
            sb.append("\nfree MB=").append((long) fs.getAvailableBlocks() * fs.getBlockSize() / (1024 * 1024));
        } catch (RuntimeException e) {
            sb.append("\nstatfs failed: ").append(e.getMessage());
        }
        File ownExt = getExternalFilesDir(null);
        sb.append("\nown ext dir=").append(ownExt).append(" w=").append(ownExt != null && ownExt.canWrite());
        sb.append("\nown ext write=").append(tryWrite(ownExt));
        sb.append("\ninternal write=").append(tryWrite(getFilesDir()));
        sb.append("\nmounts:");
        java.io.BufferedReader reader = null;
        try {
            reader = new java.io.BufferedReader(new java.io.FileReader("/proc/mounts"));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.contains("sdcard") || line.contains("/mnt") || line.contains("DCIM")) {
                    sb.append("\n").append(line);
                }
            }
        } catch (IOException e) {
            sb.append(" failed: ").append(e.getMessage());
        } finally {
            if (reader != null) {
                try { reader.close(); } catch (IOException ignored) { }
            }
        }
        return sb.toString();
    }

    private String tryWrite(File folder) {
        if (folder == null) return "no folder";
        File f = new File(folder, "darkroom-probe.tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(f);
            out.write(1);
            return "ok";
        } catch (IOException e) {
            return "failed: " + e.getMessage();
        } finally {
            if (out != null) {
                try { out.close(); } catch (IOException ignored) { }
            }
            f.delete();
        }
    }

    private String testDirectFileWrite() {
        return "8.3 name (DRWT0001.TMP): " + directWriteNamed("DRWT0001.TMP")
                + "\nLong name: " + directWriteNamed("darkroom-write-test-long.tmp");
    }

    private String directWriteNamed(String name) {
        File testFile = null;
        FileOutputStream output = null;
        String result = "Write and delete succeeded";
        try {
            if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
                throw new IOException("Storage is not mounted for writing");
            }
            if (!dir.isDirectory()) throw new IOException("Selected path is not a folder");
            testFile = new File(dir, name);
            if (!testFile.createNewFile()) throw new IOException("File already exists");
            output = new FileOutputStream(testFile);
            output.write(new byte[] { 'D', 'R', 'W', 'T' });
            output.flush();
            output.close();
            output = null;
            if (!testFile.delete()) {
                throw new IOException("Write succeeded, but test file could not be deleted: "
                        + testFile.getAbsolutePath());
            }
        } catch (IOException e) {
            result = "Failed: " + e.getMessage();
        } catch (SecurityException e) {
            result = "Permission denied: " + e.getMessage();
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException e) {
                    result += "; close failed: " + e.getMessage();
                }
            }
            if (testFile != null) {
                try {
                    if (testFile.exists() && !testFile.delete()) {
                        result += "; could not delete test file: " + testFile.getAbsolutePath();
                    }
                } catch (SecurityException e) {
                    result += "; permission denied deleting test file: " + e.getMessage();
                }
            }
        }
        return result;
    }

    private String testMediaStoreWrite() {
        ContentResolver resolver = getContentResolver();
        Uri uri = null;
        OutputStream output = null;
        File outputFile = new File(dir, "DRWT0002.JPG");
        String result = "Write and delete succeeded";
        try {
            if (!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState())) {
                throw new IOException("Storage is not mounted for writing");
            }
            Bitmap bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            ByteArrayOutputStream encoded = new ByteArrayOutputStream();
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 80, encoded)) {
                    throw new IOException("Could not encode JPEG test image");
                }
            } finally {
                bitmap.recycle();
            }
            byte[] jpeg = encoded.toByteArray();
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DATA, outputFile.getAbsolutePath());
            values.put(MediaStore.Images.Media.TITLE, outputFile.getName());
            values.put(MediaStore.Images.Media.DISPLAY_NAME, outputFile.getName());
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("MediaStore insert returned no URI");
            output = resolver.openOutputStream(uri);
            if (output == null) throw new IOException("MediaStore returned no output stream");
            output.write(jpeg);
            output.flush();
            output.close();
            output = null;
            if (!outputFile.isFile() || outputFile.length() != jpeg.length) {
                throw new IOException("MediaStore stream closed but expected file was not created: "
                        + outputFile.getAbsolutePath());
            }
        } catch (IOException e) {
            result = "Failed: " + e.getMessage();
        } catch (RuntimeException e) {
            result = "Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException e) {
                    result += "; stream close failed: " + e.getMessage();
                }
            }
            if (uri != null) {
                try {
                    if (resolver.delete(uri, null, null) <= 0) {
                        result += "; could not delete MediaStore row " + uri;
                    }
                } catch (RuntimeException e) {
                    result += "; MediaStore delete failed: " + e.getMessage();
                }
            }
            if (outputFile.exists()) {
                try {
                    if (!outputFile.delete()) result += "; could not remove test file " + outputFile.getAbsolutePath();
                } catch (SecurityException e) {
                    result += "; permission denied removing test file: " + e.getMessage();
                }
            }
        }
        return result;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (screen == SETTINGS && event.getAction() == KeyEvent.ACTION_DOWN
                && handleSettingDialKey(key)) return true;
        if (screen == WATCH && event.getAction() == KeyEvent.ACTION_DOWN
                && handleWatchDialKey(key)) return true;
        if (screen == BROWSE && event.getAction() == KeyEvent.ACTION_DOWN
                && handleBrowseDialKey(key)) return true;
        if (screen == PROGRESS && event.getAction() == KeyEvent.ACTION_DOWN) {
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                View button = findViewById(R.id.cancel);
                if (button != null && queue == null) return button.performClick();
            }
            if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                View button = findViewById(R.id.cancel);
                if (button != null && queue == null) {
                    button.requestFocus();
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void startWatching() {
        Prefs.save(this, settings);
        Intent i = new Intent(this, WatchService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        showWatch();
    }

    // ---------- Watching ----------
    private void showWatch() {
        screen = WATCH;
        setContentView(R.layout.screen_watch);
        ((Button) findViewById(R.id.minimize)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { moveTaskToBack(true); }
        });
        ((Button) findViewById(R.id.stop)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, WatchService.class));
                showHome();
            }
        });
        ((Button) findViewById(R.id.exit)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                stopService(new Intent(MainActivity.this, WatchService.class));
                finish();
            }
        });
        for (int id : WATCH_CONTROLS) {
            View control = findViewById(id);
            control.setFocusable(true);
            control.setFocusableInTouchMode(true);
        }
        findViewById(R.id.minimize).post(new Runnable() {
            public void run() { findViewById(R.id.minimize).requestFocus(); }
        });
        ui.removeCallbacks(refresh);
        ui.post(refresh);
    }

    private void updateWatch() {
        if (screen != WATCH) return;
        ((TextView) findViewById(R.id.stock)).setText("Stock: " + Prefs.stock(this).name);
        ((TextView) findViewById(R.id.status)).setText(WatchService.status);
        ((ProgressBar) findViewById(R.id.bar)).setProgress(WatchService.percent);
        ((TextView) findViewById(R.id.summary)).setText("Developed: " + WatchService.done
            + (WatchService.last.length() > 0 ? "\nLast: " + WatchService.last : "")
            + "\n" + WatchService.info);
    }

    // ---------- Manual: browse + progress ----------
    private static boolean isPhoto(File f) {
        String n = f.getName().toLowerCase();
        return !n.startsWith(Pipeline.PREFIX) && (n.endsWith(".arw") || n.endsWith(".jpg") || n.endsWith(".jpeg"));
    }

    private List<File> listEntries() {
        List<File> out = new ArrayList<File>();
        File[] all = dir.listFiles();
        if (all == null) all = new File[0];
        Arrays.sort(all, new Comparator<File>() {
            public int compare(File a, File c) {
                if (a.isDirectory() != c.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(c.getName());
            }
        });
        for (File f : all) if (f.isDirectory() || isPhoto(f)) out.add(f);
        return out;
    }

    private void showBrowse(int position) {
        screen = BROWSE;
        setContentView(R.layout.screen_browse);
        ((TextView) findViewById(R.id.path)).setText(dir.getAbsolutePath() + "   (" + selected.size() + " selected)");
        final List<File> entries = listEntries();
        final boolean hasUp = !dir.equals(root);
        List<String> labels = new ArrayList<String>();
        if (hasUp) labels.add("[ .. ]");
        for (File f : entries) {
            if (f.isDirectory()) labels.add("[DIR] " + f.getName());
            else labels.add((selected.contains(f) ? "[x] " : "[ ] ") + f.getName());
        }
        ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(new ArrayAdapter<String>(this, R.layout.row, labels));
        list.setSelection(position);
        list.setFocusable(true);
        list.setFocusableInTouchMode(true);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                activateBrowseItem(entries, hasUp, pos);
            }
        });
        Button next = (Button) findViewById(R.id.next);
        Button testWrite = (Button) findViewById(R.id.test_write);
        testWrite.setFocusable(true);
        testWrite.setFocusableInTouchMode(true);
        testWrite.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { testWriteAccess(); }
        });
        list.setNextFocusDownId(R.id.test_write);
        testWrite.setNextFocusDownId(R.id.next);
        testWrite.setNextFocusUpId(R.id.list);
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (selected.isEmpty()) Toast.makeText(MainActivity.this, "Select at least one photo", Toast.LENGTH_SHORT).show();
                else showProgress();
            }
        });
        next.setNextFocusUpId(R.id.test_write);
        list.post(new Runnable() {
            public void run() {
                list.requestFocus();
                if (list.getCount() > 0) list.setSelection(Math.max(0, Math.min(position, list.getCount() - 1)));
            }
        });
    }

    private void activateBrowseItem(List<File> entries, boolean hasUp, int position) {
        if (hasUp && position == 0) { dir = dir.getParentFile(); showBrowse(0); return; }
        int index = position - (hasUp ? 1 : 0);
        if (index < 0 || index >= entries.size()) return;
        File f = entries.get(index);
        if (f.isDirectory()) { dir = f; showBrowse(0); }
        else {
            if (selected.contains(f)) selected.remove(f); else selected.add(f);
            showBrowse(position);
        }
    }

    private void showProgress() {
        screen = PROGRESS;
        setContentView(R.layout.screen_progress);
        final TextView file = (TextView) findViewById(R.id.file);
        final TextView stage = (TextView) findViewById(R.id.stage);
        final TextView overall = (TextView) findViewById(R.id.overall);
        final ProgressBar bar = (ProgressBar) findViewById(R.id.bar);
        final Button cancel = (Button) findViewById(R.id.cancel);
        queue = new DevelopQueue(this, new ArrayList<File>(selected), getExternalCacheDir(),
            stock, settings, new DevelopQueue.Listener() {
            public void onProgress(int i, int n, String name, String st, int pct) {
                file.setText(name);
                stage.setText(st);
                bar.setProgress(pct);
                overall.setText("Photo " + (i + 1) + " of " + n);
            }
            public void onFinished(boolean cancelled, int failures, String lastError) {
                if (cancelled) stage.setText("Cancelled");
                else if (failures > 0) stage.setText("Failed: " + failures + " photo(s)\n" + lastError);
                else stage.setText("Done - dark_ files saved next to the originals");
                cancel.setText("Back to start");
                cancel.setFocusable(true);
                cancel.setFocusableInTouchMode(true);
                cancel.requestFocus();
                queue = null;
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (queue != null) queue.cancel();
                else { selected.clear(); showHome(); }
            }
        });
        queue.start();
    }

    // ---------- Keys ----------
    @Override public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            if (screen == HOME) { startWatching(); moveTaskToBack(true); return true; }
            if (screen == SETTINGS) { startWatching(); moveTaskToBack(true); return true; }
            if (screen == WATCH) { findViewById(R.id.minimize).requestFocus(); return true; }
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (screen == WATCH) moveTaskToBack(true); // service keeps running
            else if (screen == SETTINGS) showHome();
            else if (screen == BROWSE) {
                if (!dir.equals(root)) { dir = dir.getParentFile(); showBrowse(0); } else showHome();
            }
            else if (screen == PROGRESS) { if (queue != null) queue.cancel(); else showHome(); }
            else return super.onKeyDown(keyCode, e);
            return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    @Override protected void onPause() {
        ui.removeCallbacks(refresh);
        Prefs.save(this, settings);
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (screen == WATCH) ui.post(refresh);
    }

    @Override protected void onDestroy() {
        if (queue != null) queue.cancel(); // manual job only; the watch service keeps running
        super.onDestroy();
    }
}
