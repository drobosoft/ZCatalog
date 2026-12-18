package com.drobosoft.ZCatalog;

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
