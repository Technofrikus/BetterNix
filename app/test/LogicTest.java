package de.technofrikus.rahmen;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Tests für die Teile ohne Android, Start mit app/test.sh. */
public class LogicTest {
    static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    static List<Integer> range(int from, int to) {
        List<Integer> r = new ArrayList<>();
        for (int i = from; i < to; i++) {
            r.add(i);
        }
        return r;
    }

    static void noDoubles(Deck<Integer> d, String what) {
        for (int i = 1; i < d.cards().size(); i++) {
            check(!d.cards().get(i).equals(d.cards().get(i - 1)), what + ": doppelt bei " + i);
        }
    }

    /** Ein Durchlauf mit zufällig großen Seiten: Jedes Foto kommt einmal, Zurückblättern zeigt dieselben Seiten. */
    static void pages(Random random) {
        Deck<Integer> d = new Deck<>(random);
        d.setShuffled(range(0, 60), new HashSet<>());
        List<List<Integer>> pages = new ArrayList<>();
        List<Integer> all = new ArrayList<>();
        while (!d.atEnd()) {
            int first = d.move(1);
            check(!d.isArranged(), "neue Seite ist offen");
            List<Integer> next = d.upcoming(12, x -> 0);
            int left = 60 - new HashSet<>(all).size() - 1;
            check(next.size() == Math.min(12, left) && Collections.disjoint(all, next), "Partner");
            check(all.containsAll(d.past(60, x -> 0)), "past nur Gezeigtes");
            Collections.shuffle(next, random);
            d.group(new ArrayList<>(next.subList(0, Math.min(next.size(), random.nextInt(4)))));
            check(d.shown().get(0) == first && d.isArranged(), "Seite steht fest");
            pages.add(d.shown());
            all.addAll(d.shown());
        }
        check(new HashSet<>(all).size() == 60 && new HashSet<>(all.subList(0, 45)).size() == 45, "jedes Foto kommt dran");
        for (int i = pages.size() - 2; i >= 0; i--) {
            check(d.move(-1).equals(pages.get(i).get(0)) && d.shown().equals(pages.get(i)), "zurück");
        }
        d.move(1);
        d.group(d.upcoming(2, x -> 0));
        List<Integer> page = d.shown();
        d.merge(range(0, 61));
        check(d.shown().equals(page) && d.upcoming(1, x -> 0).get(0) == 60, "Neues nach der Seite");
        d.remove(page.get(0));
        check(d.shown().equals(page.subList(1, 3)), "erstes Foto der Seite entfernt");
        d.remove(page.get(1));
        d.remove(page.get(2));
        check(d.move(1) == 60, "ganze Seite entfernt");
        d.jumpTo(page.get(0) == 5 ? 6 : 5);
        check(d.shown().size() == 1 && d.isArranged(), "ausgewähltes Foto allein");

        // Nur Fotos im erlaubten Abstand, die nächstgelegenen zuerst, nach der Collage weg aus dem Stapel
        d.setSorted(range(0, 100));
        d.move(1);
        check(d.upcoming(12, x -> x % 20 == 0 ? 0 : -1).equals(Arrays.asList(20, 40, 60, 80)), "nur passende");
        check(d.upcoming(3, x -> x < 50 ? -1 : 100 - x).equals(Arrays.asList(99, 98, 97)), "die nächsten zuerst");
        check(d.upcoming(12, x -> -1).isEmpty() && d.past(12, x -> 0).isEmpty(), "keine Partner");
        d.group(Arrays.asList(40, 80));
        check(d.shown().equals(Arrays.asList(0, 40, 80)) && d.cards().size() == 100 && d.move(1) == 1, "vorgezogen");
        check(d.upcoming(4, x -> x % 20 == 0 ? 0 : -1).equals(Arrays.asList(20, 60)), "Gezeigtes nicht noch einmal");
        check(d.past(4, x -> 0).isEmpty(), "vorige Seite hilft nicht aus");
        d.group(Collections.emptyList());
        d.move(1);
        check(d.past(4, x -> x).equals(Arrays.asList(0, 40, 80)), "Gezeigtes hilft aus");
        d.group(Arrays.asList(40));
        check(d.shown().equals(Arrays.asList(2, 40)) && d.move(1) == 3, "ausgeholfen");

        // Bevorzugte Fotos kommen mehrfach, aber nie auf einer Seite oder zwei Seiten hintereinander
        d.setShuffled(range(0, 60), new HashSet<>(range(0, 10)));
        List<Integer> before = new ArrayList<>();
        while (!d.atEnd()) {
            d.move(1);
            d.group(d.upcoming(2, x -> 0));
            check(new HashSet<>(d.shown()).size() == d.shown().size(), "doppelt auf einer Seite");
            check(d.atEnd() || Collections.disjoint(before, d.shown()), "auf zwei Seiten hintereinander");
            before = d.shown();
        }
    }

    static void days() {
        java.time.LocalDate start = java.time.LocalDate.of(1999, 12, 1);
        long first = Days.time("19991201-000000_0123456789abcdef.jpg");
        for (int i = 0; i < 12000; i++) {
            String date = start.plusDays(i).toString().replace("-", "");
            check(Days.time(date + "-235959_0123456789abcdef_r90.jpg") == first + i * 86400L + 86399, "Tag " + date);
        }
        long noon = first + 12 * 3600;
        check(Days.time("19991201-123456_0123456789abcdef.jpg") == noon + 34 * 60 + 56, "Uhrzeit");
        check(Days.time("IMG_1234.jpg") == Days.UNKNOWN, "ohne Datum");
        check(Days.distance(noon, noon + 300, 0) == 300 && Days.distance(noon + 300, noon, 0) == 300, "5 Minuten");
        check(Days.distance(first, first + 86399, 0) == 86399 && Days.distance(first, first - 1, 0) == -1, "selber Tag");
        check(Days.distance(first, first - 100, 1) == 100, "über Mitternacht");
        check(Days.distance(noon, first + 4 * 86400 - 1, 3) > 0 && Days.distance(noon, first + 4 * 86400, 3) == -1, "± 3");
        check(Days.distance(noon, noon + 59, 0) > 86399 && Days.distance(noon, noon + 60, 0) == 60, "Serie");
        check(Days.burst(noon, noon - 59) && !Days.burst(noon, noon + 60), "Serie erkannt");
        check(!Days.burst(Days.UNKNOWN, Days.UNKNOWN), "Serie ohne Datum");
        check(Days.distance(first, first + 366 * 86400L - 1, 365) > 0, "ein Jahr");
        check(Days.distance(Days.UNKNOWN, Days.UNKNOWN, 365) == -1, "unbekannt");
        check(Days.distance(Days.UNKNOWN, noon, Days.ANY) == 0, "egal");
    }

    public static void main(String[] args) throws Exception {
        days();
        for (int seed = 0; seed < 300; seed++) {
            Deck<Integer> d = new Deck<>(new Random(seed));
            check(d.move(1) == null && d.current() == null && d.atEnd(), "leer");
            Set<Integer> fresh = new HashSet<>(range(0, 10));
            d.setShuffled(range(0, 100), fresh);
            check(d.cards().size() == 120 && d.size() == 100, "Größe");
            for (int i = 0; i < 100; i++) {
                check(Collections.frequency(d.cards(), i) == (i < 10 ? 3 : 1), "Häufigkeit " + i);
            }
            noDoubles(d, "gemischt");
            for (int i = 0; i < 50; i++) {
                d.move(1);
            }
            int now = d.current();
            List<Integer> before = new ArrayList<>(d.cards().subList(0, 50));
            d.sprinkle(Collections.singletonList(77));
            check(d.current() == now && d.cards().subList(0, 50).equals(before), "Streuen ändert Vergangenes");
            check(d.cards().size() == 123, "gestreut");
            noDoubles(d, "gestreut");
            // Foto 200 neu, 50 und alle neuen weg
            List<Integer> later = range(10, 100);
            later.remove((Integer) 50);
            later.add(200);
            d.merge(later);
            check(d.size() == 90 && !d.cards().contains(50), "Bestand nach Abgleich");
            check(d.move(1) == 200, "Neues als nächstes");
            d.merge(range(0, 500));
            check(d.size() == 500 && d.current() != null, "viele neue");
            d.remove(d.current());
            check(d.size() == 499, "entfernt");
            d.jumpTo(3 == d.current() ? 4 : 3);
            check(d.current() == 3 || d.current() == 4, "Sprung");

            // Alles neu: keine Vervielfachung, letztes Bild kommt nicht gleich wieder
            Deck<Integer> s = new Deck<>(new Random(seed));
            s.setShuffled(range(0, 6), new HashSet<>(range(0, 6)));
            check(s.cards().size() == 6, "klein");
            while (!s.atEnd()) {
                s.move(1);
            }
            int last = s.current();
            s.setShuffled(range(0, 6), new HashSet<>());
            check(s.move(1) != last, "Wiederholung am Übergang");
            s.setSorted(range(0, 3));
            check(s.move(-1) == 2 && s.move(1) == 0 && s.move(0) == 0, "Blättern");
            Deck<Integer> one = new Deck<>(new Random(seed));
            one.merge(range(0, 1));
            check(one.move(1) == 0 && one.move(1) == 0 && one.move(-1) == 0, "einzelnes Foto");
            one.merge(new ArrayList<>());
            check(one.current() == null && one.move(1) == null, "geleert");
        }

        for (int seed = 0; seed < 300; seed++) {
            pages(new Random(seed));
        }

        // 21.6.2026 und 21.12.2026, Sonnenhöchststand bei 10° Ost um etwa 11:20 UTC
        check(Math.abs(Daylight.sunElevation(1782040920000L) - 59.9) < 0.3, "Sommer");
        check(Math.abs(Daylight.sunElevation(1797851880000L) - 13.0) < 0.3, "Winter");
        check(Daylight.brightness(1797807600000L, 0.1f, 0.5f) == 0.1f, "Nacht");
        check(Daylight.brightness(1782040920000L, 0.1f, 0.5f) == 0.5f, "Tag");
        check(Daylight.isBetween(23, 23, 6) && Daylight.isBetween(5, 23, 6) && !Daylight.isBetween(6, 23, 6)
                && !Daylight.isBetween(22, 23, 6) && Daylight.isBetween(0, 0, 7), "Nachtruhe");
        check(Daylight.isBetween(1350, 1350, 390) && Daylight.isBetween(389, 1350, 390)
                && !Daylight.isBetween(390, 1350, 390) && !Daylight.isBetween(1349, 1350, 390), "Nachtruhe halbe Stunden");
        check(Daylight.shade(0.04f, 0.04f) == 0 && Daylight.shade(0.5f, 0.04f) == 0 && Daylight.shade(0, 0.04f) == 1
                && Daylight.shade(0.01f, 0.04f) > Daylight.shade(0.02f, 0.04f), "Abdunkeln");
        check(Daylight.inSeason(12, 12, 12) && !Daylight.inSeason(11, 12, 12) && Daylight.inSeason(1, 11, 2)
                && !Daylight.inSeason(3, 11, 2), "Saison");

        if (args.length > 1) {
            boolean[][] qr = Qr.encode(args[1]);
            int cell = 8;
            int side = (Qr.SIZE + 8) * cell;
            BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < side; y++) {
                for (int x = 0; x < side; x++) {
                    int qx = x / cell - 4;
                    int qy = y / cell - 4;
                    boolean on = qx >= 0 && qy >= 0 && qx < Qr.SIZE && qy < Qr.SIZE && qr[qy][qx];
                    image.setRGB(x, y, on ? 0 : 0xFFFFFF);
                }
            }
            javax.imageio.ImageIO.write(image, "png", new File(args[0]));
        }
        System.out.println("Logik ok");
    }
}
