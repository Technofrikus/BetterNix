package de.technofrikus.rahmen;

/**
 * Erkennt zweimal Klopfen aufs Gehäuse am Lagesensor. Ohne Android-Klassen, Tests in app/test.
 * Der Treiber liefert höchstens alle 30 ms einen Wert. Das reicht, weil der Rahmen nach jedem Schlag nachschwingt.
 */
final class Knock {
    enum Gesture { NONE, NEXT, POWER }

    /** So weit (m/s²) muss ein Wert vom vorigen abweichen. In Ruhe sind es höchstens 0,4. */
    private static final double MIN_JUMP = 0.95;
    private static final double MIN_SECOND_JUMP = 0.70;
    private static final double MAX_RINGING_FOR_WEAK_HIT = 0.65;
    /** So viel stärker als das Nachschwingen des vorigen Schlags muss ein neuer sein. */
    private static final double RISE = 1.2;
    /** So viel bleibt vom Nachschwingen von Messwert zu Messwert übrig. */
    private static final double DECAY = 0.75;
    private static final long MIN_GAP_MS = 120;
    private static final long MIN_WEAK_SECOND_GAP_MS = 180;
    private static final long MAX_FAST_GAP_MS = 350;
    private static final long MIN_SLOW_GAP_MS = 450;
    private static final long MAX_SLOW_GAP_MS = 1_200;
    private static final long HIT_WINDOW_MS = 150;
    private static final double MIN_FAST_STRENGTH_WITH_ECHO = 2.5;
    /** Kommt so lange kein Schlag mehr, ist das Klopfen vorbei. */
    static final long QUIET_MS = 600;
    /** Durch das Nachschwingen sieht zweimal Klopfen manchmal wie dreimal aus. Mehr ist Hantieren am Rahmen. */
    private static final int MAX_HITS = 3;

    private final double[] energy = new double[2];
    private double lastX;
    private double lastY;
    private double lastZ;
    private long lastTime = Long.MIN_VALUE;
    private double ringing;
    private int hits;
    private long doubleGap;
    private long lastHit;
    private double strongest;
    private String summary = "";

    /** Nimmt einen Messwert auf, now in ms. */
    Gesture feed(double x, double y, double z, long now) {
        if (lastTime != Long.MIN_VALUE && now - lastTime > QUIET_MS) {
            reset();
        }
        boolean first = lastTime == Long.MIN_VALUE;
        double change = first ? 0 : square(x - lastX) + square(y - lastY) + square(z - lastZ);
        double jump = Math.sqrt(change);
        lastX = x;
        lastY = y;
        lastZ = z;
        lastTime = now;
        summary = "";

        Gesture gesture = Gesture.NONE;
        long gap = now - lastHit;
        if (hits > 0 && gap > (hits == 1 ? MAX_SLOW_GAP_MS : QUIET_MS)) {
            gesture = classify();
            summary = hits + " Schläge, stärkster " + Math.round(strongest * 10) / 10.0;
            if (hits >= 2) {
                summary += ", Abstand " + doubleGap + " ms";
            }
            hits = 0;
            strongest = 0;
        }
        // Nur den zweiten Schlag empfindlicher erkennen, sobald der erste genügend abgeklungen ist.
        boolean weakSecondHit = hits == 1 && gap >= MIN_WEAK_SECOND_GAP_MS
                && (gap <= MAX_FAST_GAP_MS || gap >= MIN_SLOW_GAP_MS)
                && jump > MIN_SECOND_JUMP && ringing <= MAX_RINGING_FOR_WEAK_HIT;
        if ((jump > MIN_JUMP || weakSecondHit) && jump > RISE * ringing && (hits == 0 || gap >= MIN_GAP_MS)) {
            if (hits == 1) {
                doubleGap = gap;
            }
            if (hits < energy.length) {
                energy[hits] = 0;
            }
            hits++;
            lastHit = now;
        }
        if (hits > 0 && hits <= energy.length && now - lastHit < HIT_WINDOW_MS && jump >= 0.4) {
            energy[hits - 1] += change;
        }
        if (hits > 0) {
            strongest = Math.max(strongest, jump);
        }
        ringing = Math.max(jump, ringing * DECAY);
        return gesture;
    }

    void reset() {
        lastTime = Long.MIN_VALUE;
        ringing = 0;
        hits = 0;
        strongest = 0;
        summary = "";
    }

    private Gesture classify() {
        if (hits == 2 && doubleGap >= MIN_SLOW_GAP_MS) {
            return Gesture.POWER;
        }
        if (doubleGap <= MAX_FAST_GAP_MS
                && (hits == 2 || (hits == MAX_HITS && Math.min(energy[0], energy[1])
                        >= square(MIN_FAST_STRENGTH_WITH_ECHO)))) {
            return Gesture.NEXT;
        }
        return Gesture.NONE;
    }

    /** Was gerade zu Ende ging, auch wenn es kein Doppelklopfen war. Sonst leer. */
    String summary() {
        return summary;
    }

    private static double square(double value) {
        return value * value;
    }
}
