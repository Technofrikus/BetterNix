package de.technofrikus.rahmen;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.function.Function;

/**
 * Kleine Seite im Heimnetz zum Einfügen eines Album-Links. Läuft nur, solange der QR-Code zu sehen ist,
 * und antwortet nur unter der zufälligen Adresse aus dem QR-Code.
 */
final class AlbumServer {
    private static final String TAG = "Rahmen";
    private static final int MAX_BYTES = 16_384;
    private static final int TIMEOUT_MS = 10_000;
    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyz23456789";

    private final ServerSocket socket;
    private final String path;
    private final Function<String, String> onLink;

    /** onLink bekommt den eingefügten Text und liefert die Antwort für die Seite, im Hintergrund-Thread. */
    AlbumServer(InetAddress address, Function<String, String> onLink) throws IOException {
        this.onLink = onLink;
        socket = new ServerSocket(0, 5, address);
        SecureRandom random = new SecureRandom();
        StringBuilder secret = new StringBuilder("/");
        for (int i = 0; i < 8; i++) {
            secret.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        path = secret.toString();
        Thread thread = new Thread(this::serve, "albumserver");
        thread.setDaemon(true);
        thread.start();
    }

    String url() {
        return "http://" + socket.getInetAddress().getHostAddress() + ":" + socket.getLocalPort() + path;
    }

    void stop() {
        try {
            socket.close();
        } catch (IOException e) {
            Log.w(TAG, "Album-Seite: " + e);
        }
    }

    private void serve() {
        while (!socket.isClosed()) {
            try (Socket client = socket.accept()) {
                client.setSoTimeout(TIMEOUT_MS);
                answer(client);
            } catch (IOException | RuntimeException e) {
                if (!socket.isClosed()) {
                    Log.w(TAG, "Album-Seite: " + e);
                }
            }
        }
    }

    private void answer(Socket client) throws IOException {
        InputStream in = client.getInputStream();
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        while (!head.toString("ISO-8859-1").endsWith("\r\n\r\n")) {
            int b = in.read();
            if (b < 0 || head.size() > MAX_BYTES) {
                return;
            }
            head.write(b);
        }
        String[] lines = head.toString("ISO-8859-1").split("\r\n");
        String[] request = lines[0].split(" ");
        if (request.length < 2 || !request[1].equals(path)) {
            send(client, "404 Not Found", "");
            return;
        }
        String message = "";
        if (request[0].equals("POST")) {
            int length = 0;
            for (String line : lines) {
                if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                    length = Integer.parseInt(line.substring(15).trim());
                }
            }
            if (length < 0 || length > MAX_BYTES) {
                send(client, "413 Payload Too Large", "");
                return;
            }
            byte[] body = new byte[length];
            for (int n = 0; n < length; ) {
                int count = in.read(body, n, length - n);
                if (count < 0) {
                    return;
                }
                n += count;
            }
            String form = new String(body, StandardCharsets.UTF_8);
            message = onLink.apply(form.startsWith("link=") ? URLDecoder.decode(form.substring(5), "UTF-8") : "");
        }
        send(client, "200 OK", page(message));
    }

    private static void send(Socket client, String status, String html) throws IOException {
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n";
        client.getOutputStream().write(head.getBytes(StandardCharsets.ISO_8859_1));
        client.getOutputStream().write(body);
        client.getOutputStream().flush();
    }

    private static String page(String message) {
        String safe = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<!DOCTYPE html><html lang=de><meta charset=utf-8>"
                + "<meta name=viewport content=\"width=device-width,initial-scale=1\"><title>Bilderrahmen</title>"
                + "<style>body{font:18px -apple-system,sans-serif;max-width:32em;margin:2em auto;padding:0 1em}"
                + "textarea,button{font:inherit;width:100%;box-sizing:border-box;padding:.7em;border-radius:.6em}"
                + "textarea{border:1px solid #999}button{margin-top:1em;border:0;background:#ffb300}"
                + ".m{background:#eee;color:#000;padding:.8em;border-radius:.6em}"
                + "@media(prefers-color-scheme:dark){body{background:#111;color:#eee}}</style>"
                + "<h1>Album hinzufügen</h1>"
                + (safe.isEmpty() ? "" : "<p class=m>" + safe + "</p>")
                + "<p>In der Fotos-App: geteiltes Album öffnen, Album verwalten, „Jeder mit dem Link“ erlauben, "
                + "Link kopieren und hier einfügen.</p>"
                + "<form method=post><textarea name=link rows=3 required autocapitalize=off autocorrect=off "
                + "placeholder=\"https://photos.icloud.com/shared/album/…\"></textarea>"
                + "<button>Auf den Rahmen holen</button></form></html>";
    }
}
