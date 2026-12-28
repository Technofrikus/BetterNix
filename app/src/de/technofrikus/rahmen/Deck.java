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
 * Der Kartenstapel der Diashow. Jedes Foto kommt pro Durchlauf einmal. Vor index liegen die schon gezeigten.
 * Mehrere Karten können zusammen eine Seite bilden, sie liegen dann ab index hintereinander.
 * Ohne Android-Klassen, Tests in app/test.
 */
final class Deck<T> {
    /** Bis zu so vielen neuen Fotos kommen sofort dran, mehr werden untergemischt. */
    private static final int SHOW_NEXT = 20;

    private final Random random;
    private final List<T> cards = new ArrayList<>();
    private int index;
    /** Karten auf der aktuellen Seite. 0: Es gibt gerade keine, die nächste beginnt bei index. */
    private int span;
    /** Feste Reihenfolge statt gemischt. */
    private boolean sorted;
    /** Die aktuelle Seite steht fest und soll nicht neu zusammengestellt werden. */
    private boolean arranged;
    /** Größen der vorigen Seiten, die letzte zuerst. */
    private final Deque<Integer> earlier = new ArrayDeque<>();

    Deck(Random random) {
        this.random = random;
    }

    /** Beginnt mit rest in fester Reihenfolge. done war in diesem Durchlauf schon zu sehen. */
    void setSorted(List<T> done, List<T> rest) {
        restart(done, rest);
        sorted = true;
    }

    /** Beginnt mit rest in zufälliger Reihenfolge, die Fotos aus first zuerst. */
    void setShuffled(List<T> done, List<T> rest, Collection<T> first) {
        List<T> last = shown();
        List<T> shuffled = new ArrayList<>(rest);
        Collections.shuffle(shuffled, random);
        restart(done, shuffled);
        sorted = false;
        prefer(first);
        // Nicht zweimal dasselbe direkt hintereinander, auch nicht über das Ende des Stapels hinweg
        for (int i = index + 1; i < cards.size() && last.contains(cards.get(index)); i++) {
            Collections.swap(cards, index, i);
        }
    }

    private void restart(List<T> done, List<T> rest) {
        cards.clear();
        cards.addAll(done);
        index = cards.size();
        cards.addAll(rest);
        span = 0;
        arranged = false;
        earlier.clear();
    }

    /** Zieht Fotos nach vorn, die in diesem Durchlauf noch nicht dran waren. */
    void prefer(Collection<T> photos) {
        Set<T> wanted = new HashSet<>(photos);
        List<T> coming = cards.subList(Math.min(index + span, cards.size()), cards.size());
        List<T> later = new ArrayList<>(coming);
        later.removeAll(wanted);
        List<T> soon = new ArrayList<>(coming);
        soon.retainAll(wanted);
        soon.addAll(later);
        Collections.copy(coming, soon);
    }

    /**
     * Gleicht den Stapel mit dem aktuellen Bestand ab, ohne den Durchlauf neu zu beginnen. Hinzugekommene Fotos
     * aus done gelten als schon gezeigt.
     */
    void merge(Collection<T> photos, Collection<T> done) {
        Set<T> added = new LinkedHashSet<>(photos);
        added.removeAll(new HashSet<>(cards));
        retain(new HashSet<>(photos));
        List<T> old = new ArrayList<>(added);
        old.retainAll(new HashSet<>(done));
        cards.addAll(0, old);
        index += old.size();
        added.removeAll(new HashSet<>(old));
        List<T> fresh = new ArrayList<>(added);
        Collections.shuffle(fresh, random);
        if (fresh.size() <= SHOW_NEXT) {
            cards.addAll(index + span, fresh);
        } else {
            for (T photo : fresh) {
                int next = index + span;
                cards.add(next + random.nextInt(cards.size() - next + 1), photo);
            }
        }
    }

    private void retain(Set<T> allowed) {
        List<T> kept = new ArrayList<>();
        int before = 0;
        int onPage = 0;
        for (int i = 0; i < cards.size(); i++) {
            if (allowed.contains(cards.get(i))) {
                kept.add(cards.get(i));
                before += i < index ? 1 : 0;
                onPage += i >= index && i < index + span ? 1 : 0;
            } else if (i < index) {
                earlier.clear();
            }
        }
        cards.clear();
        cards.addAll(kept);
        index = before;
        span = onPage;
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
        if (step > 0 || step == 0 && span == 0) {
            if (span > 0) {
                earlier.push(span);
            }
            index += span;
            if (index >= cards.size()) {
                index = 0;
                earlier.clear();
            }
            span = 1;
            arranged = false;
        } else if (step < 0) {
            arranged = !earlier.isEmpty();
            span = arranged ? earlier.pop() : 1;
            index = Math.floorMod(index - span, cards.size());
        }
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
        List<T> past = nearest(0, index, cards.size(), distance);
        past.removeAll(new HashSet<>(cards.subList(Math.min(index + span, cards.size()), cards.size())));
        return new ArrayList<>(past.subList(0, Math.min(count, past.size())));
    }

    private List<T> nearest(int from, int to, int count, ToIntFunction<T> distance) {
        Set<T> seen = new HashSet<>(shown());
        seen.addAll(cards.subList(Math.max(0, index - (earlier.isEmpty() ? 0 : earlier.peek())), index));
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
        if (span == 0) {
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
        span = Math.min(span, 1);
        arranged = false;
    }

    boolean isArranged() {
        return arranged;
    }

    /** Alle Fotos der aktuellen Seite. */
    List<T> shown() {
        return new ArrayList<>(cards.subList(index, index + span));
    }

    /** Null, wenn es gerade keine Seite gibt. */
    T current() {
        return span == 0 ? null : cards.get(index);
    }

    /**
     * Stellt das Foto als aktuelles Bild ein und zeigt es allein. Gemischt geht es danach weiter wie zuvor, in fester
     * Reihenfolge ab diesem Foto.
     */
    void jumpTo(T photo) {
        int at = cards.indexOf(photo);
        if (at >= 0 && (span != 1 || at != index)) {
            boolean onPage = at >= index && at < index + span;
            if (sorted && !onPage) {
                index = at;
                earlier.clear();
            } else {
                cards.remove(at);
                if (at < index) {
                    index--;
                    earlier.clear();
                } else if (onPage) {
                    span--;
                }
                if (span > 0) {
                    earlier.push(span);
                }
                index += span;
                cards.add(index, photo);
            }
            span = 1;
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
