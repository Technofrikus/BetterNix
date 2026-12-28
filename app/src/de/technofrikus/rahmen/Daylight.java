package de.technofrikus.rahmen;

/** Sonnenstand und Nachtzeiten. Ohne Android-Klassen, Tests in app/test. */
final class Daylight {
    /** Mitte Deutschlands, genau genug für die Helligkeit. */
    private static final double LATITUDE = 51;
    private static final double LONGITUDE = 10;

    private Daylight() {}

    /** Höhe der Sonne über dem Horizont in Grad (Näherungsformel des US Naval Observatory). */
    static double sunElevation(long timeMs) {
        double d = timeMs / 86_400_000.0 - 10957.5;
        double g = Math.toRadians(357.529 + 0.98560028 * d);
        double lambda = Math.toRadians(280.459 + 0.98564736 * d + 1.915 * Math.sin(g) + 0.020 * Math.sin(2 * g));
        double tilt = Math.toRadians(23.439 - 0.00000036 * d);
        double rightAscension = Math.atan2(Math.cos(tilt) * Math.sin(lambda), Math.cos(lambda));
        double declination = Math.asin(Math.sin(tilt) * Math.sin(lambda));
        double siderealHours = 18.697374558 + 24.06570982441908 * d;
        double hourAngle = Math.toRadians(siderealHours * 15 + LONGITUDE) - rightAscension;
        double lat = Math.toRadians(LATITUDE);
        return Math.toDegrees(Math.asin(Math.sin(lat) * Math.sin(declination)
                + Math.cos(lat) * Math.cos(declination) * Math.cos(hourAngle)));
    }

    /** Gleitender Übergang während der Dämmerung. */
    static float brightness(long timeMs, float evening, float day) {
        double share = Math.max(0, Math.min(1, (sunElevation(timeMs) + 6) / 12));
        return (float) (evening + (day - evening) * share);
    }

    /**
     * Wie stark Schwarz über dem Bild liegen muss (0 bis 1), wenn die Hintergrundbeleuchtung nicht
     * dunkler als lowest werden kann. Der Exponent gleicht die Gammakurve des Bildschirms aus.
     */
    static float shade(float wanted, float lowest) {
        return wanted >= lowest ? 0 : (float) (1 - Math.pow(Math.max(0, wanted) / lowest, 1 / 2.2));
    }

    /** Uhrzeiten in derselben Einheit, auch über Mitternacht. */
    static boolean isBetween(int time, int from, int to) {
        return from <= to ? time >= from && time < to : time >= from || time < to;
    }

    /** Monate 1 bis 12, beide einschließlich, auch über den Jahreswechsel. */
    static boolean inSeason(int month, int from, int to) {
        return from <= to ? month >= from && month <= to : month >= from || month <= to;
    }
}
