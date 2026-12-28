package de.technofrikus.rahmen;

/** Prüft die Lageerkennung, Start mit app/test.sh. */
public final class TiltTest {
    public static void main(String[] args) {
        Tilt tilt = new Tilt(0);
        // Gemessen am 28.12.2026 auf dem Standfuß, quer
        require(!hold(tilt, -0.34, 8.85, 0) && tilt.turn() == 0, "quer bleibt quer");
        require(hold(tilt, 8.8, 0.3, 10_000) && tilt.turn() == 1, "hochkant");
        require(hold(tilt, -8.8, 0.3, 20_000) && tilt.turn() == 3, "hochkant andersherum");
        require(hold(tilt, 0.2, -8.8, 30_000) && tilt.turn() == 2, "auf dem Kopf");
        require(hold(tilt, 0, 8.8, 40_000) && tilt.turn() == 0, "wieder quer");
        require(!hold(tilt, 1, 1, 50_000) && tilt.turn() == 0, "flach liegend zählt nicht");
        require(!hold(tilt, 6.5, 6.5, 60_000) && tilt.turn() == 0, "schräg zählt nicht");
        require(!tilt.feed(8.8, 0, 70_000) && !tilt.feed(8.8, 0, 70_500) && !tilt.feed(0, 8.8, 70_900)
                && !tilt.feed(8.8, 0, 71_100) && tilt.turn() == 0, "kurzes Wackeln zählt nicht");
        System.out.println("Lageerkennung ok");
    }

    /** Hält eine Lage drei Sekunden. */
    private static boolean hold(Tilt tilt, double x, double y, long from) {
        boolean changed = false;
        for (long t = from; t <= from + 3000; t += 500) {
            changed |= tilt.feed(x, y, t);
        }
        return changed;
    }

    private static void require(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
