package de.technofrikus.rahmen;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Liest ein geteiltes iCloud-Album (Format ab iOS 27) über seinen Link, ohne Apple-Anmeldung.
 * Die Schnittstelle ist nicht dokumentiert, Ablauf siehe tools/album-test.py. Fehlermeldungen enthalten
 * nie Adressen, weil darin Zugangsschlüssel stehen.
 */
final class ICloudAlbum {
    /** Ein Foto im Album. Der Name hängt nur vom Inhalt ab: gleich in allen Alben, neu nach Bearbeitung. */
    static final class Item {
        final String fileName;
        final long added;
        private final String url;
        private final long size;

        Item(String fileName, long added, String url, long size) {
            this.fileName = fileName;
            this.added = added;
            this.url = url;
            this.size = size;
        }
    }

    private static final Pattern LINK =
            Pattern.compile("https://photos\\.icloud\\.com/shared/album/([A-Za-z0-9_-]{20,40})/?(?:[?#].*)?");
    private static final String PATH = "/database/1/com.apple.photos.cloud/production/";
    /** Beste Größe zuerst: JPEGMed hat 2048 Pixel an der langen Seite. */
    private static final String[] RENDITIONS = {"JPEGMed", "JPEGLarge", "JPEGFull", "Original", "JPEGThumb"};
    private static final int MAX_PAGES = 500;
    private static final int TIMEOUT_MS = 30_000;

    final String id;
    private final String token;
    private String title = "";

    private ICloudAlbum(String token) {
        this.token = token;
        this.id = hash(token, 12);
    }

    /** Liefert null, wenn die Zeile kein Album-Link ist. */
    static ICloudAlbum fromLink(String link) {
        Matcher m = LINK.matcher(link);
        return m.matches() ? new ICloudAlbum(m.group(1)) : null;
    }

    /** Name des Albums, bekannt nach resolve() oder list(). */
    String title() {
        return title;
    }

    /** Prüft den Link und holt Namen und Zugang zum Album. */
    JSONObject resolve() throws IOException, JSONException {
        JSONObject resolved = post("https://ckdatabasews.icloud.com" + PATH + "public/records/resolve?remapEnums=true",
                new JSONObject().put("shortGUIDs", new JSONArray().put(new JSONObject().put("value", token))))
                .getJSONArray("results").getJSONObject(0);
        if (resolved.isNull("anonymousPublicAccess")) {
            throw new IOException("Album nicht freigegeben " + resolved.optString("serverErrorCode"));
        }
        JSONObject share = resolved.optJSONObject("share");
        JSONObject fields = share == null ? null : share.optJSONObject("fields");
        JSONObject name = fields == null ? null : fields.optJSONObject("cloudkit.title");
        title = name == null || name.isNull("value") ? "" : name.optString("value").replaceAll("\\s+", " ").trim();
        return resolved;
    }

    /** Vollständige Liste, zuletzt hinzugefügte zuerst. Die Download-Adressen darin gelten 15 Minuten. */
    List<Item> list() throws IOException, JSONException {
        JSONObject resolved = resolve();
        JSONObject access = resolved.getJSONObject("anonymousPublicAccess");
        String host = access.getString("databasePartition").replaceAll("/+$", "");
        checkHost(host);
        String endpoint = host + PATH + "shared/records/query?remapEnums=true&publicAccessAuthToken="
                + URLEncoder.encode(access.getString("token"), "UTF-8");
        JSONObject query = new JSONObject()
                .put("zoneID", resolved.getJSONObject("zoneID"))
                .put("resultsLimit", 200)
                .put("query", new JSONObject()
                        .put("recordType", "CPLAssetAndMasterByAssetDateWithoutHiddenOrDeleted")
                        .put("filterBy", new JSONArray().put(new JSONObject()
                                .put("fieldName", "direction")
                                .put("comparator", "EQUALS")
                                .put("fieldValue", new JSONObject().put("value", "ASCENDING").put("type", "STRING")))));

        // Jedes Foto besteht aus CPLAsset (Daten, bearbeitete Fassung) und CPLMaster (Original),
        // beide können auf verschiedenen Seiten der Antwort stehen
        List<JSONObject> assets = new ArrayList<>();
        Map<String, JSONObject> masters = new HashMap<>();
        for (int page = 0; ; page++) {
            if (page == MAX_PAGES) {
                throw new IOException("Albumliste endet nicht");
            }
            JSONObject answer = post(endpoint, query);
            JSONArray records = answer.getJSONArray("records");
            for (int i = 0; i < records.length(); i++) {
                JSONObject record = records.getJSONObject(i);
                JSONObject fields = record.optJSONObject("fields");
                if (fields == null) {
                    throw new IOException("Unvollständige Albumliste");
                }
                if (record.optString("recordType").equals("CPLMaster")) {
                    masters.put(record.getString("recordName"), slim(fields));
                } else if (record.optString("recordType").equals("CPLAsset")) {
                    assets.add(slim(fields));
                }
            }
            if (records.length() == 0 || answer.isNull("continuationMarker")) {
                break;
            }
            query.put("continuationMarker", answer.getString("continuationMarker"));
        }

        List<Item> items = new ArrayList<>();
        for (JSONObject asset : assets) {
            JSONObject ref = asset.optJSONObject("masterRef");
            JSONObject master = ref == null ? null : masters.get(ref.optString("recordName"));
            Item item = asset.optLong("duration") > 0 ? null : item(asset, master);
            if (item != null) {
                items.add(item);
            }
        }
        Collections.sort(items, (a, b) -> Long.compare(b.added, a.added));
        return items;
    }

    /** Behält nur die benötigten Felder, das Gerät hat wenig Speicher. */
    private static JSONObject slim(JSONObject fields) throws JSONException {
        JSONObject out = new JSONObject();
        List<String> names = new ArrayList<>();
        Collections.addAll(names, "masterRef", "duration", "assetDate", "addedDate");
        for (String r : RENDITIONS) {
            names.add("res" + r + "Res");
            names.add("res" + r + "FileType");
        }
        for (String name : names) {
            JSONObject field = fields.optJSONObject(name);
            if (field != null) {
                out.put(name, field.opt("value"));
            }
        }
        return out;
    }

    private static Item item(JSONObject asset, JSONObject master) {
        // Bearbeitete Fotos tragen ihre Bilddaten selbst, sonst stehen sie beim Original
        for (JSONObject source : new JSONObject[] {asset, master}) {
            for (String r : RENDITIONS) {
                JSONObject res = source == null ? null : source.optJSONObject("res" + r + "Res");
                if (res == null || res.isNull("downloadURL") || res.isNull("fileChecksum")) {
                    continue;
                }
                String type = source.optString("res" + r + "FileType");
                if (!type.equals("public.jpeg") && !type.equals("public.png")) {
                    continue; // HEIC kann Android 7 nicht anzeigen
                }
                SimpleDateFormat date = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT);
                date.setTimeZone(TimeZone.getTimeZone("UTC"));
                String name = date.format(new Date(asset.optLong("assetDate")))
                        + "_" + hash(res.optString("fileChecksum"), 16) + ".jpg";
                String url = res.optString("downloadURL")
                        .replace("${f}", type.equals("public.png") ? "photo.png" : "photo.jpg");
                return new Item(name, asset.optLong("addedDate"), url, res.optLong("size"));
            }
        }
        return null;
    }

    /** Lädt in eine Zwischendatei und benennt sie erst um, wenn alles angekommen ist. */
    static void download(Item item, File target) throws IOException {
        checkHost(item.url);
        File part = new File(target.getPath() + ".part");
        HttpURLConnection c = open(item.url);
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("Foto: HTTP " + c.getResponseCode());
            }
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                copy(in, out);
            }
            if (item.size > 0 && part.length() != item.size) {
                throw new IOException("Foto unvollständig");
            }
            if (!part.renameTo(target)) {
                throw new IOException("Foto nicht speicherbar");
            }
        } finally {
            c.disconnect();
            part.delete();
        }
    }

    private static JSONObject post(String url, JSONObject body) throws IOException, JSONException {
        HttpURLConnection c = open(url);
        try {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/plain");
            c.setRequestProperty("Origin", "https://www.icloud.com");
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (c.getResponseCode() != 200) {
                throw new IOException("Albumliste: HTTP " + c.getResponseCode());
            }
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                copy(in, answer);
            }
            return new JSONObject(answer.toString("UTF-8"));
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        return c;
    }

    private static void checkHost(String url) throws IOException {
        URL u = new URL(url);
        if (!u.getProtocol().equals("https")
                || !(u.getHost().endsWith(".icloud.com") || u.getHost().endsWith(".icloud-content.com"))) {
            throw new IOException("Unerwartete Adresse in der Albumliste");
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[32768];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
    }

    private static String hash(String text, int length) {
        try {
            StringBuilder hex = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8))) {
                hex.append(String.format(Locale.ROOT, "%02x", b));
            }
            return hex.substring(0, length);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
