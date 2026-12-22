package designer;

import designer.model.Element;
import designer.model.FxmlWriter;
import designer.ui.Shell;
import java.io.File;
import java.util.concurrent.Callable;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.robot.Robot;
import javafx.stage.Stage;

/** Bedient das Programm mit echter Maus und Tastatur und legt Bilder ab. Kein Teil des Testlaufs. */
public final class Drive {
    static Stage stage;
    static Shell shell;
    static Studio studio;
    static Robot robot;
    static File dir;

    public static void main(String[] a) throws Exception {
        dir = new File(a[0]);
        dir.mkdirs();
        java.nio.file.Path home = java.nio.file.Files.createTempDirectory("designer");
        System.setProperty("designer.daten", home.toString());
        Fx.on(() -> {
            App.loadFonts();
            studio = new Studio(Shell.fresh("leer"));
            stage = new Stage();
            shell = new Shell(stage, studio);
            stage.setScene(new Scene(shell, 1480, 920));
            stage.setX(0);
            stage.setY(0);
            shell.showStart(true);
            stage.show();
            robot = new Robot();
            return null;
        });
        pause(700);
        // Mit einem zweiten Argument läuft nur der zweite Teil.
        if (a.length > 1) {
            Fx.on(() -> { shell.showStart(false); return null; });
            fire("Helle oder dunkle Oberfläche");
            if (a[1].equals("teil3")) export(home);
            else extras(home);
            System.out.println("fertig");
            Platform.exit();
            return;
        }
        shot("1-start");
        press(KeyCode.ESCAPE);
        // Knopf aus der Leiste auf die Leinwand ziehen
        Point2D from = tile("VBox");
        drag(from, new Point2D(700, 350));
        Element box = studio.selected();
        check(box != null && box.type.equals("VBox"), "VBox abgelegt");
        shot("2-suche");
        drag(tile("Button"), at(box));
        check(studio.selected().type.equals("Button") && studio.selected().parent == box, "Knopf liegt in der VBox");
        drag(tile("HBox"), at(box));
        shot("2-gebaut");
        // Verschieben im freien Behälter: an der Kante der VBox anfassen
        double x = box.num("layoutX", 0);
        Fx.on(() -> { studio.select(box); return null; });
        Point2D c = at(box);
        Fx.on(() -> { robot.keyPress(KeyCode.ALT); return null; });
        drag(c, c.add(81, 43));
        Fx.on(() -> { robot.keyRelease(KeyCode.ALT); return null; });
        check(studio.selected().num("layoutX", 0) > x, "VBox verschoben: " + x + " nach " + studio.selected().num("layoutX", 0));
        String moved = FxmlWriter.export(studio.doc());
        combo(KeyCode.Z);
        check(!moved.equals(FxmlWriter.export(studio.doc())), "Rückgängig nimmt das Verschieben als einen Schritt zurück");
        combo(KeyCode.Y);
        check(moved.equals(FxmlWriter.export(studio.doc())), "Wiederholen");
        press(KeyCode.DELETE);
        check(studio.doc().root.children.isEmpty(), "Löschen");
        combo(KeyCode.K);
        press(KeyCode.ESCAPE);
        open("leer");
        drag(tile("Slider"), new Point2D(600, 400));
        Element sl = studio.selected();
        Point2D corner = Fx.on(() -> { var n = studio.rendered().node(sl); return n.localToScene(n.getLayoutBounds().getMaxX(), n.getLayoutBounds().getCenterY()); });
        drag(corner, corner.add(80, 0));
        check(sl.num("prefWidth", 0) > 200, "Breite gezogen: " + sl.get("prefWidth"));
        double before = Fx.on(() -> shell.canvas().testWidthProperty().get());
        Point2D g = Fx.on(() -> { Node n = shell.lookup(".frame-grip"); return n.localToScene(18, 18); });
        drag(g, g.add(-60, -40));
        double after = Fx.on(() -> shell.canvas().testWidthProperty().get());
        check(after < before, "Testfenster gezogen: " + before + " nach " + after);
        check(studio.doc().width() == 960, "Startgröße bleibt dabei unverändert");
        open("verwaltung");
        Element table = studio.doc().root.childrenIn("center").get(0).children.get(0), split = table.parent;
        button("Gliederung");
        Point2D a1 = rowOf(table), b1 = rowOf(split.children.get(1));
        drag(a1, b1.add(0, 10));
        check(split.children.get(1).type.equals("TableView") || studio.doc().root.childrenIn("center").get(0).children.get(1).children.contains(table), "In der Gliederung umgehängt");
        shot("3-umgehaengt");
        combo(KeyCode.Z);
        shot("3-verwaltung");
        Element grid = studio.doc().root.childrenIn("center").get(0).children.get(1);
        Fx.on(() -> { studio.select(grid); return null; });
        shot("4-raster");
        open("einstellungen");
        Element pane = studio.doc().root.childrenIn("center").get(0).children.get(0);
        Fx.on(() -> { studio.select(pane); return null; });
        shot("5-abstand");
        Fx.on(() -> { studio.select(pane.children.get(1).children.get(0)); return null; });
        shot("6-waechst");
        open("anmeldung");
        Element btn = studio.doc().root.children.get(1).children.get(5);
        Point2D p = Fx.on(() -> shell.canvas().centerInScene(btn));
        click(p, 2);
        type("Los");
        press(KeyCode.ENTER);
        check("Los".equals(btn.get("text")), "Text direkt geändert: " + btn.get("text"));
        shot("7-anmeldung");
        for (int[] s : new int[][] {{1920, 1040}, {1180, 720}, {900, 640}, {760, 540}}) {
            Fx.on(() -> { stage.setWidth(s[0]); stage.setHeight(s[1]); return null; });
            shot("8-" + s[0]);
        }
        Fx.on(() -> { stage.setWidth(900); stage.setHeight(640); return null; });
        pause(200);
        click(Fx.on(() -> { Node n = shell.lookupAll(".tool").stream().filter(b -> b.getAccessibleText() != null && b.getAccessibleText().startsWith("FXML ein")).findFirst().get(); return n.localToScene(10, 10); }), 1);
        click(Fx.on(() -> { Node n = shell.lookupAll(".seg").stream().filter(b -> b instanceof javafx.scene.control.Button hb && hb.getText().equals("FXML")).findFirst().get(); return n.localToScene(10, 10); }), 1);
        shot("8-quelltext");
        press(KeyCode.F5);
        pause(300);
        check(javafx.stage.Window.getWindows().size() == 2, "Vorschau öffnet ein eigenes Fenster");
        Fx.on(() -> { studio.select((Element) null); return null; });
        Fx.on(() -> { stage.setWidth(1480); stage.setHeight(920); return null; });
        shot("9-dokument");
        Fx.on(() -> { shell.lookupAll(".tool").stream().filter(b -> "Helle oder dunkle Oberfläche".equals(b.getAccessibleText())).map(b -> (javafx.scene.control.Button) b).findFirst().get().fire(); studio.select(studio.doc().root.children.get(1)); return null; });
        shot("9-andere-ansicht");
        Fx.on(() -> { javafx.stage.Window.getWindows().stream().filter(w -> w != stage).toList().forEach(javafx.stage.Window::hide); return null; });
        extras(home);
        Fx.on(() -> { stage.setWidth(1480); stage.setHeight(920); return null; });
        export(home);
        System.out.println("fertig");
        Platform.exit();
    }

    /** Stile, Mehrfachauswahl, eigene Bausteine, mehrere Fenster, Sicherung. */
    static void extras(java.nio.file.Path home) throws Exception {
        fire("Helle oder dunkle Oberfläche");
        open("anmeldung");
        button("Bausteine");
        shot("c-anfang");
        for (String t : new String[] {"Nacht", "Beere", "Neon", "Fenster 95"}) {
            style(t);
            shot("c-" + t);
        }
        check("Fenster 95".equals(designer.model.Theme.current(studio.doc().sheet.text)), "Stil gewechselt");
        combo(KeyCode.Z);
        check("Neon".equals(designer.model.Theme.current(studio.doc().sheet.text)), "Rückgängig holt den vorigen Stil zurück");
        open("leer");
        Element[] b = new Element[3];
        double[][] at = {{80, 80}, {260, 150}, {420, 110}};
        Fx.on(() -> {
            for (int i = 0; i < 3; i++) {
                b[i] = designer.model.Catalog.create("Button").set("text", new String[] {"Speichern", "Abbrechen", "Weiter"}[i]);
                studio.insert(b[i], studio.doc().root, "children", i, java.util.Map.of("layoutX", "" + at[i][0], "layoutY", "" + at[i][1]));
            }
            return null;
        });
        // Rahmen vom Hintergrund aus aufziehen
        drag(at(b[0]).add(-70, -50), at(b[2]).add(80, 80));
        check(studio.selection().size() == 3, "Rahmen wählt alle drei: " + studio.selection().size());
        shot("a-mehrere");
        fire("Obere Kanten ausrichten");
        fire("Quer gleichmäßig verteilen");
        check(b[1].num("layoutY", 0) == b[0].num("layoutY", 1), "Ausgerichtet: " + b[1].get("layoutY"));
        double x0 = b[0].num("layoutX", 0), x2 = b[2].num("layoutX", 0);
        drag(at(b[1]), at(b[1]).add(0, 160));
        check(b[0].num("layoutX", 0) - x0 == b[2].num("layoutX", 0) - x2 && b[0].num("layoutY", 0) > 150, "Alle drei zusammen verschoben");
        click(at(b[1]), 1);
        check(studio.selection().size() == 1 && studio.selected() == b[1], "Klick in die Gruppe wählt nur dieses");
        Fx.on(() -> { robot.keyPress(KeyCode.CONTROL); return null; });
        click(at(b[2]), 1);
        Fx.on(() -> { robot.keyRelease(KeyCode.CONTROL); return null; });
        check(studio.selection().size() == 2, "Strg Klick nimmt dazu");
        // Alle Knöpfe gemeinsam gestalten
        click(at(b[0]), 1);
        button("Aussehen");
        button("Alle Knöpfe");
        Fx.on(() -> { studio.setShared(".button", "-fx-background-color", "#1f6feb"); studio.setShared(".button", "-fx-text-fill", "white"); studio.setShared(".button", "-fx-background-radius", "8"); return null; });
        button("Maus darauf");
        button("Etwas dunkler als normal");
        shot("a-stil-hover");
        check(studio.doc().sheet.text.contains(".button:hover"), "Hover steht in der Vorlage");
        button("CSS");
        shot("a-css");
        button("Gliederung");
        Fx.on(() -> { studio.select((Element) null); return null; });
        shot("a-dokument");
        // Eigener Baustein
        Fx.on(() -> { studio.select(java.util.List.of(b)); studio.wrap("HBox"); return null; });
        Element bar = studio.selected();
        shot("a-behaelter");
        button("Aufbau");
        Fx.on(() -> { shell.lookupAll(".s-field").stream().filter(n -> "Name, etwa Kopfzeile".equals(n.getAccessibleText())).map(n -> (javafx.scene.control.TextField) n).findFirst().get().setText("Knopfzeile"); return null; });
        for (Node n : Fx.on(() -> shell.lookupAll(".s-btn").toArray(new Node[0]))) {
            if (n instanceof javafx.scene.control.Button k && k.getText().equals("Speichern") && !k.getStyleClass().contains("tool")) Fx.on(() -> { k.fire(); return null; });
        }
        check(new Blocks().all().size() == 1, "Baustein gespeichert");
        // Zweites Fenster
        fire("Weiteres Fenster für dieses Projekt");
        shot("a-weiteres");
        click(Fx.on(() -> { Node n = (Node) shell.lookupAll(".start-card").toArray()[1]; return n.localToScene(60, 60); }), 1);
        check(studio.windows().size() == 2 && studio.doc().title.equals("Anmeldung.fxml"), "Zweites Fenster: " + studio.doc().title);
        Element login = studio.doc().root.children.get(1).children.get(5), form = login.parent;
        int kids = form.children.size();
        button("Bausteine");
        combo0();
        Point2D from = own();
        drag(from, at(login).add(0, 30));
        check(form.children.size() == kids + 1 && form.children.stream().anyMatch(e -> e.type.equals("HBox")), "Baustein im zweiten Fenster abgelegt");
        click(at(login), 1);
        button("Verhalten");
        button("Fenster");
        shot("a-fenster");
        fire("Helle oder dunkle Oberfläche");
        button("Aussehen");
        click(at(form.children.stream().filter(e -> e.type.equals("HBox")).findFirst().get().children.get(0)), 1);
        button("Alle Knöpfe");
        button("Maus darauf");
        shot("a-dunkel");
        Fx.on(() -> { studio.rendered().root.lookup(".text-field").requestFocus(); return null; });
        pause(150);
        check(!(Fx.on(() -> stage.getScene().getFocusOwner()) instanceof javafx.scene.control.TextField), "Felder im Entwurf bekommen die Tastatur nicht");
        fire("Helle oder dunkle Oberfläche");
        check("Fenster.fxml".equals(login.get(Studio.LINK)), "Knopf öffnet: " + login.get(Studio.LINK));
        press(KeyCode.F5);
        pause(400);
        Stage pre = (Stage) Fx.on(() -> javafx.stage.Window.getWindows().stream().filter(w -> w != stage).findFirst().get());
        Fx.on(() -> { pre.setX(200); pre.setY(100); return null; });
        pause(200);
        Point2D hit = Fx.on(() -> {
            Node n = pre.getScene().getRoot().lookupAll(".button").stream().map(k -> (javafx.scene.control.Button) k).filter(k -> k.getText().equals(login.get("text"))).findFirst().get();
            return n.localToScreen(n.getLayoutBounds().getCenterX(), n.getLayoutBounds().getCenterY());
        });
        Fx.on(() -> { robot.mouseMove(hit); return null; });
        pause(300);
        Fx.on(() -> javax.imageio.ImageIO.write(SwingFXUtils.fromFXImage(pre.getScene().snapshot(null), null), "png", new File(dir, "a-vorschau-hover.png")));
        Fx.on(() -> { robot.mouseClick(MouseButton.PRIMARY); return null; });
        pause(400);
        check(pre.getTitle().equals("Vorschau: Fenster.fxml"), "In der Vorschau durchgeklickt: " + pre.getTitle());
        Fx.on(() -> { pre.hide(); return null; });
        combo(KeyCode.TAB);
        check(studio.doc().title.equals("Fenster.fxml"), "Strg Tab wechselt das Fenster");
        // Sicherung: warten, bis geschrieben ist, dann wie nach einem Absturz neu starten
        pause(1900);
        java.nio.file.Path save;
        try (var f = java.nio.file.Files.list(home.resolve("sicherung"))) { save = f.findFirst().orElse(null); }
        check(save != null, "Sicherung geschrieben");
        java.nio.file.Files.move(save, save.resolveSibling("999999999-1-a.sicherung"));
        Fx.on(() -> {
            studio = new Studio(Shell.fresh("leer"));
            shell = new Shell(stage, studio);
            stage.getScene().setRoot(shell);
            shell.showStart(true);
            return null;
        });
        shot("a-absturz");
        button("Wiederherstellen");
        check(studio.windows().size() == 2 && studio.doc().sheet.text.contains(".button:hover"), "Nach dem Absturz ist alles wieder da");
        shot("a-wieder-da");
        for (int[] s : new int[][] {{1920, 1040}, {1180, 720}, {900, 640}, {760, 540}}) {
            Fx.on(() -> { stage.setWidth(s[0]); stage.setHeight(s[1]); studio.select(java.util.List.copyOf(studio.doc().root.children)); return null; });
            if (s[0] == 760) fire("FXML ein- und ausblenden");
            shot("b-" + s[0]);
        }
    }

    /** Controller, Symbole, Diagramme, eigene Stile und der Export. */
    static void export(java.nio.file.Path home) throws Exception {
        open("verwaltung");
        Fx.on(() -> { studio.select((Element) null); return null; });
        check(box("Controller hinzufügen", 0), "Häkchen beim Fenster");
        check("VerwaltungController".equals(studio.doc().controller), "Vorschlag: " + studio.doc().controller);
        shot("e-controller");
        combo(KeyCode.Z);
        check(studio.doc().controller == null, "Rückgängig nimmt den Controller weg");
        Element neu = studio.doc().root.childrenIn("top").get(0).children.get(3);
        click(at(neu), 1);
        check(box("Methode hinzufügen", 0), "Häkchen beim Knopf");
        check("#onNeu".equals(neu.get("onAction")) && studio.doc().controller != null, "Methode " + neu.get("onAction") + ", Controller " + studio.doc().controller);
        pause(200);
        button("Symbol wählen");
        type("plus");
        shot("e-symbole");
        fire("Symbol Plus");
        check("plus".equals(neu.get("#icon")), "Symbol gewählt: " + neu.get("#icon"));
        Element split = studio.doc().root.childrenIn("center").get(0);
        Element form = split.children.get(1);
        Fx.on(() -> { studio.edit(null, () -> { form.detach(); Element v = new Element("VBox").set("spacing", "12").set("#padding", "16 16 16 16"); split.add("items", v); }); return null; });
        Element side = studio.doc().root.childrenIn("center").get(0).children.get(1);
        drag(tile("BarChart"), at(side));
        check(studio.selected().type.equals("BarChart"), "Diagramm abgelegt");
        Element bar = studio.selected();
        Fx.on(() -> { studio.setAttr(bar, "title", "Aufträge je Monat"); studio.setAttr(bar, "VBox.vgrow", "ALWAYS"); return null; });
        drag(tile("PieChart"), at(side).add(0, 120));
        check(studio.selected().type.equals("PieChart"), "Kreisdiagramm abgelegt");
        Fx.on(() -> { studio.select(bar); return null; });
        shot("e-diagramme");
        for (String t : new String[] {"Nacht", "Beere"}) { style(t); shot("e-diagramme-" + t); }
        Fx.on(() -> { studio.setShared(".button", "-fx-background-radius", "4"); return null; });
        button("Als eigenen Stil speichern");
        type("firma");
        press(KeyCode.ENTER);
        check("firma".equals(designer.model.Theme.current(studio.doc().sheet.text)), "Eigener Stil gespeichert");
        fire("Weiteres Fenster für dieses Projekt");
        click(Fx.on(() -> { Node n = (Node) shell.lookupAll(".start-card").toArray()[1]; return n.localToScene(60, 60); }), 1);
        shot("e-stil");
        Element login = studio.doc().root.children.get(1).children.get(5);
        Fx.on(() -> { studio.setAttr(login, Studio.LINK, "Verwaltung.fxml"); return null; });
        combo(KeyCode.E);
        shot("e-export");
        button("Ganzes Projekt");
        button("Anmeldung");
        shot("e-export-projekt");
        for (int[] s : new int[][] {{760, 540}, {1480, 920}}) {
            Fx.on(() -> { stage.setWidth(s[0]); stage.setHeight(s[1]); return null; });
            if (s[0] == 760) shot("e-export-760");
        }
        java.nio.file.Path to = java.nio.file.Files.createDirectories(dir.toPath().resolve("export"));
        Fx.on(() -> { shell.export(to); return null; });
        check(java.nio.file.Files.exists(to.resolve("MeineApp/pom.xml")), "Projekt exportiert");
        shot("e-fertig");
    }

    static boolean box(String text, int i) throws Exception {
        Point2D p = Fx.on(() -> shell.lookupAll(".s-check").stream().filter(n -> n instanceof javafx.scene.control.CheckBox c && c.getText().equals(text)).skip(i).findFirst().map(n -> n.localToScene(8, n.getLayoutBounds().getHeight() / 2)).orElse(null));
        if (p == null) return false;
        click(p, 1);
        pause(100);
        return true;
    }

    static void combo0() throws Exception {
        Fx.on(() -> { combo1(); return null; });
    }

    static void combo1() {
        for (Node n : shell.lookupAll(".jump")) if (((javafx.scene.control.Button) n).getText().equals("Eigene")) ((javafx.scene.control.Button) n).fire();
    }

    static Point2D own() throws Exception {
        pause(200);
        return Fx.on(() -> shell.lookupAll(".tile").stream().filter(n -> n.getAccessibleText().startsWith("Knopfzeile")).findFirst().get().localToScene(20, 60));
    }

    static void fire(String accessible) throws Exception {
        Fx.on(() -> { shell.lookupAll(".s-btn").stream().filter(b -> accessible.equals(b.getAccessibleText())).map(b -> (javafx.scene.control.Button) b).findFirst().orElseThrow(() -> new IllegalStateException(accessible)).fire(); return null; });
        pause(150);
    }

    static void style(String name) throws Exception {
        Fx.on(() -> { shell.lookupAll(".style-tile").stream().filter(b -> ("Stil " + name).equals(b.getAccessibleText())).map(b -> (javafx.scene.control.Button) b).findFirst().get().fire(); return null; });
        pause(200);
    }

    /** Klickt wirklich auf den Knopf mit diesem Text. */
    static void button(String text) throws Exception {
        click(Fx.on(() -> {
            Node n = shell.lookupAll(".s-btn").stream().filter(b -> ((javafx.scene.control.Button) b).getText().equals(text) && b.localToScene(b.getLayoutBounds()).getHeight() > 0).findFirst().orElseThrow(() -> new IllegalStateException(text));
            return n.localToScene(n.getLayoutBounds().getWidth() / 2, n.getLayoutBounds().getHeight() / 2);
        }), 1);
    }

    static Point2D rowOf(Element e) throws Exception {
        return Fx.on(() -> {
            java.util.List<Element> all = new java.util.ArrayList<>();
            studio.doc().root.walk(all::add);
            Node n = (Node) shell.lookupAll(".row").toArray()[all.indexOf(e)];
            return n.localToScene(60, n.getLayoutBounds().getHeight() / 2);
        });
    }

    static void open(String t) throws Exception {
        Fx.on(() -> { studio.open(Shell.fresh(t)); return null; });
        pause(150);
    }

    static Point2D at(Element e) throws Exception {
        return Fx.on(() -> shell.canvas().centerInScene(e));
    }

    static Point2D tile(String type) throws Exception {
        combo(KeyCode.K);
        type(type);
        return Fx.on(() -> {
            for (Node n : shell.lookupAll(".tile")) {
                if (n.getAccessibleText().endsWith(", " + type)) return n.localToScene(20, n.getLayoutBounds().getHeight() - 14);
            }
            throw new IllegalStateException(type);
        });
    }

    static void to(double x, double y) throws Exception {
        Fx.on(() -> { robot.mouseMove(stage.getScene().getWindow().getX() + stage.getScene().getX() + x, stage.getScene().getWindow().getY() + stage.getScene().getY() + y); return null; });
        pause(25);
    }

    static void drag(Point2D a, Point2D b) throws Exception {
        to(a.getX(), a.getY());
        Fx.on(() -> { robot.mousePress(MouseButton.PRIMARY); return null; });
        for (int i = 1; i <= 8; i++) to(a.getX() + (b.getX() - a.getX()) * i / 8, a.getY() + (b.getY() - a.getY()) * i / 8);
        Fx.on(() -> { robot.mouseRelease(MouseButton.PRIMARY); return null; });
        pause(120);
    }

    static void click(Point2D p, int n) throws Exception {
        to(p.getX(), p.getY());
        for (int i = 0; i < n; i++) Fx.on(() -> { robot.mouseClick(MouseButton.PRIMARY); return null; });
        pause(150);
    }

    static void press(KeyCode k) throws Exception {
        Fx.on(() -> { robot.keyType(k); return null; });
        pause(120);
    }

    static void combo(KeyCode k) throws Exception {
        Fx.on(() -> { robot.keyPress(KeyCode.CONTROL); robot.keyType(k); robot.keyRelease(KeyCode.CONTROL); return null; });
        pause(150);
    }

    static void type(String s) throws Exception {
        for (char c : s.toCharArray()) {
            KeyCode k = KeyCode.valueOf(String.valueOf(Character.toUpperCase(c)));
            boolean up = Character.isUpperCase(c);
            Fx.on(() -> { if (up) robot.keyPress(KeyCode.SHIFT); robot.keyType(k); if (up) robot.keyRelease(KeyCode.SHIFT); return null; });
        }
        pause(120);
    }

    static void check(boolean ok, String what) {
        System.out.println((ok ? "OK      " : "FEHLER  ") + what);
    }

    static void pause(long ms) throws Exception {
        Thread.sleep(ms);
        Fx.on((Callable<Void>) () -> null);
    }

    static void shot(String name) throws Exception {
        pause(300);
        Fx.on(() -> javax.imageio.ImageIO.write(SwingFXUtils.fromFXImage(stage.getScene().snapshot(null), null), "png", new File(dir, name + ".png")));
    }
}
