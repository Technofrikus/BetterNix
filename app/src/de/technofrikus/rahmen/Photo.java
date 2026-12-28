package de.technofrikus.rahmen;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lädt ein Foto bildschirmfüllend: vollständig sichtbar vor unscharfem Hintergrund. */
final class Photo {
    private static final Pattern NAMED_ROTATION = Pattern.compile("_r(90|180|270)\\.\\w+$");

    private Photo() {}

    static Bitmap load(File file, int width, int height) {
        Bitmap photo = decode(file, Math.max(width, height));
        if (photo == null) {
            return null;
        }

        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        float cover = Math.max((float) width / photo.getWidth(), (float) height / photo.getHeight());
        float fit = Math.min((float) width / photo.getWidth(), (float) height / photo.getHeight());
        if (cover > fit * 1.01f) {
            Bitmap small = Bitmap.createScaledBitmap(photo, 24, 24, true);
            Bitmap soft = Bitmap.createScaledBitmap(small, 192, 192, true);
            canvas.drawBitmap(soft, null, centered(photo, cover, width, height), paint);
            canvas.drawColor(0x80000000);
            small.recycle();
            soft.recycle();
        }
        canvas.drawBitmap(photo, null, centered(photo, fit, width, height), paint);
        photo.recycle();
        return out;
    }

    static Bitmap thumbnail(File file, int size) {
        return decode(file, size);
    }

    /** Breite durch Höhe nach dem Drehen, 0 wenn nicht lesbar. Liest nur den Kopf der Datei. */
    static double aspect(File file) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), opts);
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            return 0;
        }
        double aspect = (double) opts.outWidth / opts.outHeight;
        return degrees(file) % 180 == 0 ? aspect : 1 / aspect;
    }

    /** Dekodiert verkleinert (das Gerät hat nur 1 GB RAM), die lange Seite bleibt mindestens minSide. */
    static Bitmap decode(File file, int minSide) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), opts);
        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
            return null;
        }
        int longSide = Math.max(opts.outWidth, opts.outHeight);
        opts.inSampleSize = 1;
        while (longSide / (opts.inSampleSize * 2) >= minSide) {
            opts.inSampleSize *= 2;
        }
        opts.inJustDecodeBounds = false;
        Bitmap raw = BitmapFactory.decodeFile(file.getPath(), opts);
        return raw == null ? null : rotate(raw, degrees(file));
    }

    private static RectF centered(Bitmap b, float scale, int width, int height) {
        float w = b.getWidth() * scale;
        float h = b.getHeight() * scale;
        return new RectF((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2);
    }

    private static Bitmap rotate(Bitmap b, int degrees) {
        if (degrees == 0) {
            return b;
        }
        Matrix m = new Matrix();
        m.postRotate(degrees);
        Bitmap rotated = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        b.recycle();
        return rotated;
    }

    /** Drehung aus dem Dateinamen (name_r90.jpg, aus der Nixplay-Datenbank), sonst aus EXIF. */
    private static int degrees(File file) {
        Matcher named = NAMED_ROTATION.matcher(file.getName());
        if (named.find()) {
            return Integer.parseInt(named.group(1));
        }
        try {
            switch (new ExifInterface(file.getPath())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90: return 90;
                case ExifInterface.ORIENTATION_ROTATE_180: return 180;
                case ExifInterface.ORIENTATION_ROTATE_270: return 270;
                default: return 0;
            }
        } catch (IOException e) {
            return 0;
        }
    }
}
