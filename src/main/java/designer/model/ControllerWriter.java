package designer.model;

import java.util.List;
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

    /** Methoden, die mehr tun als da zu sein: Name, Aktion und woran man sie im Java-Code erkennt. */
    private final Map<String, Action> actions = new TreeMap<>();
    private final List<Element> checked;
    private final String base;

    private ControllerWriter(Doc doc, String base) {
        this.base = base;
        checked = Checks.in(doc).stream().filter(e -> e.get("fx:id") != null).toList();
        if (!checked.isEmpty()) imports.addAll(Checks.IMPORTS);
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
                if (k.matches("on[A-Z]\\w*") && v.startsWith("#") && v.length() > 1) method(e, k, v.substring(1));
            });
        });
    }

    private void method(Element e, String event, String name) {
        Action a = event.equals(Action.event(e)) ? Action.of(e) : Action.NOTHING;
        boolean check = a.check() && !checked.isEmpty(), acts = check || a.kind() != Action.Kind.NONE;
        if (methods.containsKey(name) && !acts) return;
        String type = event.equals("onAction") ? "javafx.event.ActionEvent" : event.startsWith("onMouse") ? "javafx.scene.input.MouseEvent"
                : event.startsWith("onKey") ? "javafx.scene.input.KeyEvent" : event.startsWith("onDrag") ? "javafx.scene.input.DragEvent" : null;
        if (type != null) imports.add(type);
        // Ohne Parameter passt eine Methode zu jedem Ereignis.
        StringBuilder b = new StringBuilder("\n    @FXML\n    private void ").append(name).append(type == null ? "()" : "(" + type.substring(type.lastIndexOf('.') + 1) + " event)");
        if (a.opens()) {
            imports.add("java.io.IOException");
            b.append(" throws IOException");
        }
        b.append(" {\n");
        if (acts) actions.put(name, new Action(check, a.kind(), a.text()));
        if (check) b.append(CALL);
        if (a.kind() == Action.Kind.NONE) {
            if (check) b.append("        // Ab hier stimmen alle Eingaben.\n");
        } else act(b, e, a);
        methods.put(name, b.append("    }\n").toString());
    }

    private void act(StringBuilder b, Element e, Action a) {
        boolean menu = e.type.endsWith("MenuItem");
        String load = "FXMLLoader.load(getClass().getResource(\"" + quoted(base + a.text()) + "\"))";
        if (a.opens()) imports.add("javafx.fxml.FXMLLoader");
        if (menu) {
            imports.addAll(Set.of("javafx.scene.control.MenuItem", "javafx.stage.PopupWindow", "javafx.stage.Window"));
            b.append("        Window window = ((MenuItem) event.getSource()).getParentPopup().getOwnerWindow();\n")
                    .append("        while (window instanceof PopupWindow) window = ((PopupWindow) window).getOwnerWindow();\n");
        } else imports.add("javafx.scene.Node");
        if (a.kind() == Action.Kind.WINDOW) {
            if (menu) b.append("        window.getScene().setRoot(").append(load).append(");\n");
            else b.append("        Node source = (Node) event.getSource();\n        source.getScene().setRoot(").append(load).append(");\n");
            return;
        }
        if (!menu) {
            imports.add("javafx.stage.Window");
            b.append("        Window window = ((Node) event.getSource()).getScene().getWindow();\n");
        }
        if (a.kind() == Action.Kind.CLOSE) {
            b.append("        window.hide();\n");
        } else if (a.kind() == Action.Kind.DIALOG) {
            imports.addAll(Set.of("javafx.scene.Scene", "javafx.stage.Modality", "javafx.stage.Stage"));
            b.append("        Stage dialog = new Stage();\n        dialog.initOwner(window);\n        dialog.initModality(Modality.WINDOW_MODAL);\n")
                    .append("        dialog.setTitle(\"").append(quoted(a.text().replaceFirst("(?i)\\.fxml$", ""))).append("\");\n")
                    .append("        dialog.setScene(new Scene(").append(load).append("));\n        dialog.showAndWait();\n");
        } else {
            boolean asks = a.kind() == Action.Kind.QUESTION;
            imports.add("javafx.scene.control.Alert");
            if (asks) imports.add("javafx.scene.control.ButtonType");
            String type = asks ? "CONFIRMATION" : a.kind() == Action.Kind.INFO ? "INFORMATION" : a.kind().name();
            b.append("        Alert alert = new Alert(Alert.AlertType.").append(type).append(", \"").append(quoted(a.text())).append(asks ? "\", ButtonType.YES, ButtonType.NO);\n" : "\");\n")
                    .append("        alert.initOwner(window);\n        alert.setHeaderText(null);\n")
                    .append("        alert.getDialogPane().getStylesheets().addAll(window.getScene().getRoot().getStylesheets());\n");
            if (asks) b.append("        if (alert.showAndWait().filter(ButtonType.YES::equals).isPresent()) {\n            // Hier steht, was nach „Ja“ geschieht.\n        }\n");
            else b.append("        alert.showAndWait();\n");
        }
    }

    private static final String CALL = "        if (!eingabenPruefen()) return;\n";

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
        if (!w.checked.isEmpty()) b.append(Checks.java(w.checked));
        return b.append("}\n").toString();
    }

    /** Ergänzt in einer vorhandenen Klasse, was ihr zum Entwurf fehlt. Vorhandener Code bleibt Zeichen für Zeichen stehen. */
    public static String extend(String original, Doc doc, String base, List<String> open) {
        ControllerWriter w = new ControllerWriter(doc, base);
        String nl = original.contains("\r\n") ? "\r\n" : "\n";
        StringBuilder changed = new StringBuilder();
        String java = w.act(original, nl, changed, open);
        StringBuilder more = new StringBuilder(), fill = new StringBuilder();
        String was = original;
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
        if (!w.checked.isEmpty() && !has(now, "\\beingabenPruefen\\s*\\([^)]*\\)\\s*\\{")) more.append(Checks.java(w.checked));
        w.methods.forEach((name, text) -> {
            if (!has(now, "\\b" + Pattern.quote(name) + "\\s*\\(")) more.append(text);
        });
        int end = java.lastIndexOf('}');
        if (more.isEmpty() && fill.isEmpty() && changed.isEmpty() || end < 0) return was;
        String out = more.isEmpty() ? java : java.substring(0, end).stripTrailing() + nl + more.toString().replace("\n", nl) + java.substring(end);
        StringBuilder head = new StringBuilder();
        for (String i : w.imports) {
            String simple = i.substring(i.lastIndexOf('.') + 1), pkg = i.substring(0, i.lastIndexOf('.'));
            boolean used = has(more.toString() + fill + changed, "\\b" + simple + "\\b");
            if (used && !has(java, "import\\s+" + Pattern.quote(pkg) + "\\.(\\*|" + simple + ")\\s*;")) head.append("import ").append(i).append(';').append(nl);
        }
        var last = Pattern.compile("(?m)^\\s*(import|package)\\s[^;]+;[^\\S\\n]*\\n?").matcher(java);
        int at = 0;
        while (last.find()) at = last.end();
        return head.isEmpty() ? out : out.substring(0, at) + head + (at == 0 ? nl : "") + out.substring(at);
    }

    /** Bringt vorhandene Methoden auf den Stand des Entwurfs, soweit das ohne Eingriff in eigenen Code geht. Der Rest landet in {@code open}. */
    private String act(String java, String nl, StringBuilder changed, List<String> open) {
        int from = java.indexOf(Checks.BEGIN.strip()), to = java.indexOf(Checks.END.strip());
        if (from >= 0 && to > from) {
            String text = Checks.java(checked).strip().replace("\n", nl);
            changed.append(text);
            java = java.substring(0, from) + text + java.substring(to + Checks.END.strip().length());
        }
        for (var e : actions.entrySet()) {
            String name = e.getKey();
            Action a = e.getValue();
            var head = Pattern.compile("(@FXML\\s+)?((public|protected|private)\\s+)?void\\s+" + Pattern.quote(name) + "\\s*\\([^)]*\\)[^{;]*\\{").matcher(java);
            if (!head.find()) continue;
            int end = close(java, head.end());
            if (end < 0) continue;
            String body = java.substring(head.end(), end);
            if (body.isBlank()) {
                String text = methods.get(name).strip().replace("\n", nl);
                changed.append(text);
                java = java.substring(0, head.start()) + text + java.substring(end + 1);
                continue;
            }
            if (a.kind() != Action.Kind.NONE && !body.contains(a.kind() == Action.Kind.CLOSE ? "hide()" : quoted(a.text()))) open.add(name);
            if (a.check() && !body.contains("eingabenPruefen(")) {
                changed.append(CALL);
                java = java.substring(0, head.end()) + nl + CALL.stripTrailing() + java.substring(head.end());
            }
        }
        return java;
    }

    /** Die schließende Klammer zu einem Block, der vor {@code at} beginnt. Klammern in Texten und Kommentaren zählen nicht. */
    private static int close(String java, int at) {
        var m = Pattern.compile("\"\"\"[\\s\\S]*?\"\"\"|\"(\\\\.|[^\"\\\\])*\"|'(\\\\.|[^'\\\\])+'|//[^\\n]*|/\\*[\\s\\S]*?\\*/|[{}]").matcher(java);
        int depth = 1;
        for (int i = at; m.find(i); i = m.end()) {
            if (m.group().equals("{")) depth++;
            if (m.group().equals("}") && --depth == 0) return m.start();
        }
        return -1;
    }

    private static boolean has(String text, String regex) {
        return Pattern.compile(regex).matcher(text).find();
    }

    private static String field(String id, String type) {
        return "\n    @FXML\n    private " + type + " " + id + ";\n";
    }

    static String quoted(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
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

    /** Vorschlag für die fx:id eines Feldes, nach seinem Hinweistext oder der Beschriftung davor. */
    public static String fieldName(Doc doc, Element e) {
        String from = e.get("promptText") != null ? e.get("promptText") : e.type.equals("CheckBox") ? e.get("text") : null;
        if ((from == null || from.equals("Eingabe") || from.equals("Wählen")) && e.parent != null) {
            int at = e.parent.children.indexOf(e);
            Element before = at > 0 ? e.parent.children.get(at - 1) : null;
            if (before != null && before.type.equals("Label")) from = before.get("text");
        }
        String n = from == null ? "" : words(from);
        if (n.isEmpty() || n.length() > 24 || Character.isDigit(n.charAt(0))) n = e.type;
        n = Character.toLowerCase(n.charAt(0)) + n.substring(1);
        if (javax.lang.model.SourceVersion.isKeyword(n)) n += "Feld";
        Set<String> taken = new TreeSet<>();
        doc.root.walk(x -> {
            for (String k : List.of("fx:id", "#group")) if (x != e && x.get(k) != null) taken.add(x.get(k));
        });
        String t = n;
        for (int i = 2; taken.contains(t); i++) t = n + i;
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
