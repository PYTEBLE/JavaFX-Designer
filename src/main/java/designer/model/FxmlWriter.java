package designer.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Schreibt FXML. Dieselbe Klasse erzeugt die Exportdatei und die Fassung für die Leinwand,
 * damit beide nicht auseinanderlaufen können. Die Leinwand-Fassung lässt weg, was ohne das
 * Programm des Nutzers nicht lädt: Controller, Ereignisse, Bindungen und eigene Klassen.
 */
public final class FxmlWriter {
    private final Doc doc;
    private final boolean design;
    private final StringBuilder out = new StringBuilder();
    private final Set<String> imports = new TreeSet<>();
    private final Set<String> groups = new HashSet<>();
    private boolean unresolved;
    /** Wo im Text die Kopfzeile jedes Elements steht. */
    private final Map<Integer, int[]> places = new java.util.HashMap<>();

    private FxmlWriter(Doc doc, boolean design) {
        this.doc = doc;
        this.design = design;
    }

    public static String export(Doc doc) {
        return new FxmlWriter(doc, false).run();
    }

    /** Fassung für die Leinwand: Jeder Baustein trägt seine Kennung als fx:id "jfxd_…". */
    public static String design(Doc doc) {
        return new FxmlWriter(doc, true).run();
    }

    /** Anfang und Ende der Kopfzeile eines Elements im Text von {@link #export}; null, wenn es nicht vorkommt. */
    public static int[] place(Doc doc, Element e) {
        FxmlWriter w = new FxmlWriter(doc, false);
        int head = w.run().length() - w.out.length();
        int[] p = w.places.get(e.uid);
        return p == null ? null : new int[] {head + p[0], head + p[1]};
    }

    public static String designId(Element e) {
        return "jfxd_" + e.uid;
    }

    private String run() {
        element(doc.root, 0);
        if (!design) doc.imports.stream().filter(i -> !coveredByOwn(i)).forEach(imports::add);
        StringBuilder head = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\n");
        if (!design) doc.instructions.forEach(i -> head.append("<?").append(i).append("?>\n"));
        for (String i : imports) head.append("<?import ").append(i).append("?>\n");
        return head.append('\n').append(out).toString();
    }

    /** Importe von Bausteinen, die nicht mehr vorkommen, werden nicht mitgeschleppt. */
    private boolean coveredByOwn(String i) {
        // Sammelimporte aus JavaFX sind überflüssig, sobald jede benutzte Klasse einzeln genannt ist.
        if (i.endsWith(".*")) return !unresolved && Doc.FX_PACKAGES.contains(i.substring(0, i.length() - 2));
        Catalog.Type t = Catalog.get(i.substring(i.lastIndexOf('.') + 1));
        return t != null && i.equals(t.pkg() + "." + t.name());
    }

    private void need(String name) {
        if (name.contains(":")) return;
        String fqcn = doc.resolve(name);
        // Innere Klassen findet der FXMLLoader nur über einen Sammelimport.
        if (fqcn != null && fqcn.contains("$")) imports.add(fqcn.substring(0, fqcn.lastIndexOf('.')) + ".*");
        else if (fqcn != null) imports.add(fqcn);
        else unresolved = true;
    }

    private void element(Element e, int depth) {
        boolean placeholder = design && !doc.renderable(e);
        boolean fxRoot = e == doc.root && doc.fxRoot && !design;
        String tag = placeholder ? "StackPane" : fxRoot ? "fx:root" : e.type;
        need(placeholder ? "StackPane" : e.type);

        Map<String, String> attrs = new LinkedHashMap<>();
        if (fxRoot) attrs.put("type", e.type);
        if (design) attrs.put("fx:id", designId(e));
        else if (e.get("fx:id") != null) attrs.put("fx:id", e.get("fx:id"));
        if (design && e.get("fx:id") != null && e.get("id") == null) attrs.put("id", e.get("fx:id"));
        e.attrs.forEach((k, v) -> {
            if (k.startsWith("#") || k.equals("fx:id")) return;
            if (k.contains(".")) need(k.substring(0, k.indexOf('.')));
            if (design && e == doc.root && k.equals("stylesheets")) {
                // Die gemeinsame Vorlage hängt Rendered mit ihrem aktuellen Stand an, auch ungespeichert.
                v = java.util.Arrays.stream(v.split(",")).map(String::trim).filter(r -> !doc.sheet.name.equals(Sheet.local(r))).collect(java.util.stream.Collectors.joining(", "));
                if (v.isEmpty()) return;
            }
            if (placeholder && !k.contains(".") && !Set.of("layoutX", "layoutY", "prefWidth", "prefHeight", "minWidth", "minHeight", "maxWidth", "maxHeight").contains(k)) return;
            attribute(attrs, k, v);
        });
        // Auf der Leinwand würde sonst jede Änderung das Diagramm neu aufbauen lassen.
        if (e.type.equals("PieChart") && e.get("#data") != null) attrs.put("userData", literal(e.get("#data")));
        if (design && Charts.is(e.type)) attrs.put("animated", "false");
        if (placeholder) attrs.put("style", "-fx-border-color: #a3452a; -fx-border-style: dashed; -fx-background-color: #a3452a22;");

        List<Raw> nested = placeholder ? new ArrayList<>() : nested(e, attrs);
        String margin = e.get("#margin");
        if (margin != null && e.parent != null) {
            String owner = e.parent.type;
            if (Set.of("VBox", "HBox", "BorderPane", "GridPane", "StackPane", "FlowPane", "TilePane").contains(owner)) {
                nested.add(Raw.of(owner + ".margin", Map.of(), insets(margin)));
            }
        }

        if (!design) notes(e.notes, depth);
        int from = indent(depth).length();
        out.append('<').append(tag);
        if (e == doc.root) {
            out.append(" xmlns=\"http://javafx.com/javafx/21\" xmlns:fx=\"http://javafx.com/fxml/1\"");
            if (!design && doc.controller != null && !doc.controller.isBlank()) out.append(" fx:controller=\"").append(escape(doc.controller)).append('"');
        }
        write(attrs);

        if (placeholder) {
            need("Label");
            out.append(">\n");
            indent(depth + 1).append("<Label text=\"").append(escape(literal(e.type))).append("\"/>\n");
            indent(depth).append("</").append(tag).append(">\n");
            return;
        }
        boolean empty = nested.isEmpty() && e.children.isEmpty() && (design || e.tail.isEmpty());
        out.append(empty ? "/>\n" : ">\n");
        places.put(e.uid, new int[] {from, out.length() - 1});
        if (empty) return;
        for (Raw r : nested) raw(r, depth + 1);
        Set<String> slots = new java.util.LinkedHashSet<>();
        Catalog.Type t = Catalog.get(e.type);
        if (t != null) t.slots().forEach(s -> slots.add(s.name()));
        e.children.forEach(c -> slots.add(c.slot));
        for (String s : slots) {
            List<Element> kids = e.childrenIn(s);
            if (kids.isEmpty()) continue;
            indent(depth + 1).append('<').append(s).append(">\n");
            for (Element c : kids) element(c, depth + 2);
            indent(depth + 1).append("</").append(s).append(">\n");
        }
        if (!design) notes(e.tail, depth + 1);
        indent(depth).append("</").append(tag).append(">\n");
    }

    private void notes(List<String> all, int depth) {
        for (String n : all) indent(depth).append("<!--").append(n).append("-->\n");
    }

    private void attribute(Map<String, String> attrs, String k, String v) {
        if (!design) {
            attrs.put(k, v);
            return;
        }
        if (k.matches("on[A-Z].*") || k.startsWith("fx:") || v.startsWith("$")) return;
        // Schlüssel aus Sprachdateien erscheinen auf der Leinwand als ihr eigener Name.
        attrs.put(k, v.startsWith("%") ? "\\" + v : v);
    }

    private List<Raw> nested(Element e, Map<String, String> attrs) {
        List<Raw> list = new ArrayList<>();
        String v = e.get("#padding");
        if (v != null) list.add(Raw.of("padding", Map.of(), insets(v)));
        v = e.get("#cols");
        if (v != null) list.add(new Raw("columnConstraints", Map.of(), Tracks.toRaw(v, true), ""));
        v = e.get("#rows");
        if (v != null) list.add(new Raw("rowConstraints", Map.of(), Tracks.toRaw(v, false), ""));
        v = e.get("#image");
        if (v != null) list.add(Raw.of("image", Map.of(), Raw.of("Image", Map.of("url", v))));
        Raw icon = Symbols.write(e);
        if (icon != null) list.add(icon);
        if (Charts.is(e.type)) list.addAll(Charts.write(e));
        v = e.get("#items");
        if (v != null) {
            List<Raw> strings = v.lines().map(line -> Raw.of("String", Map.of("fx:value", line))).toList();
            list.add(Raw.of("items", Map.of(), new Raw("FXCollections", Map.of("fx:factory", "observableArrayList"), strings, "")));
        }
        v = e.get("#group");
        if (v != null && !design) {
            if (groups.add(v)) list.add(Raw.of("toggleGroup", Map.of(), Raw.of("ToggleGroup", Map.of("fx:id", v))));
            else attrs.put("toggleGroup", "$" + v);
        }
        for (Raw r : e.raw) {
            if (design && e == doc.root && r.name().equals("stylesheets")) {
                r = new Raw(r.name(), r.attrs(), r.children().stream().filter(c -> !doc.sheet.name.equals(Sheet.local(c.attrs().getOrDefault("value", "")))).toList(), "");
                if (r.children().isEmpty()) continue;
            }
            if (!design || showable(r)) list.add(r);
        }
        return list;
    }

    private boolean showable(Raw r) {
        return !r.name().contains(":") && r.children().stream().allMatch(this::showable)
                && r.classNames().stream().allMatch(doc::trusted)
                && r.attrs().entrySet().stream().noneMatch(a -> a.getKey().matches("on[A-Z].*") || a.getValue().startsWith("$") || a.getValue().startsWith("%"));
    }

    private static Raw insets(String four) {
        String[] p = four.trim().split("\\s+");
        Map<String, String> a = new LinkedHashMap<>();
        String[] names = {"top", "right", "bottom", "left"};
        for (int i = 0; i < 4; i++) a.put(names[i], p[p.length == 4 ? i : 0]);
        return Raw.of("Insets", a);
    }

    private void raw(Raw r, int depth) {
        r.classNames().forEach(this::need);
        indent(depth).append('<').append(r.name());
        write(r.attrs());
        if (r.children().isEmpty() && r.text().isEmpty()) {
            out.append("/>\n");
        } else if (r.children().isEmpty()) {
            out.append('>').append(escape(r.text())).append("</").append(r.name()).append(">\n");
        } else {
            out.append(">\n");
            for (Raw c : r.children()) raw(c, depth + 1);
            indent(depth).append("</").append(r.name()).append(">\n");
        }
    }

    /** Feste Reihenfolge, damit Dateien in der Versionsverwaltung nur zeigen, was sich wirklich geändert hat. */
    private void write(Map<String, String> attrs) {
        attrs.entrySet().stream()
                .sorted(java.util.Comparator.comparing((Map.Entry<String, String> a) -> !a.getKey().startsWith("fx:")).thenComparing(Map.Entry::getKey))
                .forEach(a -> out.append(' ').append(a.getKey()).append("=\"").append(escape(a.getValue())).append('"'));
    }

    private StringBuilder indent(int depth) {
        return out.append("   ".repeat(depth));
    }

    /** Eingetippter Text, der mit einem FXML-Sonderzeichen beginnt, bleibt Text. */
    public static String literal(String s) {
        return !s.isEmpty() && "@%$\\".indexOf(s.charAt(0)) >= 0 ? "\\" + s : s;
    }

    public static String plain(String s) {
        return s != null && s.length() > 1 && s.charAt(0) == '\\' && "@%$\\".indexOf(s.charAt(1)) >= 0 ? s.substring(1) : s;
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\n' -> b.append("&#10;");
                case '\t' -> b.append("&#9;");
                default -> {
                    // Steuerzeichen sind in XML nicht erlaubt und würden die Datei unlesbar machen.
                    if (c >= 0x20) b.append(c);
                }
            }
        }
        return b.toString();
    }
}
