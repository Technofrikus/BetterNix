package de.technofrikus.licht;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Arrays;

/**
 * Stellt die Hintergrundbeleuchtung auf 0 (ganz aus) bis 255 und merkt sich Stufe und Lage für den nächsten Start.
 * Kann bewusst nur das, denn der Dienst hat Systemrechte. Nachrichten: what = 1, arg1 = Stufe; what = 2, arg1 = Stufe
 * für den nächsten Start; what = 3, arg1 = Lage für den nächsten Start (0 bis 3 Vierteldrehungen);
 * what = 4, arg1 = Android-Display aus (0) oder an (1).
 */
public final class LightService extends Service {
    private static final String TAG = "Rahmen";
    private static final String CLIENT = "de.technofrikus.rahmen";
    private static final String FILE = "/sys/class/backlight/backlight/brightness";
    private static final int SET = 1;
    private static final int REMEMBER = 2;
    private static final int REMEMBER_TURN = 3;
    private static final int DISPLAY = 4;
    /** Liest /system/etc/init/rahmen.rc beim Einschalten. */
    private static final String PROPERTY = "persist.sys.rahmen.licht";
    /** Danach wählt /system/etc/init/bootanim.rc die Bootanimation aus. */
    private static final String TURN_PROPERTY = "persist.sys.rahmen.lage";
    /** Verschwindet die Rahmen-App, soll niemand vor einem dunklen Bildschirm stehen. */
    private static final int FALLBACK = 60;
    private static final int VISIBLE = 10;

    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message message) {
            String[] senders = getPackageManager().getPackagesForUid(message.sendingUid);
            if (senders == null || !Arrays.asList(senders).contains(CLIENT)) {
                return;
            }
            if (message.what == SET) {
                set(Math.max(0, Math.min(255, message.arg1)));
            } else if (message.what == REMEMBER) {
                remember(Math.max(1, Math.min(255, message.arg1)));
            } else if (message.what == REMEMBER_TURN) {
                rememberTurn(message.arg1 & 3);
            } else if (message.what == DISPLAY) {
                display(message.arg1 == 1);
            }
        }
    });

    @Override
    public IBinder onBind(Intent intent) {
        return messenger.getBinder();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (current() < VISIBLE) {
            set(FALLBACK);
        }
        return false;
    }

    /** Für die Zeit vor dem Start der Rahmen-App: erst gilt die Property, dann Androids eigene Helligkeit. */
    private void remember(int level) {
        try {
            setProperty(PROPERTY, level);
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, Math.max(VISIBLE, level));
            Log.i(TAG, "Beleuchtung beim Start: " + level);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Startbeleuchtung nicht gespeichert: " + e);
        }
    }

    private static void rememberTurn(int turn) {
        try {
            setProperty(TURN_PROPERTY, turn);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Lage nicht gespeichert: " + e);
        }
    }

    private static void setProperty(String name, int value) throws ReflectiveOperationException {
        Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class)
                .invoke(null, name, String.valueOf(value));
    }

    /** Versteckte System-API des Rahmens (Android 7.1). Bei Fehler bleibt die bisherige Abdunklung. */
    private void display(boolean on) {
        PowerManager power = getSystemService(PowerManager.class);
        try {
            if (power.isInteractive() != on) {
                PowerManager.class.getMethod(on ? "wakeUp" : "goToSleep", long.class)
                        .invoke(power, SystemClock.uptimeMillis());
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Display nicht schaltbar: " + e);
        }
    }

    private static int current() {
        try (BufferedReader in = new BufferedReader(new FileReader(FILE))) {
            return Integer.parseInt(in.readLine().trim());
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Beleuchtung nicht lesbar: " + e);
            return -1;
        }
    }

    private static void set(int level) {
        if (current() == level) {
            return;
        }
        try (FileWriter out = new FileWriter(FILE)) {
            out.write(String.valueOf(level));
            Log.i(TAG, "Beleuchtung: " + level);
        } catch (IOException e) {
            Log.w(TAG, "Beleuchtung nicht änderbar: " + e);
        }
    }
}
