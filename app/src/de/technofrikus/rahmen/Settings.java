package de.technofrikus.rahmen;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Gespeicherte Einstellungen mit festen Auswahlwerten. */
final class Settings {
    /** Dunkler lässt Android die Hintergrundbeleuchtung nicht werden: 10 von 255. */
    static final float MIN_BACKLIGHT = 0.04f;

    private static final String[] BRIGHTNESS_TEXT =
            {"1 %", "2 %", "3 %", "5 %", "7 %", "10 %", "20 %", "35 %", "50 %", "75 %", "100 %"};
    /** Früheste Zeiten in Minuten, danach geht es in halben Stunden weiter. */
    private static final int NIGHT_FROM_FIRST = 18 * 60;
    private static final int NIGHT_TO_FIRST = 4 * 60;

    enum Key {
        INTERVAL("bildwechsel", "Bildwechsel", 1, "10 s", "20 s", "1 min", "5 min", "15 min", "1 Stunde", "6 Stunden",
                "1 Tag"),
        BRIGHTNESS("helligkeit_tags", "Helligkeit tags", 6, BRIGHTNESS_TEXT),
        EVENING("helligkeit_abends", "Helligkeit abends", 5, BRIGHTNESS_TEXT),
        IDLE("idle", "Aus ohne Bewegung", 2, "nie", "nach 5 min", "nach 15 min", "nach 30 min", "nach 60 min"),
        NIGHT_FROM("nachtruhe_ab", "Nachtruhe ab", 11, times("aus", NIGHT_FROM_FIRST, 17)),
        NIGHT_TO("nachtruhe_bis", "Nachtruhe bis", 4, times(null, NIGHT_TO_FIRST, 13)),
        ORDER("order", "Reihenfolge", 0, "Zufall", "nach Datum"),
        LAYOUT("layout", "Darstellung", 0, "mehrere Fotos", "einzeln, Vollbild", "einzeln, ganzes Foto"),
        DAYS("tagesabstand", "Zusammen zeigen", 0, "selber Tag", "± 1 Tag", "± 2 Tage", "± 3 Tage", "± 5 Tage",
                "± 7 Tage", "± 14 Tage", "± 30 Tage", "± 90 Tage", "± 1 Jahr", "Datum egal"),
        TURN("lage", "Ausrichtung", 0, "automatisch", "quer", "hochkant", "hochkant, andersherum"),
        CLOCK("clock", "Uhrzeit", 0, "Aus", "An"),
        ADB("adb", "WLAN-ADB (bis Neustart)", 0, "Aus", "An");

        final String name;
        final String label;
        private final int fallback;
        private final String[] options;

        Key(String name, String label, int fallback, String... options) {
            this.name = name;
            this.label = label;
            this.fallback = fallback;
            this.options = options;
        }
    }

    private static final int[] INTERVALS_S = {10, 20, 60, 300, 900, 3600, 6 * 3600, 24 * 3600};
    /** Bis Version 0.6: 5, 10, 20, 30, 60 und 300 Sekunden. */
    private static final int[] OLD_INTERVALS = {0, 0, 1, 1, 2, 3};
    private static final int[] BRIGHTNESS_PERCENT = {1, 2, 3, 5, 7, 10, 20, 35, 50, 75, 100};
    /** Diese Stufe (7 %) kam später dazu, ältere gespeicherte Werte ab hier rücken eins weiter. */
    private static final int ADDED_BRIGHTNESS = 4;
    private static final String BRIGHTNESS_MIGRATED = "helligkeit_mit_7";
    private static final int[] DAYS_APART = {0, 1, 2, 3, 5, 7, 14, 30, 90, 365, Days.ANY};
    private static final int[] IDLE_MIN = {0, 5, 15, 30, 60};
    /** Bis Version 0.5 gab es feste Paare zur Auswahl. */
    private static final int[][] OLD_NIGHTS = {null, {21, 6}, {22, 6}, {22, 7}, {23, 6}, {23, 7}, {24, 7}};

    private final SharedPreferences prefs;

    Settings(SharedPreferences prefs) {
        this.prefs = prefs;
        migrate();
    }

    private static String[] times(String first, int from, int count) {
        List<String> texts = new ArrayList<>();
        if (first != null) {
            texts.add(first);
        }
        for (int i = 0; i < count; i++) {
            int minute = (from + i * 30) % (24 * 60);
            texts.add(String.format(Locale.ROOT, "%d:%02d Uhr", minute / 60, minute % 60));
        }
        return texts.toArray(new String[0]);
    }

    /** Übernimmt Werte aus älteren Versionen, wo die Auswahllisten andere waren. */
    private void migrate() {
        SharedPreferences.Editor edit = prefs.edit();
        String[] renamed = {"brightness", "evening"};
        Key[] now = {Key.BRIGHTNESS, Key.EVENING};
        for (int i = 0; i < renamed.length; i++) {
            int old = -1;
            if (prefs.contains(renamed[i])) {
                old = prefs.getInt(renamed[i], 0) + 3;
                edit.remove(renamed[i]);
            } else if (prefs.contains(now[i].name) && !prefs.contains(BRIGHTNESS_MIGRATED)) {
                old = prefs.getInt(now[i].name, 0);
            }
            if (old >= 0) {
                edit.putInt(now[i].name, old >= ADDED_BRIGHTNESS ? old + 1 : old);
            }
        }
        edit.putBoolean(BRIGHTNESS_MIGRATED, true);
        if (prefs.contains("interval")) {
            int old = Math.max(0, Math.min(OLD_INTERVALS.length - 1, prefs.getInt("interval", 0)));
            edit.putInt(Key.INTERVAL.name, OLD_INTERVALS[old]).remove("interval");
        }
        if (prefs.contains("night")) {
            int[] night = OLD_NIGHTS[Math.max(0, Math.min(OLD_NIGHTS.length - 1, prefs.getInt("night", 0)))];
            edit.putInt(Key.NIGHT_FROM.name, night == null ? 0 : (night[0] * 60 - NIGHT_FROM_FIRST) / 30 + 1);
            if (night != null) {
                edit.putInt(Key.NIGHT_TO.name, (night[1] * 60 - NIGHT_TO_FIRST) / 30);
            }
            edit.remove("night");
        }
        edit.apply();
    }

    int get(Key key) {
        return clamp(key, prefs.getInt(key.name, key.fallback));
    }

    String text(Key key) {
        return key.options[get(key)];
    }

    void set(Key key, int value) {
        prefs.edit().putInt(key.name, clamp(key, value)).apply();
    }

    private static int clamp(Key key, int value) {
        return Math.max(0, Math.min(key.options.length - 1, value));
    }

    /** Die zuletzt gemessene Lage, damit der Rahmen nach einem Neustart gleich richtig herum beginnt. */
    int lastTurn() {
        return prefs.getInt("lage_zuletzt", 0);
    }

    void setLastTurn(int turn) {
        prefs.edit().putInt("lage_zuletzt", turn).apply();
    }

    boolean isOn(Key key) {
        return get(key) == 1;
    }

    /** Gibt es in dieser Richtung (-1 oder 1) noch einen Wert? */
    boolean canChange(Key key, int step) {
        return clamp(key, get(key) + step) != get(key);
    }

    boolean isDaily() {
        return intervalMs() >= 24 * 3_600_000L;
    }

    long intervalMs() {
        return INTERVALS_S[get(Key.INTERVAL)] * 1000L;
    }

    float lastBrightness() {
        return prefs.getFloat("letzte_helligkeit", 0.1f);
    }

    void setLastBrightness(float brightness) {
        prefs.edit().putFloat("letzte_helligkeit", brightness).apply();
    }

    /** Gewünschte Helligkeit von 0 bis 1 passend zum Sonnenstand, auch unter MIN_BACKLIGHT. */
    float brightness(long now) {
        return Daylight.brightness(now, BRIGHTNESS_PERCENT[get(Key.EVENING)] / 100f,
                BRIGHTNESS_PERCENT[get(Key.BRIGHTNESS)] / 100f);
    }

    /** So viele Tage dürfen Fotos einer Collage vom ersten entfernt sein, oder Days.ANY. */
    int daysApart() {
        return DAYS_APART[get(Key.DAYS)];
    }

    /** 0: nie. */
    long idleMs() {
        return IDLE_MIN[get(Key.IDLE)] * 60_000L;
    }

    /** minute: Minuten seit Mitternacht. */
    boolean isNight(int minute) {
        int from = get(Key.NIGHT_FROM);
        return from > 0 && Daylight.isBetween(minute, (NIGHT_FROM_FIRST + (from - 1) * 30) % (24 * 60),
                NIGHT_TO_FIRST + get(Key.NIGHT_TO) * 30);
    }
}
