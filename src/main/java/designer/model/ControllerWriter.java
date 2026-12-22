package designer.model;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Schreibt die Controller-Klasse passend zu fx:id und Ereignissen im Entwurf. */
public final class ControllerWriter {
    private static final Set<String> ONE = Set.of("ComboBox", "ChoiceBox", "ListView", "TreeView", "TableView");
    private static final Set<String> TWO = Set.of("TableColumn", "BarChart", "StackedBarChart", "LineChart", "AreaChart");

    private final Set<String> imports = new TreeSet<>(Set.of("javafx.fxml.FXML"));
    /** Name des Feldes und sein Typ. */
    private final Map<String, String> fields = new TreeMap<>();
    /** Name der Methode und ihr ganzer Text. */
    private final Map<String, String> methods = new TreeMap<>();

    /** Zeilen für initialize(), je Kreisdiagramm unter seiner fx:id. */
    private final Map<String, String> setup = new TreeMap<>();

    private ControllerWriter(Doc doc, String base) {
        doc.root.walk(e -> {
            String id = e.get("fx:id"), fqcn = doc.resolve(e.type);
            if (id != null && fqcn != null) {
                imports.add(fqcn);
                fields.put(id, e.type + (ONE.contains(e.type) ? "<?>" : TWO.contains(e.type) ? "<?, ?>" : ""));
            }
            if (id != null && Charts.needsCode(e)) {
                imports.add("javafx.collections.FXCollections");
                setup.put(id, "\n        " + id + ".setData(FXCollections.observableArrayList(" + String.join(",", Charts.slices(e).stream()
                        .map(p -> "\n                new PieChart.Data(\"" + quoted(p.name()) + "\", " + Symbols.number(p.value()) + ")").toList()) + "));");
            }
            if (e.get("#group") != null) {
                imports.add("javafx.scene.control.ToggleGroup");
                fields.put(e.get("#group"), "ToggleGroup");
            }
            e.attrs.forEach((k, v) -> {
                if (k.matches("on[A-Z]\\w*") && v.startsWith("#") && v.length() > 1) method(e, k, v.substring(1), base);
            });
        });
    }

    private void method(Element e, String event, String name, String base) {
        String to = e.get("userData");
        boolean opens = to != null && to.toLowerCase(Locale.ROOT).endsWith(".fxml") && (event.equals("onAction") || event.equals("onMouseClicked"));
        if (methods.containsKey(name) && !opens) return;
        String type = event.equals("onAction") ? "javafx.event.ActionEvent" : event.startsWith("onMouse") ? "javafx.scene.input.MouseEvent"
                : event.startsWith("onKey") ? "javafx.scene.input.KeyEvent" : event.startsWith("onDrag") ? "javafx.scene.input.DragEvent" : null;
        if (type != null) imports.add(type);
        // Ohne Parameter passt eine Methode zu jedem Ereignis.
        StringBuilder b = new StringBuilder("\n    @FXML\n    private void ").append(name).append(type == null ? "()" : "(" + type.substring(type.lastIndexOf('.') + 1) + " event)");
        if (!opens) {
            methods.put(name, b.append(" {\n    }\n").toString());
            return;
        }
        imports.addAll(Set.of("java.io.IOException", "javafx.fxml.FXMLLoader"));
        b.append(" throws IOException {\n");
        String load = "FXMLLoader.load(getClass().getResource(\"" + quoted(base + to) + "\"))";
        if (e.type.endsWith("MenuItem")) {
            imports.addAll(Set.of("javafx.scene.control.MenuItem", "javafx.stage.PopupWindow", "javafx.stage.Window"));
            b.append("        Window window = ((MenuItem) event.getSource()).getParentPopup().getOwnerWindow();\n")
                    .append("        while (window instanceof PopupWindow) window = ((PopupWindow) window).getOwnerWindow();\n")
                    .append("        window.getScene().setRoot(").append(load).append(");\n");
        } else {
            imports.add("javafx.scene.Node");
            b.append("        Node source = (Node) event.getSource();\n        source.getScene().setRoot(").append(load).append(");\n");
        }
        methods.put(name, b.append("    }\n").toString());
    }

    public static String write(Doc doc) {
        return write(doc, "");
    }

    /** {@code base} steht vor den Dateinamen anderer Fenster; leer, wenn sie neben der Klasse liegen. */
    public static String write(Doc doc, String base) {
        String full = doc.controller == null || doc.controller.isBlank() ? "Controller" : doc.controller.trim();
        int dot = full.lastIndexOf('.');
        ControllerWriter w = new ControllerWriter(doc, base);
        StringBuilder b = new StringBuilder();
        if (dot > 0) b.append("package ").append(full, 0, dot).append(";\n\n");
        w.imports.forEach(i -> b.append("import ").append(i).append(";\n"));
        b.append("\npublic class ").append(full.substring(dot + 1)).append(" {\n");
        w.fields.forEach((id, type) -> b.append(field(id, type)));
        b.append("\n    @FXML\n    private void initialize() {").append(String.join("", w.setup.values())).append("\n    }\n");
        w.methods.values().forEach(b::append);
        return b.append("}\n").toString();
    }

    /** Ergänzt in einer vorhandenen Klasse, was ihr zum Entwurf fehlt. Vorhandener Code bleibt Zeichen für Zeichen stehen. */
    public static String extend(String java, Doc doc, String base) {
        ControllerWriter w = new ControllerWriter(doc, base);
        StringBuilder more = new StringBuilder(), fill = new StringBuilder();
        String was = java;
        w.setup.forEach((id, text) -> {
            // Wer seine Werte schon selbst setzt, behält sie.
            if (!has(was, "\\b" + Pattern.quote(id) + "\\s*\\.\\s*(setData|getData)\\s*\\(")) fill.append(text);
        });
        if (!fill.isEmpty()) {
            var start = Pattern.compile("void\\s+initialize\\s*\\([^)]*\\)[^{;]*\\{").matcher(java);
            if (start.find()) java = java.substring(0, start.end()) + (java.contains("\r\n") ? fill.toString().replace("\n", "\r\n") : fill) + java.substring(start.end());
            else more.append("\n    @FXML\n    private void initialize() {").append(fill).append("\n    }\n");
        }
        String now = java;
        w.fields.forEach((id, type) -> {
            if (!has(now, "\\b" + Pattern.quote(id) + "\\s*[;=,]")) more.append(field(id, type));
        });
        w.methods.forEach((name, text) -> {
            if (!has(now, "\\b" + Pattern.quote(name) + "\\s*\\(")) more.append(text);
        });
        int end = java.lastIndexOf('}');
        if (more.isEmpty() && fill.isEmpty() || end < 0) return was;
        String nl = java.contains("\r\n") ? "\r\n" : "\n";
        String out = java.substring(0, end).stripTrailing() + nl + more.toString().replace("\n", nl) + java.substring(end);
        StringBuilder head = new StringBuilder();
        for (String i : w.imports) {
            String simple = i.substring(i.lastIndexOf('.') + 1), pkg = i.substring(0, i.lastIndexOf('.'));
            boolean used = has(more.toString() + fill, "\\b" + simple + "\\b");
            if (used && !has(java, "import\\s+" + Pattern.quote(pkg) + "\\.(\\*|" + simple + ")\\s*;")) head.append("import ").append(i).append(';').append(nl);
        }
        var last = Pattern.compile("(?m)^\\s*(import|package)\\s[^;]+;[^\\S\\n]*\\n?").matcher(java);
        int at = 0;
        while (last.find()) at = last.end();
        return head.isEmpty() ? out : out.substring(0, at) + head + (at == 0 ? nl : "") + out.substring(at);
    }

    private static boolean has(String text, String regex) {
        return Pattern.compile(regex).matcher(text).find();
    }

    private static String field(String id, String type) {
        return "\n    @FXML\n    private " + type + " " + id + ";\n";
    }

    static String quoted(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    // ---------------------------------------------------------------- Namensvorschläge

    /** „Meine Aufträge.fxml“ wird zu „MeineAuftraegeController“. */
    public static String className(Doc doc) {
        String n = words(doc.title.replaceFirst("(?i)\\.fxml$", ""));
        return (n.isEmpty() || Character.isDigit(n.charAt(0)) ? "Fenster" + n : n) + "Controller";
    }

    /** Vorschlag für die Methode eines Elements, etwa „onAnmelden“; im Fenster noch nicht vergeben. */
    public static String methodName(Doc doc, Element e) {
        String from = e.get("fx:id") != null ? e.get("fx:id") : e.get("text") != null && !e.get("text").startsWith("%") ? FxmlWriter.plain(e.get("text")) : "";
        String n = words(from), stem = "on" + (n.isEmpty() ? e.type : n);
        Set<String> taken = new TreeSet<>();
        doc.root.walk(x -> x.attrs.forEach((k, v) -> {
            if (x != e && k.matches("on[A-Z]\\w*") && v.startsWith("#")) taken.add(v.substring(1));
        }));
        String t = stem;
        for (int i = 2; taken.contains(t); i++) t = stem + i;
        return t;
    }

    static String words(String s) {
        StringBuilder b = new StringBuilder();
        // Umlaute im Klassennamen wären erlaubt, machen als Dateiname aber auf fremden Rechnern Ärger.
        String plain = s.replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("Ä", "Ae").replace("Ö", "Oe").replace("Ü", "Ue").replace("ß", "ss");
        for (String w : plain.split("[^A-Za-z0-9]+")) if (!w.isEmpty()) b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return b.toString();
    }
}
