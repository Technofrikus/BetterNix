package de.technofrikus.rahmen;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;

import org.json.JSONException;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Gleicht die iCloud-Alben aus Rahmen/alben.txt (ein Link pro Zeile) im Hintergrund nach
 * Rahmen/alben/&lt;Kennung&gt;/ ab. Gelöscht wird nur dort, und nur nach einer vollständigen, nicht leeren Liste.
 */
final class Sync {
    private static final String TAG = "Rahmen";
    private static final long INTERVAL_MS = 30 * 60_000L;
    private static final long RETRY_MS = 60_000L;
    private static final long CLOCK_RETRY_MS = 10_000L;
    /** Nach dem Einschalten steht die Uhr auf 2013, bis dahin scheitert jede sichere Verbindung. */
    private static final long CLOCK_VALID_MS = 1_780_000_000_000L;
    /** Download-Adressen gelten 15 Minuten, danach braucht es eine neue Liste. */
    private static final long LIST_VALID_MS = 12 * 60_000L;
    private static final long RESERVE_BYTES = 500L << 20;

    private final File links;
    private final File root;
    private final Runnable onChanged;
    private final HandlerThread thread = new HandlerThread("sync", Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler handler;
    private volatile boolean stopped;
    private volatile String status = "noch nicht abgeglichen";
    private int failures;

    /** onChanged läuft im Hintergrund-Thread. */
    Sync(File base, Runnable onChanged) {
        links = new File(base, "alben.txt");
        root = new File(base, "alben");
        this.onChanged = onChanged;
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(this::run);
    }

    String status() {
        return "iCloud: " + status;
    }

    void stop() {
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        thread.quit();
    }

    private void run() {
        long wait;
        if (System.currentTimeMillis() < CLOCK_VALID_MS) {
            status = "wartet auf die Uhrzeit";
            wait = CLOCK_RETRY_MS;
        } else if (syncAll()) {
            failures = 0;
            wait = INTERVAL_MS;
        } else {
            wait = Math.min(INTERVAL_MS, RETRY_MS << Math.min(failures++, 5));
        }
        if (!stopped) {
            handler.postDelayed(this::run, wait);
        }
    }

    private boolean syncAll() {
        List<ICloudAlbum> albums = new ArrayList<>();
        boolean allValid = true;
        try (BufferedReader in = new BufferedReader(new FileReader(links))) {
            for (String line; (line = in.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                ICloudAlbum album = ICloudAlbum.fromLink(line);
                if (album == null) {
                    allValid = false;
                } else {
                    albums.add(album);
                }
            }
        } catch (IOException e) {
            status = "keine Alben eingetragen";
            return false;
        }

        boolean changed = false;
        String error = allValid ? null : "ungültiger Link in alben.txt";
        int photos = 0;
        Set<String> known = new HashSet<>();
        for (ICloudAlbum album : albums) {
            known.add(album.id);
            File dir = new File(root, album.id);
            int before = signature(dir);
            try {
                sync(album, dir);
            } catch (IOException | JSONException | RuntimeException e) {
                error = e instanceof JSONException ? "unerwartete Antwort von Apple" : e.getMessage();
                Log.w(TAG, "Abgleich " + album.id + ": " + e);
            }
            changed |= signature(dir) != before;
            photos += names(dir).length;
        }
        // Alben, deren Link entfernt wurde. Bei Fehlern nicht: Es könnte auch ein Tippfehler im Link sein
        if (error == null && !albums.isEmpty()) {
            File[] dirs = root.listFiles(f -> f.isDirectory() && f.getName().matches("[0-9a-f]{12}"));
            for (File dir : dirs == null ? new File[0] : dirs) {
                if (!known.contains(dir.getName())) {
                    deleteExcept(dir, new HashSet<>());
                    dir.delete();
                    changed = true;
                }
            }
        }
        String time = new SimpleDateFormat("HH:mm", Locale.GERMANY).format(new Date());
        status = photos + (photos == 1 ? " Foto" : " Fotos") + ", " + time + (error == null ? "" : ", Fehler: " + error);
        Log.i(TAG, "Abgleich fertig: " + status);
        if (changed && !stopped) {
            onChanged.run();
        }
        return error == null;
    }

    private void sync(ICloudAlbum album, File dir) throws IOException, JSONException {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Ordner nicht anlegbar");
        }
        boolean again = true;
        while (again && !stopped) {
            long listed = System.nanoTime();
            List<ICloudAlbum.Item> items = album.list();
            if (items.isEmpty()) {
                Log.w(TAG, "Abgleich " + album.id + ": leere Liste, nichts gelöscht");
                return;
            }
            Set<String> wanted = new HashSet<>();
            for (ICloudAlbum.Item item : items) {
                wanted.add(item.fileName);
            }
            int deleted = deleteExcept(dir, wanted);
            int loaded = 0;
            again = false;
            for (ICloudAlbum.Item item : items) {
                File target = new File(dir, item.fileName);
                if (stopped) {
                    return;
                }
                if (target.exists()) {
                    continue;
                }
                if (dir.getUsableSpace() < RESERVE_BYTES) {
                    throw new IOException("Speicher voll");
                }
                if ((System.nanoTime() - listed) / 1_000_000 > LIST_VALID_MS) {
                    again = true;
                    break;
                }
                ICloudAlbum.download(item, target);
                loaded++;
            }
            Log.i(TAG, "Abgleich " + album.id + ": " + items.size() + " im Album, " + loaded + " geladen, "
                    + deleted + " gelöscht");
        }
    }

    private static int deleteExcept(File dir, Set<String> wanted) {
        int deleted = 0;
        for (String name : names(dir)) {
            if (!wanted.contains(name) && new File(dir, name).delete()) {
                deleted++;
            }
        }
        return deleted;
    }

    private static int signature(File dir) {
        int sum = 0;
        for (String name : names(dir)) {
            sum += name.hashCode();
        }
        return sum;
    }

    private static String[] names(File dir) {
        String[] names = dir.list((d, name) -> name.endsWith(".jpg"));
        return names == null ? new String[0] : names;
    }
}
