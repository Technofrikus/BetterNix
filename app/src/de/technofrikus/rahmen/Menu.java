package de.technofrikus.rahmen;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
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
    }

    /** So viele Zeilen passen im Querformat mit Überschrift und Fußzeile auf den Bildschirm. */
    private static final int VISIBLE_ROWS = 14;
    private static final int REFRESH_MS = 1000;

    private final TextView title;
    private final TextView[] views = new TextView[VISIBLE_ROWS];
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
        setBackgroundColor(0xE0181818);
        setPadding(48, 28, 48, 28);
        title = text(34);
        addView(title);
        for (int i = 0; i < VISIBLE_ROWS; i++) {
            views[i] = text(28);
            views[i].setPadding(24, 7, 24, 7);
            views[i].setSingleLine();
            addView(views[i], new LayoutParams(860, LayoutParams.WRAP_CONTENT));
        }
        footer = text(20);
        footer.setTextColor(0xFFAAAAAA);
        addView(footer, new LayoutParams(860, LayoutParams.WRAP_CONTENT));
        setVisibility(GONE);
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
        heading = newHeading;
        rows = newRows;
        info = newInfo;
        back = newBack;
        selected = 0;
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
            views[i].setVisibility(at < rows.size() ? VISIBLE : GONE);
            if (at >= rows.size()) {
                continue;
            }
            Row row = rows.get(at);
            boolean active = at == selected;
            String value = row.value == null ? "" : row.value.get();
            SpannableStringBuilder line = new SpannableStringBuilder(row.text.get());
            if (row.value != null) {
                line.append(":  ");
            }
            if (active && row.change != null) {
                arrow(line, "◀  ", row.possible.test(-1));
                line.append(value);
                arrow(line, "  ▶", row.possible.test(1));
            } else {
                line.append(value);
            }
            views[i].setText(line);
            views[i].setTextColor(active ? Color.BLACK : Color.WHITE);
            views[i].setBackgroundColor(active ? 0xFFFFB300 : Color.TRANSPARENT);
        }
        footer.setText(info.get());
        postDelayed(tick, REFRESH_MS);
    }
}
