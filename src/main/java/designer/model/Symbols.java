package designer.model;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Die Symbole für Knöpfe, Beschriftungen und Menüs. Im FXML steht ein Symbol als SVGPath, das fertige Programm
 * braucht deshalb keine Bibliothek. Seine Farbe kommt aus der Stilvorlage (Klasse „symbol“, Farbe „-symbol“).
 */
public final class Symbols {
    public record Symbol(String name, String words, String path) {
        public String label() {
            return words.split(",")[0];
        }

        boolean matches(String query) {
            return (words + " " + name).toLowerCase(Locale.GERMAN).contains(query);
        }
    }

    public static final int SIZE = 16;
    private static final Map<String, Symbol> ALL = new TreeMap<>();

    static {
        try (InputStream in = Symbols.class.getResourceAsStream("/designer/symbole.properties")) {
            Properties p = new Properties();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            p.forEach((k, v) -> {
                String[] s = v.toString().split("\\|");
                ALL.put(k.toString(), new Symbol(k.toString(), s[0], s[1]));
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Symbols() {}

    public static Symbol get(String name) {
        return name == null ? null : ALL.get(name);
    }

    /** Nach Bezeichnung geordnet; ein leerer Suchtext findet alle. */
    public static List<Symbol> find(String query) {
        String q = query.trim().toLowerCase(Locale.GERMAN);
        return ALL.values().stream().filter(s -> s.matches(q)).sorted(java.util.Comparator.comparing(Symbol::label, java.text.Collator.getInstance(Locale.GERMAN))).toList();
    }

    static Raw write(Element e) {
        Symbol s = get(e.get("#icon"));
        if (s == null) return null;
        double size = Math.max(4, e.num("#iconSize", SIZE));
        String px = number(size), k = number(Math.round(size / 24 * 1000) / 1000.0);
        Map<String, String> path = new TreeMap<>(Map.of("content", s.path, "fill", "TRANSPARENT", "stroke", "#333333", "strokeWidth", "2", "strokeLineCap", "ROUND",
                "strokeLineJoin", "ROUND", "scaleX", k, "scaleY", k, "styleClass", "symbol"));
        // Ein Symbol trägt immer die Farbe seiner Beschriftung.
        String color = Style.get(e, "-fx-text-fill");
        if (color != null) path.put("style", "-fx-stroke: " + color + ";");
        return Raw.of("graphic", Map.of(), Raw.of("StackPane", Map.of("minWidth", px, "minHeight", px, "prefWidth", px, "prefHeight", px), Raw.of("SVGPath", path)));
    }

    static boolean read(Element e, Raw graphic) {
        if (graphic.children().size() != 1 || !graphic.children().get(0).name().equals("StackPane")) return false;
        Raw pane = graphic.children().get(0);
        if (pane.children().size() != 1 || !pane.children().get(0).name().equals("SVGPath")) return false;
        String path = pane.children().get(0).attrs().get("content"), size = pane.attrs().get("prefWidth");
        for (Symbol s : ALL.values()) {
            if (!s.path.equals(path)) continue;
            Element like = new Element(e.type).set("#icon", s.name).set("style", e.get("style"));
            if (size != null && !size.equals(String.valueOf(SIZE))) like.set("#iconSize", size);
            // Von Hand veränderte Symbole bleiben, wie sie sind.
            if (!same(write(like), graphic)) return false;
            e.set("#icon", s.name).set("#iconSize", like.get("#iconSize"));
            return true;
        }
        return false;
    }

    private static boolean same(Raw a, Raw b) {
        if (!a.name().equals(b.name()) || !a.attrs().equals(b.attrs()) || a.children().size() != b.children().size()) return false;
        for (int i = 0; i < a.children().size(); i++) if (!same(a.children().get(i), b.children().get(i))) return false;
        return true;
    }

    static String number(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
    }
}
