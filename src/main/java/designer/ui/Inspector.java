package designer.ui;

import designer.Blocks;
import designer.Exporter;
import designer.Studio;
import designer.Styles;
import designer.model.Action;
import designer.model.Catalog;
import designer.model.Checks;
import designer.model.Charts;
import designer.model.ControllerWriter;
import designer.model.Css;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlWriter;
import designer.model.Sheet;
import designer.model.Symbols;
import designer.model.Style;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.beans.property.DoubleProperty;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;

/** Eigenschaften der Auswahl. Die erste Frage ist immer, wie viel Raum das Element bekommt. */
public final class Inspector extends StackPane {
    private static final Set<String> ACTIONS = Set.of("Button", "TextField", "PasswordField", "CheckBox", "RadioButton", "ToggleButton", "ComboBox",
            "ChoiceBox", "DatePicker", "ColorPicker", "Hyperlink", "MenuItem", "CheckMenuItem", "MenuButton", "SplitMenuButton");
    private static final Map<String, String> WORDS = Map.ofEntries(Map.entry("HORIZONTAL", "Quer"), Map.entry("VERTICAL", "Hoch"),
            Map.entry("LEFT", "Links"), Map.entry("CENTER", "Mitte"), Map.entry("RIGHT", "Rechts"), Map.entry("JUSTIFY", "Block"),
            Map.entry("TOP", "Oben"), Map.entry("BOTTOM", "Unten"), Map.entry("AS_NEEDED", "Bei Bedarf"), Map.entry("ALWAYS", "Immer"),
            Map.entry("NEVER", "Nie"), Map.entry("UNAVAILABLE", "Nie"), Map.entry("SELECTED_TAB", "Aktiver"), Map.entry("ALL_TABS", "Alle"));
    private static final String SHADOW = "dropshadow(gaussian, rgba(0,0,0,0.22), 14, 0, 0, 4)";

    /** So heißen alle Elemente einer Art zusammen. Was hier fehlt, erscheint mit seinem Klassennamen. */
    private static final Map<String, String> PLURAL = Map.ofEntries(Map.entry("Button", "Alle Knöpfe"), Map.entry("Label", "Alle Beschriftungen"),
            Map.entry("TextField", "Alle Textfelder"), Map.entry("PasswordField", "Alle Passwortfelder"), Map.entry("TextArea", "Alle mehrzeiligen Felder"),
            Map.entry("CheckBox", "Alle Häkchen"), Map.entry("RadioButton", "Alle Entweder-oder"), Map.entry("ToggleButton", "Alle Umschalter"),
            Map.entry("ComboBox", "Alle Ausklapplisten"), Map.entry("ChoiceBox", "Alle Auswahllisten"), Map.entry("DatePicker", "Alle Datumsfelder"),
            Map.entry("Hyperlink", "Alle Verweise"), Map.entry("Text", "Alle Fließtexte"), Map.entry("TableView", "Alle Tabellen"),
            Map.entry("ListView", "Alle Listen"), Map.entry("TreeView", "Alle Bäume"), Map.entry("MenuBar", "Alle Menüleisten"),
            Map.entry("MenuButton", "Alle Menüknöpfe"), Map.entry("TabPane", "Alle Reiter"), Map.entry("ToolBar", "Alle Werkzeugleisten"),
            Map.entry("ScrollPane", "Alle Rollbereiche"), Map.entry("TitledPane", "Alle Aufklappbaren"), Map.entry("ProgressBar", "Alle Fortschrittsbalken"),
            Map.entry("Slider", "Alle Regler"), Map.entry("Separator", "Alle Trennlinien"));
    private final Studio studio;
    private final Canvas canvas;
    private final Blocks blocks;
    private final Styles styles;
    private TextField styleName;
    private final VBox body = new VBox();
    private final ScrollPane scroll = new ScrollPane(body);
    /** Neue Felder melden sich hier an; für die Attributliste zeigt die Variable kurz auf deren eigene Liste. */
    private List<Runnable> refreshers = new ArrayList<>();
    private boolean refreshing;
    private String structureKey = "";
    private List<Element> shownFor = List.of();
    /** Selektor, für den „Aussehen“ gerade gilt; leer heißt: nur dieses Element. */
    private String scope = "";
    private String state = "";
    private String page = "aufbau";

    public Inspector(Studio studio, Canvas canvas, Blocks blocks, Styles styles) {
        this.blocks = blocks;
        this.styles = styles;
        this.studio = studio;
        this.canvas = canvas;
        getStyleClass().add("inspector");
        body.getStyleClass().add("inspector-body");
        scroll.getStyleClass().add("s-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        getChildren().add(scroll);
        studio.onSelection(this::rebuild);
        studio.onDocument(() -> {
            // Ein anderer Behälter bringt andere Raumregeln mit, dann reicht Auffrischen nicht.
            if (!structureKey.equals(key())) rebuild();
            else refresh();
        });
        rebuild();
    }

    private String key() {
        StringBuilder k = new StringBuilder();
        for (Element e : studio.selection()) {
            k.append(e.uid).append('/').append(e.parent == null ? "" : e.parent.uid + e.parent.type).append(System.identityHashCode(e)).append(e.get("styleClass"));
        }
        if (k.isEmpty()) k.append("doc").append(System.identityHashCode(studio.doc()));
        studio.windows().forEach(d -> k.append('|').append(d.title));
        return k.toString();
    }

    private void refresh() {
        refreshing = true;
        refreshers.forEach(Runnable::run);
        refreshing = false;
    }

    private void rebuild() {
        structureKey = key();
        List<Element> all = studio.selection();
        // Wechselt nur etwas am selben Element, bleibt die Stelle stehen, an der gerade gearbeitet wird.
        boolean same = !all.isEmpty() && ids(all).equals(ids(shownFor));
        double v = same ? scroll.getVvalue() : 0;
        if (!same) state = "";
        shownFor = all;
        refreshers.clear();
        body.getChildren().clear();
        if (all.isEmpty()) document();
        else if (all.size() == 1) element(all.get(0));
        else several(all);
        refresh();
        scroll.layout();
        scroll.setVvalue(v);
    }

    private static List<Integer> ids(List<Element> all) {
        return all.stream().map(e -> e.uid).toList();
    }

    // ---------------------------------------------------------------- Mehrere Elemente

    private void several(List<Element> all) {
        title(all.size() + " Elemente", String.join(", ", all.stream().map(e -> e.type).distinct().toList()));
        VBox s = section("Ausrichten");
        if (studio.freeTogether()) {
            HBox lines = new HBox(3), spread = new HBox(3);
            lines.getChildren().addAll(tool("align-left", "Linke Kanten ausrichten", Studio.Align.LEFT), tool("align-center", "Mitten übereinander", Studio.Align.CENTER),
                    tool("align-right", "Rechte Kanten ausrichten", Studio.Align.RIGHT), tool("align-top", "Obere Kanten ausrichten", Studio.Align.TOP),
                    tool("align-middle", "Mitten nebeneinander", Studio.Align.MIDDLE), tool("align-bottom", "Untere Kanten ausrichten", Studio.Align.BOTTOM));
            spread.getChildren().addAll(tool("spread-x", "Quer gleichmäßig verteilen", Studio.Align.SPREAD_X), tool("spread-y", "Hoch gleichmäßig verteilen", Studio.Align.SPREAD_Y));
            Label why = new Label("Gleiche Abstände");
            why.getStyleClass().add("note");
            spread.getChildren().add(why);
            spread.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            spread.setDisable(all.size() < 3);
            s.getChildren().addAll(lines, spread);
        } else {
            s.getChildren().add(note("Ausrichten geht, wenn alle gewählten Elemente im selben freien Behälter liegen. In Reihen, Spalten und Rastern ordnet der Behälter selbst."));
        }
        if (all.stream().anyMatch(e -> !Catalog.sizeKeys(e).isEmpty())) {
            s.getChildren().add(pair(wide(button("Gleich breit", () -> studio.sameSize(true))), wide(button("Gleich hoch", () -> studio.sameSize(false)))));
        }
        if (all.stream().allMatch(e -> e.parent == all.get(0).parent && e.slot.equals(all.get(0).slot))) wraps();
        List<Element> looks = all.stream().filter(e -> styled(e)).toList();
        if (!looks.isEmpty()) look(looks);
    }

    private static boolean styled(Element e) {
        Catalog.Type t = Catalog.get(e.type);
        return t == null || t.isRegion() || e.type.equals("Text");
    }

    private Button tool(String icon, String help, Studio.Align how) {
        Button b = button("", () -> studio.align(how));
        b.setGraphic(new Icon(icon));
        b.getStyleClass().add("align");
        b.setAccessibleText(help);
        b.setTooltip(new javafx.scene.control.Tooltip(help));
        return b;
    }

    private void wraps() {
        VBox w = section("In einen Behälter legen");
        w.getChildren().add(pair(wide(button("Untereinander", () -> studio.wrap("VBox"))), wide(button("Nebeneinander", () -> studio.wrap("HBox")))));
    }

    private static Button wide(Button b) {
        b.setMaxWidth(Double.MAX_VALUE);
        return b;
    }

    private static Label note(String text) {
        Label l = new Label(text);
        l.setWrapText(true);
        l.getStyleClass().add("note");
        return l;
    }

    // ---------------------------------------------------------------- Dokument

    private void document() {
        title("Fenster", studio.doc().name());
        body.getChildren().add(field("Dateiname", () -> studio.doc().title, () -> "", v -> studio.rename(studio.doc(), v)));
        controller();
        VBox size = section("Startgröße");
        Element root = studio.doc().root;
        size.getChildren().add(pair(number("Breite", () -> root.get("prefWidth"), () -> "960", v -> startSize("prefWidth", v, canvas.testWidthProperty())),
                number("Höhe", () -> root.get("prefHeight"), () -> "640", v -> startSize("prefHeight", v, canvas.testHeightProperty()))));
        sharedStyles();
        VBox code = section("Verbindung zum Code");
        code.getChildren().add(button("Controller-Klasse kopieren", () -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(ControllerWriter.write(studio.doc()));
            Clipboard.getSystemClipboard().setContent(c);
            studio.say("Die Java-Klasse liegt in der Zwischenablage.");
        }));
        code.getChildren().add(field("CSS-Datei", () -> root.get("stylesheets"), () -> "keine", v -> studio.setAttr(root, "stylesheets", v)));
        code.getChildren().add(button("CSS-Datei wählen", () -> pick("CSS-Dateien", List.of("*.css"), this::useSheet)));
        VBox keys = section("Tasten");
        GridPane g = new GridPane();
        g.getStyleClass().add("keys");
        String[][] k = {{"Strg K", "Baustein suchen"}, {"Entf", "Löschen"}, {"Strg D", "Verdoppeln"}, {"Pfeile", "Verschieben"}, {"Esc", "Behälter wählen"},
                {"Strg Klick", "Mehrere wählen, oder vom Hintergrund aus einen Rahmen ziehen"}, {"Strg A", "Alles im Behälter wählen"},
                {"Umschalt", "Beim Ziehen umhängen"}, {"Strg", "Beim Ziehen nicht einrasten"}, {"Strg Tab", "Nächstes Fenster"}, {"F5", "Vorschau"}, {"Strg E", "Exportieren"}};
        for (int i = 0; i < k.length; i++) {
            Label a = new Label(k[i][0]);
            a.getStyleClass().add("key");
            g.addRow(i, a, new Label(k[i][1]));
        }
        keys.getChildren().add(g);
        if (studio.windows().size() > 1) {
            Doc d = studio.doc();
            Button out = button("Fenster aus dem Projekt nehmen", () -> {
                studio.removeWindow(d);
                studio.say(d.file == null ? "„" + d.title + "“ ist entfernt. Strg Z holt es zurück." : "„" + d.title + "“ ist aus dem Projekt genommen. Die Datei bleibt im Ordner.");
            });
            body.getChildren().add(out);
        }
    }

    /** Farben und Schrift, die für das ganze Projekt gelten, und eine Übersicht der geänderten Arten. */
    private void sharedStyles() {
        VBox s = section("Stile für alle Fenster");
        s.getChildren().add(pair(rootColor("Grundfarbe", "-fx-base"), rootColor("Signalfarbe", "-fx-accent")));
        s.getChildren().add(pair(rootColor("Hintergrund", "-fx-background"), number("Schriftgröße", () -> strip(Css.get(sheet().text, ".root", "-fx-font-size")), () -> "auto",
                v -> studio.setShared(".root", "-fx-font-size", v.isEmpty() ? null : v + "px"))));
        VBox list = new VBox(2);
        s.getChildren().add(list);
        String[] shown = {null};
        refreshers.add(() -> {
            List<String> bases = Css.rules(Css.own(sheet().text)).stream().map(x -> Css.base(x.selector())).filter(b -> !b.equals(".root")).distinct().toList();
            if (bases.toString().equals(shown[0])) return;
            shown[0] = bases.toString();
            list.getChildren().clear();
            for (String b : bases) list.getChildren().add(rule(b));
            if (bases.isEmpty()) list.getChildren().add(note("Wähle ein Element und stelle „Aussehen“ auf „Alle …“, um eine ganze Art auf einmal zu gestalten."));
        });
        s.getChildren().add(saver("Als eigenen Stil speichern", "Name des Stils", Styles::problem, styles::exists, (n, had) -> {
            studio.keepStyle(n, styles);
            studio.say(had ? "Der Stil „" + n + "“ ist ersetzt. Andere Projekte behalten ihren bisherigen Stand." : "„" + n + "“ steht jetzt unten in der Leiste unter „Eigene“, in jedem Projekt.");
        }));
    }

    private Node rootColor(String label, String property) {
        return color(label, () -> Css.get(sheet().text, ".root", property), v -> studio.setShared(".root", property, v));
    }

    private Node rule(String base) {
        Button open = button(name(base), () -> {
            List<Element> hits = new ArrayList<>();
            studio.doc().root.walk(e -> {
                if (scopes(e).contains(base)) hits.add(e);
            });
            if (hits.isEmpty()) {
                studio.say("In diesem Fenster gibt es dafür kein Element.");
                return;
            }
            scope = base;
            page = "aussehen";
            studio.select(hits.get(0));
        });
        open.setMaxWidth(Double.MAX_VALUE);
        open.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(open, Priority.ALWAYS);
        Button away = button("", () -> studio.shared(null, () -> {
            for (Css.Rule r : Css.rules(Css.own(sheet().text))) if (Css.base(r.selector()).equals(base)) sheet().text = Css.remove(sheet().text, r.selector());
        }));
        away.setGraphic(new Icon("x"));
        away.getStyleClass().add("tool");
        away.setAccessibleText("Stil für " + name(base) + " entfernen");
        return new HBox(2, open, away);
    }

    private Sheet sheet() {
        return studio.doc().sheet;
    }

    private static String name(String base) {
        for (Catalog.Type t : Catalog.all()) if (Catalog.selector(t.name()).equals(base)) return PLURAL.getOrDefault(t.name(), "Alle vom Typ " + t.name());
        return base.matches("\\.[\\w-]+") ? "Klasse " + base.substring(1) : base;
    }

    /** Selektoren, unter denen ein Element gemeinsam mit anderen gestaltet werden kann: seine Art und seine CSS-Klassen. */
    private static List<String> scopes(Element e) {
        List<String> out = new ArrayList<>();
        if (Catalog.get(e.type) != null && styled(e)) out.add(Catalog.selector(e.type));
        if (e.get("styleClass") != null) for (String c : e.get("styleClass").split("[,\\s]+")) if (!c.isBlank()) out.add("." + c);
        return out;
    }

    /** Eine CSS-Datei neben dem FXML wird zur gemeinsamen Vorlage, solange es noch keine gibt. */
    private void useSheet(String ref) {
        String local = Sheet.local(ref);
        Sheet s = sheet();
        Path folder = studio.folder();
        if (local != null && folder != null && s.text.isBlank() && s.file == null) {
            try {
                String text = Files.readString(folder.resolve(local));
                s.name = local;
                s.file = folder.resolve(local);
                s.savedText = text;
                studio.shared(null, () -> s.text = text);
                return;
            } catch (IOException e) {
                studio.say("Die CSS-Datei ließ sich nicht lesen: " + e.getMessage());
                return;
            }
        }
        studio.setAttr(studio.doc().root, "stylesheets", ref);
    }

    private void startSize(String key, String v, DoubleProperty test) {
        if (v.isEmpty()) return;
        studio.setAttr(studio.doc().root, key, v);
        test.set(studio.doc().root.num(key, test.get()));
    }

    // ---------------------------------------------------------------- Element

    private void element(Element e) {
        Catalog.Type t = Catalog.get(e.type);
        title(t == null ? e.type : t.label(), t == null ? "Eigene Klasse, hier nur als Platzhalter" : e.type);
        body.getChildren().add(field("fx:id", () -> e.get("fx:id"), () -> "Name im Code", v -> {
            if (!studio.setFxId(e, v)) refresh();
        }));
        if (e == studio.doc().root) controller();
        if (ACTIONS.contains(e.type)) method(e);
        List<String> ids = new ArrayList<>(List.of("aufbau", "verhalten")), names = new ArrayList<>(List.of("Aufbau", "Verhalten"));
        if (styled(e)) {
            ids.add(1, "aussehen");
            names.add(1, "Aussehen");
        }
        // Wer von Element zu Element geht, um Farben zu setzen, bleibt bei den Farben.
        String now = ids.contains(page) ? page : "aufbau";
        body.getChildren().add(segments("", ids, names, () -> now, v -> {
            page = v;
            shownFor = List.of();
            if (!v.equals("aussehen")) studio.showState("");
            rebuild();
        }));
        switch (now) {
            case "aufbau" -> build(e, t);
            case "aussehen" -> look(List.of(e));
            default -> behave(e);
        }
    }

    private void build(Element e, Catalog.Type t) {
        if (t != null) parts(e, t);
        if (e.parent != null && (Catalog.kindOf(e) == Catalog.Kind.NODE || Catalog.kindOf(e) == Catalog.Kind.TITLED)) room(e, t);
        if (t != null && !t.props().isEmpty()) {
            VBox s = section(t.isContainer() ? "Anordnung" : "Inhalt");
            for (Catalog.Prop p : t.props()) s.getChildren().add(prop(e, p));
        }
        if (t != null && t.isRegion()) {
            VBox s = t.isContainer() && !t.props().isEmpty() ? (VBox) body.getChildren().get(body.getChildren().size() - 1) : section("Innen");
            s.getChildren().add(sides("Innenabstand", e, "#padding"));
        }
        if (e != studio.doc().root && Catalog.kindOf(e) == Catalog.Kind.NODE) {
            wraps();
            block(e);
        }
    }

    private void behave(Element e) {
        VBox behave = section("Im Programm");
        behave.getChildren().add(bool(e, "disable", "Gesperrt"));
        if (Catalog.kindOf(e) == Catalog.Kind.NODE) {
            behave.getChildren().add(bool(e, "visible", "Sichtbar"));
        }
        if (Checks.FIELDS.contains(e.type)) checks(e);
        if (Action.TYPES.contains(e.type)) action(e);
        attributes(e);
    }

    /** Der Controller gehört in JavaFX immer zum ganzen Fenster. */
    private void controller() {
        Doc d = studio.doc();
        if (d.fxRoot) return;
        body.getChildren().add(optional("Controller", () -> d.controller, () -> ControllerWriter.className(d), v -> {
            if (v != null && !javax.lang.model.SourceVersion.isName(v)) {
                studio.say("„" + v + "“ ist kein gültiger Klassenname.");
                return;
            }
            studio.edit(null, () -> d.controller = v);
            if (v == null && Exporter.handles(d)) studio.say("Dieses Fenster löst noch Methoden aus. Ohne Controller lässt sich sein FXML nicht laden.");
        }));
    }

    /** Einzelne Elemente rufen eine Methode im Controller ihres Fensters auf; fehlt er noch, kommt er gleich mit. */
    private void method(Element e) {
        Doc d = studio.doc();
        body.getChildren().add(optional("Methode", () -> e.get("onAction") == null ? null : e.get("onAction").replaceFirst("^#", ""), () -> ControllerWriter.methodName(d, e), v -> {
            if (v != null && (!javax.lang.model.SourceVersion.isIdentifier(v) || javax.lang.model.SourceVersion.isKeyword(v))) {
                studio.say("„" + v + "“ geht nicht als Methodenname.");
                return;
            }
            boolean fresh = v != null && !d.fxRoot && d.controller == null;
            studio.edit(null, () -> {
                e.set("onAction", v == null ? null : "#" + v);
                if (fresh) d.controller = ControllerWriter.className(d);
            });
            if (fresh) studio.say("Das Fenster hat jetzt auch einen Controller: " + d.controller + ".");
        }));
    }

    /** Ein Häkchen, neben dem nach dem Setzen ein änderbarer Namensvorschlag steht. */
    private Node optional(String what, Supplier<String> get, Supplier<String> wish, Consumer<String> set) {
        TextField f = new TextField();
        f.getStyleClass().addAll("s-field", "mono");
        f.setAccessibleText("Name: " + what);
        commit(f, get, () -> "", v -> {
            // Leeren heißt nicht abwählen, dafür ist das Häkchen da.
            if (!v.isEmpty()) set.accept(v);
        }, false);
        CheckBox c = (CheckBox) check(what + " hinzufügen", () -> get.get() != null, on -> {
            set.accept(on ? wish.get() : null);
        });
        c.setMinWidth(USE_PREF_SIZE);
        refreshers.add(() -> {
            boolean on = get.get() != null;
            c.setText(on ? what : what + " hinzufügen");
            f.setVisible(on);
            f.setManaged(on);
        });
        HBox.setHgrow(f, Priority.ALWAYS);
        HBox h = new HBox(8, c, f);
        h.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        h.setMinHeight(30);
        return h;
    }

    // ---------------------------------------------------------------- Eingaben prüfen

    private void checks(Element e) {
        VBox s = section("Eingabe prüfen");
        Supplier<Checks.Rule> now = () -> Checks.of(e) == null ? new Checks.Rule(false, Checks.Content.ANY, 0) : Checks.of(e);
        s.getChildren().add(check(e.type.equals("CheckBox") ? "Muss angekreuzt sein" : "Pflichtfeld", () -> now.get().required(), v -> rule(e, new Checks.Rule(v, now.get().content(), now.get().min()))));
        if (Checks.TEXTS.contains(e.type)) {
            if (!e.type.equals("PasswordField")) {
                s.getChildren().add(segments("Erlaubt ist", List.of("ANY", "NUMBER", "MAIL"), List.of("Alles", "Zahl", "E-Mail"), () -> now.get().content().name(),
                        v -> rule(e, new Checks.Rule(now.get().required(), Checks.Content.valueOf(v), now.get().min()))));
            }
            s.getChildren().add(number("Mindestens so viele Zeichen", () -> now.get().min() == 0 ? null : String.valueOf(now.get().min()), () -> "egal",
                    v -> rule(e, new Checks.Rule(now.get().required(), now.get().content(), v.isEmpty() ? 0 : (int) Math.max(0, Math.min(9999, Double.parseDouble(v)))))));
        }
        VBox when = new VBox(6);
        List<Element> buttons = new ArrayList<>();
        studio.doc().root.walk(x -> {
            if (x.type.equals("Button")) buttons.add(x);
        });
        if (buttons.isEmpty()) when.getChildren().add(note("Geprüft wird beim Klick auf einen Knopf. In diesem Fenster gibt es noch keinen."));
        else {
            Label l = new Label("Prüfen beim Klick auf");
            l.getStyleClass().add("field-label");
            when.getChildren().add(l);
            for (Element b : buttons.subList(0, Math.min(8, buttons.size()))) when.getChildren().add(check(b.get("text") == null ? b.type : FxmlWriter.plain(b.get("text")), () -> Action.of(b).check(), v -> guard(b, v)));
        }
        refreshers.add(() -> {
            when.setVisible(Checks.of(e) != null);
            when.setManaged(Checks.of(e) != null);
        });
        s.getChildren().add(when);
    }

    /** Setzt die Regel und alles, was sie zum Wirken braucht: Name im Code, Controller und einen Knopf, der prüft. */
    private void rule(Element e, Checks.Rule r) {
        Doc d = studio.doc();
        List<Element> buttons = new ArrayList<>();
        boolean[] guarded = {false};
        d.root.walk(x -> {
            if (x.type.equals("Button")) buttons.add(x);
            guarded[0] |= Action.of(x).check();
        });
        Element send = guarded[0] || r.isEmpty() ? null : buttons.size() == 1 ? buttons.get(0) : buttons.stream().filter(b -> "true".equals(b.get("defaultButton"))).findFirst().orElse(null);
        if (!studio.edit(null, () -> {
            Checks.set(e, r);
            if (!r.isEmpty() && e.get("fx:id") == null) e.set("fx:id", ControllerWriter.fieldName(d, e));
            if (send != null) {
                Action a = Action.of(send);
                act(send, new Action(true, a.kind(), a.text()));
            }
        })) return;
        if (send != null) studio.say("Geprüft wird beim Klick auf „" + FxmlWriter.plain(send.get("text") == null ? "Knopf" : send.get("text")) + "“. F5 probiert es aus.");
    }

    private void guard(Element button, boolean on) {
        Action a = Action.of(button);
        studio.edit(null, () -> act(button, new Action(on, a.kind(), a.text())));
    }

    // ---------------------------------------------------------------- Aktion beim Klick

    /** Trägt die Aktion ein und sorgt dafür, dass sie im Programm eine Methode und einen Controller hat. */
    private void act(Element e, Action a) {
        Doc d = studio.doc();
        a.to(e);
        if (a.kind() == Action.Kind.NONE && !a.check()) return;
        if (e.get(Action.event(e)) == null) e.set(Action.event(e), "#" + ControllerWriter.methodName(d, e));
        if (!d.fxRoot && d.controller == null) d.controller = ControllerWriter.className(d);
    }

    private void action(Element e) {
        VBox s = section("Beim Klick");
        Node guard = check("Vorher Eingaben prüfen", () -> Action.of(e).check(), v -> guard(e, v));
        refreshers.add(() -> {
            boolean any = Action.of(e).check() || !Checks.in(studio.doc()).isEmpty();
            guard.setVisible(any);
            guard.setManaged(any);
        });
        List<Doc> others = studio.windows().stream().filter(d -> d != studio.doc() && !d.fxRoot).toList();
        VBox list = new VBox(2);
        list.getStyleClass().add("choices");
        list.getChildren().addAll(kind(e, "Nichts Weiteres", Action.Kind.NONE, others), kind(e, "Fenster wechseln", Action.Kind.WINDOW, others), kind(e, "Fenster als Dialog öffnen", Action.Kind.DIALOG, others),
                kind(e, "Meldung zeigen", Action.Kind.INFO, others), kind(e, "Rückfrage stellen", Action.Kind.QUESTION, others), kind(e, "Dieses Fenster schließen", Action.Kind.CLOSE, others));
        s.getChildren().addAll(guard, list);

        VBox windows = new VBox(8), names = new VBox(2);
        names.getStyleClass().add("choices");
        for (Doc d : others) names.getChildren().add(choice(d.title.replaceFirst("(?i)\\.fxml$", ""), () -> target(e) == d, () -> studio.edit(null, () -> act(e, new Action(Action.of(e).check(), Action.of(e).kind(), d.title)))));
        Button go = button("Dieses Fenster bearbeiten", () -> studio.show(target(e)));
        Label which = new Label("Welches Fenster");
        which.getStyleClass().add("field-label");
        windows.getChildren().addAll(which, names, go);

        VBox message = new VBox(8);
        Node art = segments("Art", List.of("INFO", "WARNING", "ERROR"), List.of("Hinweis", "Warnung", "Fehler"), () -> Action.of(e).kind().name(),
                v -> studio.edit(null, () -> act(e, new Action(Action.of(e).check(), Action.Kind.valueOf(v), Action.of(e).text()))));
        message.getChildren().addAll(art, area("Text", () -> Action.of(e).text(), v -> studio.edit(e.uid + "aktion", () -> act(e, new Action(Action.of(e).check(), Action.of(e).kind(), v)))));
        refreshers.add(() -> {
            Action a = Action.of(e);
            windows.setVisible(a.opens());
            windows.setManaged(a.opens());
            go.setDisable(target(e) == null);
            message.setVisible(a.tells());
            message.setManaged(a.tells());
            art.setVisible(a.kind() != Action.Kind.QUESTION);
            art.setManaged(a.kind() != Action.Kind.QUESTION);
        });
        s.getChildren().addAll(windows, message);
    }

    private Button kind(Element e, String name, Action.Kind k, List<Doc> others) {
        return choice(name, () -> Action.of(e).kind() == k || k == Action.Kind.INFO && Action.of(e).tells() && Action.of(e).kind() != Action.Kind.QUESTION, () -> {
            Action a = Action.of(e);
            boolean opens = k == Action.Kind.WINDOW || k == Action.Kind.DIALOG;
            if (opens && others.isEmpty()) {
                studio.say("Lege zuerst links mit dem Plus ein zweites Fenster an.");
                return;
            }
            String text = opens ? a.opens() ? a.text() : others.get(0).title : k == Action.Kind.INFO ? a.tells() ? a.text() : "Gespeichert." : k == Action.Kind.QUESTION ? a.tells() ? a.text() : "Wirklich fortfahren?" : "";
            studio.edit(null, () -> act(e, new Action(a.check(), k, text)));
        });
    }

    private Doc target(Element e) {
        return Action.of(e).opens() ? studio.window(Action.of(e).text()) : null;
    }

    private Button choice(String text, Supplier<Boolean> on, Runnable r) {
        Button b = wide(button(text, r));
        b.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        b.getStyleClass().add("seg");
        refreshers.add(() -> chosen(b, on.get()));
        return b;
    }

    private void block(Element e) {
        VBox s = section("Eigener Baustein");
        s.getChildren().add(saver("", "Name, etwa Kopfzeile", Blocks::problem, blocks::exists, (n, had) -> {
            blocks.save(n, e, studio.doc());
            studio.say(had ? "Der Baustein „" + n + "“ ist ersetzt. Schon eingefügte bleiben, wie sie sind." : "„" + n + "“ steht jetzt links bei den Bausteinen unter „Eigene“.");
        }));
    }

    private interface Save {
        void as(String name, boolean replaces) throws IOException;
    }

    /** Name und Knopf, mit denen etwas Eigenes in den Datenordner kommt. */
    private Node saver(String label, String prompt, java.util.function.Function<String, String> problem, java.util.function.Predicate<String> exists, Save save) {
        TextField name = new TextField();
        name.setPromptText(prompt);
        name.getStyleClass().add("s-field");
        Button go = button("Speichern", () -> {
            String n = name.getText().trim(), wrong = problem.apply(n);
            if (wrong != null) {
                studio.say(wrong);
                name.requestFocus();
                return;
            }
            try {
                save.as(n, exists.test(n));
                name.clear();
            } catch (IOException x) {
                studio.say("Speichern ging nicht: " + x.getMessage());
            }
        });
        name.textProperty().addListener(o -> go.setText(problem.apply(name.getText().trim()) == null && exists.test(name.getText().trim()) ? "Ersetzen" : "Speichern"));
        name.setOnAction(a -> go.fire());
        go.setMinWidth(USE_PREF_SIZE);
        HBox.setHgrow(name, Priority.ALWAYS);
        Node row = labeled(label, new HBox(4, name, go));
        name.setAccessibleText(prompt);
        if (!label.isEmpty()) styleName = name;
        return row;
    }

    /** Bringt das Feld nach vorn, in dem der jetzige Stil einen Namen bekommt. */
    void nameStyle() {
        studio.select((Element) null);
        body.applyCss();
        layout();
        var at = body.sceneToLocal(styleName.localToScene(styleName.getLayoutBounds()));
        double extra = body.getHeight() - scroll.getViewportBounds().getHeight();
        if (extra > 0) scroll.setVvalue(Math.max(0, Math.min(1, (at.getMinY() - 120) / extra)));
        styleName.requestFocus();
    }

    private void parts(Element e, Catalog.Type t) {
        for (Catalog.Slot s : t.slots()) {
            String part = switch (s.kind()) {
                case TAB -> "Tab";
                case COLUMN -> "TableColumn";
                case MENU -> "Menu";
                case ITEM -> "MenuItem";
                case TITLED -> "TitledPane";
                default -> null;
            };
            if (part == null || e.type.equals("TableColumn")) continue;
            Button b = button(Catalog.get(part).label() + " hinzufügen", () -> studio.edit(null, () -> e.add(s.name(), Catalog.create(part))));
            b.getStyleClass().add("wide");
            body.getChildren().add(b);
        }
    }

    // ---------------------------------------------------------------- Raum

    private void room(Element e, Catalog.Type t) {
        VBox s = section("Raum in " + e.parent.type);
        String p = e.parent.type;
        List<String> size = Catalog.sizeKeys(e);
        if (p.equals("AnchorPane")) s.getChildren().add(anchors(e));
        if (Studio.isFree(e.parent)) {
            s.getChildren().add(pair(number("Von links", () -> e.get("layoutX"), () -> "0", v -> studio.setAttr(e, "layoutX", v)),
                    number("Von oben", () -> e.get("layoutY"), () -> "0", v -> studio.setAttr(e, "layoutY", v))));
        }
        if (p.equals("BorderPane")) {
            s.getChildren().add(segments("Platz", List.of("top", "left", "center", "right", "bottom"), List.of("oben", "links", "Mitte", "rechts", "unten"), () -> e.slot, v -> {
                if (!e.slot.equals(v) && !e.parent.childrenIn(v).isEmpty()) {
                    // Belegte Plätze werden getauscht, damit nichts verschwindet.
                    studio.edit(null, () -> {
                        e.parent.childrenIn(v).get(0).slot = e.slot;
                        e.slot = v;
                    });
                } else studio.edit(null, () -> e.slot = v);
            }));
        }
        if (t != null && t.isRegion() && size.size() == 2) {
            s.getChildren().add(axis(e, true));
            s.getChildren().add(axis(e, false));
        }
        if (size.size() == 2 && t != null && t.isRegion()) {
            s.getChildren().add(pair(number("Breite", () -> e.get("prefWidth"), () -> "Inhalt", v -> studio.setAttr(e, "prefWidth", v)),
                    number("Höhe", () -> e.get("prefHeight"), () -> "Inhalt", v -> studio.setAttr(e, "prefHeight", v))));
            s.getChildren().add(pair(number("Mindestbreite", () -> e.get("minWidth"), () -> "auto", v -> studio.setAttr(e, "minWidth", v)),
                    number("Mindesthöhe", () -> e.get("minHeight"), () -> "auto", v -> studio.setAttr(e, "minHeight", v))));
        }
        if (p.equals("GridPane")) {
            s.getChildren().add(pair(index("Spalte", e, "GridPane.columnIndex"), index("Zeile", e, "GridPane.rowIndex")));
            s.getChildren().add(pair(number("Über Spalten", () -> e.get("GridPane.columnSpan"), () -> "1", v -> studio.setAttr(e, "GridPane.columnSpan", v)),
                    number("Über Zeilen", () -> e.get("GridPane.rowSpan"), () -> "1", v -> studio.setAttr(e, "GridPane.rowSpan", v))));
            s.getChildren().add(segments("In der Zelle", List.of("LEFT", "CENTER", "RIGHT"), List.of("Links", "Mitte", "Rechts"), () -> e.get("GridPane.halignment"), v -> studio.setAttr(e, "GridPane.halignment", v)));
        }
        if (p.equals("StackPane") || p.equals("BorderPane")) s.getChildren().add(nine("Lage", () -> e.get(p + ".alignment"), v -> studio.setAttr(e, p + ".alignment", v)));
        if (Set.of("VBox", "HBox", "BorderPane", "GridPane", "StackPane", "FlowPane", "TilePane").contains(p)) s.getChildren().add(sides("Außenabstand", e, "#margin"));
    }

    /** Nutzer zählen ab 1, FXML ab 0. */
    private Node index(String label, Element e, String key) {
        return number(label, () -> String.valueOf((int) e.num(key, 0) + 1), () -> "1", v -> {
            double n = v.isEmpty() ? 1 : Double.parseDouble(v);
            studio.setAttr(e, key, n <= 1 ? null : String.valueOf((int) n - 1));
        });
    }

    private Node axis(Element e, boolean wide) {
        String p = e.parent.type, size = wide ? "Width" : "Height";
        String grow = switch (p) {
            case "HBox" -> wide ? "HBox.hgrow" : null;
            case "VBox" -> wide ? null : "VBox.vgrow";
            case "GridPane" -> wide ? "GridPane.hgrow" : "GridPane.vgrow";
            default -> null;
        };
        String near = wide ? "AnchorPane.leftAnchor" : "AnchorPane.topAnchor", far = wide ? "AnchorPane.rightAnchor" : "AnchorPane.bottomAnchor";
        boolean anchored = p.equals("AnchorPane");
        boolean canFill = anchored || Set.of("HBox", "VBox", "GridPane", "StackPane", "BorderPane", "TilePane").contains(p);
        List<String> ids = canFill ? List.of("inhalt", "fest", "fuellt") : List.of("inhalt", "fest");
        List<String> names = canFill ? List.of("Inhalt", "Fest", "Füllt") : List.of("Inhalt", "Fest");
        return segments(wide ? "Breite richtet sich nach" : "Höhe richtet sich nach", ids, names, () -> {
            boolean fills = anchored ? e.get(near) != null && e.get(far) != null : "Infinity".equals(e.get("max" + size)) || grow != null && "ALWAYS".equals(e.get(grow));
            return fills ? "fuellt" : e.get("pref" + size) != null ? "fest" : "inhalt";
        }, v -> {
            Node n = studio.rendered().node(e);
            double now = n == null ? 100 : wide ? n.getLayoutBounds().getWidth() : n.getLayoutBounds().getHeight();
            studio.edit(null, () -> {
                e.set("max" + size, null);
                if (grow != null) e.set(grow, null);
                if (anchored && !v.equals("fuellt") && e.get(near) != null) e.set(far, null);
                switch (v) {
                    case "inhalt" -> e.set("pref" + size, null);
                    case "fest" -> e.set("pref" + size, Studio.fmt(Math.round(now)));
                    default -> {
                        if (anchored) {
                            if (e.get(near) == null) e.set(near, "16");
                            if (e.get(far) == null) e.set(far, "16");
                        } else {
                            e.set("max" + size, "Infinity");
                            if (grow != null) e.set(grow, "ALWAYS");
                        }
                    }
                }
            });
        });
    }

    /** Vier Kanten um das Element: Angeklickte Kanten halten ihren Abstand, wenn sich das Fenster ändert. */
    private Node anchors(Element e) {
        GridPane g = new GridPane();
        g.getStyleClass().add("anchors");
        String[][] sides = {{"AnchorPane.topAnchor", "oben", "1", "0"}, {"AnchorPane.leftAnchor", "links", "0", "1"}, {"AnchorPane.rightAnchor", "rechts", "2", "1"}, {"AnchorPane.bottomAnchor", "unten", "1", "2"}};
        for (String[] a : sides) {
            Button b = new Button();
            b.getStyleClass().addAll("s-btn", "seg");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setAccessibleText("Anker " + a[1]);
            refreshers.add(() -> {
                String v = e.get(a[0]);
                b.setText(v == null ? a[1] : a[1] + " " + v);
                chosen(b, v != null);
            });
            b.setOnAction(x -> studio.edit(null, () -> toggleAnchor(e, a[0])));
            GridPane.setFillWidth(b, true);
            GridPane.setHgrow(b, Priority.ALWAYS);
            g.add(b, Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        }
        Label mid = new Label("Anker");
        mid.getStyleClass().add("anchor-mid");
        mid.setMaxWidth(Double.MAX_VALUE);
        g.add(mid, 1, 1);
        return g;
    }

    private void toggleAnchor(Element e, String key) {
        Node n = studio.rendered().node(e);
        if (n == null || !(n.getParent() instanceof javafx.scene.layout.Region p)) return;
        var b = n.getBoundsInParent();
        boolean across = key.contains("left") || key.contains("right");
        if (e.get(key) != null) {
            e.set(key, null);
            // Ohne Anker auf dieser Achse bleibt das Element, wo es gerade steht.
            if (across && e.get("AnchorPane.leftAnchor") == null && e.get("AnchorPane.rightAnchor") == null) e.set("layoutX", Studio.fmt(b.getMinX()));
            if (!across && e.get("AnchorPane.topAnchor") == null && e.get("AnchorPane.bottomAnchor") == null) e.set("layoutY", Studio.fmt(b.getMinY()));
            return;
        }
        double d = switch (key) {
            case "AnchorPane.topAnchor" -> b.getMinY();
            case "AnchorPane.leftAnchor" -> b.getMinX();
            case "AnchorPane.rightAnchor" -> p.getWidth() - b.getMaxX();
            default -> p.getHeight() - b.getMaxY();
        };
        e.set(key, Studio.fmt(Math.round(d)));
        e.set(across ? "layoutX" : "layoutY", null);
    }

    // ---------------------------------------------------------------- Aussehen

    /** Dieselben Felder gelten je nach Wahl für die gewählten Elemente, für alle ihrer Art oder für eine CSS-Klasse. */
    private void look(List<Element> all) {
        Element e = all.get(0);
        VBox s = section(all.size() > 1 ? "Aussehen" : "Gilt für");
        List<String> common = new ArrayList<>(scopes(e));
        all.forEach(x -> common.retainAll(scopes(x)));
        if (!common.contains(scope)) scope = "";
        if (scope.isEmpty()) state = "";
        VBox where = new VBox(2);
        where.getStyleClass().add("choices");
        where.getChildren().add(choice(all.size() > 1 ? "Nur diese Elemente" : "Nur dieses Element", () -> scope.isEmpty(), () -> scope("", "")));
        for (String c : common) where.getChildren().add(choice(name(c), () -> scope.equals(c), () -> scope(c, "")));
        where.setAccessibleText("Aussehen gilt für");
        s.getChildren().add(where);

        boolean control = Catalog.get(e.type) != null && Catalog.get(e.type).pkg().equals("javafx.scene.control");
        if (!scope.isEmpty()) {
            List<String> ids = new ArrayList<>(List.of("", ":hover")), names = new ArrayList<>(List.of("Normal", "Maus darauf"));
            if (Set.of("Button", "Hyperlink", "MenuButton", "SplitMenuButton").contains(e.type)) add(ids, names, ":pressed", "Gedrückt");
            else if (Set.of("CheckBox", "RadioButton", "ToggleButton").contains(e.type)) add(ids, names, ":selected", "Gewählt");
            else if (control && !e.type.equals("Label")) add(ids, names, ":focused", "Im Fokus");
            if (control) add(ids, names, ":disabled", "Gesperrt");
            s.getChildren().add(segments("Zustand", ids, names, () -> state, v -> scope(scope, v)));
            Label own = note("Hier hat das Element eigene Angaben. Sie gehen vor, bis du sie für alle übernimmst.");
            Button share = button("Für alle übernehmen", () -> studio.shared(null, () -> {
                Style.parse(e.get("style")).forEach((k, v) -> sheet().text = Css.set(sheet().text, scope, k, v));
                all.forEach(x -> x.set("style", null));
            }));
            refreshers.add(() -> {
                for (Node n : List.of(own, share)) {
                    n.setVisible(all.stream().anyMatch(x -> x.get("style") != null));
                    n.setManaged(n.isVisible());
                }
            });
            s.getChildren().addAll(own, share);
        }

        boolean region = all.stream().noneMatch(x -> x.type.equals("Text"));
        if (region) {
            s.getChildren().add(color("Hintergrund", get(all, "-fx-background-color"), v -> style(all, "-fx-background-color", v)));
            if (!state.isEmpty()) s.getChildren().add(button(state.equals(":pressed") ? "Deutlich dunkler als normal" : "Etwas dunkler als normal", () -> darker(e)));
        }
        boolean hasText = all.stream().allMatch(x -> Catalog.get(x.type) == null || Catalog.get(x.type).props().stream().anyMatch(p -> p.key().equals("text") || p.key().equals("promptText")));
        if (region && hasText) s.getChildren().add(color("Textfarbe", get(all, "-fx-text-fill"), v -> style(all, "-fx-text-fill", v)));
        if (!region && all.size() == 1 && !scope.isEmpty()) s.getChildren().add(color("Füllung", get(all, "-fx-fill"), v -> style(all, "-fx-fill", v)));
        s.getChildren().add(pair(px("Schriftgröße", all, "-fx-font-size"), check("Fett", () -> "bold".equals(get(all, "-fx-font-weight").get()), v -> style(all, "-fx-font-weight", v ? "bold" : null))));
        if (region) {
            s.getChildren().add(pair(number("Rundung", () -> strip(get(all, "-fx-background-radius").get()), () -> "0", v -> studio.together(() -> {
                style(all, "-fx-background-radius", v);
                style(all, "-fx-border-radius", v);
            })), px("Rahmenstärke", all, "-fx-border-width")));
            s.getChildren().add(color("Rahmenfarbe", get(all, "-fx-border-color"), v -> style(all, "-fx-border-color", v)));
            s.getChildren().add(check("Schatten", () -> get(all, "-fx-effect").get() != null, v -> style(all, "-fx-effect", v ? SHADOW : null)));
        }
        s.getChildren().add(field("CSS-Klassen", () -> same(all, x -> x.get("styleClass")), () -> "etwa haupt-knopf", v -> studio.edit(null, () -> all.forEach(x -> x.set("styleClass", v)))));
    }

    private static void add(List<String> ids, List<String> names, String id, String name) {
        ids.add(id);
        names.add(name);
    }

    private void scope(String selector, String st) {
        scope = selector;
        state = st;
        studio.showState(st);
        rebuild();
    }

    private static String same(List<Element> all, java.util.function.Function<Element, String> f) {
        String v = f.apply(all.get(0));
        return all.stream().allMatch(e -> java.util.Objects.equals(v, f.apply(e))) ? v : null;
    }

    private Supplier<String> get(List<Element> all, String property) {
        return () -> scope.isEmpty() ? same(all, e -> Style.get(e, property)) : Css.get(sheet().text, scope + state, property);
    }

    private void style(List<Element> all, String property, String v) {
        if (!scope.isEmpty()) studio.setShared(scope + state, property, v);
        else studio.edit(all.get(0).uid + property, () -> all.forEach(e -> Style.set(e, property, v)));
    }

    /** Leitet die Farbe für einen Zustand aus der normalen ab. Sehr dunkle Farben werden stattdessen heller. */
    private void darker(Element e) {
        Color c = null;
        try {
            String v = Css.get(sheet().text, scope, "-fx-background-color");
            if (v != null) c = Color.web(v);
        } catch (IllegalArgumentException x) {
            // Verläufe und Farbnamen aus der Vorlage: Es zählt, was gerade zu sehen ist.
        }
        if (c == null && studio.rendered().node(e) instanceof javafx.scene.layout.Region r && r.getBackground() != null && !r.getBackground().getFills().isEmpty()) {
            var fills = r.getBackground().getFills();
            if (fills.get(fills.size() - 1).getFill() instanceof Color shown) c = shown;
            else c = Color.web("#ececec");
        }
        if (c == null || c.getOpacity() == 0) c = Color.WHITE;
        double by = state.equals(":pressed") ? 0.24 : 0.12;
        Color to = c.getBrightness() < 0.3 ? c.interpolate(Color.WHITE, by) : c.interpolate(Color.BLACK, by);
        studio.setShared(scope + state, "-fx-background-color", hex(to));
    }

    private static String hex(Color c) {
        String hex = String.format("#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
        return c.getOpacity() < 1 ? hex + String.format("%02x", Math.round(c.getOpacity() * 255)) : hex;
    }

    private static String strip(String v) {
        return v == null ? null : v.replaceAll("px", "").trim();
    }

    private Node px(String label, List<Element> all, String property) {
        return number(label, () -> strip(get(all, property).get()), () -> "auto", v -> style(all, property, v.isEmpty() ? null : v + "px"));
    }

    // ---------------------------------------------------------------- Alle Attribute

    private void attributes(Element e) {
        VBox s = section("Alle Attribute");
        VBox list = new VBox(4);
        s.getChildren().add(list);
        String[] shown = {null};
        List<Runnable> own = new ArrayList<>();
        refreshers.add(() -> {
            List<String> keys = e.attrs.keySet().stream().filter(k -> !k.startsWith("#") && !k.equals("fx:id")).toList();
            if (!keys.toString().equals(shown[0])) {
                shown[0] = keys.toString();
                list.getChildren().clear();
                own.clear();
                List<Runnable> outer = refreshers;
                refreshers = own;
                for (String k : keys) list.getChildren().add(field(k, () -> e.get(k), () -> "", v -> studio.setAttr(e, k, v), false));
                refreshers = outer;
            }
            own.forEach(Runnable::run);
        });
        TextField name = new TextField(), value = new TextField();
        name.setPromptText("Name");
        value.setPromptText("Wert");
        name.setAccessibleText("Name des neuen Attributs");
        value.setAccessibleText("Wert des neuen Attributs");
        for (TextField f : List.of(name, value)) f.getStyleClass().addAll("s-field", "mono");
        Button add = button("Setzen", () -> {
            String k = name.getText().trim();
            if (!k.matches("[A-Za-z][\\w.]*") || value.getText().isEmpty()) {
                studio.say("Ein Attribut braucht einen Namen wie „opacity“ und einen Wert.");
                return;
            }
            if (studio.edit(null, () -> e.set(k, value.getText()))) {
                name.clear();
                value.clear();
            }
        });
        add.setMinWidth(USE_PREF_SIZE);
        value.setOnAction(a -> add.fire());
        HBox row = new HBox(4, name, value, add);
        HBox.setHgrow(value, Priority.ALWAYS);
        name.setPrefWidth(92);
        value.setPrefWidth(80);
        s.getChildren().add(row);
    }

    // ---------------------------------------------------------------- Bausteine der Oberfläche

    private void title(String big, String small) {
        Label a = new Label(big), b = new Label(small);
        a.getStyleClass().add("big");
        a.setWrapText(true);
        b.getStyleClass().add("small-mono");
        b.setWrapText(true);
        body.getChildren().add(new VBox(a, b));
    }

    private VBox section(String name) {
        Label l = new Label(name);
        l.getStyleClass().add("section-head");
        VBox v = new VBox(l);
        v.getStyleClass().add("section");
        body.getChildren().add(v);
        return v;
    }

    static Button button(String text, Runnable r) {
        Button b = new Button(text);
        b.getStyleClass().add("s-btn");
        b.setOnAction(e -> r.run());
        return b;
    }

    private static void chosen(Node n, boolean on) {
        n.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("chosen"), on);
    }

    private Node prop(Element e, Catalog.Prop p) {
        String k = p.key();
        return switch (p.editor()) {
            case BOOL -> bool(e, k, p.label());
            case NUMBER -> number(p.label(), () -> e.get(k), () -> actual(e, k), v -> studio.setAttr(e, k, v));
            case COLOR -> color(p.label(), () -> e.get(k), v -> studio.setAttr(e, k, v));
            case ICON -> symbol(e);
            case LONG -> k.equals("#data") ? data(e, p) : area(p.label(), () -> k.equals("text") ? FxmlWriter.plain(e.get(k)) : e.get(k), v -> studio.setAttr(e, k, k.equals("text") ? keep(e.get(k), v) : v));
            case CHOICE -> p.options() == Catalog.POSITIONS ? nine(p.label(), () -> e.get(k), v -> studio.setAttr(e, k, v))
                    : segments(p.label(), p.options(), p.options().stream().map(o -> WORDS.getOrDefault(o, o)).toList(), () -> e.get(k) == null ? actual(e, k) : e.get(k), v -> studio.setAttr(e, k, v));
            case TEXT -> {
                boolean words = k.equals("text") || k.equals("promptText");
                Node f = field(p.label(), () -> words ? FxmlWriter.plain(e.get(k)) : e.get(k), () -> "", v -> studio.setAttr(e, k, words ? keep(e.get(k), v) : v), words);
                yield k.equals("#image") ? new VBox(4, f, button("Bild wählen", () -> pick("Bilder", List.of("*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"), v -> studio.setAttr(e, k, v)))) : f;
            }
        };
    }

    private Node data(Element e, Catalog.Prop p) {
        Label wrong = note("");
        refreshers.add(() -> {
            List<String> bad = Charts.problems(e.type, e.get("#data"));
            wrong.setText(bad.isEmpty() ? "" : "Ohne Namen oder Zahl, deshalb nicht im Diagramm: " + String.join(", ", bad));
            wrong.setVisible(!bad.isEmpty());
            wrong.setManaged(!bad.isEmpty());
        });
        VBox v = new VBox(4, area(p.label(), () -> e.get("#data"), x -> studio.setAttr(e, "#data", x)), wrong);
        if (e.type.equals("PieChart")) v.getChildren().add(note("Im fertigen Programm setzt der Controller diese Werte, weil FXML sie nicht aufnehmen kann. Der Export schreibt ihn passend."));
        return v;
    }

    /** Auswahl eines Symbols; die Liste klappt erst bei Bedarf auf. */
    private Node symbol(Element e) {
        Button open = button("Symbol wählen", () -> { }), away = button("", () -> studio.edit(null, () -> e.set("#icon", null).set("#iconSize", null).set("contentDisplay", null)));
        open.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(wide(open), Priority.ALWAYS);
        away.setGraphic(new Icon("x"));
        away.getStyleClass().add("tool");
        away.setAccessibleText("Symbol entfernen");
        TextField search = new TextField();
        search.getStyleClass().add("s-field");
        search.setPromptText("Symbol suchen");
        search.setAccessibleText("Symbol suchen");
        FlowPane grid = new FlowPane(2, 2);
        ScrollPane list = new ScrollPane(grid);
        list.getStyleClass().add("s-scroll");
        list.setFitToWidth(true);
        list.setPrefHeight(190);
        list.setMinHeight(190);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox picker = new VBox(6, search, list);
        picker.setVisible(false);
        picker.setManaged(false);
        Runnable fill = () -> {
            grid.getChildren().clear();
            for (Symbols.Symbol s : Symbols.find(search.getText())) {
                Button b = button("", () -> {
                    studio.setAttr(e, "#icon", s.name());
                    picker.setVisible(false);
                    picker.setManaged(false);
                });
                b.setGraphic(Icon.of(s));
                b.getStyleClass().addAll("tool", "symbol-tile");
                b.setAccessibleText("Symbol " + s.label());
                b.setTooltip(new javafx.scene.control.Tooltip(s.label()));
                chosen(b, s.name().equals(e.get("#icon")));
                grid.getChildren().add(b);
            }
            if (grid.getChildren().isEmpty()) grid.getChildren().add(note("Kein Symbol gefunden."));
        };
        search.textProperty().addListener(o -> fill.run());
        search.setOnAction(a -> {
            if (grid.getChildren().get(0) instanceof Button b) b.fire();
        });
        open.setOnAction(a -> {
            boolean on = !picker.isVisible();
            picker.setVisible(on);
            picker.setManaged(on);
            if (!on) return;
            fill.run();
            search.requestFocus();
        });
        VBox more = new VBox(9, number("Symbolgröße", () -> e.get("#iconSize"), () -> String.valueOf(Symbols.SIZE), v -> studio.setAttr(e, "#iconSize", v)));
        if (Catalog.kindOf(e) == Catalog.Kind.NODE) {
            List<String> sides = List.of("LEFT", "RIGHT", "TOP");
            more.getChildren().add(segments("Symbol steht", sides, sides.stream().map(WORDS::get).toList(), () -> e.get("contentDisplay") == null ? "LEFT" : e.get("contentDisplay"),
                    v -> studio.setAttr(e, "contentDisplay", v.equals("LEFT") ? null : v)));
        }
        refreshers.add(() -> {
            Symbols.Symbol s = Symbols.get(e.get("#icon"));
            open.setText(s == null ? "Symbol wählen" : s.label());
            open.setGraphic(s == null ? null : Icon.of(s));
            for (Node n : List.of(away, more)) {
                n.setVisible(s != null);
                n.setManaged(s != null);
            }
        });
        return new VBox(8, labeled("Symbol", new HBox(4, open, away)), picker, more);
    }

    /** Ein vorhandener Schlüssel wie %titel bleibt beim Bearbeiten ein Schlüssel, neuer Text bleibt Text. */
    private static String keep(String old, String typed) {
        boolean key = old != null && old.startsWith("%") && typed.startsWith("%");
        return key ? typed : FxmlWriter.literal(typed);
    }

    /** Der Wert, den JavaFX ohne Angabe verwendet. */
    private String actual(Element e, String key) {
        Object o = studio.rendered().object(e);
        if (o == null || key.startsWith("#")) return "";
        String cap = Character.toUpperCase(key.charAt(0)) + key.substring(1);
        for (String prefix : List.of("get", "is")) {
            try {
                Method m = o.getClass().getMethod(prefix + cap);
                Object v = m.invoke(o);
                return v instanceof Double d ? Studio.fmt(d) : String.valueOf(v);
            } catch (ReflectiveOperationException ignored) {
                // die andere Schreibweise versuchen
            }
        }
        return "";
    }

    private Node labeled(String label, Node control) {
        if (label.isEmpty()) return control;
        Label l = new Label(label);
        l.getStyleClass().add("field-label");
        l.setLabelFor(control);
        l.setWrapText(true);
        control.setAccessibleText(label);
        VBox v = new VBox(l, control);
        v.getStyleClass().add("field");
        return v;
    }

    private static Node pair(Node a, Node b) {
        HBox h = new HBox(8, a, b);
        h.setAlignment(javafx.geometry.Pos.BOTTOM_LEFT);
        for (Node n : List.of(a, b)) {
            HBox.setHgrow(n, Priority.ALWAYS);
            if (n instanceof javafx.scene.layout.Region r) {
                r.setPrefWidth(100);
                r.setMaxWidth(Double.MAX_VALUE);
            }
        }
        return h;
    }

    private Node field(String label, Supplier<String> get, Supplier<String> hint, Consumer<String> set) {
        return field(label, get, hint, set, false);
    }

    private Node field(String label, Supplier<String> get, Supplier<String> hint, Consumer<String> set, boolean live) {
        TextField f = new TextField();
        f.getStyleClass().add("s-field");
        if (!live) f.getStyleClass().add("mono");
        commit(f, get, hint, set, live);
        return labeled(label, f);
    }

    private void commit(TextField f, Supplier<String> get, Supplier<String> hint, Consumer<String> set, boolean live) {
        refreshers.add(() -> {
            String v = get.get() == null ? "" : get.get();
            f.setPromptText(hint.get());
            if (!f.isFocused() && !f.getText().equals(v)) f.setText(v);
        });
        Runnable apply = () -> {
            if (refreshing || f.getText().equals(get.get() == null ? "" : get.get())) return;
            set.accept(live ? f.getText() : f.getText().trim());
        };
        if (live) f.textProperty().addListener(o -> apply.run());
        f.setOnAction(a -> {
            apply.run();
            f.setText(get.get() == null ? "" : get.get());
        });
        f.focusedProperty().addListener((o, was, is) -> {
            if (is) return;
            apply.run();
            // Abgelehnte Eingaben sollen nicht stehen bleiben, als wären sie übernommen.
            f.setText(get.get() == null ? "" : get.get());
        });
    }

    private Node number(String label, Supplier<String> get, Supplier<String> hint, Consumer<String> set) {
        TextField f = new TextField();
        f.getStyleClass().addAll("s-field", "mono");
        Consumer<String> checked = v -> {
            String n = v.replace(',', '.');
            try {
                if (!n.isEmpty() && !Double.isFinite(Double.parseDouble(n))) throw new NumberFormatException();
            } catch (NumberFormatException x) {
                studio.say("„" + v + "“ ist keine Zahl.");
                return;
            }
            set.accept(n);
        };
        commit(f, get, hint, checked, false);
        f.setOnKeyPressed(k -> {
            int dir = k.getCode() == KeyCode.UP ? 1 : k.getCode() == KeyCode.DOWN ? -1 : 0;
            if (dir == 0) return;
            k.consume();
            double base;
            try {
                base = Double.parseDouble(f.getText().isBlank() ? f.getPromptText() : f.getText().replace(',', '.'));
            } catch (NumberFormatException x) {
                base = 0;
            }
            f.setText(Studio.fmt(base + dir * (k.isShiftDown() ? 10 : 1)));
            checked.accept(f.getText());
        });
        return labeled(label, f);
    }

    private Node area(String label, Supplier<String> get, Consumer<String> set) {
        TextArea a = new TextArea();
        a.setPrefRowCount(4);
        a.setWrapText(true);
        a.getStyleClass().add("s-area");
        refreshers.add(() -> {
            String v = get.get() == null ? "" : get.get();
            if (!a.isFocused() && !a.getText().equals(v)) a.setText(v);
        });
        a.textProperty().addListener(o -> {
            if (!refreshing && !a.getText().equals(get.get() == null ? "" : get.get())) set.accept(a.getText());
        });
        return labeled(label, a);
    }

    private Node bool(Element e, String key, String label) {
        return check(label, () -> Boolean.parseBoolean(e.get(key) == null ? actual(e, key) : e.get(key)), v -> studio.setAttr(e, key, String.valueOf(v)));
    }

    private Node check(String label, Supplier<Boolean> get, Consumer<Boolean> set) {
        CheckBox c = new CheckBox(label);
        c.getStyleClass().add("s-check");
        c.setWrapText(true);
        refreshers.add(() -> c.setSelected(get.get()));
        c.setOnAction(a -> set.accept(c.isSelected()));
        return c;
    }

    private Node color(String label, Supplier<String> get, Consumer<String> set) {
        TextField f = new TextField();
        f.getStyleClass().addAll("s-field", "mono");
        commit(f, get, () -> "auto", v -> {
            // Verläufe und benannte Farben aus CSS sind erlaubt, Tippfehler bei Hexwerten nicht.
            if (v.startsWith("#") && !v.matches("#([0-9a-fA-F]{3,4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) {
                studio.say("„" + v + "“ ist keine Farbe. Erwartet wird etwas wie #c8643c.");
                return;
            }
            set.accept(v);
        }, false);
        ColorPicker p = new ColorPicker();
        p.getStyleClass().addAll("button", "s-color");
        p.setAccessibleText(label + " wählen");
        refreshers.add(() -> {
            try {
                p.setValue(get.get() == null ? Color.TRANSPARENT : Color.web(get.get()));
            } catch (IllegalArgumentException x) {
                p.setValue(Color.TRANSPARENT);
            }
        });
        p.setOnAction(a -> {
            set.accept(hex(p.getValue()));
        });
        HBox h = new HBox(4, p, f);
        HBox.setHgrow(f, Priority.ALWAYS);
        return labeled(label, h);
    }

    private Node segments(String label, List<String> ids, List<String> names, Supplier<String> get, Consumer<String> set) {
        // Lange Namen bekommen zwei Reihen, sonst blieben nur Auslassungspunkte.
        boolean rows = ids.size() == 4 && String.join("", names).length() > 24;
        GridPane h = new GridPane();
        h.getStyleClass().add("segments");
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            Button b = button(names.get(i), () -> set.accept(id));
            b.getStyleClass().add("seg");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setMinWidth(0);
            GridPane.setHgrow(b, Priority.ALWAYS);
            refreshers.add(() -> chosen(b, id.equals(get.get())));
            h.add(b, rows ? i % 2 : i, rows ? i / 2 : 0);
        }
        return labeled(label, h);
    }

    private Node nine(String label, Supplier<String> get, Consumer<String> set) {
        GridPane g = new GridPane();
        g.getStyleClass().add("nine");
        String[] words = {"oben links", "oben Mitte", "oben rechts", "Mitte links", "Mitte", "Mitte rechts", "unten links", "unten Mitte", "unten rechts"};
        for (int i = 0; i < 9; i++) {
            String id = Catalog.POSITIONS.get(i);
            Button b = button("", () -> set.accept(id.equals(get.get()) ? null : id));
            b.getStyleClass().add("spot");
            b.setAccessibleText(label + " " + words[i]);
            refreshers.add(() -> chosen(b, id.equals(get.get())));
            g.add(b, i % 3, i / 3);
        }
        return labeled(label, g);
    }

    private Node sides(String label, Element e, String key) {
        HBox h = new HBox(4);
        String[] names = {"oben", "rechts", "unten", "links"};
        for (int i = 0; i < 4; i++) {
            int side = i;
            Node n = number(names[i], () -> e.get(key) == null ? null : e.get(key).split(" ")[side], () -> "0", v -> studio.edit(e.uid + key + side, () -> {
                String[] four = e.get(key) == null ? new String[] {"0", "0", "0", "0"} : e.get(key).split(" ");
                four[side] = v.isEmpty() ? "0" : v;
                String all = String.join(" ", four);
                e.set(key, all.equals("0 0 0 0") ? null : all);
            }));
            HBox.setHgrow(n, Priority.ALWAYS);
            h.getChildren().add(n);
        }
        return labeled(label, h);
    }

    private void pick(String what, List<String> patterns, Consumer<String> use) {
        FileChooser c = new FileChooser();
        c.getExtensionFilters().add(new FileChooser.ExtensionFilter(what, patterns));
        Path file = studio.doc().file;
        if (file != null) c.setInitialDirectory(file.getParent().toFile());
        File f = c.showOpenDialog(getScene().getWindow());
        if (f == null) return;
        Path dir = file == null ? null : file.getParent();
        if (dir != null && f.toPath().toAbsolutePath().startsWith(dir)) {
            use.accept("@" + dir.toUri().relativize(f.toURI()).getRawPath());
        } else {
            use.accept(f.toURI().toString());
            studio.say("Die Datei liegt außerhalb des FXML-Ordners. Der Verweis gilt deshalb nur auf diesem Rechner.");
        }
    }
}
