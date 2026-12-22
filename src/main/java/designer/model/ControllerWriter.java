package designer.model;

import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Map;

/** Schreibt ein Gerüst der Controller-Klasse passend zu fx:id und Ereignissen im Entwurf. */
public final class ControllerWriter {
    private static final Set<String> GENERIC = Set.of("ComboBox", "ChoiceBox", "ListView", "TreeView", "TableView");

    private ControllerWriter() {}

    public static String write(Doc doc) {
        String full = doc.controller == null || doc.controller.isBlank() ? "Controller" : doc.controller.trim();
        int dot = full.lastIndexOf('.');
        Set<String> imports = new TreeSet<>(Set.of("javafx.fxml.FXML"));
        Map<String, String> fields = new TreeMap<>();
        // Methode und das Fenster, das sie öffnet; leer, wenn keines hinterlegt ist.
        Map<String, String> actions = new TreeMap<>();
        doc.root.walk(e -> {
            String id = e.get("fx:id"), fqcn = doc.resolve(e.type);
            if (id != null && fqcn != null) {
                imports.add(fqcn);
                fields.put(id, e.type + (GENERIC.contains(e.type) ? "<?>" : e.type.equals("TableColumn") ? "<?, ?>" : ""));
            }
            if (e.get("#group") != null) {
                imports.add("javafx.scene.control.ToggleGroup");
                fields.put(e.get("#group"), "ToggleGroup");
            }
            String a = e.get("onAction");
            if (a != null && a.startsWith("#")) {
                imports.add("javafx.event.ActionEvent");
                actions.putIfAbsent(a.substring(1), "");
                String to = e.get("userData");
                if (to != null && to.toLowerCase(java.util.Locale.ROOT).endsWith(".fxml") && !e.type.endsWith("MenuItem")) {
                    imports.addAll(Set.of("java.io.IOException", "javafx.fxml.FXMLLoader", "javafx.scene.Node"));
                    actions.put(a.substring(1), to);
                }
            }
        });
        StringBuilder b = new StringBuilder();
        if (dot > 0) b.append("package ").append(full, 0, dot).append(";\n\n");
        imports.forEach(i -> b.append("import ").append(i).append(";\n"));
        b.append("\npublic class ").append(full.substring(dot + 1)).append(" {\n");
        fields.forEach((id, type) -> b.append("\n    @FXML\n    private ").append(type).append(' ').append(id).append(";\n"));
        b.append("\n    @FXML\n    private void initialize() {\n    }\n");
        actions.forEach((a, to) -> {
            b.append("\n    @FXML\n    private void ").append(a).append("(ActionEvent event)");
            if (to.isEmpty()) b.append(" {\n    }\n");
            else b.append(" throws IOException {\n        Node source = (Node) event.getSource();\n        source.getScene().setRoot(FXMLLoader.load(getClass().getResource(\"")
                    .append(to.replace("\\", "\\\\").replace("\"", "\\\"")).append("\")));\n    }\n");
        });
        return b.append("}\n").toString();
    }
}
