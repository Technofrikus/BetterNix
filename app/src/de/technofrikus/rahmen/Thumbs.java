package de.technofrikus.rahmen;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Gespeicherte Vorschaubilder. Ein großes Foto zu verkleinern dauert auf dem Rahmen spürbar lange. */
final class Thumbs {
    private static final int SIZE = 384;

    private final File dir;

    Thumbs(File cache) {
        dir = new File(cache, "vorschau");
        dir.mkdirs();
    }

    private File cached(File photo) {
        return new File(dir, photo.getName() + "_" + photo.length());
    }

    Bitmap load(File photo) {
        File file = cached(photo);
        Bitmap thumb = file.exists() ? BitmapFactory.decodeFile(file.getPath()) : null;
        if (thumb != null) {
            return thumb;
        }
        thumb = Photo.thumbnail(photo, SIZE);
        if (thumb != null) {
            save(thumb, file);
        }
        return thumb;
    }

    private void save(Bitmap thumb, File file) {
        File part = null;
        try {
            part = File.createTempFile("neu", null, dir);
            try (OutputStream out = new FileOutputStream(part)) {
                thumb.compress(Bitmap.CompressFormat.JPEG, 80, out);
            }
            part.renameTo(file);
        } catch (IOException e) {
            // Ohne gespeicherte Vorschau geht es auch, nur langsamer
            if (part != null) {
                part.delete();
            }
        }
    }

    /** Legt fehlende Vorschaubilder an und räumt überflüssige weg. */
    void prepare(List<File> photos) {
        Set<String> wanted = new HashSet<>();
        for (File photo : photos) {
            File file = cached(photo);
            wanted.add(file.getName());
            if (!file.exists()) {
                Bitmap thumb = load(photo);
                if (thumb != null) {
                    thumb.recycle();
                }
            }
        }
        String[] present = dir.list();
        for (String name : present == null ? new String[0] : present) {
            if (!wanted.contains(name) && !name.startsWith("neu")) {
                new File(dir, name).delete();
            }
        }
    }
}
