package designer.ui;

import designer.Blocks;
import designer.Exporter;
import designer.Studio;
import designer.model.Doc;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Fragt, was exportiert werden soll, und zeigt laufend, welche Dateien dabei entstehen. */
final class ExportPanel extends StackPane {
    private static final javafx.css.PseudoClass CHOSEN = javafx.css.PseudoClass.getPseudoClass("chosen");

    private final Studio studio;
    private final Consumer<ExportPanel> choose;
    private final Button single = Inspector.button("Einzelne Dateien", () -> mode(false)), whole = Inspector.button("Ganzes Projekt", () -> mode(true));
    private final CheckBox fxml = check("FXML", true), css = check("CSS", true), controllers = check("Controller-Klassen", true);
    private final TextField name = text("Name des Projekts", "MeineApp"), pkg = text("Paket", "app");
    private final VBox parts = new VBox(8), project = new VBox(10), windows = new VBox(6), body = new VBox(16);
    private final VBox card = new VBox(16);
    private final ScrollPane scroll = new ScrollPane(body);
    private final FlowPane starts = new FlowPane(4, 4);
    private final Label hint = note(), files = new Label();
    private final Button go;
    private final Map<Doc, CheckBox> picked = new LinkedHashMap<>();
    private Doc first;
    private boolean asProject;

    ExportPanel(Studio studio, Consumer<ExportPanel> choose) {
        this.studio = studio;
        this.choose = choose;
        getStyleClass().add("scrim");
        Label head = new Label("Exportieren");
        head.getStyleClass().add("big");
        HBox tabs = new HBox(single, whole);
        tabs.getStyleClass().add("segments");
        for (Button b : List.of(single, whole)) {
            b.getStyleClass().add("seg");
            b.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(b, Priority.ALWAYS);
        }
        parts.getChildren().addAll(head("Was soll mit?"), fxml, css, controllers);
        HBox fields = new HBox(8, field("Name", name), field("Paket", pkg));
        fields.getChildren().forEach(n -> HBox.setHgrow(n, Priority.ALWAYS));
        Label about = note();
        about.setText("Ein Maven-Projekt mit Startklasse, Controllern, FXML und CSS. Öffne den Ordner in IntelliJ und starte die Klasse Main.");
        project.getChildren().addAll(fields, about);
        files.getStyleClass().add("export-files");
        files.setMinHeight(Region.USE_PREF_SIZE);
        body.getChildren().addAll(tabs, parts, project, windows, hint, new VBox(6, head("Das entsteht"), files));
        scroll.getStyleClass().add("s-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        Button cancel = Inspector.button("Abbrechen", this::close);
        go = Inspector.button("Ordner wählen", () -> this.choose.accept(this));
        go.getStyleClass().add("primary");
        HBox bottom = new HBox(8, cancel, go);
        bottom.setAlignment(Pos.CENTER_RIGHT);
        card.getChildren().addAll(head, scroll, bottom);
        card.getStyleClass().add("export-card");
        card.setMaxSize(460, Region.USE_PREF_SIZE);
        getChildren().add(card);
        for (CheckBox c : List.of(fxml, css, controllers)) c.setOnAction(e -> update());
        for (TextField f : List.of(name, pkg)) f.textProperty().addListener(x -> update());
        setOnMousePressed(e -> {
            if (e.getTarget() == this) close();
        });
        setVisible(false);
    }

    /** So hoch wie der Inhalt, aber nie höher als das Fenster; dann rollt er. */
    @Override
    protected void layoutChildren() {
        scroll.setPrefHeight(Math.ceil(body.prefHeight(Math.min(460, getWidth() - 32) - 40)) + 4);
        card.setMaxHeight(Math.min(Math.ceil(card.prefHeight(460)), getHeight() - 32));
        super.layoutChildren();
    }

    void open() {
        picked.keySet().removeIf(d -> !studio.windows().contains(d));
        for (Doc d : studio.windows()) picked.computeIfAbsent(d, x -> {
            CheckBox c = check("", true);
            c.setOnAction(e -> update());
            return c;
        });
        windows.getChildren().setAll(head("Welche Fenster?"));
        for (Doc d : studio.windows()) {
            picked.get(d).setText(plain(d));
            windows.getChildren().add(picked.get(d));
        }
        if (studio.folder() != null && name.getText().equals("MeineApp")) name.setText(studio.folder().getFileName().toString());
        setVisible(true);
        mode(asProject);
        (asProject ? whole : single).requestFocus();
    }

    void close() {
        setVisible(false);
    }

    private void mode(boolean whole) {
        asProject = whole;
        single.pseudoClassStateChanged(CHOSEN, !whole);
        this.whole.pseudoClassStateChanged(CHOSEN, whole);
        show(parts, !whole);
        show(project, whole);
        update();
    }

    Exporter.Options options() {
        List<Doc> chosen = studio.windows().stream().filter(d -> picked.get(d).isSelected()).toList();
        List<Doc> able = chosen.stream().filter(d -> !d.fxRoot).toList();
        if (!able.contains(first)) first = able.isEmpty() ? null : able.get(0);
        return new Exporter.Options(asProject, fxml.isSelected(), css.isSelected(), controllers.isSelected(), chosen, first, name.getText().trim(), pkg.getText().trim());
    }

    /** Wohin geschrieben wird, wenn der Nutzer diesen Ordner wählt: Ein Projekt bekommt darin seinen eigenen. */
    Path target(Path chosen) {
        return asProject ? chosen.resolve(options().name()) : chosen;
    }

    private void update() {
        Exporter.Options o = options();
        show(windows, studio.windows().size() > 1);
        List<Doc> able = o.windows().stream().filter(d -> !d.fxRoot).toList();
        project.getChildren().removeIf(n -> n.getUserData() != null);
        if (asProject && able.size() > 1) {
            starts.getChildren().clear();
            starts.getStyleClass().setAll("starts");
            for (Doc d : able) {
                Button b = Inspector.button(plain(d), () -> {
                    first = d;
                    update();
                });
                b.getStyleClass().add("seg");
                b.pseudoClassStateChanged(CHOSEN, d == o.first());
                starts.getChildren().add(b);
            }
            Node f = field("Beginnt mit", starts);
            f.setUserData("start");
            project.getChildren().add(1, f);
        }
        String wrong = problem(o);
        List<String> list = wrong == null ? Exporter.files(o) : List.of();
        if (wrong == null && list.isEmpty()) wrong = o.controllers() && !o.fxml() && !o.css() ? "Noch kein Fenster hat einen Controller. Kreuze ihn rechts bei den Eigenschaften des Fensters an." : "Wähle mindestens eine Art von Datei.";
        String note = wrong;
        if (note == null && !asProject) {
            List<Doc> open = Exporter.withoutController(o.windows());
            if (o.fxml() && !open.isEmpty()) note = String.join(", ", open.stream().map(ExportPanel::plain).toList()) + " braucht für Methoden oder Kreisdiagramme einen Controller. Kreuze ihn rechts beim Fenster an.";
            else if (o.controllers() && o.windows().stream().allMatch(d -> d.controller == null)) note = "Controller entstehen für Fenster, bei denen rechts „Controller“ angekreuzt ist. Bisher ist das keines.";
        }
        hint.setText(note);
        show(hint, note != null);
        files.setText(String.join("\n", list));
        show((Region) files.getParent(), !list.isEmpty());
        go.setDisable(wrong != null);
    }

    private String problem(Exporter.Options o) {
        if (o.windows().isEmpty()) return "Wähle mindestens ein Fenster.";
        if (!asProject) return null;
        if (o.name().isBlank()) return "Das Projekt braucht einen Namen.";
        if (Blocks.problem(o.name()) != null) return "„" + o.name() + "“ geht nicht als Name. Verwende Buchstaben, Ziffern und Leerzeichen.";
        if (!javax.lang.model.SourceVersion.isName(o.pkg())) return "„" + o.pkg() + "“ geht nicht als Paket. Üblich ist etwas wie app oder de.meinname.app.";
        if (o.first() == null) return "Keines der Fenster kann das Programm beginnen, weil sie nur als Teil anderer Fenster gedacht sind.";
        return null;
    }

    private static String plain(Doc d) {
        return d.title.replaceFirst("(?i)\\.fxml$", "");
    }

    private static void show(Region n, boolean on) {
        n.setVisible(on);
        n.setManaged(on);
    }

    private static CheckBox check(String text, boolean on) {
        CheckBox c = new CheckBox(text);
        c.getStyleClass().add("s-check");
        c.setSelected(on);
        return c;
    }

    private static TextField text(String what, String start) {
        TextField f = new TextField(start);
        f.getStyleClass().add("s-field");
        f.setAccessibleText(what);
        return f;
    }

    private static VBox field(String label, Node n) {
        Label l = new Label(label);
        l.getStyleClass().add("field-label");
        VBox v = new VBox(l, n);
        v.getStyleClass().add("field");
        return v;
    }

    private static Label head(String t) {
        Label l = new Label(t);
        l.getStyleClass().add("section-head");
        return l;
    }

    private static Label note() {
        Label l = new Label();
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        l.getStyleClass().add("note");
        return l;
    }
}
