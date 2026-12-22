package designer.ui;

import designer.Backup;
import designer.Blocks;
import designer.Project;
import designer.Exporter;
import designer.Studio;
import designer.Styles;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.Rendered;
import designer.model.Theme;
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
import javafx.stage.DirectoryChooser;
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
            new Template("einstellungen", "Einstellungen", "Bereiche links, Optionen rechts"),
            new Template("dialog", "Dialog", "Klein, mit geprüften Feldern"));

    private final Stage stage;
    private final Studio studio;
    private final Canvas canvas;
    private final Structure structure;
    private final Inspector inspector;
    private final Tray tray;
    private final Gallery gallery;
    private final BorderlessSheet sheet;
    private final HBox hud = new HBox();
    private final HBox sizes = new HBox();
    private final Button openSheet, openInspector;
    private final VBox start = new VBox();
    private final Label toast = new Label();
    private final PauseTransition toastTimer = new PauseTransition(Duration.seconds(5));
    private final Pane ghosts = new Pane();
    private final Preferences prefs = Preferences.userNodeForPackage(Shell.class);
    private final Preview preview;
    private boolean sheetOpen, inspectorOpen;
    private Button undo, redo, zoomFit, adopt, themeButton, play, export, zoomOut, zoomIn;
    private boolean offerSize;
    private static final String BROKEN = "Der Quellcode links hat noch einen Fehler. Hier zählt der letzte gültige Stand.";
    /** True, solange die Startseite ein weiteres Fenster für dieses Projekt anbietet statt eines neuen Projekts. */
    private boolean adding;
    private final Blocks blocks = new Blocks();
    private final Styles styles = new Styles();
    private final ExportPanel exports;
    private final Backup backup = new Backup();
    private List<Backup.Left> left = List.of();
    private boolean backupFailed;
    private final VBox windowRows = new VBox();
    private String windowKey = "";

    public Shell(Stage stage, Studio studio) {
        this.stage = stage;
        this.studio = studio;
        preview = new Preview(studio, stage);
        String css = Shell.class.getResource("/designer/studio.css").toExternalForm();
        canvas = new Canvas(studio, css);
        structure = new Structure(studio);
        ghosts.setMouseTransparent(true);
        tray = new Tray(studio, canvas, ghosts, blocks);
        // In schmalen Fenstern liegt die Tafel über dem Entwurf und macht beim Ziehen Platz.
        tray.setOnDrag(on -> sheetPane().setOpacity(on && narrow() ? 0.25 : 1));
        inspector = new Inspector(studio, canvas, blocks, styles);
        gallery = new Gallery(studio, styles, this::nameStyle);
        exports = new ExportPanel(studio, p -> {
            DirectoryChooser c = new DirectoryChooser();
            c.setTitle("Ordner für den Export");
            File dir = new File(prefs.get("export", prefs.get("folder", System.getProperty("user.home"))));
            if (dir.isDirectory()) c.setInitialDirectory(dir);
            File f = c.showDialog(this.stage);
            if (f != null) export(f.toPath());
        });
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
        for (Region r : List.of(hud, gallery, inspector, sheet, toast, start, ghosts, exports)) {
            r.getStylesheets().add(css);
            r.getStyleClass().add("studio");
        }
        getChildren().addAll(canvas, hud, gallery, sheet, inspector, start, exports, toast, ghosts);
        theme(prefs.getBoolean("dark", true));

        studio.setNotifier(this::say);
        studio.onDocument(this::status);
        // Kurz nach der letzten Änderung, damit beim Ziehen nicht dauernd geschrieben wird.
        PauseTransition calm = new PauseTransition(Duration.seconds(1.5));
        calm.setOnFinished(e -> keepBackup());
        studio.onDocument(calm::playFromStart);
        left = backup.left();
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
        private final List<Button> all = new ArrayList<>();
        private boolean wide;

        BorderlessSheet() {
            getStyleClass().add("sheet");
            HBox file = new HBox(tool("neu", "Neu", "Neues Projekt, Strg N", () -> showStart(true)), tool("open", "Öffnen", "FXML-Datei mit den übrigen Fenstern ihres Ordners öffnen, Strg O", Shell.this::chooseOpen),
                    tool("save", "Speichern", "Alle Fenster speichern, Strg S", () -> save(false)));
            file.getStyleClass().add("sheet-file");
            Label head = new Label("Fenster");
            head.getStyleClass().add("section-head");
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            HBox top = new HBox(head, gap, tool("plus", null, "Weiteres Fenster für dieses Projekt", Shell.this::addWindow));
            top.getStyleClass().add("windows-head");
            windowRows.getStyleClass().add("windows");
            ScrollPane list = new ScrollPane(windowRows);
            list.getStyleClass().addAll("s-scroll", "windows-scroll");
            list.setFitToWidth(true);
            list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
            list.setMinHeight(Region.USE_PREF_SIZE);
            // Vier Zeilen bleiben sichtbar, danach rollt die Liste.
            windowRows.heightProperty().addListener((o, was, is) -> list.setPrefHeight(Math.min(is.doubleValue(), 128) + 10));
            HBox tabs = new HBox();
            tabs.getStyleClass().addAll("segments", "sheet-tabs");
            String[] names = {"Bausteine", "Gliederung", "FXML", "CSS"};
            for (int i = 0; i < names.length; i++) {
                int at = i;
                Button b = Inspector.button(names[i], () -> show(at));
                b.getStyleClass().add("seg");
                b.setMaxWidth(Double.MAX_VALUE);
                b.setMinWidth(USE_PREF_SIZE);
                HBox.setHgrow(b, Priority.ALWAYS);
                all.add(b);
            }
            tabs.getChildren().addAll(all);
            StackPane pages = new StackPane(tray, structure);
            pages.setMinHeight(0);
            VBox.setVgrow(pages, Priority.ALWAYS);
            show(0);
            getChildren().addAll(file, top, list, tabs, pages);
        }

        /** Quellcode braucht längere Zeilen als eine Liste. */
        boolean wide() {
            return structure.isVisible() && wide;
        }

        /** 0 zeigt die Bausteine, danach folgen die Ansichten der Gliederung. */
        void show(int page) {
            all.forEach(b -> b.pseudoClassStateChanged(CHOSEN, b == all.get(page)));
            tray.setVisible(page == 0);
            structure.setVisible(page > 0);
            wide = page > 1;
            if (page > 0) structure.show(Structure.View.values()[page - 1]);
            Shell.this.requestLayout();
        }
    }

    private static final javafx.css.PseudoClass CHOSEN = javafx.css.PseudoClass.getPseudoClass("chosen");

    private void windowList() {
        StringBuilder key = new StringBuilder();
        for (Doc d : studio.windows()) key.append(d.title).append(d == studio.doc()).append(studio.dirty(d)).append('|');
        if (key.toString().equals(windowKey)) return;
        windowKey = key.toString();
        windowRows.getChildren().clear();
        for (Doc d : studio.windows()) {
            Button b = Inspector.button(d.title.replaceFirst("(?i)\\.fxml$", "") + (studio.dirty(d) ? " •" : ""), () -> studio.show(d));
            b.setGraphic(new Icon("window"));
            b.getStyleClass().add("window-row");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setAccessibleText("Fenster " + d.title + (studio.dirty(d) ? ", nicht gespeichert" : ""));
            b.pseudoClassStateChanged(CHOSEN, d == studio.doc());
            windowRows.getChildren().add(b);
        }
    }

    private Region sheetPane() {
        return sheet;
    }

    private void findPart() {
        sheet.show(0);
        if (narrow() && !sheetOpen) flip(true);
        // Erst nach dem Anordnen nimmt ein eben noch verstecktes Feld die Tastatur an.
        javafx.application.Platform.runLater(tray::focusSearch);
    }

    private void addWindow() {
        adding = true;
        showStart(true);
    }

    private void nextWindow(int by) {
        List<Doc> all = studio.windows();
        studio.show(all.get(Math.floorMod(all.indexOf(studio.doc()) + by, all.size())));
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
        export = tool("export", "Exportieren", "Dateien oder ein ganzes Projekt exportieren, Strg E", this::askExport);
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
        windowList();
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
        if (sheet.wide()) sheetW = narrow ? Math.min(560, w - 2 * m) : Math.max(sheetW, Math.min(600, w * 0.36));
        tray.setCompact(h < 760);
        gallery.setCompact(low);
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
        export.setText(tight ? "Export" : "Exportieren");
        for (Button b : List.of(zoomOut, zoomIn)) {
            b.setManaged(mid > 660);
            b.setVisible(mid > 660);
        }
        adopt.setManaged(offerSize && mid > 700);
        adopt.setVisible(offerSize && mid > 700);
        double hudH = Math.ceil(hud.prefHeight(mid));
        hud.resizeRelocate(left, m, mid, hudH);
        double trayH = Math.ceil(gallery.prefHeight(mid)), trayY = h - trayH - m;
        gallery.resizeRelocate(left, trayY, mid, trayH);
        double sideY = narrow ? 2 * m + hudH : m, sideH = (narrow ? trayY : h) - m - sideY;
        sheet.setVisible(showSheet);
        sheet.resizeRelocate(m, sideY, sheetW, sideH);
        inspector.setVisible(showInspector);
        inspector.resizeRelocate(w - inspectorW - m, sideY, inspectorW, sideH);
        canvas.resizeRelocate(0, 0, w, h);
        canvas.setFree(new Insets(2 * m + hudH, right, trayH + 2 * m, left));
        start.resizeRelocate(0, 0, w, h);
        exports.resizeRelocate(0, 0, w, h);
        ghosts.resizeRelocate(0, 0, w, h);
        double tw = Math.min(520, mid - 32);
        toast.setMaxWidth(tw);
        double pw = Math.min(tw, toast.prefWidth(-1)), ph = toast.prefHeight(pw);
        toast.resizeRelocate(left + (mid - pw) / 2, trayY - ph - 12, pw, ph);
    }

    private void theme(boolean dark) {
        for (Node n : List.of(hud, gallery, inspector, sheet, toast, start, ghosts, exports)) {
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
        if (exports.isVisible()) {
            if (c == KeyCode.ESCAPE) exports.close();
            return;
        }
        boolean typing = getScene().getFocusOwner() instanceof TextInputControl t && t.isEditable();
        boolean mod = e.isShortcutDown();
        boolean used = true;
        if (mod && c == KeyCode.S) save(e.isShiftDown());
        else if (mod && c == KeyCode.E) askExport();
        else if (mod && c == KeyCode.O) chooseOpen();
        else if (mod && c == KeyCode.N) showStart(true);
        else if (mod && c == KeyCode.K) findPart();
        else if (c == KeyCode.F5) preview();
        else if (mod && c == KeyCode.TAB) nextWindow(e.isShiftDown() ? -1 : 1);
        else if (mod && c == KeyCode.DIGIT0) canvas.fit();
        else if (typing && !(structure.untouched() && mod && (c == KeyCode.Z || c == KeyCode.Y))) used = false;
        else if (mod && (c == KeyCode.Y || c == KeyCode.Z && e.isShiftDown())) studio.redo();
        else if (mod && c == KeyCode.Z) studio.undo();
        else if (mod && c == KeyCode.C && !(getScene().getFocusOwner() instanceof TextInputControl)) studio.copy();
        else if (mod && c == KeyCode.X) {
            studio.copy();
            studio.delete();
        } else if (mod && c == KeyCode.V) studio.paste();
        else if (mod && c == KeyCode.D) studio.duplicate();
        else if (mod && c == KeyCode.A) selectAll();
        else if (c == KeyCode.DELETE || c == KeyCode.BACK_SPACE) studio.delete();
        else if (c == KeyCode.ESCAPE && studio.selected() != null) studio.select(studio.selected().parent);
        else if (c.isArrowKey() && studio.selected() != null && studio.selected().parent != null) arrow(c, e.isShiftDown());
        else used = false;
        if (used) e.consume();
    }

    private void arrow(KeyCode c, boolean far) {
        int step = far ? 10 : 1;
        studio.nudge(c == KeyCode.LEFT ? -step : c == KeyCode.RIGHT ? step : 0, c == KeyCode.UP ? -step : c == KeyCode.DOWN ? step : 0);
    }

    /** Alle Geschwister der Auswahl, oder ohne Auswahl alles, was direkt im Fenster liegt. */
    private void selectAll() {
        Element e = studio.selected();
        List<Element> all = e == null || e.parent == null ? studio.doc().root.children : e.parent.children;
        if (!all.isEmpty()) studio.select(List.copyOf(all));
    }

    // ---------------------------------------------------------------- Dateien

    /** Fragt bei ungesicherten Änderungen nach. False heißt: Vorgang abbrechen. */
    public boolean saveFirst() {
        if (!studio.dirty()) return true;
        List<String> open = studio.windows().stream().filter(studio::dirty).map(Doc::name).toList();
        String what = open.size() == 1 ? "„" + open.get(0) + "“ hat Änderungen, die noch nicht gespeichert sind."
                : open.isEmpty() ? "Die gemeinsamen Stile sind noch nicht gespeichert." : open.size() + " Fenster haben Änderungen, die noch nicht gespeichert sind: " + String.join(", ", open);
        ButtonType yes = new ButtonType("Speichern", ButtonBar.ButtonData.YES), no = new ButtonType("Verwerfen", ButtonBar.ButtonData.NO),
                stop = new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, what, yes, no, stop);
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
        structure.flush();
        Path file = studio.doc().file;
        Path folder = studio.folder();
        boolean asked = choose || folder == null;
        if (!asked) file = folder.resolve(studio.doc().title);
        else {
            FileChooser c = chooser();
            c.setTitle("Speichern unter");
            c.setInitialFileName(studio.doc().name());
            File f = c.showSaveDialog(stage);
            if (f == null) return false;
            file = f.toPath();
            if (!file.getFileName().toString().contains(".")) file = file.resolveSibling(file.getFileName() + ".fxml");
        }
        List<String> clash = studio.clashes(file.toAbsolutePath().getParent(), asked ? studio.doc() : null);
        if (!clash.isEmpty() && !overwrite(clash)) return false;
        try {
            studio.save(file);
            prefs.put("folder", file.toAbsolutePath().getParent().toString());
            say(needsController() ? "Gespeichert. Damit die Methoden laufen, kreuze rechts beim Fenster „Controller“ an." : studio.windows().size() > 1 ? "Alle Fenster gespeichert in " + file.toAbsolutePath().getParent() : "Gespeichert: " + file.toAbsolutePath());
            if (!structure.flush()) say("Gespeichert ist der letzte gültige Stand. Der Quellcode links hat noch einen Fehler.");
            keepBackup();
            return true;
        } catch (IOException e) {
            say("Speichern ging nicht: " + e.getMessage());
            return false;
        }
    }

    private boolean overwrite(List<String> files) {
        ButtonType yes = new ButtonType("Ersetzen", ButtonBar.ButtonData.OK_DONE), no = new ButtonType("Abbrechen", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert a = new Alert(Alert.AlertType.CONFIRMATION, "In diesem Ordner gibt es schon: " + String.join(", ", files) + ". Sollen diese Dateien ersetzt werden?", yes, no);
        a.initOwner(stage);
        a.setTitle("JavaFX Designer");
        a.setHeaderText(null);
        a.setGraphic(null);
        return a.showAndWait().filter(x -> x == yes).isPresent();
    }

    // ---------------------------------------------------------------- Sicherung

    private void keepBackup() {
        try {
            backup.keep(studio);
            backupFailed = false;
        } catch (IOException e) {
            // Einmal melden reicht; beim nächsten Mal wird es ohnehin wieder versucht.
            if (!backupFailed) say("Die automatische Sicherung geht gerade nicht: " + e.getMessage());
            backupFailed = true;
        }
    }

    /** Beim ordentlichen Schließen hat der Nutzer entschieden, was mit den Änderungen geschieht. */
    public void closed() {
        try {
            backup.clear();
        } catch (IOException e) {
            System.err.println("Sicherung nicht gelöscht: " + e.getMessage());
        }
    }

    private Node rescue(Backup.Left l) {
        var when = java.time.LocalDateTime.ofInstant(l.when(), java.time.ZoneId.systemDefault());
        boolean today = when.toLocalDate().equals(java.time.LocalDate.now());
        String at = (today ? "heute" : "am " + when.format(java.time.format.DateTimeFormatter.ofPattern("d. M. yyyy"))) + " um " + when.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        Label big = new Label("Nicht gespeicherter Entwurf"), small = new Label(String.join(", ", l.titles()) + ", gesichert " + at);
        big.getStyleClass().add("start-name");
        small.getStyleClass().add("start-note");
        small.setWrapText(true);
        Button back = Inspector.button("Wiederherstellen", () -> {
            if (!saveFirst()) return;
            try {
                backup.restore(l, studio);
                left = backup.left();
                showStart(false);
                say("Wiederhergestellt. Gespeichert ist der Entwurf erst, wenn du ihn speicherst.");
            } catch (IOException | RuntimeException e) {
                say("Wiederherstellen ging nicht: " + e.getMessage());
            }
        });
        back.getStyleClass().add("primary");
        Button drop = Inspector.button("Verwerfen", () -> {
            try {
                backup.discard(l);
            } catch (IOException e) {
                say("Verwerfen ging nicht: " + e.getMessage());
            }
            left = backup.left();
            showStart(true);
        });
        for (Button b : List.of(back, drop)) b.setMinWidth(USE_PREF_SIZE);
        VBox text = new VBox(2, big, small);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox row = new HBox(8, text, drop, back);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("rescue");
        return row;
    }

    private boolean needsController() {
        return !Exporter.withoutController(List.of(studio.doc())).isEmpty();
    }

    // ---------------------------------------------------------------- Export

    private void askExport() {
        // Eine Eingabe, die gerade im Feld steht, gehört mit in den Export.
        canvas.requestFocus();
        toast.setVisible(false);
        if (!structure.flush()) say(BROKEN);
        exports.open();
    }

    /** Schreibt, was im Exportfenster gewählt ist, in diesen Ordner. */
    public void export(Path chosen) {
        Exporter.Options o = exports.options();
        Path folder = exports.target(chosen);
        List<String> old = Exporter.replaced(o, folder);
        if (!old.isEmpty() && !overwrite(old)) return;
        try {
            Exporter.Result r = Exporter.run(o, folder);
            prefs.put("export", chosen.toAbsolutePath().toString());
            exports.close();
            StringBuilder m = new StringBuilder("Exportiert nach ").append(folder.toAbsolutePath()).append('.');
            if (!r.missing().isEmpty()) m.append(" Nicht gefunden und deshalb nicht dabei: ").append(String.join(", ", r.missing())).append('.');
            if (o.project() && !r.foreign().isEmpty()) m.append(" Diese eigenen Klassen musst du selbst dazulegen: ").append(String.join(", ", r.foreign())).append('.');
            if (r.written().stream().noneMatch(f -> f.endsWith(".java")) && r.kept().stream().anyMatch(f -> f.endsWith("Controller.java"))) m.append(" Dein Java-Code blieb unverändert.");
            if (!r.open().isEmpty()) m.append(" In diesen Methoden steht schon eigener Code, die gewählte Aktion trägst du dort selbst ein: ").append(String.join(", ", r.open())).append('.');
            say(m.toString());
        } catch (IOException e) {
            say("Der Export ging nicht: " + e.getMessage());
        }
    }

    private void nameStyle() {
        studio.select((Element) null);
        if (narrow()) {
            inspectorOpen = true;
            sheetOpen = false;
        }
        layout();
        inspector.nameStyle();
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

    private void chooseImport() {
        FileChooser c = chooser();
        c.setTitle("Vorhandene Fenster importieren");
        List<File> f = c.showOpenMultipleDialog(stage);
        if (f != null) bring(f.stream().map(File::toPath).toList());
    }

    /** Holt vorhandene FXML-Dateien als Kopie ins Projekt. */
    public void bring(List<Path> files) {
        int before = studio.windows().size();
        List<String> skipped = Project.bring(files, studio);
        int n = studio.windows().size() - before;
        if (n > 0) showStart(false);
        String ok = n == 0 ? "" : n == 1 ? "Ein Fenster importiert. " : n + " Fenster importiert. ";
        say(ok + (skipped.isEmpty() ? "Die Ausgangsdateien bleiben, wie sie sind." : "Nicht übernommen: " + String.join("; ", skipped)));
    }

    public void open(File f) {
        try {
            List<String> skipped = Project.open(f.toPath(), studio);
            prefs.put("folder", f.getAbsoluteFile().getParent());
            showStart(false);
            int[] foreign = {0};
            studio.doc().root.walk(e -> foreign[0] += studio.doc().renderable(e) ? 0 : 1);
            if (foreign[0] > 0) say("Eigene Klassen erscheinen als Platzhalter und bleiben in der Datei erhalten.");
            else if (!skipped.isEmpty()) say("Nicht lesbar und deshalb übergangen: " + String.join(", ", skipped));
            else if (studio.windows().size() > 1) say("Aus dem Ordner geöffnet: " + studio.windows().size() + " Fenster.");
        } catch (IOException e) {
            say("„" + f.getName() + "“ lässt sich nicht öffnen. " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- Vorschau

    private void preview() {
        if (!structure.flush()) say(BROKEN);
        try {
            preview.show(studio.doc(), canvas.testWidthProperty().get(), canvas.testHeightProperty().get());
        } catch (IOException e) {
            say("Vorschau ging nicht: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- Start

    public static Doc template(String name) throws IOException {
        try (InputStream in = Shell.class.getResourceAsStream("/designer/vorlagen/" + name + ".fxml")) {
            Doc d = FxmlReader.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            d.title = name.equals("leer") ? "Fenster.fxml" : Character.toUpperCase(name.charAt(0)) + name.substring(1) + ".fxml";
            return d;
        }
    }

    /** Eine Vorlage als Anfang eines neuen Projekts, schon mit Stil. */
    public static Doc fresh(String name) throws IOException {
        Doc d = template(name);
        d.sheet.text = d.sheet.savedText = Theme.apply("", Theme.first());
        d.sheet.attach(d.root);
        return d;
    }

    public static List<String> templateNames() {
        return TEMPLATES.stream().map(Template::file).toList();
    }

    public void showStart(boolean on) {
        start.setVisible(on);
        if (!on) {
            adding = false;
            return;
        }
        start.getStyleClass().add("start");
        Label head = new Label(adding ? "Weiteres Fenster" : "Neues Projekt");
        head.getStyleClass().add("start-head");
        double room = Math.min(1240, Math.max(620, (getWidth() > 0 ? getWidth() : stage.getScene().getWidth()) - 112));
        int perRow = room > 1000 ? 5 : 3;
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
            b.setGraphic(new VBox(2, thumb(t, cardWidth, adding ? studio.doc() : null), n, d));
            b.setAccessibleText(t.name + ", " + t.note);
            b.setOnAction(e -> {
                try {
                    if (adding) studio.addWindow(template(t.file));
                    else if (saveFirst()) studio.open(fresh(t.file));
                    else return;
                    showStart(false);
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
        if (adding) more.getChildren().set(0, Inspector.button("FXML-Dateien importieren", this::chooseImport));
        VBox inner = new VBox(head, cards, more);
        if (!adding) for (int i = 0; i < Math.min(3, left.size()); i++) inner.getChildren().add(1 + i, rescue(left.get(i)));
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
    private static Node thumb(Template t, double width, Doc beside) {
        try {
            Doc d = fresh(t.file);
            if (beside != null) {
                // Ein weiteres Fenster erscheint so, wie es im Projekt aussehen wird.
                d = template(t.file);
                d.sheet = beside.sheet;
                if (beside.sheet.isUsedBy(beside.root)) d.sheet.attach(d.root);
            }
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
