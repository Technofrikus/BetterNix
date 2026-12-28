package de.technofrikus.rahmen;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Prüft die Aufteilung der Collagen mit zufälligen Fotos, Start mit app/test.sh.
 */
public final class LayoutTest {
    private static int W;
    private static int H;
    private static final double[] ASPECTS = {4 / 3., 3 / 4., 3 / 2., 2 / 3., 16 / 9., 9 / 16., 1};

    public static void main(String[] args) {
        run(1920, 1080);
        run(1080, 1920);
    }

    private static void run(int width, int height) {
        W = width;
        H = height;
        Random random = new Random(1);
        int placed = 0;
        int refused = 0;
        for (int round = 0; round < 200_000; round++) {
            List<Layout.Item> items = new ArrayList<>();
            double[] aspects = new double[1 + random.nextInt(4)];
            for (int i = 0; i < aspects.length; i++) {
                aspects[i] = ASPECTS[random.nextInt(ASPECTS.length)];
                List<float[]> faces = new ArrayList<>();
                for (int f = random.nextInt(4); f > 0; f--) {
                    float size = 0.03f + random.nextFloat() * 0.3f;
                    float x = random.nextFloat() * (1 - size);
                    float y = random.nextFloat() * (1 - size);
                    faces.add(new float[] {x, y, x + size, y + size});
                }
                items.add(new Layout.Item(aspects[i], faces));
            }
            for (int[] columns : Layout.columns(aspects, W, H)) {
                Layout.Cell[] cells = Layout.place(columns, items, W, H);
                if (cells == null) {
                    refused++;
                    continue;
                }
                placed++;
                check(cells, items, columns);
            }
        }
        System.out.println(W + " x " + H + ": " + placed + " Aufteilungen in Ordnung, " + refused + " wegen Gesichtern abgelehnt");
    }

    private static void check(Layout.Cell[] cells, List<Layout.Item> items, int[] columns) {
        long area = 0;
        for (int i = 0; i < cells.length; i++) {
            Layout.Cell c = cells[i];
            require(c.left >= 0 && c.top >= 0 && c.right <= W && c.bottom <= H, "im Bildschirm");
            require(c.right - c.left > 200 && c.bottom - c.top > 200, "groß genug");
            require(c.cropLeft > -1e-9 && c.cropTop > -1e-9 && c.cropRight < 1 + 1e-9 && c.cropBottom < 1 + 1e-9,
                    "Ausschnitt im Foto");
            double shown = items.get(i).aspect * (c.cropRight - c.cropLeft) / (c.cropBottom - c.cropTop);
            double cell = (double) (c.right - c.left) / (c.bottom - c.top);
            require(Math.abs(shown / cell - 1) < 1e-6, "nicht verzerrt");
            for (float[] f : items.get(i).faces) {
                require(f[0] > c.cropLeft - 1e-6 && f[1] > c.cropTop - 1e-6 && f[2] < c.cropRight + 1e-6
                        && f[3] < c.cropBottom + 1e-6, "Gesicht vollständig");
            }
            area += (long) (c.right - c.left) * (c.bottom - c.top);
            for (int j = 0; j < i; j++) {
                Layout.Cell o = cells[j];
                require(c.left >= o.right + Layout.GAP || o.left >= c.right + Layout.GAP
                        || c.top >= o.bottom + Layout.GAP || o.top >= c.bottom + Layout.GAP, "Trennstrich");
            }
        }
        // Der Rest ist genau die Fläche der Trennstriche, hochkant liegen die Spalten als Zeilen
        boolean upright = H > W;
        long gaps = (long) (columns.length - 1) * Layout.GAP * Math.min(W, H);
        int photo = 0;
        for (int count : columns) {
            Layout.Cell c = cells[photo];
            gaps += (long) (count - 1) * Layout.GAP * (upright ? c.bottom - c.top : c.right - c.left);
            photo += count;
        }
        require(area + gaps == (long) W * H, "füllt den Bildschirm");
    }

    private static void require(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
