package de.technofrikus.rahmen;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Prüft die Klopferkennung an einer Aufnahme vom Rahmen (28.12.2026), Start mit app/test.sh.
 * Bis 70 s etwa zwölfmal doppelt geklopft, danach kleine Erschütterungen, ab 183 s Rahmen bewegt und gedreht.
 */
public final class KnockTest {
    public static void main(String[] args) throws Exception {
        Knock knock = new Knock();
        List<Long> found = new ArrayList<>();
        for (String line : Files.readAllLines(Paths.get(args[0]))) {
            String[] v = line.split(",");
            long now = Long.parseLong(v[0]);
            if (knock.feed(Double.parseDouble(v[1]), Double.parseDouble(v[2]), Double.parseDouble(v[3]), now)) {
                found.add(now);
            }
        }
        System.out.println("Klopfen erkannt bei ms " + found);
        require(found.stream().filter(t -> t < 70_000).count() >= 11, "Doppelklopfen erkannt");
        require(found.stream().noneMatch(t -> t > 70_000), "Hantieren am Rahmen zählt nicht");

        Knock single = new Knock();
        boolean knocked = false;
        for (int i = 0; i < 60; i++) {
            knocked |= single.feed(0, 0, i == 10 ? 6 : 9.8, i * 30);
        }
        require(!knocked, "ein kurzer einzelner Schlag zählt nicht");
        System.out.println("Klopferkennung ok");
    }

    private static void require(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
