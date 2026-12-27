package de.technofrikus.rahmen;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import java.io.FileDescriptor;
import java.io.InterruptedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Bewegungsmelder an /dev/motion0. Befehle aus der Nixplay-Bibliothek libgpio_jni.so:
 * 0x4702 einschalten, 0x4703 ausschalten, danach liefert Lesen ein Byte, ungleich 0 bei Bewegung.
 */
final class MotionSensor {
    private static final String TAG = "Rahmen";
    private static final String DEVICE = "/dev/motion0";
    private static final int POWER_ON = 0x4702;
    private static final int POWER_OFF = 0x4703;
    private static final int POLL_MS = 500;
    private static final int MAX_ERRORS = 5;

    private final Thread thread;
    private volatile String error;

    /** onMotion läuft im Hintergrund, bei anhaltender Bewegung bis zu zweimal pro Sekunde. */
    MotionSensor(Runnable onMotion) {
        thread = new Thread(() -> run(onMotion), "motion");
        thread.setDaemon(true);
        thread.start();
    }

    /** null, solange der Sensor lesbar ist. */
    String error() {
        return error;
    }

    void stop() {
        thread.interrupt();
    }

    private void run(Runnable onMotion) {
        int errors = 0;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    command(POWER_ON);
                    error = null;
                    Log.i(TAG, "Bewegungsmelder eingeschaltet");
                    poll(onMotion);
                } catch (ErrnoException | ReflectiveOperationException | InterruptedIOException e) {
                    if (Thread.currentThread().isInterrupted()) {
                        break;
                    }
                    error = String.valueOf(e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
                    Log.w(TAG, "Bewegungsmelder: " + e);
                    if (++errors >= MAX_ERRORS) {
                        return;
                    }
                    Thread.sleep(5000);
                }
            }
        } catch (InterruptedException e) {
            // stop()
        } finally {
            try {
                command(POWER_OFF);
            } catch (ErrnoException | ReflectiveOperationException e) {
                Log.w(TAG, "Bewegungsmelder aus: " + e);
            }
        }
    }

    private static void poll(Runnable onMotion) throws ErrnoException, InterruptedIOException, InterruptedException {
        byte[] value = new byte[1];
        while (true) {
            FileDescriptor fd = Os.open(DEVICE, OsConstants.O_RDONLY, 0);
            try {
                if (Os.read(fd, value, 0, 1) == 1 && value[0] != 0) {
                    onMotion.run();
                }
            } finally {
                Os.close(fd);
            }
            Thread.sleep(POLL_MS);
        }
    }

    /** ioctl ist in Android 7 vorhanden, aber nicht Teil der öffentlichen Schnittstelle. */
    private static void command(int request) throws ErrnoException, ReflectiveOperationException {
        Class<?> box = Class.forName("android.util.MutableInt");
        Constructor<?> create = box.getConstructor(int.class);
        Method ioctl = Os.class.getMethod("ioctlInt", FileDescriptor.class, int.class, box);
        FileDescriptor fd = Os.open(DEVICE, OsConstants.O_RDONLY, 0);
        try {
            ioctl.invoke(null, fd, request, create.newInstance(0));
        } finally {
            Os.close(fd);
        }
    }
}
