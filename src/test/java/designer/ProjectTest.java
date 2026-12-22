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
import designer.model.Theme;
import designer.ui.Shell;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import javafx.css.PseudoClass;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Gemeinsame Stile, Mehrfachauswahl, eigene Bausteine, mehrere Fenster und die Sicherung. */
class ProjectTest {
    @TempDir
    Path dir;

    private static Studio studio(String template) throws Exception {
        return Fx.on(() -> new Studio(Shell.template(template)));
    }

    private static void run(Callable<?> c) throws Exception {
        Fx.on(() -> {
            c.call();
            return null;
        });
    }

    private static Element put(Studio s, String type, double x, double y, double w, double h) {
        Element e = Catalog.create(type).set("prefWidth", Studio.fmt(w)).set("prefHeight", Studio.fmt(h));
        s.insert(e, s.doc().root, "children", 99, java.util.Map.of("layoutX", Studio.fmt(x), "layoutY", Studio.fmt(y)));
        return e;
    }

    private static void layout(Studio s) {
        Parent p = s.rendered().root;
        if (p.getScene() == null) new Scene(p, 960, 640);
        p.applyCss();
        p.layout();
    }

    private static Color fill(Node n) {
        n.applyCss();
        return (Color) ((Button) n).getBackground().getFills().get(0).getFill();
    }

    // ---------------------------------------------------------------- CSS

    @Test
    void cssAendertNurDieBetroffeneStelle() {
        String css = "/* Kopf; { */\n@font-face { src: url('a;b.ttf'); }\n.button { /* bleibt */ -fx-padding: 4; -fx-text-fill: red }\n.sonst > .label:hover{-fx-opacity:.5}\n";
        assertEquals("red", Css.get(css, ".button", "-fx-text-fill"));
        assertEquals(".5", Css.get(css, ".sonst > .label:hover", "-fx-opacity"));
        String blue = Css.set(css, ".button", "-fx-text-fill", "blue");
        assertEquals(css.replace("red", "blue"), blue);
        assertEquals(css.replace(" -fx-text-fill: red", ""), Css.set(css, ".button", "-fx-text-fill", null));
        String more = Css.set(css, ".button", "-fx-font-size", "14px");
        assertEquals("red", Css.get(more, ".button", "-fx-text-fill"));
        assertEquals("14px", Css.get(more, ".button", "-fx-font-size"));
        assertTrue(more.contains("/* bleibt */") && more.contains("url('a;b.ttf')"));
        assertEquals("", Css.set(Css.set("", ".a", "-fx-x", "1"), ".a", "-fx-x", null));
        assertEquals(css, Css.set(css, ".fehlt", "-fx-x", null));
        Css.set("kaputt { ", ".a", "b", "c");
        Css.set("/* offen", ".a", "b", "c");
    }

    @Test
    void zustaendeUndKlassenStehenInDerReihenfolgeInDerSieGelten() {
        String css = Css.set("", ".haupt", "-fx-x", "1");
        css = Css.set(css, ".button:pressed", "-fx-x", "2");
        css = Css.set(css, ".button:hover", "-fx-x", "3");
        css = Css.set(css, ".button", "-fx-x", "4");
        assertEquals(List.of(".button", ".button:hover", ".button:pressed", ".haupt"), Css.rules(css).stream().map(Css.Rule::selector).toList());
    }

    @Test
    void jederSelektorTrifftSeinBedienelement() throws Exception {
        for (Catalog.Type t : Catalog.all()) {
            if (t.kind() != Catalog.Kind.NODE || !t.pkg().equals("javafx.scene.control")) continue;
            Element e = Catalog.create(t.name());
            Doc d = new Doc(new Element("VBox").add("children", e));
            Node n = Fx.on(() -> Rendered.of(d).node(e));
            assertTrue(n.getStyleClass().contains(Catalog.selector(t.name()).substring(1)), t.name() + " " + n.getStyleClass());
        }
    }

    @Test
    void gemeinsameFarbeGiltFuerAlleKnoepfeAuchUnterDerMausUndNachDemSpeichern() throws Exception {
        Studio s = studio("leer");
        run(() -> {
            Element a = put(s, "Button", 0, 0, 80, 30), b = put(s, "Button", 0, 50, 80, 30);
            s.setShared(".button", "-fx-background-color", "#ff0000");
            s.setShared(".button:hover", "-fx-background-color", "#00ff00");
            layout(s);
            assertEquals(Color.web("#ff0000"), fill(s.rendered().node(a)));
            assertEquals(Color.web("#ff0000"), fill(s.rendered().node(b)));
            s.select(a);
            s.showState(":hover");
            layout(s);
            assertEquals(Color.web("#00ff00"), fill(s.rendered().node(a)));
            assertEquals(Color.web("#ff0000"), fill(s.rendered().node(b)));
            s.select(b);
            layout(s);
            assertEquals(Color.web("#ff0000"), fill(s.rendered().node(a)));

            s.save(dir.resolve("Mein Fenster.fxml"));
            assertFalse(s.dirty());
            Parent p = FXMLLoader.load(dir.resolve("Mein Fenster.fxml").toUri().toURL());
            new Scene(p);
            Node n = p.getChildrenUnmodifiable().get(0);
            assertEquals(Color.web("#ff0000"), fill(n));
            n.pseudoClassStateChanged(PseudoClass.getPseudoClass("hover"), true);
            assertEquals(Color.web("#00ff00"), fill(n));

            // Rückgängig nimmt auch die Stile zurück.
            s.undo();
            assertNull(Css.get(s.doc().sheet.text, ".button:hover", "-fx-background-color"));
            assertTrue(s.dirty());
            return null;
        });
    }

    @Test
    void vorhandeneCssDateiBleibtErhaltenUndFremdeWirdNichtUeberschrieben() throws Exception {
        Files.writeString(dir.resolve("app.css"), "/* von Hand */\n.label { -fx-text-fill: green; }\n");
        Files.writeString(dir.resolve("a.fxml"), "<?import javafx.scene.layout.*?>\n<?import java.net.URL?>\n<VBox xmlns:fx=\"http://javafx.com/fxml/1\"><stylesheets><URL value=\"@app.css\"/><URL value=\"@zweite.css\"/></stylesheets></VBox>");
        Files.writeString(dir.resolve("zweite.css"), "");
        Studio s = studio("leer");
        run(() -> {
            Project.open(dir.resolve("a.fxml"), s);
            assertFalse(s.dirty());
            assertEquals(2, s.rendered().root.getStylesheets().size());
            assertTrue(s.rendered().root.getStylesheets().get(0).startsWith("data:"));
            s.setShared(".button", "-fx-text-fill", "red");
            s.save(dir.resolve("a.fxml"));
            return null;
        });
        String css = Files.readString(dir.resolve("app.css"));
        assertTrue(css.startsWith("/* von Hand */\n") && css.contains("-fx-text-fill: green") && css.contains(".button"), css);

        Path other = Files.createDirectory(dir.resolve("b"));
        Files.writeString(other.resolve("stil.css"), "fremd");
        Files.writeString(other.resolve("b.fxml"), FxmlWriter.export(Shell.template("leer")));
        run(() -> {
            Project.open(other.resolve("b.fxml"), s);
            s.setShared(".button", "-fx-text-fill", "red");
            assertEquals(List.of(), s.clashes(other, null));
            s.save(other.resolve("b.fxml"));
            return null;
        });
        assertEquals("fremd", Files.readString(other.resolve("stil.css")));
        assertTrue(Files.exists(other.resolve("stil2.css")));
    }

    @Test
    void stilWechselnBehaeltEigeneStileUndLaesstSichHerausnehmen() {
        String own = "/* meins */\n.button { -fx-opacity: 0.9; }\n";
        String css = Theme.apply(own, Theme.ALL.get(0));
        css = Css.set(css, ".button", "-fx-text-fill", "red");
        css = Css.set(css, ".root", "-fx-accent", "blue");
        assertEquals("blue", Css.get(css, ".root", "-fx-accent"));
        css = Theme.apply(css, Theme.ALL.get(9));
        assertEquals(Theme.ALL.get(9).name(), Theme.current(css));
        assertEquals("red", Css.get(css, ".button", "-fx-text-fill"));
        assertEquals("blue", Css.get(css, ".root", "-fx-accent"));
        css = Css.set(css, ".root", "-fx-accent", null);
        assertEquals(Theme.ALL.get(9).accent(), Css.get(css, ".root", "-fx-accent"));
        css = Css.remove(css, ".button");
        assertNull(Css.get(css, ".button", "-fx-text-fill"));
        assertTrue(css.startsWith(Theme.apply("", Theme.ALL.get(9))), "Die Vorlage selbst bleibt");
        assertEquals("/* meins */", Theme.apply(css, null).strip());
    }

    @Test
    void jederStilIstLesbarUndLaedtOhneFehler() throws Exception {
        List<String> errors = new java.util.ArrayList<>();
        assertEquals(Theme.ALL.size(), Theme.ALL.stream().map(Theme::name).distinct().count());
        for (Theme t : Theme.ALL) {
            double[] c = {Theme.contrast(t.text(), t.ground()), Theme.contrast(t.text(), t.surface()), Theme.contrast(t.text(), t.field()),
                    Theme.contrast(t.quiet(), t.ground()), Theme.contrast(t.quiet(), t.surface()), Theme.contrast(t.quiet(), t.field()),
                    Theme.contrast(t.onAccent(), t.accent()), Theme.contrast(t.onAccent(), t.second()), Theme.contrast(t.onBar(), t.bar())};
            for (int i = 0; i < c.length; i++) if (c[i] < 4.5) errors.add(t.name() + " Paar " + i + ": " + c[i]);
        }
        Fx.on(() -> {
            var seen = javafx.css.CssParser.errorsProperty();
            for (Theme t : Theme.ALL) {
                seen.clear();
                for (String name : Shell.templateNames()) {
                    Doc d = Shell.template(name);
                    d.sheet.text = Theme.apply("", t);
                    d.sheet.attach(d.root);
                    Parent p = Rendered.of(d).root;
                    new Scene(p, 900, 600);
                    p.applyCss();
                    p.layout();
                }
                seen.forEach(e -> errors.add(t.name() + ": " + e.getMessage()));
            }
            return null;
        });
        assertEquals(List.of(), errors);
    }

    @Test
    void eigeneFarbenLassenSichLoesen() throws Exception {
        Studio s = studio("leer");
        run(() -> {
            Element b = put(s, "Button", 0, 0, 80, 30);
            s.edit(null, () -> b.set("style", "-fx-background-color: red; -fx-font-size: 20px;"));
            s.theme(Theme.first());
            assertEquals(1, s.painted());
            s.unpaint();
            assertEquals(0, s.painted());
            assertEquals("-fx-font-size: 20px;", b.get("style"));
            s.undo();
            assertEquals(1, s.painted());
            return null;
        });
    }

    // ---------------------------------------------------------------- Mehrere Elemente

    @Test
    void mehrereElementeAusrichtenVerteilenUndGemeinsamAendern() throws Exception {
        Studio s = studio("leer");
        run(() -> {
            Element a = put(s, "Button", 10, 10, 100, 30), b = put(s, "Button", 200, 80, 60, 30), c = put(s, "Button", 400, 33, 40, 30);
            b.set("layoutX", null);
            s.edit(null, () -> {
                // Ein rechts verankertes Element bleibt rechts verankert.
                c.set("layoutX", null);
                c.set("AnchorPane.rightAnchor", "500");
                b.set("layoutX", "200");
            });
            layout(s);
            s.select(List.of(a, b, c));
            s.align(Studio.Align.TOP);
            layout(s);
            for (Element e : List.of(a, b, c)) assertEquals(10, s.rendered().node(e).getBoundsInParent().getMinY());
            s.align(Studio.Align.SPREAD_X);
            layout(s);
            var ba = s.rendered().node(a).getBoundsInParent();
            var bb = s.rendered().node(b).getBoundsInParent();
            var bc = s.rendered().node(c).getBoundsInParent();
            assertEquals(bb.getMinX() - ba.getMaxX(), bc.getMinX() - bb.getMaxX(), 0.1);
            assertNotNull(c.get("AnchorPane.rightAnchor"));
            assertNull(c.get("layoutX"));
            String before = FxmlWriter.export(s.doc());
            s.nudge(5, 0);
            assertEquals("505", String.valueOf(1000 - (int) c.num("AnchorPane.rightAnchor", 0)));
            s.undo();
            assertEquals(before, FxmlWriter.export(s.doc()));
            assertEquals(3, s.selection().size());
            s.duplicate();
            assertEquals(6, s.doc().root.children.size());
            assertEquals(3, s.selection().size());
            s.delete();
            assertEquals(before, FxmlWriter.export(s.doc()));
            s.select(List.copyOf(s.doc().root.children));
            layout(s);
            s.sameSize(true);
            for (Element e : s.doc().root.children) assertEquals("40", e.get("prefWidth"));
            s.wrap("HBox");
            assertEquals(1, s.doc().root.children.size());
            assertEquals(3, s.selected().children.size());
            return null;
        });
    }

    @Test
    void auswahlEnthaeltNieEinElementUndSeinKind() throws Exception {
        Studio s = studio("anmeldung");
        run(() -> {
            Element box = s.doc().root.children.get(1), kid = box.children.get(0);
            s.select(List.of(kid, box));
            assertEquals(List.of(box), s.selection());
            s.toggle(kid);
            assertEquals(List.of(kid), s.selection());
            s.toggle(kid);
            assertTrue(s.selection().isEmpty());
            return null;
        });
    }

    @Test
    void mehrereKopierenLegtSieNebeneinanderNichtIneinander() throws Exception {
        Studio s = studio("leer");
        run(() -> {
            Element a = put(s, "VBox", 10, 10, 100, 50), b = put(s, "Button", 10, 100, 60, 30);
            s.select(List.of(a, b));
            s.copy();
            s.select((Element) null);
            s.paste();
            assertEquals(4, s.doc().root.children.size());
            assertEquals("26", s.doc().root.children.get(3).get("layoutX"));
            assertEquals("116", s.doc().root.children.get(3).get("layoutY"));
            s.undo();
            assertEquals(2, s.doc().root.children.size());
            return null;
        });
    }

    // ---------------------------------------------------------------- Bausteine

    @Test
    void eigenerBausteinKommtMitSeinenStilenInEinAnderesProjekt() throws Exception {
        Blocks blocks = new Blocks(dir.resolve("bausteine"));
        Studio s = studio("leer");
        run(() -> {
            Element box = put(s, "HBox", 30, 40, 300, 60);
            s.edit(null, () -> box.add("children", Catalog.create("Button").set("styleClass", "kopf-knopf").set("fx:id", "los")));
            s.setShared(".kopf-knopf", "-fx-text-fill", "red");
            s.setShared(".kopf-knopf:hover", "-fx-text-fill", "blue");
            s.setShared(".anderes", "-fx-text-fill", "green");
            blocks.save("Kopf & Zeile", box, s.doc());
            return null;
        });
        Blocks.Block b = new Blocks(dir.resolve("bausteine")).all().get(0);
        assertEquals("Kopf & Zeile", b.name());
        assertNull(b.element().get("layoutX"));
        assertNull(b.element().children.get(0).get("fx:id"));
        assertFalse(b.css().contains("anderes"));
        String merged = Blocks.merge(".kopf-knopf { -fx-text-fill: black; }\n", b);
        assertEquals("black", Css.get(merged, ".kopf-knopf", "-fx-text-fill"));
        assertEquals("blue", Css.get(merged, ".kopf-knopf:hover", "-fx-text-fill"));
        assertEquals(merged, Blocks.merge(merged, b));
        assertNotNull(Fx.on(() -> Rendered.of(b.picture())));
        assertNotNull(Blocks.problem("../weg"));
        assertNotNull(Blocks.problem(" "));
        blocks.delete("Kopf & Zeile");
        assertTrue(blocks.all().isEmpty());
        try (var f = Files.list(dir.resolve("bausteine"))) {
            assertEquals(0, f.count());
        }
    }

    // ---------------------------------------------------------------- Fenster

    @Test
    void mehrereFensterTeilenStileUndVerweiseUeberstehenUmbenennenUndSpeichern() throws Exception {
        Studio s = studio("anmeldung");
        run(() -> {
            Doc login = s.doc();
            s.addWindow(Shell.template("verwaltung"));
            Doc main = s.doc();
            s.addWindow(Shell.template("verwaltung"));
            assertEquals("Verwaltung2.fxml", s.doc().title);
            s.removeWindow(s.doc());
            s.show(login);
            Element btn = login.root.children.get(1).children.get(5);
            s.setAttr(btn, Studio.LINK, main.title);
            s.setShared(".button", "-fx-text-fill", "red");
            assertTrue(main.sheet.isUsedBy(main.root));
            assertTrue(s.rename(main, "Haupt"));
            assertFalse(s.rename(main, "Anmeldung"));
            assertFalse(s.rename(main, "a/b"));
            assertEquals("Haupt.fxml", btn(s, login).get(Studio.LINK));
            s.save(dir.resolve("Login.fxml"));
            return null;
        });
        for (String f : List.of("Login.fxml", "Haupt.fxml", "stil.css")) assertTrue(Files.exists(dir.resolve(f)), f);
        assertNotNull(Fx.on(() -> FXMLLoader.load(dir.resolve("Login.fxml").toUri().toURL())));

        Studio t = studio("leer");
        run(() -> {
            assertEquals(List.of(), Project.open(dir.resolve("Login.fxml"), t));
            assertEquals(2, t.windows().size());
            assertFalse(t.dirty());
            assertEquals("Haupt.fxml", btn(t, t.doc()).get(Studio.LINK));
            // Umbenennen wirkt erst beim Speichern auf die Dateien und lässt keine alte liegen.
            t.rename(t.window("Haupt.fxml"), "Start");
            assertTrue(Files.exists(dir.resolve("Haupt.fxml")));
            t.save(dir.resolve("Login.fxml"));
            assertFalse(Files.exists(dir.resolve("Haupt.fxml")));
            assertTrue(Files.exists(dir.resolve("Start.fxml")));
            // Unter neuem Namen speichern behält die bisherige Datei.
            t.save(dir.resolve("Login Kopie.fxml"));
            assertTrue(Files.exists(dir.resolve("Login.fxml")));
            return null;
        });
    }

    private static Element btn(Studio s, Doc login) {
        return login.root.children.get(1).children.get(5);
    }

    @Test
    void rueckgaengigZeigtDasFensterInDemEtwasGeschah() throws Exception {
        Studio s = studio("leer");
        run(() -> {
            Doc a = s.doc();
            s.addWindow(Shell.template("leer"));
            Doc b = s.doc();
            s.show(a);
            s.add(Catalog.create("Button"));
            s.show(b);
            s.undo();
            assertSame(a, s.doc());
            assertTrue(a.root.children.isEmpty());
            s.show(b);
            s.redo();
            assertSame(a, s.doc());
            assertEquals(1, a.root.children.size());
            s.undo();
            s.undo();
            assertEquals(List.of(a), s.windows());
            assertFalse(s.dirty());
            s.redo();
            assertEquals(List.of(a, b), s.windows());
            return null;
        });
    }

    @Test
    void fremdeDateienWerdenVorDemErsetzenGemeldetUndKaputteUebergangen() throws Exception {
        Files.writeString(dir.resolve("Verwaltung.fxml"), "kaputt");
        Studio s = studio("anmeldung");
        run(() -> {
            s.addWindow(Shell.template("verwaltung"));
            s.show(s.windows().get(0));
            assertEquals(List.of("Verwaltung.fxml"), s.clashes(dir, s.doc()));
            return null;
        });
        Files.writeString(dir.resolve("ok.fxml"), FxmlWriter.export(Shell.template("leer")));
        run(() -> {
            assertEquals(List.of("Verwaltung.fxml"), Project.open(dir.resolve("ok.fxml"), s));
            assertEquals(1, s.windows().size());
            return null;
        });
    }

    @Test
    void geruestOeffnetDasZielfenster() throws Exception {
        Doc d = Shell.template("anmeldung");
        d.root.children.get(1).children.get(5).set("onAction", "#weiter").set(Studio.LINK, "Haupt.fxml");
        String java = ControllerWriter.write(d);
        assertTrue(java.contains("FXMLLoader.load(getClass().getResource(\"Haupt.fxml\"))"), java);
        assertTrue(java.contains("import java.io.IOException;"));
    }

    // ---------------------------------------------------------------- Sicherung

    @Test
    void sicherungUeberstehtDenAbsturzUndVerschwindetNachDemSpeichern() throws Exception {
        Path at = dir.resolve("sicherung");
        Path file = dir.resolve("Fenster.fxml");
        Studio s = studio("leer");
        Backup own = new Backup(at);
        run(() -> {
            own.keep(s);
            assertFalse(Files.exists(at));
            s.save(file);
            s.add(Catalog.create("Button"));
            s.addWindow(Shell.template("anmeldung"));
            s.setShared(".button", "-fx-text-fill", "red");
            own.keep(s);
            return null;
        });
        assertEquals(List.of(), new Backup(at).left(), "Ein laufendes Programm gilt nicht als abgestürzt");
        // So sieht die Datei eines Programms aus, das es nicht mehr gibt.
        Path mine;
        try (var f = Files.list(at)) {
            mine = f.findFirst().orElseThrow();
        }
        Files.move(mine, at.resolve("999999999-1-a.sicherung"));
        Files.writeString(at.resolve("999999998-1-b.sicherung"), "Unsinn");
        Backup next = new Backup(at);
        assertEquals(1, next.left().size());
        assertEquals(List.of("Fenster.fxml", "Anmeldung.fxml"), next.left().get(0).titles());
        Studio t = studio("leer");
        run(() -> {
            next.restore(next.left().get(0), t);
            assertEquals(2, t.windows().size());
            assertEquals("Anmeldung.fxml", t.doc().title);
            assertEquals("Button", t.windows().get(0).root.children.get(0).type);
            assertEquals("red", Css.get(t.doc().sheet.text, ".button", "-fx-text-fill"));
            assertTrue(t.dirty(t.windows().get(0)) && t.dirty(t.windows().get(1)));
            assertTrue(next.left().isEmpty());
            t.save(dir.resolve("Anmeldung.fxml"));
            assertFalse(t.dirty());
            next.keep(t);
            return null;
        });
        try (var f = Files.list(at)) {
            assertEquals(List.of("999999998-1-b.sicherung"), f.map(p -> p.getFileName().toString()).toList());
        }
        assertEquals("Button", FxmlReader.read(file).root.children.get(0).type);
    }
}
