package de.technofrikus.rahmen;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Welche Fotos im laufenden Durchlauf schon zu sehen waren, das letzte zuletzt. Übersteht auch Stromausfälle:
 * Jede Anzeige hängt eine Zeile an die Datei an. Ohne Android-Klassen, Tests in app/test.
 */
final class Seen {
    private final File store;
    private final Executor writer;
    private final Set<String> names = new LinkedHashSet<>();

    /** writer führt die Schreibzugriffe nacheinander aus. */
    Seen(File store, Executor writer) {
        this.store = store;
        this.writer = writer;
        int lines = 0;
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(new FileInputStream(store), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (!line.isEmpty()) {
                    remember(line);
                    lines++;
                }
            }
        } catch (IOException e) {
            // beim ersten Start gibt es die Datei noch nicht
        }
        if (lines > 2 * names.size()) {
            rewrite();
        }
    }

    private void remember(String name) {
        names.remove(name);
        names.add(name);
    }

    void add(String name) {
        remember(name);
        // Zeilenumbruch voran: Eine beim Ausschalten abgebrochene Zeile verdirbt so nicht die nächste
        writer.execute(() -> write(store, "\n" + name, true));
    }

    List<String> names() {
        return new ArrayList<>(names);
    }

    /** Diese Fotos dürfen wieder kommen. */
    void forget(Collection<String> again) {
        names.removeAll(again);
        rewrite();
    }

    private void rewrite() {
        String text = String.join("\n", names);
        writer.execute(() -> {
            File fresh = new File(store.getPath() + ".neu");
            if (write(fresh, text, false)) {
                fresh.renameTo(store);
            }
        });
    }

    private static boolean write(File file, String text, boolean append) {
        try (FileOutputStream out = new FileOutputStream(file, append)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync(); // der Rahmen wird oft einfach vom Strom getrennt
            return true;
        } catch (IOException e) {
            return false; // Speicher voll: Dann kommt nach einem Neustart eben etwas doppelt
        }
    }
}
