This file is a merged representation of the entire codebase, combined into a single document by Repomix.

# File Summary

## Purpose
This file contains a packed representation of the entire repository's contents.
It is designed to be easily consumable by AI systems for analysis, code review,
or other automated processes.

## File Format
The content is organized as follows:
1. This summary section
2. Repository information
3. Directory structure
4. Repository files (if enabled)
5. Multiple file entries, each consisting of:
  a. A header with the file path (## File: path/to/file)
  b. The full contents of the file in a code block

## Usage Guidelines
- This file should be treated as read-only. Any changes should be made to the
  original repository files, not this packed version.
- When processing this file, use the file path to distinguish
  between different files in the repository.
- Be aware that this file may contain sensitive information. Handle it with
  the same level of security as you would the original repository.

## Notes
- Some files may have been excluded based on .gitignore rules and Repomix's configuration
- Binary files are not included in this packed representation. Please refer to the Repository Structure section for a complete list of file paths, including binary files
- Files matching patterns in .gitignore are excluded
- Files matching default ignore patterns are excluded
- Files are sorted by Git change count (files with more changes are at the bottom)

# Directory Structure
```
.github/
  workflows/
    android.yml
app/
  src/
    main/
      assets/
        domains.json
      java/
        cz/
          reader/
            catalog/
              Api.java
              FileNames.java
              MainActivity.java
              Vault.java
      res/
        drawable/
          ic_launcher_background.xml
          ic_launcher_foreground.xml
        mipmap-anydpi-v26/
          ic_launcher.xml
      AndroidManifest.xml
  build.gradle
gradle/
  wrapper/
    gradle-wrapper.jar
    gradle-wrapper.properties
.gitignore
build.gradle
gradle.properties
gradlew
gradlew.bat
LICENSE
README.md
settings.gradle
```

# Files

## File: .github/workflows/android.yml
```yaml
name: Android debug build
on: [push, workflow_dispatch]
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: android-actions/setup-android@v3
      - run: sdkmanager 'platforms;android-35' 'build-tools;35.0.0'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.11.1'
      - run: gradle --no-daemon :app:assembleDebug :app:lintDebug
      - uses: actions/upload-artifact@v4
        with:
          name: android-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
```

## File: app/src/main/assets/domains.json
```json
{
  "success": 1,
  "domains": [
    {"domain": "z-library.sk", "contentAvailable": true, "isRedirector": false},
    {"domain": "1lib.sk", "contentAvailable": true, "isRedirector": false},
    {"domain": "article.sk", "contentAvailable": true, "isRedirector": false},
    {"domain": "articles.sk", "contentAvailable": true, "isRedirector": false},
    {"domain": "proxy.zlibraryproxies.workers.dev", "contentAvailable": true, "isRedirector": false},
    {"domain": "z-lib.sk"},
    {"domain": "z-lib.fm"},
    {"domain": "z-lib.gd"},
    {"domain": "z-lib.gl"},
    {"domain": "z-lib.bz"},
    {"domain": "z-lib.do"},
    {"domain": "z-library.hn"},
    {"domain": "z-library.la"},
    {"domain": "german-books.sk"},
    {"domain": "spanish-books.sk"},
    {"domain": "frenchbooks.sk"},
    {"domain": "portuguese-books.sk"},
    {"domain": "italian-books.sk"},
    {"domain": "japanese-books.sk"},
    {"domain": "z-lib.fo"},
    {"domain": "thai-books.sk"},
    {"domain": "z-library.ec"},
    {"domain": "urdu-books.sk"},
    {"domain": "czechbooks.sk"},
    {"domain": "librella.fi"},
    {"domain": "librella.tw"},
    {"domain": "lexlib.fi"},
    {"domain": "lexlib.tw"},
    {"domain": "bookabooki.fi"},
    {"domain": "bookabooki.tw"},
    {"domain": "1lib.su"},
    {"domain": "zlib.by"},
    {"domain": "101ml.su"},
    {"domain": "zlib.re"}
  ]
}
```

## File: app/src/main/java/cz/reader/catalog/Api.java
```java
package cz.reader.catalog;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

final class Api {
    private static final String TAG = "ZLibApi";
    private static final String CACHE_FILE = "domains_cache.json";
    static final int LIMIT = 30;

    static final class Session {
        final String id, key;
        Session(String id, String key) {
            if (!id.matches("[0-9]{1,32}") || !key.matches("[A-Za-z0-9._~%+=/-]{1,512}"))
                throw new IllegalArgumentException("Server vrátil neplatnou relaci.");
            this.id = id;
            this.key = key;
        }
    }

    static final class Failure extends IOException {
        final int status;
        final boolean sessionExpired;

        Failure(int status, String message) {
            this(status, message, false);
        }

        Failure(int status, String message, boolean sessionExpired) {
            super(message);
            this.status = status;
            this.sessionExpired = sessionExpired;
        }
    }

    static String origin(String input) {
        String s = input.trim();
        URI u = URI.create(s.contains("://") ? s : "https://" + s);
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null ||
                u.getRawQuery() != null || u.getRawFragment() != null || !(u.getPath().isEmpty() || u.getPath().equals("/")) ||
                (u.getPort() != -1 && u.getPort() != 443)) {
            throw new IllegalArgumentException("Zadej HTTPS doménu bez cesty a bez portu.");
        }
        return "https://" + u.getHost().toLowerCase(Locale.ROOT);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String form(String... pairs) {
        StringJoiner j = new StringJoiner("&");
        for (int i = 0; i < pairs.length; i += 2) j.add(enc(pairs[i]) + "=" + enc(pairs[i + 1]));
        return j.toString();
    }

    static String val(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key, "");
    }

    static byte[] read(InputStream stream, int limit) throws IOException {
        if (stream == null) return new byte[0];
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                if (out.size() + n > limit) throw new IOException("Odpověď je příliš velká.");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    static final int BLOCKED = 513;
    static final String BLOCKED_TEXT = "Server je za ochranou proti robotům (HTTP 513) a API této aplikaci nevydá. Zvol jiné zrcadlo.";

    private static boolean looksLikeChallenge(String body) {
        String head = body.length() > 4096 ? body.substring(0, 4096) : body;
        if (head.matches("(?s)^\\s*[\\[{].*") || head.indexOf('<') < 0) return false;
        for (String m : new String[]{"Verifying your browser", "DiamWall", "/cdn-cgi/mitigation/", "__cf_chl", "Just a moment", "Checking your browser"}) {
            if (head.contains(m)) return true;
        }
        return false;
    }

    private static String extractError(JSONObject d) {
        if (d == null) return "";
        JSONArray errors = d.optJSONArray("errors");
        if (errors != null && errors.length() > 0) {
            Object first = errors.opt(0);
            if (first instanceof JSONObject) {
                String m = val((JSONObject) first, "message");
                if (m.isEmpty()) m = val((JSONObject) first, "error");
                if (!m.isEmpty()) return m.trim();
            } else if (first instanceof String) {
                String m = ((String) first).trim();
                if (!m.isEmpty()) return m;
            }
        }
        for (String key : new String[]{"error", "message", "msg"}) {
            String v = val(d, key).trim();
            if (!v.isEmpty() && !"false".equalsIgnoreCase(v) && !"0".equals(v)) return v;
        }
        JSONObject resp = d.optJSONObject("response");
        if (resp != null) return extractError(resp);
        return "";
    }

    private static boolean isRateLimited(int code, String msg) {
        if (code == 429) return true;
        if (msg == null || msg.isEmpty()) return false;
        String m = msg.toLowerCase(Locale.ROOT);
        return m.contains("too many logins") || m.contains("too many requests") || m.contains("try again later");
    }

    private static boolean isSessionRejected(int code, String msg) {
        if (code == 401 || code == 403) return true;
        if (msg == null || msg.isEmpty()) return false;
        String m = msg.toLowerCase(Locale.ROOT);
        return m.contains("invalid session") || m.contains("not logged") || m.contains("login required")
                || m.contains("unauthorized") || m.contains("remix_user");
    }

    private static Session sessionFrom(JSONObject d) {
        if (d == null) return null;
        JSONObject u = d.optJSONObject("response");
        if (u == null) u = d.optJSONObject("user");
        String id = val(u, "id");
        if (id.isEmpty()) id = val(u, "user_id");
        String key = val(u, "remix_userkey");
        if (key.isEmpty()) key = val(u, "user_key");
        return id.isEmpty() || key.isEmpty() ? null : new Session(id, key);
    }

    private static boolean sameOrigin(URI a, URI b) {
        if (!"https".equalsIgnoreCase(b.getScheme()) || b.getHost() == null || b.getUserInfo() != null) return false;
        if (!a.getHost().equalsIgnoreCase(b.getHost())) return false;
        int pa = a.getPort() == -1 ? 443 : a.getPort();
        int pb = b.getPort() == -1 ? 443 : b.getPort();
        return pa == pb;
    }

    private static JSONObject request(String url, String body, Session session, int timeout, boolean allowRetry) throws Exception {
        int attempts = allowRetry ? 2 : 1;
        for (int attempt = 0; attempt < attempts; attempt++) {
            try {
                return requestOnce(url, body, session, timeout);
            } catch (SocketTimeoutException | EOFException e) {
                if (attempt + 1 >= attempts || Thread.currentThread().isInterrupted()) throw e;
                Log.w(TAG, "Dočasná chyba spojení, opakuji požadavek: " + e.getClass().getSimpleName());
            }
        }
        throw new IOException("Požadavek selhal.");
    }

    private static JSONObject requestOnce(String url, String body, Session session, int timeout) throws Exception {
        URI currentUri = URI.create(url);
        String currentBody = body;
        Map<String, String> extraCookies = new LinkedHashMap<>();

        for (int hop = 0; hop <= 3; hop++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            Log.d(TAG, "HTTP " + (currentBody != null ? "POST" : "GET") + " " + currentUri.getHost() + currentUri.getPath());
            HttpsURLConnection c = (HttpsURLConnection) currentUri.toURL().openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(timeout);
                c.setReadTimeout(timeout);
                c.setRequestProperty("Accept", "application/json");
                c.setRequestProperty("User-Agent", "ZLibraryAndroidCatalog/0.1");
                if (currentUri.getPath() != null && currentUri.getPath().startsWith("/eapi/")) {
                    c.setRequestProperty("source", "zlibrary.android.catalog");
                }

                Map<String, String> cookies = new LinkedHashMap<>(extraCookies);
                if (session != null) {
                    cookies.put("remix_userid", session.id);
                    cookies.put("remix_userkey", session.key);
                }
                if (!cookies.isEmpty()) {
                    StringJoiner cj = new StringJoiner("; ");
                    for (Map.Entry<String, String> en : cookies.entrySet()) {
                        cj.add(en.getKey() + "=" + en.getValue());
                    }
                    c.setRequestProperty("Cookie", cj.toString());
                }

                if (currentBody != null) {
                    byte[] bytes = currentBody.getBytes(StandardCharsets.UTF_8);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setFixedLengthStreamingMode(bytes.length);
                    c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                    try (OutputStream out = c.getOutputStream()) {
                        out.write(bytes);
                    }
                }

                int code = c.getResponseCode();
                Log.d(TAG, "HTTP odpověď: " + code + " Server=" + c.getHeaderField("Server") + " pro " + currentUri.getPath());

                List<String> setCookies = c.getHeaderFields().get("Set-Cookie");
                if (setCookies != null) {
                    for (String sc : setCookies) {
                        if (sc == null) continue;
                        String kv = sc.split(";", 2)[0].trim();
                        int eq = kv.indexOf('=');
                        if (eq > 0) {
                            String ckName = kv.substring(0, eq).trim();
                            String ckVal = kv.substring(eq + 1).trim();
                            if (!ckName.equals("remix_userid") && !ckName.equals("remix_userkey")) {
                                extraCookies.put(ckName, ckVal);
                            }
                        }
                    }
                }

                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = c.getHeaderField("Location");
                    if (location == null || location.trim().isEmpty()) {
                        throw new Failure(code, "Server přesměroval bez cílové adresy.");
                    }
                    URI nextUri;
                    try {
                        nextUri = currentUri.resolve(location.trim());
                    } catch (IllegalArgumentException e) {
                        throw new Failure(code, "Server vrátil neplatnou adresu přesměrování.");
                    }
                    if (!sameOrigin(currentUri, nextUri)) {
                        throw new Failure(code, "Server přesměrovává na jinou doménu (" + nextUri.getHost() + "). Ověř adresu v Nastavení.");
                    }
                    if (code == 301 || code == 302 || code == 303) currentBody = null;
                    currentUri = nextUri;
                    continue;
                }

                if (code == 429) {
                    throw new Failure(code, "Server dočasně omezil počet požadavků (HTTP 429). Zkus to později.");
                }

                boolean ok = code >= 200 && code < 300;
                String text = new String(read(ok ? c.getInputStream() : c.getErrorStream(), 4 * 1024 * 1024), StandardCharsets.UTF_8);
                JSONObject d;
                try {
                    d = new JSONObject(text);
                } catch (JSONException e) {
                    if (code == BLOCKED || looksLikeChallenge(text)) throw new Failure(BLOCKED, BLOCKED_TEXT);
                    Log.e(TAG, "Chyba při parsování JSON (HTTP " + code + ")", e);
                    throw new Failure(code, "Server nevrátil JSON (HTTP " + code + ").");
                }

                if (!ok) {
                    if (code == BLOCKED) throw new Failure(BLOCKED, BLOCKED_TEXT);
                    String serverMsg = extractError(d);
                    if (isRateLimited(code, serverMsg)) {
                        throw new Failure(429, "Server omezil přihlašování: " + serverMsg);
                    }
                    if (code == 401 || code == 403) {
                        String detail = serverMsg.isEmpty() ? "Relace není platná nebo vypršela." : serverMsg;
                        throw new Failure(code, "Přístup odmítnut (HTTP " + code + "): " + detail, true);
                    }
                    throw new Failure(code, serverMsg.isEmpty() ? "Server vrátil HTTP " + code + "." : serverMsg);
                }
                return d;
            } finally {
                c.disconnect();
            }
        }
        throw new Failure(300, "Příliš mnoho přesměrování na stejné doméně.");
    }

    static JSONObject json(String host, String path, String body, Session s) throws Exception {
        return json(host, path, body, s, body == null);
    }

    static JSONObject json(String host, String path, String body, Session s, boolean allowRetry) throws Exception {
        if (!path.startsWith("/") || path.startsWith("//")) throw new IllegalArgumentException("Neplatná cesta API.");
        JSONObject d = request(origin(host) + path, body, s, 12000, allowRetry);
        String err = extractError(d);
        if (!err.isEmpty() || "0".equals(val(d, "success")) || "false".equals(val(d, "success"))) {
            Log.w(TAG, "API odmítlo požadavek (" + path + "): " + err);
            boolean expired = isSessionRejected(200, err);
            String msg = err.isEmpty() ? "API požadavek odmítlo. Zkontroluj relaci nebo dostupnost serveru." : err;
            throw new Failure(200, msg, expired);
        }
        return d;
    }

    static Session login(String host, String email, String password) throws Exception {
        Log.i(TAG, "Zahájení přihlašování");
        String base = origin(host);
        String rpc = form("isModal", "true", "email", email, "password", password,
                "site_mode", "books", "action", "login", "gg_json_mode", "1", "redirectUrl", base + "/");
        Failure firstFailure = null;
        try {
            JSONObject d = request(base + "/rpc.php", rpc, null, 12000, false);
            Session s = sessionFrom(d);
            if (s != null) {
                Log.i(TAG, "Přihlášení přes rpc.php úspěšné");
                return s;
            }
            String err = extractError(d);
            if (isRateLimited(200, err)) {
                throw new Failure(429, "Příliš mnoho pokusů o přihlášení: " + err);
            }
            if (!err.isEmpty()) firstFailure = new Failure(200, err);
        } catch (Failure e) {
            Log.w(TAG, "rpc.php selhalo (HTTP " + e.status + "): " + e.getMessage());
            if (e.status == 429 || e.status == BLOCKED || isRateLimited(e.status, e.getMessage())) throw e;
            firstFailure = e;
        }

        Log.d(TAG, "Zkouším /eapi/user/login");
        try {
            JSONObject d = request(base + "/eapi/user/login", form("email", email, "password", password), null, 12000, false);
            Session s = sessionFrom(d);
            if (s != null) {
                Log.i(TAG, "Přihlášení přes /eapi/user/login úspěšné");
                return s;
            }
            String err = extractError(d);
            if (!err.isEmpty()) throw new Failure(200, err);
        } catch (Failure e) {
            if (e.status == 429 || e.status == BLOCKED || isRateLimited(e.status, e.getMessage())) throw e;
            if (e.getMessage() != null && !e.getMessage().isEmpty()) throw e;
        }

        if (firstFailure != null && firstFailure.getMessage() != null && !firstFailure.getMessage().isEmpty()) {
            throw firstFailure;
        }
        throw new Failure(200, "Přihlášení se nezdařilo. Zkontroluj údaje a doménu.");
    }

    static Session verifyImportedSession(String host, Session candidate) throws Exception {
        Log.i(TAG, "Ověřuji importovanou relaci");
        JSONObject d = json(host, "/eapi/user/profile", null, candidate, true);
        JSONObject user = d.optJSONObject("user");
        int success = d.optInt("success");
        if (success != 1 || user == null || user.isNull("downloads_today")) {
            throw new Failure(200, "Server nepotvrdil platnou relaci. Zkontroluj doménu a obě hodnoty.", true);
        }
        String id = val(user, "id");
        if (id.isEmpty()) id = val(user, "user_id");
        if (!id.isEmpty() && !id.equals(candidate.id)) {
            throw new Failure(200, "ID účtu v odpovědi nesouhlasí s importovanou relací.", true);
        }
        Log.i(TAG, "Importovaná relace ověřena");
        return candidate;
    }

    static JSONObject search(String host, Session s, String query, Set<String> langs, Set<String> formats, boolean articles, int page, String order) throws Exception {
        ArrayList<String> a = new ArrayList<>(Arrays.asList("message", query, "page", String.valueOf(page), "limit", String.valueOf(LIMIT)));
        int i = 0;
        for (String lang : langs) Collections.addAll(a, "languages[" + (i++) + "]", lang);
        if (!order.isEmpty()) Collections.addAll(a, "order", order);
        if (articles) Collections.addAll(a, "content_type", "article");
        else {
            i = 0;
            for (String ext : formats) Collections.addAll(a, "extensions[" + (i++) + "]", ext);
        }
        return json(host, "/eapi/book/search", form(a.toArray(new String[0])), s, true);
    }

    static JSONObject discover(String host, Session s, boolean recommended) throws Exception {
        return json(host, recommended ? "/eapi/user/book/recommended" : "/eapi/user/most-popular", null, s, true);
    }

    static Bitmap cover(String url, int maxPx) throws IOException {
        URI u;
        try { u = URI.create(url); } catch (IllegalArgumentException e) { return null; }
        if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null || (u.getPort() != -1 && u.getPort() != 443))
            return null;
        HttpsURLConnection c = (HttpsURLConnection) u.toURL().openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "ZLibraryAndroidCatalog/0.1");
            if (c.getResponseCode() != 200) return null;
            byte[] data = read(c.getInputStream(), 2 * 1024 * 1024);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= maxPx) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } finally {
            c.disconnect();
        }
    }

    static List<JSONObject> books(JSONObject data) {
        Object rows = data.opt("books");
        if (rows == null || rows == JSONObject.NULL || (rows instanceof JSONArray && ((JSONArray) rows).length() == 0)) {
            JSONObject exact = data.optJSONObject("exactMatch");
            if (exact != null) rows = exact.opt("books");
        }
        List<JSONObject> out = new ArrayList<>();
        if (rows instanceof JSONArray) {
            JSONArray a = (JSONArray) rows;
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) != null) out.add(a.optJSONObject(i));
        }
        if (rows instanceof JSONObject) {
            JSONObject o = (JSONObject) rows;
            if (!val(o, "id").isEmpty()) out.add(o);
            else for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                JSONObject b = o.optJSONObject(i.next());
                if (b != null) out.add(b);
            }
        }
        return out;
    }

    static boolean hasMore(JSONObject data, int page, int size) {
        JSONObject p = data.optJSONObject("pagination");
        long total = p == null ? data.optLong("exactBooksCount", -1) : p.optLong("total_items", -1);
        return total >= 0 ? (long) page * LIMIT < total : size >= LIMIT;
    }

    static JSONObject details(String host, Session s, JSONObject b) throws Exception {
        String id = val(b, "id"), hash = val(b, "hash");
        if (!id.matches("[0-9]+") || !hash.matches("[A-Za-z0-9_-]+"))
            throw new IOException("Záznam nemá ID a hash pro detail.");
        JSONObject d = json(host, "/eapi/book/" + id + "/" + hash, null, s, true).optJSONObject("book");
        if (d == null) throw new IOException("API nevrátilo detail knihy.");
        return d;
    }

    static void downloadBook(String host, Session s, JSONObject book, String extension, File staged) throws Exception {
        String id = val(book, "id"), hash = val(book, "hash");
        if (s == null || !id.matches("[0-9]+") || !hash.matches("[A-Za-z0-9_-]+"))
            throw new Failure(0, "Pro stažení je nutná relace, ID a hash knihy.");
        String base = origin(host);
        JSONObject response = json(base, "/eapi/book/" + id + "/" + hash + "/file", null, s, true);
        JSONObject file = response.optJSONObject("file");
        if (file == null || response.optInt("success") != 1)
            throw new Failure(0, "Server neposkytl soubor ke stažení.");
        if (!file.optBoolean("allowDownload", true))
            throw new Failure(0, "Server nepovolil stažení. Zkontroluj denní kvótu nebo oprávnění účtu.");
        String link = val(file, "downloadLink").trim();
        if (link.isEmpty()) throw new Failure(0, "Server neposkytl odkaz ke stažení.");
        String actual = val(file, "extension").trim();
        if (!actual.isEmpty() && !actual.equalsIgnoreCase(extension))
            throw new Failure(0, "Server nabídl jiný formát, než uvádí detail knihy.");
        URI uri = resolveDownload(URI.create(base + "/"), link);
        boolean allowCookie = true;
        final long maxBytes = 256L * 1024 * 1024;
        for (int hop = 0; hop <= 5; hop++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            boolean same = uri.getHost().equalsIgnoreCase(URI.create(base).getHost());
            allowCookie = allowCookie && same;
            HttpsURLConnection c = (HttpsURLConnection) uri.toURL().openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(12000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "ZLibraryAndroidCatalog/0.1");
                c.setRequestProperty("Accept-Encoding", "identity");
                if (allowCookie) {
                    c.setRequestProperty("Cookie", "remix_userid=" + s.id + "; remix_userkey=" + s.key);
                    if (uri.getPath() != null && uri.getPath().startsWith("/eapi/"))
                        c.setRequestProperty("source", "zlibrary.android.catalog");
                }
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    uri = resolveDownload(uri, c.getHeaderField("Location"));
                    continue;
                }
                if (code != 200) throw new Failure(code, "Stažení selhalo (HTTP " + code + ").");
                String type = Objects.toString(c.getContentType(), "").toLowerCase(Locale.ROOT);
                if (type.contains("html") || type.contains("json"))
                    throw new Failure(code, "Server vrátil chybovou stránku místo souboru.");
                long expected = c.getContentLengthLong(), count = 0;
                if (expected > maxBytes) throw new Failure(0, "Soubor překračuje limit 256 MiB.");
                try (BufferedInputStream in = new BufferedInputStream(c.getInputStream()); OutputStream out = new FileOutputStream(staged)) {
                    in.mark(512);
                    byte[] prefix = new byte[512];
                    int len = 0, n;
                    while (len < prefix.length && (n = in.read(prefix, len, prefix.length - len)) > 0) len += n;
                    in.reset();
                    String start = new String(prefix, 0, len, StandardCharsets.UTF_8).replace("\uFEFF", "").trim().toLowerCase(Locale.ROOT);
                    if (start.startsWith("<html") || start.startsWith("<!doctype html") || start.startsWith("<head") || start.startsWith("{"))
                        throw new Failure(code, "Server vrátil chybovou stránku místo souboru.");
                    if ("pdf".equals(extension) && !start.startsWith("%pdf-") ||
                            "epub".equals(extension) && (len < 4 || prefix[0] != 'P' || prefix[1] != 'K' || prefix[2] != 3 || prefix[3] != 4))
                        throw new Failure(code, "Obsah neodpovídá formátu souboru.");
                    byte[] buffer = new byte[65536];
                    while ((n = in.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        count += n;
                        if (count > maxBytes) throw new Failure(0, "Soubor překračuje limit 256 MiB.");
                        out.write(buffer, 0, n);
                    }
                }
                if (count == 0 || expected >= 0 && expected != count)
                    throw new Failure(0, "Stažený soubor je prázdný nebo neúplný.");
                if ("epub".equals(extension)) {
                    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(staged)) {
                        if (zip.getEntry("META-INF/container.xml") == null)
                            throw new Failure(0, "Stažený soubor není EPUB.");
                    } catch (java.util.zip.ZipException e) {
                        throw new Failure(0, "Stažený EPUB je poškozený.");
                    }
                }
                return;
            } finally {
                c.disconnect();
            }
        }
        throw new Failure(0, "Příliš mnoho přesměrování při stahování.");
    }

    private static URI resolveDownload(URI base, String link) throws Failure {
        try {
            if (link == null || link.trim().isEmpty()) throw new IllegalArgumentException();
            URI u = base.resolve(link.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null ||
                    u.getRawFragment() != null || (u.getPort() != -1 && u.getPort() != 443)) {
                throw new IllegalArgumentException();
            }
            return u;
        } catch (IllegalArgumentException e) {
            throw new Failure(0, "Server vrátil neplatnou HTTPS adresu souboru.");
        }
    }

    static boolean healthy(String host) throws Exception {
        return request(origin(host) + "/eapi/info/ok", null, null, 3500, true).optInt("success") == 1;
    }

    static JSONObject upstreamDirectory() throws Exception {
        return request("https://raw.githubusercontent.com/ZlibraryKO/zlibrary.koplugin/main/assets/domains.json", null, null, 4500, true);
    }

    static JSONObject directory(String host) throws Exception {
        return request(origin(host) + "/eapi/info/domains/singlelogin", null, null, 3500, true);
    }

    static void candidates(JSONObject d, Set<String> out) {
        if (d == null) return;
        JSONArray a = d.optJSONArray("domains");
        if (a == null) return;
        for (int i = 0; i < Math.min(80, a.length()); i++) {
            JSONObject item = a.optJSONObject(i);
            if (item == null || item.optBoolean("isRedirector") || !item.optBoolean("contentAvailable", true)) continue;
            String raw = item.optString("domain").trim().toLowerCase(Locale.ROOT);
            if (!raw.matches("[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}") || raw.endsWith(".workers.dev")) continue;
            try { out.add(origin(raw)); } catch (IllegalArgumentException ignored) { }
        }
    }

    static void loadCachedDomains(Context context, Set<String> out) {
        File cache = new File(context.getFilesDir(), CACHE_FILE);
        if (!cache.isFile()) return;
        try (FileInputStream in = new FileInputStream(cache)) {
            JSONObject d = new JSONObject(new String(read(in, 512 * 1024), StandardCharsets.UTF_8));
            candidates(d, out);
        } catch (Exception ignored) { }
    }

    static void saveCachedDomains(Context context, Collection<String> origins) {
        if (origins == null || origins.isEmpty()) return;
        try {
            JSONArray arr = new JSONArray();
            int count = 0;
            for (String o : origins) {
                if (count++ >= 80) break;
                String host = URI.create(origin(o)).getHost();
                arr.put(new JSONObject().put("domain", host).put("contentAvailable", true).put("isRedirector", false));
            }
            JSONObject root = new JSONObject().put("success", 1).put("domains", arr);
            File tmp = new File(context.getFilesDir(), CACHE_FILE + ".tmp");
            File dst = new File(context.getFilesDir(), CACHE_FILE);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(dst)) tmp.delete();
        } catch (Exception ignored) { }
    }
}
```

## File: app/src/main/java/cz/reader/catalog/FileNames.java
```java
package cz.reader.catalog;

import java.util.*;
import java.util.regex.*;

/**
 * Parses names like "Pride  Prejudice (Jane Austen) (z-library.sk, 1lib.sk, z-lib.sk).epub"
 * into title / author / sources / extension and renders them with a user template.
 *
 * Template tokens (the extension is always appended automatically):
 *   {title}  {author}  {authors}  {author_first}  {author_last}  {sources}
 * {author} is the first author as written, {authors} is the whole author field,
 * {author_first}/{author_last} are split from the first author ("Jane Austen" and "Austen, Jane" both work).
 */
final class FileNames {
    static final String DEFAULT = "{title} ({author})";
    static final String SAMPLE = "Pride  Prejudice (Jane Austen) (z-library.sk, 1lib.sk, z-lib.sk).epub";
    static final String[][] PRESETS = {
            {"Název (Autor)", "{title} ({author})"},
            {"Příjmení, Jméno - Název", "{author_last}, {author_first} - {title}"},
            {"Jméno Příjmení - Název", "{author} - {title}"},
            {"Autor - Název", "{authors} - {title}"},
    };

    static final class Parsed {
        final String title, author, sources, ext;
        Parsed(String title, String author, String sources, String ext) {
            this.title = title; this.author = author; this.sources = sources; this.ext = ext;
        }
    }

    private static final Pattern TOKEN = Pattern.compile("\\{([A-Za-z_]+)\\}");
    private static final Pattern TRAILING_GROUP = Pattern.compile("\\s*\\(([^()]*)\\)\\s*$");
    private static final Pattern DOMAIN_LIST = Pattern.compile(
            "^\\s*[a-z0-9-]+(\\.[a-z0-9-]+)+\\s*(,\\s*[a-z0-9-]+(\\.[a-z0-9-]+)+\\s*)*$", Pattern.CASE_INSENSITIVE);
    private static final Set<String> PARTICLES = new HashSet<>(Arrays.asList(
            "van", "von", "de", "del", "della", "der", "den", "di", "da", "du", "la", "le", "st.", "ter", "ten", "bin", "al", "el"));
    private static final Set<String> SUFFIXES = new HashSet<>(Arrays.asList("jr.", "jr", "sr.", "sr", "ii", "iii", "iv"));

    private FileNames() { }

    static Parsed parse(String fileName) {
        String s = fileName == null ? "" : fileName.trim();
        String ext = "";
        int dot = s.lastIndexOf('.');
        if (dot > 0 && s.length() - dot - 1 <= 5 && s.substring(dot + 1).matches("[A-Za-z0-9]+")) {
            ext = s.substring(dot + 1).toLowerCase(Locale.ROOT);
            s = s.substring(0, dot);
        }
        String sources = "";
        Matcher m = TRAILING_GROUP.matcher(s);
        if (m.find() && DOMAIN_LIST.matcher(m.group(1)).matches()) {
            sources = m.group(1).trim();
            s = s.substring(0, m.start());
        }
        String author = "", title = s.trim();
        m = TRAILING_GROUP.matcher(s);
        if (m.find() && m.start() > 0) {
            author = m.group(1).trim();
            title = s.substring(0, m.start()).trim();
        }
        return new Parsed(squash(title), squash(author), sources, ext);
    }

    /** Authors separated by ';' or, when there are several commas, by ','. A single "Last, First" stays one author. */
    static List<String> authors(String field) {
        List<String> out = new ArrayList<>();
        if (field == null || field.trim().isEmpty()) return out;
        for (String part : field.split(";")) {
            String p = part.trim();
            if (p.isEmpty()) continue;
            if (count(p, ',') > 1) { for (String q : p.split(",")) if (!q.trim().isEmpty()) out.add(q.trim()); }
            else out.add(p);
        }
        return out;
    }

    /** {first, last} of one author. */
    static String[] splitName(String author) {
        String a = squash(author);
        if (a.isEmpty()) return new String[]{"", ""};
        int comma = a.indexOf(',');
        if (comma >= 0) return new String[]{a.substring(comma + 1).trim(), a.substring(0, comma).trim()};
        String[] t = a.split(" ");
        int end = t.length;
        while (end > 1 && SUFFIXES.contains(t[end - 1].toLowerCase(Locale.ROOT))) end--;
        int start = end - 1;
        while (start > 1 && PARTICLES.contains(t[start - 1].toLowerCase(Locale.ROOT))) start--;
        if (start == 0) return new String[]{"", a};
        String first = join(t, 0, start);
        if (end < t.length) first += " " + join(t, end, t.length);
        return new String[]{first, join(t, start, end)};
    }

    static String format(String template, Parsed p) {
        String t = template == null || template.trim().isEmpty() ? DEFAULT : template;
        List<String> list = authors(p.author);
        String first = list.isEmpty() ? "" : list.get(0);
        String[] n = splitName(first);
        Map<String, String> values = new HashMap<>();
        values.put("title", p.title);
        values.put("authors", p.author);
        values.put("author_first", n[0]);
        values.put("author_last", n[1]);
        values.put("author", first);
        values.put("sources", p.sources);

        Matcher m = TOKEN.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String key = m.group(1);
            String val = values.getOrDefault(key, "");
            m.appendReplacement(sb, Matcher.quoteReplacement(val));
        }
        m.appendTail(sb);
        String base = clean(sb.toString());
        if (base.isEmpty()) base = "kniha";
        if (base.length() > 180) base = base.substring(0, 180).trim();
        return p.ext.isEmpty() ? base : base + "." + p.ext;
    }

    static String reformat(String fileName, String template) {
        return format(template, parse(fileName));
    }

    private static String clean(String s) {
        String r = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "");
        r = r.replaceAll("\\(\\s*\\)", "");
        r = squash(r);
        r = r.replaceAll("\\s*,(\\s*[-)\\]])", "$1");
        r = r.replaceAll("^[\\s,\\-.]+|[\\s,\\-.]+$", "");
        return squash(r);
    }

    private static String squash(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").trim(); }
    private static int count(String s, char c) { int n = 0; for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++; return n; }
    private static String join(String[] t, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) { if (b.length() > 0) b.append(' '); b.append(t[i]); }
        return b.toString();
    }
}
```

## File: app/src/main/java/cz/reader/catalog/MainActivity.java
```java
package cz.reader.catalog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.Html;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;

public final class MainActivity extends Activity {
    private static final String TAG = "ZLibMain";
    private static final int SAVE_BOOK = 4712;
    private static final int PRESSED_GREY = Color.rgb(220, 220, 220);

    private final ExecutorService downloads = Executors.newSingleThreadExecutor();
    private PendingDownload pendingDownload;
    private boolean downloading;
    private String downloadStatusText = "";
    private TextView detailDownloadInfo;

    private static final class PendingDownload {
        final String host, extension;
        final Api.Session session;
        final JSONObject book;
        PendingDownload(String host, Api.Session session, JSONObject book, String extension) {
            this.host = host; this.session = session; this.book = book; this.extension = extension;
        }
    }

    private static final String[] LANG = {"czech", "slovak", "english", "german", "french", "spanish", "italian", "polish", "ukrainian", "russian", "chinese", "japanese"};
    private static final String[] LANG_LABEL = {"Čeština", "Slovenština", "Angličtina", "Němčina", "Francouzština", "Španělština", "Italština", "Polština", "Ukrajinština", "Ruština", "Čínština", "Japonština"};
    private static final String[] FORMATS = {"EPUB", "PDF", "MOBI", "AZW", "AZW3", "FB2", "DJV", "DJVU", "TXT", "RTF", "CBZ", "LIT"};
    private static final String[] ORDER_LABELS = {"Nejlepší shoda", "Popularita", "Nejnověji přidané", "Název (A–Z)", "Název (Z–A)", "Rok (od nejnovějšího)", "Rok (od nejstaršího)"};
    private static final String[] ORDER_VALUES = {"", "popular", "date", "title", "title_desc", "year_desc", "year_asc"};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService probes = Executors.newFixedThreadPool(5);
    private final ExecutorService images = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> covers = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable periodic = new Runnable() {
        @Override public void run() {
            if (!host.isEmpty() && autoCheck) check(false, null);
            timer.postDelayed(this, 300000);
        }
    };
    private final LinkedHashSet<String> langs = new LinkedHashSet<>(), formats = new LinkedHashSet<>();
    private final ArrayList<JSONObject> results = new ArrayList<>();

    private SharedPreferences prefs;
    private Vault vault;
    private Api.Session session;
    private LinearLayout root, body;
    private ScrollView scroll;
    private TextView status;
    private EditText queryField;
    private Future<?> active, healthJob;
    private int generation, healthGeneration, page;
    private int searchScrollY, discoverScrollY;
    private String host = "", screen = "", query = "", health = "Neověřeno", resultKey = "", order = "";
    private boolean autoCheck, remember, article, more, recommended, showCovers, detailFromDiscover;
    private String nameFormat = FileNames.DEFAULT;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setWindowAnimations(0);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            getWindow().getDecorView().setForceDarkAllowed(false);
        }
        getWindow().getDecorView().setBackgroundColor(Color.WHITE);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        vault = new Vault(this);
        showCovers = prefs.getBoolean("covers", true);
        nameFormat = prefs.getString("namefmt", FileNames.DEFAULT);
        host = prefs.getString("host", "");
        autoCheck = prefs.getBoolean("auto", true);
        remember = prefs.getBoolean("remember", true);
        langs.addAll(prefs.getStringSet("languages", Collections.emptySet()));
        formats.addAll(prefs.getStringSet("formats", Collections.emptySet()));
        if (!host.isEmpty()) {
            try { session = vault.load(host); }
            catch (Exception e) { health = "Uložená relace není dostupná. Přihlas se znovu."; }
        }
        if (host.isEmpty()) settings();
        else if (session == null) login();
        else search();
    }

    @Override protected void onStart() { super.onStart(); timer.post(periodic); }
    @Override protected void onStop() { timer.removeCallbacks(periodic); super.onStop(); }

    @Override protected void onDestroy() {
        generation++; healthGeneration++;
        if (active != null) active.cancel(true);
        if (healthJob != null) healthJob.cancel(true);
        worker.shutdownNow(); probes.shutdownNow(); images.shutdownNow(); downloads.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (screen.equals("detail") && session != null) {
            if (detailFromDiscover) discover(); else search();
        } else if (screen.equals("import") && session == null) {
            login();
        } else if (!screen.equals("search") && session != null) {
            search();
        } else if (!screen.equals("login") && !host.isEmpty() && session == null) {
            login();
        } else {
            super.onBackPressed();
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (scroll != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            stepScroll(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (scroll != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private void stepScroll(int direction) {
        if (scroll == null) return;
        int step = Math.max(dp(120), (int) (scroll.getHeight() * 0.85f));
        scroll.scrollBy(0, direction * step);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private LinearLayout rowLayout() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        return v;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.BLACK);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    private void label(String s) { body.addView(text(s, 16)); }

    private void sectionTitle(String s) {
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(2));
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        body.addView(line, lp);
        TextView t = text(s, 18);
        t.setTypeface(null, Typeface.BOLD);
        body.addView(t);
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        return line;
    }

    private GradientDrawable shape(int fill, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(dp(strokeDp), Color.BLACK);
        g.setCornerRadius(dp(2));
        return g;
    }

    private void flat(View v, boolean invert, boolean selected) {
        StateListDrawable d = new StateListDrawable();
        if (selected) {
            d.addState(new int[]{android.R.attr.state_pressed}, shape(Color.DKGRAY, 2));
            d.addState(new int[]{}, shape(Color.BLACK, 2));
        } else {
            d.addState(new int[]{android.R.attr.state_pressed}, shape(invert ? Color.BLACK : PRESSED_GREY, 2));
            d.addState(new int[]{}, shape(Color.WHITE, 2));
        }
        v.setBackground(d);
        v.setStateListAnimator(null);
        v.setMinimumHeight(dp(48));
        if (v instanceof TextView) {
            if (selected) {
                ((TextView) v).setTextColor(Color.WHITE);
            } else if (invert) {
                ((TextView) v).setTextColor(new ColorStateList(
                        new int[][]{{android.R.attr.state_pressed}, {}},
                        new int[]{Color.WHITE, Color.BLACK}));
            } else {
                ((TextView) v).setTextColor(Color.BLACK);
            }
        }
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        return p;
    }

    private Button button(LinearLayout target, String s, Runnable action) {
        return button(target, s, false, action);
    }

    private Button button(LinearLayout target, String s, boolean primary, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTypeface(null, primary ? Typeface.BOLD : Typeface.NORMAL);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        flat(b, true, primary);
        b.setOnClickListener(v -> action.run());
        target.addView(b, gap());
        return b;
    }

    private void nav(LinearLayout target, String s, boolean activeTab, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTypeface(null, activeTab ? Typeface.BOLD : Typeface.NORMAL);
        b.setMinWidth(0);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        flat(b, true, activeTab);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.rightMargin = dp(4);
        target.addView(b, lp);
    }

    /** Crisp e-ink toggle without Material animations or faint grey tint. */
    private interface ToggleListener { void onChange(boolean checked); }
    private View toggleRow(LinearLayout target, String textLabel, boolean initial, ToggleListener listener) {
        final boolean[] state = {initial};
        LinearLayout row = rowLayout();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        flat(row, false, false);
        row.setClickable(true);

        TextView box = new TextView(this);
        box.setGravity(Gravity.CENTER);
        box.setTextSize(15);
        box.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        boxLp.rightMargin = dp(10);
        row.addView(box, boxLp);

        TextView tv = new TextView(this);
        tv.setText(textLabel);
        tv.setTextSize(16);
        tv.setTextColor(Color.BLACK);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));

        Runnable paint = () -> {
            box.setText(state[0] ? "✓" : "");
            box.setTextColor(state[0] ? Color.WHITE : Color.BLACK);
            box.setBackground(shape(state[0] ? Color.BLACK : Color.WHITE, 2));
        };
        paint.run();

        row.setOnClickListener(v -> {
            state[0] = !state[0];
            paint.run();
            if (listener != null) listener.onChange(state[0]);
        });
        target.addView(row, gap());
        return row;
    }

    private EditText field(LinearLayout target, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Color.DKGRAY);
        e.setTextColor(Color.BLACK);
        e.setTextSize(17);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setBackground(shape(Color.WHITE, 2));
        e.setPadding(dp(10), dp(10), dp(10), dp(10));
        e.setMinimumHeight(dp(48));
        target.addView(e, gap());
        return e;
    }

    private EditText field(String hint, int type) { return field(body, hint, type); }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private void frame(String id, String headingText, boolean showPagingFooter) {
        if (scroll != null) {
            if ("search".equals(screen)) searchScrollY = scroll.getScrollY();
            else if ("discover".equals(screen)) discoverScrollY = scroll.getScrollY();
        }
        if (screen.equals("search") && queryField != null) query = queryField.getText().toString();
        generation++;
        if (active != null) active.cancel(true);
        screen = id;
        queryField = null;
        detailDownloadInfo = null;

        root = column();
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            root.setForceDarkAllowed(false);
        }
        root.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        root.setBackgroundColor(Color.WHITE);

        // Top navigation bar with inverted active state
        LinearLayout navRow = rowLayout();
        nav(navRow, "Hledat", "search".equals(id), () -> { if (session == null) login(); else search(); });
        nav(navRow, "Discover", "discover".equals(id), () -> { if (session == null) login(); else discover(); });
        Button setBtn = new Button(this);
        setBtn.setText("Nastavení");
        setBtn.setAllCaps(false);
        setBtn.setTextSize(16);
        setBtn.setTypeface(null, "settings".equals(id) ? Typeface.BOLD : Typeface.NORMAL);
        setBtn.setMinWidth(0);
        setBtn.setPadding(dp(4), dp(4), dp(4), dp(4));
        flat(setBtn, true, "settings".equals(id));
        setBtn.setOnClickListener(v -> settings());
        navRow.addView(setBtn, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(navRow);

        // Compact single-line status bar
        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(Color.BLACK);
        status.setPadding(0, dp(4), 0, dp(4));
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status);
        setHealthLabel();

        if (headingText != null && !headingText.isEmpty()) {
            TextView heading = text(headingText, 21);
            heading.setTypeface(null, Typeface.BOLD);
            root.addView(heading);
        }
        root.addView(divider());

        scroll = new ScrollView(this);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            scroll.setForceDarkAllowed(false);
        }
        scroll.setSmoothScrollingEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.WHITE);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        body = column();
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            body.setForceDarkAllowed(false);
        }
        body.setPadding(0, dp(4), 0, dp(8));
        body.setBackgroundColor(Color.WHITE);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        if (showPagingFooter) {
            root.addView(divider());
            LinearLayout pager = rowLayout();
            pager.setPadding(0, dp(2), 0, 0);
            addPagerBtn(pager, "▲ Nahoru", () -> scroll.scrollTo(0, 0), true);
            addPagerBtn(pager, "▲ Strana", () -> stepScroll(-1), true);
            addPagerBtn(pager, "▼ Strana", () -> stepScroll(1), false);
            root.addView(pager);
        }

        setContentView(root);
    }

    private void addPagerBtn(LinearLayout target, String text, Runnable action, boolean rightGap) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(null, Typeface.BOLD);
        b.setMinWidth(0);
        b.setPadding(dp(4), dp(2), dp(4), dp(2));
        flat(b, true, false);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (rightGap) lp.rightMargin = dp(4);
        target.addView(b, lp);
    }

    private void setHealthLabel() {
        if (status != null) {
            String h = host.isEmpty() ? "Server není nastaven" : host.replaceFirst("^https://", "");
            status.setText(h + " · " + health);
        }
    }

    private void message(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private View lastErrorAction;

    private static String error(Exception e) {
        if (e instanceof Api.Failure || e instanceof IllegalArgumentException) return e.getMessage();
        if (e instanceof SSLException) return "Nepodařilo se ověřit TLS spojení. Zkontroluj doménu.";
        if (e instanceof UnknownHostException) return "Doména nebyla nalezena (DNS). Zkontroluj připojení nebo adresu serveru.";
        if (e instanceof SocketTimeoutException) return "Server včas neodpověděl (timeout). Zkus to znovu nebo vyber jiné zrcadlo.";
        return "Požadavek se nepodařilo dokončit. Zkontroluj připojení a nastavení.";
    }

    private void showErrorAction(TextView feedback, Exception e) {
        if (feedback == null || feedback.getParent() == null || !(feedback.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) feedback.getParent();
        boolean sessionExp = e instanceof Api.Failure && ((Api.Failure) e).sessionExpired;
        boolean needMirror = (e instanceof Api.Failure && ((Api.Failure) e).status == Api.BLOCKED) || e instanceof UnknownHostException || e instanceof SocketTimeoutException;

        if (!sessionExp && !needMirror) return;

        Button actionBtn = new Button(this);
        actionBtn.setAllCaps(false);
        actionBtn.setTextSize(15);
        actionBtn.setTypeface(null, Typeface.BOLD);
        flat(actionBtn, true, true);

        if (sessionExp) {
            actionBtn.setText("Znovu se přihlásit");
            actionBtn.setOnClickListener(v -> {
                if (lastErrorAction != null && lastErrorAction.getParent() instanceof ViewGroup) {
                    ((ViewGroup) lastErrorAction.getParent()).removeView(lastErrorAction);
                    lastErrorAction = null;
                }
                logout();
            });
        } else {
            actionBtn.setText("Najít jiné zrcadlo");
            actionBtn.setOnClickListener(v -> {
                if (lastErrorAction != null && lastErrorAction.getParent() instanceof ViewGroup) {
                    ((ViewGroup) lastErrorAction.getParent()).removeView(lastErrorAction);
                    lastErrorAction = null;
                }
                settings();
                check(true, null);
            });
        }
        lastErrorAction = actionBtn;
        try {
            parent.addView(actionBtn, parent.indexOfChild(feedback) + 1, gap());
        } catch (Exception ignored) { }
    }

    interface Job<T> { T run() throws Exception; }
    interface Done<T> { void accept(T value); }

    private <T> void run(Button trigger, TextView feedback, Job<T> job, Done<T> done) {
        if (active != null) active.cancel(true);
        if (lastErrorAction != null && lastErrorAction.getParent() instanceof ViewGroup) {
            ((ViewGroup) lastErrorAction.getParent()).removeView(lastErrorAction);
            lastErrorAction = null;
        }
        final int token = ++generation;
        if (trigger != null) trigger.setEnabled(false);
        if (feedback != null) feedback.setText("Načítám…");
        active = worker.submit(() -> {
            try {
                T value = job.run();
                runOnUiThread(() -> {
                    if (token != generation || isFinishing()) return;
                    if (trigger != null) trigger.setEnabled(true);
                    if (feedback != null) feedback.setText("");
                    if (lastErrorAction != null && lastErrorAction.getParent() instanceof ViewGroup) {
                        ((ViewGroup) lastErrorAction.getParent()).removeView(lastErrorAction);
                        lastErrorAction = null;
                    }
                    done.accept(value);
                });
            } catch (Exception e) {
                if (token == generation) Log.e(TAG, "Chyba při provádění úlohy: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    if (token != generation || isFinishing()) return;
                    if (trigger != null) trigger.setEnabled(true);
                    if (feedback != null) feedback.setText(error(e));
                    if (feedback != null) showErrorAction(feedback, e);
                    if (e instanceof Api.Failure && ((Api.Failure) e).sessionExpired) {
                        session = null;
                        try { vault.clear(); } catch (Exception ignored) { }
                    }
                });
            }
        });
    }

    private void login() {
        frame("login", "Přihlášení", false);
        if (host.isEmpty()) {
            label("Nejprve vyber a ověř doménu v Nastavení.");
            button(body, "Otevřít nastavení serveru", true, this::settings);
            return;
        }
        if (session != null) {
            label("Jsi přihlášený k serveru " + host + ".");
            button(body, "Přejít na vyhledávání", true, this::search);
            return;
        }
        label("Přihlašovací údaje se odešlou pouze na " + host + ".");
        EditText email = field("E-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = field("Heslo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        email.setSaveEnabled(false);
        password.setSaveEnabled(false);

        final boolean[] keepChecked = {remember};
        toggleRow(body, "Zapamatovat šifrovanou relaci", remember, on -> keepChecked[0] = on);

        TextView info = text("", 15);
        body.addView(info);

        Button go = button(body, "Přihlásit se", true, () -> {});
        go.setOnClickListener(v -> {
            hideKeyboard();
            String e = email.getText().toString().trim(), pw = password.getText().toString(), target = host;
            if (e.isEmpty() || pw.isEmpty()) { info.setText("Vyplň e-mail a heslo."); return; }
            boolean save = keepChecked[0];
            password.getText().clear();
            run(go, info, () -> Api.login(target, e, pw), s -> finishLogin(target, s, save));
        });
        button(body, "Použít existující relaci (cookies)", this::importSession);
    }

    private void finishLogin(String target, Api.Session s, boolean save) {
        if (!target.equals(host)) return;
        session = s;
        remember = save;
        prefs.edit().putBoolean("remember", save).apply();
        try {
            if (save) vault.save(target, s); else vault.clear();
        } catch (Exception ex) {
            Log.e(TAG, "Uložení do KeyStore se nezdařilo", ex);
            message("Přihlášeno, ale nastavení uložené relace se nepodařilo změnit.");
        }
        search();
    }

    private void importSession() {
        if (host.isEmpty() || session != null) { login(); return; }
        frame("import", "Import existující relace", false);
        final String target = host;
        label("Použij pouze hodnoty ze svého účtu pro doménu: " + target);
        label("Vlož jednotlivé hodnoty, nikoli celý řádek Cookie.");
        EditText id = field("remix_userid", InputType.TYPE_CLASS_NUMBER);
        EditText key = field("remix_userkey", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        for (EditText input : new EditText[]{id, key}) {
            input.setSaveEnabled(false);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        id.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        key.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(512)});

        final boolean[] keepChecked = {remember};
        toggleRow(body, "Zapamatovat šifrovanou relaci", remember, on -> keepChecked[0] = on);

        TextView info = text("", 15);
        body.addView(info);

        Button go = button(body, "Ověřit a přihlásit se", true, () -> {});
        go.setOnClickListener(v -> {
            hideKeyboard();
            final Api.Session candidate;
            try { candidate = new Api.Session(id.getText().toString().trim(), key.getText().toString().trim()); }
            catch (IllegalArgumentException ex) {
                info.setText("Zkontroluj číselné ID a samotnou hodnotu klíče relace.");
                return;
            }
            final boolean save = keepChecked[0];
            key.getText().clear();
            run(go, info, () -> Api.verifyImportedSession(target, candidate), s -> finishLogin(target, s, save));
        });
        button(body, "Zpět k přihlášení heslem", this::login);
    }

    private void logout() {
        try { vault.clear(); }
        catch (Exception e) { message("Uloženou relaci se nepodařilo odstranit. Vymaž data aplikace v Androidu."); return; }
        session = null; results.clear(); resultKey = ""; query = ""; queryField = null; searchScrollY = 0; discoverScrollY = 0;
        login();
    }

    private String orderTitle() {
        for (int i = 0; i < ORDER_VALUES.length; i++) if (ORDER_VALUES[i].equals(order)) return ORDER_LABELS[i];
        return ORDER_LABELS[0];
    }

    private void search() {
        frame("search", null, true);

        // Search bar row: [ Input | Clear (×) | Go ]
        LinearLayout searchRow = rowLayout();
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        queryField = new EditText(this);
        queryField.setHint("Název, autor nebo ISBN");
        queryField.setHintTextColor(Color.DKGRAY);
        queryField.setTextColor(Color.BLACK);
        queryField.setTextSize(17);
        queryField.setSingleLine(true);
        queryField.setInputType(InputType.TYPE_CLASS_TEXT);
        queryField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryField.setText(query);
        queryField.setBackground(shape(Color.WHITE, 2));
        queryField.setPadding(dp(10), dp(8), dp(10), dp(8));
        queryField.setMinimumHeight(dp(48));
        searchRow.addView(queryField, new LinearLayout.LayoutParams(0, -2, 1));

        Button clearBtn = new Button(this);
        clearBtn.setText("×");
        clearBtn.setTextSize(20);
        clearBtn.setTypeface(null, Typeface.BOLD);
        clearBtn.setMinWidth(0);
        clearBtn.setPadding(dp(6), 0, dp(6), 0);
        flat(clearBtn, true, false);
        clearBtn.setOnClickListener(v -> { queryField.setText(""); query = ""; queryField.requestFocus(); });
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(dp(44), dp(48));
        clearLp.leftMargin = dp(4);
        searchRow.addView(clearBtn, clearLp);

        Button go = new Button(this);
        go.setText("Hledat");
        go.setAllCaps(false);
        go.setTextSize(16);
        go.setTypeface(null, Typeface.BOLD);
        go.setMinWidth(0);
        go.setPadding(dp(10), 0, dp(10), 0);
        flat(go, true, true);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(-2, dp(48));
        goLp.leftMargin = dp(4);
        searchRow.addView(go, goLp);
        body.addView(searchRow);

        // Compact 2x2 filter grid
        LinearLayout filterRow1 = rowLayout();
        addHalfButton(filterRow1, filterTitle("Jazyky", langs), () -> choose("Jazyky", LANG_LABEL, LANG, langs), true, true);
        Button fmt = addHalfButton(filterRow1, filterTitle("Formáty", formats), () -> choose("Formáty", FORMATS, FORMATS, formats), !article, false);
        body.addView(filterRow1, gap());

        LinearLayout filterRow2 = rowLayout();
        addHalfButton(filterRow2, "Řadit: " + orderTitle(), () ->
                new AlertDialog.Builder(this).setTitle("Řazení výsledků")
                        .setItems(ORDER_LABELS, (d, i) -> { order = ORDER_VALUES[i]; searchScrollY = 0; search(); }).show(),
                true, true);

        Button artBtn = addHalfButton(filterRow2, (article ? "☑ " : "☐ ") + "Vědecké články", () -> {
            article = !article;
            searchScrollY = 0;
            search();
        }, true, false);
        if (article) flat(artBtn, true, true);
        fmt.setEnabled(!article);
        body.addView(filterRow2, gap());

        TextView info = text("", 15);
        body.addView(info);
        LinearLayout list = column();
        body.addView(list);

        Runnable start = () -> {
            hideKeyboard();
            query = queryField.getText().toString().trim();
            if (query.isEmpty()) { info.setText("Zadej název, autora nebo ISBN."); return; }
            searchScrollY = 0;
            loadList(false, 1, go, info, list);
        };
        go.setOnClickListener(v -> start.run());
        queryField.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH && go.isEnabled()) { start.run(); return true; }
            return false;
        });

        if (resultKey.equals(key(false))) {
            renderResults(false, go, info, list);
            final int y = searchScrollY;
            if (y > 0) scroll.post(() -> { if (scroll != null) scroll.scrollTo(0, y); });
        }
    }

    private Button addHalfButton(LinearLayout row, String labelText, Runnable action, boolean enabled, boolean rightGap) {
        Button b = new Button(this);
        b.setText(labelText);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinWidth(0);
        b.setPadding(dp(6), dp(4), dp(6), dp(4));
        flat(b, true, false);
        b.setEnabled(enabled);
        if (!enabled) b.setAlpha(0.45f);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (rightGap) lp.rightMargin = dp(4);
        row.addView(b, lp);
        return b;
    }

    private String filterTitle(String title, Set<String> values) {
        return title + ": " + (values.isEmpty() ? "vše" : String.join(", ", values));
    }

    private void choose(String title, String[] labels, String[] values, LinkedHashSet<String> selected) {
        LinkedHashSet<String> draft = new LinkedHashSet<>(selected);
        boolean[] checked = new boolean[values.length];
        for (int i = 0; i < values.length; i++) checked[i] = draft.contains(values[i]);
        new AlertDialog.Builder(this).setTitle(title).setMultiChoiceItems(labels, checked, (d, i, on) -> {
            if (on) draft.add(values[i]); else draft.remove(values[i]);
        }).setPositiveButton("Použít", (d, w) -> {
            selected.clear(); selected.addAll(draft);
            prefs.edit().putStringSet("languages", new HashSet<>(langs)).putStringSet("formats", new HashSet<>(formats)).apply();
            searchScrollY = 0; search();
        }).setNeutralButton("Bez omezení", (d, w) -> {
            selected.clear();
            prefs.edit().putStringSet("languages", new HashSet<>(langs)).putStringSet("formats", new HashSet<>(formats)).apply();
            searchScrollY = 0; search();
        }).setNegativeButton("Zrušit", null).show();
    }

    private void discover() {
        frame("discover", null, true);
        LinearLayout row = rowLayout();
        nav(row, "Populární", !recommended, () -> { if (recommended) { recommended = false; discoverScrollY = 0; discover(); } });
        Button recBtn = new Button(this);
        recBtn.setText("Doporučené");
        recBtn.setAllCaps(false);
        recBtn.setTextSize(16);
        recBtn.setTypeface(null, recommended ? Typeface.BOLD : Typeface.NORMAL);
        recBtn.setMinWidth(0);
        recBtn.setPadding(dp(4), dp(4), dp(4), dp(4));
        flat(recBtn, true, recommended);
        recBtn.setOnClickListener(v -> { if (!recommended) { recommended = true; discoverScrollY = 0; discover(); } });
        row.addView(recBtn, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(row);

        TextView info = text("", 15);
        body.addView(info);
        LinearLayout list = column();
        body.addView(list);

        if (resultKey.equals(key(true))) {
            renderResults(true, null, info, list);
            final int y = discoverScrollY;
            if (y > 0) scroll.post(() -> { if (scroll != null) scroll.scrollTo(0, y); });
        } else {
            loadList(true, 1, null, info, list);
        }
    }

    private String key(boolean discover) {
        return discover ? "D:" + recommended : "S:" + query.trim() + "|" + langs + "|" + formats + "|" + article + "|" + order;
    }

    private void loadList(boolean discover, int requested, Button go, TextView info, LinearLayout list) {
        String target = host, q = query.trim(), k = key(discover), sort = order;
        Api.Session s = session;
        boolean art = article, rec = recommended;
        Set<String> ls = new LinkedHashSet<>(langs), fs = new LinkedHashSet<>(formats);
        run(go, info, () -> discover ? Api.discover(target, s, rec) : Api.search(target, s, q, ls, fs, art, requested, sort), data -> {
            List<JSONObject> items = Api.books(data);
            if (requested == 1 || !k.equals(resultKey)) results.clear();
            results.addAll(items);
            resultKey = k;
            page = requested;
            more = !discover && !items.isEmpty() && Api.hasMore(data, page, items.size());
            renderResults(discover, go, info, list);
        });
    }

    private void renderResults(boolean discover, Button go, TextView info, LinearLayout list) {
        list.removeAllViews();
        if (results.isEmpty()) {
            list.addView(text("Žádné výsledky.", 16));
            return;
        }
        TextView summary = text("Zobrazeno výsledků: " + results.size() + (discover ? "" : " (str. " + page + ")"), 13);
        summary.setTypeface(null, Typeface.BOLD);
        list.addView(summary);

        for (JSONObject b : results) {
            list.addView(row(b, () -> detail(b, discover)), gap());
        }
        if (more) {
            button(list, "Načíst další výsledky (strana " + (page + 1) + ")", true, () -> {
                if (go != null && !go.isEnabled()) return;
                String draft = queryField == null ? query : queryField.getText().toString().trim();
                if (!draft.equals(query.trim()) || !resultKey.equals(key(false))) {
                    info.setText("Filtry nebo dotaz se změnily. Spusť nové vyhledávání.");
                    return;
                }
                loadList(false, page + 1, go, info, list);
            });
        }
    }

    private static String cleanMeta(String v) {
        String s = v == null ? "" : v.trim();
        return s.isEmpty() || "0".equals(s) || "null".equalsIgnoreCase(s) ? "" : s;
    }

    private View row(JSONObject b, Runnable open) {
        LinearLayout r = rowLayout();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(10), dp(10), dp(10), dp(10));
        flat(r, false, false);
        r.setClickable(true);
        r.setOnClickListener(v -> open.run());

        String extText = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        if (showCovers) {
            String coverUrl = Api.val(b, "cover");
            if (!coverUrl.isEmpty()) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(shape(Color.WHITE, 1));
                iv.setPadding(dp(2), dp(2), dp(2), dp(2));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(58), dp(86));
                p.rightMargin = dp(10);
                r.addView(iv, p);
                loadCover(iv, coverUrl, dp(58));
            } else {
                TextView ph = new TextView(this);
                ph.setText(extText.isEmpty() ? "KNIHA" : extText);
                ph.setTextSize(12);
                ph.setTypeface(null, Typeface.BOLD);
                ph.setTextColor(Color.BLACK);
                ph.setGravity(Gravity.CENTER);
                ph.setBackground(shape(Color.WHITE, 1));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(58), dp(86));
                p.rightMargin = dp(10);
                r.addView(ph, p);
            }
        }

        LinearLayout col = column();
        String titleText = cleanMeta(Api.val(b, "title"));
        TextView title = new TextView(this);
        title.setText(titleText.isEmpty() ? "Bez názvu" : titleText);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.BLACK);
        col.addView(title);

        String authorText = cleanMeta(Api.val(b, "author"));
        if (!authorText.isEmpty()) {
            TextView author = new TextView(this);
            author.setText(authorText);
            author.setTextSize(14);
            author.setTextColor(Color.BLACK);
            author.setPadding(0, dp(2), 0, dp(2));
            col.addView(author);
        }

        String yearText = cleanMeta(Api.val(b, "year"));
        String publisherText = cleanMeta(Api.val(b, "publisher"));
        String langText = cleanMeta(Api.val(b, "language"));
        StringJoiner meta = new StringJoiner(" · ");
        if (!yearText.isEmpty()) meta.add(yearText);
        if (!publisherText.isEmpty()) meta.add(publisherText);
        if (!langText.isEmpty()) meta.add(langText.substring(0, 1).toUpperCase(Locale.ROOT) + langText.substring(1));
        if (meta.length() > 0) {
            TextView metaTv = new TextView(this);
            metaTv.setText(meta.toString());
            metaTv.setTextSize(13);
            metaTv.setTextColor(Color.BLACK);
            metaTv.setPadding(0, dp(1), 0, dp(2));
            col.addView(metaTv);
        }

        String sizeText = cleanMeta(Api.val(b, "filesizeString"));
        StringJoiner tech = new StringJoiner(" · ");
        if (!extText.isEmpty()) tech.add(extText);
        if (!sizeText.isEmpty()) tech.add(sizeText);
        if (tech.length() > 0) {
            TextView badge = new TextView(this);
            badge.setText(tech.toString());
            badge.setTextSize(12);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setTextColor(Color.BLACK);
            badge.setBackground(shape(Color.WHITE, 1));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.topMargin = dp(3);
            col.addView(badge, bp);
        }

        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        return r;
    }

    private void loadCover(ImageView iv, String url, int px) {
        if (url.isEmpty()) return;
        ColorMatrix gray = new ColorMatrix();
        gray.setSaturation(0);
        iv.setColorFilter(new ColorMatrixColorFilter(gray));
        final String key = url + "@" + px;
        iv.setTag(key);
        Bitmap hit = covers.get(key);
        if (hit != null) { iv.setImageBitmap(hit); return; }
        try {
            images.submit(() -> {
                try {
                    Bitmap bmp = Api.cover(url, px);
                    if (bmp == null) return;
                    covers.put(key, bmp);
                    runOnUiThread(() -> { if (!isFinishing() && key.equals(iv.getTag())) iv.setImageBitmap(bmp); });
                } catch (Exception ignored) { }
            });
        } catch (RejectedExecutionException ignored) { }
    }

    private void detail(JSONObject b, boolean fromDiscover) {
        detailFromDiscover = fromDiscover;
        frame("detail", "Detail knihy", true);

        LinearLayout actions = rowLayout();
        Button backBtn = new Button(this);
        backBtn.setText("← Zpět");
        backBtn.setAllCaps(false);
        backBtn.setTextSize(16);
        backBtn.setMinWidth(0);
        flat(backBtn, true, false);
        backBtn.setOnClickListener(v -> { if (fromDiscover) discover(); else search(); });
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(0, -2, 1);
        backLp.rightMargin = dp(4);
        actions.addView(backBtn, backLp);

        final JSONObject[] selected = {b};
        String ext = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        Button dlBtn = new Button(this);
        dlBtn.setText(ext.isEmpty() ? "Stáhnout" : "Stáhnout (" + ext + ")");
        dlBtn.setAllCaps(false);
        dlBtn.setTextSize(16);
        dlBtn.setTypeface(null, Typeface.BOLD);
        dlBtn.setMinWidth(0);
        flat(dlBtn, true, true);
        dlBtn.setOnClickListener(v -> chooseDownloadDestination(selected[0]));
        actions.addView(dlBtn, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(actions);

        detailDownloadInfo = text(downloading ? "Stahuji soubor…" : downloadStatusText, 15);
        detailDownloadInfo.setTypeface(null, Typeface.BOLD);
        body.addView(detailDownloadInfo);

        LinearLayout fields = column();
        body.addView(fields);
        fill(fields, b);

        TextView info = text("", 15);
        body.addView(info);
        String target = host;
        Api.Session s = session;
        run(null, info, () -> Api.details(target, s, b), d -> {
            try {
                for (String k : new String[]{"id", "hash", "title", "author", "extension"}) {
                    if (Api.val(d, k).isEmpty() && !Api.val(b, k).isEmpty()) d.put(k, Api.val(b, k));
                }
                selected[0] = d;
                String dExt = cleanMeta(Api.val(d, "extension")).toUpperCase(Locale.ROOT);
                if (!dExt.isEmpty()) dlBtn.setText("Stáhnout (" + dExt + ")");
            } catch (org.json.JSONException ignored) { selected[0] = b; }
            fill(fields, selected[0]);
        });
    }

    private void chooseDownloadDestination(JSONObject book) {
        if (pendingDownload != null || downloading) {
            if (detailDownloadInfo != null) detailDownloadInfo.setText("Jedno stahování už probíhá.");
            else message("Jedno stahování už probíhá.");
            return;
        }
        if (session == null) { message("Nejprve se přihlas."); return; }
        if (!Api.val(book, "id").matches("[0-9]+") || !Api.val(book, "hash").matches("[A-Za-z0-9_-]+")) {
            message("Kniha nemá platné ID nebo hash."); return;
        }
        String ext = Api.val(book, "extension").trim().toLowerCase(Locale.ROOT);
        if (!ext.matches("[a-z0-9]{1,10}")) { message("U knihy chybí platný formát souboru."); return; }
        String name = FileNames.format(nameFormat, new FileNames.Parsed(Api.val(book, "title"), Api.val(book, "author"), "", ext));
        String mime = "epub".equals(ext) ? "application/epub+zip" : "pdf".equals(ext) ? "application/pdf" : "application/octet-stream";
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name);
        pendingDownload = new PendingDownload(host, session, book, ext);
        try { startActivityForResult(picker, SAVE_BOOK); }
        catch (android.content.ActivityNotFoundException e) {
            pendingDownload = null;
            message("Systémový dialog pro uložení není dostupný.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != SAVE_BOOK) return;
        PendingDownload job = pendingDownload;
        pendingDownload = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) { message("Neplatný cíl uložení."); return; }

        downloading = true;
        downloadStatusText = "Stahuji soubor…";
        if (detailDownloadInfo != null) detailDownloadInfo.setText(downloadStatusText);

        downloads.execute(() -> {
            File staged = null;
            String result;
            try {
                if (job == null) throw new Api.Failure(0, "Požadavek vypršel. Otevři detail knihy a zkus to znovu.");
                staged = File.createTempFile("book-", ".part", getCacheDir());
                Api.downloadBook(job.host, job.session, job.book, job.extension, staged);
                try (FileInputStream in = new FileInputStream(staged); OutputStream out = getContentResolver().openOutputStream(uri, "w")) {
                    if (out == null) throw new IOException("Nelze otevřít cílový soubor.");
                    byte[] buffer = new byte[65536];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                        out.write(buffer, 0, n);
                    }
                }
                result = "Soubor byl úspěšně uložen.";
            } catch (Exception e) {
                boolean removed = false;
                try { removed = DocumentsContract.deleteDocument(getContentResolver(), uri); } catch (Exception ignored) { }
                result = (e instanceof Api.Failure ? e.getMessage() : "Soubor se nepodařilo stáhnout nebo uložit.") +
                        (removed ? "" : " V cíli mohl zůstat prázdný nebo neúplný soubor.");
            } finally {
                if (staged != null) staged.delete();
            }
            final String feedback = result;
            runOnUiThread(() -> {
                downloading = false;
                downloadStatusText = feedback;
                if (isFinishing() || isDestroyed()) return;
                if (detailDownloadInfo != null && "detail".equals(screen)) {
                    detailDownloadInfo.setText(feedback);
                } else {
                    message(feedback);
                }
            });
        });
    }

    private void fill(LinearLayout fields, JSONObject b) {
        fields.removeAllViews();
        if (showCovers && !Api.val(b, "cover").isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(shape(Color.WHITE, 2));
            iv.setPadding(dp(3), dp(3), dp(3), dp(3));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(140), dp(210));
            cp.bottomMargin = dp(8);
            fields.addView(iv, cp);
            loadCover(iv, Api.val(b, "cover"), dp(140));
        }
        TextView title = text(cleanMeta(Api.val(b, "title")), 20);
        title.setTypeface(null, Typeface.BOLD);
        fields.addView(title);

        String[][] keys = {
                {"author", "Autor"}, {"year", "Rok"}, {"publisher", "Nakladatel"},
                {"language", "Jazyk"}, {"extension", "Formát"}, {"filesizeString", "Velikost"},
                {"pages", "Stran"}, {"isbn", "ISBN"}
        };
        for (String[] pair : keys) {
            String value = cleanMeta(Api.val(b, pair[0]));
            if (!value.isEmpty()) fields.addView(text(pair[1] + ": " + value, 16));
        }
        String desc = Api.val(b, "description");
        if (!desc.isEmpty()) {
            fields.addView(divider());
            TextView descTv = text(Html.fromHtml(desc, Html.FROM_HTML_MODE_COMPACT).toString().trim(), 16);
            descTv.setLineSpacing(dp(2), 1.15f);
            fields.addView(descTv);
        }
    }

    private void settings() {
        frame("settings", "Nastavení", true);

        sectionTitle("1. Server a dostupnost");
        label("Změna serveru vyžaduje potvrzení a nové přihlášení.");
        EditText server = field("např. z-library.sk", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        server.setText(host);
        server.setImeOptions(EditorInfo.IME_ACTION_DONE);

        TextView serverInfo = text("", 15);
        Runnable submitServer = () -> {
            hideKeyboard();
            String candidate;
            try { candidate = Api.origin(server.getText().toString()); }
            catch (Exception e) { serverInfo.setText("Zadej platnou HTTPS doménu bez cesty."); return; }
            confirm(candidate, serverInfo);
        };
        server.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) { submitServer.run(); return true; }
            return false;
        });

        button(body, "Ověřit a nastavit adresu", true, submitServer);
        body.addView(serverInfo);

        Button altBtn = button(body, "Zkontrolovat server a najít alternativy", () -> {});
        altBtn.setOnClickListener(v -> check(true, altBtn));

        toggleRow(body, "Automaticky kontrolovat dostupnost (každých 5 min)", autoCheck, on -> {
            autoCheck = on;
            prefs.edit().putBoolean("auto", on).apply();
            if (on && !host.isEmpty()) check(false, null);
        });

        sectionTitle("2. Zobrazení a názvy souborů");
        toggleRow(body, "Zobrazovat obálky (šedotón)", showCovers, on -> {
            showCovers = on;
            prefs.edit().putBoolean("covers", on).apply();
            results.clear();
            resultKey = "";
        });

        label("Formát názvu souboru ({title}, {author}, {authors}, {author_first}, {author_last}, {sources}):");
        EditText fmt = field("{author_last}, {author_first} - {title}", InputType.TYPE_CLASS_TEXT);
        fmt.setText(nameFormat);
        TextView preview = text("", 14);
        preview.setBackground(shape(Color.WHITE, 1));
        preview.setPadding(dp(8), dp(6), dp(8), dp(6));
        body.addView(preview, gap());
        Runnable refresh = () -> preview.setText("Vzor: " + FileNames.SAMPLE + "\n→ " + FileNames.reformat(FileNames.SAMPLE, nameFormat));
        fmt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable e) {
                nameFormat = e.toString().trim().isEmpty() ? FileNames.DEFAULT : e.toString();
                prefs.edit().putString("namefmt", nameFormat).apply();
                refresh.run();
            }
        });
        refresh.run();

        button(body, "Vybrat z předvoleb formátu", () -> {
            String[] names = new String[FileNames.PRESETS.length];
            for (int i = 0; i < names.length; i++) names[i] = FileNames.PRESETS[i][0];
            new AlertDialog.Builder(this).setTitle("Formát názvu souboru")
                    .setItems(names, (d, i) -> fmt.setText(FileNames.PRESETS[i][1]))
                    .setNegativeButton("Zrušit", null).show();
        });

        sectionTitle("3. Účet");
        label(session == null ? "Nejsi přihlášený." : "Přihlášená relace ID: " + session.id);
        button(body, session == null ? "Přihlásit se" : "Odhlásit se a smazat relaci", session == null, () -> {
            if (session == null) login(); else logout();
        });
    }

    private void confirm(String candidate, TextView serverInfo) {
        new AlertDialog.Builder(this).setTitle("Použít tento server?")
                .setMessage(candidate + "\n\nPokračuj jen tehdy, pokud doméně důvěřuješ.")
                .setNegativeButton("Zrušit", null)
                .setPositiveButton("Ověřit a použít", (d, w) -> run(null, serverInfo, () -> Api.healthy(candidate), ok -> {
                    if (!ok) { serverInfo.setText("Adresa neodpověděla očekávaným stavem API."); return; }
                    if (!candidate.equals(host)) {
                        try { vault.clear(); }
                        catch (Exception e) { serverInfo.setText("Starou relaci se nepodařilo odstranit. Server nebyl změněn."); return; }
                        if (healthJob != null) healthJob.cancel(true);
                        healthGeneration++;
                        host = candidate;
                        session = null;
                        results.clear();
                        resultKey = "";
                        searchScrollY = 0;
                        discoverScrollY = 0;
                        prefs.edit().putString("host", host).apply();
                    }
                    health = "API odpovídá";
                    if (session == null) login(); else settings();
                })).show();
    }

    private void check(boolean alternatives, Button trigger) {
        if (!alternatives && healthJob != null && !healthJob.isDone()) return;
        if (healthJob != null) healthJob.cancel(true);
        int token = ++healthGeneration;
        String current = host;
        health = alternatives ? "Ověřuji a hledám alternativy…" : "Ověřuji dostupnost…";
        setHealthLabel();
        if (trigger != null) trigger.setEnabled(false);

        healthJob = probes.submit(() -> {
            boolean healthy = false;
            if (!current.isEmpty()) try { healthy = Api.healthy(current); } catch (Exception ignored) { }
            final boolean ok = healthy;
            runOnUiThread(() -> {
                if (token == healthGeneration && !isFinishing()) {
                    health = current.isEmpty() ? "Vyber server" : ok ? "API odpovídá" : "API neodpovídá";
                    if (alternatives) health += " · Hledám alternativy…";
                    setHealthLabel();
                }
            });
            if (!alternatives || Thread.currentThread().isInterrupted()) return;

            LinkedHashSet<String> candidates = new LinkedHashSet<>();
            if (ok) try { Api.candidates(Api.directory(current), candidates); } catch (Exception ignored) { }
            try { Api.candidates(Api.upstreamDirectory(), candidates); } catch (Exception ignored) { }
            Api.loadCachedDomains(this, candidates);
            try { Api.candidates(new JSONObject(new String(Api.read(getAssets().open("domains.json"), 512 * 1024), StandardCharsets.UTF_8)), candidates); } catch (Exception ignored) { }
            candidates.remove(current);
            if (!candidates.isEmpty()) Api.saveCachedDomains(this, candidates);

            ArrayList<String> batch = new ArrayList<>(candidates);
            ArrayList<String> reachable = new ArrayList<>();
            for (int start = 0; start < Math.min(batch.size(), 40) && reachable.size() < 4; start += 4) {
                if (Thread.currentThread().isInterrupted()) return;
                ArrayList<Callable<String>> jobs = new ArrayList<>();
                for (String candidate : batch.subList(start, Math.min(start + 4, batch.size()))) {
                    jobs.add(() -> { try { return Api.healthy(candidate) ? candidate : null; } catch (Exception e) { return null; } });
                }
                try {
                    for (Future<String> f : probes.invokeAll(jobs, 8, TimeUnit.SECONDS)) {
                        if (!f.isCancelled()) {
                            String found = f.get();
                            if (found != null) reachable.add(found);
                        }
                    }
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                catch (ExecutionException ignored) { }
            }

            runOnUiThread(() -> {
                if (trigger != null) trigger.setEnabled(true);
                if (token != healthGeneration || isFinishing()) return;
                health = current.isEmpty() ? "Vyber server" : ok ? "API odpovídá" : "API neodpovídá";
                setHealthLabel();
                if (!screen.equals("settings") || !hasWindowFocus()) return;
                if (reachable.isEmpty()) {
                    message("Žádná z prověřovaných alternativ neodpověděla. Adresu můžeš zadat ručně.");
                    return;
                }
                new AlertDialog.Builder(this).setTitle("Funkční alternativy")
                        .setItems(reachable.toArray(new String[0]), (d, i) -> confirm(reachable.get(i), text("", 15)))
                        .setNegativeButton("Zrušit", null).show();
            });
        });
    }
}
```

## File: app/src/main/java/cz/reader/catalog/Vault.java
```java
package cz.reader.catalog;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class Vault {
    private static final String ALIAS="catalog-session-aes-v1";
    private final SharedPreferences prefs;
    Vault(Context c) { prefs=c.getSharedPreferences("session_v1",Context.MODE_PRIVATE); }
    private KeyStore store() throws Exception { KeyStore k=KeyStore.getInstance("AndroidKeyStore"); k.load(null); return k; }
    private SecretKey key(boolean create) throws Exception {
        KeyStore k=store(); SecretKey old=(SecretKey)k.getKey(ALIAS,null);
        if(old!=null) return old;
        if(!create) throw new IOException("Klíč k uložené relaci není dostupný.");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());
        return g.generateKey();
    }
    void save(String host,Api.Session s) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,key(true));
        c.updateAAD(host.getBytes(StandardCharsets.UTF_8));
        byte[] ciphertext=c.doFinal(new JSONObject().put("id",s.id).put("key",s.key).toString().getBytes(StandardCharsets.UTF_8));
        if(!prefs.edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
            .putString("blob",Base64.encodeToString(ciphertext,Base64.NO_WRAP)).commit()) throw new IOException("Relaci nelze uložit.");
    }
    Api.Session load(String host) throws Exception {
        String blob=prefs.getString("blob",null); if(blob==null) return null;
        byte[] iv=Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
        c.updateAAD(host.getBytes(StandardCharsets.UTF_8));
        JSONObject d=new JSONObject(new String(c.doFinal(Base64.decode(blob,Base64.NO_WRAP)),StandardCharsets.UTF_8));
        return new Api.Session(d.getString("id"),d.getString("key"));
    }
    void clear() throws Exception {
        KeyStore k=store(); if(k.containsAlias(ALIAS)) k.deleteEntry(ALIAS);
        if(!prefs.edit().clear().commit()) throw new IOException("Nelze vymazat uloženou relaci.");
    }
}
```

## File: app/src/main/res/drawable/ic_launcher_background.xml
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M0,0h108v108h-108z"/>
</vector>
```

## File: app/src/main/res/drawable/ic_launcher_foreground.xml
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">

    <!-- Outer sharp border ring / frame (E-Ink high contrast) -->
    <path
        android:fillColor="#000000"
        android:pathData="M 54,20 C 35.2,20 20,35.2 20,54 C 20,72.8 35.2,88 54,88 C 72.8,88 88,72.8 88,54 C 88,35.2 72.8,20 54,20 Z M 54,24 C 70.6,24 84,37.4 84,54 C 84,70.6 70.6,84 54,84 C 37.4,84 24,70.6 24,54 C 24,37.4 37.4,24 54,24 Z" />

    <!-- Open book left page -->
    <path
        android:fillColor="#000000"
        android:pathData="M 33,40 C 40,38 47,41 53,44 L 53,74 C 47,71 40,68 33,70 Z" />

    <!-- Open book right page -->
    <path
        android:fillColor="#000000"
        android:pathData="M 75,40 C 68,38 61,41 55,44 L 55,74 C 61,71 68,68 75,70 Z" />

    <!-- White inner page details -->
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M 36,43 C 41.5,41.5 47,43.5 51,46 L 51,71 C 47,69 41.5,67 36,68.5 Z" />
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M 72,43 C 66.5,41.5 61,43.5 57,46 L 57,71 C 61,69 66.5,67 72,68.5 Z" />

    <!-- "Z" logo emblem on left page -->
    <path
        android:fillColor="#000000"
        android:pathData="M 39,48 L 47,48 L 47,51 L 42.5,57 L 47,57 L 47,59 L 39,59 L 39,56 L 43.5,50 L 39,50 Z" />

    <!-- Lines / text representation on right page -->
    <path
        android:fillColor="#000000"
        android:pathData="M 60,48 L 69,48 L 69,50 L 60,50 Z" />
    <path
        android:fillColor="#000000"
        android:pathData="M 60,52.5 L 69,52.5 L 69,54.5 L 60,54.5 Z" />
    <path
        android:fillColor="#000000"
        android:pathData="M 60,57 L 66,57 L 66,59 L 60,59 Z" />

    <!-- Bookmark ribbon -->
    <path
        android:fillColor="#000000"
        android:pathData="M 52,36 L 56,36 L 56,48 L 54,46 L 52,48 Z" />
</vector>
```

## File: app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml
```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
```

## File: app/src/main/AndroidManifest.xml
```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <application android:label="Z-Library Catalog" android:theme="@android:style/Theme.Material.Light.NoActionBar" android:allowBackup="false" android:usesCleartextTraffic="false" android:supportsRtl="true" android:forceDarkAllowed="false">
        <activity android:name=".MainActivity" android:exported="true" android:configChanges="orientation|screenSize|keyboardHidden" android:forceDarkAllowed="false">
            <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
        </activity>
    </application>
</manifest>
```

## File: app/build.gradle
```
plugins { id 'com.android.application' }
android {
    namespace 'cz.reader.catalog'
    compileSdk 35
    defaultConfig { applicationId 'cz.reader.catalog'; minSdk 26; targetSdk 34; versionCode 1; versionName '0.1.0' }
    compileOptions { sourceCompatibility JavaVersion.VERSION_17; targetCompatibility JavaVersion.VERSION_17 }
}
```

## File: gradle/wrapper/gradle-wrapper.properties
```
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.14.9-bin.zip
networkTimeout=10000
retries=0
retryBackOffMs=500
validateDistributionUrl=true
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
```

## File: .gitignore
```
.gradle/
.idea/
local.properties
**/build/
```

## File: build.gradle
```
plugins { id 'com.android.application' version '8.9.2' apply false }
```

## File: gradle.properties
```
org.gradle.jvmargs=-Xmx1536m -Dfile.encoding=UTF-8
```

## File: gradlew
```
#!/bin/sh

#
# Copyright © 2015 the original authors.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      https://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#
# SPDX-License-Identifier: Apache-2.0
#

##############################################################################
#
#   gradlew start up script for POSIX generated by Gradle.
#
#   Important for running:
#
#   (1) You need a POSIX-compliant shell to run this script. If your /bin/sh is
#       noncompliant, but you have some other compliant shell such as ksh or
#       bash, then to run this script, type that shell name before the whole
#       command line, like:
#
#           ksh gradlew
#
#       Busybox and similar reduced shells will NOT work, because this script
#       requires all of these POSIX shell features:
#         * functions;
#         * expansions «$var», «${var}», «${var:-default}», «${var+SET}»,
#           «${var#prefix}», «${var%suffix}», and «$( cmd )»;
#         * compound commands having a testable exit status, especially «case»;
#         * various built-in commands including «command», «set», and «ulimit».
#
#   Important for patching:
#
#   (2) This script targets any POSIX shell, so it avoids extensions provided
#       by Bash, Ksh, etc; in particular arrays are avoided.
#
#       The "traditional" practice of packing multiple parameters into a
#       space-separated string is a well documented source of bugs and security
#       problems, so this is (mostly) avoided, by progressively accumulating
#       options in "$@", and eventually passing that to Java.
#
#       Where the inherited environment variables (DEFAULT_JVM_OPTS, JAVA_OPTS,
#       and GRADLE_OPTS) rely on word-splitting, this is performed explicitly;
#       see the in-line comments for details.
#
#       There are tweaks for specific operating systems such as AIX, CygWin,
#       Darwin, MinGW, and NonStop.
#
#   (3) This script is generated from the Groovy template
#       https://github.com/gradle/gradle/blob/3d91ce3b8caaf77ad09f381f43615b715b53f72c/platforms/jvm/plugins-application/src/main/resources/org/gradle/api/internal/plugins/unixStartScript.txt
#       within the Gradle project.
#
#       You can find Gradle at https://github.com/gradle/gradle/.
#
##############################################################################

# Attempt to set APP_HOME

# Resolve links: $0 may be a link
app_path=$0

# Need this for daisy-chained symlinks.
while
    APP_HOME=${app_path%"${app_path##*/}"}  # leaves a trailing /; empty if no leading path
    [ -h "$app_path" ]
do
    ls=$( ls -ld "$app_path" )
    link=${ls#*' -> '}
    case $link in             #(
      /*)   app_path=$link ;; #(
      *)    app_path=$APP_HOME$link ;;
    esac
done

# This is normally unused
# shellcheck disable=SC2034
APP_BASE_NAME=${0##*/}
# Discard cd standard output in case $CDPATH is set (https://github.com/gradle/gradle/issues/25036)
APP_HOME=$( cd -P "${APP_HOME:-./}" > /dev/null && printf '%s\n' "$PWD" ) || exit

# Use the maximum available, or set MAX_FD != -1 to use that value.
MAX_FD=maximum

warn () {
    echo "$*"
} >&2

die () {
    echo
    echo "$*"
    echo
    exit 1
} >&2

# OS specific support (must be 'true' or 'false').
cygwin=false
msys=false
darwin=false
nonstop=false
case "$( uname )" in                #(
  CYGWIN* )         cygwin=true  ;; #(
  Darwin* )         darwin=true  ;; #(
  MSYS* | MINGW* )  msys=true    ;; #(
  NONSTOP* )        nonstop=true ;;
esac



# Determine the Java command to use to start the JVM.
if [ -n "$JAVA_HOME" ] ; then
    if [ -x "$JAVA_HOME/jre/sh/java" ] ; then
        # IBM's JDK on AIX uses strange locations for the executables
        JAVACMD=$JAVA_HOME/jre/sh/java
    else
        JAVACMD=$JAVA_HOME/bin/java
    fi
    if [ ! -x "$JAVACMD" ] ; then
        die "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME

Please set the JAVA_HOME variable in your environment to match the
location of your Java installation."
    fi
else
    JAVACMD=java
    if ! command -v java >/dev/null 2>&1
    then
        die "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH.

Please set the JAVA_HOME variable in your environment to match the
location of your Java installation."
    fi
fi

# Increase the maximum file descriptors if we can.
if ! "$cygwin" && ! "$darwin" && ! "$nonstop" ; then
    case $MAX_FD in #(
      max*)
        # In POSIX sh, ulimit -H is undefined. That's why the result is checked to see if it worked.
        # shellcheck disable=SC2039,SC3045
        MAX_FD=$( ulimit -H -n ) ||
            warn "Could not query maximum file descriptor limit"
    esac
    case $MAX_FD in  #(
      '' | soft) :;; #(
      *)
        # In POSIX sh, ulimit -n is undefined. That's why the result is checked to see if it worked.
        # shellcheck disable=SC2039,SC3045
        ulimit -n "$MAX_FD" ||
            warn "Could not set maximum file descriptor limit to $MAX_FD"
    esac
fi

# Collect all arguments for the java command, stacking in reverse order:
#   * args from the command line
#   * the main class name
#   * -classpath
#   * -D...appname settings
#   * --module-path (only if needed)
#   * DEFAULT_JVM_OPTS, JAVA_OPTS, and GRADLE_OPTS environment variables.

# For Cygwin or MSYS, switch paths to Windows format before running java
if "$cygwin" || "$msys" ; then
    APP_HOME=$( cygpath --path --mixed "$APP_HOME" )

    JAVACMD=$( cygpath --unix "$JAVACMD" )

    # Now convert the arguments - kludge to limit ourselves to /bin/sh
    for arg do
        if
            case $arg in                                #(
              -*)   false ;;                            # don't mess with options #(
              /?*)  t=${arg#/} t=/${t%%/*}              # looks like a POSIX filepath
                    [ -e "$t" ] ;;                      #(
              *)    false ;;
            esac
        then
            arg=$( cygpath --path --ignore --mixed "$arg" )
        fi
        # Roll the args list around exactly as many times as the number of
        # args, so each arg winds up back in the position where it started, but
        # possibly modified.
        #
        # NB: a `for` loop captures its iteration list before it begins, so
        # changing the positional parameters here affects neither the number of
        # iterations, nor the values presented in `arg`.
        shift                   # remove old arg
        set -- "$@" "$arg"      # push replacement arg
    done
fi


# Add default JVM options here. You can also use JAVA_OPTS and GRADLE_OPTS to pass JVM options to this script.
DEFAULT_JVM_OPTS='"-Xmx64m" "-Xms64m"'

# Collect all arguments for the java command:
#   * DEFAULT_JVM_OPTS, JAVA_OPTS, and optsEnvironmentVar are not allowed to contain shell fragments,
#     and any embedded shellness will be escaped.
#   * For example: A user cannot expect ${Hostname} to be expanded, as it is an environment variable and will be
#     treated as '${Hostname}' itself on the command line.

set -- \
        "-Dorg.gradle.appname=$APP_BASE_NAME" \
        -jar "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" \
        "$@"

# Stop when "xargs" is not available.
if ! command -v xargs >/dev/null 2>&1
then
    die "xargs is not available"
fi

# Use "xargs" to parse quoted args.
#
# With -n1 it outputs one arg per line, with the quotes and backslashes removed.
#
# In Bash we could simply go:
#
#   readarray ARGS < <( xargs -n1 <<<"$var" ) &&
#   set -- "${ARGS[@]}" "$@"
#
# but POSIX shell has neither arrays nor command substitution, so instead we
# post-process each arg (as a line of input to sed) to backslash-escape any
# character that might be a shell metacharacter, then use eval to reverse
# that process (while maintaining the separation between arguments), and wrap
# the whole thing up as a single "set" statement.
#
# This will of course break if any of these variables contains a newline or
# an unmatched quote.
#

eval "set -- $(
        printf '%s\n' "$DEFAULT_JVM_OPTS $JAVA_OPTS $GRADLE_OPTS" |
        xargs -n1 |
        sed ' s~[^-[:alnum:]+,./:=@_]~\\&~g; ' |
        tr '\n' ' '
    )" '"$@"'

exec "$JAVACMD" "$@"
```

## File: gradlew.bat
```batch
@rem
@rem Copyright 2015 the original author or authors.
@rem
@rem Licensed under the Apache License, Version 2.0 (the "License");
@rem you may not use this file except in compliance with the License.
@rem You may obtain a copy of the License at
@rem
@rem      https://www.apache.org/licenses/LICENSE-2.0
@rem
@rem Unless required by applicable law or agreed to in writing, software
@rem distributed under the License is distributed on an "AS IS" BASIS,
@rem WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
@rem See the License for the specific language governing permissions and
@rem limitations under the License.
@rem
@rem SPDX-License-Identifier: Apache-2.0
@rem

@if "%DEBUG%"=="" @echo off
@rem ##########################################################################
@rem
@rem  gradlew startup script for Windows
@rem
@rem ##########################################################################

@rem Set local scope for the variables, and ensure extensions are enabled
setlocal EnableExtensions

set DIRNAME=%~dp0
if "%DIRNAME%"=="" set DIRNAME=.
@rem This is normally unused
set APP_BASE_NAME=%~n0
set APP_HOME=%DIRNAME%

@rem Resolve any "." and ".." in APP_HOME to make it shorter.
for %%i in ("%APP_HOME%") do set APP_HOME=%%~fi

@rem Add default JVM options here. You can also use JAVA_OPTS and GRADLE_OPTS to pass JVM options to this script.
set DEFAULT_JVM_OPTS="-Xmx64m" "-Xms64m"

@rem Find java.exe
if defined JAVA_HOME goto findJavaFromJavaHome

set JAVA_EXE=java.exe
%JAVA_EXE% -version >NUL 2>&1
if %ERRORLEVEL% equ 0 goto execute

echo. 1>&2
echo ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH. 1>&2
echo. 1>&2
echo Please set the JAVA_HOME variable in your environment to match the 1>&2
echo location of your Java installation. 1>&2

"%COMSPEC%" /c exit 1

:findJavaFromJavaHome
set JAVA_HOME=%JAVA_HOME:"=%
set JAVA_EXE=%JAVA_HOME%/bin/java.exe

if exist "%JAVA_EXE%" goto execute

echo. 1>&2
echo ERROR: JAVA_HOME is set to an invalid directory: %JAVA_HOME% 1>&2
echo. 1>&2
echo Please set the JAVA_HOME variable in your environment to match the 1>&2
echo location of your Java installation. 1>&2

"%COMSPEC%" /c exit 1

:execute
@rem Setup the command line



@rem Execute gradlew
@rem endlocal doesn't take effect until after the line is parsed and variables are expanded
@rem which allows us to clear the local environment before executing the java command
endlocal & "%JAVA_EXE%" %DEFAULT_JVM_OPTS% %JAVA_OPTS% %GRADLE_OPTS% "-Dorg.gradle.appname=%APP_BASE_NAME%" -jar "%APP_HOME%\gradle\wrapper\gradle-wrapper.jar" %* & call :exitWithErrorLevel

:exitWithErrorLevel
@rem Use "%COMSPEC%" /c exit to allow operators to work properly in scripts
"%COMSPEC%" /c exit %ERRORLEVEL%
```

## File: LICENSE
```
GNU AFFERO GENERAL PUBLIC LICENSE
                       Version 3, 19 November 2007

 Copyright (C) 2007 Free Software Foundation, Inc. <http://fsf.org/>
 Everyone is permitted to copy and distribute verbatim copies
 of this license document, but changing it is not allowed.

                            Preamble

  The GNU Affero General Public License is a free, copyleft license for
software and other kinds of works, specifically designed to ensure
cooperation with the community in the case of network server software.

  The licenses for most software and other practical works are designed
to take away your freedom to share and change the works.  By contrast,
our General Public Licenses are intended to guarantee your freedom to
share and change all versions of a program--to make sure it remains free
software for all its users.

  When we speak of free software, we are referring to freedom, not
price.  Our General Public Licenses are designed to make sure that you
have the freedom to distribute copies of free software (and charge for
them if you wish), that you receive source code or can get it if you
want it, that you can change the software or use pieces of it in new
free programs, and that you know you can do these things.

  Developers that use our General Public Licenses protect your rights
with two steps: (1) assert copyright on the software, and (2) offer
you this License which gives you legal permission to copy, distribute
and/or modify the software.

  A secondary benefit of defending all users' freedom is that
improvements made in alternate versions of the program, if they
receive widespread use, become available for other developers to
incorporate.  Many developers of free software are heartened and
encouraged by the resulting cooperation.  However, in the case of
software used on network servers, this result may fail to come about.
The GNU General Public License permits making a modified version and
letting the public access it on a server without ever releasing its
source code to the public.

  The GNU Affero General Public License is designed specifically to
ensure that, in such cases, the modified source code becomes available
to the community.  It requires the operator of a network server to
provide the source code of the modified version running there to the
users of that server.  Therefore, public use of a modified version, on
a publicly accessible server, gives the public access to the source
code of the modified version.

  An older license, called the Affero General Public License and
published by Affero, was designed to accomplish similar goals.  This is
a different license, not a version of the Affero GPL, but Affero has
released a new version of the Affero GPL which permits relicensing under
this license.

  The precise terms and conditions for copying, distribution and
modification follow.

                       TERMS AND CONDITIONS

  0. Definitions.

  "This License" refers to version 3 of the GNU Affero General Public License.

  "Copyright" also means copyright-like laws that apply to other kinds of
works, such as semiconductor masks.

  "The Program" refers to any copyrightable work licensed under this
License.  Each licensee is addressed as "you".  "Licensees" and
"recipients" may be individuals or organizations.

  To "modify" a work means to copy from or adapt all or part of the work
in a fashion requiring copyright permission, other than the making of an
exact copy.  The resulting work is called a "modified version" of the
earlier work or a work "based on" the earlier work.

  A "covered work" means either the unmodified Program or a work based
on the Program.

  To "propagate" a work means to do anything with it that, without
permission, would make you directly or secondarily liable for
infringement under applicable copyright law, except executing it on a
computer or modifying a private copy.  Propagation includes copying,
distribution (with or without modification), making available to the
public, and in some countries other activities as well.

  To "convey" a work means any kind of propagation that enables other
parties to make or receive copies.  Mere interaction with a user through
a computer network, with no transfer of a copy, is not conveying.

  An interactive user interface displays "Appropriate Legal Notices"
to the extent that it includes a convenient and prominently visible
feature that (1) displays an appropriate copyright notice, and (2)
tells the user that there is no warranty for the work (except to the
extent that warranties are provided), that licensees may convey the
work under this License, and how to view a copy of this License.  If
the interface presents a list of user commands or options, such as a
menu, a prominent item in the list meets this criterion.

  1. Source Code.

  The "source code" for a work means the preferred form of the work
for making modifications to it.  "Object code" means any non-source
form of a work.

  A "Standard Interface" means an interface that either is an official
standard defined by a recognized standards body, or, in the case of
interfaces specified for a particular programming language, one that
is widely used among developers working in that language.

  The "System Libraries" of an executable work include anything, other
than the work as a whole, that (a) is included in the normal form of
packaging a Major Component, but which is not part of that Major
Component, and (b) serves only to enable use of the work with that
Major Component, or to implement a Standard Interface for which an
implementation is available to the public in source code form.  A
"Major Component", in this context, means a major essential component
(kernel, window system, and so on) of the specific operating system
(if any) on which the executable work runs, or a compiler used to
produce the work, or an object code interpreter used to run it.

  The "Corresponding Source" for a work in object code form means all
the source code needed to generate, install, and (for an executable
work) run the object code and to modify the work, including scripts to
control those activities.  However, it does not include the work's
System Libraries, or general-purpose tools or generally available free
programs which are used unmodified in performing those activities but
which are not part of the work.  For example, Corresponding Source
includes interface definition files associated with source files for
the work, and the source code for shared libraries and dynamically
linked subprograms that the work is specifically designed to require,
such as by intimate data communication or control flow between those
subprograms and other parts of the work.

  The Corresponding Source need not include anything that users
can regenerate automatically from other parts of the Corresponding
Source.

  The Corresponding Source for a work in source code form is that
same work.

  2. Basic Permissions.

  All rights granted under this License are granted for the term of
copyright on the Program, and are irrevocable provided the stated
conditions are met.  This License explicitly affirms your unlimited
permission to run the unmodified Program.  The output from running a
covered work is covered by this License only if the output, given its
content, constitutes a covered work.  This License acknowledges your
rights of fair use or other equivalent, as provided by copyright law.

  You may make, run and propagate covered works that you do not
convey, without conditions so long as your license otherwise remains
in force.  You may convey covered works to others for the sole purpose
of having them make modifications exclusively for you, or provide you
with facilities for running those works, provided that you comply with
the terms of this License in conveying all material for which you do
not control copyright.  Those thus making or running the covered works
for you must do so exclusively on your behalf, under your direction
and control, on terms that prohibit them from making any copies of
your copyrighted material outside their relationship with you.

  Conveying under any other circumstances is permitted solely under
the conditions stated below.  Sublicensing is not allowed; section 10
makes it unnecessary.

  3. Protecting Users' Legal Rights From Anti-Circumvention Law.

  No covered work shall be deemed part of an effective technological
measure under any applicable law fulfilling obligations under article
11 of the WIPO copyright treaty adopted on 20 December 1996, or
similar laws prohibiting or restricting circumvention of such
measures.

  When you convey a covered work, you waive any legal power to forbid
circumvention of technological measures to the extent such circumvention
is effected by exercising rights under this License with respect to
the covered work, and you disclaim any intention to limit operation or
modification of the work as a means of enforcing, against the work's
users, your or third parties' legal rights to forbid circumvention of
technological measures.

  4. Conveying Verbatim Copies.

  You may convey verbatim copies of the Program's source code as you
receive it, in any medium, provided that you conspicuously and
appropriately publish on each copy an appropriate copyright notice;
keep intact all notices stating that this License and any
non-permissive terms added in accord with section 7 apply to the code;
keep intact all notices of the absence of any warranty; and give all
recipients a copy of this License along with the Program.

  You may charge any price or no price for each copy that you convey,
and you may offer support or warranty protection for a fee.

  5. Conveying Modified Source Versions.

  You may convey a work based on the Program, or the modifications to
produce it from the Program, in the form of source code under the
terms of section 4, provided that you also meet all of these conditions:

    a) The work must carry prominent notices stating that you modified
    it, and giving a relevant date.

    b) The work must carry prominent notices stating that it is
    released under this License and any conditions added under section
    7.  This requirement modifies the requirement in section 4 to
    "keep intact all notices".

    c) You must license the entire work, as a whole, under this
    License to anyone who comes into possession of a copy.  This
    License will therefore apply, along with any applicable section 7
    additional terms, to the whole of the work, and all its parts,
    regardless of how they are packaged.  This License gives no
    permission to license the work in any other way, but it does not
    invalidate such permission if you have separately received it.

    d) If the work has interactive user interfaces, each must display
    Appropriate Legal Notices; however, if the Program has interactive
    interfaces that do not display Appropriate Legal Notices, your
    work need not make them do so.

  A compilation of a covered work with other separate and independent
works, which are not by their nature extensions of the covered work,
and which are not combined with it such as to form a larger program,
in or on a volume of a storage or distribution medium, is called an
"aggregate" if the compilation and its resulting copyright are not
used to limit the access or legal rights of the compilation's users
beyond what the individual works permit.  Inclusion of a covered work
in an aggregate does not cause this License to apply to the other
parts of the aggregate.

  6. Conveying Non-Source Forms.

  You may convey a covered work in object code form under the terms
of sections 4 and 5, provided that you also convey the
machine-readable Corresponding Source under the terms of this License,
in one of these ways:

    a) Convey the object code in, or embodied in, a physical product
    (including a physical distribution medium), accompanied by the
    Corresponding Source fixed on a durable physical medium
    customarily used for software interchange.

    b) Convey the object code in, or embodied in, a physical product
    (including a physical distribution medium), accompanied by a
    written offer, valid for at least three years and valid for as
    long as you offer spare parts or customer support for that product
    model, to give anyone who possesses the object code either (1) a
    copy of the Corresponding Source for all the software in the
    product that is covered by this License, on a durable physical
    medium customarily used for software interchange, for a price no
    more than your reasonable cost of physically performing this
    conveying of source, or (2) access to copy the
    Corresponding Source from a network server at no charge.

    c) Convey individual copies of the object code with a copy of the
    written offer to provide the Corresponding Source.  This
    alternative is allowed only occasionally and noncommercially, and
    only if you received the object code with such an offer, in accord
    with subsection 6b.

    d) Convey the object code by offering access from a designated
    place (gratis or for a charge), and offer equivalent access to the
    Corresponding Source in the same way through the same place at no
    further charge.  You need not require recipients to copy the
    Corresponding Source along with the object code.  If the place to
    copy the object code is a network server, the Corresponding Source
    may be on a different server (operated by you or a third party)
    that supports equivalent copying facilities, provided you maintain
    clear directions next to the object code saying where to find the
    Corresponding Source.  Regardless of what server hosts the
    Corresponding Source, you remain obligated to ensure that it is
    available for as long as needed to satisfy these requirements.

    e) Convey the object code using peer-to-peer transmission, provided
    you inform other peers where the object code and Corresponding
    Source of the work are being offered to the general public at no
    charge under subsection 6d.

  A separable portion of the object code, whose source code is excluded
from the Corresponding Source as a System Library, need not be
included in conveying the object code work.

  A "User Product" is either (1) a "consumer product", which means any
tangible personal property which is normally used for personal, family,
or household purposes, or (2) anything designed or sold for incorporation
into a dwelling.  In determining whether a product is a consumer product,
doubtful cases shall be resolved in favor of coverage.  For a particular
product received by a particular user, "normally used" refers to a
typical or common use of that class of product, regardless of the status
of the particular user or of the way in which the particular user
actually uses, or expects or is expected to use, the product.  A product
is a consumer product regardless of whether the product has substantial
commercial, industrial or non-consumer uses, unless such uses represent
the only significant mode of use of the product.

  "Installation Information" for a User Product means any methods,
procedures, authorization keys, or other information required to install
and execute modified versions of a covered work in that User Product from
a modified version of its Corresponding Source.  The information must
suffice to ensure that the continued functioning of the modified object
code is in no case prevented or interfered with solely because
modification has been made.

  If you convey an object code work under this section in, or with, or
specifically for use in, a User Product, and the conveying occurs as
part of a transaction in which the right of possession and use of the
User Product is transferred to the recipient in perpetuity or for a
fixed term (regardless of how the transaction is characterized), the
Corresponding Source conveyed under this section must be accompanied
by the Installation Information.  But this requirement does not apply
if neither you nor any third party retains the ability to install
modified object code on the User Product (for example, the work has
been installed in ROM).

  The requirement to provide Installation Information does not include a
requirement to continue to provide support service, warranty, or updates
for a work that has been modified or installed by the recipient, or for
the User Product in which it has been modified or installed.  Access to a
network may be denied when the modification itself materially and
adversely affects the operation of the network or violates the rules and
protocols for communication across the network.

  Corresponding Source conveyed, and Installation Information provided,
in accord with this section must be in a format that is publicly
documented (and with an implementation available to the public in
source code form), and must require no special password or key for
unpacking, reading or copying.

  7. Additional Terms.

  "Additional permissions" are terms that supplement the terms of this
License by making exceptions from one or more of its conditions.
Additional permissions that are applicable to the entire Program shall
be treated as though they were included in this License, to the extent
that they are valid under applicable law.  If additional permissions
apply only to part of the Program, that part may be used separately
under those permissions, but the entire Program remains governed by
this License without regard to the additional permissions.

  When you convey a copy of a covered work, you may at your option
remove any additional permissions from that copy, or from any part of
it.  (Additional permissions may be written to require their own
removal in certain cases when you modify the work.)  You may place
additional permissions on material, added by you to a covered work,
for which you have or can give appropriate copyright permission.

  Notwithstanding any other provision of this License, for material you
add to a covered work, you may (if authorized by the copyright holders of
that material) supplement the terms of this License with terms:

    a) Disclaiming warranty or limiting liability differently from the
    terms of sections 15 and 16 of this License; or

    b) Requiring preservation of specified reasonable legal notices or
    author attributions in that material or in the Appropriate Legal
    Notices displayed by works containing it; or

    c) Prohibiting misrepresentation of the origin of that material, or
    requiring that modified versions of such material be marked in
    reasonable ways as different from the original version; or

    d) Limiting the use for publicity purposes of names of licensors or
    authors of the material; or

    e) Declining to grant rights under trademark law for use of some
    trade names, trademarks, or service marks; or

    f) Requiring indemnification of licensors and authors of that
    material by anyone who conveys the material (or modified versions of
    it) with contractual assumptions of liability to the recipient, for
    any liability that these contractual assumptions directly impose on
    those licensors and authors.

  All other non-permissive additional terms are considered "further
restrictions" within the meaning of section 10.  If the Program as you
received it, or any part of it, contains a notice stating that it is
governed by this License along with a term that is a further
restriction, you may remove that term.  If a license document contains
a further restriction but permits relicensing or conveying under this
License, you may add to a covered work material governed by the terms
of that license document, provided that the further restriction does
not survive such relicensing or conveying.

  If you add terms to a covered work in accord with this section, you
must place, in the relevant source files, a statement of the
additional terms that apply to those files, or a notice indicating
where to find the applicable terms.

  Additional terms, permissive or non-permissive, may be stated in the
form of a separately written license, or stated as exceptions;
the above requirements apply either way.

  8. Termination.

  You may not propagate or modify a covered work except as expressly
provided under this License.  Any attempt otherwise to propagate or
modify it is void, and will automatically terminate your rights under
this License (including any patent licenses granted under the third
paragraph of section 11).

  However, if you cease all violation of this License, then your
license from a particular copyright holder is reinstated (a)
provisionally, unless and until the copyright holder explicitly and
finally terminates your license, and (b) permanently, if the copyright
holder fails to notify you of the violation by some reasonable means
prior to 60 days after the cessation.

  Moreover, your license from a particular copyright holder is
reinstated permanently if the copyright holder notifies you of the
violation by some reasonable means, this is the first time you have
received notice of violation of this License (for any work) from that
copyright holder, and you cure the violation prior to 30 days after
your receipt of the notice.

  Termination of your rights under this section does not terminate the
licenses of parties who have received copies or rights from you under
this License.  If your rights have been terminated and not permanently
reinstated, you do not qualify to receive new licenses for the same
material under section 10.

  9. Acceptance Not Required for Having Copies.

  You are not required to accept this License in order to receive or
run a copy of the Program.  Ancillary propagation of a covered work
occurring solely as a consequence of using peer-to-peer transmission
to receive a copy likewise does not require acceptance.  However,
nothing other than this License grants you permission to propagate or
modify any covered work.  These actions infringe copyright if you do
not accept this License.  Therefore, by modifying or propagating a
covered work, you indicate your acceptance of this License to do so.

  10. Automatic Licensing of Downstream Recipients.

  Each time you convey a covered work, the recipient automatically
receives a license from the original licensors, to run, modify and
propagate that work, subject to this License.  You are not responsible
for enforcing compliance by third parties with this License.

  An "entity transaction" is a transaction transferring control of an
organization, or substantially all assets of one, or subdividing an
organization, or merging organizations.  If propagation of a covered
work results from an entity transaction, each party to that
transaction who receives a copy of the work also receives whatever
licenses to the work the party's predecessor in interest had or could
give under the previous paragraph, plus a right to possession of the
Corresponding Source of the work from the predecessor in interest, if
the predecessor has it or can get it with reasonable efforts.

  You may not impose any further restrictions on the exercise of the
rights granted or affirmed under this License.  For example, you may
not impose a license fee, royalty, or other charge for exercise of
rights granted under this License, and you may not initiate litigation
(including a cross-claim or counterclaim in a lawsuit) alleging that
any patent claim is infringed by making, using, selling, offering for
sale, or importing the Program or any portion of it.

  11. Patents.

  A "contributor" is a copyright holder who authorizes use under this
License of the Program or a work on which the Program is based.  The
work thus licensed is called the contributor's "contributor version".

  A contributor's "essential patent claims" are all patent claims
owned or controlled by the contributor, whether already acquired or
hereafter acquired, that would be infringed by some manner, permitted
by this License, of making, using, or selling its contributor version,
but do not include claims that would be infringed only as a
consequence of further modification of the contributor version.  For
purposes of this definition, "control" includes the right to grant
patent sublicenses in a manner consistent with the requirements of
this License.

  Each contributor grants you a non-exclusive, worldwide, royalty-free
patent license under the contributor's essential patent claims, to
make, use, sell, offer for sale, import and otherwise run, modify and
propagate the contents of its contributor version.

  In the following three paragraphs, a "patent license" is any express
agreement or commitment, however denominated, not to enforce a patent
(such as an express permission to practice a patent or covenant not to
sue for patent infringement).  To "grant" such a patent license to a
party means to make such an agreement or commitment not to enforce a
patent against the party.

  If you convey a covered work, knowingly relying on a patent license,
and the Corresponding Source of the work is not available for anyone
to copy, free of charge and under the terms of this License, through a
publicly available network server or other readily accessible means,
then you must either (1) cause the Corresponding Source to be so
available, or (2) arrange to deprive yourself of the benefit of the
patent license for this particular work, or (3) arrange, in a manner
consistent with the requirements of this License, to extend the patent
license to downstream recipients.  "Knowingly relying" means you have
actual knowledge that, but for the patent license, your conveying the
covered work in a country, or your recipient's use of the covered work
in a country, would infringe one or more identifiable patents in that
country that you have reason to believe are valid.

  If, pursuant to or in connection with a single transaction or
arrangement, you convey, or propagate by procuring conveyance of, a
covered work, and grant a patent license to some of the parties
receiving the covered work authorizing them to use, propagate, modify
or convey a specific copy of the covered work, then the patent license
you grant is automatically extended to all recipients of the covered
work and works based on it.

  A patent license is "discriminatory" if it does not include within
the scope of its coverage, prohibits the exercise of, or is
conditioned on the non-exercise of one or more of the rights that are
specifically granted under this License.  You may not convey a covered
work if you are a party to an arrangement with a third party that is
in the business of distributing software, under which you make payment
to the third party based on the extent of your activity of conveying
the work, and under which the third party grants, to any of the
parties who would receive the covered work from you, a discriminatory
patent license (a) in connection with copies of the covered work
conveyed by you (or copies made from those copies), or (b) primarily
for and in connection with specific products or compilations that
contain the covered work, unless you entered into that arrangement,
or that patent license was granted, prior to 28 March 2007.

  Nothing in this License shall be construed as excluding or limiting
any implied license or other defenses to infringement that may
otherwise be available to you under applicable patent law.

  12. No Surrender of Others' Freedom.

  If conditions are imposed on you (whether by court order, agreement or
otherwise) that contradict the conditions of this License, they do not
excuse you from the conditions of this License.  If you cannot convey a
covered work so as to satisfy simultaneously your obligations under this
License and any other pertinent obligations, then as a consequence you may
not convey it at all.  For example, if you agree to terms that obligate you
to collect a royalty for further conveying from those to whom you convey
the Program, the only way you could satisfy both those terms and this
License would be to refrain entirely from conveying the Program.

  13. Remote Network Interaction; Use with the GNU General Public License.

  Notwithstanding any other provision of this License, if you modify the
Program, your modified version must prominently offer all users
interacting with it remotely through a computer network (if your version
supports such interaction) an opportunity to receive the Corresponding
Source of your version by providing access to the Corresponding Source
from a network server at no charge, through some standard or customary
means of facilitating copying of software.  This Corresponding Source
shall include the Corresponding Source for any work covered by version 3
of the GNU General Public License that is incorporated pursuant to the
following paragraph.

  Notwithstanding any other provision of this License, you have
permission to link or combine any covered work with a work licensed
under version 3 of the GNU General Public License into a single
combined work, and to convey the resulting work.  The terms of this
License will continue to apply to the part which is the covered work,
but the work with which it is combined will remain governed by version
3 of the GNU General Public License.

  14. Revised Versions of this License.

  The Free Software Foundation may publish revised and/or new versions of
the GNU Affero General Public License from time to time.  Such new versions
will be similar in spirit to the present version, but may differ in detail to
address new problems or concerns.

  Each version is given a distinguishing version number.  If the
Program specifies that a certain numbered version of the GNU Affero General
Public License "or any later version" applies to it, you have the
option of following the terms and conditions either of that numbered
version or of any later version published by the Free Software
Foundation.  If the Program does not specify a version number of the
GNU Affero General Public License, you may choose any version ever published
by the Free Software Foundation.

  If the Program specifies that a proxy can decide which future
versions of the GNU Affero General Public License can be used, that proxy's
public statement of acceptance of a version permanently authorizes you
to choose that version for the Program.

  Later license versions may give you additional or different
permissions.  However, no additional obligations are imposed on any
author or copyright holder as a result of your choosing to follow a
later version.

  15. Disclaimer of Warranty.

  THERE IS NO WARRANTY FOR THE PROGRAM, TO THE EXTENT PERMITTED BY
APPLICABLE LAW.  EXCEPT WHEN OTHERWISE STATED IN WRITING THE COPYRIGHT
HOLDERS AND/OR OTHER PARTIES PROVIDE THE PROGRAM "AS IS" WITHOUT WARRANTY
OF ANY KIND, EITHER EXPRESSED OR IMPLIED, INCLUDING, BUT NOT LIMITED TO,
THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
PURPOSE.  THE ENTIRE RISK AS TO THE QUALITY AND PERFORMANCE OF THE PROGRAM
IS WITH YOU.  SHOULD THE PROGRAM PROVE DEFECTIVE, YOU ASSUME THE COST OF
ALL NECESSARY SERVICING, REPAIR OR CORRECTION.

  16. Limitation of Liability.

  IN NO EVENT UNLESS REQUIRED BY APPLICABLE LAW OR AGREED TO IN WRITING
WILL ANY COPYRIGHT HOLDER, OR ANY OTHER PARTY WHO MODIFIES AND/OR CONVEYS
THE PROGRAM AS PERMITTED ABOVE, BE LIABLE TO YOU FOR DAMAGES, INCLUDING ANY
GENERAL, SPECIAL, INCIDENTAL OR CONSEQUENTIAL DAMAGES ARISING OUT OF THE
USE OR INABILITY TO USE THE PROGRAM (INCLUDING BUT NOT LIMITED TO LOSS OF
DATA OR DATA BEING RENDERED INACCURATE OR LOSSES SUSTAINED BY YOU OR THIRD
PARTIES OR A FAILURE OF THE PROGRAM TO OPERATE WITH ANY OTHER PROGRAMS),
EVEN IF SUCH HOLDER OR OTHER PARTY HAS BEEN ADVISED OF THE POSSIBILITY OF
SUCH DAMAGES.

  17. Interpretation of Sections 15 and 16.

  If the disclaimer of warranty and limitation of liability provided
above cannot be given local legal effect according to their terms,
reviewing courts shall apply local law that most closely approximates
an absolute waiver of all civil liability in connection with the
Program, unless a warranty or assumption of liability accompanies a
copy of the Program in return for a fee.

                     END OF TERMS AND CONDITIONS

            How to Apply These Terms to Your New Programs

  If you develop a new program, and you want it to be of the greatest
possible use to the public, the best way to achieve this is to make it
free software which everyone can redistribute and change under these terms.

  To do so, attach the following notices to the program.  It is safest
to attach them to the start of each source file to most effectively
state the exclusion of warranty; and each file should have at least
the "copyright" line and a pointer to where the full notice is found.

    <one line to give the program's name and a brief idea of what it does.>
    Copyright (C) <year>  <name of author>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.

Also add information on how to contact you by electronic and paper mail.

  If your software can interact with users remotely through a computer
network, you should also make sure that it provides a way for users to
get its source.  For example, if your program is a web application, its
interface could display a "Source" link that leads users to an archive
of the code.  There are many ways you could offer source, and different
solutions will be better for different programs; see section 13 for the
specific requirements.

  You should also get your employer (if you work as a programmer) or school,
if any, to sign a "copyright disclaimer" for the program, if necessary.
For more information on this, and how to apply and follow the GNU AGPL, see
<http://www.gnu.org/licenses/>.
```

## File: README.md
```markdown
# Z-Library Catalog pro Android

Samostatný zdrojový projekt v Javě 17, bez KOReaderu. Minimální verze je Android 8 (API 26). Jde o základní katalog, nikoli čtečku nebo správce stahování.

## Otevření v Android Studiu

1. Rozbal ZIP. V Android Studiu zvol **File > Open** a otevři složku `ZLibraryCatalog`, ve které je `settings.gradle`.
2. Projekt používá Android Gradle Plugin 8.9.2, Gradle 8.14.9 a Android SDK Platform 35. Nainstaluj SDK 35 přes **Tools > SDK Manager**. V nastavení **Build, Execution, Deployment > Build Tools > Gradle** použij JDK 17, JDK 21 nebo JDK 25.
3. Po Gradle Sync vyber emulátor nebo telefon a stiskni **Run**. Alternativně v kořeni projektu spusť `gradle :app:assembleDebug`.
4. Při prvním spuštění v Nastavení zadej ověřenou HTTPS doménu nebo zvol **Zkontrolovat server a najít alternativy**. Odpověď API potvrzuje dostupnost, nikoli vlastníka domény. Přihlaš se až po ověření, že doméně důvěřuješ.

## Funkce a bezpečnost

- Přihlášení e-mailem a heslem. Heslo se neukládá. Volba zapamatování ukládá jen ID a klíč relace šifrované pomocí AES-256-GCM s klíčem v Android Keystore. Doména je součástí autentizovaných dat. Odhlášení maže lokální klíč i relaci, nikoli relaci na serveru.
- Vyhledávání knih a článků, výběr více jazyků a formátů, řazení a další stránky výsledků. Filtr formátu se u článků neposílá.
- Discover: populární a doporučené knihy. Detail: metadata a anotace, pokud je API vrátí.
- Kontrola serveru při otevření a každých pět minut v popředí, pokud je zapnutá. Alternativy lze vyhledat ručně. Změna domény vyžaduje potvrzení a nové přihlášení. Kontroly dostupnosti ani přesměrování neposílají heslo či klíč relace na jiný server.

## Import existující relace

1. V Nastavení zvol ověřenou HTTPS doménu, na které je otevřená tvoje vlastní relace v prohlížeči.
2. Na obrazovce Přihlášení vyber **Použít existující relaci** a vlož jednotlivé hodnoty cookies `remix_userid` a `remix_userkey`. Aplikace sama nečte cookies prohlížeče ani schránku.
3. Stiskni **Ověřit a přihlásit se**. Aplikace ověří relaci na `/eapi/user/profile` bez volání přihlašovacího API a bez následování přesměrování. Pokud server relaci nepotvrdí, aplikace ji neuloží. Při zapnutém zapamatování se použije stávající šifrování v Android Keystore.

## Ověření po sestavení

1. Vyzkoušej chybné a následně platné přihlášení na ověřené doméně.
2. Vyhledej titul, zvol češtinu a EPUB, otevři detail a zkus další stránku. Zkontroluj obě karty Discover.
3. Ukonči aplikaci a otevři ji znovu se zapamatováním i bez něj. Ověř odhlášení a to, že při změně domény je nutné nové přihlášení.

Prošla kontrola syntaxe Java, struktury manifestu a archivu. APK ani živé přihlášení nebyly v tomto prostředí otestovány. API je neoficiální a server může jednotlivé funkce změnit nebo odmítnout.

Síťová vrstva vychází z přiloženého KOReader pluginu ZlibraryKO/zlibrary.koplugin. Součástí je původní licence AGPL-3.0 a seznam domén z pluginu.
```

## File: settings.gradle
```
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = 'ZLibraryCatalog'
include ':app'
```
