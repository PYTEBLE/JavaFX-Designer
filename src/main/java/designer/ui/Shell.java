package designer.ui;

import designer.Studio;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.Rendered;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.prefs.Preferences;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.transform.Scale;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

/** Das Fenster: eine durchgehende Arbeitsfläche, vor der Gliederung, Bausteine und Eigenschaften stehen. */
public final class Shell extends Pane {
    private record Template(String file, String name, String note) {}

    private static final List<Template> TEMPLATES = List.of(
            new Template("leer", "Leeres Fenster", "Frei mit Ankern, 960 × 640"),
            new Template("anmeldung", "Anmeldung", "Zwei Hälften, Formular rechts"),
            new Template("verwaltung", "Liste und Details", "Tabelle, Formular, Statuszeile"),
            new Template("einstellungen", "Einstellungen", "Bereiche links, Optionen rechts"));

    private final Stage stage;
    private final Studio studio;
    private final Canvas canvas;
    private final Structure structure;
    private final Inspector inspector;
    private final Tray tray;
    private final BorderlessSheet sheet;
    private final HBox hud = new HBox();
    private final FlowPane sizes = new FlowPane(4, 4);
    private final Button openSheet, openInspector;
    private final VBox start = new VBox();
    private final Label toast = new Label();
    private final PauseTransition toastTimer = new PauseTransition(Duration.seconds(5));
    private final Pane ghosts = new Pane();
    private final Preferences prefs = Preferences.userNodeForPackage(Shell.class);
    private Stage preview;
    private boolean sheetOpen, inspectorOpen;
    private Button undo, redo, zoomFit, adopt;

    public Shell(Stage stage, Studio studio) {
        this.stage = stage;
        this.studio = studio;
        String css = Shell.class.getResource("/designer/studio.css").toExternalForm();
        canvas = new Canvas(studio, css);
        structure = new Structure(studio);
        ghosts.setMouseTransparent(true);
        tray = new Tray(studio, canvas, ghosts);
        inspector = new Inspector(studio, canvas, this::ground);
        sheet = new BorderlessSheet();
        openSheet = Inspector.button("FXML zeigen", () -> flip(true));
        openInspector = Inspector.button("Eigenschaften", () -> flip(false));
        for (Button b : List.of(openSheet, openInspector)) b.getStyleClass().add("hud-btn");
        buildHud();
        toast.getStyleClass().add("toast");
        toast.setWrapText(true);
        toast.setVisible(false);
        toast.setMouseTransparent(true);
        toast.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        toastTimer.setOnFinished(e -> toast.setVisible(false));
        start.setVisible(false);
        for (Region r : List.of(hud, tray, inspector, sheet, toast, start, ghosts)) {
            r.getStylesheets().add(css);
            r.getStyleClass().add("studio");
        }
        getChildren().addAll(canvas, hud, tray, sheet, inspector, toast, start, ghosts);
        ground(prefs.get("ground", "Ziegel"));

        studio.setNotifier(this::say);
        studio.onDocument(this::status);
        // In schmalen Fenstern kommen die Eigenschaften mit der Auswahl nach vorn.
        studio.onSelection(() -> {
            if (narrow()) inspectorOpen = studio.selected() != null && studio.selected() != studio.doc().root;
            requestLayout();
        });
        widthProperty().addListener(o -> {
            if (start.isVisible()) javafx.application.Platform.runLater(() -> showStart(start.isVisible()));
        });
        canvas.testWidthProperty().addListener(o -> status());
        canvas.testHeightProperty().addListener(o -> status());
        canvas.zoomProperty().addListener(o -> status());
        addEventFilter(KeyEvent.KEY_PRESSED, this::keys);
        setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) e.acceptTransferModes(TransferMode.COPY);
            e.consume();
        });
        setOnDragDropped(e -> {
            if (e.getDragboard().hasFiles() && saveFirst()) open(e.getDragboard().getFiles().get(0));
            e.setDropCompleted(true);
            e.consume();
        });
        status();
    }

    private final class BorderlessSheet extends VBox {
        BorderlessSheet() {
            getStyleClass().add("sheet");
            HBox file = new HBox(plain("Neu", () -> showStart(true)), plain("Öffnen", () -> chooseOpen()), plain("Speichern", () -> save(false)));
            file.getStyleClass().add("sheet-file");
            Label head = new Label("FXML");
            head.getStyleClass().add("sheet-title");
            Button tree = plain("Gliederung", null), source = plain("Quelltext", null);
            for (Button b : List.of(tree, source)) b.getStyleClass().add("tab");
            Runnable[] pick = {() -> view(tree, source, false), () -> view(source, tree, true)};
            tree.setOnAction(e -> pick[0].run());
            source.setOnAction(e -> pick[1].run());
            HBox tabs = new HBox(tree, source);
            tabs.getStyleClass().add("sheet-tabs");
            pick[0].run();
            VBox.setVgrow(structure, Priority.ALWAYS);
            Button export = new Button("FXML exportieren");
            export.getStyleClass().add("export");
            export.setMaxWidth(Double.MAX_VALUE);
            export.setOnAction(e -> save(true));
            getChildren().addAll(file, head, tabs, structure, export);
        }

        private void view(Button on, Button off, boolean src) {
            var chosen = javafx.css.PseudoClass.getPseudoClass("chosen");
            on.pseudoClassStateChanged(chosen, true);
            off.pseudoClassStateChanged(chosen, false);
            structure.showSource(src);
        }

        private Button plain(String text, Runnable r) {
            Button b = new Button(text);
            b.getStyleClass().add("plain");
            b.setMinWidth(USE_PREF_SIZE);
            if (r != null) b.setOnAction(e -> r.run());
            return b;
        }
    }

    private void buildHud() {
        hud.getStyleClass().add("hud");
        sizes.getStyleClass().add("hud-group");
        sizes.setMinWidth(0);
        Object[][] presets = {{"Start", 0, 0}, {"480", 480, 720}, {"768", 768, 900}, {"1280", 1280, 800}, {"1920", 1920, 1080}};
        for (Object[] p : presets) {
            int w = (int) p[1], h = (int) p[2];
            Button b = hudButton((String) p[0], w == 0 ? "Startgröße des Fensters" : "Mit " + w + " mal " + h + " testen", () -> {
                canvas.testWidthProperty().set(w == 0 ? studio.doc().width() : w);
                canvas.testHeightProperty().set(w == 0 ? studio.doc().height() : h);
                canvas.fit();
            });
            sizes.getChildren().add(b);
        }
        adopt = hudButton("Als Startgröße", "Diese Größe als Startgröße des Fensters übernehmen", () -> studio.edit(null, () -> {
            studio.doc().root.set("prefWidth", Studio.fmt(canvas.testWidthProperty().get()));
            studio.doc().root.set("prefHeight", Studio.fmt(canvas.testHeightProperty().get()));
        }));
        sizes.getChildren().add(adopt);
        undo = hudButton("Zurück", "Letzten Schritt zurücknehmen, Strg Z", studio::undo);
        redo = hudButton("Vor", "Schritt wiederholen, Strg Y", studio::redo);
        zoomFit = hudButton("100 %", "Ganzes Fenster einpassen", canvas::fit);
        Button play = hudButton("Vorschau", "Fenster zum Ausprobieren öffnen, F5", this::preview);
        play.getStyleClass().add("hud-play");
        HBox right = new HBox(4, undo, redo, hudButton("−", "Verkleinern", () -> canvas.zoomBy(0.8)), zoomFit, hudButton("+", "Vergrößern", () -> canvas.zoomBy(1.25)), play);
        right.getStyleClass().add("hud-group");
        right.setMinWidth(USE_PREF_SIZE);
        HBox.setHgrow(sizes, Priority.ALWAYS);
        hud.getChildren().addAll(sizes, right);
        hud.setAlignment(Pos.TOP_LEFT);
        hud.setPickOnBounds(false);
    }

    private Button hudButton(String text, String help, Runnable r) {
        Button b = Inspector.button(text, r);
        b.getStyleClass().add("hud-btn");
        b.setMinWidth(USE_PREF_SIZE);
        b.setAccessibleText(help);
        return b;
    }

    private void status() {
        undo.setDisable(!studio.canUndo());
        redo.setDisable(!studio.canRedo());
        zoomFit.setText(Math.round(canvas.zoomProperty().get() * 100) + " %");
        Doc d = studio.doc();
        boolean differs = Math.round(canvas.testWidthProperty().get()) != Math.round(d.width()) || Math.round(canvas.testHeightProperty().get()) != Math.round(d.height());
        adopt.setVisible(differs);
        adopt.setManaged(differs);
        stage.setTitle((studio.dirty() ? "• " : "") + d.name() + " – JavaFX Designer");
    }

    // ---------------------------------------------------------------- Anordnung

    private boolean narrow() {
        return getWidth() < 1080;
    }

    private void flip(boolean left) {
        if (left) {
            sheetOpen = !sheetOpen;
            if (sheetOpen) inspectorOpen = false;
        } else {
            inspectorOpen = !inspectorOpen;
            if (inspectorOpen) sheetOpen = false;
        }
        requestLayout();
    }

    @Override
    protected void layoutChildren() {
        double w = getWidth(), h = getHeight();
        boolean narrow = narrow(), low = h < 660;
        double sheetW = Math.max(276, Math.min(380, w * 0.23)), inspectorW = Math.max(276, Math.min(330, w * 0.21));
        tray.setCompact(low);
        boolean showSheet = !narrow || sheetOpen, showInspector = !narrow || inspectorOpen;
        double left = narrow ? 0 : sheetW, right = narrow ? 0 : inspectorW;
        double trayH = Math.ceil(tray.prefHeight(w - left - right));
        tray.resizeRelocate(left, h - trayH, w - left - right, trayH);
        sheet.setVisible(showSheet);
        sheet.resizeRelocate(0, 0, sheetW, narrow ? h - trayH : h);
        inspector.setVisible(showInspector);
        inspector.resizeRelocate(w - inspectorW, narrow ? 44 : 0, inspectorW, narrow ? h - trayH - 44 : h);

        if (narrow != hud.getChildren().contains(openSheet)) {
            if (narrow) {
                hud.getChildren().add(0, openSheet);
                hud.getChildren().add(openInspector);
            } else hud.getChildren().removeAll(openSheet, openInspector);
        }
        openSheet.setMinWidth(USE_PREF_SIZE);
        openInspector.setMinWidth(USE_PREF_SIZE);
        boolean tight = narrow && sheetOpen;
        sizes.setVisible(!tight);
        sizes.setManaged(!tight);
        openInspector.setVisible(!tight);
        openInspector.setManaged(!tight);
        double hudX = narrow && sheetOpen ? sheetW : left;
        openSheet.setText(sheetOpen ? "FXML schließen" : "FXML zeigen");
        double hudW = Math.max(200, w - hudX - right);
        double hudH = hud.prefHeight(hudW);
        hud.resizeRelocate(hudX, 0, hudW, hudH);
        canvas.resizeRelocate(0, 0, w, h);
        double band = h > 860 && w > 1200 ? 104 : h > 600 ? 54 : 0;
        canvas.setDigits(hudH - band * 0.16, Math.max(1, band * 0.98));
        canvas.setFree(new Insets(hudH + band * 0.82, right, trayH, left));
        start.resizeRelocate(0, 0, w, h);
        ghosts.resizeRelocate(0, 0, w, h);
        double tw = Math.min(520, w - left - right - 32);
        toast.setMaxWidth(tw);
        double pw = Math.min(tw, toast.prefWidth(-1)), ph = toast.prefHeight(pw);
        toast.resizeRelocate(left + (w - left - right - pw) / 2, h - trayH - ph - 16, pw, ph);
    }

    private void ground(String name) {
        for (Node n : getChildren()) n.getStyleClass().removeAll("g-ziegel", "g-moos", "g-umbra");
        String c = "g-" + name.toLowerCase(java.util.Locale.ROOT);
        canvas.getStyleClass().removeAll("g-ziegel", "g-moos", "g-umbra");
        ((Node) canvas.getChildren().get(0)).getStyleClass().removeAll("g-ziegel", "g-moos", "g-umbra");
        canvas.getChildren().get(0).getStyleClass().add(c);
        hud.getStyleClass().add(c);
        start.getStyleClass().add(c);
        prefs.put("ground", name);
    }

    public void say(String message) {
        toast.setText(message);
        toast.setVisible(true);
        toastTimer.playFromStart();
        requestLayout();
    }

    // ---------------------------------------------------------------- Tasten

    private void keys(KeyEvent e) {
        KeyCode c = e.getCode();
        if (start.isVisible()) {
            if (c == KeyCode.ESCAPE) showStart(false);
            return;
        }
        boolean typing = getScene().getFocusOwner() instanceof TextInputControl t && t.isEditable();
        boolean mod = e.isShortcutDown();
        boolean used = true;
        if (mod && c == KeyCode.S) save(e.isShiftDown());
        else if (mod && c == KeyCode.O) chooseOpen();
        else if (mod && c == KeyCode.N) showStart(true);
        else if (mod && c == KeyCode.K) tray.focusSearch();
        else if (c == KeyCode.F5) preview();
        else if (mod && c == KeyCode.DIGIT0) canvas.fit();
        else if (typing) used = false;
        else if (mod && (c == KeyCode.Y || c == KeyCode.Z && e.isShiftDown())) studio.redo();
        else if (mod && c == KeyCode.Z) studio.undo();
        else if (mod && c == KeyCode.C && !(getScene().getFocusOwner() instanceof TextInputControl)) studio.copy();
        else if (mod && c == KeyCode.X) {
            studio.copy();
            studio.delete();
        } else if (mod && c == KeyCode.V) studio.paste();
        else if (mod && c == KeyCode.D) studio.duplicate();
        else if (c == KeyCode.DELETE || c == KeyCode.BACK_SPACE) studio.delete();
        else if (c == KeyCode.ESCAPE && studio.selected() != null) studio.select(studio.selected().parent);
        else if (c.isArrowKey() && studio.selected() != null && studio.selected().parent != null) arrow(c, e.isShiftDown());
        else used = false;
        if (used) e.consume();
    }

    private void arrow(KeyCode c, boolean far) {
        Element e = studio.selected();
        int step = far ? 10 : 1;
        int dx = c == KeyCode.LEFT ? -1 : c == KeyCode.RIGHT ? 1 : 0, dy = c == KeyCode.UP ? -1 : c == KeyCode.DOWN ? 1 : 0;
        if (!Studio.isFree(e.parent)) {
            studio.reorder(dx + dy);
            return;
        }
        studio.edit(e.uid + "nudge", () -> {
            nudge(e, dx * step, "AnchorPane.leftAnchor", "AnchorPane.rightAnchor", "layoutX");
            nudge(e, dy * step, "AnchorPane.topAnchor", "AnchorPane.bottomAnchor", "layoutY");
        });
    }

    private static void nudge(Element e, double d, String near, String far, String free) {
        if (d == 0) return;
        if (e.get(near) == null && e.get(far) == null) {
            e.set(free, Studio.fmt(e.num(free, 0) + d));
            return;
        }
        if (e.get(near) != null) e.set(near, Studio.fmt(e.num(near, 0) + d));
        if (e.get(far) != null) e.set(far, Studio.fmt(e.num(far, 0) - d));
    }

    // ---------------------------------------------------------------- Dateien

    /** Fragt bei ungesicherten Änderungen nach. False heißt: Vorgang abbrechen. */
    public boolean saveFirst() {
        if (!studio.dirty()) return true;
        ButtonType yes = new ButtonType("Speichern", ButtonBar.ButtonData.YES), no = new ButtonType("Verwerfen", ButtonBar.ButtonData.NO),
                stop = new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, "„" + studio.doc().name() + "“ hat Änderungen, die noch nicht gespeichert sind.", yes, no, stop);
        a.initOwner(stage);
        a.setTitle("JavaFX Designer");
        a.setHeaderText(null);
        a.setGraphic(null);
        Optional<ButtonType> r = a.showAndWait();
        if (r.isEmpty() || r.get() == stop) return false;
        return r.get() == no || save(false);
    }

    private boolean save(boolean choose) {
        // Eine Eingabe, die gerade im Feld steht, gehört mit in die Datei.
        canvas.requestFocus();
        Path file = studio.doc().file;
        if (choose || file == null) {
            FileChooser c = chooser();
            c.setTitle("FXML exportieren");
            c.setInitialFileName(studio.doc().name());
            File f = c.showSaveDialog(stage);
            if (f == null) return false;
            file = f.toPath();
            if (!file.getFileName().toString().contains(".")) file = file.resolveSibling(file.getFileName() + ".fxml");
        }
        try {
            studio.save(file);
            prefs.put("folder", file.toAbsolutePath().getParent().toString());
            say(needsController() ? "Gespeichert. Damit die Methoden laufen, fehlt im FXML noch die Controller-Klasse." : "Gespeichert: " + file.toAbsolutePath());
            return true;
        } catch (IOException e) {
            say("Speichern ging nicht: " + e.getMessage());
            return false;
        }
    }

    private boolean needsController() {
        if (studio.doc().fxRoot || studio.doc().controller != null) return false;
        boolean[] any = {false};
        studio.doc().root.walk(e -> any[0] |= e.attrs.entrySet().stream().anyMatch(a -> a.getKey().startsWith("on") && a.getValue().startsWith("#")));
        return any[0];
    }

    private FileChooser chooser() {
        FileChooser c = new FileChooser();
        c.getExtensionFilters().add(new FileChooser.ExtensionFilter("JavaFX-Oberfläche (FXML)", "*.fxml"));
        Path file = studio.doc().file;
        File dir = file != null ? file.getParent().toFile() : new File(prefs.get("folder", System.getProperty("user.home")));
        if (dir.isDirectory()) c.setInitialDirectory(dir);
        return c;
    }

    private void chooseOpen() {
        if (!saveFirst()) return;
        File f = chooser().showOpenDialog(stage);
        if (f != null) open(f);
    }

    public void open(File f) {
        try {
            studio.open(FxmlReader.read(f.toPath().toAbsolutePath()));
            prefs.put("folder", f.getAbsoluteFile().getParent());
            start.setVisible(false);
            int[] foreign = {0};
            studio.doc().root.walk(e -> foreign[0] += studio.doc().renderable(e) ? 0 : 1);
            if (foreign[0] > 0) say("Eigene Klassen erscheinen als Platzhalter und bleiben in der Datei erhalten.");
        } catch (IOException e) {
            say("„" + f.getName() + "“ lässt sich nicht öffnen. " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- Vorschau

    private void preview() {
        try {
            Rendered r = Rendered.of(studio.doc());
            if (preview == null) {
                preview = new Stage();
                preview.initOwner(stage);
            }
            preview.setScene(new Scene(r.root, canvas.testWidthProperty().get(), canvas.testHeightProperty().get()));
            preview.setTitle("Vorschau: " + studio.doc().name());
            preview.sizeToScene();
            preview.show();
            preview.toFront();
        } catch (IOException e) {
            say("Vorschau ging nicht: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- Start

    public static Doc template(String name) throws IOException {
        try (InputStream in = Shell.class.getResourceAsStream("/designer/vorlagen/" + name + ".fxml")) {
            return FxmlReader.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    public static List<String> templateNames() {
        return TEMPLATES.stream().map(Template::file).toList();
    }

    public void showStart(boolean on) {
        start.setVisible(on);
        if (!on) return;
        start.getStyleClass().add("start");
        Label head = new Label("Womit fängst du an?");
        head.getStyleClass().add("start-head");
        double room = Math.max(620, (getWidth() > 0 ? getWidth() : stage.getScene().getWidth()) - 112);
        head.setStyle("-fx-font-size: " + Math.round(Math.min(170, room * 0.1)) + "px;");
        int perRow = room > 1100 ? 4 : 2;
        double cardWidth = Math.floor((room - 20 * (perRow - 1) - 12) / perRow);
        FlowPane cards = new FlowPane();
        cards.getStyleClass().add("start-cards");
        List<Button> all = new ArrayList<>();
        for (Template t : TEMPLATES) {
            Button b = new Button();
            b.getStyleClass().add("start-card");
            Label n = new Label(t.name), d = new Label(t.note);
            n.getStyleClass().add("start-name");
            d.getStyleClass().add("start-note");
            b.setGraphic(new VBox(thumb(t, cardWidth), n, d));
            b.setAccessibleText(t.name + ", " + t.note);
            b.setOnAction(e -> {
                if (!saveFirst()) return;
                try {
                    studio.open(template(t.file));
                    start.setVisible(false);
                    canvas.requestFocus();
                } catch (IOException x) {
                    say("Vorlage ging nicht auf: " + x.getMessage());
                }
            });
            all.add(b);
        }
        cards.getChildren().addAll(all);
        Button open = Inspector.button("FXML-Datei öffnen", this::chooseOpen), back = Inspector.button("Zurück zum Entwurf", () -> showStart(false));
        for (Button b : List.of(open, back)) b.getStyleClass().add("hud-btn");
        HBox more = new HBox(6, open, back);
        VBox inner = new VBox(head, cards, more);
        inner.getStyleClass().add("start-inner");
        ScrollPane s = new ScrollPane(inner);
        s.setFitToWidth(true);
        s.getStyleClass().add("s-scroll");
        VBox.setVgrow(s, Priority.ALWAYS);
        start.getChildren().setAll(s);
        all.get(0).requestFocus();
    }

    /** Verkleinerte, echte Darstellung der Vorlage; als Bild, damit die Stilvorlage des Editors sie nicht berührt. */
    private static Node thumb(Template t, double width) {
        try {
            Doc d = template(t.file);
            Scene scene = new Scene(Rendered.of(d).root, d.width(), d.height());
            SnapshotParameters p = new SnapshotParameters();
            double k = width / d.width() * 2;
            p.setTransform(new Scale(k, k));
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            ImageView v = new ImageView(scene.getRoot().snapshot(p, null));
            v.setSmooth(true);
            double h = width * 0.64;
            v.setViewport(new javafx.geometry.Rectangle2D(0, 0, width * 2, Math.min(h * 2, v.getImage().getHeight())));
            v.setFitWidth(width);
            v.setPreserveRatio(true);
            StackPane frame = new StackPane(v);
            frame.setAlignment(Pos.BOTTOM_LEFT);
            frame.setMinHeight(h);
            StackPane rim = new StackPane();
            rim.getStyleClass().add("start-shot");
            frame.getChildren().add(rim);
            return frame;
        } catch (IOException e) {
            return new Label(e.getMessage());
        }
    }

    /** Zugänge für den Selbsttest. */
    public Canvas canvas() {
        return canvas;
    }

}
