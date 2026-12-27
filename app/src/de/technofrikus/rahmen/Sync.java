package de.technofrikus.rahmen;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.util.Log;

import org.json.JSONException;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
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
    /** Titel und Hinzufüge-Daten je Album, siehe Library. */
    static final String INDEX = "fotos.txt";
    /** Nach dem Einschalten steht die Uhr auf 2013, bis dahin scheitert jede sichere Verbindung. */
    static final long CLOCK_VALID_MS = 1_780_000_000_000L;

    private static final String TAG = "Rahmen";
    private static final long INTERVAL_MS = 30 * 60_000L;
    private static final long RETRY_MS = 60_000L;
    private static final long CLOCK_RETRY_MS = 10_000L;
    /** Download-Adressen gelten 15 Minuten, danach braucht es eine neue Liste. */
    private static final long LIST_VALID_MS = 12 * 60_000L;
    private static final long RESERVE_BYTES = 500L << 20;

    private final File links;
    private final File root;
    private final Runnable onChanged;
    private final Runnable run = this::run;
    private final HandlerThread thread = new HandlerThread("sync", Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler handler;
    private volatile boolean stopped;
    private volatile String status = "noch nicht abgeglichen";
    private int failures;

    /** onChanged läuft im Hintergrund-Thread, auch wenn sich nur Titel oder Daten geändert haben. */
    Sync(File base, Runnable onChanged) {
        links = new File(base, "alben.txt");
        root = new File(base, "alben");
        this.onChanged = onChanged;
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(run);
    }

    String status() {
        return "iCloud: " + status;
    }

    /** Gleicht sofort ab, oder gleich im Anschluss, falls gerade ein Abgleich läuft. */
    void now() {
        handler.removeCallbacks(run);
        handler.post(run);
    }

    void stop() {
        stopped = true;
        handler.removeCallbacksAndMessages(null);
        thread.quit();
    }

    /** Nimmt den ersten Album-Link aus dem Text auf und liefert eine Meldung. Braucht Netz, nicht im UI-Thread. */
    String add(String text) {
        for (String word : text.split("\\s+")) {
            ICloudAlbum album = ICloudAlbum.fromLink(word);
            if (album == null) {
                continue;
            }
            try {
                album.resolve();
                synchronized (links) {
                    List<String> lines = readLinks();
                    for (String line : lines) {
                        ICloudAlbum known = ICloudAlbum.fromLink(line);
                        if (known != null && known.id.equals(album.id)) {
                            return "„" + album.title() + "“ ist schon auf dem Rahmen.";
                        }
                    }
                    lines.add(word);
                    write(links, lines);
                }
            } catch (IOException | JSONException e) {
                Log.w(TAG, "Album hinzufügen: " + e);
                return "Das Album ließ sich nicht öffnen. Darf jeder mit dem Link beitreten? (" + e.getMessage() + ")";
            }
            now();
            return "„" + album.title() + "“ ist hinzugefügt, die Fotos werden jetzt geladen.";
        }
        return "Das ist kein Link zu einem geteilten iCloud-Album.";
    }

    /** Nimmt ein Album samt Fotos vom Rahmen, in iCloud bleibt es unverändert. */
    void remove(String id) {
        handler.post(() -> {
            try {
                synchronized (links) {
                    List<String> lines = readLinks();
                    lines.removeIf(line -> {
                        ICloudAlbum album = ICloudAlbum.fromLink(line);
                        return album != null && album.id.equals(id);
                    });
                    write(links, lines);
                }
                delete(new File(root, id));
            } catch (IOException e) {
                Log.w(TAG, "Album entfernen: " + e);
            }
            onChanged.run();
        });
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
            handler.removeCallbacks(run);
            handler.postDelayed(run, wait);
        }
    }

    private boolean syncAll() {
        List<ICloudAlbum> albums = new ArrayList<>();
        boolean allValid = true;
        status = "gleicht ab …";
        try {
            synchronized (links) {
                for (String line : readLinks()) {
                    ICloudAlbum album = ICloudAlbum.fromLink(line);
                    if (album != null) {
                        albums.add(album);
                    } else if (!line.startsWith("#")) {
                        allValid = false;
                    }
                }
            }
        } catch (IOException e) {
            status = "alben.txt nicht lesbar";
            return false;
        }
        if (albums.isEmpty() && allValid) {
            status = "noch kein Album";
            return true;
        }

        boolean changed = false;
        String error = allValid ? null : "ungültiger Link in alben.txt";
        int photos = 0;
        Set<String> known = new HashSet<>();
        for (ICloudAlbum album : albums) {
            known.add(album.id);
            File dir = new File(root, album.id);
            long before = signature(dir);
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
                    delete(dir);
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
        boolean again = true;
        while (again && !stopped) {
            long listed = System.nanoTime();
            List<ICloudAlbum.Item> items = album.list();
            if (items.isEmpty()) {
                Log.w(TAG, "Abgleich " + album.id + ": leere Liste, nichts gelöscht");
                return;
            }
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IOException("Ordner nicht anlegbar");
            }
            Set<String> wanted = new HashSet<>();
            List<String> index = new ArrayList<>();
            index.add(album.title());
            for (ICloudAlbum.Item item : items) {
                wanted.add(item.fileName);
                index.add(item.fileName + "\t" + item.added);
            }
            int deleted = deleteExcept(dir, wanted);
            write(new File(dir, INDEX), index);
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
                status = "lädt „" + album.title() + "“, " + names(dir).length + " von " + wanted.size();
            }
            Log.i(TAG, "Abgleich " + album.id + ": " + items.size() + " im Album, " + loaded + " geladen, "
                    + deleted + " gelöscht");
        }
    }

    private List<String> readLinks() throws IOException {
        List<String> lines = new ArrayList<>();
        if (links.exists()) {
            try (BufferedReader in = new BufferedReader(new FileReader(links))) {
                for (String line; (line = in.readLine()) != null; ) {
                    if (!line.trim().isEmpty()) {
                        lines.add(line.trim());
                    }
                }
            }
        }
        return lines;
    }

    /** Erst vollständig schreiben, dann umbenennen: Ein Stromausfall darf keine Links kosten. */
    private static void write(File file, List<String> lines) throws IOException {
        File part = new File(file.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(part);
             Writer writer = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            for (String line : lines) {
                writer.write(line + "\n");
            }
            writer.flush();
            out.getFD().sync();
        }
        if (!part.renameTo(file)) {
            throw new IOException("Datei nicht speicherbar");
        }
    }

    private static void delete(File dir) {
        deleteExcept(dir, new HashSet<>());
        new File(dir, INDEX).delete();
        dir.delete();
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

    /** Ändert sich mit den vorhandenen Fotos, dem Titel und den Daten. */
    private static long signature(File dir) {
        long sum = 0;
        for (String name : names(dir)) {
            sum += name.hashCode();
        }
        try (BufferedReader in = new BufferedReader(new FileReader(new File(dir, INDEX)))) {
            for (String line; (line = in.readLine()) != null; ) {
                sum = sum * 31 + line.hashCode();
            }
        } catch (IOException e) {
            // noch nicht abgeglichen
        }
        return sum;
    }

    private static String[] names(File dir) {
        String[] names = dir.list((d, name) -> name.endsWith(".jpg"));
        return names == null ? new String[0] : names;
    }
}
