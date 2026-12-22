package designer.model;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

/** Liest und schreibt einzelne Angaben in einem style-Attribut. */
public final class Style {
    private Style() {}

    public static Map<String, String> parse(String style) {
        Map<String, String> out = new LinkedHashMap<>();
        if (style == null) return out;
        int depth = 0;
        char quote = 0;
        StringBuilder part = new StringBuilder();
        for (char c : (style + ";").toCharArray()) {
            if (quote != 0) {
                if (c == quote) quote = 0;
            } else if (c == '"' || c == '\'') quote = c;
            else if (c == '(') depth++;
            else if (c == ')') depth--;
            else if (c == ';' && depth <= 0) {
                put(out, part.toString());
                part.setLength(0);
                continue;
            }
            part.append(c);
        }
        put(out, part.toString());
        return out;
    }

    private static void put(Map<String, String> out, String decl) {
        int colon = decl.indexOf(':');
        if (colon > 0) out.put(decl.substring(0, colon).trim(), decl.substring(colon + 1).trim());
    }

    public static String get(Element e, String property) {
        return parse(e.get("style")).get(property);
    }

    public static void set(Element e, String property, String value) {
        Map<String, String> map = parse(e.get("style"));
        if (value == null || value.isBlank()) map.remove(property);
        else map.put(property, value.trim());
        e.set("style", map.entrySet().stream().map(x -> x.getKey() + ": " + x.getValue() + ";").collect(Collectors.joining(" ")));
    }
}
