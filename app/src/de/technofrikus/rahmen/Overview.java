package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
    private static final int HEADER_H = 88;
    private static final int FOOTER_H = 60;
    /** Rand links und rechts vom Raster. */
    private static final int MARGIN = 32;
    private static final int GAP = 8;
    /** So dick ist der gelbe Rahmen um die markierte Kachel. */
    private static final int BORDER = 6;
    private static final int RADIUS = 16;

    /** Eine Kachel: Bild mit runden Ecken, unten Titel und Zustand, außen Platz für die Markierung. */
    private final class Tile {
        final FrameLayout frame = new FrameLayout(getContext());
        final ImageView image = new ImageView(getContext());
        final LinearLayout caption = new LinearLayout(getContext());
        final TextView title = text(24, Color.WHITE);
        final TextView state = text(20, 0xFFCCCCCC);
        final GradientDrawable border = Menu.rounded(Color.TRANSPARENT, RADIUS + BORDER);

        Tile() {
            frame.setBackground(border);
            frame.setPadding(BORDER, BORDER, BORDER, BORDER);
            FrameLayout inside = new FrameLayout(getContext());
            inside.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), RADIUS);
                }
            });
            inside.setClipToOutline(true);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            inside.addView(image, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            caption.setOrientation(LinearLayout.VERTICAL);
            caption.setBackgroundColor(0xD01C1C1E);
            caption.setPadding(18, 8, 18, 10);
            caption.addView(title);
            caption.addView(state);
            inside.addView(caption, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            frame.addView(inside, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            Overview.this.addView(frame);
        }

        /** label: Titel und Zustand, durch einen Zeilenumbruch getrennt, oder null. */
        void describe(String label, boolean pale) {
            caption.setVisibility(label == null ? GONE : VISIBLE);
            String[] parts = (label == null ? "" : label).split("\n", 2);
            title.setText(parts[0]);
            title.setTextColor(pale ? Menu.GREY : Color.WHITE);
            state.setText(parts.length > 1 ? parts[1] : "");
            state.setVisibility(parts.length > 1 ? VISIBLE : GONE);
            image.setColorFilter(pale ? 0xB8000000 : Color.TRANSPARENT);
        }
    }

    private final Tile[] tiles = new Tile[PAGE];
    private final TextView title;
    private final TextView position;
    private final TextView footer;
    private final Handler ui;
    private final Handler loader;
    private final Listener listener;
    private final Thumbs thumbs;
    private int cols;
    private List<File> files;
    private List<String> labels;
    private List<Boolean> dimmed;
    private int selected;
    private int page;
    private volatile int request;

    Overview(Context context, Handler ui, Handler loader, Thumbs thumbs, Listener listener) {
        super(context);
        this.ui = ui;
        this.loader = loader;
        this.thumbs = thumbs;
        this.listener = listener;
        setBackgroundColor(0xFF121214);
        title = text(34, Color.WHITE);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(MARGIN + GAP + BORDER, 0, 240, 0);
        addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, HEADER_H, Gravity.TOP));
        position = text(24, Menu.GREY);
        position.setGravity(Gravity.CENTER_VERTICAL);
        position.setPadding(0, 0, MARGIN + GAP + BORDER, 0);
        addView(position, new LayoutParams(LayoutParams.WRAP_CONTENT, HEADER_H, Gravity.TOP | Gravity.END));
        for (int i = 0; i < PAGE; i++) {
            tiles[i] = new Tile();
        }
        footer = text(22, Menu.GREY);
        footer.setGravity(Gravity.CENTER);
        addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, FOOTER_H, Gravity.BOTTOM));
        setVisibility(GONE);
    }

    private TextView text(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(color);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    /** Verteilt die Kacheln auf einen Bildschirm dieser Größe. */
    void arrange(int width, int height) {
        cols = width > height ? 5 : 3;
        int rows = PAGE / cols;
        int cellWidth = (width - 2 * MARGIN) / cols;
        int cellHeight = (height - HEADER_H - FOOTER_H) / rows;
        for (int i = 0; i < PAGE; i++) {
            LayoutParams lp = new LayoutParams(cellWidth - 2 * GAP, cellHeight - 2 * GAP);
            lp.leftMargin = MARGIN + i % cols * cellWidth + GAP;
            lp.topMargin = HEADER_H + i / cols * cellHeight + GAP;
            tiles[i].frame.setLayoutParams(lp);
        }
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    /**
     * labels und dimmed (abgedunkelte Kacheln) dürfen null sein; ohne Titelbild (null in files) bleibt die Kachel dunkel.
     * heading steht über, help unter dem Raster.
     */
    void open(String heading, List<File> files, List<String> labels, List<Boolean> dimmed, String help, int index) {
        title.setText(heading);
        footer.setText(help);
        this.files = files;
        this.labels = labels;
        this.dimmed = dimmed;
        page = -1;
        setVisibility(VISIBLE);
        bringToFront();
        select(index);
    }

    void close() {
        request++;
        setVisibility(GONE);
        for (Tile tile : tiles) {
            tile.image.setImageDrawable(null);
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
            tiles[i].border.setColor(page * PAGE + i == selected ? Menu.ACCENT : Color.TRANSPARENT);
        }
        position.setText((selected + 1) + " von " + files.size());
    }

    private void showLabels() {
        for (int i = 0; i < PAGE; i++) {
            int index = page * PAGE + i;
            boolean used = index < files.size();
            tiles[i].frame.setVisibility(used ? VISIBLE : GONE);
            tiles[i].describe(used && labels != null ? labels.get(index) : null,
                    used && dimmed != null && dimmed.get(index));
        }
    }

    private void loadPage() {
        int id = ++request;
        showLabels();
        for (int i = 0; i < PAGE; i++) {
            ImageView cell = tiles[i].image;
            int index = page * PAGE + i;
            // Dunkle Fläche, bis das Bild da ist, sonst wäre die markierte Kachel ganz gelb
            cell.setImageDrawable(index < files.size() ? new ColorDrawable(0xFF2C2C2E) : null);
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
