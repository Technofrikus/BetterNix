package de.technofrikus.rahmen;

import android.content.SharedPreferences;

/** Gespeicherte Einstellungen mit festen Auswahlwerten. */
final class Settings {
    enum Key {
        INTERVAL("interval", "Bildwechsel", 1, "5 s", "10 s", "20 s", "30 s", "1 min", "5 min"),
        BRIGHTNESS("brightness", "Helligkeit tags", 2, "5 %", "10 %", "20 %", "35 %", "50 %", "75 %", "100 %"),
        EVENING("evening", "Helligkeit abends", 1, "5 %", "10 %", "20 %", "35 %", "50 %", "75 %", "100 %"),
        IDLE("idle", "Aus ohne Bewegung", 2, "nie", "nach 5 min", "nach 15 min", "nach 30 min", "nach 60 min"),
        NIGHT("night", "Nachtruhe", 4, "aus", "21 bis 6 Uhr", "22 bis 6 Uhr", "22 bis 7 Uhr", "23 bis 6 Uhr",
                "23 bis 7 Uhr", "0 bis 7 Uhr"),
        ORDER("order", "Reihenfolge", 0, "Zufall", "nach Datum"),
        LAYOUT("layout", "Darstellung", 0, "mehrere Fotos", "einzeln, Vollbild", "einzeln, ganzes Foto"),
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

    private static final int[] INTERVALS_S = {5, 10, 20, 30, 60, 300};
    private static final int[] BRIGHTNESS_PERCENT = {5, 10, 20, 35, 50, 75, 100};
    private static final int[] IDLE_MIN = {0, 5, 15, 30, 60};
    private static final int[][] NIGHTS = {null, {21, 6}, {22, 6}, {22, 7}, {23, 6}, {23, 7}, {0, 7}};

    private final SharedPreferences prefs;

    Settings(SharedPreferences prefs) {
        this.prefs = prefs;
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

    boolean isOn(Key key) {
        return get(key) == 1;
    }

    long intervalMs() {
        return INTERVALS_S[get(Key.INTERVAL)] * 1000L;
    }

    /** Bildschirmhelligkeit von 0 bis 1 passend zum Sonnenstand. */
    float brightness(long now) {
        return Daylight.brightness(now, BRIGHTNESS_PERCENT[get(Key.EVENING)] / 100f,
                BRIGHTNESS_PERCENT[get(Key.BRIGHTNESS)] / 100f);
    }

    /** 0: nie. */
    long idleMs() {
        return IDLE_MIN[get(Key.IDLE)] * 60_000L;
    }

    boolean isNight(int hour) {
        int[] night = NIGHTS[get(Key.NIGHT)];
        return night != null && Daylight.isBetween(hour, night[0], night[1]);
    }
}
