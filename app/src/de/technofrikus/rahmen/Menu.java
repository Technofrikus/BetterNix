package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

/** Menü für die Fernbedienung: hoch/runter wählt eine Zeile, links/rechts ändert sie, OK führt sie aus. */
final class Menu extends LinearLayout {
    static final class Row {
        private final Supplier<String> text;
        private final Supplier<String> value;
        private final IntConsumer change;
        private final Runnable ok;
        /** Ob es in Richtung -1 oder 1 weitergeht. */
        private IntPredicate possible = step -> true;
        private boolean submenu;

        private Row(Supplier<String> text, Supplier<String> value, IntConsumer change, Runnable ok) {
            this.text = text;
            this.value = value;
            this.change = change;
            this.ok = ok;
        }

        /** Zeile mit änderbarem Wert; OK schaltet weiter oder führt ok aus. */
        static Row choice(Supplier<String> text, Supplier<String> value, IntConsumer change, Runnable ok) {
            return new Row(text, value, change, ok);
        }

        /** Für Werte mit Anfang und Ende: Dort verschwindet der Pfeil. */
        Row limited(IntPredicate possible) {
            this.possible = possible;
            return this;
        }

        static Row action(Supplier<String> text, Runnable ok) {
            return new Row(text, null, null, ok);
        }

        /** Zeile, die mit OK oder rechts ein Untermenü öffnet; summary zeigt, was darin eingestellt ist. */
        static Row submenu(String text, Supplier<String> summary, Runnable open) {
            Row row = new Row(() -> text, summary, step -> {
                if (step > 0) {
                    open.run();
                }
            }, open);
            row.submenu = true;
            return row;
        }
    }

    /** So viele Zeilen passen im Querformat mit Überschrift und Fußzeile auf den Bildschirm. */
    private static final int VISIBLE_ROWS = 14;
    private static final int REFRESH_MS = 1000;
    private static final int WIDTH = 860;
    static final int ACCENT = 0xFFFFB300;
    static final int GREY = 0xFFAAAAAA;
    /** Nebentext auf der markierten Zeile. */
    private static final int DARK = 0xFF4A3400;

    /** Eine Zeile auf dem Bildschirm: links der Name, rechts der Wert, ganz rechts der Pfeil. */
    private final class Line {
        final View divider = new View(getContext());
        final LinearLayout box = new LinearLayout(getContext());
        final TextView label = text(28);
        final TextView value = text(28);
        final TextView mark = text(28);
        final GradientDrawable background = rounded(Color.TRANSPARENT, 16);

        Line() {
            divider.setBackgroundColor(0x33FFFFFF);
            LayoutParams line = new LayoutParams(WIDTH - 48, 2);
            line.setMargins(24, 12, 24, 12);
            Menu.this.addView(divider, line);
            label.setPadding(24, 8, 24, 8);
            value.setPadding(0, 8, 0, 8);
            mark.setPadding(0, 8, 0, 8);
            mark.setGravity(Gravity.CENTER);
            label.setSingleLine();
            value.setSingleLine();
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setBackground(background);
            box.addView(label, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            box.addView(value);
            box.addView(mark, new LayoutParams(56, LayoutParams.WRAP_CONTENT));
            Menu.this.addView(box, new LayoutParams(WIDTH, LayoutParams.WRAP_CONTENT));
        }

        /** separate: Ein Strich trennt Untermenüs von anderen Zeilen. */
        void show(Row row, boolean active, boolean separate) {
            box.setVisibility(VISIBLE);
            divider.setVisibility(separate ? VISIBLE : GONE);
            background.setColor(active ? ACCENT : Color.TRANSPARENT);
            int color = active ? Color.BLACK : Color.WHITE;
            label.setText(row.text.get());
            label.setTextColor(color);
            boolean changeable = row.change != null && !row.submenu;
            SpannableStringBuilder text = new SpannableStringBuilder();
            if (active && changeable) {
                arrow(text, "◀   ", row.possible.test(-1));
            }
            text.append(row.value == null ? "" : row.value.get());
            value.setText(text);
            value.setTextSize(row.submenu ? 22 : 28);
            value.setTextColor(!row.submenu ? color : active ? DARK : GREY);
            mark.setText(row.submenu ? "›" : active && changeable && row.possible.test(1) ? "▶" : "");
            mark.setTextSize(row.submenu ? 34 : 28);
            // Der Pfeil eines Untermenüs ist höher als die Zeile, ohne diesen Ausgleich würde sie wachsen
            mark.setPadding(0, row.submenu ? 0 : 8, 0, row.submenu ? 4 : 8);
            mark.setTextColor(color);
        }

        void hide() {
            box.setVisibility(GONE);
            divider.setVisibility(GONE);
        }
    }

    private final TextView title;
    private final Line[] lines = new Line[VISIBLE_ROWS];
    private final TextView footer;
    private final Runnable tick = this::refresh;
    private String heading;
    private List<Row> rows;
    private Supplier<String> info;
    private Runnable back;
    private int selected;

    Menu(Context context) {
        super(context);
        setOrientation(VERTICAL);
        GradientDrawable panel = rounded(0xF01C1C1E, 36);
        panel.setStroke(2, 0x26FFFFFF);
        setBackground(panel);
        setPadding(40, 28, 40, 28);
        title = text(34);
        title.setPadding(24, 8, 24, 20);
        addView(title);
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            lines[i] = new Line();
        }
        footer = text(20);
        footer.setTextColor(GREY);
        footer.setPadding(24, 20, 24, 4);
        addView(footer, new LayoutParams(WIDTH, LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
    }

    static GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(radius);
        return shape;
    }

    private TextView text(int size) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        view.setPadding(24, 10, 24, 10);
        view.setGravity(Gravity.START);
        return view;
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    /** back: was die Zurück-Taste tut. */
    void open(String newHeading, List<Row> newRows, Supplier<String> newInfo, Runnable newBack) {
        open(newHeading, newRows, newInfo, newBack, 0);
    }

    /** row: die Zeile, die zuerst markiert ist. */
    void open(String newHeading, List<Row> newRows, Supplier<String> newInfo, Runnable newBack, int row) {
        heading = newHeading;
        rows = newRows;
        info = newInfo;
        back = newBack;
        selected = row;
        setVisibility(VISIBLE);
        bringToFront();
        refresh();
    }

    void close() {
        removeCallbacks(tick);
        setVisibility(GONE);
    }

    void onKey(int code) {
        Row row = rows.get(selected);
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
                back.run();
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                selected = Math.max(0, selected - 1);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                selected = Math.min(rows.size() - 1, selected + 1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (row.change != null) {
                    row.change.accept(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                }
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (row.ok != null) {
                    row.ok.run();
                }
                break;
            default:
        }
        if (isOpen()) {
            refresh();
        }
    }

    /** Ein fehlender Pfeil behält seinen Platz, damit der Wert beim Umschalten nicht springt. */
    private static void arrow(SpannableStringBuilder line, String text, boolean shown) {
        int from = line.length();
        line.append(text);
        if (!shown) {
            line.setSpan(new ForegroundColorSpan(Color.TRANSPARENT), from, line.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private void refresh() {
        removeCallbacks(tick);
        // Passt nicht alles auf den Bildschirm, zeigt die Überschrift, dass es weitergeht
        title.setText(rows.size() > VISIBLE_ROWS
                ? heading + "   (" + (selected + 1) + " von " + rows.size() + ")" : heading);
        int first = Math.max(0, Math.min(selected - VISIBLE_ROWS / 2, rows.size() - VISIBLE_ROWS));
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            int at = first + i;
            if (at >= rows.size()) {
                lines[i].hide();
                continue;
            }
            Row row = rows.get(at);
            lines[i].show(row, at == selected, i > 0 && row.submenu != rows.get(at - 1).submenu);
        }
        footer.setText(info.get());
        postDelayed(tick, REFRESH_MS);
    }
}
