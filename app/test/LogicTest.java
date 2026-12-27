package de.technofrikus.rahmen;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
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

    public static void main(String[] args) throws Exception {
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

        // 21.6.2026 und 21.12.2026, Sonnenhöchststand bei 10° Ost um etwa 11:20 UTC
        check(Math.abs(Daylight.sunElevation(1782040920000L) - 62.4) < 0.3, "Sommer");
        check(Math.abs(Daylight.sunElevation(1797851880000L) - 15.6) < 0.3, "Winter");
        check(Daylight.brightness(1797807600000L, 0.1f, 0.5f) == 0.1f, "Nacht");
        check(Daylight.brightness(1782040920000L, 0.1f, 0.5f) == 0.5f, "Tag");
        check(Daylight.isBetween(23, 23, 6) && Daylight.isBetween(5, 23, 6) && !Daylight.isBetween(6, 23, 6)
                && !Daylight.isBetween(22, 23, 6) && Daylight.isBetween(0, 0, 7), "Nachtruhe");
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
