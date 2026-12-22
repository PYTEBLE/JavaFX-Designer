package designer;

import static org.junit.jupiter.api.Assertions.*;

import designer.model.Catalog;
import designer.model.ControllerWriter;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import designer.model.Rendered;
import designer.model.Style;
import designer.ui.Shell;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class FxmlTest {
    static java.util.List<String> nodeTypes() {
        return Catalog.all().stream().filter(t -> t.kind() == Catalog.Kind.NODE || t.kind() == Catalog.Kind.TITLED).map(Catalog.Type::name).toList();
    }

    static java.util.List<String> templates() {
        return Shell.templateNames();
    }

    /** Lädt die Exportdatei so, wie es das Programm des Nutzers täte. */
    private static <T> T load(String fxml) throws Exception {
        return Fx.on(() -> new FXMLLoader().load(new ByteArrayInputStream(fxml.getBytes(StandardCharsets.UTF_8))));
    }

    private static Doc in(Element... kids) {
        Element box = new Element("VBox");
        for (Element k : kids) box.add("children", k);
        return new Doc(box);
    }

    @ParameterizedTest
    @MethodSource("nodeTypes")
    void jederBausteinLaedtUndBleibtBeimWiederoeffnenGleich(String type) throws Exception {
        String out = FxmlWriter.export(in(Catalog.create(type)));
        assertNotNull(load(out));
        assertEquals(out, FxmlWriter.export(FxmlReader.parse(out)));
    }

    @ParameterizedTest
    @MethodSource("templates")
    void jedeVorlageLaedtUndBleibtGleich(String name) throws Exception {
        String out = FxmlWriter.export(Shell.template(name));
        assertNotNull(load(out));
        assertEquals(out, FxmlWriter.export(FxmlReader.parse(out)));
    }

    @ParameterizedTest
    @MethodSource("nodeTypes")
    void jedeEigenschaftLaesstSichSetzen(String type) throws Exception {
        for (Catalog.Prop p : Catalog.get(type).props()) {
            Element e = Catalog.create(type);
            String v = switch (p.editor()) {
                case NUMBER -> "2";
                case BOOL -> "true";
                case COLOR -> "#c8643c";
                case CHOICE -> p.options().get(0);
                case LONG -> p.key().equals("#data") ? type.equals("PieChart") ? "a 1\nb 2" : "a: b 1; c 2" : "a\nb";
                case ICON -> "house";
                case TEXT -> switch (p.key()) {
                    case "#cols", "#rows" -> "auto, 80, 30%, füllt";
                    case "dividerPositions" -> "0.3";
                    case "#image" -> "file:/gibt/es/nicht.png";
                    case "#group" -> "gruppe";
                    default -> "Wort";
                };
            };
            e.set(p.key(), v);
            String out = FxmlWriter.export(in(e));
            assertNotNull(load(out), type + "." + p.key());
            assertEquals(out, FxmlWriter.export(FxmlReader.parse(out)), type + "." + p.key());
        }
    }

    @Test
    void sonderzeichenKommenUnveraendertAn() throws Exception {
        for (String s : new String[] {"$5 & <mehr>", "@name", "%rabatt", "\\pfad", "\"Zitat\"", "zwei\nZeilen", "Größe ß €"}) {
            javafx.scene.layout.VBox box = load(FxmlWriter.export(in(Catalog.create("Label").set("text", FxmlWriter.literal(s)))));
            assertEquals(s, ((Label) box.getChildren().get(0)).getText());
            assertEquals(s, FxmlWriter.plain(FxmlWriter.literal(s)));
        }
    }

    @Test
    void wachsenAbstandUndRasterWirkenImGeladenenFenster() throws Exception {
        Element row = new Element("HBox").set("#padding", "1 2 3 4");
        row.add("children", Catalog.create("TextField").set("HBox.hgrow", "ALWAYS").set("maxWidth", "Infinity").set("#margin", "5 5 5 5"));
        Element grid = new Element("GridPane").set("#cols", "auto, 120, 30%, füllt");
        javafx.scene.layout.VBox box = load(FxmlWriter.export(in(row, grid)));
        HBox h = (HBox) box.getChildren().get(0);
        assertEquals(4, h.getPadding().getLeft());
        assertEquals(javafx.scene.layout.Priority.ALWAYS, HBox.getHgrow(h.getChildren().get(0)));
        assertEquals(5, HBox.getMargin(h.getChildren().get(0)).getTop());
        GridPane g = (GridPane) box.getChildren().get(1);
        assertEquals(30, g.getColumnConstraints().get(2).getPercentWidth());
        assertEquals(120, g.getColumnConstraints().get(1).getPrefWidth());
    }

    @Test
    void knoepfeEinerGruppeSchliessenSichAus() throws Exception {
        javafx.scene.layout.VBox box = load(FxmlWriter.export(in(Catalog.create("RadioButton").set("#group", "farbe"), Catalog.create("RadioButton").set("#group", "farbe"))));
        RadioButton a = (RadioButton) box.getChildren().get(0), b = (RadioButton) box.getChildren().get(1);
        assertNotNull(a.getToggleGroup());
        assertSame(a.getToggleGroup(), b.getToggleGroup());
    }

    private static final String FOREIGN = """
            <?xml version="1.0" encoding="UTF-8"?>
            <?import com.firma.Tacho?>
            <?import javafx.scene.control.*?>
            <?import javafx.scene.layout.*?>
            <?import javafx.scene.text.Font?>
            <VBox xmlns="http://javafx.com/javafx/21" xmlns:fx="http://javafx.com/fxml/1" fx:controller="com.firma.Haupt">
              <Tacho fx:id="tacho" wert="3"><skala><Label text="km/h"/></skala></Tacho>
              <Button text="%start" onAction="#los"><font><Font size="18"/></font></Button>
              <Label text="${tacho.wert}"/>
              <fx:include source="fuss.fxml"/>
            </VBox>
            """;

    @Test
    void eigeneKlassenBleibenErhaltenUndWerdenNichtAusgefuehrt() throws Exception {
        Doc d = FxmlReader.parse(FOREIGN);
        String out = FxmlWriter.export(d);
        for (String part : new String[] {"<?import com.firma.Tacho?>", "fx:controller=\"com.firma.Haupt\"", "wert=\"3\"", "<skala>", "text=\"%start\"",
                "onAction=\"#los\"", "<Font size=\"18\"/>", "${tacho.wert}", "<fx:include source=\"fuss.fxml\"/>"}) {
            assertTrue(out.contains(part), part + " fehlt in\n" + out);
        }
        assertEquals(out, FxmlWriter.export(FxmlReader.parse(out)));
        Rendered r = Fx.on(() -> Rendered.of(d));
        assertNotNull(r.node(d.root.children.get(0)));
    }

    @Test
    void fremderCodeUndSkripteLaufenBeimOeffnenNicht() throws Exception {
        String evil = """
                <?import javafx.scene.layout.*?>
                <?import java.lang.ProcessBuilder?>
                <?language javascript?>
                <VBox xmlns:fx="http://javafx.com/fxml/1">
                  <fx:script>throw 1;</fx:script>
                  <properties><ProcessBuilder fx:id="x"/></properties>
                </VBox>
                """;
        Doc d = FxmlReader.parse(evil);
        String design = FxmlWriter.design(d);
        assertFalse(design.contains("ProcessBuilder"));
        assertFalse(design.contains("script"));
        Fx.on(() -> Rendered.of(d));
        String out = FxmlWriter.export(d);
        assertTrue(out.contains("<?language javascript?>") && out.contains("<fx:script>throw 1;</fx:script>"), out);
        assertThrows(IOException.class, () -> FxmlReader.parse("<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><VBox>&x;</VBox>"));
    }

    @Test
    void falscheAenderungWirdZurueckgenommenUndVerlaufStimmt() throws Exception {
        Studio s = Fx.on(() -> new Studio(Shell.template("leer")));
        Fx.on(() -> {
            String before = FxmlWriter.export(s.doc());
            s.add(Catalog.create("Button"));
            Element b = s.selected();
            assertFalse(s.edit(null, () -> b.set("prefWidth", "breit")));
            assertNull(s.selected().get("prefWidth"));
            assertTrue(s.setFxId(s.selected(), "los"));
            assertFalse(s.setFxId(s.selected(), "class"));
            s.wrap("VBox");
            assertEquals("VBox", s.doc().root.children.get(0).type);
            assertNotNull(s.selected().get("layoutX"));
            String after = FxmlWriter.export(s.doc());
            s.undo();
            s.undo();
            s.undo();
            assertEquals(before, FxmlWriter.export(s.doc()));
            assertFalse(s.dirty());
            s.redo();
            s.redo();
            s.redo();
            assertEquals(after, FxmlWriter.export(s.doc()));
            return null;
        });
    }

    @Test
    void speichernErsetztDieDateiVollstaendig(@TempDir Path dir) throws Exception {
        Path f = dir.resolve("Fenster mit Lücke.fxml");
        Files.writeString(f, "x".repeat(9000));
        Studio s = Fx.on(() -> new Studio(Shell.template("anmeldung")));
        Fx.on(() -> {
            s.save(f);
            return null;
        });
        assertEquals(FxmlWriter.export(s.doc()), Files.readString(f));
        try (var list = Files.list(dir)) {
            assertEquals(1, list.count());
        }
        assertNotNull(Fx.on(() -> FXMLLoader.load(f.toUri().toURL())));
    }

    @Test
    void controllerPasstZumEntwurf() throws Exception {
        Doc d = Shell.template("einstellungen");
        d.controller = "app.Einstellungen";
        d.root.childrenIn("bottom").get(0).children.get(1).set("onAction", "#uebernehmen");
        String java = ControllerWriter.write(d);
        assertTrue(java.startsWith("package app;"));
        assertTrue(java.contains("private ComboBox<?> sprache;"));
        assertTrue(java.contains("private ToggleGroup bereiche;"));
        assertTrue(java.contains("private void uebernehmen(ActionEvent event)"));
    }

    @Test
    void stilAngabenBleibenEinzelnBearbeitbar() {
        Element e = new Element("Label").set("style", "-fx-background-image: url('a;b.png'); -fx-font-size: 12px");
        Style.set(e, "-fx-font-size", "20px");
        assertEquals("-fx-background-image: url('a;b.png'); -fx-font-size: 20px;", e.get("style"));
        Style.set(e, "-fx-background-image", null);
        Style.set(e, "-fx-font-size", null);
        assertNull(e.get("style"));
    }
}
