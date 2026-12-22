package designer.ui;

import designer.Studio;
import designer.model.Catalog;
import designer.model.ControllerWriter;
import designer.model.Element;
import designer.model.FxmlWriter;
import designer.model.Style;
import java.io.File;
import java.lang.reflect.Method;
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

    private final Studio studio;
    private final Canvas canvas;
    private final Consumer<String> groundChanger;
    private final VBox body = new VBox();
    private final ScrollPane scroll = new ScrollPane(body);
    /** Neue Felder melden sich hier an; für die Attributliste zeigt die Variable kurz auf deren eigene Liste. */
    private List<Runnable> refreshers = new ArrayList<>();
    private boolean refreshing;
    private String structureKey = "";

    public Inspector(Studio studio, Canvas canvas, Consumer<String> groundChanger) {
        this.studio = studio;
        this.canvas = canvas;
        this.groundChanger = groundChanger;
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
        Element e = studio.selected();
        return e == null ? "doc" + System.identityHashCode(studio.doc()) : e.uid + "/" + (e.parent == null ? "" : e.parent.uid + e.parent.type) + System.identityHashCode(e);
    }

    private void refresh() {
        refreshing = true;
        refreshers.forEach(Runnable::run);
        refreshing = false;
    }

    private void rebuild() {
        structureKey = key();
        refreshers.clear();
        body.getChildren().clear();
        scroll.setVvalue(0);
        Element e = studio.selected();
        if (e == null) document();
        else element(e);
        refresh();
    }

    // ---------------------------------------------------------------- Dokument

    private void document() {
        title("Fenster", studio.doc().name());
        VBox size = section("Startgröße");
        Element root = studio.doc().root;
        size.getChildren().add(pair(number("Breite", () -> root.get("prefWidth"), () -> "960", v -> startSize("prefWidth", v, canvas.testWidthProperty())),
                number("Höhe", () -> root.get("prefHeight"), () -> "640", v -> startSize("prefHeight", v, canvas.testHeightProperty()))));
        VBox code = section("Verbindung zum Code");
        code.getChildren().add(field("Controller-Klasse", () -> studio.doc().controller, () -> "etwa app.HauptController", v -> {
            if (!v.isEmpty() && !javax.lang.model.SourceVersion.isName(v)) {
                studio.say("„" + v + "“ ist kein gültiger Klassenname.");
                return;
            }
            studio.edit(null, () -> studio.doc().controller = v.isEmpty() ? null : v);
        }));
        code.getChildren().add(button("Controller-Gerüst kopieren", () -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(ControllerWriter.write(studio.doc()));
            Clipboard.getSystemClipboard().setContent(c);
            studio.say("Die Java-Klasse liegt in der Zwischenablage.");
        }));
        code.getChildren().add(field("CSS-Datei", () -> root.get("stylesheets"), () -> "keine", v -> studio.setAttr(root, "stylesheets", v)));
        code.getChildren().add(button("CSS-Datei wählen", () -> pick("CSS-Dateien", List.of("*.css"), p -> studio.setAttr(root, "stylesheets", p))));
        VBox look = section("Arbeitsfläche");
        FlowPane inks = new FlowPane(6, 6);
        for (String g : List.of("Ziegel", "Moos", "Umbra")) {
            Button b = button(g, () -> groundChanger.accept(g));
            b.getStyleClass().add("ink-" + g.toLowerCase(java.util.Locale.ROOT));
            inks.getChildren().add(b);
        }
        look.getChildren().add(inks);
        VBox keys = section("Tasten");
        GridPane g = new GridPane();
        g.getStyleClass().add("keys");
        String[][] k = {{"Strg K", "Baustein suchen"}, {"Entf", "Löschen"}, {"Strg D", "Verdoppeln"}, {"Pfeile", "Verschieben"}, {"Esc", "Behälter wählen"},
                {"Umschalt", "Beim Ziehen umhängen"}, {"Strg", "Beim Ziehen nicht einrasten"}, {"F5", "Vorschau"}};
        for (int i = 0; i < k.length; i++) {
            Label a = new Label(k[i][0]);
            a.getStyleClass().add("key");
            g.addRow(i, a, new Label(k[i][1]));
        }
        keys.getChildren().add(g);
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
        if (t == null || t.isRegion() || e.type.equals("Text")) look(e, t);

        VBox behave = section("Verhalten");
        if (ACTIONS.contains(e.type)) {
            behave.getChildren().add(field("Methode beim Auslösen", () -> e.get("onAction") == null ? null : e.get("onAction").replaceFirst("^#", ""), () -> "etwa speichern", v -> {
                if (!v.isEmpty() && !javax.lang.model.SourceVersion.isIdentifier(v)) {
                    studio.say("„" + v + "“ geht nicht als Methodenname.");
                    return;
                }
                studio.setAttr(e, "onAction", v.isEmpty() ? null : "#" + v);
            }));
        }
        behave.getChildren().add(bool(e, "disable", "Gesperrt"));
        if (Catalog.kindOf(e) == Catalog.Kind.NODE) {
            behave.getChildren().add(bool(e, "visible", "Sichtbar"));
        }
        if (Catalog.kindOf(e) != Catalog.Kind.COLUMN || t != null) {
            behave.getChildren().add(field("CSS-Klassen", () -> e.get("styleClass"), () -> "etwa haupt-knopf", v -> studio.setAttr(e, "styleClass", v)));
        }
        attributes(e);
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

    private void look(Element e, Catalog.Type t) {
        VBox s = section("Aussehen");
        boolean region = !e.type.equals("Text");
        if (region) s.getChildren().add(color("Hintergrund", () -> Style.get(e, "-fx-background-color"), v -> style(e, "-fx-background-color", v)));
        boolean hasText = t == null || t.props().stream().anyMatch(p -> p.key().equals("text") || p.key().equals("promptText"));
        if (region && hasText) s.getChildren().add(color("Textfarbe", () -> Style.get(e, "-fx-text-fill"), v -> style(e, "-fx-text-fill", v)));
        s.getChildren().add(pair(px("Schriftgröße", e, "-fx-font-size"), check("Fett", () -> "bold".equals(Style.get(e, "-fx-font-weight")), v -> style(e, "-fx-font-weight", v ? "bold" : null))));
        if (!region) return;
        s.getChildren().add(pair(number("Rundung", () -> strip(Style.get(e, "-fx-background-radius")), () -> "0", v -> studio.edit(e.uid + "radius", () -> {
            Style.set(e, "-fx-background-radius", v);
            Style.set(e, "-fx-border-radius", v);
        })), px("Rahmenstärke", e, "-fx-border-width")));
        s.getChildren().add(color("Rahmenfarbe", () -> Style.get(e, "-fx-border-color"), v -> style(e, "-fx-border-color", v)));
        s.getChildren().add(check("Schatten", () -> Style.get(e, "-fx-effect") != null, v -> style(e, "-fx-effect", v ? SHADOW : null)));
    }

    private void style(Element e, String property, String v) {
        studio.edit(e.uid + property, () -> Style.set(e, property, v));
    }

    private static String strip(String v) {
        return v == null ? null : v.replaceAll("px", "").trim();
    }

    private Node px(String label, Element e, String property) {
        return number(label, () -> strip(Style.get(e, property)), () -> "auto", v -> style(e, property, v.isEmpty() ? null : v + "px"));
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
            case LONG -> area(p.label(), () -> k.equals("text") ? FxmlWriter.plain(e.get(k)) : e.get(k), v -> studio.setAttr(e, k, k.equals("text") ? keep(e.get(k), v) : v));
            case CHOICE -> p.options() == Catalog.POSITIONS ? nine(p.label(), () -> e.get(k), v -> studio.setAttr(e, k, v))
                    : segments(p.label(), p.options(), p.options().stream().map(o -> WORDS.getOrDefault(o, o)).toList(), () -> e.get(k) == null ? actual(e, k) : e.get(k), v -> studio.setAttr(e, k, v));
            case TEXT -> {
                boolean words = k.equals("text") || k.equals("promptText");
                Node f = field(p.label(), () -> words ? FxmlWriter.plain(e.get(k)) : e.get(k), () -> "", v -> studio.setAttr(e, k, words ? keep(e.get(k), v) : v), words);
                yield k.equals("#image") ? new VBox(4, f, button("Bild wählen", () -> pick("Bilder", List.of("*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"), v -> studio.setAttr(e, k, v)))) : f;
            }
        };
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
        commit(f, get, () -> "wie Vorlage", v -> {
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
            Color c = p.getValue();
            String hex = String.format("#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
            set.accept(c.getOpacity() < 1 ? hex + String.format("%02x", Math.round(c.getOpacity() * 255)) : hex);
        });
        HBox h = new HBox(4, p, f);
        HBox.setHgrow(f, Priority.ALWAYS);
        return labeled(label, h);
    }

    private Node segments(String label, List<String> ids, List<String> names, Supplier<String> get, Consumer<String> set) {
        HBox h = new HBox();
        h.getStyleClass().add("segments");
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            Button b = button(names.get(i), () -> set.accept(id));
            b.getStyleClass().add("seg");
            b.setMaxWidth(Double.MAX_VALUE);
            b.setMinWidth(0);
            HBox.setHgrow(b, Priority.ALWAYS);
            refreshers.add(() -> chosen(b, id.equals(get.get())));
            h.getChildren().add(b);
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
