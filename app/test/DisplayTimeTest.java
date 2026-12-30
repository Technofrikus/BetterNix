package de.technofrikus.rahmen;

public final class DisplayTimeTest {
    private static void remaining(DisplayTime time, long now, long expected) {
        long actual = time.remaining(3600, now);
        if (actual != expected) {
            throw new AssertionError("Restzeit: " + actual + " statt " + expected);
        }
    }

    public static void main(String[] args) {
        DisplayTime time = new DisplayTime();
        time.reset(0);
        time.running(true, 0);
        time.running(false, 1200);
        remaining(time, 5000, 2400); // Dunkelheit zählt nicht
        time.running(true, 5000);
        remaining(time, 5900, 1500); // dasselbe Bild erneut laden setzt die Zeit nicht zurück
        time.running(false, 5900);
        time.running(false, 6500); // wiederholte Zustandsmeldungen zählen nicht
        time.running(true, 7000);
        remaining(time, 8500, 0);
        time.reset(8500); // neues Bild
        remaining(time, 8600, 3500);
        time.due(3600, 8600); // täglicher Wechsel um 4 Uhr
        remaining(time, 8600, 0);
        System.out.println("DisplayTime ok");
    }
}
