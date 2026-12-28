package de.technofrikus.rahmen;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Zeitlicher Abstand von Fotos nach ihren Dateinamen. Ohne Android-Klassen, Tests in app/test. */
final class Days {
    static final long UNKNOWN = Long.MIN_VALUE;
    /** Als erlaubter Abstand: Das Datum spielt keine Rolle. */
    static final int ANY = -1;

    private static final int DAY = 24 * 60 * 60;
    private static final int BURST = 60;
    private static final Pattern DATE = Pattern.compile(
            "(\\d{4})(\\d{2})(\\d{2})-(\\d{2})(\\d{2})(\\d{2})_[0-9a-f]{16}(_r\\d+)?\\.jpg");

    private Days() {}

    /**
     * Aufnahmezeit in fortlaufenden Sekunden, UNKNOWN bei Fotos ohne Datum im Namen. In Weltzeit, bei uns beginnt der
     * Tag also um 1 oder 2 Uhr: Fotos kurz nach Mitternacht zählen noch zum Abend davor.
     */
    static long time(String name) {
        Matcher m = DATE.matcher(name);
        if (!m.matches()) {
            return UNKNOWN;
        }
        // Das Jahr beginnt hier im März, dann steht der Schalttag am Ende
        int month = (Integer.parseInt(m.group(2)) + 9) % 12;
        int year = Integer.parseInt(m.group(1)) - month / 10;
        long day = 365 * year + year / 4 - year / 100 + year / 400 + (month * 306 + 5) / 10
                + Integer.parseInt(m.group(3));
        return day * DAY + Integer.parseInt(m.group(4)) * 3600 + Integer.parseInt(m.group(5)) * 60
                + Integer.parseInt(m.group(6));
    }

    /**
     * Abstand zweier Aufnahmezeiten in Sekunden, -1 wenn mehr als allowed Kalendertage dazwischenliegen oder eine
     * unbekannt ist. Fast gleichzeitige Fotos zählen einen Tag weiter weg. Bei ANY immer 0.
     */
    static int distance(long time, long other, int allowed) {
        if (allowed == ANY) {
            return 0;
        }
        if (time == UNKNOWN || other == UNKNOWN || Math.abs(time / DAY - other / DAY) > allowed) {
            return -1;
        }
        int distance = (int) Math.abs(time - other);
        return distance < BURST ? distance + DAY : distance;
    }

    /** Wahrscheinlich fast dasselbe Bild: weniger als eine Minute auseinander. */
    static boolean burst(long time, long other) {
        return time != UNKNOWN && other != UNKNOWN && Math.abs(time - other) < BURST;
    }
}
