package de.technofrikus.rahmen;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.io.File;
import java.util.List;

/** Kleines Kalenderblatt mit Jahreszahl unten links auf Fotos, die am heutigen Datum entstanden sind. */
final class DayMark {
    private static final int MARGIN = 26;
    private static final int SIZE = 34;

    private DayMark() {}

    /** Stammen alle Fotos vom selben Tag, genügt ein Zeichen in der Ecke des Bildschirms. */
    static void draw(Canvas canvas, List<File> files, Layout.Cell[] cells, int height) {
        int first = Library.yearsAgo(files.get(0));
        boolean same = true;
        for (File file : files) {
            same &= Library.yearsAgo(file) == first;
        }
        if (same) {
            draw(canvas, files.get(0), 0, height);
            return;
        }
        for (int i = 0; i < cells.length; i++) {
            draw(canvas, files.get(i), cells[i].left, cells[i].bottom);
        }
    }

    /** left und bottom sind die untere linke Ecke des Fotos. Tut nichts, wenn das Datum nicht passt. */
    static void draw(Canvas canvas, File file, int left, int bottom) {
        int years = Library.yearsAgo(file);
        if (years < 0) {
            return;
        }
        float x = left + MARGIN;
        float y = bottom - MARGIN - SIZE;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setAlpha(215);
        paint.setShadowLayer(6, 0, 1, 0xA0000000); // lesbar auch auf hellen Fotos
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawRoundRect(new RectF(x, y + 3, x + SIZE, y + SIZE), 6, 6, paint);
        canvas.drawLine(x + 1, y + 11, x + SIZE - 1, y + 11, paint);
        canvas.drawLine(x + 10, y - 1, x + 10, y + 6, paint);
        canvas.drawLine(x + SIZE - 10, y - 1, x + SIZE - 10, y + 6, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(17);
        canvas.drawText(Library.dayOfMonth(file), x + SIZE / 2f, y + 28.5f, paint);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(24);
        canvas.drawText(years == 0 ? "heute" : Library.year(file), x + SIZE + 11, y + 27, paint);
    }
}
