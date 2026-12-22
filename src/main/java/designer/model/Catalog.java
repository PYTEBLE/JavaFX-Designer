package designer.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Alle Bausteine, die der Editor kennt, mit Plätzen für Kinder und bearbeitbaren Eigenschaften. */
public final class Catalog {
    public enum Kind { NODE, TITLED, TAB, MENU, ITEM, COLUMN }

    public enum Group {
        LAYOUT("Anordnen"), INPUT("Eingeben"), SHOW("Zeigen"), DATA("Auflisten"), CHART("Diagramme"), MENU("Menü"), SHAPE("Formen"), PART("Teile");

        public final String label;

        Group(String label) {
            this.label = label;
        }
    }

    public enum Editor { TEXT, LONG, NUMBER, BOOL, CHOICE, COLOR, ICON }

    public record Slot(String name, Kind kind, boolean many) {}

    public record Prop(String key, String label, Editor editor, List<String> options) {}

    public record Type(String name, String pkg, String label, Group group, Kind kind, List<Slot> slots, List<Prop> props,
                       Map<String, String> defaults) {
        public boolean isContainer() {
            return !slots.isEmpty();
        }

        public boolean isShape() {
            return pkg.equals("javafx.scene.shape");
        }

        public boolean isRegion() {
            return kind == Kind.NODE && !isShape() && !name.equals("Text") && !name.equals("ImageView") && !name.equals("Group")
                    || kind == Kind.TITLED;
        }

        public Slot slot(String name) {
            return slots.stream().filter(s -> s.name.equals(name)).findFirst().orElse(null);
        }
    }

    public static final List<String> POSITIONS = List.of("TOP_LEFT", "TOP_CENTER", "TOP_RIGHT",
            "CENTER_LEFT", "CENTER", "CENTER_RIGHT", "BOTTOM_LEFT", "BOTTOM_CENTER", "BOTTOM_RIGHT");

    private static final Map<String, Type> TYPES = new LinkedHashMap<>();
    private static final String L = "javafx.scene.layout", C = "javafx.scene.control", S = "javafx.scene.shape";

    private static final Slot CHILDREN = new Slot("children", Kind.NODE, true);

    static {
        Prop spacing = num("spacing", "Abstand"), hgap = num("hgap", "Abstand quer"), vgap = num("vgap", "Abstand hoch");
        Prop align = choice("alignment", "Ausrichtung", POSITIONS);
        Prop text = text("text", "Text"), prompt = text("promptText", "Platzhalter");
        Prop wrap = bool("wrapText", "Umbrechen"), editable = bool("editable", "Bearbeitbar");
        Prop items = new Prop("#items", "Einträge, je Zeile einer", Editor.LONG, List.of());
        Prop orientation = choice("orientation", "Richtung", List.of("HORIZONTAL", "VERTICAL"));
        Prop group = text("#group", "Gruppe");
        Prop selected = bool("selected", "Ausgewählt");
        Prop fill = new Prop("fill", "Füllung", Editor.COLOR, List.of()), stroke = new Prop("stroke", "Kontur", Editor.COLOR, List.of());
        Prop icon = new Prop("#icon", "Symbol", Editor.ICON, List.of());
        Prop strokeW = num("strokeWidth", "Konturstärke");
        Map<String, String> box = Map.of("prefWidth", "220", "prefHeight", "120");

        add("VBox", L, "Untereinander", Group.LAYOUT, List.of(CHILDREN), List.of(spacing, align, bool("fillWidth", "Kinder auf volle Breite")), with(box, "spacing", "12"));
        add("HBox", L, "Nebeneinander", Group.LAYOUT, List.of(CHILDREN), List.of(spacing, align, bool("fillHeight", "Kinder auf volle Höhe")), with(box, "spacing", "12", "prefHeight", "60"));
        add("BorderPane", L, "Rand und Mitte", Group.LAYOUT, List.of(one("top"), one("left"), one("center"), one("right"), one("bottom")), List.of(), with(box, "prefWidth", "320", "prefHeight", "200"));
        add("GridPane", L, "Raster", Group.LAYOUT, List.of(CHILDREN), List.of(hgap, vgap, align,
                text("#cols", "Spalten: auto, 120, 30%, füllt"), text("#rows", "Zeilen: auto, 40, 30%, füllt"),
                bool("gridLinesVisible", "Rasterlinien")), with(box, "hgap", "12", "vgap", "12", "#cols", "auto, füllt", "#rows", "auto, auto"));
        add("AnchorPane", L, "Frei mit Ankern", Group.LAYOUT, List.of(CHILDREN), List.of(), box);
        add("StackPane", L, "Übereinander", Group.LAYOUT, List.of(CHILDREN), List.of(align), box);
        add("FlowPane", L, "Fließend", Group.LAYOUT, List.of(CHILDREN), List.of(hgap, vgap, align, orientation), with(box, "hgap", "8", "vgap", "8"));
        add("TilePane", L, "Kacheln", Group.LAYOUT, List.of(CHILDREN), List.of(hgap, vgap, align, orientation, num("prefColumns", "Spalten")), with(box, "hgap", "8", "vgap", "8"));
        add("Pane", L, "Frei", Group.LAYOUT, List.of(CHILDREN), List.of(), box);
        add("ScrollPane", C, "Rollbereich", Group.LAYOUT, List.of(one("content")), List.of(bool("fitToWidth", "Inhalt so breit wie Bereich"), bool("fitToHeight", "Inhalt so hoch wie Bereich"),
                choice("hbarPolicy", "Leiste quer", List.of("AS_NEEDED", "ALWAYS", "NEVER")), choice("vbarPolicy", "Leiste hoch", List.of("AS_NEEDED", "ALWAYS", "NEVER"))), with(box, "fitToWidth", "true"));
        add("SplitPane", C, "Teilbar", Group.LAYOUT, List.of(new Slot("items", Kind.NODE, true)), List.of(orientation, text("dividerPositions", "Teiler, etwa 0.3")), with(box, "dividerPositions", "0.4"));
        add("TabPane", C, "Reiter", Group.LAYOUT, List.of(new Slot("tabs", Kind.TAB, true)), List.of(choice("side", "Seite", List.of("TOP", "BOTTOM", "LEFT", "RIGHT")),
                choice("tabClosingPolicy", "Schließen", List.of("UNAVAILABLE", "SELECTED_TAB", "ALL_TABS"))), with(box, "tabClosingPolicy", "UNAVAILABLE", "prefWidth", "320", "prefHeight", "200"));
        add("TitledPane", C, "Aufklappbar", Kind.TITLED, Group.LAYOUT, List.of(one("content")), List.of(text, bool("collapsible", "Zuklappbar"), bool("expanded", "Aufgeklappt")), with(box, "text", "Abschnitt"));
        add("Accordion", C, "Akkordeon", Group.LAYOUT, List.of(new Slot("panes", Kind.TITLED, true)), List.of(), box);
        add("ToolBar", C, "Werkzeugleiste", Group.LAYOUT, List.of(new Slot("items", Kind.NODE, true)), List.of(orientation), Map.of());
        add("ButtonBar", C, "Knopfleiste", Group.LAYOUT, List.of(new Slot("buttons", Kind.NODE, true)), List.of(num("buttonMinWidth", "Mindestbreite Knöpfe")), Map.of("prefWidth", "260", "prefHeight", "40"));
        add("Region", L, "Zwischenraum", Group.LAYOUT, List.of(), List.of(), Map.of("prefWidth", "40", "prefHeight", "24"));
        add("Group", "javafx.scene", "Gruppe", Group.LAYOUT, List.of(CHILDREN), List.of(), Map.of());

        add("Button", C, "Knopf", Group.INPUT, List.of(), List.of(text, icon, align, wrap, bool("defaultButton", "Enter löst aus"), bool("cancelButton", "Escape löst aus")), Map.of("text", "Knopf"));
        add("TextField", C, "Textfeld", Group.INPUT, List.of(), List.of(text, prompt, align, editable), Map.of("promptText", "Eingabe"));
        add("PasswordField", C, "Passwort", Group.INPUT, List.of(), List.of(prompt, align), Map.of("promptText", "Passwort"));
        add("TextArea", C, "Mehrzeilig", Group.INPUT, List.of(), List.of(new Prop("text", "Text", Editor.LONG, List.of()), prompt, wrap, editable), Map.of("prefWidth", "220", "prefHeight", "90", "wrapText", "true"));
        add("CheckBox", C, "Häkchen", Group.INPUT, List.of(), List.of(text, selected, bool("allowIndeterminate", "Dritter Zustand")), Map.of("text", "Auswahl"));
        add("RadioButton", C, "Entweder-oder", Group.INPUT, List.of(), List.of(text, selected, group), Map.of("text", "Option"));
        add("ToggleButton", C, "Umschalter", Group.INPUT, List.of(), List.of(text, icon, selected, group), Map.of("text", "Umschalten"));
        add("ComboBox", C, "Ausklappliste", Group.INPUT, List.of(), List.of(items, prompt, editable), Map.of("#items", "Erste\nZweite\nDritte", "promptText", "Wählen"));
        add("ChoiceBox", C, "Auswahlliste", Group.INPUT, List.of(), List.of(items), Map.of("#items", "Erste\nZweite\nDritte", "prefWidth", "140"));
        add("DatePicker", C, "Datum", Group.INPUT, List.of(), List.of(prompt, editable, bool("showWeekNumbers", "Kalenderwochen")), Map.of("promptText", "Datum"));
        add("ColorPicker", C, "Farbwahl", Group.INPUT, List.of(), List.of(), Map.of());
        add("Slider", C, "Regler", Group.INPUT, List.of(), List.of(num("min", "Von"), num("max", "Bis"), num("value", "Wert"), num("majorTickUnit", "Teilung"),
                bool("showTickMarks", "Striche"), bool("showTickLabels", "Zahlen"), bool("snapToTicks", "Einrasten"), orientation), Map.of("value", "40", "max", "100"));
        add("Hyperlink", C, "Verweis", Group.INPUT, List.of(), List.of(text, icon, wrap), Map.of("text", "Mehr dazu"));

        add("Label", C, "Beschriftung", Group.SHOW, List.of(), List.of(text, icon, align, choice("textAlignment", "Zeilen", List.of("LEFT", "CENTER", "RIGHT", "JUSTIFY")), wrap), Map.of("text", "Beschriftung"));
        add("Text", "javafx.scene.text", "Fließtext", Group.SHOW, List.of(), List.of(new Prop("text", "Text", Editor.LONG, List.of()), num("wrappingWidth", "Umbruchbreite"),
                choice("textAlignment", "Zeilen", List.of("LEFT", "CENTER", "RIGHT", "JUSTIFY")), fill), Map.of("text", "Fließtext"));
        add("ImageView", "javafx.scene.image", "Bild", Group.SHOW, List.of(), List.of(text("#image", "Bilddatei"), num("fitWidth", "Breite"), num("fitHeight", "Höhe"), bool("preserveRatio", "Seitenverhältnis halten"), bool("smooth", "Glätten")),
                Map.of("fitWidth", "120", "fitHeight", "90", "preserveRatio", "true", "pickOnBounds", "true"));
        add("ProgressBar", C, "Fortschritt", Group.SHOW, List.of(), List.of(num("progress", "Stand 0 bis 1")), Map.of("progress", "0.6", "prefWidth", "160"));
        add("ProgressIndicator", C, "Ladekreis", Group.SHOW, List.of(), List.of(num("progress", "Stand 0 bis 1")), Map.of("progress", "0.6"));
        add("Separator", C, "Trennlinie", Group.SHOW, List.of(), List.of(orientation), Map.of("prefWidth", "160"));

        add("TableView", C, "Tabelle", Group.DATA, List.of(new Slot("columns", Kind.COLUMN, true)), List.of(editable, bool("tableMenuButtonVisible", "Spaltenmenü")), Map.of("prefWidth", "360", "prefHeight", "180"));
        add("ListView", C, "Liste", Group.DATA, List.of(), List.of(items, orientation), Map.of("#items", "Erster Eintrag\nZweiter Eintrag\nDritter Eintrag", "prefWidth", "180", "prefHeight", "140"));
        add("TreeView", C, "Baum", Group.DATA, List.of(), List.of(bool("showRoot", "Wurzel zeigen")), Map.of("prefWidth", "180", "prefHeight", "140"));
        add("Pagination", C, "Seiten", Group.DATA, List.of(), List.of(num("pageCount", "Seitenzahl"), num("currentPageIndex", "Aktuelle Seite")), Map.of("pageCount", "5", "prefWidth", "280", "prefHeight", "120"));

        String chart = "javafx.scene.chart", months = "Umsatz: Jan 12; Feb 18; Mär 15; Apr 24\nKosten: Jan 9; Feb 11; Mär 13; Apr 14";
        Prop title = text("title", "Titel"), xLabel = text("#xLabel", "Achse unten"), yLabel = text("#yLabel", "Achse links"), legend = bool("legendVisible", "Legende");
        Prop rows = new Prop("#data", "Werte, etwa Umsatz: Jan 12; Feb 18", Editor.LONG, List.of());
        Map<String, String> plot = Map.of("prefWidth", "420", "prefHeight", "280", "#data", months);
        add("BarChart", chart, "Säulen", Group.CHART, List.of(), List.of(title, rows, xLabel, yLabel, legend, num("categoryGap", "Abstand der Gruppen"), num("barGap", "Abstand der Säulen")), plot);
        add("StackedBarChart", chart, "Säulen gestapelt", Group.CHART, List.of(), List.of(title, rows, xLabel, yLabel, legend, num("categoryGap", "Abstand der Gruppen")), plot);
        add("LineChart", chart, "Linien", Group.CHART, List.of(), List.of(title, rows, xLabel, yLabel, legend, bool("createSymbols", "Punkte zeigen")), plot);
        add("AreaChart", chart, "Flächen", Group.CHART, List.of(), List.of(title, rows, xLabel, yLabel, legend, bool("createSymbols", "Punkte zeigen")), plot);
        add("PieChart", chart, "Kreisdiagramm", Group.CHART, List.of(), List.of(title, new Prop("#data", "Werte, je Zeile etwa Nord 40", Editor.LONG, List.of()), legend, bool("labelsVisible", "Namen am Stück"), num("startAngle", "Drehung")),
                Map.of("prefWidth", "320", "prefHeight", "280", "#data", "Nord 40\nOst 25\nSüd 20\nWest 15"));

        add("MenuBar", C, "Menüleiste", Group.MENU, List.of(new Slot("menus", Kind.MENU, true)), List.of(), Map.of());
        add("MenuButton", C, "Menüknopf", Group.MENU, List.of(new Slot("items", Kind.ITEM, true)), List.of(text, icon), Map.of("text", "Mehr"));
        add("SplitMenuButton", C, "Geteilter Knopf", Group.MENU, List.of(new Slot("items", Kind.ITEM, true)), List.of(text, icon), Map.of("text", "Senden"));

        add("Rectangle", S, "Rechteck", Group.SHAPE, List.of(), List.of(num("width", "Breite"), num("height", "Höhe"), num("arcWidth", "Rundung quer"), num("arcHeight", "Rundung hoch"), fill, stroke, strokeW), Map.of("width", "120", "height", "70", "fill", "#7a9b76"));
        add("Circle", S, "Kreis", Group.SHAPE, List.of(), List.of(num("radius", "Radius"), fill, stroke, strokeW), Map.of("radius", "36", "fill", "#c8643c"));
        add("Ellipse", S, "Ellipse", Group.SHAPE, List.of(), List.of(num("radiusX", "Radius quer"), num("radiusY", "Radius hoch"), fill, stroke, strokeW), Map.of("radiusX", "60", "radiusY", "34", "fill", "#d9a441"));
        add("Line", S, "Linie", Group.SHAPE, List.of(), List.of(num("startX", "Von quer"), num("startY", "Von hoch"), num("endX", "Bis quer"), num("endY", "Bis hoch"), stroke, strokeW), Map.of("endX", "140", "stroke", "#2b2420", "strokeWidth", "2"));

        add("Tab", C, "Reiter", Kind.TAB, Group.PART, List.of(one("content")), List.of(text, icon, bool("closable", "Schließbar")), Map.of("text", "Reiter"));
        add("TableColumn", C, "Spalte", Kind.COLUMN, Group.PART, List.of(new Slot("columns", Kind.COLUMN, true)), List.of(text, num("prefWidth", "Breite"), num("minWidth", "Mindestbreite"), bool("sortable", "Sortierbar"), bool("resizable", "Breite änderbar")), Map.of("text", "Spalte", "prefWidth", "120"));
        add("Menu", C, "Menü", Kind.MENU, Group.PART, List.of(new Slot("items", Kind.ITEM, true)), List.of(text, icon), Map.of("text", "Menü"));
        add("MenuItem", C, "Menüpunkt", Kind.ITEM, Group.PART, List.of(), List.of(text, icon, text("accelerator", "Tastenkürzel, etwa Shortcut+S")), Map.of("text", "Menüpunkt"));
        add("CheckMenuItem", C, "Menüpunkt mit Haken", Kind.ITEM, Group.PART, List.of(), List.of(text, selected), Map.of("text", "Option"));
        add("SeparatorMenuItem", C, "Menütrenner", Kind.ITEM, Group.PART, List.of(), List.of(), Map.of());
    }

    private Catalog() {}

    private static Slot one(String name) {
        return new Slot(name, Kind.NODE, false);
    }

    private static Prop num(String k, String l) {
        return new Prop(k, l, Editor.NUMBER, List.of());
    }

    private static Prop text(String k, String l) {
        return new Prop(k, l, Editor.TEXT, List.of());
    }

    private static Prop bool(String k, String l) {
        return new Prop(k, l, Editor.BOOL, List.of());
    }

    private static Prop choice(String k, String l, List<String> o) {
        return new Prop(k, l, Editor.CHOICE, o);
    }

    private static Map<String, String> with(Map<String, String> base, String... kv) {
        Map<String, String> m = new LinkedHashMap<>(base);
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    private static void add(String name, String pkg, String label, Group g, List<Slot> slots, List<Prop> props, Map<String, String> defaults) {
        add(name, pkg, label, Kind.NODE, g, slots, props, defaults);
    }

    private static void add(String name, String pkg, String label, Kind kind, Group g, List<Slot> slots, List<Prop> props, Map<String, String> defaults) {
        TYPES.put(name, new Type(name, pkg, label, g, kind, slots, props, defaults));
    }

    public static Type get(String name) {
        return TYPES.get(name);
    }

    /** Womit CSS alle Bausteine dieser Art trifft: bei Bedienelementen die Stilklasse, sonst der Klassenname. */
    public static String selector(String name) {
        Type t = TYPES.get(name);
        return t != null && t.pkg.equals(C) ? "." + name.replaceAll("(?<=[a-z])(?=[A-Z])", "-").toLowerCase(java.util.Locale.ROOT) : name;
    }

    public static Collection<Type> all() {
        return TYPES.values();
    }

    public static List<Type> in(Group group) {
        return TYPES.values().stream().filter(t -> t.group == group).toList();
    }

    public static Kind kindOf(Element e) {
        Type t = get(e.type);
        return t == null ? Kind.NODE : t.kind;
    }

    public static boolean accepts(Slot slot, Kind kind) {
        return slot.kind == kind || slot.kind == Kind.NODE && kind == Kind.TITLED || slot.kind == Kind.ITEM && kind == Kind.MENU;
    }

    /** Neuer Baustein mit sinnvollen Startwerten und den Teilen, ohne die er leer aussähe. */
    public static Element create(String name) {
        Element e = new Element(name);
        get(name).defaults.forEach(e::set);
        switch (name) {
            case "TabPane" -> {
                e.add("tabs", part("Tab", "Erster").add("content", bare("AnchorPane")));
                e.add("tabs", part("Tab", "Zweiter").add("content", bare("AnchorPane")));
            }
            case "SplitPane" -> e.add("items", bare("AnchorPane")).add("items", bare("AnchorPane"));
            case "Accordion" -> {
                e.add("panes", part("TitledPane", "Erster Abschnitt").add("content", bare("AnchorPane")));
                e.add("panes", part("TitledPane", "Zweiter Abschnitt").add("content", bare("AnchorPane")));
            }
            case "TitledPane", "Tab" -> e.add("content", bare("AnchorPane"));
            case "ScrollPane" -> e.add("content", bare("VBox").set("spacing", "8"));
            case "ToolBar" -> e.add("items", part("Button", "Neu")).add("items", part("Button", "Öffnen"));
            case "ButtonBar" -> e.add("buttons", part("Button", "Abbrechen")).add("buttons", part("Button", "Übernehmen"));
            case "TableView" -> e.add("columns", create("TableColumn").set("text", "Name").set("prefWidth", "200"))
                    .add("columns", create("TableColumn").set("text", "Stand"));
            case "MenuBar" -> {
                for (String m : List.of("Datei", "Bearbeiten", "Hilfe")) e.add("menus", part("Menu", m).add("items", create("MenuItem")));
            }
            case "Menu", "MenuButton", "SplitMenuButton" -> e.add("items", create("MenuItem"));
            default -> { }
        }
        return e;
    }

    private static Element bare(String type) {
        return new Element(type);
    }

    private static Element part(String type, String text) {
        return new Element(type).set("text", text);
    }

    /** Attribute für Breite und Höhe, je nach Baustein. Leer, wenn er keine einstellbare Größe hat. */
    public static List<String> sizeKeys(Element e) {
        return switch (e.type) {
            case "Rectangle" -> List.of("width", "height");
            case "ImageView" -> List.of("fitWidth", "fitHeight");
            case "Circle", "Ellipse", "Line", "Group", "Text" -> List.of();
            default -> kindOf(e) == Kind.NODE || kindOf(e) == Kind.TITLED ? List.of("prefWidth", "prefHeight") : List.of();
        };
    }

    public static List<String> names() {
        return Arrays.asList(TYPES.keySet().toArray(new String[0]));
    }
}
