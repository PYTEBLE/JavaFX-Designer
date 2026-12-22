package designer;

import static org.junit.jupiter.api.Assertions.*;

import designer.model.Catalog;
import designer.model.ControllerWriter;
import designer.model.Css;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import designer.model.Rendered;
import designer.model.Symbols;
import designer.model.Theme;
import designer.ui.Shell;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.PieChart;
import javafx.scene.control.Button;
import javafx.scene.shape.SVGPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Export, Controller, eigene Stile, Diagramme und Symbole. */
class ExportTest {
    @TempDir
    Path dir;

    private static Doc window(String template, String title) throws Exception {
        Doc d = Shell.template(template);
        d.title = title;
        return d;
    }

    private static Element first(Doc d, String type) {
        List<Element> all = new ArrayList<>();
        d.root.walk(e -> {
            if (e.type.equals(type)) all.add(e);
        });
        return all.get(0);
    }

    private static Exporter.Options project(List<Doc> all) {
        return new Exporter.Options(true, true, true, true, all, all.get(0), "Mein Lager", "de.lager");
    }

    private static void compile(Path src, Path out) throws Exception {
        List<String> args = new ArrayList<>(List.of("-d", out.toString(), "-encoding", "UTF-8", "-cp", System.getProperty("java.class.path")));
        try (var f = Files.walk(src)) {
            f.filter(p -> p.toString().endsWith(".java")).map(Path::toString).forEach(args::add);
        }
        var log = new java.io.ByteArrayOutputStream();
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, log, log, args.toArray(new String[0])), log::toString);
    }

    @Test
    void projektLaesstSichUebersetzenUndFuehrtVonFensterZuFenster() throws Exception {
        Path picture = Files.write(dir.resolve("Mein Bild.png"), Shell.class.getResourceAsStream("/designer/icon.png").readAllBytes());
        Path root = dir.resolve("ziel");
        Doc login = window("anmeldung", "Anmeldung.fxml"), orders = window("verwaltung", "Meine Aufträge.fxml");
        first(login, "Button").set(Studio.LINK, orders.title);
        login.root.children.get(1).add("children", Catalog.create("PieChart").set("#data", "Nord 40\nOst \"B\" 2,5"));
        first(login, "Label").set(Studio.LINK, orders.title);
        menu(orders, login);
        Element image = new Element("ImageView").set("#image", picture.toUri().toString());
        login.root.children.get(0).add("children", image);
        login.sheet.text = Theme.apply("", Theme.first());
        login.sheet.attach(login.root);
        orders.sheet = login.sheet;
        orders.sheet.attach(orders.root);
        Exporter.Result r = Fx.on(() -> Exporter.run(project(List.of(login, orders)), root));
        assertEquals(List.of(), List.copyOf(r.missing()));
        assertTrue(r.written().containsAll(List.of("pom.xml", "src/main/java/de/lager/Main.java", "src/main/java/de/lager/App.java", "src/main/java/de/lager/AnmeldungController.java",
                "src/main/java/de/lager/MeineAuftraegeController.java", "src/main/resources/de/lager/Meine Aufträge.fxml", "src/main/resources/de/lager/stil.css", "src/main/resources/de/lager/bilder/Mein Bild.png")), r.written()::toString);
        assertNull(login.controller, "Der Entwurf selbst bleibt unverändert");
        Path classes = Files.createDirectories(dir.resolve("klassen"));
        compile(root, classes);
        try (var loader = new URLClassLoader(new URL[] {classes.toUri().toURL(), root.resolve("src/main/resources").toUri().toURL()}, getClass().getClassLoader())) {
            Fx.on(() -> {
                ClassLoader before = FXMLLoader.getDefaultClassLoader();
                FXMLLoader.setDefaultClassLoader(loader);
                try {
                    Parent p = FXMLLoader.load(loader.getResource("de/lager/Anmeldung.fxml"));
                    Scene s = new Scene(p);
                    p.applyCss();
                    assertEquals("Ost \"B\"", ((PieChart) p.lookup(".chart")).getData().get(1).getName());
                    ((Button) p.lookup(".button")).fire();
                    assertNotSame(p, s.getRoot(), "Der Knopf führt zum zweiten Fenster");
                    assertInstanceOf(javafx.scene.layout.BorderPane.class, s.getRoot());
                } finally {
                    FXMLLoader.setDefaultClassLoader(before);
                }
                return null;
            });
        }
    }

    private static void menu(Doc d, Doc to) {
        Element item = new Element("MenuItem").set("text", "Abmelden").set(Studio.LINK, to.title);
        for (Element old : d.root.childrenIn("bottom")) old.detach();
        d.root.add("bottom", new Element("MenuBar").add("menus", new Element("Menu").set("text", "Datei").add("items", item)));
    }

    @Test
    void nurAusgewaehlteDateienEntstehen() throws Exception {
        Doc d = window("anmeldung", "Anmeldung.fxml");
        d.sheet.text = ".button { -fx-opacity: 1; }";
        d.sheet.attach(d.root);
        Fx.on(() -> {
            assertEquals(List.of("Anmeldung.fxml"), Exporter.files(new Exporter.Options(false, true, false, true, List.of(d), d, "", "")));
            d.controller = "app.AnmeldungController";
            assertEquals(List.of("AnmeldungController.java"), Exporter.files(new Exporter.Options(false, false, false, true, List.of(d), d, "", "")));
            assertEquals(List.of("stil.css"), Exporter.files(new Exporter.Options(false, false, true, false, List.of(d), d, "", "")));
            assertEquals(List.of("Anmeldung.fxml", "stil.css", "AnmeldungController.java"), Exporter.files(new Exporter.Options(false, true, true, true, List.of(d), d, "", "")));
            return null;
        });
    }

    @Test
    void eigenerCodeUeberstehtEinenZweitenExport() throws Exception {
        Doc d = window("anmeldung", "Anmeldung.fxml");
        d.controller = "AnmeldungController";
        Exporter.Options o = new Exporter.Options(false, true, false, true, List.of(d), d, "", "");
        Fx.on(() -> Exporter.run(o, dir));
        Path java = dir.resolve("AnmeldungController.java");
        String mine = Files.readString(java).replace("private void initialize() {", "private void initialize() {\n        benutzer.setText(\"}\"); // meins");
        Files.writeString(java, mine);
        Fx.on(() -> Exporter.run(o, dir));
        assertEquals(mine, Files.readString(java));
        d.root.add("children", Catalog.create("PieChart").set("fx:id", "torte"));
        d.root.add("children", Catalog.create("Slider").set("fx:id", "lautstaerke"));
        d.root.add("children", new Element("Button").set("text", "Los").set("onAction", "#onLos").set("onMouseEntered", "#hinein"));
        Fx.on(() -> {
            assertEquals(List.of("Anmeldung.fxml"), Exporter.replaced(o, dir));
            return Exporter.run(o, dir);
        });
        String next = Files.readString(java);
        assertTrue(next.contains("// meins") && next.contains("torte.setData(") && next.contains("private Slider lautstaerke;") && next.contains("void onLos(ActionEvent event)") && next.contains("void hinein(MouseEvent event)"), next);
        assertEquals(1, next.split("import javafx.scene.control.Slider;", -1).length - 1);
        compile(dir, Files.createDirectories(dir.resolve("aus")));
    }

    @Test
    void namensvorschlaege() throws Exception {
        assertEquals("MeineAuftraegeController", ControllerWriter.className(window("leer", "Meine Aufträge.fxml")));
        assertEquals("Fenster2024Controller", ControllerWriter.className(window("leer", "2024.fxml")));
        Doc d = window("leer", "A.fxml");
        Element a = new Element("Button").set("text", "Speichern …"), b = new Element("Button").set("text", "Speichern");
        d.root.add("children", a).add("children", b);
        assertEquals("onSpeichern", ControllerWriter.methodName(d, a));
        a.set("onAction", "#onSpeichern");
        assertEquals("onSpeichern2", ControllerWriter.methodName(d, b));
    }

    @Test
    void diagrammeBehaltenIhreWerte() throws Exception {
        for (String type : List.of("BarChart", "StackedBarChart", "LineChart", "AreaChart", "PieChart")) {
            Doc d = window("leer", "A.fxml");
            Element c = Catalog.create(type).set("title", "Absatz");
            if (type.equals("PieChart")) c.set("#data", "Nord 40\nMitte West 12.5");
            else c.set("#data", "2025: Jan 12; Mai Juni -3.5\n2026: Jan 7").set("#xLabel", "Monat").set("#yLabel", "%Wert");
            d.root.add("children", c);
            String xml = FxmlWriter.export(d);
            Doc again = FxmlReader.parse(xml);
            assertEquals(type.equals("PieChart") ? c.get("#data") : "2025: Jan 12; Mai Juni -3.5\n2026: Jan 7", first(again, type).get("#data"), xml);
            assertEquals(xml, FxmlWriter.export(again));
            Fx.on(() -> {
                Parent p = new FXMLLoader().load(new java.io.ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                new Scene(p, 600, 400);
                p.applyCss();
                p.layout();
                Node n = Rendered.of(d).node(c);
                if (n instanceof BarChart<?, ?> bar) assertEquals(12.0, ((Number) bar.getData().get(0).getData().get(0).getYValue()).doubleValue());
                if (n instanceof PieChart pie) assertEquals("Mitte West", pie.getData().get(1).getName());
                return null;
            });
        }
        assertEquals(List.of("Feb"), designer.model.Charts.problems("BarChart", "A: Jan 3,5; Feb"));
    }

    @Test
    void fremdeDiagrammeBleibenUnveraendert() throws Exception {
        String xml = """
                <?import javafx.scene.chart.*?>
                <LineChart xmlns="http://javafx.com/javafx/21" xmlns:fx="http://javafx.com/fxml/1">
                  <xAxis><NumberAxis autoRanging="false" upperBound="10"/></xAxis>
                  <yAxis><NumberAxis side="LEFT"/></yAxis>
                </LineChart>""";
        String out = FxmlWriter.export(FxmlReader.parse(xml));
        assertTrue(out.contains("<NumberAxis autoRanging=\"false\" upperBound=\"10\"/>") && !out.contains("CategoryAxis"), out);
        Fx.on(() -> Rendered.of(FxmlReader.parse(xml)));
    }

    @Test
    void symboleStehenAlsPfadImFxml() throws Exception {
        assertTrue(Symbols.find("").size() > 200);
        assertEquals("trash-2", Symbols.find("löschen").get(0).name());
        Doc d = window("leer", "A.fxml");
        Element b = Catalog.create("Button").set("#icon", "save").set("#iconSize", "20").set("style", "-fx-text-fill: #ff0000;");
        d.root.add("children", b).add("children", new Element("MenuBar").add("menus", new Element("Menu").set("text", "A").set("#icon", "folder")));
        String xml = FxmlWriter.export(d);
        Doc again = FxmlReader.parse(xml);
        assertEquals("save", first(again, "Button").get("#icon"));
        assertEquals("20", first(again, "Button").get("#iconSize"));
        assertEquals("folder", first(again, "Menu").get("#icon"));
        assertEquals(xml, FxmlWriter.export(again));
        // Ein Pfad aus anderer Quelle bleibt, wie er ist.
        String other = xml.replaceFirst("strokeWidth=\"2\"", "strokeWidth=\"3\"");
        assertNull(first(FxmlReader.parse(other), "Button").get("#icon"));
        assertEquals(other, FxmlWriter.export(FxmlReader.parse(other)));
        Fx.on(() -> {
            for (Symbols.Symbol s : Symbols.find("")) {
                SVGPath p = new SVGPath();
                p.setContent(s.path());
                assertTrue(p.getLayoutBounds().getWidth() > 1 || p.getLayoutBounds().getHeight() > 1, s.name());
            }
            Button n = (Button) Rendered.of(d).node(b);
            new Scene(new javafx.scene.Group(n));
            n.applyCss();
            n.layout();
            assertEquals(20, n.getGraphic().getLayoutBounds().getWidth());
            assertEquals(javafx.scene.paint.Color.RED, ((SVGPath) n.lookup(".symbol")).getStroke());
            return null;
        });
    }

    @Test
    void eigenerStilGiltInJedemProjekt() throws Exception {
        Styles styles = new Styles(dir);
        assertNotNull(Styles.problem("Neon"));
        assertNull(Styles.problem("Firma"));
        Fx.on(() -> {
            Studio a = new Studio(Shell.fresh("anmeldung"));
            a.setShared(".button", "-fx-background-radius", "20");
            a.setShared(".root", "-fx-accent", "#ff8800");
            String before = a.doc().sheet.text;
            a.keepStyle("Firma", styles);
            assertEquals("Firma", Theme.current(a.doc().sheet.text));
            assertEquals("", Css.own(a.doc().sheet.text).strip());
            a.undo();
            assertEquals(before, a.doc().sheet.text);
            Studio b = new Studio(Shell.fresh("leer"));
            b.setShared(".label", "-fx-opacity", "0.5");
            b.theme(styles.all().get(0));
            assertEquals("#ff8800", Css.get(b.doc().sheet.text, ".root", "-fx-accent"));
            assertEquals("20", Css.get(b.doc().sheet.text, ".button", "-fx-background-radius"));
            assertEquals("0.5", Css.get(b.doc().sheet.text, ".label", "-fx-opacity"));
            b.theme(Theme.first());
            assertNull(Css.get(b.doc().sheet.text, ".button", "-fx-background-radius"));
            return null;
        });
        styles.delete("Firma");
        assertEquals(List.of(), styles.all());
    }
}
