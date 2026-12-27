package de.technofrikus.rahmen;

import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * Schaltet ADB über WLAN. Eine normale App darf das nur, weil SELinux auf diesem Gerät permissive ist.
 * Nutzt bewusst service.* statt persist.*: Nach einem Neustart ist der Zugang wieder zu.
 */
final class WifiAdb {
    static final int PORT = 5555;
    private static final String PROPERTY = "service.adb.tcp.port";

    private WifiAdb() {}

    static boolean isOn() {
        return String.valueOf(PORT).equals(run("getprop", PROPERTY));
    }

    static void set(boolean on) {
        run("setprop", PROPERTY, on ? String.valueOf(PORT) : "0");
        run("setprop", "ctl.restart", "adbd");
        Log.i("Rahmen", "WLAN-ADB " + (isOn() ? "an" : "aus"));
    }

    private static String run(String... command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line = reader.readLine();
                process.waitFor();
                return line == null ? "" : line.trim();
            }
        } catch (IOException e) {
            Log.w("Rahmen", command[0] + " fehlgeschlagen", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return "";
    }
}
