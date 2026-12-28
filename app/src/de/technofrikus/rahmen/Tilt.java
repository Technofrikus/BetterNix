package de.technofrikus.rahmen;

/**
 * Bestimmt aus dem Lagesensor, wie der Rahmen steht: 0 quer, sonst Vierteldrehungen wie Surface.ROTATION_*.
 * Ohne Android-Klassen, Tests in app/test. Androids eigene Erkennung verwirft Neigungen unter -25 Grad, und
 * genau -25 meldet der Sensor hier schon, wenn der Rahmen auf seinem Standfuß steht. Die Neigung zählt deshalb nicht.
 */
final class Tilt {
    /** So viel Erdanziehung (von 9,8) muss in der Bildebene liegen, sonst liegt der Rahmen flach. */
    private static final double MIN_PULL = 5;
    /** So weit darf er schief stehen. Dazwischen bleibt es bei der bisherigen Lage. */
    private static final double MAX_SKEW = 30;
    /** So lange muss eine neue Lage anhalten. */
    static final long SETTLE_MS = 1000;

    private int turn;
    private int candidate;
    private long since;

    Tilt(int turn) {
        this.turn = turn;
        candidate = turn;
    }

    int turn() {
        return turn;
    }

    /** Nimmt einen Messwert auf. True, wenn sich die Lage geändert hat. */
    boolean feed(double x, double y, long now) {
        int seen = turnOf(x, y);
        if (seen < 0 || seen == turn) {
            candidate = turn;
            return false;
        }
        if (seen != candidate) {
            candidate = seen;
            since = now;
        }
        if (now - since < SETTLE_MS) {
            return false;
        }
        turn = seen;
        return true;
    }

    private static int turnOf(double x, double y) {
        if (Math.hypot(x, y) < MIN_PULL) {
            return -1;
        }
        // Die x-Achse zeigt hier andersherum als bei Android üblich, am Rahmen ausprobiert
        double quarters = Math.toDegrees(Math.atan2(x, y)) / 90;
        long nearest = Math.round(quarters);
        return Math.abs(quarters - nearest) * 90 > MAX_SKEW ? -1 : (int) Math.floorMod(nearest, 4L);
    }
}
