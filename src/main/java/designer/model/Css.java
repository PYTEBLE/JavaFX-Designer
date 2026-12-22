package designer.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Liest und ändert einzelne Angaben in einem CSS-Text. Geändert wird immer nur die betroffene Stelle;
 * Kommentare, Reihenfolge und Unbekanntes bleiben stehen, wie sie sind.
 */
public final class Css {
    /** Eine Regel mit ihren Stellen im Text. {@code from} bis {@code to} umfasst sie ganz, body den Teil zwischen den Klammern. */
    public record Rule(String selector, int from, int body, int bodyEnd, int to) {}

    private record Decl(String name, String value, int from, int valueFrom, int to) {}

    /** Reihenfolge der Zustände: Was gleichzeitig zutrifft, soll in dieser Folge gewinnen. */
    private static final List<String> STATES = List.of("", ":selected", ":focused", ":hover", ":pressed", ":disabled");

    private Css() {}

    public static List<Rule> rules(String css) {
        List<Rule> out = new ArrayList<>();
        int i = 0, n = css.length();
        while (i < n) {
            i = skipBlank(css, i);
            if (i >= n) break;
            int stop = find(css, i, "{;}");
            if (stop >= n) break;
            if (css.charAt(stop) != '{') {
                i = stop + 1;
                continue;
            }
            int end = close(css, stop + 1);
            String selector = selector(stripComments(css.substring(i, stop)));
            if (!selector.startsWith("@")) out.add(new Rule(selector, i, stop + 1, end, Math.min(n, end + 1)));
            i = end + 1;
        }
        return out;
    }

    /** Wert einer Angabe oder null. Bei mehreren gleichen Regeln gilt wie in JavaFX die letzte. */
    public static String get(String css, String selector, String property) {
        String found = null;
        for (Rule r : rules(css)) {
            if (!r.selector.equals(selector(selector))) continue;
            for (Decl d : decls(css, r)) if (d.name.equals(property)) found = d.value;
        }
        return found;
    }

    /** Der Teil hinter der Farbvorlage: das, was der Nutzer selbst gestaltet hat. */
    public static String own(String css) {
        return css.substring(Theme.end(css));
    }

    /**
     * Setzt eine Angabe oder entfernt sie bei leerem Wert. Leere Regeln verschwinden.
     * Die Farbvorlage bleibt unberührt; eigene Angaben stehen dahinter und gehen vor.
     */
    public static String set(String css, String selector, String property, String value) {
        String own = own(css);
        String next = change(own, selector, property, value);
        if (next.equals(own)) return css;
        String theme = css.substring(0, css.length() - own.length());
        return theme.isEmpty() || next.isBlank() ? theme + next.stripLeading() : theme + "\n" + next.stripLeading();
    }

    private static String change(String css, String selector, String property, String value) {
        String s = selector(selector);
        boolean remove = value == null || value.isBlank();
        List<Rule> all = rules(css);
        for (int i = all.size() - 1; i >= 0; i--) {
            Rule r = all.get(i);
            if (!r.selector.equals(s)) continue;
            List<Decl> ds = decls(css, r);
            for (int k = ds.size() - 1; k >= 0; k--) {
                Decl d = ds.get(k);
                if (!d.name.equals(property)) continue;
                if (!remove) return css.substring(0, d.valueFrom) + value.trim() + css.substring(d.to);
                int to = d.to < r.bodyEnd && css.charAt(d.to) == ';' ? d.to + 1 : d.to, from = d.from;
                while (from > r.body && (css.charAt(from - 1) == ' ' || css.charAt(from - 1) == '\t')) from--;
                if (from > r.body && css.charAt(from - 1) == '\n') from--;
                // Auch frühere gleiche Angaben müssen weg, sonst käme dort ein alter Wert zum Vorschein.
                return change(dropEmpty(css.substring(0, from) + css.substring(to), s), selector, property, null);
            }
        }
        if (remove) return css;
        for (int i = all.size() - 1; i >= 0; i--) {
            Rule r = all.get(i);
            if (!r.selector.equals(s)) continue;
            String body = css.substring(r.body, r.bodyEnd), kept = body.stripTrailing();
            boolean open = !decls(css, r).isEmpty() && !stripComments(kept).stripTrailing().endsWith(";");
            return css.substring(0, r.body) + kept + (open ? ";" : "") + "\n    " + property + ": " + value.trim() + ";\n" + css.substring(r.bodyEnd);
        }
        String rule = s + " {\n    " + property + ": " + value.trim() + ";\n}\n";
        int at = place(css, all, s);
        if (at < 0) return css.isBlank() ? rule : css.stripTrailing() + "\n\n" + rule;
        return css.substring(0, at) + rule + "\n" + css.substring(at);
    }

    public static String remove(String css, String selector) {
        String s = selector(selector), own = own(css), theme = css.substring(0, css.length() - own.length());
        for (Rule r : rules(own)) if (r.selector.equals(s)) return remove(theme + cut(own, r), selector);
        return css;
    }

    /** Alle Angaben einer Regel, in ihrer Reihenfolge. */
    public static java.util.Map<String, String> all(String css, String selector) {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        for (Rule r : rules(css)) if (r.selector.equals(selector(selector))) decls(css, r).forEach(d -> out.put(d.name, d.value));
        return out;
    }

    /** Der Selektor ohne Zustand am Ende, etwa ".button" für ".button:hover". */
    public static String base(String selector) {
        String state = state(selector);
        return selector.substring(0, selector.length() - state.length());
    }

    public static String state(String selector) {
        for (String s : STATES) if (!s.isEmpty() && selector.endsWith(s)) return s;
        return "";
    }

    /** Verweise wie url(bild.png) gelten ab dem Ort der CSS-Datei; für die Leinwand werden sie vollständig ausgeschrieben. */
    public static String absolute(String css, java.net.URI folder) {
        var m = java.util.regex.Pattern.compile("url\\(\\s*([\"']?)([^\"')]+)\\1\\s*\\)").matcher(css);
        return m.replaceAll(x -> {
            try {
                return java.util.regex.Matcher.quoteReplacement("url(\"" + folder.resolve(x.group(2).trim().replace(" ", "%20")) + "\")");
            } catch (IllegalArgumentException e) {
                return java.util.regex.Matcher.quoteReplacement(x.group());
            }
        });
    }

    // Eine neue Regel darf vorhandene Zustände nicht verdecken: gedrückt muss nach überfahren stehen, Klassen nach Typen.
    private static int place(String css, List<Rule> all, String s) {
        String base = base(s);
        int rank = STATES.indexOf(state(s));
        int after = -1;
        for (Rule r : all) {
            if (!base(r.selector).equals(base)) continue;
            if (STATES.indexOf(state(r.selector)) > rank) return r.from;
            after = r.to;
        }
        if (after >= 0) {
            int next = skipSpace(css, after);
            return next >= css.length() ? -1 : next;
        }
        if (!isType(base)) return -1;
        for (Rule r : all) if (base(r.selector).matches("\\.[\\w-]+") && !isType(base(r.selector))) return r.from;
        return -1;
    }

    private static boolean isType(String base) {
        return base.equals(".root") || Catalog.all().stream().anyMatch(t -> Catalog.selector(t.name()).equals(base));
    }

    private static String dropEmpty(String css, String s) {
        for (Rule r : rules(css)) if (r.selector.equals(s) && css.substring(r.body, r.bodyEnd).isBlank()) return cut(css, r);
        return css;
    }

    private static String cut(String css, Rule r) {
        String a = css.substring(0, r.from), b = css.substring(r.to).stripLeading();
        return b.isEmpty() ? a.isBlank() ? "" : a.stripTrailing() + "\n" : a + b;
    }

    private static List<Decl> decls(String css, Rule r) {
        List<Decl> out = new ArrayList<>();
        int i = r.body;
        while (i < r.bodyEnd) {
            i = skipBlank(css, i);
            if (i >= r.bodyEnd) break;
            int end = Math.min(r.bodyEnd, find(css, i, ";}")), colon = css.indexOf(':', i);
            if (colon > 0 && colon < end) {
                int v = skipSpace(css, colon + 1), to = end;
                while (to > v && Character.isWhitespace(css.charAt(to - 1))) to--;
                if (v <= to) out.add(new Decl(css.substring(i, colon).trim(), css.substring(v, to), i, v, to));
            }
            i = end + 1;
        }
        return out;
    }

    private static String selector(String s) {
        return s.trim().replaceAll("\\s+", " ");
    }

    private static String stripComments(String s) {
        return s.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static int close(String css, int i) {
        for (int depth = 1; ; i++) {
            i = find(css, i, "{}");
            if (i >= css.length()) return css.length();
            depth += css.charAt(i) == '{' ? 1 : -1;
            if (depth == 0) return i;
        }
    }

    /** Nächste Stelle mit einem der Zeichen, außerhalb von Kommentaren, Anführungszeichen und runden Klammern. */
    private static int find(String css, int i, String chars) {
        int depth = 0;
        for (; i < css.length(); i++) {
            char c = css.charAt(i);
            if (css.startsWith("/*", i)) {
                int e = css.indexOf("*/", i + 2);
                if (e < 0) return css.length();
                i = e + 1;
            } else if (c == '"' || c == '\'') {
                int e = css.indexOf(c, i + 1);
                if (e < 0) return css.length();
                i = e;
            } else if (c == '(') depth++;
            else if (c == ')') depth = Math.max(0, depth - 1);
            else if (depth == 0 && chars.indexOf(c) >= 0) return i;
        }
        return css.length();
    }

    private static int skipSpace(String css, int i) {
        while (i < css.length() && Character.isWhitespace(css.charAt(i))) i++;
        return i;
    }

    private static int skipBlank(String css, int i) {
        while (true) {
            i = skipSpace(css, i);
            if (!css.startsWith("/*", i)) return i;
            int e = css.indexOf("*/", i + 2);
            if (e < 0) return css.length();
            i = e + 2;
        }
    }
}
