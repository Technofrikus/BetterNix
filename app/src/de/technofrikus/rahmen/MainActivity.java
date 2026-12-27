package de.technofrikus.rahmen;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.text.format.Formatter;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Startbildschirm und Diashow: zeigt alle Bilder aus /sdcard/Rahmen und den iCloud-Alben. */
public class MainActivity extends Activity {
    private static final String TAG = "Rahmen";
    private static final int FADE_MS = 1200;
    private static final int RETRY_MS = 5000;
    private static final Pattern IMAGE = Pattern.compile("(?i).+\\.(jpe?g|png|webp|gif|bmp)");

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<File> files = new ArrayList<>();
    private final Runnable advance = () -> show(1);
    private final Runnable hideHint = () -> this.hint.setVisibility(View.GONE);

    private HandlerThread loaderThread;
    private Handler loader;
    private FrameLayout photos;
    private ImageView front;
    private ImageView back;
    private TextView hint;
    private TextClock clock;
    private View curtain;
    private Menu menu;
    private Overview overview;
    private Sync sync;
    private boolean filesOutdated;
    private int index = -1;
    private volatile int request;
    private boolean paused;
    private boolean visible;
    private boolean standby;
    private boolean wifiAdb;
    private int order = -1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        back = new ImageView(this);
        front = new ImageView(this);

        hint = new TextView(this);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(28);
        hint.setPadding(32, 16, 32, 16);
        hint.setBackgroundColor(0xB0000000);
        hint.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = 60;
        loaderThread = new HandlerThread("loader");
        loaderThread.start();
        loader = new Handler(loaderThread.getLooper());

        clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(56);
        clock.setShadowLayer(12, 0, 0, Color.BLACK);
        FrameLayout.LayoutParams clockLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        clockLp.setMargins(0, 30, 50, 0);

        wifiAdb = WifiAdb.isOn();
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        prefs.edit().putInt(Menu.ADB, wifiAdb ? 1 : 0).apply();
        menu = new Menu(this, prefs, this::applySettings, () -> {
            closeOverlays();
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        overview = new Overview(this, ui, loader, picked -> {
            File file = files.get(picked);
            closeOverlays(); // kann die Liste ändern
            index = files.indexOf(file);
            show(index < 0 ? 1 : 0);
        });
        curtain = new View(this);
        curtain.setBackgroundColor(Color.BLACK);
        curtain.setVisibility(View.GONE);

        // Die Reihenfolge bestimmt, was oben liegt
        photos = new FrameLayout(this);
        photos.addView(back);
        photos.addView(front);
        root.addView(photos);
        root.addView(clock, clockLp);
        root.addView(overview);
        root.addView(menu, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        root.addView(hint, lp);
        root.addView(curtain);
        setContentView(root);
        applySettings();
        sync = new Sync(folder(), () -> ui.post(this::mergeFiles));
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        show(index < 0 ? 1 : 0);
    }

    @Override
    protected void onPause() {
        visible = false;
        ui.removeCallbacks(advance);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        sync.stop();
        ui.removeCallbacksAndMessages(null);
        loaderThread.quit();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        Log.i(TAG, "Taste " + KeyEvent.keyCodeToString(code) + " scan=" + event.getScanCode());
        boolean held = event.getRepeatCount() > 0;
        if (standby) {
            if (!held) {
                setStandby(false);
            }
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_F1: // Ein/Aus
                if (!held) {
                    setStandby(true);
                }
                return true;
            case KeyEvent.KEYCODE_F2: // übereinanderliegende Bilder
                if (!held) {
                    toggleOverview();
                }
                return true;
            case KeyEvent.KEYCODE_F4: // Zahnrad
                if (!held) {
                    toggleMenu();
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                closeOverlays();
                hint.setVisibility(View.GONE);
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return super.onKeyDown(code, event);
            default:
        }
        if (menu.isOpen()) {
            menu.onKey(code);
            return true;
        }
        if (overview.isOpen()) {
            overview.onKey(code);
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                show(1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                show(-1);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                hint(menu.change(Menu.INTERVAL, 1));
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                hint(menu.change(Menu.INTERVAL, -1));
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (!held) {
                    paused = !paused;
                    hint(paused ? "Pause" : "Weiter");
                    schedule();
                }
                break;
            default:
        }
        return true;
    }

    private void toggleMenu() {
        boolean open = !menu.isOpen();
        closeOverlays();
        if (open) {
            menu.open("Bild " + (index + 1) + " von " + files.size() + "   |   " + network()
                    + "\n" + sync.status());
            schedule();
        }
    }

    private String network() {
        WifiInfo info = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).getConnectionInfo();
        if (info == null || info.getIpAddress() == 0) {
            return "kein WLAN";
        }
        return info.getSSID().replace("\"", "") + "   |   " + Formatter.formatIpAddress(info.getIpAddress());
    }

    private void toggleOverview() {
        boolean open = !overview.isOpen();
        closeOverlays();
        if (open && !files.isEmpty()) {
            overview.open(files, index);
            clock.setVisibility(View.GONE);
            schedule();
        }
    }

    private void closeOverlays() {
        menu.close();
        overview.close();
        if (filesOutdated) {
            mergeFiles();
        }
        applySettings();
    }

    /** Schwarzes Bild und kleinste Beleuchtung; echtes Abschalten könnte die Fernbedienung nicht beenden. */
    private void setStandby(boolean on) {
        standby = on;
        curtain.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) {
            closeOverlays();
            hint.setVisibility(View.GONE);
        } else {
            applySettings();
        }
    }

    private void applySettings() {
        clock.setVisibility(menu.get(Menu.CLOCK) == 1 && !overview.isOpen() ? View.VISIBLE : View.GONE);
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        attrs.screenBrightness = standby ? 0f : Menu.BRIGHTNESS_PERCENT[menu.get(Menu.BRIGHTNESS)] / 100f;
        getWindow().setAttributes(attrs);
        boolean wanted = menu.get(Menu.ADB) == 1;
        if (wifiAdb != wanted) {
            wifiAdb = wanted;
            loader.post(() -> WifiAdb.set(wanted));
        }
        if (order != menu.get(Menu.ORDER)) {
            order = menu.get(Menu.ORDER);
            File current = index >= 0 && index < files.size() ? files.get(index) : null;
            sort();
            index = files.indexOf(current);
        }
        schedule();
    }

    private void sort() {
        if (order == 1) {
            Collections.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        } else {
            Collections.shuffle(files);
        }
    }

    private void hint(String text) {
        hint.setText(text);
        hint.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideHint);
        ui.postDelayed(hideHint, 2500);
    }

    private void schedule() {
        ui.removeCallbacks(advance);
        if (visible && !paused && !standby && !menu.isOpen() && !overview.isOpen()) {
            ui.postDelayed(advance, Menu.INTERVALS_S[menu.get(Menu.INTERVAL)] * 1000L);
        }
    }

    /** Lädt das Bild im Abstand step zum aktuellen und blendet es über. */
    private void show(int step) {
        ui.removeCallbacks(advance);
        if (files.isEmpty() || (step > 0 && index == files.size() - 1)) {
            rescan();
            if (step > 0) {
                index = -1;
            }
        }
        if (files.isEmpty()) {
            hint("Keine Bilder in /sdcard/Rahmen");
            index = -1;
            ui.postDelayed(advance, RETRY_MS);
            return;
        }
        index = Math.floorMod(index + step, files.size());
        File file = files.get(index);
        int id = ++request;
        loader.post(() -> {
            if (id != request) {
                return; // schon weitergeblättert
            }
            Bitmap bitmap = Photo.load(file, 1920, 1080);
            ui.post(() -> {
                if (id != request) {
                    return;
                }
                if (bitmap == null) {
                    Log.w(TAG, "Nicht lesbar: " + file.getName());
                    files.remove(file);
                    index--;
                    ui.postDelayed(advance, 200);
                    return;
                }
                Log.i(TAG, "Bild " + (index + 1) + "/" + files.size());
                fadeTo(bitmap);
                schedule();
            });
        });
    }

    private static File folder() {
        return new File(Environment.getExternalStorageDirectory(), "Rahmen");
    }

    private void rescan() {
        files.clear();
        files.addAll(scan());
        sort();
    }

    /** Eigene Bilder direkt im Ordner und die der iCloud-Alben, dasselbe Foto aus mehreren Alben nur einmal. */
    private static List<File> scan() {
        List<File> dirs = new ArrayList<>();
        dirs.add(folder());
        File[] albums = new File(folder(), "alben").listFiles(File::isDirectory);
        if (albums != null) {
            Collections.addAll(dirs, albums);
        }
        List<File> found = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (File dir : dirs) {
            File[] images = dir.listFiles(f -> IMAGE.matcher(f.getName()).matches() && f.isFile());
            for (File image : images == null ? new File[0] : images) {
                if (names.add(image.getName())) {
                    found.add(image);
                }
            }
        }
        return found;
    }

    /** Übernimmt Änderungen aus dem Abgleich in die laufende Diashow, neue Bilder kommen als nächste dran. */
    private void mergeFiles() {
        filesOutdated = overview.isOpen();
        if (filesOutdated || files.isEmpty()) {
            return; // nach dem Schließen, oder show() liest den Ordner ohnehin neu
        }
        Set<File> fresh = new HashSet<>(scan());
        List<File> kept = new ArrayList<>();
        int position = -1;
        for (int i = 0; i < files.size(); i++) {
            if (fresh.remove(files.get(i))) {
                kept.add(files.get(i));
                if (i <= index) {
                    position = kept.size() - 1;
                }
            }
        }
        File current = position < 0 ? null : kept.get(position);
        List<File> added = new ArrayList<>(fresh);
        Collections.shuffle(added);
        kept.addAll(position + 1, added);
        files.clear();
        files.addAll(kept);
        if (order == 1) {
            sort();
        }
        index = files.indexOf(current);
    }

    private void fadeTo(Bitmap bitmap) {
        front.animate().cancel();
        ImageView old = front;
        front = back;
        back = old;
        front.setImageBitmap(bitmap);
        front.setAlpha(0f);
        front.bringToFront();
        back.setAlpha(1f);
        front.animate().alpha(1f).setDuration(FADE_MS);
    }
}
