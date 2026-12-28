package de.technofrikus.rahmen;

/**
 * Erkennt zweimal Klopfen aufs Gehäuse am Lagesensor. Ohne Android-Klassen, Tests in app/test.
 * Der Treiber liefert höchstens alle 30 ms einen Wert. Das reicht, weil der Rahmen nach jedem Schlag nachschwingt.
 */
final class Knock {
    /** So weit (m/s²) muss ein Wert vom vorigen abweichen. In Ruhe sind es höchstens 0,4. */
    private static final double MIN_JUMP = 1.5;
    /** So viel stärker als das Nachschwingen des vorigen Schlags muss ein neuer sein. */
    private static final double RISE = 1.2;
    /** So viel bleibt vom Nachschwingen von Messwert zu Messwert übrig. */
    private static final double DECAY = 0.75;
    private static final long MIN_GAP_MS = 120;
    /** Kommt so lange kein Schlag mehr, ist das Klopfen vorbei. */
    static final long QUIET_MS = 600;
    /** Durch das Nachschwingen sieht zweimal Klopfen manchmal wie dreimal aus. Mehr ist Hantieren am Rahmen. */
    private static final int MAX_HITS = 3;

    private double lastX;
    private double lastY;
    private double lastZ;
    private long lastTime = Long.MIN_VALUE;
    private double ringing;
    private int hits;
    private long lastHit;
    private double strongest;
    private String summary = "";

    /** Nimmt einen Messwert auf, now in ms. True, wenn gerade ein Doppelklopfen zu Ende ist. */
    boolean feed(double x, double y, double z, long now) {
        boolean first = lastTime == Long.MIN_VALUE || now - lastTime > QUIET_MS;
        double jump = first ? 0 : Math.sqrt(square(x - lastX) + square(y - lastY) + square(z - lastZ));
        lastX = x;
        lastY = y;
        lastZ = z;
        lastTime = now;
        summary = "";

        boolean knocked = false;
        if (hits > 0 && now - lastHit > QUIET_MS) {
            knocked = hits >= 2 && hits <= MAX_HITS;
            summary = hits + " Schläge, stärkster " + Math.round(strongest * 10) / 10.0;
            hits = 0;
            strongest = 0;
        }
        if (jump > MIN_JUMP && jump > RISE * ringing && (hits == 0 || now - lastHit >= MIN_GAP_MS)) {
            hits++;
            lastHit = now;
        }
        if (hits > 0) {
            strongest = Math.max(strongest, jump);
        }
        ringing = Math.max(jump, ringing * DECAY);
        return knocked;
    }

    /** Was gerade zu Ende ging, auch wenn es kein Doppelklopfen war. Sonst leer. */
    String summary() {
        return summary;
    }

    private static double square(double value) {
        return value * value;
    }
}
