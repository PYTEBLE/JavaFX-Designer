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
        Fx.on(() -> {
            App.loadFonts();
            studio = new Studio(Shell.template("leer"));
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
        click(Fx.on(() -> { Node n = shell.lookupAll(".seg").stream().filter(b -> b instanceof javafx.scene.control.Button hb && hb.getText().equals("Quelltext")).findFirst().get(); return n.localToScene(10, 10); }), 1);
        shot("8-quelltext");
        press(KeyCode.F5);
        pause(300);
        check(javafx.stage.Window.getWindows().size() == 2, "Vorschau öffnet ein eigenes Fenster");
        Fx.on(() -> { studio.select(null); return null; });
        Fx.on(() -> { stage.setWidth(1480); stage.setHeight(920); return null; });
        shot("9-dokument");
        Fx.on(() -> { shell.lookupAll(".tool").stream().filter(b -> "Helle oder dunkle Oberfläche".equals(b.getAccessibleText())).map(b -> (javafx.scene.control.Button) b).findFirst().get().fire(); studio.select(studio.doc().root.children.get(1)); return null; });
        shot("9-andere-ansicht");
        System.out.println("fertig");
        Platform.exit();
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
        Fx.on(() -> { studio.open(Shell.template(t)); return null; });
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
