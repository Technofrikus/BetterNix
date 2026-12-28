package de.technofrikus.rahmen;

import android.animation.Animator;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.animation.AccelerateDecelerateInterpolator;

import java.util.function.BooleanSupplier;

/**
 * Öffnet beim Start der App eine runde Blende auf das erste Bild, als Gegenstück zur Blende, mit der die
 * Bootanimation endet (tools/bootlogo). Wartet, bis diese zu Ende ist.
 */
final class Iris {
    private static final long OPEN_MS = 900;
    private static final long CHECK_MS = 50;
    /** Länger wartet die Blende nicht auf die Bootanimation. */
    private static final long WAIT_MS = 15_000;
    /** Auge der Ente, gemessen von der Bildmitte. Dort schließt sich die Blende der Bootanimation. */
    private static final int EYE_X = -25;
    private static final int EYE_Y = -26;

    private final View content;
    private final Handler ui;
    private final Runnable onOpen;
    private final Runnable onBootEnd;
    private final BooleanSupplier fits;
    private final long bootDeadline = SystemClock.elapsedRealtime() + WAIT_MS;
    private boolean waiting = bootAnimationRuns();
    private boolean started;
    private long deadline;

    /**
     * Versteckt content bis zum Öffnen, solange ist nur der schwarze Fensterhintergrund zu sehen.
     * onBootEnd: Die Bootanimation ist zu Ende, das Display darf sich drehen. Nur wenn sie beim Erzeugen noch lief.
     * fits: Das Display steht richtig herum. onOpen: Das Bild erscheint.
     */
    Iris(View content, Handler ui, Runnable onBootEnd, BooleanSupplier fits, Runnable onOpen) {
        this.content = content;
        this.ui = ui;
        this.onBootEnd = onBootEnd;
        this.fits = fits;
        this.onOpen = onOpen;
        content.setVisibility(View.INVISIBLE);
        if (waiting) {
            ui.postDelayed(this::checkBoot, CHECK_MS);
        }
    }

    /** Die Bootanimation läuft noch. Dreht sich das Display jetzt, verrutscht sie. */
    boolean isWaiting() {
        return waiting;
    }

    private void checkBoot() {
        if (bootAnimationRuns() && SystemClock.elapsedRealtime() < bootDeadline) {
            ui.postDelayed(this::checkBoot, CHECK_MS);
        } else {
            waiting = false;
            onBootEnd.run();
        }
    }

    /** Aufrufen, sobald es etwas zu sehen gibt. Wirkt nur beim ersten Mal. */
    void open() {
        if (!started) {
            started = true;
            deadline = SystemClock.elapsedRealtime() + WAIT_MS;
            check();
        }
    }

    private void check() {
        boolean ready = content.isAttachedToWindow() && !waiting && fits.getAsBoolean();
        if (ready) {
            reveal();
        } else if (SystemClock.elapsedRealtime() < deadline) {
            ui.postDelayed(this::check, CHECK_MS);
        } else {
            content.setVisibility(View.VISIBLE);
            onOpen.run();
        }
    }

    private void reveal() {
        int width = content.getWidth();
        int height = content.getHeight();
        int x = width / 2 + EYE_X;
        int y = height / 2 + EYE_Y;
        float radius = (float) Math.hypot(Math.max(x, width - x), Math.max(y, height - y));
        Animator animator = ViewAnimationUtils.createCircularReveal(content, x, y, 0, radius);
        animator.setDuration(OPEN_MS);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        content.setVisibility(View.VISIBLE);
        animator.start();
        onOpen.run();
        Log.i("Rahmen", "Blende öffnet sich");
    }

    private static boolean bootAnimationRuns() {
        try {
            return "running".equals(Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                    .invoke(null, "init.svc.rahmenanim"));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }
}
