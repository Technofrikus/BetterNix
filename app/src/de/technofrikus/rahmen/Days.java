package de.technofrikus.rahmen;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Zeitlicher Abstand von Fotos nach ihren Dateinamen. Ohne Android-Klassen, Tests in app/test. */
final class Days {
    static final int UNKNOWN = Integer.MIN_VALUE;
    /** Als erlaubter Abstand: Das Datum spielt keine Rolle. */
    static final int ANY = -1;

    private static final Pattern DATE = Pattern.compile("(\\d{4})(\\d{2})(\\d{2})-\\d{6}_[0-9a-f]{16}(_r\\d+)?\\.jpg");

    private Days() {}

    /**
     * Fortlaufende Nummer des Aufnahmetags, UNKNOWN bei Fotos ohne Datum im Namen. In Weltzeit, bei uns beginnt der Tag
     * also um 1 oder 2 Uhr: Fotos kurz nach Mitternacht zählen noch zum Abend davor.
     */
    static int number(String name) {
        Matcher m = DATE.matcher(name);
        if (!m.matches()) {
            return UNKNOWN;
        }
        // Das Jahr beginnt hier im März, dann steht der Schalttag am Ende
        int month = (Integer.parseInt(m.group(2)) + 9) % 12;
        int year = Integer.parseInt(m.group(1)) - month / 10;
        return 365 * year + year / 4 - year / 100 + year / 400 + (month * 306 + 5) / 10 + Integer.parseInt(m.group(3));
    }

    /** Abstand zweier Tage, -1 wenn er größer als allowed oder unbekannt ist. Bei ANY immer 0. */
    static int distance(int day, int other, int allowed) {
        if (allowed == ANY) {
            return 0;
        }
        if (day == UNKNOWN || other == UNKNOWN) {
            return -1;
        }
        int distance = Math.abs(day - other);
        return distance <= allowed ? distance : -1;
    }
}
