package de.technofrikus.rahmen;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Einstellungsmenü: hoch/runter wählt eine Zeile, links/rechts ändert den gespeicherten Wert. */
final class Menu extends LinearLayout {
    private static final class Item {
        final String key;
        final String label;
        final int fallback;
        final String[] options;

        Item(String key, String label, int fallback, String... options) {
            this.key = key;
            this.label = label;
            this.fallback = fallback;
            this.options = options;
        }
    }

    static final String INTERVAL = "interval";
    static final String BRIGHTNESS = "brightness";
    static final String ORDER = "order";
    static final String CLOCK = "clock";
    static final String ADB = "adb";
    static final String WIFI = "wifi";

    static final int[] INTERVALS_S = {5, 10, 20, 30, 60, 300};
    static final int[] BRIGHTNESS_PERCENT = {5, 10, 20, 35, 50, 75, 100};

    private static final Item[] ITEMS = {
            new Item(INTERVAL, "Bildwechsel", 1, "5 s", "10 s", "20 s", "30 s", "1 min", "5 min"),
            new Item(BRIGHTNESS, "Helligkeit", 2, "5 %", "10 %", "20 %", "35 %", "50 %", "75 %", "100 %"),
            new Item(ORDER, "Reihenfolge", 0, "Zufall", "Dateiname"),
            new Item(CLOCK, "Uhrzeit", 0, "Aus", "An"),
            new Item(ADB, "WLAN-ADB (bis Neustart)", 0, "Aus", "An"),
            new Item(WIFI, "WLAN-Einstellungen", 0, "mit OK öffnen"),
    };

    private final SharedPreferences prefs;
    private final Runnable onChange;
    private final Runnable onWifi;
    private final TextView[] rows = new TextView[ITEMS.length];
    private final TextView footer;
    private int selected;

    Menu(Context context, SharedPreferences prefs, Runnable onChange, Runnable onWifi) {
        super(context);
        this.prefs = prefs;
        this.onChange = onChange;
        this.onWifi = onWifi;
        setOrientation(VERTICAL);
        setBackgroundColor(0xE0181818);
        setPadding(48, 36, 48, 36);
        addView(text(34, "Einstellungen"));
        for (int i = 0; i < ITEMS.length; i++) {
            rows[i] = text(28, "");
            addView(rows[i], new LayoutParams(760, LayoutParams.WRAP_CONTENT));
        }
        footer = text(20, "");
        footer.setTextColor(0xFFAAAAAA);
        addView(footer);
        setVisibility(GONE);
    }

    private TextView text(int size, String value) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        view.setPadding(24, 16, 24, 16);
        view.setGravity(Gravity.START);
        view.setText(value);
        return view;
    }

    int get(String key) {
        for (Item item : ITEMS) {
            if (item.key.equals(key)) {
                return get(item);
            }
        }
        throw new IllegalArgumentException(key);
    }

    private int get(Item item) {
        return Math.max(0, Math.min(item.options.length - 1, prefs.getInt(item.key, item.fallback)));
    }

    /** Ändert einen Wert um step und liefert "Name: Wert" für eine Einblendung. */
    String change(String key, int step) {
        for (Item item : ITEMS) {
            if (item.key.equals(key)) {
                int value = Math.max(0, Math.min(item.options.length - 1, get(item) + step));
                prefs.edit().putInt(key, value).apply();
                onChange.run();
                return item.label + ": " + item.options[value];
            }
        }
        throw new IllegalArgumentException(key);
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    void open(String info) {
        footer.setText(info);
        selected = 0;
        setVisibility(VISIBLE);
        bringToFront();
        refresh();
    }

    void close() {
        setVisibility(GONE);
    }

    void onKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                selected = Math.max(0, selected - 1);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                selected = Math.min(ITEMS.length - 1, selected + 1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                change(ITEMS[selected].key, -1);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                change(ITEMS[selected].key, 1);
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (ITEMS[selected].key.equals(WIFI)) {
                    onWifi.run();
                }
                break;
            default:
        }
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < ITEMS.length; i++) {
            boolean active = i == selected;
            String value = ITEMS[i].options[get(ITEMS[i])];
            rows[i].setText(ITEMS[i].label + ":  " + (active && ITEMS[i].options.length > 1 ? "◀  " + value + "  ▶" : value));
            rows[i].setTextColor(active ? Color.BLACK : Color.WHITE);
            rows[i].setBackgroundColor(active ? 0xFFFFB300 : Color.TRANSPARENT);
        }
    }
}
