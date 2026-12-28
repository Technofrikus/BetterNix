package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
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

    /** Quer 5 mal 3 Kacheln, hochkant 3 mal 5. */
    private static final int PAGE = 15;
    private static final int FOOTER_H = 60;
    private static final int GAP = 10;

    private final ImageView[] cells = new ImageView[PAGE];
    private final TextView[] captions = new TextView[PAGE];
    private final TextView footer;
    private final Handler ui;
    private final Handler loader;
    private final Listener listener;
    private final Thumbs thumbs;
    private int cols;
    private List<File> files;
    private List<String> labels;
    private List<Boolean> dimmed;
    private String help;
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
            addView(cell);
            cells[i] = cell;
            TextView caption = new TextView(context);
            caption.setTextColor(Color.WHITE);
            caption.setTextSize(24);
            caption.setBackgroundColor(0xB0000000);
            caption.setPadding(16, 10, 16, 10);
            caption.setMaxLines(2);
            addView(caption);
            captions[i] = caption;
        }
        footer = new TextView(context);
        footer.setTextColor(0xFFCCCCCC);
        footer.setTextSize(24);
        footer.setGravity(Gravity.CENTER);
        addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, FOOTER_H, Gravity.BOTTOM));
        setVisibility(GONE);
    }

    /** Verteilt die Kacheln auf einen Bildschirm dieser Größe. */
    void arrange(int width, int height) {
        cols = width > height ? 5 : 3;
        int rows = PAGE / cols;
        int cellWidth = width / cols;
        int cellHeight = (height - FOOTER_H) / rows;
        for (int i = 0; i < PAGE; i++) {
            LayoutParams lp = new LayoutParams(cellWidth, cellHeight);
            lp.leftMargin = i % cols * cellWidth;
            lp.topMargin = i / cols * cellHeight;
            cells[i].setLayoutParams(lp);
            LayoutParams under = new LayoutParams(cellWidth - 2 * GAP, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
            under.leftMargin = lp.leftMargin + GAP;
            under.bottomMargin = FOOTER_H + (rows - 1 - i / cols) * cellHeight + GAP;
            captions[i].setLayoutParams(under);
        }
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    /**
     * labels und dimmed (abgedunkelte Kacheln) dürfen null sein; ohne Titelbild (null in files) bleibt die Kachel dunkel.
     * help steht unter dem Raster.
     */
    void open(List<File> files, List<String> labels, List<Boolean> dimmed, String help, int index) {
        this.files = files;
        this.labels = labels;
        this.dimmed = dimmed;
        this.help = help;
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
                select(selected + cols);
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                select(selected - cols);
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
        footer.setText((selected + 1) + " von " + files.size() + "   |   " + help);
    }

    private void showLabels() {
        for (int i = 0; i < PAGE; i++) {
            int index = page * PAGE + i;
            boolean labeled = labels != null && index < files.size();
            captions[i].setVisibility(labeled ? VISIBLE : GONE);
            captions[i].setText(labeled ? labels.get(index) : "");
            boolean pale = dimmed != null && index < files.size() && dimmed.get(index);
            cells[i].setColorFilter(pale ? 0xB8000000 : Color.TRANSPARENT);
        }
    }

    private void loadPage() {
        int id = ++request;
        showLabels();
        for (int i = 0; i < PAGE; i++) {
            ImageView cell = cells[i];
            int index = page * PAGE + i;
            // Dunkle Fläche, bis das Bild da ist, sonst wäre die markierte Kachel ganz gelb
            cell.setImageDrawable(index < files.size() ? new ColorDrawable(0xFF242424) : null);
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
