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
            Knock.Gesture gesture = knock.feed(Double.parseDouble(v[1]), Double.parseDouble(v[2]),
                    Double.parseDouble(v[3]), now);
            require(gesture != Knock.Gesture.POWER, "Aufnahme enthält kein langsames Doppelklopfen");
            if (gesture != Knock.Gesture.NONE) {
                found.add(now);
            }
        }
        System.out.println("Klopfen erkannt bei ms " + found);
        require(found.stream().filter(t -> t < 70_000).count() >= 11, "Doppelklopfen erkannt");
        require(found.stream().noneMatch(t -> t > 70_000), "Hantieren am Rahmen zählt nicht");

        Knock single = new Knock();
        boolean knocked = false;
        for (int i = 0; i < 60; i++) {
            knocked |= single.feed(0, 0, i == 10 ? 6 : 9.8, i * 30) != Knock.Gesture.NONE;
        }
        require(!knocked, "ein kurzer einzelner Schlag zählt nicht");
        require(pair(0, 3, 1, 13) == Knock.Gesture.NEXT, "schnelles Doppelklopfen oben");
        require(pair(3, 0, 1, 13) == Knock.Gesture.NEXT, "schnelles Doppelklopfen seitlich");
        require(pair(0, 3, 1, 22) == Knock.Gesture.POWER, "langsames Doppelklopfen oben");
        require(pair(-3, 0, 1, 28) == Knock.Gesture.POWER, "langsames Doppelklopfen seitlich");
        require(pair(3, 0, 0.27, 13) == Knock.Gesture.NEXT, "leiser zweiter Schlag beim Blättern");
        require(pair(3, 0, 0.27, 22) == Knock.Gesture.POWER, "leiser zweiter Schlag beim Schalten");
        require(pair(0, 3, 1, 18) == Knock.Gesture.NONE, "uneindeutiger Abstand");
        require(pair(0, 3, 1, 38) == Knock.Gesture.POWER, "Schalten bei rund einer Sekunde Abstand");
        require(pair(0, 3, 1, 45) == Knock.Gesture.POWER, "Schalten bei 1,2 Sekunden Abstand");
        require(pair(0, 3, 1, 46) == Knock.Gesture.NONE, "zwei weit auseinanderliegende Einzelschläge");
        require(pair(0, 3, 0.27, 9) == Knock.Gesture.NONE, "frühes Nachschwingen zählt nicht");
        require(pair(0, 0.8, 1, 13) == Knock.Gesture.NONE, "erster Schlag braucht die volle Schwelle");
        System.out.println("Klopferkennung ok");
    }

    private static Knock.Gesture pair(double x, double z, double secondStrength, int secondSample) {
        Knock knock = new Knock();
        for (int i = 0; i < 75; i++) {
            double strength = 0;
            if (i == 5) {
                strength = 1;
            } else if (i == secondSample) {
                strength = secondStrength;
            }
            Knock.Gesture gesture = knock.feed(strength * x, 0, strength * z, i * 30);
            if (gesture != Knock.Gesture.NONE) {
                return gesture;
            }
        }
        return Knock.Gesture.NONE;
    }

    private static void require(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
