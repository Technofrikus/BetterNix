package de.technofrikus.rahmen;

/** Sammelt nur die Zeit, in der die Diashow sichtbar und nicht pausiert ist. */
final class DisplayTime {
    private long elapsed;
    private long since;
    private boolean running;

    void running(boolean active, long now) {
        if (running) {
            elapsed += now - since;
        }
        running = active;
        since = now;
    }

    void reset(long now) {
        elapsed = 0;
        since = now;
    }

    void due(long interval, long now) {
        elapsed = interval;
        since = now;
    }

    long remaining(long interval, long now) {
        return interval - elapsed - (running ? now - since : 0);
    }
}
