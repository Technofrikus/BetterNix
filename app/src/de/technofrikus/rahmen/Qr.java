package de.technofrikus.rahmen;

import java.nio.charset.StandardCharsets;

/** Kleiner QR-Code-Erzeuger: nur Version 3-L (29×29, bis 53 Zeichen), reicht für die Adresse des Rahmens. */
final class Qr {
    static final int SIZE = 29;
    private static final int DATA = 55;
    private static final int CHECK = 15;

    private final boolean[][] dark = new boolean[SIZE][SIZE]; // [y][x]
    private final boolean[][] fixed = new boolean[SIZE][SIZE];

    private Qr() {}

    /** Liefert [y][x], true ist schwarz. Ringsum gehören vier helle Felder Rand. */
    static boolean[][] encode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > DATA - 2) {
            throw new IllegalArgumentException("Text zu lang");
        }
        Qr qr = new Qr();
        qr.drawPatterns();
        qr.drawData(codewords(bytes));
        return qr.dark;
    }

    private static int[] codewords(byte[] bytes) {
        int[] all = new int[DATA + CHECK];
        // Kennung 0100, Länge (8 Bit), Daten, 0000: ergibt genau um vier Bit verschobene Bytes
        all[0] = 0x40 | bytes.length >> 4;
        int carry = bytes.length & 15;
        int n = 1;
        for (byte b : bytes) {
            all[n++] = carry << 4 | (b & 255) >> 4;
            carry = b & 15;
        }
        all[n++] = carry << 4;
        for (int pad = 0xEC; n < DATA; pad ^= 0xEC ^ 0x11) {
            all[n++] = pad;
        }
        // Reed-Solomon-Prüfbytes
        int[] divisor = new int[CHECK];
        divisor[CHECK - 1] = 1;
        for (int i = 0, root = 1; i < CHECK; i++, root = multiply(root, 2)) {
            for (int j = 0; j < CHECK; j++) {
                divisor[j] = multiply(divisor[j], root) ^ (j + 1 < CHECK ? divisor[j + 1] : 0);
            }
        }
        int[] rest = new int[CHECK];
        for (int i = 0; i < DATA; i++) {
            int factor = all[i] ^ rest[0];
            System.arraycopy(rest, 1, rest, 0, CHECK - 1);
            rest[CHECK - 1] = 0;
            for (int j = 0; j < CHECK; j++) {
                rest[j] ^= multiply(divisor[j], factor);
            }
        }
        System.arraycopy(rest, 0, all, DATA, CHECK);
        return all;
    }

    private static int multiply(int a, int b) {
        int product = 0;
        for (int i = 7; i >= 0; i--) {
            product = product << 1 ^ (product >>> 7) * 0x11D;
            product ^= (b >>> i & 1) * a;
        }
        return product;
    }

    private void set(int x, int y, boolean on) {
        dark[y][x] = on;
        fixed[y][x] = true;
    }

    private void drawPatterns() {
        for (int i = 0; i < SIZE; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        for (int[] c : new int[][] {{3, 3}, {SIZE - 4, 3}, {3, SIZE - 4}}) {
            for (int dy = -4; dy <= 4; dy++) {
                for (int dx = -4; dx <= 4; dx++) {
                    int x = c[0] + dx;
                    int y = c[1] + dy;
                    int ring = Math.max(Math.abs(dx), Math.abs(dy));
                    if (x >= 0 && x < SIZE && y >= 0 && y < SIZE) {
                        set(x, y, ring != 2 && ring != 4);
                    }
                }
            }
        }
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                set(22 + dx, 22 + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
            }
        }
        // Formatangabe: Fehlerkorrektur L, Maske 0
        int data = 1 << 3;
        int rest = data;
        for (int i = 0; i < 10; i++) {
            rest = rest << 1 ^ (rest >>> 9) * 0x537;
        }
        int bits = (data << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (bits >>> i & 1) != 0;
            if (i < 8) {
                set(8, i < 6 ? i : i + 1, on);
                set(SIZE - 1 - i, 8, on);
            } else {
                set(i == 8 ? 7 : 14 - i, 8, on);
                set(8, SIZE - 15 + i, on);
            }
        }
        set(8, SIZE - 8, true);
    }

    private void drawData(int[] codewords) {
        int bit = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) {
                right = 5;
            }
            for (int step = 0; step < SIZE; step++) {
                boolean upward = (right + 1 & 2) == 0;
                int y = upward ? SIZE - 1 - step : step;
                for (int x = right; x > right - 2; x--) {
                    if (!fixed[y][x]) {
                        boolean on = bit < codewords.length * 8
                                && (codewords[bit >>> 3] >>> 7 - (bit & 7) & 1) != 0;
                        dark[y][x] = on ^ (x + y) % 2 == 0;
                        bit++;
                    }
                }
            }
        }
    }
}
