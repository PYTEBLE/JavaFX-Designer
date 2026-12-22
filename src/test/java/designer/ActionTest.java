package designer;

import static org.junit.jupiter.api.Assertions.*;

import designer.model.Action;
import designer.model.Checks;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import designer.model.Rendered;
import designer.ui.Shell;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DialogPane;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Quellcode bearbeiten, Fenster importieren, Eingaben prüfen und Dialoge. */
class ActionTest {
    @TempDir
    Path dir;

    private static Doc window(String template, String title) throws Exception {
        Doc d = Platform.isFxApplicationThread() ? Shell.template(template) : Fx.on(() -> Shell.template(template));
        d.title = title;
        return d;
    }

    private static Element id(Doc d, String id) {
        Element[] hit = {null};
        d.root.walk(e -> hit[0] = id.equals(e.get("fx:id")) ? e : hit[0]);
        return hit[0];
    }

    @Test
    void getippterQuellcodeAendertDasFenster() throws Exception {
        Fx.on(() -> {
            Studio s = new Studio(window("anmeldung", "Anmeldung.fxml"));
            Element button = id(s.doc(), "anmelden");
            s.select(button);
            String before = FxmlWriter.export(s.doc());
            assertNull(s.source(before.replace("text=\"Anmelden\"", "text=\"Los\"").replace("<HBox", "<!-- Kopf -->\n<HBox").replace("prefWidth=\"900\"", "prefWidth=\"800\"")));
            assertEquals("Los", s.selected().get("text"), "Die Auswahl bleibt beim selben Element");
            assertEquals(button.uid, s.selected().uid);
            assertEquals(800, s.doc().width());
            assertNotNull(s.rendered().node(s.selected()));
            String now = FxmlWriter.export(s.doc());
            assertNotNull(s.source(now.replace("</HBox>", "")), "Kaputtes XML wird begründet abgelehnt");
            assertNotNull(s.source(now.replace("text=\"Los\"", "txet=\"Los\"")), "Unbekannte Eigenschaften auch");
            assertNotNull(s.source(""));
            assertEquals(now, FxmlWriter.export(s.doc()));
            s.undo();
            assertEquals(before, FxmlWriter.export(s.doc()));
            return null;
        });
    }

    @Test
    void neueElementeImQuellcodeVerschiebenDieKennungenNicht() throws Exception {
        Fx.on(() -> {
            Studio s = new Studio(window("anmeldung", "Anmeldung.fxml"));
            int uid = id(s.doc(), "passwort").uid;
            assertNull(s.source(FxmlWriter.export(s.doc()).replace("<PasswordField", "<TextField fx:id=\"mail\"/><PasswordField")));
            assertEquals(uid, id(s.doc(), "passwort").uid);
            List<Integer> all = new ArrayList<>();
            s.doc().root.walk(e -> all.add(e.uid));
            assertEquals(all.size(), all.stream().distinct().count());
            s.undo();
            assertNull(id(s.doc(), "mail"));
            return null;
        });
    }

    @Test
    void importeUndKommentareUeberstehenRueckgaengig() throws Exception {
        Fx.on(() -> {
            Studio s = new Studio(window("leer", "A.fxml"));
            String xml = "<?import de.firma.Karte?>\n<?import javafx.scene.layout.*?>\n<!-- oben -->\n<VBox xmlns:fx=\"http://javafx.com/fxml\">\n<children><!-- erst --><Karte/><Pane/><!-- zuletzt --></children></VBox>";
            assertNull(s.source(xml));
            String out = FxmlWriter.export(s.doc());
            for (String part : List.of("<!-- oben -->", "<!-- erst -->", "<!-- zuletzt -->", "<?import de.firma.Karte?>")) assertTrue(out.contains(part), out);
            assertEquals(out, FxmlWriter.export(FxmlReader.parse(out)));
            assertTrue(out.indexOf("erst") < out.indexOf("<Karte") && out.indexOf("zuletzt") > out.indexOf("<Pane"), out);
            int[] p = FxmlWriter.place(s.doc(), s.doc().root.children.get(1));
            assertEquals("<Pane/>", out.substring(p[0], p[1]));
            s.undo();
            assertFalse(FxmlWriter.export(s.doc()).contains("Karte"));
            s.redo();
            assertEquals(out, FxmlWriter.export(s.doc()));
            return null;
        });
    }

    @Test
    void importierteFensterBehaltenAussehenUndDateien() throws Exception {
        Path old = Files.createDirectories(dir.resolve("alt/css"));
        Files.writeString(old.resolve("firma.css"), ".button { -fx-background-image: url('muster.png'); }");
        for (String f : List.of("css/muster.png", "logo.png")) Files.write(dir.resolve("alt").resolve(f), Shell.class.getResourceAsStream("/designer/icon.png").readAllBytes());
        String xml = "<?import javafx.scene.control.*?><?import javafx.scene.image.*?><?import javafx.scene.layout.*?>"
                + "<VBox xmlns:fx=\"http://javafx.com/fxml\" stylesheets=\"@css/firma.css\" fx:controller=\"alt.Haupt\"><ImageView><image><Image url=\"@logo.png\"/></image></ImageView><Button text=\"A\" userData=\"Fenster.fxml\"/></VBox>";
        Path file = Files.writeString(dir.resolve("alt/Fenster.fxml"), xml), broken = Files.writeString(dir.resolve("alt/Kaputt.fxml"), "<VBox>");
        Fx.on(() -> {
            Studio s = new Studio(Shell.fresh("leer"));
            assertEquals("Fenster.fxml", s.doc().title);
            assertEquals(1, Project.bring(List.of(file, broken), s).size());
            assertEquals(2, s.windows().size());
            assertEquals("Fenster2.fxml", s.doc().title);
            assertNull(s.doc().file, "Es ist eine Kopie");
            assertEquals("Fenster2.fxml", Action.of(s.doc().root.children.get(1)).text(), "Der Verweis auf sich selbst zieht mit");
            assertEquals("alt.Haupt", s.doc().controller);
            assertEquals(1, s.rendered().root.getStylesheets().size());
            Path to = dir.resolve("neu");
            Exporter.Result r = Exporter.run(new Exporter.Options(true, true, true, true, s.windows(), s.doc(), "Neu", "app"), to);
            assertEquals(List.of(), List.copyOf(r.missing()));
            Path res = to.resolve("src/main/resources/app");
            for (String f : List.of("stile/firma.css", "stile/muster.png", "bilder/logo.png")) assertTrue(Files.exists(res.resolve(f)), f);
            String out = Files.readString(res.resolve("Fenster2.fxml"));
            assertTrue(out.contains("stylesheets=\"@stile/firma.css\"") && out.contains("url=\"@bilder/logo.png\""), out);
            s.undo();
            assertEquals(1, s.windows().size());
            return null;
        });
        assertEquals(xml, Files.readString(file));
    }

    @Test
    void regelnUndAktionenStehenLesbarImFxml() {
        for (Action.Kind k : Action.Kind.values()) for (boolean check : new boolean[] {false, true}) {
            String text = k == Action.Kind.NONE || k == Action.Kind.CLOSE ? "" : k == Action.Kind.WINDOW || k == Action.Kind.DIALOG ? "Mein Kunde.fxml" : "Sicher; wirklich?\nDatei: x.fxml";
            Element e = new Element("Button");
            Action a = new Action(check, k, text);
            a.to(e);
            assertEquals(a, Action.of(e), () -> e.get("userData"));
        }
        assertEquals(Action.NOTHING, Action.of(new Element("Button").set("userData", "eigenes")));
        Element f = new Element("TextField");
        Checks.Rule r = new Checks.Rule(true, Checks.Content.MAIL, 6);
        Checks.set(f, r);
        assertEquals("Pflichtfeld; E-Mail; ab 6 Zeichen", f.get("userData"));
        assertEquals(r, Checks.of(f));
        assertNull(Checks.of(new Element("TextField").set("userData", "eigenes")));
        Element e = new Element("Button").set("userData", "Eingaben prüfen; Dialog: A.fxml");
        Action.retarget(e, "A.fxml", "B.fxml");
        assertEquals("Eingaben prüfen; Dialog: B.fxml", e.get("userData"));
        Action.retarget(e, "B.fxml", null);
        assertEquals("Eingaben prüfen", e.get("userData"));
    }

    private static Doc everything() throws Exception {
        String xml = "<?import javafx.scene.control.*?><?import javafx.scene.layout.*?><VBox xmlns:fx=\"http://javafx.com/fxml\">"
                + "<TextField fx:id=\"name\" userData=\"Pflichtfeld\"/><TextField fx:id=\"menge\" userData=\"Zahl\" style=\"-fx-opacity: 1\"/><TextField promptText=\"E-Mail\" userData=\"E-Mail; ab 8 Zeichen\"/>"
                + "<PasswordField fx:id=\"pw\" userData=\"ab 4 Zeichen\"/><CheckBox fx:id=\"agb\" userData=\"Pflichtfeld\"/><ComboBox fx:id=\"land\" userData=\"Pflichtfeld\"/><ChoiceBox fx:id=\"wahl\" userData=\"Pflichtfeld\"/><DatePicker fx:id=\"tag\" userData=\"Pflichtfeld\"/>"
                + "<Button fx:id=\"sichern\" text=\"Sichern\" userData=\"Eingaben prüfen; Hinweis: Alles &quot;gut&quot;.&#10;Danke.\"/><Button fx:id=\"weg\" text=\"Weg\" userData=\"Frage: Wirklich löschen?\"/>"
                + "<Button fx:id=\"neu\" text=\"Neu\" userData=\"Dialog: Kontakt.fxml\"/><Label fx:id=\"zu\" text=\"Zu\" userData=\"Schließen\"/><Button fx:id=\"nur\" text=\"Nur\" userData=\"Eingaben prüfen\"/></VBox>";
        Doc d = Fx.on(() -> FxmlReader.parse(xml));
        d.title = "Haupt.fxml";
        return d;
    }

    private static Stage top(Stage not) {
        return Window.getWindows().stream().filter(w -> w instanceof Stage && w != not).map(w -> (Stage) w).reduce((a, b) -> b).orElse(null);
    }

    @Test
    void exportierteFensterPruefenUndOeffnenDialoge() throws Exception {
        Path root = dir.resolve("ziel"), classes = Files.createDirectories(dir.resolve("klassen"));
        Doc main = everything(), contact = window("dialog", "Kontakt.fxml");
        Exporter.Result r = Fx.on(() -> Exporter.run(new Exporter.Options(true, true, true, true, List.of(main, contact), main, "Probe", "de.probe"), root));
        assertTrue(r.written().contains("src/main/java/de/probe/KontaktController.java"), r.written()::toString);
        ExportTest.compile(root, classes);
        try (var loader = new URLClassLoader(new java.net.URL[] {classes.toUri().toURL(), root.resolve("src/main/resources").toUri().toURL()}, getClass().getClassLoader())) {
            Fx.on(() -> {
                ClassLoader before = FXMLLoader.getDefaultClassLoader();
                FXMLLoader.setDefaultClassLoader(loader);
                Stage stage = new Stage();
                try {
                    Parent p = FXMLLoader.load(loader.getResource("de/probe/Haupt.fxml"));
                    stage.setScene(new Scene(p));
                    stage.show();
                    Button save = (Button) p.lookup("#sichern");
                    TextField name = (TextField) p.lookup("#name"), amount = (TextField) p.lookup("#menge");
                    amount.setText("viele");
                    save.fire();
                    assertTrue(name.getStyle().contains("#e5484d") && amount.getStyle().contains("#e5484d"));
                    assertFalse(p.lookup("#eMail").getStyle().contains("#e5484d"), "Leer ist hier erlaubt");
                    assertNull(top(stage), "Solange etwas fehlt, geht es nicht weiter");
                    name.setText("Alex");
                    amount.setText("3,5");
                    ((javafx.scene.control.CheckBox) p.lookup("#agb")).setSelected(true);
                    for (String id : List.of("#land", "#wahl")) {
                        @SuppressWarnings("unchecked")
                        var value = (javafx.beans.property.Property<Object>) p.lookup(id).getClass().getMethod("valueProperty").invoke(p.lookup(id));
                        value.setValue("x");
                    }
                    ((javafx.scene.control.DatePicker) p.lookup("#tag")).setValue(java.time.LocalDate.now());
                    // showAndWait hält hier an; der Blick auf den Dialog kommt deshalb aus der Warteschlange.
                    List<String> seen = new ArrayList<>();
                    Runnable look = () -> Platform.runLater(() -> {
                        Stage t = top(stage);
                        seen.add(t.getScene().getRoot() instanceof DialogPane d ? d.getContentText() + d.getButtonTypes().size() : t.getTitle());
                        t.close();
                    });
                    look.run();
                    save.fire();
                    assertEquals("-fx-opacity: 1", amount.getStyle());
                    look.run();
                    ((Button) p.lookup("#weg")).fire();
                    look.run();
                    ((Button) p.lookup("#neu")).fire();
                    assertEquals(List.of("Alles \"gut\".\nDanke.1", "Wirklich löschen?2", "Kontakt"), seen);
                    p.lookup("#zu").getOnMouseClicked().handle(new javafx.scene.input.MouseEvent(p.lookup("#zu"), p.lookup("#zu"), javafx.scene.input.MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, null, 1,
                            false, false, false, false, false, false, false, false, false, false, null));
                    assertFalse(stage.isShowing());
                } finally {
                    stage.hide();
                    FXMLLoader.setDefaultClassLoader(before);
                }
                return null;
            });
        }
    }

    @Test
    void vorschauPrueftWieDerController() throws Exception {
        Doc d = everything();
        Fx.on(() -> {
            Rendered r = Rendered.of(d);
            List<Element> f = Checks.in(d);
            assertEquals(8, f.size());
            assertEquals("Bitte ausfüllen.", Checks.problem(f.get(0), r.object(f.get(0))));
            for (int i = 1; i < 4; i++) assertNull(Checks.problem(f.get(i), r.object(f.get(i))), "Leer ist erlaubt, wenn nichts Pflicht ist");
            for (int i = 4; i < 8; i++) assertNotNull(Checks.problem(f.get(i), r.object(f.get(i))));
            TextField mail = (TextField) r.object(f.get(2));
            mail.setText("a@b");
            assertEquals("Bitte eine E-Mail-Adresse eingeben.", Checks.problem(f.get(2), mail));
            mail.setText("a@b.at");
            assertEquals("Mindestens 8 Zeichen.", Checks.problem(f.get(2), mail));
            return null;
        });
    }

    @Test
    void vorhandeneControllerBekommenPruefungOhneVerlust() throws Exception {
        Doc d = window("anmeldung", "Anmeldung.fxml");
        d.controller = "AnmeldungController";
        id(d, "anmelden").set("onAction", "#onAnmelden");
        id(d, "vergessen").set("onAction", "#onVergessen");
        Exporter.Options o = new Exporter.Options(false, true, false, true, List.of(d), d, "", "");
        Fx.on(() -> Exporter.run(o, dir));
        Path java = dir.resolve("AnmeldungController.java");
        Files.writeString(java, Files.readString(java).replace("onAnmelden(ActionEvent event) {\n", "onAnmelden(ActionEvent event) {\n        String s = \"}\"; // } meins\n"));
        id(d, "benutzer").set("userData", "Pflichtfeld");
        id(d, "anmelden").set("userData", "Eingaben prüfen; Hinweis: Hallo");
        id(d, "vergessen").set("userData", "Frage: Neues Passwort?");
        Exporter.Result r = Fx.on(() -> Exporter.run(o, dir));
        String now = Files.readString(java);
        assertEquals(List.of("onAnmelden"), r.open(), "Nur eigener Code bleibt offen");
        assertTrue(now.contains("if (!eingabenPruefen()) return;\n        String s = \"}\"; // } meins") && now.contains("\"Neues Passwort?\"") && now.contains("benutzer.getText().isBlank()"), now);
        ExportTest.compile(dir, Files.createDirectories(dir.resolve("aus")));
        id(d, "passwort").set("userData", "ab 8 Zeichen");
        Fx.on(() -> Exporter.run(o, dir));
        String next = Files.readString(java);
        assertTrue(next.contains("passwort.getText().length() < 8"), next);
        assertEquals(2, next.split("eingabenPruefen\\(\\)", -1).length - 1, next);
        Fx.on(() -> Exporter.run(o, dir));
        assertEquals(next, Files.readString(java));
        ExportTest.compile(dir, dir.resolve("aus"));
    }
}
