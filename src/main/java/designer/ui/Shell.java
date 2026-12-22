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
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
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
import javafx.scene.shape.Rectangle;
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
    private final HBox sizes = new HBox();
    private final Button openSheet, openInspector;
    private final VBox start = new VBox();
    private final Label toast = new Label();
    private final PauseTransition toastTimer = new PauseTransition(Duration.seconds(5));
    private final Pane ghosts = new Pane();
    private final Preferences prefs = Preferences.userNodeForPackage(Shell.class);
    private Stage preview;
    private boolean sheetOpen, inspectorOpen;
    private Button undo, redo, zoomFit, adopt, themeButton, play, export, zoomOut, zoomIn;
    private boolean offerSize;

    public Shell(Stage stage, Studio studio) {
        this.stage = stage;
        this.studio = studio;
        String css = Shell.class.getResource("/designer/studio.css").toExternalForm();
        canvas = new Canvas(studio, css);
        structure = new Structure(studio);
        ghosts.setMouseTransparent(true);
        tray = new Tray(studio, canvas, ghosts);
        inspector = new Inspector(studio, canvas);
        sheet = new BorderlessSheet();
        openSheet = tool("left", null, "FXML ein- und ausblenden", () -> flip(true));
        openInspector = tool("right", null, "Eigenschaften ein- und ausblenden", () -> flip(false));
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
        theme(prefs.getBoolean("dark", true));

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
            HBox file = new HBox(tool("neu", "Neu", "Neuer Entwurf, Strg N", () -> showStart(true)), tool("open", "Öffnen", "FXML-Datei öffnen, Strg O", Shell.this::chooseOpen),
                    tool("save", "Speichern", "Speichern, Strg S", () -> save(false)));
            file.getStyleClass().add("sheet-file");
            Button tree = Inspector.button("Gliederung", () -> { }), source = Inspector.button("Quelltext", () -> { });
            tree.setOnAction(e -> view(tree, source, false));
            source.setOnAction(e -> view(source, tree, true));
            HBox tabs = new HBox(tree, source);
            tabs.getStyleClass().addAll("segments", "sheet-tabs");
            for (Button b : List.of(tree, source)) {
                b.getStyleClass().add("seg");
                b.setMaxWidth(Double.MAX_VALUE);
                b.setPrefWidth(120);
                HBox.setHgrow(b, Priority.ALWAYS);
            }
            view(tree, source, false);
            VBox.setVgrow(structure, Priority.ALWAYS);
            getChildren().addAll(file, tabs, structure);
        }

        private void view(Button on, Button off, boolean src) {
            var chosen = javafx.css.PseudoClass.getPseudoClass("chosen");
            on.pseudoClassStateChanged(chosen, true);
            off.pseudoClassStateChanged(chosen, false);
            structure.showSource(src);
        }
    }

    private void buildHud() {
        hud.getStyleClass().add("hud");
        sizes.getStyleClass().addAll("segments", "hud-sizes");
        int[][] presets = {{0, 0}, {480, 720}, {768, 900}, {1280, 800}, {1920, 1080}};
        for (int[] p : presets) {
            Button b = Inspector.button(p[0] == 0 ? "Start" : String.valueOf(p[0]), () -> {
                canvas.testWidthProperty().set(p[0] == 0 ? studio.doc().width() : p[0]);
                canvas.testHeightProperty().set(p[0] == 0 ? studio.doc().height() : p[1]);
                canvas.fit();
            });
            help(b, p[0] == 0 ? "Startgröße des Fensters" : "Mit " + p[0] + " × " + p[1] + " testen");
            b.getStyleClass().add("seg");
            b.setMinWidth(USE_PREF_SIZE);
            b.setUserData(p);
            sizes.getChildren().add(b);
        }
        sizes.setMinWidth(USE_PREF_SIZE);
        adopt = Inspector.button("Als Startgröße", () -> studio.edit(null, () -> {
            studio.doc().root.set("prefWidth", Studio.fmt(canvas.testWidthProperty().get()));
            studio.doc().root.set("prefHeight", Studio.fmt(canvas.testHeightProperty().get()));
        }));
        help(adopt, "Diese Größe als Startgröße des Fensters übernehmen");
        adopt.getStyleClass().add("tool");
        undo = tool("undo", null, "Zurücknehmen, Strg Z", studio::undo);
        redo = tool("redo", null, "Wiederholen, Strg Y", studio::redo);
        zoomOut = tool("minus", null, "Verkleinern", () -> canvas.zoomBy(0.8));
        zoomIn = tool("plus", null, "Vergrößern", () -> canvas.zoomBy(1.25));
        zoomFit = Inspector.button("100 %", canvas::fit);
        zoomFit.getStyleClass().addAll("tool", "zoom");
        help(zoomFit, "Ganzes Fenster einpassen, Strg 0");
        themeButton = tool("sun", null, "Helle oder dunkle Oberfläche", () -> theme(!prefs.getBoolean("dark", true)));
        play = tool("play", "Vorschau", "Fenster zum Ausprobieren öffnen, F5", this::preview);
        export = tool("export", "FXML exportieren", "Als FXML-Datei exportieren", () -> save(true));
        export.getStyleClass().add("primary");
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        hud.getChildren().addAll(sizes, adopt, gap, undo, redo, zoomOut, zoomFit, zoomIn, themeButton, play, export);
        hud.setAlignment(Pos.CENTER_LEFT);
    }

    private static Button tool(String icon, String text, String help, Runnable r) {
        Button b = Inspector.button(text == null ? "" : text, r);
        b.setGraphic(new Icon(icon));
        b.getStyleClass().add("tool");
        b.setMinWidth(USE_PREF_SIZE);
        help(b, help);
        return b;
    }

    private static void help(Button b, String text) {
        b.setAccessibleText(text);
        Tooltip t = new Tooltip(text);
        t.setShowDelay(Duration.millis(400));
        b.setTooltip(t);
    }

    private void status() {
        undo.setDisable(!studio.canUndo());
        redo.setDisable(!studio.canRedo());
        zoomFit.setText(Math.round(canvas.zoomProperty().get() * 100) + " %");
        Doc d = studio.doc();
        boolean differs = Math.round(canvas.testWidthProperty().get()) != Math.round(d.width()) || Math.round(canvas.testHeightProperty().get()) != Math.round(d.height());
        if (offerSize != differs) {
            offerSize = differs;
            requestLayout();
        }
        for (Node n : sizes.getChildren()) {
            int[] p = (int[]) n.getUserData();
            double w = p[0] == 0 ? d.width() : p[0], h = p[0] == 0 ? d.height() : p[1];
            n.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("chosen"), canvas.testWidthProperty().get() == w && canvas.testHeightProperty().get() == h);
        }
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
        double m = 10, sheetW = Math.max(264, Math.min(340, w * 0.21)), inspectorW = Math.max(268, Math.min(320, w * 0.2));
        tray.setCompact(low);
        boolean showSheet = !narrow || sheetOpen, showInspector = !narrow || inspectorOpen;
        double left = narrow ? m : sheetW + 2 * m, right = narrow ? m : inspectorW + 2 * m, mid = w - left - right;

        if (narrow != hud.getChildren().contains(openSheet)) {
            if (narrow) {
                hud.getChildren().add(0, openSheet);
                hud.getChildren().add(openInspector);
            } else hud.getChildren().removeAll(openSheet, openInspector);
        }
        // Wird es eng, bleiben von den Knöpfen erst nur noch die Symbole.
        boolean tight = mid < 860;
        play.setContentDisplay(tight ? ContentDisplay.GRAPHIC_ONLY : ContentDisplay.LEFT);
        export.setText(tight ? "Export" : "FXML exportieren");
        for (Button b : List.of(zoomOut, zoomIn)) {
            b.setManaged(mid > 660);
            b.setVisible(mid > 660);
        }
        adopt.setManaged(offerSize && mid > 700);
        adopt.setVisible(offerSize && mid > 700);
        double hudH = Math.ceil(hud.prefHeight(mid));
        hud.resizeRelocate(left, m, mid, hudH);
        double trayH = Math.ceil(tray.prefHeight(mid)), trayY = h - trayH - m;
        tray.resizeRelocate(left, trayY, mid, trayH);
        double sideY = narrow ? 2 * m + hudH : m, sideH = (narrow ? trayY : h) - m - sideY;
        sheet.setVisible(showSheet);
        sheet.resizeRelocate(m, sideY, sheetW, sideH);
        inspector.setVisible(showInspector);
        inspector.resizeRelocate(w - inspectorW - m, sideY, inspectorW, sideH);
        canvas.resizeRelocate(0, 0, w, h);
        canvas.setFree(new Insets(2 * m + hudH, right, trayH + 2 * m, left));
        start.resizeRelocate(0, 0, w, h);
        ghosts.resizeRelocate(0, 0, w, h);
        double tw = Math.min(520, mid - 32);
        toast.setMaxWidth(tw);
        double pw = Math.min(tw, toast.prefWidth(-1)), ph = toast.prefHeight(pw);
        toast.resizeRelocate(left + (mid - pw) / 2, trayY - ph - 12, pw, ph);
    }

    private void theme(boolean dark) {
        for (Node n : List.of(hud, tray, inspector, sheet, toast, start, ghosts)) {
            // Erst die neuen Farben setzen, damit nie eine Fläche ganz ohne Farben dasteht.
            n.getStyleClass().add(dark ? "dunkel" : "hell");
            n.getStyleClass().remove(dark ? "hell" : "dunkel");
        }
        canvas.setTheme(dark);
        ((Icon) themeButton.getGraphic()).show(dark ? "sun" : "moon");
        prefs.putBoolean("dark", dark);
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
        Label head = new Label("Neues Fenster");
        head.getStyleClass().add("start-head");
        double room = Math.min(1240, Math.max(620, (getWidth() > 0 ? getWidth() : stage.getScene().getWidth()) - 112));
        int perRow = room > 1000 ? 4 : 2;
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
            b.setGraphic(new VBox(2, thumb(t, cardWidth), n, d));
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
                HBox more = new HBox(8, open, back);
        VBox inner = new VBox(head, cards, more);
        inner.getStyleClass().add("start-inner");
        ScrollPane s = new ScrollPane(new StackPane(inner));
        s.setFitToWidth(true);
        s.setFitToHeight(true);
        inner.setMaxWidth(room + 112);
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
            Rectangle clip = new Rectangle(width, h);
            clip.setArcWidth(20);
            clip.setArcHeight(20);
            StackPane frame = new StackPane(v);
            frame.setClip(clip);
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
