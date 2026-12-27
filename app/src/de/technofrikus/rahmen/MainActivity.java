package de.technofrikus.rahmen;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.text.format.Formatter;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Startbildschirm: Diashow, Tasten und Menüs. */
public class MainActivity extends Activity {
    private static final String TAG = "Rahmen";
    private static final int FADE_MS = 1200;
    private static final int RETRY_MS = 5000;
    /** Wie oft eine Collage Fotos vom selben Tag bevorzugt. */
    private static final int SAME_DAY_PERCENT = 67;
    private static final int QR_CELL = 16;
    private static final long QR_CLOSE_MS = 10 * 60_000L;
    /** Um diese Uhrzeit beginnt für den Rahmen ein neuer Tag. */
    private static final long DAY_START_MS = 4 * 3_600_000L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Deck<File> deck = new Deck<>(random);
    private final Runnable advance = () -> show(1);
    private final Runnable hideHint = () -> this.hint.setVisibility(View.GONE);
    private final Runnable closeQr = this::closeQr;

    private HandlerThread loaderThread;
    private HandlerThread thumbThread;
    private Handler loader;
    private Handler thumbLoader;
    private Settings settings;
    private Library library;
    private Thumbs thumbs;
    private Power power;
    private Sync sync;
    private AlbumServer server;
    /** Nur im loader-Thread benutzen. */
    private Collage collage;

    private FrameLayout root;
    private ImageView front;
    private ImageView back;
    private TextView hint;
    private TextClock clock;
    private View curtain;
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
    private boolean visible;
    private boolean wifiAdb;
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
        library = new Library(folder, prefs);
        thumbs = new Thumbs(getCacheDir());
        day = today();

        createViews();
        power = new Power(ui, settings, this::onPowerChanged, this::onTick);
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

        clock = new TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(56);
        clock.setShadowLayer(12, 0, 0, Color.BLACK);
        FrameLayout.LayoutParams clockLp = wrap(Gravity.TOP | Gravity.END);
        clockLp.setMargins(0, 30, 50, 0);

        menu = new Menu(this);
        picker = new Overview(this, ui, loader, thumbs, index -> {
            String picked = pickerViews.get(index);
            closeOverlays();
            if (library.photos(picked).isEmpty()) {
                hint("Keine Bilder in „" + library.title(picked) + "“");
            } else {
                setView(picked);
                hint(library.title(picked));
                show(1);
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
        show(deck.current() == null ? 1 : 0);
    }

    @Override
    protected void onPause() {
        visible = false;
        ui.removeCallbacks(advance);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        closeQr();
        menu.close();
        sync.stop();
        power.stop();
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
                openAlbums();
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

    /** Erst die Alben, noch einmal: die Bilder des markierten Albums, noch einmal: zurück zur Diashow. */
    private void onAlbumKey() {
        if (overview.isOpen()) {
            closeOverlays();
        } else if (picker.isOpen()) {
            openOverview(pickerViews.get(picker.selected()));
        } else {
            closeOverlays();
            openPicker(view);
        }
    }

    // ---- Alben und Übersicht ----

    private void openPicker(String selected) {
        pickerViews = new ArrayList<>();
        pickerViews.add(Library.ALL);
        pickerViews.add(Library.FAVORITES);
        for (Library.Album album : library.albums()) {
            pickerViews.add(album.id);
        }
        if (!library.photos(Library.HIDDEN).isEmpty()) {
            pickerViews.add(Library.HIDDEN);
        }
        List<File> covers = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (String id : pickerViews) {
            List<File> photos = library.photos(id);
            covers.add(photos.isEmpty() ? null : photos.get(0));
            labels.add((id.equals(view) ? "▶ " : "") + library.title(id) + "\n"
                    + photos.size() + (photos.size() == 1 ? " Bild" : " Bilder"));
        }
        picker.open(covers, labels, Math.max(0, pickerViews.indexOf(selected)));
        clock.setVisibility(View.GONE);
        schedule();
    }

    private void openOverview(String id) {
        List<File> photos = library.photos(id);
        if (photos.isEmpty()) {
            hint("Keine Bilder in „" + library.title(id) + "“");
            return;
        }
        overviewView = id;
        overviewFiles = photos;
        picker.close();
        overview.open(photos, null, Math.max(0, photos.indexOf(deck.current())));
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
        return Menu.Row.choice(() -> key.label, () -> settings.text(key), step -> change(key, step), null);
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
        if (key == Settings.Key.LAYOUT) {
            deck.separate();
            show(0);
        }
        applySettings();
    }

    private void openSettings() {
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(Menu.Row.action(() -> "Alben …", this::openAlbums));
        rows.add(Menu.Row.action(() -> "Jetzt mit iCloud abgleichen", sync::now));
        for (Settings.Key key : Settings.Key.values()) {
            rows.add(setting(key));
        }
        rows.add(Menu.Row.action(() -> "WLAN-Einstellungen …", () -> {
            closeOverlays();
            startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
        }));
        menu.open("Einstellungen", rows, () -> library.title(view) + ": " + deck.size() + " Bilder   |   " + network()
                + "\n" + sync.status() + "\n" + power.sensorStatus(), this::closeOverlays);
        schedule();
    }

    private void openAlbums() {
        List<Menu.Row> rows = new ArrayList<>();
        for (Library.Album album : library.albums()) {
            rows.add(Menu.Row.choice(() -> album.title + " (" + album.photos.size() + ")",
                    () -> library.modeText(album.id), step -> {
                        library.changeMode(album.id, step);
                        refreshDeck();
                    }, () -> openAlbum(album)));
        }
        rows.add(Menu.Row.action(() -> "Album hinzufügen …", this::openQr));
        menu.open("Alben", rows, () -> "Links/Rechts: in „Alle“ zeigen, OK: mehr\n" + sync.status(), this::openSettings);
        schedule();
    }

    private void openAlbum(Library.Album album) {
        List<Menu.Row> rows = new ArrayList<>();
        rows.add(Menu.Row.choice(() -> "In „Alle“ zeigen", () -> library.modeText(album.id), step -> {
            library.changeMode(album.id, step);
            refreshDeck();
        }, null));
        rows.add(monthRow(album.id, "Saison von", true));
        rows.add(monthRow(album.id, "Saison bis", false));
        if (!album.id.equals(Library.OWN)) {
            boolean[] asked = {false};
            rows.add(Menu.Row.action(() -> asked[0] ? "Wirklich entfernen? Noch einmal OK" : "Vom Rahmen entfernen", () -> {
                if (asked[0]) {
                    sync.remove(album.id);
                    closeOverlays();
                    hint("„" + album.title + "“ wird vom Rahmen entfernt");
                }
                asked[0] = true;
            }));
        }
        menu.open(album.title, rows, () -> album.photos.size() + " Bilder. In iCloud ändert sich hier nichts.",
                this::openAlbums);
    }

    private Menu.Row monthRow(String id, String label, boolean start) {
        return Menu.Row.choice(() -> label,
                () -> new DateFormatSymbols(Locale.GERMANY).getMonths()[library.month(id, start) - 1], step -> {
                    library.changeMonth(id, start, step);
                    refreshDeck();
                }, null);
    }

    private void openPhotoMenu() {
        if (deck.current() == null || shownFiles.isEmpty()) {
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
                rows.add(Menu.Row.action(() -> title + " …", () -> {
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
        menu.close();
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
        } else {
            applySettings();
        }
    }

    private void onTick() {
        applyBrightness();
        String now = today();
        if (!now.equals(day)) {
            Log.i(TAG, "Neuer Tag: " + now);
            day = now;
            if (view.equals(Library.ALL)) {
                refreshDeck();
                sprinkleOnThisDay();
            } else {
                setView(Library.ALL);
            }
        }
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                .format(new Date(System.currentTimeMillis() - DAY_START_MS));
    }

    private void applyBrightness() {
        WindowManager.LayoutParams attrs = getWindow().getAttributes();
        float wanted = power.isAsleep() ? 0f : settings.brightness(System.currentTimeMillis());
        if (attrs.screenBrightness != wanted) {
            attrs.screenBrightness = wanted;
            getWindow().setAttributes(attrs);
        }
    }

    private void applySettings() {
        clock.setVisibility(settings.isOn(Settings.Key.CLOCK) && !overview.isOpen() && !picker.isOpen()
                ? View.VISIBLE : View.GONE);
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

    /** Beginnt einen neuen Durchlauf. */
    private void rebuild() {
        List<File> photos = library.photos(view);
        if (settings.get(Settings.Key.ORDER) == 1) {
            Collections.reverse(photos);
            deck.setSorted(photos);
        } else {
            deck.setShuffled(photos, library.recentlyAdded(photos));
            sprinkleOnThisDay();
        }
    }

    private void sprinkleOnThisDay() {
        if (settings.get(Settings.Key.ORDER) == 0) {
            deck.sprinkle(library.onThisDay(library.photos(view)));
        }
    }

    /** Übernimmt geänderte Alben und Markierungen in den laufenden Durchlauf. */
    private void refreshDeck() {
        if (library.photos(view).isEmpty() && !view.equals(Library.ALL)) {
            setView(Library.ALL);
            return;
        }
        if (settings.get(Settings.Key.ORDER) == 0) {
            deck.merge(library.photos(view));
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
        if (visible && !paused && !power.isAsleep() && !overlayOpen()) {
            ui.postDelayed(advance, settings.intervalMs());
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
            hint(library.everything().isEmpty() ? "Noch keine Bilder: Zahnrad, Alben, Album hinzufügen"
                    : "Alle Alben sind ausgeschaltet: Zahnrad, Alben");
            if (visible) {
                ui.postDelayed(advance, RETRY_MS);
            }
            return;
        }
        int mode = settings.get(Settings.Key.LAYOUT);
        boolean exact = deck.isArranged();
        List<File> others = exact ? deck.shown().subList(1, deck.shown().size()) : deck.upcoming(Collage.LOOKAHEAD,
                random.nextInt(100) < SAME_DAY_PERCENT ? sameDay(file) : photo -> false);
        int id = ++request;
        loader.post(() -> {
            if (id != request) {
                return; // schon weitergeblättert
            }
            Collage.Result result = collage.create(file, others, exact, mode, 1920, 1080);
            ui.post(() -> {
                if (id != request) {
                    return;
                }
                if (result == null) {
                    Log.w(TAG, "Nicht lesbar: " + file.getName());
                    deck.remove(file);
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
                shownFiles = result.files;
                shownPlaces = result.places;
                fadeTo(result.bitmap);
                schedule();
                if (mode != Collage.WHOLE) {
                    List<File> next = deck.upcoming(1, photo -> false);
                    if (!next.isEmpty()) {
                        prepareNext(deck.upcoming(Collage.LOOKAHEAD, sameDay(next.get(0))), 0, id);
                    }
                }
            });
        });
    }

    private static Predicate<File> sameDay(File photo) {
        String day = Library.day(photo);
        return other -> !day.isEmpty() && day.equals(Library.day(other));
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
        front.setAlpha(0f);
        front.bringToFront();
        back.setAlpha(1f);
        front.animate().alpha(1f).setDuration(FADE_MS);
    }
}
