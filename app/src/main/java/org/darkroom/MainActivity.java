/* Darkroom - on-camera film "develop" app for old Sony Android cameras.
 * Copyright (C) 2026 Darkroom contributors
 * Licensed under the GNU General Public License version 2 or later. See LICENSE. */
package org.darkroom;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.TranslateAnimation;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Flow: wheel to a film -> OK loads it and starts watching -> minimize (MENU) -> shoot JPEG.
 * Up = options, down = pick existing files. The WatchService develops each new JPEG into DRKxxxxx.JPG.
 * Navigation is focus-based (D-pad / wheel / buttons); touch works too. The camera's Delete key
 * (and Back) goes back one screen; on the home screen it asks Exit or Minimize.
 */
public class MainActivity extends Activity {
    private static final int HOME = 0, SETTINGS = 1, WATCH = 2, BROWSE = 3, BUSY = 5;
    private static final int[] WATCH_CONTROLS = { R.id.minimize, R.id.view_photos, R.id.recovery, R.id.stop, R.id.exit };
    private static final int[] SETTING_CONTROLS = {
        R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.s5, R.id.s6, R.id.s7
    };
    private static final int[] SETTING_ACTIONS = { R.id.start, R.id.back, R.id.fullres, R.id.camera_link, R.id.date_imprint };
    private static final int[] BROWSE_ACTIONS = { R.id.next, R.id.view_photos, R.id.back };
    private static final int[] SLIDER_IDS = { R.id.s0, R.id.s1, R.id.s2, R.id.s3, R.id.s4, R.id.s5, R.id.s6, R.id.s7 };
    private static final int[] SLIDER_LABEL_IDS = { R.id.l0, R.id.l1, R.id.l2, R.id.l3, R.id.l4, R.id.l5, R.id.l6, R.id.l7 };
    private static final String[] SLIDER_NAMES = {
        "Highlight Tone (H-Tone, 50 neutral)",
        "Shadow Tone (S-Tone, 50 neutral)",
        "Grain Effect (0 off)",
        "Sharpness & Noise Reduction (50 neutral; below = denoise, above = sharpen)",
        "Halation (0 off)",
        "Contrast (50 neutral)",
        "Saturation (50 neutral; B&W stays B&W)",
        "Highlight Rolloff (0 off)"
    };
    private static final int WHITE = 0xFFFFFFFF, ORANGE = 0xFFFFB52E, GREEN = 0xFF66FF66;

    private int screen = HOME;
    private File root, dir;
    private final List<File> selected = new ArrayList<File>();
    private List<FilmStock> stocks;
    private FilmStock stock;
    private DevelopSettings settings;
    private static DevelopQueue queue;
    private static DiagnosticQueue diagnosticQueue;
    private boolean diagnosticSelection;
    private boolean decoderSelection;
    private boolean homeDeleteDown, homeDeleteLong;
    private AlertDialog activeDialog;
    private boolean editing; // a settings slider has been "entered" so left/right/wheel change its value
    private List<File> browseEntries = new ArrayList<File>();
    private boolean browseHasUp;
    private int browsePosition;
    private int lastSettingControl = R.id.s0;
    private int manualIndex, manualTotal, manualPercent;
    private boolean deletePending;
    private boolean exitDialogShown;
    private AlertDialog busyExitDialog;
    private final Runnable homeDeleteLongPress = new Runnable() {
        public void run() {
            if (!homeDeleteDown || screen != HOME || isBusy()) return;
            homeDeleteLong = true;
            if (WatchService.running) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostic test")
                    .setMessage("Stop watching before starting the diagnostic test.")
                    .setPositiveButton("OK", null).show();
                return;
            }
            showDiagnosticMenu();
        }
    };

    private void showDiagnosticMenu() {
        String message = "Development tests process photos twice. Originals are unchanged. "
            + "A camera restart is possible; stop if hot or unstable. Logs and test JPEGs: Darkroom/LOGS. "
            + "Processing logs are " + (Prefs.diagnosticLogging(this) ? "enabled" : "disabled")
            + "; choosing photos for a test enables them.";
        showCompactDiagnosticMenu("Diagnostic test", message,
            new String[] { "Choose test", Prefs.diagnosticLogging(this) ? "Disable logs" : "Enable logs" },
            new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int choice) {
                    if (choice == 0) {
                        showCompactDiagnosticMenu("Choose test", "",
                            new String[] { "Develop photos", "Decoder memory (one photo)",
                                "Power settings (read only)", "Experimental wheel input" },
                            new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface d, int item) {
                                    if (item == 2) showPowerSettingsDiagnostic();
                                    else if (item == 3) showWheelInputDiagnostic();
                                    else beginDiagnosticSelection(item == 1);
                                }
                            });
                    } else {
                        try {
                            boolean enabled = !Prefs.diagnosticLogging(MainActivity.this);
                            Prefs.setDiagnosticLogging(MainActivity.this, enabled);
                            Toast.makeText(MainActivity.this, "Processing logs " + (enabled ? "enabled" : "disabled"), Toast.LENGTH_LONG).show();
                        } catch (IllegalStateException e) {
                            new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostics unavailable")
                                .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
                        }
                    }
                }
            });
    }

    private void showCompactDiagnosticMenu(String title, String message, String[] choices,
            final DialogInterface.OnClickListener action) {
        final ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (6 * getResources().getDisplayMetrics().density + 0.5f);
        content.setPadding(padding, padding, padding, padding);
        scroll.addView(content);
        if (message.length() > 0) {
            TextView description = new TextView(this);
            description.setTextSize(12);
            description.setText(message);
            content.addView(description);
        }
        final AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(scroll).create();
        final Button[] buttons = new Button[choices.length + 1];
        for (int i = 0; i < buttons.length; i++) {
            final int choice = i;
            Button button = new Button(this);
            button.setText(i == choices.length ? "Cancel" : choices[i]);
            button.setTextSize(12);
            button.setMinHeight(0);
            button.setMinimumHeight(0);
            button.setPadding(padding, padding, padding, padding);
            button.setFocusableInTouchMode(true);
            button.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    dialog.dismiss();
                    if (choice < buttons.length - 1) action.onClick(dialog, choice);
                }
            });
            buttons[i] = button;
            content.addView(button, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        dialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            public boolean onKey(DialogInterface d, int keyCode, KeyEvent event) {
                int key = effectiveKey(event);
                if (isBackKey(key)) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) d.dismiss();
                    return true;
                }
                boolean direction = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                    || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;
                if (!direction && !isSelectKey(key)) return false;
                if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                int current = 0;
                for (int i = 0; i < buttons.length; i++) if (buttons[i].hasFocus()) { current = i; break; }
                if (direction) {
                    int step = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    buttons[(current + step + buttons.length) % buttons.length].requestFocus();
                } else if (event.getRepeatCount() == 0) {
                    buttons[current].performClick();
                }
                return true;
            }
        });
        dialog.show();
        buttons[0].requestFocus();
    }
    private void showWheelInputDiagnostic() {
        new AlertDialog.Builder(this).setTitle("Experimental wheel input")
            .setMessage("This attempts up to four right/left wheel pairs at 30-second intervals, starting "
                + "15 seconds after Darkroom is minimized. They go to the focused window and may change "
                + "camera settings or trigger actions; the two directions may not cancel. Android may deny "
                + "the request. The test stops on an error, after two minutes, or when you return to Darkroom. "
                + "No photos will be developed and no wake lock is held. Keep the camera attended.")
            .setPositiveButton("Start test", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    try {
                        String path = WheelInputDiagnostic.startTest();
                        Toast.makeText(MainActivity.this, "Wheel test log: " + path, Toast.LENGTH_LONG).show();
                        if (!moveTaskToBack(true)) {
                            WheelInputDiagnostic.stopTest();
                            new AlertDialog.Builder(MainActivity.this).setTitle("Wheel test stopped")
                                .setMessage("Could not minimize Darkroom. No test should be relied on.")
                                .setPositiveButton("OK", null).show();
                        }
                    } catch (IOException e) {
                        new AlertDialog.Builder(MainActivity.this).setTitle("Wheel test unavailable")
                            .setMessage(e.toString()).setPositiveButton("OK", null).show();
                    } catch (SecurityException e) {
                        new AlertDialog.Builder(MainActivity.this).setTitle("Wheel test unavailable")
                            .setMessage(e.toString()).setPositiveButton("OK", null).show();
                    }
                }
            }).setNegativeButton("Cancel", null).show();
    }

    private void showPowerSettingsDiagnostic() {
        String report = PowerSettingsDiagnostic.run();
        String location;
        try {
            DiagnosticLog log = new DiagnosticLog(new File(Environment.getExternalStorageDirectory(), "Darkroom/LOGS"));
            for (String line : report.split("\n")) log.write("POWER " + line);
            location = "Log: " + log.file().getAbsolutePath();
        } catch (IOException e) {
            location = "Could not save diagnostic log: " + e.getMessage();
        } catch (SecurityException e) {
            location = "Could not save diagnostic log: " + e;
        }
        new AlertDialog.Builder(this).setTitle("Power settings (read only)")
            .setMessage(report + "\n\n" + location).setPositiveButton("OK", null).show();
    }

    private void beginDiagnosticSelection(boolean decoderOnly) {
        try {
            Prefs.setDiagnosticLogging(this, true);
        } catch (IllegalStateException e) {
            new AlertDialog.Builder(this).setTitle("Diagnostics unavailable")
                .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
            return;
        }
        diagnosticSelection = true;
        decoderSelection = decoderOnly;
        selected.clear();
        dir = root;
        showBrowse(0);
    }

    private final DiagnosticQueue.Listener diagnosticListener = new DiagnosticQueue.Listener() {
        public void onProgress(int i, int n, String stage, int pct) {
            manualIndex = i; manualTotal = n; manualPercent = pct;
            if (screen == BUSY) {
                updateBusy();
                ((TextView) findViewById(R.id.busy_status)).setText("Diagnostic: " + stage);
            }
        }
        public void onFinished(boolean cancelled, String error, String logPath, boolean repeat) {
            final DiagnosticQueue completed = diagnosticQueue;
            diagnosticQueue = null;
            diagnosticSelection = false;
            selected.clear();
            if (isFinishing()) return;
            clearBusyExit();
            showHome();
            String location = logPath.length() == 0 ? "No log could be created." : "Log: " + logPath;
            if (error.length() > 0) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostic stopped")
                    .setMessage(error + "\n\n" + location).setPositiveButton("OK", null).show();
            } else if (completed != null && completed.decoderOnly() && !cancelled) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Decoder test completed")
                    .setMessage(location).setPositiveButton("OK", null).show();
            } else if (cancelled || repeat) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Diagnostic stopped")
                    .setMessage(location).setPositiveButton("OK", null).show();
            } else {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Initial test completed")
                    .setMessage(location + "\n\nStart repeated testing? It will continue until stopped "
                        + "and can fill the card. Double-press Delete and choose Exit to stop.")
                    .setPositiveButton("Start repeat", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            if (completed != null && !isBusy() && !WatchService.running)
                                startDiagnostic(completed.files(), completed.stock(), completed.settings(), true);
                        }
                    }).setNegativeButton("Done", null).show();
            }
        }
    };
    private final DevelopQueue.Listener manualListener = new DevelopQueue.Listener() {
        public void onProgress(int i, int n, String name, String st, int pct) {
            manualIndex = i + 1;
            manualTotal = n;
            manualPercent = pct;
            updateBusy();
        }
        public void onFinished(boolean cancelled, int failures, String lastError) {
            queue = null;
            selected.clear();
            if (isFinishing()) return;
            clearBusyExit();
            showHome();
            if (failures > 0) {
                activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Development failed")
                    .setMessage("Failed: " + failures + " photo(s)\n" + lastError)
                    .setPositiveButton("OK", null).show();
            } else if (!cancelled) {
                Toast.makeText(MainActivity.this, "Done - DRK files saved next to the originals", Toast.LENGTH_LONG).show();
            }
        }
    };
    private final Runnable minimizeAfterDelete = new Runnable() {
        public void run() {
            deletePending = false;
            if (isBusy()) moveTaskToBack(true);
        }
    };
    private final Handler ui = new Handler();
    private final Runnable refresh = new Runnable() {
        public void run() {
            if (isBusy()) {
                if (screen != BUSY) showBusy();
                updateBusy();
            } else if (screen == BUSY) {
                clearBusyExit();
                if (WatchService.running) showWatch(); else showHome();
            } else updateWatch();
            ui.postDelayed(this, 250);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new File(Environment.getExternalStorageDirectory(), "DCIM");
        dir = root;
        if (Build.VERSION.SDK_INT >= 23 && !hasStoragePermission()) {
            requestPermissions(new String[] {
                Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE }, 1);
        } else begin();
    }

    @Override protected void onDestroy() {
        if (queue != null) queue.clearListener(manualListener);
        if (diagnosticQueue != null) diagnosticQueue.clearListener(diagnosticListener);
        ui.removeCallbacks(refresh);
        ui.removeCallbacks(minimizeAfterDelete);
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        if (WheelInputDiagnostic.isActive()) {
            WheelInputDiagnostic.stopTest();
            Toast.makeText(this, "Wheel test stopped; check Darkroom/LOGS", Toast.LENGTH_LONG).show();
        }
        if (queue != null) queue.setListener(manualListener);
        if (diagnosticQueue != null) diagnosticQueue.setListener(diagnosticListener);
        ui.removeCallbacks(refresh);
        ui.post(refresh);
    }

    @Override protected void onPause() {
        if (queue != null) queue.clearListener(manualListener);
        if (diagnosticQueue != null) diagnosticQueue.clearListener(diagnosticListener);
        ui.removeCallbacks(refresh);
        ui.removeCallbacks(minimizeAfterDelete);
        ui.removeCallbacks(homeDeleteLongPress);
        homeDeleteDown = false;
        deletePending = false;
        super.onPause();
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

    private void begin() {
        stocks = FilmCatalog.all(this);
        stock = Prefs.stock(this);
        settings = Prefs.settings(this);
        if (WatchService.running) showWatch(); else showHome();
    }

    // ---------- Home: film carousel ----------
    private int indexOfStock() {
        for (int i = 0; i < stocks.size(); i++) if (stocks.get(i).id.equals(stock.id)) return i;
        return 0;
    }

    private CameraBackView homeView;

    /** Sony cameras report Delete and the dials as keyCode 0, distinguished only by scan code. */
    private static int effectiveKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (k != 0) return k;
        switch (e.getScanCode()) {
            case 595: return KeyEvent.KEYCODE_DEL;
            case 635: return KeyEvent.KEYCODE_DPAD_RIGHT;
            case 634: return KeyEvent.KEYCODE_DPAD_LEFT;
        }
        return 0;
    }

    private void showHome() {
        screen = HOME;
        final CameraBackView v = new CameraBackView(this);
        homeView = v;
        v.setStocks(stocks, indexOfStock());
        v.setListener(new CameraBackView.Listener() {
            public boolean onIndexChanged(int i) {
                if (WatchService.running) {
                    Toast.makeText(MainActivity.this, "Finish pending photos, then stop watching to change film", Toast.LENGTH_LONG).show();
                    return false;
                }
                stock = stocks.get(i);
                Prefs.setStock(MainActivity.this, stock.id);
                settings = Prefs.settings(MainActivity.this, stock);
                return true;
            }
            public void onSelect(int i) { startWatching(); }
            public void onOptions(int i) { showSettings(); slideIn(1f); }
            public void onFiles(int i) {
                if (WatchService.running) {
                    Toast.makeText(MainActivity.this, "Stop watching before developing selected files", Toast.LENGTH_LONG).show();
                    return;
                }
                showBrowse(0); slideIn(-1f);
            }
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

    private void confirmExit() {
        activeDialog = new AlertDialog.Builder(this)
            .setTitle("Darkroom")
            .setMessage("Exit the app or keep it running minimized?")
            .setOnKeyListener(new DialogInterface.OnKeyListener() {
                public boolean onKey(DialogInterface dialog, int keyCode, KeyEvent event) {
                    if (isBusy()) { dialog.dismiss(); return true; }
                    if (!isShutterKey(event)) return false;
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        dialog.dismiss();
                        minimizeForShutter();
                    }
                    return true;
                }
            })
            .setPositiveButton("Exit", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (isBusy()) return;
                    stopService(new Intent(MainActivity.this, WatchService.class));
                    finish();
                }
            })
            .setNegativeButton("Minimize", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) { if (!isBusy()) moveTaskToBack(true); }
            })
            .show();
    }

    private void goBack() {
        switch (screen) {
            case HOME: confirmExit(); break;
            case SETTINGS: Prefs.save(this, settings); showHome(); break;
            case WATCH: showHome(); break;
            case BROWSE:
                if (!dir.equals(root) && dir.getParentFile() != null) { dir = dir.getParentFile(); showBrowse(0); }
                else { diagnosticSelection = false; showHome(); }
                break;
        }
    }

    // ---------- Optional settings ----------
    private void showSettings() {
        screen = SETTINGS;
        editing = false;
        lastSettingControl = R.id.s0;
        setContentView(R.layout.screen_settings);
        ((TextView) findViewById(R.id.title)).setText(stock.name + " - options");
        int[] values = { settings.highlightTone, settings.shadowTone, settings.grain, settings.detail,
            settings.halation, settings.contrast, settings.saturation, settings.highlightRolloff };
        for (int i = 0; i < SLIDER_IDS.length; i++) bind(i, values[i]);
        CheckBox cb = (CheckBox) findViewById(R.id.fullres);
        cb.setChecked(Prefs.fullRes(this));
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { Prefs.setFullRes(MainActivity.this, v); }
        });
        CheckBox cameraLink = (CheckBox) findViewById(R.id.camera_link);
        cameraLink.setChecked(Prefs.cameraLink(this));
        cameraLink.setFocusableInTouchMode(true);
        cameraLink.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) {
                try {
                    if (v) applyCameraLink();
                    Prefs.setCameraLink(MainActivity.this, v);
                } catch (CameraLink.Failure e) {
                    c.setOnCheckedChangeListener(null);
                    c.setChecked(false);
                    c.setOnCheckedChangeListener(this);
                    showCameraLinkError(e.getMessage());
                } catch (IllegalStateException e) {
                    c.setOnCheckedChangeListener(null);
                    c.setChecked(Prefs.cameraLink(MainActivity.this));
                    c.setOnCheckedChangeListener(this);
                    showCameraLinkError(e.getMessage()
                        + (v ? " Camera settings may already have changed." : ""));
                }
            }
        });
        CheckBox dateImprint = (CheckBox) findViewById(R.id.date_imprint);
        dateImprint.setChecked(Prefs.dateImprint(this));
        dateImprint.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) {
                try {
                    Prefs.setDateImprint(MainActivity.this, v);
                } catch (IllegalStateException e) {
                    c.setOnCheckedChangeListener(null);
                    c.setChecked(Prefs.dateImprint(MainActivity.this));
                    c.setOnCheckedChangeListener(this);
                    activeDialog = new AlertDialog.Builder(MainActivity.this).setTitle("Setting not saved")
                        .setMessage(e.getMessage()).setPositiveButton("OK", null).show();
                }
            }
        });
        findViewById(R.id.settings_instructions).setFocusable(false);
        final Button start = (Button) findViewById(R.id.start);
        start.setText(WatchService.running ? "Stop watching" : "Start watching");
        start.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (WatchService.running) stopWatching();
                else startWatching();
            }
        });
        for (int id : SETTING_ACTIONS) findViewById(id).setFocusableInTouchMode(true);
        cb.setFocusableInTouchMode(true);
        findViewById(R.id.back).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        findViewById(R.id.s0).post(new Runnable() {
            public void run() {
                View slider = findViewById(R.id.s0);
                if (screen == SETTINGS && slider != null) slider.requestFocus();
            }
        });
    }

    private void refreshSliderLabel(int i) {
        SeekBar bar = (SeekBar) findViewById(SLIDER_IDS[i]);
        TextView label = (TextView) findViewById(SLIDER_LABEL_IDS[i]);
        boolean focused = bar.hasFocus();
        label.setText(SLIDER_NAMES[i] + ": " + bar.getProgress() + (focused && editing ? "   < >" : ""));
        label.setTextColor(focused ? (editing ? GREEN : ORANGE) : WHITE);
    }

    private void bind(final int which, int value) {
        final SeekBar bar = (SeekBar) findViewById(SLIDER_IDS[which]);
        bar.setFocusable(true);
        bar.setFocusableInTouchMode(true);
        bar.setThumb(getResources().getDrawable(R.drawable.slider_thumb));
        bar.setProgress(value);
        bar.setKeyProgressIncrement(5);
        refreshSliderLabel(which);
        bar.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean focused) {
                if (!focused) editing = false;
                refreshSliderLabel(which);
                if (focused) showFocusedProperty(which, bar);
            }
        });
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (which == 0) settings.highlightTone = v;
                else if (which == 1) settings.shadowTone = v;
                else if (which == 2) settings.grain = v;
                else if (which == 3) settings.detail = v;
                else if (which == 4) settings.halation = v;
                else if (which == 5) settings.contrast = v;
                else if (which == 6) settings.saturation = v;
                else settings.highlightRolloff = v;
                refreshSliderLabel(which);
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
    }

    private void showFocusedProperty(final int which, final SeekBar bar) {
        final ScrollView scroll = (ScrollView) findViewById(R.id.settings_scroll);
        final View label = findViewById(SLIDER_LABEL_IDS[which]);
        scroll.post(new Runnable() {
            public void run() {
                if (screen != SETTINGS || findViewById(R.id.settings_scroll) != scroll || !bar.hasFocus()) return;
                int contentTop = scroll.getChildAt(0).getTop();
                int top = contentTop + label.getTop() - scroll.getPaddingTop();
                int bottom = contentTop + bar.getBottom() + scroll.getPaddingBottom();
                int y = SettingsScrollPosition.forProperty(scroll.getScrollY(), scroll.getHeight(),
                    top, bottom, which == 0);
                scroll.scrollTo(0, y);
            }
        });
    }

    private void moveFocus(int[] controls, int direction) {
        int current = 0;
        for (int i = 0; i < controls.length; i++) {
            if (findViewById(controls[i]).hasFocus()) { current = i; break; }
        }
        editing = false;
        int next = current;
        do {
            next = (next + direction + controls.length) % controls.length;
            View candidate = findViewById(controls[next]);
            if (candidate.getVisibility() == View.VISIBLE && candidate.isEnabled()) {
                candidate.requestFocus();
                return;
            }
        } while (next != current);
    }

    // ---------- Navigation (wheel, D-pad, trackball) ----------
    private static boolean isBackKey(int k) {
        return k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_DEL
            || k == KeyEvent.KEYCODE_FORWARD_DEL || k == KeyEvent.KEYCODE_ESCAPE;
    }

    private static boolean isSelectKey(int k) {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
    }

    /** Wheel rotation / left-right-style step: -1 previous, +1 next. */
    private void wheel(int d) {
        if (screen == BROWSE) browseStep(d);
        else if (screen == WATCH) moveFocus(WATCH_CONTROLS, d);
        else if (screen == SETTINGS) {
            View f = getCurrentFocus();
            if (editing && f instanceof SeekBar) {
                SeekBar bar = (SeekBar) f;
                bar.setProgress(bar.getProgress() + d * Math.max(1, bar.getKeyProgressIncrement()));
            } else moveFocus(isSettingAction(f) ? SETTING_ACTIONS : SETTING_CONTROLS, d);
        }
    }

    private boolean isSettingAction(View view) {
        if (view == null) return false;
        for (int id : SETTING_ACTIONS) if (view.getId() == id) return true;
        return false;
    }

    @Override public boolean onTrackballEvent(MotionEvent e) {
        if (isBusy()) return true;
        if (screen != HOME && e.getAction() == MotionEvent.ACTION_MOVE) {
            float d = Math.abs(e.getY()) > Math.abs(e.getX()) ? e.getY() : e.getX();
            if (Math.abs(d) > 0.2f) { wheel(d > 0 ? 1 : -1); return true; }
        }
        return super.onTrackballEvent(e);
    }

    private boolean handleKey(int key) {
        int step = 0;
        if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_LEFT
                || key == KeyEvent.KEYCODE_PAGE_UP) step = -1;
        else if (key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_RIGHT
                || key == KeyEvent.KEYCODE_PAGE_DOWN) step = 1;
        boolean vertical = key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
        boolean horizontal = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT;

        if (step != 0) {
            if (screen == BROWSE && horizontal) {
                ListView list = (ListView) findViewById(R.id.list);
                if (step > 0 && list.hasFocus()) {
                    if (list.getSelectedItemPosition() >= 0) browsePosition = list.getSelectedItemPosition();
                    findViewById(R.id.next).requestFocus();
                } else if (step < 0 && !list.hasFocus()) {
                    list.requestFocus();
                    if (list.getCount() > 0) list.setSelection(Math.min(browsePosition, list.getCount() - 1));
                }
                return true;
            }
            if (screen == SETTINGS && horizontal && !editing) {
                View focus = getCurrentFocus();
                if (step > 0 && !isSettingAction(focus)) {
                    if (focus != null) lastSettingControl = focus.getId();
                    findViewById(R.id.start).requestFocus();
                } else if (step < 0 && isSettingAction(focus)) {
                    findViewById(lastSettingControl).requestFocus();
                }
                return true;
            }
            if (screen == SETTINGS && vertical) {
                moveFocus(isSettingAction(getCurrentFocus()) ? SETTING_ACTIONS : SETTING_CONTROLS, step);
                return true;
            }
            wheel(step);
            return true;
        }
        if (!isSelectKey(key)) return false;
        if (screen == BROWSE) { activateBrowseFocus(); return true; }
        View focused = getCurrentFocus();
        if (screen == SETTINGS && focused instanceof SeekBar) {
            editing = !editing;
            for (int i = 0; i < SLIDER_IDS.length; i++) refreshSliderLabel(i);
            return true;
        }
        if (focused instanceof CheckBox) { ((CheckBox) focused).toggle(); return true; }
        if (focused instanceof Button) { focused.performClick(); return true; }
        return false;
    }

    private static boolean isShutterKey(KeyEvent event) {
        return event.getKeyCode() == KeyEvent.KEYCODE_UNKNOWN
            && (event.getScanCode() == 516 || event.getScanCode() == 517);
    }

    private void minimizeForShutter() {
        if (screen == SETTINGS) Prefs.save(this, settings);
        moveTaskToBack(true);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (isBusy()) {
            int key = effectiveKey(event);
            if (isBackKey(key) && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (deletePending) {
                    ui.removeCallbacks(minimizeAfterDelete);
                    deletePending = false;
                    showBusyExitDialog();
                } else {
                    deletePending = true;
                    ui.postDelayed(minimizeAfterDelete, 400);
                }
            }
            return true;
        }
        if (isShutterKey(event)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                minimizeForShutter();
            }
            return true;
        }
        int key = effectiveKey(event);
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (screen == HOME && isBackKey(key)) {
            if (down && event.getRepeatCount() == 0) {
                homeDeleteDown = true;
                homeDeleteLong = false;
                ui.postDelayed(homeDeleteLongPress, 1300);
            } else if (event.getAction() == KeyEvent.ACTION_UP && homeDeleteDown) {
                homeDeleteDown = false;
                ui.removeCallbacks(homeDeleteLongPress);
                if (!homeDeleteLong) goBack();
            }
            return true;
        }
        if (isBackKey(key)) {
            if (down && event.getRepeatCount() == 0) goBack();
            return true;
        }
        if (screen == HOME) {
            if (key != 0 && event.getKeyCode() == 0 && homeView != null) {
                if (down) homeView.onKeyDown(key, event);
                return true;
            }
        } else if (event.getKeyCode() == KeyEvent.KEYCODE_UNKNOWN
                && (event.getScanCode() == 634 || event.getScanCode() == 635)) {
            if (down) wheel(event.getScanCode() == 634 ? -1 : 1);
            return true;
        } else if (down) {
            if (handleKey(key)) return true;
        }
        if (down && key == 0 && event.getRepeatCount() == 0) {
            Toast.makeText(this, "Key 0 scan " + event.getScanCode(), Toast.LENGTH_SHORT).show();
            return true;
        }
        if (screen != HOME && down && event.getRepeatCount() == 0 && key != KeyEvent.KEYCODE_MENU) {
            Toast.makeText(this, "Key " + key + " scan " + event.getScanCode(), Toast.LENGTH_SHORT).show();
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (isBusy()) return true;
        return super.dispatchTouchEvent(event);
    }

    private boolean isBusy() {
        return queue != null || diagnosticQueue != null || (WatchService.running && WatchService.busy);
    }

    private void showBusy() {
        if (activeDialog != null) {
            activeDialog.dismiss();
            activeDialog = null;
        }
        screen = BUSY;
        setContentView(R.layout.screen_busy);
        updateBusy();
    }

    private void updateBusy() {
        if (screen != BUSY) return;
        boolean manual = queue != null || diagnosticQueue != null;
        int index = manual ? manualIndex : WatchService.busyIndex;
        int total = manual ? manualTotal : WatchService.busyTotal;
        int percent = manual ? manualPercent : WatchService.percent;
        ((TextView) findViewById(R.id.busy_status)).setText(diagnosticQueue != null ? "Diagnostic test" : (manual ? "" : WatchService.status));
        ((TextView) findViewById(R.id.busy_count)).setText(index + "/" + total);
        ((TextView) findViewById(R.id.busy_percent)).setText(percent + "%");
        ((ProgressBar) findViewById(R.id.busy_bar)).setProgress(percent);
    }

    private void clearBusyExit() {
        if (busyExitDialog != null) busyExitDialog.dismiss();
        ui.removeCallbacks(minimizeAfterDelete);
        deletePending = false;
    }

    private void showBusyExitDialog() {
        if (exitDialogShown) return;
        exitDialogShown = true;
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Exit or resume?")
            .setMessage("Exit stops processing. Watched photos remain pending.")
            .setPositiveButton("Exit", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int which) {
                    if (!isBusy()) return;
                    if (queue != null) queue.cancel();
                    if (diagnosticQueue != null) diagnosticQueue.cancelTest();
                    stopService(new Intent(MainActivity.this, WatchService.class));
                    finish();
                }
            })
            .setNegativeButton("Resume", null)
            .create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { exitDialogShown = false; busyExitDialog = null; }
        });
        busyExitDialog = dialog;
        dialog.show();
    }

    private void applyCameraLink() throws CameraLink.Failure {
        if (!stock.builtIn) throw new CameraLink.Failure("Camera link supports built-in films only.");
        CameraLink.apply(CameraStore.open(), stock.id, stock.bw);
    }

    private void showCameraLinkError(String message) {
        activeDialog = new AlertDialog.Builder(this).setTitle("Camera settings not linked")
            .setMessage(message).setPositiveButton("OK", null).show();
    }

    private void startWatching() {
        if (WatchService.running && !WatchService.recoveryBlocked) { showWatch(); return; }
        if (showInterruptionIfPresent()) return;
        if (Prefs.cameraLink(this)) {
            try {
                applyCameraLink();
            } catch (CameraLink.Failure e) {
                showCameraLinkError(e.getMessage());
                return;
            }
        }
        Prefs.save(this, settings);
        Intent i = new Intent(this, WatchService.class);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        showWatch();
    }

    // ---------- Watching ----------
    private void stopWatching() {
        stopService(new Intent(this, WatchService.class));
        showHome();
    }

    private void showWatch() {
        screen = WATCH;
        setContentView(R.layout.screen_watch);
        findViewById(R.id.view_photos).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openViewer(); }
        });
        findViewById(R.id.recovery).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showInterruptionIfPresent(); }
        });
        ((Button) findViewById(R.id.minimize)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { moveTaskToBack(true); }
        });
        ((Button) findViewById(R.id.stop)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { stopWatching(); }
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
            public void run() {
                View minimize = findViewById(R.id.minimize);
                if (screen == WATCH && minimize != null) minimize.requestFocus();
            }
        });
    }

    private void updateWatch() {
        if (screen != WATCH) return;
        ((TextView) findViewById(R.id.stock)).setText("Stock: " + Prefs.stock(this).name);
        ((TextView) findViewById(R.id.status)).setText(WatchService.status);
        findViewById(R.id.recovery).setVisibility(WatchService.recoveryBlocked ? View.VISIBLE : View.GONE);
        ((ProgressBar) findViewById(R.id.bar)).setProgress(WatchService.percent);
        ((TextView) findViewById(R.id.summary)).setText("Developed: " + WatchService.done
            + (WatchService.pendingCount > 0 ? "\nPending: " + WatchService.pendingCount : "")
            + (WatchService.last.length() > 0 ? "\nLast: " + WatchService.last : "")
            + (WatchService.lastError.length() > 0 ? "\n" + WatchService.lastError : "")
            + (WatchService.diagnostic.length() > 0 ? "\n" + WatchService.diagnostic : "")
            + (WatchService.info.length() > 0 ? "\n" + WatchService.info : ""));
    }

    // ---------- Manual: browse + progress ----------
    private static boolean isPhoto(File f) {
        String n = f.getName().toLowerCase();
        return !Pipeline.isOutputName(n) && (n.endsWith(".jpg") || n.endsWith(".jpeg"));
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

    private void showBrowse(final int position) {
        screen = BROWSE;
        setContentView(R.layout.screen_browse);
        String shown = dir.equals(root) ? "DCIM"
            : "DCIM" + dir.getAbsolutePath().substring(root.getAbsolutePath().length());
        ((TextView) findViewById(R.id.path)).setText(shown + "   (" + selected.size() + " selected)");
        browseEntries = listEntries();
        browseHasUp = !dir.equals(root);
        List<String> labels = new ArrayList<String>();
        if (browseHasUp) labels.add("[ .. ]");
        for (File f : browseEntries) {
            if (f.isDirectory()) labels.add("[DIR] " + f.getName());
            else labels.add((selected.contains(f) ? "[x] " : "[ ] ") + f.getName());
        }
        final ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(new ArrayAdapter<String>(this, R.layout.row, labels));
        list.setFocusable(true);
        list.setFocusableInTouchMode(true);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { activateBrowseItem(pos); }
        });
        browsePosition = Math.max(0, Math.min(position, Math.max(0, list.getCount() - 1)));
        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) { browsePosition = pos; }
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        Button next = (Button) findViewById(R.id.next);
        if (diagnosticSelection) next.setText("Test");
        Button back = (Button) findViewById(R.id.back);
        Button viewer = (Button) findViewById(R.id.view_photos);
        for (Button b : new Button[] { next, viewer, back }) {
            b.setFocusable(true);
            b.setFocusableInTouchMode(true);
        }
        next.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (selected.isEmpty()) Toast.makeText(MainActivity.this, "Select at least one photo", Toast.LENGTH_SHORT).show();
                else if (diagnosticSelection && decoderSelection && selected.size() != 1)
                    Toast.makeText(MainActivity.this, "Select exactly one photo for the decoder test", Toast.LENGTH_LONG).show();
                else if (diagnosticSelection) {
                    if (!showInterruptionIfPresent())
                        startDiagnostic(new ArrayList<File>(selected), stock, settings, false, decoderSelection);
                } else showProgress();
            }
        });
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { goBack(); }
        });
        viewer.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openViewer(); }
        });
        list.post(new Runnable() {
            public void run() {
                if (screen != BROWSE || findViewById(R.id.list) != list) return;
                list.requestFocus();
                if (list.getCount() > 0) list.setSelection(browsePosition);
            }
        });
    }

    /** Step within the focused column, wrapping at its ends. */
    private void browseStep(int d) {
        ListView list = (ListView) findViewById(R.id.list);
        if (list == null) return;
        if (!list.hasFocus()) { moveFocus(BROWSE_ACTIONS, d); return; }
        int count = list.getCount();
        if (count == 0) return;
        browsePosition = (Math.max(0, list.getSelectedItemPosition()) + d + count) % count;
        list.setSelection(browsePosition);
    }

    private void activateBrowseFocus() {
        ListView list = (ListView) findViewById(R.id.list);
        View focused = getCurrentFocus();
        if (focused instanceof Button) { focused.performClick(); return; }
        int p = list.getSelectedItemPosition();
        if (p >= 0 && p < list.getCount()) activateBrowseItem(p);
    }

    private void openViewer() {
        startActivity(new Intent(this, ViewerActivity.class));
    }

    private void activateBrowseItem(int position) {
        if (browseHasUp && position == 0) { dir = dir.getParentFile(); showBrowse(0); return; }
        int index = position - (browseHasUp ? 1 : 0);
        if (index < 0 || index >= browseEntries.size()) return;
        File f = browseEntries.get(index);
        if (f.isDirectory()) { dir = f; showBrowse(0); }
        else {
            if (selected.contains(f)) selected.remove(f); else selected.add(f);
            showBrowse(position);
        }
    }

    private void showProgress() {
        if (showInterruptionIfPresent()) return;
        manualIndex = 1;
        manualTotal = selected.size();
        manualPercent = 0;
        queue = new DevelopQueue(this, new ArrayList<File>(selected), getExternalCacheDir(),
            stock, settings, manualListener);
        showBusy();
        queue.start();
    }

    private void startDiagnostic(List<File> files, FilmStock selectedStock,
            DevelopSettings selectedSettings, boolean repeat) {
        startDiagnostic(files, selectedStock, selectedSettings, repeat, false);
    }

    private void startDiagnostic(List<File> files, FilmStock selectedStock,
            DevelopSettings selectedSettings, boolean repeat, boolean decoderOnly) {
        manualIndex = 0;
        manualTotal = decoderOnly ? 3 : files.size() * 2;
        manualPercent = 0;
        diagnosticQueue = new DiagnosticQueue(this, files, selectedStock, selectedSettings, repeat, decoderOnly, diagnosticListener);
        showBusy();
        diagnosticQueue.start();
    }

    private boolean showInterruptionIfPresent() {
        final android.content.SharedPreferences diagnostics = getSharedPreferences("processing-diagnostics", MODE_PRIVATE);
        final String previous = diagnostics.getString("active", "");
        if (previous.length() == 0) return false;
        activeDialog = new AlertDialog.Builder(this)
            .setTitle("Processing stopped for safety")
            .setMessage("An earlier attempt was interrupted. The cause is unknown. Please photograph this report before acknowledging it:\n\n"
                + previous + "\n\nAcknowledging stops watching without retrying. Pending photos remain; starting watching again may retry them.")
            .setPositiveButton("Acknowledge and stop", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface dialog, int which) {
                    if (isBusy()) return;
                    if (!diagnostics.edit().putString("last", previous).remove("active").commit()) {
                        Toast.makeText(MainActivity.this, "Could not save interruption report", Toast.LENGTH_LONG).show();
                        return;
                    }
                    stopService(new Intent(MainActivity.this, WatchService.class));
                    showHome();
                }
            })
            .setNegativeButton("Keep stopped", null)
            .show();
        return true;
    }
}
