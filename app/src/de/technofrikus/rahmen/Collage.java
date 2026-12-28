package de.technofrikus.rahmen;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Stellt ein bis vier Fotos bildschirmfüllend zusammen, getrennt durch dünne schwarze Striche. */
final class Collage {
    private static final String TAG = "Rahmen";
    /** So viele der nächsten Fotos kommen als Partner in Frage. */
    static final int LOOKAHEAD = 12;
    /** Wie oft ein, zwei, drei oder vier Fotos angestrebt werden, in Prozent. */
    private static final int[] SHARE = {0, 35, 30, 25, 10};
    /** Kombinationen, für die höchstens nach Gesichtern gesucht wird (kostet beim ersten Mal Zeit). */
    private static final int MAX_TRIES = 6;

    /** Darstellung wie in Settings.Key.LAYOUT. */
    static final int SEVERAL = 0;
    static final int FILLED = 1;
    static final int WHOLE = 2;

    /** Fertiges Bild und die Fotos darauf mit ihrem Platz ("links oben"), das angeforderte zuerst. */
    static final class Result {
        final Bitmap bitmap;
        final List<File> files;
        final List<String> places;

        Result(Bitmap bitmap, List<File> files, List<String> places) {
            this.bitmap = bitmap;
            this.files = files;
            this.places = places;
        }
    }

    private final Faces faces;
    private final Random random = new Random();

    Collage(Faces faces) {
        this.faces = faces;
    }

    /**
     * Zeigt first, wenn es passt zusammen mit Fotos aus others. Null, wenn first nicht lesbar ist.
     * Ließe first allein einen Rand, helfen auch Fotos aus past aus.
     * Mit exact kommen genau die Fotos aus others dazu (Zurückblättern).
     * Lässt sich nichts zuschneiden, ohne Gesichter zu verlieren, kommt first ganz vor unscharfem Hintergrund.
     */
    Result create(File first, List<File> others, List<File> past, boolean exact, int mode, int width, int height) {
        double aspect = Photo.aspect(first);
        if (aspect <= 0) {
            return null;
        }
        if (mode != WHOLE && faces.available()) {
            Result result = fill(first, aspect, mode == SEVERAL ? others : new ArrayList<>(), exact, width, height);
            if (result == null && mode == SEVERAL && !past.isEmpty()) {
                List<File> all = new ArrayList<>(past);
                all.addAll(others);
                result = fill(first, aspect, all, false, width, height);
            }
            if (result != null) {
                return result;
            }
        }
        Bitmap whole = Photo.load(first, width, height);
        return whole == null ? null : new Result(whole, Collections.singletonList(first), Collections.singletonList(""));
    }

    /** Füllt den Bildschirm mit first allein oder zusammen mit anderen, null wenn das nicht geht. */
    private Result fill(File first, double aspect, List<File> others, boolean exact, int width, int height) {
        List<File> partners = new ArrayList<>();
        List<Double> aspects = new ArrayList<>();
        for (File file : others) {
            double a = file.equals(first) || partners.contains(file) ? 0 : Photo.aspect(file);
            if (a > 0) {
                partners.add(file);
                aspects.add(a);
            }
        }
        for (int count : exact ? Collections.singletonList(partners.size() + 1) : counts(partners.size() + 1)) {
            Result result = compose(first, aspect, partners, aspects, count, width, height);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    /** Sucht Gesichter vorab, damit das nächste Bild schneller kommt. */
    void prepare(File file) {
        if (faces.available()) {
            faces.of(file);
        }
    }

    /** Gewünschte Anzahl zuerst, danach die übrigen: lieber weniger Fotos als mehr. */
    private List<Integer> counts(int available) {
        int dice = random.nextInt(100);
        int wanted = 1;
        while (dice >= SHARE[wanted]) {
            dice -= SHARE[wanted++];
        }
        List<Integer> counts = new ArrayList<>();
        for (int n = wanted; n >= 1; n--) {
            counts.add(n);
        }
        for (int n = wanted + 1; n < SHARE.length; n++) {
            counts.add(n);
        }
        counts.removeIf(n -> n > available);
        return counts;
    }

    private Result compose(File first, double firstAspect, List<File> partners, List<Double> aspects, int count,
            int width, int height) {
        int tries = 0;
        for (List<Integer> group : groups(partners, count - 1)) {
            List<Integer> order = new ArrayList<>(group);
            order.add(-1); // steht für first
            // Dieselben Fotos liegen immer gleich, auch beim Zurückblättern
            Collections.sort(order, (a, b) -> name(a, first, partners).compareTo(name(b, first, partners)));
            StringBuilder names = new StringBuilder();
            for (int i : order) {
                names.append(name(i, first, partners));
            }
            Collections.shuffle(order, new Random(names.toString().hashCode()));
            double[] shapes = new double[count];
            for (int i = 0; i < count; i++) {
                shapes[i] = order.get(i) < 0 ? firstAspect : aspects.get(order.get(i));
            }
            List<int[]> columns = Layout.columns(shapes, width, height);
            if (columns.isEmpty()) {
                continue;
            }
            if (++tries > MAX_TRIES) {
                return null;
            }
            List<File> files = new ArrayList<>();
            List<Layout.Item> items = new ArrayList<>();
            for (int i : order) {
                File file = i < 0 ? first : partners.get(i);
                Layout.Item item = faces.of(file);
                if (item == null) {
                    break;
                }
                files.add(file);
                items.add(item);
            }
            if (items.size() < count) {
                continue;
            }
            for (int[] split : columns) {
                Layout.Cell[] cells = Layout.place(split, items, width, height);
                Bitmap bitmap = cells == null ? null : draw(files, cells, width, height);
                if (bitmap != null) {
                    Log.i(TAG, count + " Fotos in " + split.length + (height > width ? " Zeilen" : " Spalten"));
                    List<String> places = places(split, height > width);
                    int at = files.indexOf(first);
                    files.add(0, files.remove(at));
                    places.add(0, places.remove(at));
                    return new Result(bitmap, files, places);
                }
            }
        }
        return null;
    }

    private static String name(int i, File first, List<File> partners) {
        return (i < 0 ? first : partners.get(i)).getName();
    }

    private static List<String> places(int[] columns, boolean upright) {
        if (upright) {
            String[][] rows = {{""}, {"oben", "unten"}, {"oben", "Mitte", "unten"},
                    {"ganz oben", "halb oben", "halb unten", "ganz unten"}};
            return places(columns, rows, " links", " rechts");
        }
        String[][] names = {{""}, {"links", "rechts"}, {"links", "Mitte", "rechts"},
                {"ganz links", "halb links", "halb rechts", "ganz rechts"}};
        return places(columns, names, " oben", " unten");
    }

    private static List<String> places(int[] columns, String[][] names, String first, String second) {
        List<String> places = new ArrayList<>();
        for (int c = 0; c < columns.length; c++) {
            for (int row = 0; row < columns[c]; row++) {
                places.add(names[columns.length - 1][c] + (columns[c] == 1 ? "" : row == 0 ? first : second));
            }
        }
        return places;
    }

    /** Alle Auswahlen von size aus den Nummern 0 bis n-1, frühere Fotos zuerst. */
    private static List<List<Integer>> groups(List<File> partners, int size) {
        List<List<Integer>> all = new ArrayList<>();
        collect(all, new ArrayList<>(), partners.size(), size);
        // Nach dem spätesten Foto sortiert bleibt die Reihenfolge der Diashow weitgehend erhalten
        Collections.sort(all, (a, b) -> a.isEmpty() ? 0 : a.get(size - 1) - b.get(size - 1));
        // Fast gleiche Fotos nur zusammen, wenn sonst nichts passt
        long[] times = new long[partners.size()];
        for (int i = 0; i < times.length; i++) {
            times[i] = Days.time(partners.get(i).getName());
        }
        List<List<Integer>> similar = new ArrayList<>();
        for (List<Integer> group : all) {
            if (hasBurst(group, times)) {
                similar.add(group);
            }
        }
        all.removeIf(group -> hasBurst(group, times));
        all.addAll(similar);
        return all;
    }

    private static boolean hasBurst(List<Integer> group, long[] times) {
        for (int i = 0; i < group.size(); i++) {
            for (int j = 0; j < i; j++) {
                if (Days.burst(times[group.get(i)], times[group.get(j)])) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void collect(List<List<Integer>> all, List<Integer> picked, int n, int size) {
        if (picked.size() == size) {
            all.add(new ArrayList<>(picked));
            return;
        }
        for (int i = picked.isEmpty() ? 0 : picked.get(picked.size() - 1) + 1; i < n; i++) {
            picked.add(i);
            collect(all, picked, n, size);
            picked.remove(picked.size() - 1);
        }
    }

    private static Bitmap draw(List<File> files, Layout.Cell[] cells, int width, int height) {
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        out.eraseColor(Color.BLACK);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < cells.length; i++) {
            Layout.Cell c = cells[i];
            double fullWidth = (c.right - c.left) / (c.cropRight - c.cropLeft);
            double fullHeight = (c.bottom - c.top) / (c.cropBottom - c.cropTop);
            Bitmap photo = Photo.decode(files.get(i), (int) Math.max(fullWidth, fullHeight));
            if (photo == null) {
                out.recycle();
                return null;
            }
            int w = photo.getWidth();
            int h = photo.getHeight();
            Rect crop = new Rect((int) Math.round(c.cropLeft * w), (int) Math.round(c.cropTop * h),
                    (int) Math.round(c.cropRight * w), (int) Math.round(c.cropBottom * h));
            canvas.drawBitmap(photo, crop, new Rect(c.left, c.top, c.right, c.bottom), paint);
            photo.recycle();
        }
        return out;
    }
}
