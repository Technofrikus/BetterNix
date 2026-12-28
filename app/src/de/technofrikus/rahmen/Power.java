package de.technofrikus.rahmen;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import java.util.Calendar;

/** Entscheidet, wann der Rahmen dunkel ist: von Hand, ohne Bewegung oder in der Nachtruhe. */
final class Power {
    private enum State { AWAKE, MANUAL, IDLE, NIGHT }

    private static final String TAG = "Rahmen";
    private static final long TICK_MS = 15_000;
    /** So lange bleibt der Rahmen in der Nachtruhe an, nachdem jemand eine Taste gedrückt hat. */
    private static final long NIGHT_USE_MS = 10 * 60_000L;

    private final Handler ui;
    private final Settings settings;
    private final Runnable onChange;
    private final Runnable onTick;
    private final Runnable tick = this::tick;
    private final MotionSensor sensor;
    private State state = State.AWAKE;
    private long lastKey = SystemClock.elapsedRealtime();
    private long lastActivity = lastKey;
    private long lastMotion;

    /** onChange: an oder aus hat gewechselt, onTick: regelmäßig. Beide im UI-Thread. */
    Power(Handler ui, Settings settings, Runnable onChange, Runnable onTick) {
        this.ui = ui;
        this.settings = settings;
        this.onChange = onChange;
        this.onTick = onTick;
        sensor = new MotionSensor(() -> ui.post(this::motion));
        ui.postDelayed(tick, TICK_MS);
    }

    void stop() {
        ui.removeCallbacks(tick);
        sensor.stop();
    }

    boolean isAsleep() {
        return state != State.AWAKE;
    }

    /** Jede Taste zählt als Nutzung. Liefert true, wenn sie nur geweckt hat. */
    boolean key() {
        lastKey = lastActivity = SystemClock.elapsedRealtime();
        boolean woken = isAsleep();
        become(State.AWAKE);
        return woken;
    }

    /** Ausschalten per Fernbedienung: bleibt aus, bis wieder jemand eine Taste drückt. */
    void switchOff() {
        become(State.MANUAL);
    }

    private void motion() {
        long now = SystemClock.elapsedRealtime();
        if (lastMotion == 0) {
            Log.i(TAG, "Erste Bewegung erkannt");
        }
        lastMotion = lastActivity = now;
        if (state == State.IDLE) {
            become(State.AWAKE);
        }
    }

    private void tick() {
        ui.postDelayed(tick, TICK_MS);
        long now = SystemClock.elapsedRealtime();
        Calendar time = Calendar.getInstance();
        boolean night = System.currentTimeMillis() > Sync.CLOCK_VALID_MS
                && settings.isNight(time.get(Calendar.HOUR_OF_DAY) * 60 + time.get(Calendar.MINUTE));
        // Ohne je erkannte Bewegung könnte der Sensor defekt sein, dann bleibt das Bild an
        boolean idle = settings.idleMs() > 0 && lastMotion > 0 && sensor.error() == null
                && now - lastActivity > settings.idleMs();
        if (state == State.AWAKE && night && now - lastKey > NIGHT_USE_MS) {
            become(State.NIGHT);
        } else if (state == State.AWAKE && !night && idle) {
            become(State.IDLE);
        } else if (state == State.NIGHT && !night) {
            lastActivity = now;
            become(State.AWAKE);
        } else if (state == State.IDLE && (night || sensor.error() != null || settings.idleMs() == 0)) {
            become(night ? State.NIGHT : State.AWAKE);
        }
        onTick.run();
    }

    private void become(State next) {
        if (state != next) {
            boolean before = isAsleep();
            Log.i(TAG, "Bildschirm: " + state + " -> " + next);
            state = next;
            if (before != isAsleep()) {
                onChange.run();
            }
        }
    }

    String sensorStatus() {
        if (sensor.error() != null) {
            return "Bewegungsmelder: Fehler, " + sensor.error();
        }
        if (lastMotion == 0) {
            return "Bewegungsmelder: noch keine Bewegung erkannt";
        }
        long seconds = (SystemClock.elapsedRealtime() - lastMotion) / 1000;
        return "Letzte Bewegung vor " + (seconds < 60 ? seconds + " s" : seconds / 60 + " min");
    }
}
