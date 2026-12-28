package de.technofrikus.rahmen;

import android.animation.Animator;
import android.graphics.Point;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.animation.AccelerateDecelerateInterpolator;

/**
 * Öffnet beim Start der App eine runde Blende auf das erste Bild, als Gegenstück zur Blende, mit der die
 * Bootanimation endet (tools/bootlogo). Wartet, bis diese zu Ende ist.
 */
final class Iris {
    private static final long OPEN_MS = 900;
    private static final long CHECK_MS = 50;
    /** Länger wartet die Blende nicht auf die Bootanimation. */
    private static final long WAIT_MS = 15_000;
    /** Auge der Ente, dort schließt sich die Blende der Bootanimation. Gemessen im Querformat 1920 x 1080. */
    private static final float X = 935 / 1920f;
    private static final float Y = 514 / 1080f;

    private final View content;
    private final Handler ui;
    private final Runnable onOpen;
    private boolean started;
    private long deadline;

    /**
     * Versteckt content bis zum Öffnen, solange ist nur der schwarze Fensterhintergrund zu sehen.
     * onOpen: Die Bootanimation ist zu Ende, das Bild erscheint.
     */
    Iris(View content, Handler ui, Runnable onOpen) {
        this.content = content;
        this.ui = ui;
        this.onOpen = onOpen;
        content.setVisibility(View.INVISIBLE);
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
        boolean ready = content.isAttachedToWindow() && content.getWidth() > 0 && !bootAnimationRuns();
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
        Point eye = eye(content.getDisplay(), width, height);
        float radius = (float) Math.hypot(Math.max(eye.x, width - eye.x), Math.max(eye.y, height - eye.y));
        Animator animator = ViewAnimationUtils.createCircularReveal(content, eye.x, eye.y, 0, radius);
        animator.setDuration(OPEN_MS);
        animator.setInterpolator(new AccelerateDecelerateInterpolator());
        content.setVisibility(View.VISIBLE);
        animator.start();
        onOpen.run();
        Log.i("Rahmen", "Blende öffnet sich");
    }

    /** Die Bootanimation läuft immer quer, die App vielleicht hochkant. */
    private static Point eye(Display display, int width, int height) {
        switch (display.getRotation()) {
            case Surface.ROTATION_90:
                return new Point(Math.round(Y * width), Math.round((1 - X) * height));
            case Surface.ROTATION_180:
                return new Point(Math.round((1 - X) * width), Math.round((1 - Y) * height));
            case Surface.ROTATION_270:
                return new Point(Math.round((1 - Y) * width), Math.round(X * height));
            default:
                return new Point(Math.round(X * width), Math.round(Y * height));
        }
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
