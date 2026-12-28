package de.technofrikus.rahmen;

import java.util.ArrayList;
import java.util.List;

/**
 * Teilt den Bildschirm in Spalten mit je einem oder zwei Fotos und legt die Ausschnitte fest.
 * Die Spalten sind so breit, dass alle Fotos etwa gleich viel verlieren. Steht der Rahmen hochkant,
 * sind es Zeilen von oben nach unten statt Spalten. Ohne Android-Klassen,
 * Tests in app/test.
 */
final class Layout {
    /** Schwarzer Trennstrich in Pixeln. */
    static final int GAP = 6;
    /** So viel darf ein Foto höchstens verlieren: 4:3 bildschirmfüllend sind 25 %. */
    private static final double MAX_LOSS_SINGLE = 0.26;
    private static final double MAX_LOSS = 0.23;

    /** Fotos pro Spalte, je Anzahl der Fotos. */
    private static final int[][][] COLUMNS = {
            {},
            {{1}},
            {{1, 1}},
            {{1, 1, 1}, {1, 2}, {2, 1}},
            {{2, 2}, {1, 2, 1}, {1, 1, 2}, {2, 1, 1}, {1, 1, 1, 1}},
    };

    /** Foto mit Seitenverhältnis (Breite/Höhe) und Gesichtern als {links, oben, rechts, unten} von 0 bis 1. */
    static final class Item {
        final double aspect;
        final List<float[]> faces;

        Item(double aspect, List<float[]> faces) {
            this.aspect = aspect;
            this.faces = faces;
        }
    }

    /** Platz auf dem Bildschirm in Pixeln und Ausschnitt des Fotos von 0 bis 1. */
    static final class Cell {
        int left, top, right, bottom;
        double cropLeft, cropTop, cropRight, cropBottom;
    }

    private Layout() {}

    /** Mögliche Aufteilungen für diese Seitenverhältnisse (Reihenfolge = von links nach rechts), beste zuerst. */
    static List<int[]> columns(double[] aspects, int width, int height) {
        List<int[]> found = new ArrayList<>();
        List<Double> losses = new ArrayList<>();
        for (int[] columns : COLUMNS[aspects.length]) {
            double loss = 0;
            for (Cell c : cells(columns, aspects, width, height)) {
                loss = Math.max(loss, 1 - Math.min(c.cropRight, c.cropBottom));
            }
            if (loss <= (aspects.length == 1 ? MAX_LOSS_SINGLE : MAX_LOSS)) {
                int at = 0;
                while (at < losses.size() && losses.get(at) <= loss) {
                    at++;
                }
                losses.add(at, loss);
                found.add(at, columns);
            }
        }
        return found;
    }

    /** Aufteilung mit fertigen Ausschnitten, oder null, wenn ein Gesicht nicht ganz hineinpasst. */
    static Cell[] place(int[] columns, List<Item> items, int width, int height) {
        double[] aspects = new double[items.size()];
        for (int i = 0; i < aspects.length; i++) {
            aspects[i] = items.get(i).aspect;
        }
        Cell[] cells = cells(columns, aspects, width, height);
        for (int i = 0; i < cells.length; i++) {
            if (!focus(cells[i], items.get(i).faces)) {
                return null;
            }
        }
        return cells;
    }

    /** Verteilt die Fläche, der Ausschnitt liegt zunächst oben links. */
    private static Cell[] cells(int[] columns, double[] aspects, int width, int height) {
        if (height > width) {
            return mirrored(columns, aspects, width, height);
        }
        double[] natural = new double[columns.length];
        double total = 0;
        int photo = 0;
        for (int c = 0; c < columns.length; c++) {
            double stacked = 0;
            for (int row = 0; row < columns[c]; row++) {
                stacked += 1 / aspects[photo++];
            }
            natural[c] = 1 / stacked;
            total += natural[c];
        }

        Cell[] cells = new Cell[aspects.length];
        int usable = width - GAP * (columns.length - 1);
        double sum = 0;
        photo = 0;
        for (int c = 0; c < columns.length; c++) {
            int left = (int) Math.round(usable * sum / total) + c * GAP;
            sum += natural[c];
            int right = (int) Math.round(usable * sum / total) + c * GAP;
            int rows = height - GAP * (columns[c] - 1);
            double above = 0;
            for (int row = 0; row < columns[c]; row++) {
                double aspect = aspects[photo];
                Cell cell = new Cell();
                cell.left = left;
                cell.right = right;
                cell.top = (int) Math.round(rows * above) + row * GAP;
                above += natural[c] / aspect;
                cell.bottom = (int) Math.round(rows * above) + row * GAP;
                double shape = (double) (right - left) / (cell.bottom - cell.top);
                cell.cropRight = Math.min(1, shape / aspect);
                cell.cropBottom = Math.min(1, aspect / shape);
                cells[photo++] = cell;
            }
        }
        return cells;
    }

    /** Hochkant: dieselbe Aufteilung an der Diagonale gespiegelt, aus Spalten werden Zeilen. */
    private static Cell[] mirrored(int[] rows, double[] aspects, int width, int height) {
        double[] flipped = new double[aspects.length];
        for (int i = 0; i < flipped.length; i++) {
            flipped[i] = 1 / aspects[i];
        }
        Cell[] cells = cells(rows, flipped, height, width);
        for (Cell c : cells) {
            int left = c.left;
            c.left = c.top;
            c.top = left;
            int right = c.right;
            c.right = c.bottom;
            c.bottom = right;
            double cropRight = c.cropRight;
            c.cropRight = c.cropBottom;
            c.cropBottom = cropRight;
        }
        return cells;
    }

    /** Schiebt den Ausschnitt auf die Gesichter. False, wenn sie nicht alle hineinpassen. */
    private static boolean focus(Cell cell, List<float[]> faces) {
        double w = cell.cropRight;
        double h = cell.cropBottom;
        double x = (1 - w) / 2;
        double y = (1 - h) * 0.4; // unten ist meist weniger wichtig
        if (!faces.isEmpty()) {
            double left = 1, top = 1, right = 0, bottom = 0;
            double outerLeft = 1, outerTop = 1, outerRight = 0, outerBottom = 0;
            for (float[] f : faces) {
                double fw = f[2] - f[0];
                double fh = f[3] - f[1];
                left = Math.min(left, f[0]);
                top = Math.min(top, f[1]);
                right = Math.max(right, f[2]);
                bottom = Math.max(bottom, f[3]);
                // Luft für Haare, Ohren und Kinn
                outerLeft = Math.min(outerLeft, f[0] - 0.3 * fw);
                outerTop = Math.min(outerTop, f[1] - 0.45 * fh);
                outerRight = Math.max(outerRight, f[2] + 0.3 * fw);
                outerBottom = Math.max(outerBottom, f[3] + 0.25 * fh);
            }
            left = Math.max(0, left);
            top = Math.max(0, top);
            right = Math.min(1, right);
            bottom = Math.min(1, bottom);
            if (right - left > w || bottom - top > h) {
                return false;
            }
            x = window((left + right) / 2 - w / 2, w, left, right, Math.max(0, outerLeft), Math.min(1, outerRight));
            y = window((top + bottom) / 2 - h * 0.4, h, top, bottom, Math.max(0, outerTop), Math.min(1, outerBottom));
        }
        cell.cropLeft = x;
        cell.cropTop = y;
        cell.cropRight = x + w;
        cell.cropBottom = y + h;
        return true;
    }

    /** Anfang eines Fensters der Länge size nahe wish: im Foto, um die Gesichter und möglichst mit Luft. */
    private static double window(double wish, double size, double from, double to, double outerFrom, double outerTo) {
        double start = wish;
        if (outerTo - outerFrom <= size) {
            start = Math.max(outerTo - size, Math.min(outerFrom, start));
        }
        start = Math.max(to - size, Math.min(from, start));
        return Math.max(0, Math.min(1 - size, start));
    }
}
