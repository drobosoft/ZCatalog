package com.drobosoft.ZCatalog;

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

    static final class Profile {
        final String id;
        final int downloadsToday, downloadsLimit;
        Profile(String id, int downloadsToday, int downloadsLimit) {
            this.id = id;
            this.downloadsToday = downloadsToday;
            this.downloadsLimit = downloadsLimit;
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
                    c.setRequestProperty("source", "android");
                }

                Map<String, String> cookies = new LinkedHashMap<>(extraCookies);
                if (session != null) {
                    cookies.put("remix_userid", session.id);
                    cookies.put("remix_userkey", session.key);
                    c.setRequestProperty("remix-userid", session.id);
                    c.setRequestProperty("remix-userkey", session.key);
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

    static Profile profile(String host, Session s) throws Exception {
        JSONObject d = json(host, "/eapi/user/profile", null, s, true);
        JSONObject user = d.optJSONObject("user");
        if (d.optInt("success") != 1 || user == null || user.isNull("downloads_today")) {
            throw new Failure(200, "Server nepotvrdil platnou relaci.", true);
        }
        String id = val(user, "id");
        if (id.isEmpty()) id = val(user, "user_id");
        int today = user.optInt("downloads_today", -1);
        int limit = user.optInt("downloads_limit", -1);
        return new Profile(id, today, limit);
    }

    static Session verifyImportedSession(String host, Session candidate) throws Exception {
        Log.i(TAG, "Ověřuji importovanou relaci");
        Profile p = profile(host, candidate);
        if (!p.id.isEmpty() && !p.id.equals(candidate.id)) {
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

    static JSONObject popular(String host, Session s, Set<String> langs, Set<String> formats, int page) throws Exception {
        if (page == 1) {
            try {
                JSONObject res = json(host, "/eapi/book/most-popular", null, s, true);
                if (!books(res).isEmpty()) return res;
            } catch (Exception ignored) { }
            try {
                JSONObject res = json(host, "/eapi/book/popular", null, s, true);
                if (!books(res).isEmpty()) return res;
            } catch (Exception ignored) { }
        }
        return search(host, s, "", langs, formats, false, page, "popular");
    }

    static JSONObject recommended(String host, Session s, Set<String> preferredLangs) throws Exception {
        List<JSONObject> combined = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        Set<String> historyIds = new HashSet<>();

        // 1) Načti reálnou historii stažených (příp. oblíbených) a najdi podobné knihy přes /similar
        List<JSONObject> seeds = new ArrayList<>();
        try {
            JSONObject dl = json(host, "/eapi/user/book/downloaded?limit=8&page=1", null, s, true);
            List<JSONObject> dlBooks = books(dl);
            for (JSONObject b : dlBooks) {
                String id = val(b, "id");
                if (!id.isEmpty()) historyIds.add(id);
                if (seeds.size() < 3) seeds.add(b);
            }
        } catch (Failure e) {
            if (e.status == BLOCKED || e.status == 429 || e.sessionExpired) throw e;
        } catch (Exception ignored) { }

        if (seeds.isEmpty()) {
            try {
                JSONObject sv = json(host, "/eapi/user/book/saved?limit=5&page=1", null, s, true);
                for (JSONObject b : books(sv)) {
                    String id = val(b, "id");
                    if (!id.isEmpty()) historyIds.add(id);
                    if (seeds.size() < 3) seeds.add(b);
                }
            } catch (Exception ignored) { }
        }

        for (JSONObject seed : seeds) {
            String id = val(seed, "id"), hash = val(seed, "hash");
            if (id.isEmpty() || hash.isEmpty()) continue;
            try {
                JSONObject sim = json(host, "/eapi/book/" + id + "/" + hash + "/similar", null, s, true);
                for (JSONObject b : books(sim)) {
                    String bid = val(b, "id");
                    if (bid.isEmpty() || historyIds.contains(bid) || !seenIds.add(bid)) continue;
                    combined.add(b);
                }
            } catch (Failure e) {
                if (e.status == BLOCKED || e.status == 429 || e.sessionExpired) throw e;
            } catch (Exception ignored) { }
        }

        // 2) Doplň serverová doporučení z /eapi/user/book/recommended
        Failure recFailure = null;
        try {
            JSONObject rec = json(host, "/eapi/user/book/recommended", null, s, true);
            for (JSONObject b : books(rec)) {
                String bid = val(b, "id");
                if (bid.isEmpty() || historyIds.contains(bid) || !seenIds.add(bid)) continue;
                combined.add(b);
            }
        } catch (Failure e) {
            recFailure = e;
        }

        if (combined.isEmpty() && recFailure != null) throw recFailure;

        // 3) Pokud má uživatel nastavené preferované jazyky, posuň je před ostatní (čínské apod.)
        if (preferredLangs != null && !preferredLangs.isEmpty()) {
            List<JSONObject> matching = new ArrayList<>();
            List<JSONObject> other = new ArrayList<>();
            for (JSONObject b : combined) {
                String lang = val(b, "language").trim().toLowerCase(Locale.ROOT);
                if (lang.isEmpty() || preferredLangs.contains(lang)) matching.add(b);
                else other.add(b);
            }
            combined.clear();
            combined.addAll(matching);
            // Pokud v preferovaném jazyce už máme dost výsledků, ostatní (např. čínské) vůbec nepřimíchávej
            if (matching.size() < 5) combined.addAll(other);
        }

        JSONArray arr = new JSONArray();
        for (JSONObject b : combined) arr.put(b);
        return new JSONObject().put("success", 1).put("books", arr);
    }

    static JSONObject categoryBooks(String host, Session s, String categoryQuery, Set<String> langs, Set<String> formats, int page) throws Exception {
        return search(host, s, categoryQuery, langs, formats, false, page, "popular");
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
                        c.setRequestProperty("source", "android");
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
