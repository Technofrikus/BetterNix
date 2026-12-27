package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.Size;
import org.opencv.objdetect.FaceDetectorYN;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Findet Gesichter mit dem Modell YuNet, vollständig auf dem Rahmen. Ergebnisse stehen in gesichter.txt im
 * App-Speicher, jedes Foto wird also nur einmal untersucht. Nur aus einem Thread benutzen.
 */
final class Faces {
    private static final String TAG = "Rahmen";
    private static final int SIDE = 640;
    private static final float MIN_SCORE = 0.7f;

    private final File store;
    private final Map<String, Layout.Item> known = new HashMap<>();
    private FaceDetectorYN detector;

    Faces(Context context) {
        store = new File(context.getFilesDir(), "gesichter.txt");
        try (InputStream in = context.getAssets().open("gesichter.onnx")) {
            System.loadLibrary("c++_shared");
            System.loadLibrary("opencv_java4");
            ByteArrayOutputStream model = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            for (int n; (n = in.read(buffer)) > 0; ) {
                model.write(buffer, 0, n);
            }
            detector = FaceDetectorYN.create("onnx", new MatOfByte(model.toByteArray()), new MatOfByte(),
                    new Size(SIDE, SIDE), MIN_SCORE);
        } catch (IOException | UnsatisfiedLinkError | RuntimeException e) {
            Log.e(TAG, "Gesichtserkennung nicht verfügbar", e);
        }
        read();
    }

    boolean available() {
        return detector != null;
    }

    /** Seitenverhältnis und Gesichter eines Fotos, null wenn es nicht lesbar ist. */
    Layout.Item of(File file) {
        String key = file.getName() + '|' + file.length();
        Layout.Item item = known.get(key);
        if (item != null) {
            return item;
        }
        Bitmap photo = Photo.decode(file, SIDE);
        if (photo == null) {
            return null;
        }
        long start = System.nanoTime();
        try {
            item = detect(photo);
        } catch (RuntimeException e) { // CvException
            Log.w(TAG, "Gesichtserkennung bei " + file.getName(), e);
            return new Layout.Item((double) photo.getWidth() / photo.getHeight(), new ArrayList<>());
        } finally {
            photo.recycle();
        }
        Log.i(TAG, item.faces.size() + " Gesichter in " + (System.nanoTime() - start) / 1_000_000 + " ms");
        known.put(key, item);
        append(key, item);
        return item;
    }

    private Layout.Item detect(Bitmap photo) {
        double aspect = (double) photo.getWidth() / photo.getHeight();
        float scale = Math.min(1f, (float) SIDE / Math.max(photo.getWidth(), photo.getHeight()));
        int w = Math.max(1, Math.round(photo.getWidth() * scale));
        int h = Math.max(1, Math.round(photo.getHeight() * scale));
        Bitmap small = Bitmap.createScaledBitmap(photo, w, h, true);
        int[] pixels = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);
        if (small != photo) {
            small.recycle();
        }
        byte[] bgr = new byte[pixels.length * 3];
        for (int i = 0; i < pixels.length; i++) {
            bgr[3 * i] = (byte) pixels[i];
            bgr[3 * i + 1] = (byte) (pixels[i] >> 8);
            bgr[3 * i + 2] = (byte) (pixels[i] >> 16);
        }
        Mat image = new Mat(h, w, CvType.CV_8UC3);
        Mat result = new Mat();
        try {
            image.put(0, 0, bgr);
            detector.setInputSize(new Size(w, h));
            detector.detect(image, result);
            List<float[]> faces = new ArrayList<>();
            float[] f = new float[15]; // x, y, Breite, Höhe, fünf Punkte, Sicherheit
            for (int i = 0; i < result.rows(); i++) {
                result.get(i, 0, f);
                faces.add(new float[] {f[0] / w, f[1] / h, (f[0] + f[2]) / w, (f[1] + f[3]) / h});
            }
            return new Layout.Item(aspect, faces);
        } finally {
            image.release();
            result.release();
        }
    }

    /** Zeile: Name|Größe, Seitenverhältnis, dann vier Zahlen pro Gesicht, getrennt durch Tabs. */
    private void append(String key, Layout.Item item) {
        StringBuilder line = new StringBuilder(key).append('\t').append(item.aspect);
        for (float[] face : item.faces) {
            for (float v : face) {
                line.append('\t').append(String.format(Locale.ROOT, "%.4f", v));
            }
        }
        try (FileWriter out = new FileWriter(store, true)) {
            out.write(line.append('\n').toString());
        } catch (IOException e) {
            Log.w(TAG, "gesichter.txt: " + e);
        }
    }

    private void read() {
        try (BufferedReader in = new BufferedReader(new FileReader(store))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] parts = line.split("\t");
                try {
                    List<float[]> faces = new ArrayList<>();
                    for (int i = 2; i < parts.length; i += 4) {
                        faces.add(new float[] {Float.parseFloat(parts[i]), Float.parseFloat(parts[i + 1]),
                                Float.parseFloat(parts[i + 2]), Float.parseFloat(parts[i + 3])});
                    }
                    known.put(parts[0], new Layout.Item(Double.parseDouble(parts[1]), faces));
                } catch (RuntimeException e) {
                    Log.w(TAG, "gesichter.txt: Zeile übersprungen"); // z. B. beim Ausschalten abgebrochen
                }
            }
        } catch (IOException e) {
            // beim ersten Start gibt es die Datei noch nicht
        }
    }
}
