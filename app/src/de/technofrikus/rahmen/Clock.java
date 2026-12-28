package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextClock;

/**
 * Uhrzeit in einem schwarzen Langloch. Zentriert wird, was wirklich zu sehen ist: TextView richtet den
 * Zeilenkasten aus, dort hat eine schmale 1 am Rand so viel Platz wie jede andere Ziffer.
 */
final class Clock extends TextClock {
    /**
     * So weit steht das Fähnchen der 1 links über den Strich hinaus, im Verhältnis zur Schriftgröße (Roboto Medium).
     * Es ist so dünn, dass es optisch nur halb zählt, sonst wirkt etwa 10:08 nach rechts gerutscht.
     */
    private static final float FLAG = 0.17f;

    private final Path path = new Path();
    private final RectF ink = new RectF();

    Clock(Context context) {
        super(context);
        setFormat24Hour("HH:mm");
        setFormat12Hour("HH:mm");
        setTextColor(Color.WHITE);
        setTextSize(44);
        setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setFontFeatureSettings("tnum"); // gleich breite Ziffern, damit das Langloch seine Größe behält
        setIncludeFontPadding(false);
        setPadding(34, 14, 34, 14);
        getPaint().setSubpixelText(true);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(Color.BLACK);
        pill.setCornerRadius(100);
        setBackground(pill);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Paint paint = getPaint();
        paint.setColor(getCurrentTextColor());
        String text = getText().toString();
        // Höhe immer nach der 0, sonst wandert die Uhrzeit je nach Ziffern auf und ab
        measure(paint, "0");
        float y = getHeight() / 2f - ink.centerY();
        measure(paint, text);
        float center = ink.centerX();
        if (text.startsWith("1")) {
            center += FLAG * paint.getTextSize() / 4; // Kante um das halbe Fähnchen, Mitte also um ein Viertel
        }
        canvas.drawText(text, getWidth() / 2f - center, y, paint);
    }

    private void measure(Paint paint, String text) {
        paint.getTextPath(text, 0, text.length(), 0, 0, path);
        path.computeBounds(ink, true);
    }
}
