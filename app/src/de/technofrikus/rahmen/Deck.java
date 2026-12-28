package de.technofrikus.rahmen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.ToIntFunction;

/**
 * Der Kartenstapel der Diashow. Jedes Foto kommt pro Durchlauf einmal, bevorzugte dreimal.
 * Mehrere Karten können zusammen eine Seite bilden, sie liegen dann ab index hintereinander.
 * Ohne Android-Klassen, Tests in app/test.
 */
final class Deck<T> {
    private static final int COPIES = 3;
    /** Bis zu so vielen neuen Fotos kommen sofort dran, mehr werden untergemischt. */
    private static final int SHOW_NEXT = 20;
    /** „An diesem Tag“ verteilt sich auf so viele der nächsten Bilder. */
    private static final int SOON = 90;

    private final Random random;
    private final List<T> cards = new ArrayList<>();
    private int index = -1;
    /** Karten auf der aktuellen Seite. */
    private int span = 1;
    /** Die aktuelle Seite steht fest und soll nicht neu zusammengestellt werden. */
    private boolean arranged;
    /** Größen der vorigen Seiten, die letzte zuerst. */
    private final Deque<Integer> earlier = new ArrayDeque<>();

    Deck(Random random) {
        this.random = random;
    }

    /** Feste Reihenfolge ohne Wiederholungen. */
    void setSorted(List<T> photos) {
        cards.clear();
        cards.addAll(photos);
        restart();
    }

    /** Mischt neu. fresh kommt dreimal, gleichmäßig verteilt, solange es weniger als die Hälfte ist. */
    void setShuffled(Collection<T> photos, Set<T> fresh) {
        List<T> last = shown();
        List<T> shuffled = new ArrayList<>(photos);
        Collections.shuffle(shuffled, random);
        int preferred = 0;
        for (T photo : shuffled) {
            preferred += fresh.contains(photo) ? 1 : 0;
        }
        cards.clear();
        restart();
        if (preferred * 2 >= shuffled.size()) {
            cards.addAll(shuffled);
        } else {
            for (int part = 0; part < COPIES; part++) {
                List<T> third = new ArrayList<>();
                for (int i = 0; i < shuffled.size(); i++) {
                    if (i % COPIES == part || fresh.contains(shuffled.get(i))) {
                        third.add(shuffled.get(i));
                    }
                }
                Collections.shuffle(third, random);
                cards.addAll(third);
            }
        }
        // Nicht zweimal dasselbe direkt hintereinander, auch nicht über das Ende des Stapels hinweg
        for (int i = 0; i < cards.size(); i++) {
            List<T> before = i == 0 ? last : cards.subList(i - 1, i);
            for (int j = i + 1; j < cards.size() && before.contains(cards.get(i)); j++) {
                Collections.swap(cards, i, j);
            }
        }
    }

    private void restart() {
        index = -1;
        earlier.clear();
        separate();
    }

    /** Streut Fotos zusätzlich unter die nächsten Bilder, wenn genug andere da sind. */
    void sprinkle(Collection<T> photos) {
        if (photos.size() * 4 > size()) {
            return;
        }
        for (T photo : photos) {
            for (int copy = 0; copy < COPIES; copy++) {
                insertSoon(photo, SOON);
            }
        }
    }

    private void insertSoon(T photo, int range) {
        int places = Math.min(range, cards.size() - index - span) + 1;
        for (int attempt = 0; attempt < 10; attempt++) {
            int at = index + span + random.nextInt(places);
            boolean doubled = at > 0 && cards.get(at - 1).equals(photo)
                    || at < cards.size() && cards.get(at).equals(photo);
            if (!doubled) {
                cards.add(at, photo);
                return;
            }
        }
    }

    /** Gleicht den Stapel mit dem aktuellen Bestand ab, ohne den Durchlauf neu zu beginnen. */
    void merge(Collection<T> photos) {
        Set<T> added = new LinkedHashSet<>(photos);
        added.removeAll(new HashSet<>(cards));
        retain(new HashSet<>(photos));
        List<T> fresh = new ArrayList<>(added);
        Collections.shuffle(fresh, random);
        if (fresh.size() <= SHOW_NEXT) {
            cards.addAll(index + span, fresh);
        } else {
            for (T photo : fresh) {
                insertSoon(photo, Integer.MAX_VALUE);
            }
        }
    }

    private void retain(Set<T> allowed) {
        List<T> kept = new ArrayList<>();
        int position = -1;
        int onPage = 0;
        for (int i = 0; i < cards.size(); i++) {
            if (allowed.contains(cards.get(i))) {
                kept.add(cards.get(i));
                if (i < index || i < index + span && onPage++ == 0) {
                    position = kept.size() - 1;
                }
            } else if (i < index) {
                earlier.clear();
            }
        }
        cards.clear();
        cards.addAll(kept);
        index = position;
        span = Math.max(1, onPage);
    }

    void remove(T photo) {
        Set<T> rest = new HashSet<>(cards);
        rest.remove(photo);
        retain(rest);
    }

    boolean atEnd() {
        return index + span >= cards.size();
    }

    /** Blättert um eine Seite vor (1) oder zurück (-1), im Kreis. Liefert ihr erstes Foto, null bei leerem Stapel. */
    T move(int step) {
        if (cards.isEmpty()) {
            return null;
        }
        if (step > 0) {
            if (index >= 0) {
                earlier.push(span);
            }
            index += span;
            if (index >= cards.size()) {
                index = 0;
                earlier.clear();
            }
            separate();
        } else if (step < 0) {
            arranged = !earlier.isEmpty();
            span = arranged ? earlier.pop() : 1;
            index = Math.floorMod(Math.max(index, 0) - span, cards.size());
        }
        index = Math.max(index, 0);
        return cards.get(index);
    }

    /**
     * Kommende Fotos als mögliche Partner, ohne die der aktuellen und der vorigen Seite. distance liefert den Abstand
     * zum aktuellen Foto, negativ: kommt nicht in Frage. Die nächstgelegenen stehen vorn, bei gleichem Abstand gilt
     * die Reihenfolge des Stapels.
     */
    List<T> upcoming(int count, ToIntFunction<T> distance) {
        return nearest(Math.min(index + span, cards.size()), cards.size(), count, distance);
    }

    /** Wie upcoming, aber in diesem Durchlauf schon gezeigte Fotos, die nicht noch einmal kommen. */
    List<T> past(int count, ToIntFunction<T> distance) {
        List<T> past = nearest(0, Math.max(0, index), cards.size(), distance);
        past.removeAll(new HashSet<>(cards.subList(Math.min(index + span, cards.size()), cards.size())));
        return new ArrayList<>(past.subList(0, Math.min(count, past.size())));
    }

    private List<T> nearest(int from, int to, int count, ToIntFunction<T> distance) {
        Set<T> seen = new HashSet<>(shown());
        seen.addAll(cards.subList(Math.max(0, index - (earlier.isEmpty() ? 0 : earlier.peek())), Math.max(0, index)));
        Map<Integer, List<T>> found = new TreeMap<>();
        for (T card : cards.subList(from, to)) {
            int away = distance.applyAsInt(card);
            if (away >= 0 && seen.add(card)) {
                found.computeIfAbsent(away, key -> new ArrayList<>()).add(card);
            }
        }
        List<T> nearest = new ArrayList<>();
        for (List<T> equal : found.values()) {
            nearest.addAll(equal.subList(0, Math.min(equal.size(), count - nearest.size())));
        }
        return nearest;
    }

    /** Zeigt partners zusammen mit dem aktuellen Foto: Sie rücken nach vorn und kommen nicht noch einmal. */
    void group(List<T> partners) {
        if (index < 0) {
            return;
        }
        span = 1;
        arranged = true;
        for (T partner : partners) {
            int at = cards.subList(index + span, cards.size()).indexOf(partner);
            if (at >= 0) {
                cards.add(index + span, cards.remove(index + span + at));
                span++;
            } else if (cards.contains(partner)) {
                cards.add(index + span, partner); // ausgeholfen
                span++;
            }
        }
        // Durch das Vorziehen kann ein gezeigtes Foto an den Anfang der nächsten Seite geraten
        int next = index + span;
        for (int i = next + 1; i < cards.size() && shown().contains(cards.get(next)); i++) {
            Collections.swap(cards, next, i);
        }
    }

    /** Die aktuelle Seite darf neu zusammengestellt werden. */
    void separate() {
        span = 1;
        arranged = false;
    }

    boolean isArranged() {
        return arranged;
    }

    /** Alle Fotos der aktuellen Seite. */
    List<T> shown() {
        return index < 0 ? new ArrayList<>() : new ArrayList<>(cards.subList(index, Math.min(index + span, cards.size())));
    }

    T current() {
        return index < 0 || index >= cards.size() ? null : cards.get(index);
    }

    /** Stellt das Foto als nächstes Bild ein und zeigt es allein. */
    void jumpTo(T photo) {
        if (!photo.equals(current())) {
            int at = cards.indexOf(photo);
            if (at >= 0) {
                index = at;
                earlier.clear();
            }
        }
        group(Collections.emptyList());
    }

    int size() {
        return new HashSet<>(cards).size();
    }

    List<T> cards() {
        return Collections.unmodifiableList(cards);
    }
}
