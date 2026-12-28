package de.technofrikus.rahmen;

import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bestand auf dem Rahmen: Alben, Favoriten, ausgeblendete Fotos und was gerade zur Mischung gehört.
 * Dasselbe Foto heißt in jedem Album gleich, deshalb gelten Markierungen für den Dateinamen.
 */
final class Library {
    /** Ansichten, sonst ist es die Kennung eines Albums. */
    static final String ALL = "alle";
    static final String FAVORITES = "favoriten";
    static final String HIDDEN = "ausgeblendet";
    /** Bilder direkt im Ordner, ohne iCloud. */
    static final String OWN = "eigene";

    /** Beginn der Kennung von Alben, die aus der alten Nixplay-Software stammen (tools/nixplay-alben.py). */
    static final String NIXPLAY = "nixplay-";

    static final int ON = 0;
    private static final int OFF = 1;
    static final int SEASON = 2;
    private static final String[] MODES = {"an", "aus", "Saison"};
    private static final long NEW_MS = 14 * 86_400_000L;
    private static final Pattern IMAGE = Pattern.compile("(?i).+\\.(jpe?g|png|webp|gif|bmp)");
    private static final Pattern DATED = Pattern.compile("(\\d{8}-\\d{6})_[0-9a-f]{16}(_r\\d+)?\\.jpg");

    static final class Album {
        final String id;
        final String title;
        final List<File> photos = new ArrayList<>();

        Album(String id, String title) {
            this.id = id;
            this.title = title;
        }
    }

    private final File base;
    private final SharedPreferences prefs;
    private final Map<String, Album> albums = new LinkedHashMap<>();
    private final Map<String, Long> added = new HashMap<>();
    private Set<String> favorites;
    private Set<String> hidden;

    Library(File base, SharedPreferences prefs) {
        this.base = base;
        this.prefs = prefs;
        favorites = new HashSet<>(prefs.getStringSet(FAVORITES, new HashSet<>()));
        hidden = new HashSet<>(prefs.getStringSet(HIDDEN, new HashSet<>()));
        reload();
    }

    /** Liest die Ordner neu ein. */
    void reload() {
        albums.clear();
        added.clear();
        File[] dirs = new File(base, "alben").listFiles(File::isDirectory);
        List<Album> found = new ArrayList<>();
        for (File dir : dirs == null ? new File[0] : dirs) {
            Album album = new Album(dir.getName(), readIndex(dir));
            addImages(album, dir);
            found.add(album);
        }
        Collections.sort(found, (a, b) -> a.title.compareToIgnoreCase(b.title));
        for (Album album : found) {
            albums.put(album.id, album);
        }
        Album own = new Album(OWN, "Eigene Bilder");
        addImages(own, base);
        if (!own.photos.isEmpty()) {
            albums.put(OWN, own);
        }
    }

    private static void addImages(Album album, File dir) {
        File[] images = dir.listFiles(f -> IMAGE.matcher(f.getName()).matches() && f.isFile());
        if (images != null) {
            Collections.addAll(album.photos, images);
        }
    }

    /** Vom Abgleich geschrieben: Titel, danach je Zeile Dateiname, Tabulator, Datum des Hinzufügens. */
    private String readIndex(File dir) {
        String title = null;
        try (BufferedReader in = new BufferedReader(new FileReader(new File(dir, Sync.INDEX)))) {
            title = in.readLine();
            for (String line; (line = in.readLine()) != null; ) {
                int tab = line.indexOf('\t');
                if (tab > 0) {
                    added.merge(line.substring(0, tab), Long.parseLong(line.substring(tab + 1)), Math::max);
                }
            }
        } catch (IOException | NumberFormatException e) {
            // Noch nicht abgeglichen, die Fotos lassen sich trotzdem zeigen
        }
        return title == null || title.isEmpty() ? "Album" : title;
    }

    List<Album> albums() {
        return new ArrayList<>(albums.values());
    }

    /** null bei Ansichten wie den Favoriten. */
    Album album(String id) {
        return albums.get(id);
    }

    String title(String view) {
        switch (view) {
            case ALL: return "Eingeschaltete Alben";
            case FAVORITES: return "Favoriten";
            case HIDDEN: return "Ausgeblendet";
            default: return albums.containsKey(view) ? albums.get(view).title : "Album";
        }
    }

    /** Fotos einer Ansicht, neueste Aufnahme zuerst, jedes nur einmal. */
    List<File> photos(String view) {
        int month = Calendar.getInstance().get(Calendar.MONTH) + 1;
        Map<String, File> found = new HashMap<>();
        for (Album album : albums.values()) {
            boolean wanted = view.equals(ALL) ? isActive(album.id, month)
                    : view.equals(FAVORITES) || view.equals(HIDDEN) || view.equals(album.id);
            if (!wanted) {
                continue;
            }
            for (File photo : album.photos) {
                String name = photo.getName();
                if (hidden.contains(name) == view.equals(HIDDEN)
                        && (!view.equals(FAVORITES) || favorites.contains(name))) {
                    found.putIfAbsent(name, photo);
                }
            }
        }
        List<File> photos = new ArrayList<>(found.values());
        Collections.sort(photos, (a, b) -> b.getName().compareTo(a.getName()));
        return photos;
    }

    List<File> everything() {
        List<File> photos = new ArrayList<>();
        for (Album album : albums.values()) {
            photos.addAll(album.photos);
        }
        return photos;
    }

    Set<File> recentlyAdded(List<File> photos) {
        long since = System.currentTimeMillis() - NEW_MS;
        Set<File> fresh = new HashSet<>();
        for (File photo : photos) {
            Long time = added.get(photo.getName());
            if (time != null && time > since) {
                fresh.add(photo);
            }
        }
        return fresh;
    }

    /** Fotos vom heutigen Datum aus früheren Jahren. */
    List<File> onThisDay(List<File> photos) {
        Calendar today = Calendar.getInstance();
        List<File> found = new ArrayList<>();
        for (File photo : photos) {
            Calendar taken = taken(photo);
            if (taken != null && taken.get(Calendar.MONTH) == today.get(Calendar.MONTH)
                    && taken.get(Calendar.DAY_OF_MONTH) == today.get(Calendar.DAY_OF_MONTH)
                    && taken.get(Calendar.YEAR) < today.get(Calendar.YEAR)) {
                found.add(photo);
            }
        }
        return found;
    }

    private static Calendar taken(File photo) {
        Matcher m = DATED.matcher(photo.getName());
        if (!m.matches()) {
            return null;
        }
        SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        try {
            Calendar taken = Calendar.getInstance();
            taken.setTime(format.parse(m.group(1)));
            return taken;
        } catch (ParseException e) {
            return null;
        }
    }

    /**
     * Aufnahmetag eines iCloud- oder Nixplay-Fotos, sonst leer. In Weltzeit, bei uns beginnt der Tag also um 1 oder 2 Uhr:
     * Fotos kurz nach Mitternacht zählen noch zum Abend davor.
     */
    static String day(File photo) {
        String name = photo.getName();
        return DATED.matcher(name).matches() ? name.substring(0, 8) : "";
    }

    /** Zum Beispiel "24.12.2026   |   Familie, Weihnachten". */
    String describe(File photo) {
        Calendar taken = taken(photo);
        StringBuilder titles = new StringBuilder();
        for (Album album : albums.values()) {
            for (File other : album.photos) {
                if (other.getName().equals(photo.getName())) {
                    titles.append(titles.length() == 0 ? "" : ", ").append(album.title);
                    break;
                }
            }
        }
        return (taken == null ? "" : new SimpleDateFormat("d.M.yyyy", Locale.GERMANY).format(taken.getTime())
                + "   |   ") + titles;
    }

    boolean isFavorite(File photo) {
        return favorites.contains(photo.getName());
    }

    boolean isHidden(File photo) {
        return hidden.contains(photo.getName());
    }

    void toggleFavorite(File photo) {
        toggle(FAVORITES, favorites, photo);
    }

    void toggleHidden(File photo) {
        toggle(HIDDEN, hidden, photo);
    }

    private void toggle(String key, Set<String> names, File photo) {
        if (!names.remove(photo.getName())) {
            names.add(photo.getName());
        }
        prefs.edit().putStringSet(key, new HashSet<>(names)).apply();
    }

    private boolean isActive(String id, int month) {
        int mode = mode(id);
        return mode == ON || mode == SEASON && Daylight.inSeason(month, month(id, true), month(id, false));
    }

    /** Gehört das Album heute zur Diashow? */
    boolean isActive(String id) {
        return isActive(id, Calendar.getInstance().get(Calendar.MONTH) + 1);
    }

    /** Einfach an oder aus, eine eingestellte Saison wird dabei überschrieben. */
    void toggle(String id) {
        prefs.edit().putInt("modus_" + id, isActive(id) ? OFF : ON).apply();
    }

    int mode(String id) {
        return prefs.getInt("modus_" + id, ON);
    }

    String modeText(String id) {
        return MODES[mode(id)];
    }

    void changeMode(String id, int step) {
        prefs.edit().putInt("modus_" + id, Math.floorMod(mode(id) + step, MODES.length)).apply();
    }

    int month(String id, boolean start) {
        return prefs.getInt((start ? "von_" : "bis_") + id, 12);
    }

    void changeMonth(String id, boolean start, int step) {
        prefs.edit().putInt((start ? "von_" : "bis_") + id, Math.floorMod(month(id, start) - 1 + step, 12) + 1).apply();
    }
}
