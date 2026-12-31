package de.technofrikus.rahmen;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.drawable.ColorDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.text.format.Formatter;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.net.InetAddress;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.ToIntFunction;
import java.util.function.Supplier;

/** Startbildschirm: Diashow, Tasten und Menüs. */
public class MainActivity extends Activity {
    private static final String TAG = "Rahmen";
    private static final int FADE_MS = 1200;
    private static final int RETRY_MS = 5000;
    /** So lange bleibt ein überfälliges Bild nach dem Wecken oder einem Menü mindestens noch stehen. */
    private static final long OVERDUE_MS = 3000;
    /** Danach ist auch eine gleitende Helligkeitsänderung von Android zu Ende. */
    private static final long FADED_MS = 3000;
    /** So lange nach der Bootanimation ist die Beleuchtung sicher wieder freigegeben, siehe tools/bootlogo/rahmen.rc. */
    private static final long UNLOCKED_MS = 1000;
    /** Kachel „Album hinzufügen“ in der Albumauswahl. */
    private static final String ADD = "neu";
    private static final int QR_CELL = 16;
    private static final long QR_CLOSE_MS = 10 * 60_000L;
    /** Um diese Uhrzeit beginnt für den Rahmen ein neuer Tag. */
    private static final long DAY_START_MS = 4 * 3_600_000L;

    /** Passend zu Tilt.turn(). Das Display ist quer eingebaut. */
    private static final int[] ORIENTATIONS = {ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT};
    /** Feste Lagen zu den Auswahlwerten von Settings.Key.TURN ab 1. */
    private static final int[] FIXED_TURNS = {0, 3, 1};
    /** Schneller als alle 30 ms liefert der Treiber nicht. Für die Lage reichte weniger, fürs Klopfen nicht. */
    private static final int SENSOR_US = 20_000;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Deck<File> deck = new Deck<>(random);
    private final Runnable advance = () -> show(1);
    private final Runnable hideHint = () -> this.hint.setVisibility(View.GONE);
    private final Runnable closeQr = this::closeQr;
    private final Runnable applyBacklight = this::applyBacklight;
    private final Knock knock = new Knock();
    private final SensorEventListener sensorListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (tilt.feed(event.values[0], event.values[1], SystemClock.elapsedRealtime())) {
                knock.reset();
                Log.i(TAG, "Lage: " + tilt.turn());
                settings.setLastTurn(tilt.turn());
                applyTurn();
            }
            Knock.Gesture gesture = knock.feed(event.values[0], event.values[1],
                    event.values[2], event.timestamp / 1_000_000);
            if (!knock.summary().isEmpty()) {
                Log.i(TAG, "Klopfen: " + knock.summary() + ", " + gesture);
            }
            if (gesture != Knock.Gesture.NONE) {
                onKnock(gesture);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private HandlerThread loaderThread;
    private HandlerThread thumbThread;
    private Handler loader;
    private Handler thumbLoader;
    private Settings settings;
    private Tilt tilt;
    /** Größe des Bildschirms in der aktuellen Lage. */
    private final Point screen = new Point();
    private Library library;
    private Seen seen;
    private Thumbs thumbs;
    private Power power;
    private Backlight backlight;
    private Sync sync;
    private AlbumServer server;
    /** Nur im loader-Thread benutzen. */
    private Collage collage;

    private FrameLayout root;
    private ImageView front;
    private ImageView back;
    private TextView hint;
    private Clock clock;
    private View curtain;
    private Iris iris;
    private View qr;
    private Menu menu;
    private Overview picker;
    private Overview overview;

    /** Was gerade läuft, siehe Library. */
    private String view = Library.ALL;
    private List<String> pickerViews = new ArrayList<>();
    private String overviewView = Library.ALL;
    private List<File> overviewFiles = new ArrayList<>();
    private volatile int request;
    /** Plätze der gezeigten Fotos, passend zu shownFiles. */
    private List<String> shownPlaces = new ArrayList<>();
    private List<File> shownFiles = new ArrayList<>();
    private boolean paused;
    /** Deckkraft des Schwarz über allem, 0 bis 255. */
    private int shading;
    private boolean visible;
    /** Bereits sichtbare Zeit des aktuellen Bildes. */
    private final DisplayTime displayTime = new DisplayTime();
    /** Die Hilfs-App hat die Beleuchtung unter das gestellt, was Android kennt. */
    private boolean lowered;
    private boolean knockAvailable;
    private boolean wifiAdb;
    /** Zuletzt an die Hilfs-App gemeldete Startstufe. */
    private int remembered;
    private String day;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        loaderThread = new HandlerThread("loader");
        loaderThread.start();
        loader = new Handler(loaderThread.getLooper());
        loader.post(() -> collage = new Collage(new Faces(getApplicationContext())));
        thumbThread = new HandlerThread("vorschau", Process.THREAD_PRIORITY_BACKGROUND);
        thumbThread.start();
        thumbLoader = new Handler(thumbThread.getLooper());

        File folder = new File(Environment.getExternalStorageDirectory(), "Rahmen");
        folder.mkdirs();
        SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        settings = new Settings(prefs);
        wifiAdb = WifiAdb.isOn();
        settings.set(Settings.Key.ADB, wifiAdb ? 1 : 0);
        tilt = new Tilt(settings.lastTurn());
        library = new Library(folder, prefs);
        seen = new Seen(new File(getFilesDir(), "gezeigt.txt"), loader::post);
        thumbs = new Thumbs(getCacheDir());
        day = today();

        createViews();
        power = new Power(ui, settings, this::onPowerChanged, this::onTick);
        backlight = new Backlight(this, () -> {
            applyBrightness();
            backlight.rememberTurn(wantedTurn());
        });
        applySettings();
        rebuild();
        prepareThumbs();
        sync = new Sync(folder, () -> ui.post(this::contentChanged));
    }

    private void createViews() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        back = new ImageView(this);
        front = new ImageView(this);

        hint = new TextView(this);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(28);
        hint.setPadding(32, 16, 32, 16);
        hint.setBackgroundColor(0xB0000000);
        hint.setVisibility(View.GONE);
        FrameLayout.LayoutParams hintLp = wrap(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hintLp.bottomMargin = 60;

        clock = new Clock(this);
        FrameLayout.LayoutParams clockLp = wrap(Gravity.TOP | Gravity.END);
        clockLp.setMargins(0, 36, 36, 0);

        menu = new Menu(this);
        picker = new Overview(this, ui, loader, thumbs, index -> {
            String picked = pickerViews.get(index);
            if (picked.equals(ADD)) {
                openQr();
            } else {
                openAlbum(picked);
            }
        });
        overview = new Overview(this, ui, loader, thumbs, index -> {
            File file = overviewFiles.get(index);
            closeOverlays();
            if (!view.equals(overviewView)) {
                setView(overviewView);
            }
            deck.jumpTo(file);
            show(0);
        });
        curtain = new View(this);
        curtain.setBackgroundColor(Color.BLACK);
        curtain.setVisibility(View.GONE);

        // Die Reihenfolge bestimmt, was oben liegt
        FrameLayout photos = new FrameLayout(this);
        photos.addView(back);
        photos.addView(front);
        root.addView(photos);
        root.addView(clock, clockLp);
        root.addView(picker);
        root.addView(overview);
        root.addView(menu, wrap(Gravity.CENTER));
        root.addView(hint, hintLp);
        root.addView(curtain);
        setContentView(root);
        iris = new Iris(root, ui, this::applyTurn,
                () -> root.getWidth() == screen.x && root.getHeight() == screen.y, () -> ui.postDelayed(this::renewBacklight, UNLOCKED_MS));
        measureScreen();
    }

    // ---- Ausrichtung ----

    /** Dreht die Anzeige passend zur Lage oder zur festen Einstellung. Im Dunkeln erst beim Wecken. */
    private void applyTurn() {
        if (power.isAsleep()) {
            return;
        }
        int turn = wantedTurn();
        backlight.rememberTurn(turn);
        if (iris.isWaiting()) {
            screenChanged(); // gedreht wird nach der Bootanimation, das erste Bild soll trotzdem schon passen
        } else if (getRequestedOrientation() != ORIENTATIONS[turn]) {
            setRequestedOrientation(ORIENTATIONS[turn]);
        }
    }

    private int wantedTurn() {
        int fixed = settings.get(Settings.Key.TURN);
        return fixed == 0 ? tilt.turn() : FIXED_TURNS[fixed - 1];
    }

    private boolean measureScreen() {
        Point before = new Point(screen);
        getWindowManager().getDefaultDisplay().getRealSize(screen);
        boolean upright = wantedTurn() % 2 == 1;
        if (iris.isWaiting() && upright != screen.y > screen.x) {
            screen.set(screen.y, screen.x);
        }
        if (screen.equals(before)) {
            return false;
        }
        picker.arrange(screen.x, screen.y);
        overview.arrange(screen.x, screen.y);
        return true;
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        screenChanged();
    }

    private void screenChanged() {
        if (measureScreen()) {
            Log.i(TAG, "Bildschirm: " + screen.x + " x " + screen.y);
            deck.separate(); // dieselben Fotos passen jetzt vielleicht nicht mehr zusammen
            if (visible) {
                show(deck.current() == null ? 1 : 0);
            }
        }
    }

    private static FrameLayout.LayoutParams wrap(int gravity) {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, gravity);
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        power.key();
        SensorManager sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        knockAvailable = sensors.registerListener(sensorListener,
                sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SENSOR_US);
        applyBrightness();
        show(deck.current() == null ? 1 : 0);
    }

    @Override
    protected void onPause() {
        visible = false;
        ((SensorManager) getSystemService(SENSOR_SERVICE)).unregisterListener(sensorListener);
        knock.reset();
        schedule();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        closeQr();
        menu.close();
        sync.stop();
        power.stop();
        backlight.stop();
        ui.removeCallbacksAndMessages(null);
        loaderThread.quit();
        thumbThread.quit();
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

    // ---- Tasten ----

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        Log.i(TAG, "Taste " + KeyEvent.keyCodeToString(code) + " scan=" + event.getScanCode());
        boolean held = event.getRepeatCount() > 0;
        if (held && power.isAsleep()) {
            return true; // noch gedrückte Ein/Aus-Taste
        }
        if (power.key()) {
            return true; // hat nur geweckt
        }
        switch (code) {
            case KeyEvent.KEYCODE_F1: // Ein/Aus
                if (!held) {
                    power.switchOff();
                }
                return true;
            case KeyEvent.KEYCODE_F2: // übereinanderliegende Bilder
                if (!held) {
                    onAlbumKey();
                }
                return true;
            case KeyEvent.KEYCODE_F4: // Zahnrad
                if (!held) {
                    boolean open = !menu.isOpen() && qr == null;
                    closeOverlays();
                    if (open) {
                        openSettings();
                    }
                }
                return true;
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
                return super.onKeyDown(code, event);
            default:
        }
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        if (held && (ok || code == KeyEvent.KEYCODE_BACK)) {
            return true;
        }
        if (qr != null) {
            if (ok || code == KeyEvent.KEYCODE_BACK) {
                closeQr();
                openPicker(ADD);
            }
        } else if (menu.isOpen()) {
            menu.onKey(code);
        } else if (overview.isOpen()) {
            if (code == KeyEvent.KEYCODE_BACK) {
                overview.close();
                openPicker(overviewView);
            } else {
                overview.onKey(code);
            }
        } else if (picker.isOpen()) {
            if (code == KeyEvent.KEYCODE_BACK) {
                closeOverlays();
            } else {
                picker.onKey(code);
            }
        } else {
            onSlideshowKey(code, ok);
        }
        return true;
    }

    private void onKnock(Knock.Gesture gesture) {
        if (overlayOpen()) {
            return;
        }
        if (gesture == Knock.Gesture.POWER) {
            if (!power.key()) {
                power.switchOff();
            }
        } else if (!power.isAsleep()) {
            power.key();
            show(1);
        }
    }

    private void onSlideshowKey(int code, boolean ok) {
        if (ok) {
            openPhotoMenu();
            return;
        }
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                hint.setVisibility(View.GONE);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                show(1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                show(-1);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                change(Settings.Key.INTERVAL, code == KeyEvent.KEYCODE_DPAD_UP ? 1 : -1);
                hint(Settings.Key.INTERVAL.label + ": " + settings.text(Settings.Key.INTERVAL));
                break;
            default:
        }
    }

    /** Öffnet die Alben. Dort schaltet dieselbe Taste das markierte Album an oder aus. */
    private void onAlbumKey() {
        if (overview.isOpen()) {
            openPicker(overviewView);
        } else if (picker.isOpen()) {
            if (menu.isOpen()) {
                openPicker(pickerViews.get(picker.selected()));
            } else {
                toggleAlbum();
            }
        } else {
            closeOverlays();
            openPicker(view);
        }
    }

    // ---- Alben und Übersicht ----

    private void openPicker(String selected) {
        menu.close();
        overview.close();
        pickerViews = new ArrayList<>();
        pickerViews.add(Library.ALL);
        pickerViews.add(Library.FAVORITES);
        for (Library.Album album : library.albums()) {
            pickerViews.add(album.id);
        }
        if (!library.photos(Library.HIDDEN).isEmpty()) {
            pickerViews.add(Library.HIDDEN);
        }
        pickerViews.add(ADD);
        List<File> covers = new ArrayList<>();
        for (String id : pickerViews) {
            List<File> photos = id.equals(ADD) ? new ArrayList<>() : library.photos(id);
            covers.add(photos.isEmpty() ? null : photos.get(0));
        }
        picker.open("Alben", covers, pickerLabels(), pickerDimmed(), "Albumtaste: an / aus   |   OK: öffnen   |   Zurück: Diashow",
                Math.max(0, pickerViews.indexOf(selected)));
        clock.setVisibility(View.GONE);
        schedule();
    }

    private List<String> pickerLabels() {
        List<String> labels = new ArrayList<>();
        for (String id : pickerViews) {
            if (id.equals(ADD)) {
                labels.add("+ Album hinzufügen");
                continue;
            }
            String state = "";
            if (library.album(id) != null) {
                state = library.mode(id) == Library.SEASON ? (library.isActive(id) ? "Saison: an" : "Saison: aus")
                        : library.modeText(id);
                state = (library.isActive(id) ? "✓ " : "") + state + "  ·  ";
            }
            labels.add((id.equals(view) ? "▶ " : "") + library.title(id) + "\n"
                    + state + count(library.photos(id).size()));
        }
        return labels;
    }

    private List<Boolean> pickerDimmed() {
        List<Boolean> dimmed = new ArrayList<>();
        for (String id : pickerViews) {
            dimmed.add(library.album(id) != null && !library.isActive(id));
        }
        return dimmed;
    }

    /** Die Albumtaste schaltet das markierte Album an oder aus. */
    private void toggleAlbum() {
        String id = pickerViews.get(picker.selected());
        if (library.album(id) == null) {
            return;
        }
        library.toggle(id);
        albumsChanged();
        openPicker(id);
    }

    private void openOverview(String id) {
        List<File> photos = library.photos(id);
        if (photos.isEmpty()) {
            closeOverlays();
            hint("Keine Bilder in „" + library.title(id) + "“");
            return;
        }
        overviewView = id;
        overviewFiles = photos;
        menu.close();
        picker.close();
        overview.open("Alben  ›  " + library.title(id), photos, null, null, "OK: Bild zeigen   |   Zurück: Alben", Math.max(0, photos.indexOf(deck.current())));
        schedule();
    }

    private void closeOverlays() {
        closeQr();
        menu.close();
        picker.close();
        overview.close();
        applySettings();
    }

    // ---- Menüs ----

    private Menu.Row setting(Settings.Key key) {
        return Menu.Row.choice(() -> key.label, () -> settings.text(key), step -> change(key, step), null)
                .limited(step -> settings.canChange(key, step));
    }

    private void change(Settings.Key key, int step) {
        settings.set(key, settings.get(key) + step);
        if (key == Settings.Key.ORDER) {
            File current = deck.current();
            rebuild();
            if (current != null) {
                deck.jumpTo(current);
            }
        }
        if (key == Settings.Key.LAYOUT || key == Settings.Key.DAYS) {
            deck.separate();
            show(0);
        }
        applySettings();
    }

    private void openSettings() {
        openSettings(0);
    }

    /** selected: die markierte Zeile, damit man aus einem Untermenü dorthin zurückkommt, wo man war. */
    private void openSettings(int selected) {
        List<Menu.Row> rows = settingRows(Settings.Key.INTERVAL, Settings.Key.ORDER, Settings.Key.LAYOUT);
        rows.add(Menu.Row.submenu("Anzeige",
                () -> "tags " + settings.text(Settings.Key.BRIGHTNESS) + ", abends " + settings.text(Settings.Key.EVENING),
                () -> openGroup("Anzeige", 3, () -> library.title(view) + ": " + count(deck.size()),
                        settingRows(Settings.Key.BRIGHTNESS, Settings.Key.EVENING, Settings.Key.DAYS, Settings.Key.TURN,
                                Settings.Key.CLOCK))));
        rows.add(Menu.Row.submenu("Abschalten", this::offSummary,
                () -> openGroup("Abschalten", 4, power::sensorStatus,
                        settingRows(Settings.Key.IDLE, Settings.Key.NIGHT_FROM, Settings.Key.NIGHT_TO))));
        rows.add(Menu.Row.submenu("WLAN und Abgleich",
                () -> settings.isOn(Settings.Key.ADB) ? "WLAN-ADB an" : ip() == 0 ? "kein WLAN" : "verbunden",
                this::openNetwork));
        menu.open("Einstellungen", rows, () -> library.title(view) + ": " + count(deck.size()) + "   |   " + network()
                + "\n" + sync.status() + "\n" + power.sensorStatus()
                + "\n" + currentBrightness(), this::closeOverlays, selected);
        schedule();
    }

    private void openNetwork() {
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(Menu.Row.action(() -> "Jetzt mit iCloud abgleichen", sync::now));
        rows.add(Menu.Row.action(() -> "WLAN-Einstellungen …", () -> {
            closeOverlays();
            startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
        }));
        rows.add(setting(Settings.Key.ADB));
        openGroup("WLAN und Abgleich", 5, () -> network() + "\n" + sync.status(), rows);
    }

    /** Untermenü der Einstellungen; place: seine Zeile im Hauptmenü. */
    private void openGroup(String title, int place, Supplier<String> info, List<Menu.Row> rows) {
        menu.open("Einstellungen  ›  " + title, rows, info, () -> openSettings(place));
    }

    private List<Menu.Row> settingRows(Settings.Key... keys) {
        List<Menu.Row> rows = new ArrayList<>();
        for (Settings.Key key : keys) {
            rows.add(setting(key));
        }
        return rows;
    }

    private String offSummary() {
        String idle = settings.get(Settings.Key.IDLE) == 0 ? "" : settings.text(Settings.Key.IDLE);
        String night = settings.get(Settings.Key.NIGHT_FROM) == 0 ? "" : "nachts ab " + settings.text(Settings.Key.NIGHT_FROM);
        String both = idle + (idle.isEmpty() || night.isEmpty() ? "" : ", ") + night;
        return both.isEmpty() ? "nie" : both;
    }

    /** Tatsächlich vom Treiber gemeldete Beleuchtung, nicht der gewünschte Dämmerungswert. */
    private String currentBrightness() {
        String base = "/sys/class/backlight/backlight/";
        for (String file : new String[]{"actual_brightness", "brightness"}) {
            try (BufferedReader in = new BufferedReader(new FileReader(base + file))) {
                int level = Integer.parseInt(in.readLine().trim());
                if (level >= 0 && level <= 255) {
                    return "Bildschirmhelligkeit aktuell: " + Math.round(level * 100f / 255) + " %";
                }
            } catch (IOException | RuntimeException ignored) {
                // Manche Treiber bieten actual_brightness nicht an oder erlauben keinen Zugriff.
            }
        }
        return "Bildschirmhelligkeit aktuell: nicht verfügbar";
    }

    /** Menü zu einer Kachel der Albumauswahl. Favoriten und Ähnliches haben nichts einzustellen. */
    private void openAlbum(String id) {
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(Menu.Row.submenu("Bilder ansehen und auswählen", () -> "", () -> openOverview(id)));
        rows.add(Menu.Row.action(() -> id.equals(Library.ALL) ? "Diashow abspielen" : "Nur diese abspielen (bis 4 Uhr früh)",
                () -> play(id)));
        Library.Album album = library.album(id);
        if (album != null) {
            rows.add(Menu.Row.choice(() -> "In der Diashow", () -> library.modeText(id), step -> {
                library.changeMode(id, step);
                albumsChanged();
            }, null));
            rows.add(monthRow(id, "Saison von", true));
            rows.add(monthRow(id, "Saison bis", false));
        }
        if (album != null && !id.equals(Library.OWN)) {
            boolean[] asked = {false};
            rows.add(Menu.Row.action(() -> asked[0] ? "Wirklich entfernen? Noch einmal OK" : "Vom Rahmen entfernen", () -> {
                if (asked[0]) {
                    sync.remove(id);
                    closeOverlays();
                    hint("„" + album.title + "“ wird vom Rahmen entfernt");
                }
                asked[0] = true;
            }));
        }
        menu.open("Alben  ›  " + library.title(id), rows, () -> count(library.photos(id).size())
                + (album == null ? "" : id.startsWith(Library.NIXPLAY) ? ". Alte Nixplay-Bilder, nur auf dem Rahmen."
                : ". In iCloud ändert sich hier nichts."), () -> openPicker(id));
    }

    private void play(String id) {
        closeOverlays();
        if (library.photos(id).isEmpty()) {
            hint("Keine Bilder in „" + library.title(id) + "“");
            return;
        }
        setView(id);
        hint(library.title(id));
        show(1);
    }

    /** Ein Album kam dazu oder fiel weg: Wer Alben zusammenstellt, will danach auch die Mischung sehen. */
    private void albumsChanged() {
        if (view.equals(Library.ALL)) {
            refreshDeck();
        } else {
            setView(Library.ALL);
        }
    }

    private static String count(int photos) {
        return photos + (photos == 1 ? " Bild" : " Bilder");
    }

    private Menu.Row monthRow(String id, String label, boolean start) {
        return Menu.Row.choice(() -> label,
                () -> new DateFormatSymbols(Locale.GERMANY).getMonths()[library.month(id, start) - 1], step -> {
                    library.changeMonth(id, start, step);
                    albumsChanged();
                }, null);
    }

    private void openPhotoMenu() {
        if (shownFiles.isEmpty()) {
            return;
        }
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(Menu.Row.action(() -> paused ? "Weiter" : "Pause", () -> {
            paused = !paused;
            closeOverlays();
            hint(paused ? "Pause" : "Weiter");
        }));
        if (shownFiles.size() == 1) {
            addPhotoRows(rows, shownFiles.get(0));
            menu.open("Dieses Bild", rows, describe(shownFiles.get(0)), this::closeOverlays);
        } else {
            for (int i = 0; i < shownFiles.size(); i++) {
                File photo = shownFiles.get(i);
                String title = "Foto " + shownPlaces.get(i);
                rows.add(Menu.Row.submenu(title, () -> "", () -> {
                    List<Menu.Row> photoRows = new ArrayList<>();
                    addPhotoRows(photoRows, photo);
                    menu.open(title, photoRows, describe(photo), this::openPhotoMenu);
                }));
            }
            int count = shownFiles.size();
            menu.open("Diese Bilder", rows, () -> count + " Fotos", this::closeOverlays);
        }
        schedule();
    }

    private void addPhotoRows(List<Menu.Row> rows, File photo) {
        rows.add(Menu.Row.action(() -> library.isFavorite(photo) ? "Aus den Favoriten nehmen" : "Zu den Favoriten", () -> {
            library.toggleFavorite(photo);
            refreshDeck();
            closeOverlays();
            hint(library.isFavorite(photo) ? "Favorit" : "Kein Favorit mehr");
        }));
        rows.add(Menu.Row.action(() -> library.isHidden(photo) ? "Wieder einblenden" : "Auf dem Rahmen ausblenden", () -> {
            library.toggleHidden(photo);
            refreshDeck();
            closeOverlays();
            hint(library.isHidden(photo) ? "Ausgeblendet" : "Wieder eingeblendet");
            show(1);
        }));
    }

    private Supplier<String> describe(File photo) {
        return () -> library.describe(photo);
    }

    /** Zeigt den QR-Code zur Seite des Rahmens, auf der man einen Album-Link einfügt. */
    private void openQr() {
        closeOverlays();
        int ip = ip();
        boolean[][] code;
        try {
            if (ip == 0) {
                throw new IOException("kein WLAN");
            }
            server = new AlbumServer(InetAddress.getByAddress(new byte[] {
                    (byte) ip, (byte) (ip >> 8), (byte) (ip >> 16), (byte) (ip >> 24)}), sync::add);
            code = Qr.encode(server.url());
        } catch (IOException e) {
            Log.w(TAG, "Album-Seite: " + e);
            hint("Geht nicht: " + e.getMessage());
            return;
        }
        Bitmap small = Bitmap.createBitmap(Qr.SIZE + 8, Qr.SIZE + 8, Bitmap.Config.ARGB_8888);
        small.eraseColor(Color.WHITE);
        for (int y = 0; y < Qr.SIZE; y++) {
            for (int x = 0; x < Qr.SIZE; x++) {
                small.setPixel(x + 4, y + 4, code[y][x] ? Color.BLACK : Color.WHITE);
            }
        }
        int side = small.getWidth() * QR_CELL;
        ImageView image = new ImageView(this);
        image.setImageBitmap(Bitmap.createScaledBitmap(small, side, side, false));
        TextView text = new TextView(this);
        text.setTextColor(Color.WHITE);
        text.setTextSize(28);
        text.setGravity(Gravity.CENTER);
        text.setPadding(0, 24, 0, 0);
        text.setText("Mit der iPhone-Kamera scannen, im selben WLAN\n" + server.url() + "\nZurück: fertig");
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setBackgroundColor(0xF0181818);
        panel.setPadding(48, 48, 48, 36);
        panel.addView(image);
        panel.addView(text);
        qr = panel;
        root.addView(panel, root.indexOfChild(curtain), wrap(Gravity.CENTER));
        ui.postDelayed(closeQr, QR_CLOSE_MS);
        schedule();
    }

    private void closeQr() {
        ui.removeCallbacks(closeQr);
        if (server != null) {
            server.stop();
            server = null;
        }
        if (qr != null) {
            root.removeView(qr);
            qr = null;
            schedule();
        }
    }

    private int ip() {
        WifiInfo info = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).getConnectionInfo();
        return info == null ? 0 : info.getIpAddress();
    }

    private String network() {
        WifiInfo info = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).getConnectionInfo();
        if (info == null || info.getIpAddress() == 0) {
            return "kein WLAN";
        }
        return info.getSSID().replace("\"", "") + "   |   " + Formatter.formatIpAddress(info.getIpAddress());
    }

    // ---- Zustand ----

    private void onPowerChanged() {
        boolean asleep = power.isAsleep();
        curtain.setVisibility(asleep ? View.VISIBLE : View.GONE);
        if (asleep) {
            hint.setVisibility(View.GONE);
            closeOverlays();
            if (visible) {
                applyBacklight();
                // Android muss für Klopfen zum Einschalten weiter Sensorwerte liefern.
                if (!knockAvailable) {
                    backlight.display(false);
                }
            }
        } else {
            // Bewegung und Ende der Nachtruhe kommen auch bei pausierter Activity.
            backlight.display(true);
            applySettings();
        }
        schedule();
    }

    private void onTick() {
        applyBrightness();
        String now = today();
        if (!now.equals(day)) {
            Log.i(TAG, "Neuer Tag: " + now);
            day = now;
            if (view.equals(Library.ALL)) {
                refreshDeck();
                if (settings.get(Settings.Key.ORDER) == 0) {
                    deck.prefer(library.onThisDay(library.photos(view)));
                }
            } else {
                setView(Library.ALL);
            }
            if (settings.isDaily()) { // das neue Bild kommt morgens, nicht 24 Stunden nach dem letzten Tastendruck
                displayTime.due(settings.intervalMs(), SystemClock.elapsedRealtime());
                schedule();
            }
        }
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                .format(new Date(System.currentTimeMillis() - DAY_START_MS));
    }

    /** Nach dem Einschalten stimmt die Uhr noch nicht, bis dahin gilt die Helligkeit von vor dem Ausschalten. */
    private float brightness() {
        long now = System.currentTimeMillis();
        return now > Sync.CLOCK_VALID_MS ? settings.brightness(now) : settings.lastBrightness();
    }

    private void rememberBrightness() {
        int level = Math.max(1, Math.round(255 * brightness()));
        if (backlight.available() && level != remembered && System.currentTimeMillis() > Sync.CLOCK_VALID_MS) {
            remembered = level;
            settings.setLastBrightness(level / 255f);
            backlight.remember(level);
        }
    }

    private void applyBrightness() {
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        float brightness = brightness();
        float wanted = Math.max(brightness, Settings.MIN_BACKLIGHT);
        int shade = 0;
        if (backlight.available()) {
            if (power.isAsleep()) {
                wanted = attrs.screenBrightness; // jede Änderung würde das Licht wieder einschalten
            }
        } else if (power.isAsleep()) {
            wanted = Settings.MIN_BACKLIGHT;
        } else {
            // Ohne Hilfs-App wird unter dem Minimum der Beleuchtung stattdessen das Bild abgedunkelt
            shade = Math.round(255 * Daylight.shade(brightness, Settings.MIN_BACKLIGHT));
        }
        if (shade != shading) {
            shading = shade;
            root.setForeground(shade == 0 ? null : new ColorDrawable(shade << 24));
        }
        if (attrs.screenBrightness != wanted) {
            attrs.screenBrightness = wanted;
            getWindow().setAttributes(attrs);
        }
        rememberBrightness();
        applyBacklight();
        ui.removeCallbacks(applyBacklight);
        ui.postDelayed(applyBacklight, FADED_MS);
    }

    /** Stellt über die Hilfs-App ein, was Android nicht zulässt: ganz aus und unter 4 %. */
    private void applyBacklight() {
        if (!visible || !backlight.available()) {
            lowered = false; // Android oder die Hilfs-App stellt dann selbst eine sichtbare Helligkeit ein
            return;
        }
        float brightness = brightness();
        if (power.isAsleep()) {
            backlight.set(0);
            lowered = true;
        } else if (brightness < Settings.MIN_BACKLIGHT) {
            backlight.set(Math.max(1, Math.round(255 * brightness)));
            lowered = true;
        } else if (lowered) {
            // Android hält seinen Wert für unverändert und würde ihn nicht noch einmal setzen
            backlight.set(Math.round(255 * getWindow().getAttributes().screenBrightness));
            lowered = false;
        }
    }

    /** Während der Bootanimation gehen Änderungen verloren, Android hält sie aber für erledigt. */
    private void renewBacklight() {
        lowered = true;
        applyBacklight();
    }

    private void applySettings() {
        clock.setVisibility(settings.isOn(Settings.Key.CLOCK) && !overview.isOpen() && !picker.isOpen()
                ? View.VISIBLE : View.GONE);
        applyTurn();
        applyBrightness();
        boolean wanted = settings.isOn(Settings.Key.ADB);
        if (wifiAdb != wanted) {
            wifiAdb = wanted;
            loader.post(() -> WifiAdb.set(wanted));
        }
        schedule();
    }

    private void hint(String text) {
        hint.setText(text);
        hint.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideHint);
        ui.postDelayed(hideHint, 2500);
    }

    // ---- Diashow ----

    private void setView(String id) {
        view = id;
        rebuild();
    }

    /** Legt den Stapel neu. Was im laufenden Durchlauf schon zu sehen war, kommt erst wieder, wenn alle dran waren. */
    private void rebuild() {
        List<File> photos = library.photos(view);
        List<File> done = alreadySeen(photos);
        if (!done.isEmpty() && done.size() == photos.size()) {
            List<String> names = new ArrayList<>();
            for (File photo : photos) {
                names.add(photo.getName());
            }
            Log.i(TAG, "Neuer Durchlauf: " + names.size());
            seen.forget(names);
            done.clear();
        }
        List<File> rest = new ArrayList<>(photos);
        rest.removeAll(new HashSet<>(done));
        if (settings.get(Settings.Key.ORDER) == 1) {
            Collections.reverse(rest);
            deck.setSorted(done, rest);
        } else {
            deck.setShuffled(done, rest, library.onThisDay(rest));
        }
    }

    /** Die schon gezeigten unter photos, das letzte zuletzt. Ein einzeln gestartetes Album läuft immer ganz. */
    private List<File> alreadySeen(List<File> photos) {
        List<File> done = new ArrayList<>();
        if (view.equals(Library.ALL)) {
            Map<String, File> byName = new HashMap<>();
            for (File photo : photos) {
                byName.put(photo.getName(), photo);
            }
            for (String name : seen.names()) {
                if (byName.containsKey(name)) {
                    done.add(byName.get(name));
                }
            }
        }
        return done;
    }

    /** Übernimmt geänderte Alben und Markierungen in den laufenden Durchlauf. */
    private void refreshDeck() {
        if (library.photos(view).isEmpty() && !view.equals(Library.ALL)) {
            setView(Library.ALL);
            return;
        }
        if (settings.get(Settings.Key.ORDER) == 0) {
            List<File> photos = library.photos(view);
            deck.merge(photos, alreadySeen(photos));
            return;
        }
        File current = deck.current();
        rebuild();
        if (current != null) {
            deck.jumpTo(current);
        }
    }

    /** Nach einem Abgleich. */
    private void contentChanged() {
        library.reload();
        refreshDeck();
        prepareThumbs();
        if (picker.isOpen() && !menu.isOpen()) {
            openPicker(pickerViews.get(picker.selected()));
        }
    }

    private void prepareThumbs() {
        List<File> photos = library.everything();
        thumbLoader.removeCallbacksAndMessages(null);
        thumbLoader.post(() -> thumbs.prepare(photos));
    }

    private boolean overlayOpen() {
        return menu.isOpen() || picker.isOpen() || overview.isOpen() || qr != null;
    }

    private void schedule() {
        ui.removeCallbacks(advance);
        boolean active = visible && !paused && !power.isAsleep() && !overlayOpen();
        long now = SystemClock.elapsedRealtime();
        displayTime.running(active, now);
        if (active) {
            long left = displayTime.remaining(settings.intervalMs(), now);
            ui.postDelayed(advance, Math.max(OVERDUE_MS, left));
        }
    }

    /** Lädt die nächste (1), vorige (-1) oder aktuelle (0) Seite und blendet sie über. */
    private void show(int step) {
        ui.removeCallbacks(advance);
        if (deck.size() == 0 || step > 0 && deck.atEnd()) {
            library.reload();
            rebuild();
        }
        File file = deck.move(step);
        if (file == null) {
            hint(library.everything().isEmpty() ? "Noch keine Bilder: Albumtaste, Album hinzufügen"
                    : "Alle Alben sind ausgeschaltet: Albumtaste drücken");
            iris.open();
            if (visible) {
                ui.postDelayed(advance, RETRY_MS);
            }
            return;
        }
        int mode = settings.get(Settings.Key.LAYOUT);
        boolean exact = deck.isArranged();
        List<File> others = exact ? deck.shown().subList(1, deck.shown().size()) : deck.upcoming(Collage.LOOKAHEAD, near(file));
        List<File> past = exact ? new ArrayList<>() : deck.past(Collage.LOOKAHEAD, near(file));
        int id = ++request;
        int width = screen.x;
        int height = screen.y;
        loader.post(() -> {
            if (id != request) {
                return; // schon weitergeblättert
            }
            Collage.Result result = collage.create(file, others, past, exact, mode, width, height);
            ui.post(() -> {
                if (id != request) {
                    return;
                }
                if (result == null) {
                    Log.w(TAG, "Nicht lesbar: " + file.getName());
                    deck.remove(file);
                    seen.add(file.getName()); // sonst käme es am Ende des Durchlaufs immer wieder
                    ui.postDelayed(advance, deck.size() == 0 ? RETRY_MS : 200);
                    return;
                }
                StringBuilder names = new StringBuilder();
                for (File shown : result.files) {
                    names.append(shown.getName()).append(' ');
                }
                Log.i(TAG, "Bild " + names + "aus " + library.title(view) + ": " + deck.size());
                if (file.equals(deck.current())) { // der Abgleich kann es gerade entfernt haben
                    deck.group(result.files.subList(1, result.files.size()));
                }
                for (int i = result.files.size() - 1; i >= 0; i--) { // das Foto vom Stapel zuletzt
                    seen.add(result.files.get(i).getName());
                }
                boolean samePhotos = shownFiles.equals(result.files);
                shownFiles = result.files;
                shownPlaces = result.places;
                fadeTo(result.bitmap);
                if (step != 0 || !samePhotos) {
                    displayTime.reset(SystemClock.elapsedRealtime());
                }
                schedule();
                if (mode != Collage.WHOLE) {
                    List<File> next = deck.upcoming(1, photo -> 0);
                    if (!next.isEmpty()) {
                        prepareNext(deck.upcoming(Collage.LOOKAHEAD, near(next.get(0))), 0, id);
                    }
                }
            });
        });
    }

    /** Zeitlicher Abstand zu photo, negativ: zu weit weg für eine gemeinsame Collage. */
    private ToIntFunction<File> near(File photo) {
        long time = Days.time(photo.getName());
        int allowed = settings.daysApart();
        return other -> other.equals(photo) ? 0 : Days.distance(time, Days.time(other.getName()), allowed);
    }

    /** Ein Foto nach dem anderen, damit die Übersicht dazwischen ihre Bilder laden kann. */
    private void prepareNext(List<File> photos, int at, int id) {
        if (at < photos.size()) {
            loader.post(() -> {
                if (id == request) {
                    collage.prepare(photos.get(at));
                    prepareNext(photos, at + 1, id);
                }
            });
        }
    }

    private void fadeTo(Bitmap bitmap) {
        front.animate().cancel();
        ImageView old = front;
        front = back;
        back = old;
        front.setImageBitmap(bitmap);
        front.bringToFront();
        if (back.getDrawable() == null) { // das erste Bild kommt mit der Blende statt mit der Überblendung
            front.setAlpha(1f);
            iris.open();
            return;
        }
        front.setAlpha(0f);
        back.setAlpha(1f);
        front.animate().alpha(1f).setDuration(FADE_MS);
    }
}
