package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/** Blätterbares Raster zum Auswählen, für Bilder und, mit Beschriftung, für Alben. */
final class Overview extends FrameLayout {
    interface Listener {
        void onPicked(int index);
    }

    private static final int COLS = 5;
    private static final int ROWS = 3;
    private static final int PAGE = COLS * ROWS;
    private static final int CELL_W = 1920 / COLS;
    private static final int CELL_H = 1080 / ROWS;
    private static final int GAP = 10;

    private final ImageView[] cells = new ImageView[PAGE];
    private final TextView[] captions = new TextView[PAGE];
    private final Handler ui;
    private final Handler loader;
    private final Listener listener;
    private final Thumbs thumbs;
    private List<File> files;
    private List<String> labels;
    private int selected;
    private int page;
    private volatile int request;

    Overview(Context context, Handler ui, Handler loader, Thumbs thumbs, Listener listener) {
        super(context);
        this.ui = ui;
        this.loader = loader;
        this.thumbs = thumbs;
        this.listener = listener;
        setBackgroundColor(Color.BLACK);
        for (int i = 0; i < PAGE; i++) {
            ImageView cell = new ImageView(context);
            cell.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cell.setCropToPadding(true);
            cell.setPadding(GAP, GAP, GAP, GAP);
            LayoutParams lp = new LayoutParams(CELL_W, CELL_H);
            lp.leftMargin = i % COLS * CELL_W;
            lp.topMargin = i / COLS * CELL_H;
            addView(cell, lp);
            cells[i] = cell;
            TextView caption = new TextView(context);
            caption.setTextColor(Color.WHITE);
            caption.setTextSize(24);
            caption.setBackgroundColor(0xB0000000);
            caption.setPadding(16, 10, 16, 10);
            caption.setMaxLines(2);
            LayoutParams under = new LayoutParams(CELL_W - 2 * GAP, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            under.leftMargin = i % COLS * CELL_W + GAP;
            under.bottomMargin = (ROWS - 1 - i / COLS) * CELL_H + GAP;
            addView(caption, under);
            captions[i] = caption;
        }
        setVisibility(GONE);
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    /** labels darf null sein; ohne Titelbild (null in files) bleibt die Kachel dunkel. */
    void open(List<File> files, List<String> labels, int index) {
        this.files = files;
        this.labels = labels;
        page = -1;
        setVisibility(VISIBLE);
        bringToFront();
        select(index);
    }

    void close() {
        request++;
        setVisibility(GONE);
        for (ImageView cell : cells) {
            cell.setImageDrawable(null);
        }
    }

    int selected() {
        return selected;
    }

    void onKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                select(selected + 1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                select(selected - 1);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                select(selected + COLS);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                select(selected - COLS);
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                listener.onPicked(selected);
                break;
            default:
        }
    }

    private void select(int index) {
        selected = Math.max(0, Math.min(files.size() - 1, index));
        if (selected / PAGE != page) {
            page = selected / PAGE;
            loadPage();
        }
        for (int i = 0; i < PAGE; i++) {
            cells[i].setBackgroundColor(page * PAGE + i == selected ? 0xFFFFB300 : Color.TRANSPARENT);
        }
    }

    private void loadPage() {
        int id = ++request;
        for (int i = 0; i < PAGE; i++) {
            ImageView cell = cells[i];
            cell.setImageDrawable(null);
            int index = page * PAGE + i;
            boolean labeled = labels != null && index < files.size();
            captions[i].setVisibility(labeled ? VISIBLE : GONE);
            captions[i].setText(labeled ? labels.get(index) : "");
            if (index >= files.size()) {
                continue;
            }
            File file = files.get(index);
            if (file == null) {
                continue;
            }
            loader.post(() -> {
                if (id != request) {
                    return; // schon weitergeblättert
                }
                Bitmap thumb = thumbs.load(file);
                ui.post(() -> {
                    if (id == request) {
                        cell.setImageBitmap(thumb);
                    }
                });
            });
        }
    }
}
