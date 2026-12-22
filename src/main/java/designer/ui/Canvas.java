package designer.ui;

import designer.Studio;
import designer.model.Catalog;
import designer.model.Element;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Bounds;
import javafx.geometry.BoundingBox;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.Line;
import javafx.scene.transform.Scale;

/**
 * Die Arbeitsfläche. Unten liegt der Entwurf aus echten Knoten, darüber eine Ebene in Fensterkoordinaten,
 * die alle Mausereignisse nimmt und Auswahl, Abstände und Einfügemarken zeichnet.
 * Die Stilvorlage des Editors hängt nur an der oberen Ebene, damit sie den Entwurf nicht verfälscht.
 */
public final class Canvas extends Pane {
    public record Drop(Element container, String slot, int index, Map<String, String> attrs, Bounds mark, String label) {}

    private static final double BAR = 30;
    private static final double SNAP = 6;
    private static final double GRID = 8;

    private final Studio studio;
    private final StackPane host = new StackPane();
    private final Group world = new Group();
    private final Scale scale = new Scale(1, 1);
    private final Label bar = new Label();
    private final Pane overlay = new Pane();
    private final Pane marks = new Pane();
    private final Pane guides = new Pane();
    private final Label size = new Label();
    private final Region backdrop = new Region();
    private final Region grip = new Region();
    private final DoubleProperty testWidth = new SimpleDoubleProperty(), testHeight = new SimpleDoubleProperty();
    private final DoubleProperty zoom = new SimpleDoubleProperty(1);

    private Insets free = Insets.EMPTY;
    private boolean fit = true;
    private double panX, panY;
    private int docIdentity = -1;
    private double docW, docH;
    private TextField inline;
    private Element inlineFor;

    // Laufende Mausgeste
    private enum Mode { NONE, PRESSED, MOVE, DROP, RESIZE, FRAME, PAN, BAND }

    private Mode mode = Mode.NONE;
    private Point2D start;
    private Element active;
    /** Alles, was die laufende Geste bewegt; {@link #active} ist das Element unter der Maus. */
    private List<Element> moving = List.of();
    private final Map<Element, Map<String, String>> startAll = new LinkedHashMap<>();
    /** Klick ohne Ziehen: Element dazu- oder wegnehmen, oder aus einer Gruppe nur dieses wählen. */
    private Runnable onClick;
    private List<Element> bandBase = List.of();
    private String handle;
    private Map<String, String> startAttrs;
    private Bounds startBounds;
    private double startW, startH;
    private Drop drop;

    public Canvas(Studio studio, String stylesheet) {
        this.studio = studio;
        getStyleClass().add("ground-host");
        host.getStyleClass().add("root");
        bar.setMinHeight(BAR);
        bar.setPrefHeight(BAR);
        overlay.getStylesheets().add(stylesheet);
        overlay.getStyleClass().add("studio");
        bar.getStyleClass().add("frame-bar");
        size.getStyleClass().add("frame-size");
        backdrop.getStyleClass().add("frame-shadow");

        // Untergrund und Fensterleiste brauchen die Stilvorlage, der Entwurf darf sie nicht sehen.
        Pane ground = new Pane();
        ground.getStylesheets().add(stylesheet);
        ground.getStyleClass().addAll("studio", "ground");
        ground.prefWidthProperty().bind(widthProperty());
        ground.prefHeightProperty().bind(heightProperty());
        Pane barHost = new Pane(backdrop, bar, size);
        barHost.getStylesheets().add(stylesheet);
        barHost.getStyleClass().add("studio");
        bar.prefWidthProperty().bind(barHost.widthProperty());

        world.getChildren().addAll(barHost, host);
        world.setManaged(false);
        world.setAutoSizeChildren(false);
        world.getTransforms().add(scale);
        host.setLayoutY(BAR);

        marks.setMouseTransparent(true);
        guides.setMouseTransparent(true);
        grip.getStyleClass().add("frame-grip");
        grip.setCursor(Cursor.SE_RESIZE);
        grip.setManaged(false);
        overlay.getChildren().addAll(marks, guides, grip);
        overlay.setPickOnBounds(true);
        overlay.setStyle("-fx-background-color: transparent;");
        getChildren().addAll(ground, world, overlay);

        widthProperty().addListener(o -> place());
        heightProperty().addListener(o -> place());
        testWidth.addListener(o -> resizeFrame());
        testHeight.addListener(o -> resizeFrame());
        studio.onDocument(this::show);
        studio.onSelection(this::drawSelection);

        // Felder im Entwurf dürfen nie die Tastatur bekommen, sonst landete Entf in einem Textfeld statt beim Löschen.
        sceneProperty().flatMap(javafx.scene.Scene::focusOwnerProperty).addListener((o, was, is) -> {
            for (Node n = is; n != null; n = n.getParent()) if (n == host) javafx.application.Platform.runLater(overlay::requestFocus);
        });
        overlay.addEventHandler(MouseEvent.MOUSE_PRESSED, this::pressed);
        overlay.addEventHandler(MouseEvent.MOUSE_DRAGGED, this::dragged);
        overlay.addEventHandler(MouseEvent.MOUSE_RELEASED, this::released);
        overlay.addEventHandler(MouseEvent.MOUSE_MOVED, this::hover);
        overlay.addEventHandler(ScrollEvent.SCROLL, this::scrolled);
        show();
    }

    public DoubleProperty testWidthProperty() {
        return testWidth;
    }

    public DoubleProperty testHeightProperty() {
        return testHeight;
    }

    public DoubleProperty zoomProperty() {
        return zoom;
    }

    /** Der Teil der Fläche, den die Leisten davor frei lassen. */
    public void setFree(Insets insets) {
        if (insets.equals(free)) return;
        free = insets;
        place();
    }

    /** Hell oder dunkel gilt nur für die Teile des Editors, nie für den Entwurf. */
    public void setTheme(boolean dark) {
        for (Node n : List.of(getChildren().get(0), world.getChildren().get(0), overlay)) {
            // Erst die neuen Farben setzen, damit nie eine Fläche ganz ohne Farben dasteht.
            n.getStyleClass().add(dark ? "dunkel" : "hell");
            n.getStyleClass().remove(dark ? "hell" : "dunkel");
        }
    }

    private void show() {
        closeInline(false);
        var r = studio.rendered();
        if (!r.root.getStyleClass().contains("root")) r.root.getStyleClass().add("root");
        host.getChildren().setAll(r.root);
        bar.setText(studio.doc().name());
        int id = System.identityHashCode(studio.doc());
        if (id != docIdentity) {
            docIdentity = id;
            docW = studio.doc().width();
            docH = studio.doc().height();
            fit = true;
            panX = panY = 0;
            testWidth.set(studio.doc().width());
            testHeight.set(studio.doc().height());
        } else if (docW != studio.doc().width() || docH != studio.doc().height()) {
            // Eine neue Startgröße, etwa aus dem Quellcode, zeigt sich gleich, außer es wird gerade eine andere getestet.
            if (testWidth.get() == docW) testWidth.set(studio.doc().width());
            if (testHeight.get() == docH) testHeight.set(studio.doc().height());
            docW = studio.doc().width();
            docH = studio.doc().height();
        }
        resizeFrame();
    }

    private void resizeFrame() {
        double w = Math.max(80, testWidth.get()), h = Math.max(60, testHeight.get());
        host.setMinSize(w, h);
        host.setPrefSize(w, h);
        host.setMaxSize(w, h);
        if (studio.rendered().root instanceof Region r) {
            // Im echten Fenster füllt das oberste Element die Szene, seine Startgröße gilt dort nur einmal.
            r.setMinSize(0, 0);
            r.setPrefSize(w, h);
            r.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        }
        host.resize(w, h);
        Region barHost = (Region) world.getChildren().get(0);
        barHost.resize(w, BAR);
        size.setText(Studio.fmt(Math.round(w)) + " × " + Studio.fmt(Math.round(h)));
        barHost.applyCss();
        size.autosize();
        size.relocate(w - size.getWidth() - 12, (BAR - size.getHeight()) / 2);
        backdrop.resizeRelocate(0, 0, w, h + BAR);
        host.applyCss();
        host.layout();
        place();
    }

    private void place() {
        double w = testWidth.get(), h = testHeight.get() + BAR;
        double availW = getWidth() - free.getLeft() - free.getRight(), availH = getHeight() - free.getTop() - free.getBottom();
        if (availW <= 0 || availH <= 0) return;
        if (fit) {
            zoom.set(Math.max(0.1, Math.min(1, Math.min((availW - 56) / w, (availH - 40) / h))));
            panX = panY = 0;
        }
        double z = zoom.get();
        scale.setX(z);
        scale.setY(z);
        world.setLayoutX(Math.round(free.getLeft() + (availW - w * z) / 2 + panX));
        world.setLayoutY(Math.round(free.getTop() + (availH - h * z) / 2 + panY));
        overlay.resizeRelocate(0, 0, getWidth(), getHeight());
        drawSelection();
    }

    public void fit() {
        fit = true;
        place();
    }

    public void zoomBy(double factor) {
        zoomAt(zoom.get() * factor, free.getLeft() + (getWidth() - free.getLeft() - free.getRight()) / 2, free.getTop() + (getHeight() - free.getTop() - free.getBottom()) / 2);
    }

    private void zoomAt(double target, double x, double y) {
        double z = Math.max(0.1, Math.min(4, target)), old = zoom.get();
        if (z == old) return;
        double worldX = (x - world.getLayoutX()) / old, worldY = (y - world.getLayoutY()) / old;
        fit = false;
        zoom.set(z);
        place();
        panX += x - (world.getLayoutX() + worldX * z);
        panY += y - (world.getLayoutY() + worldY * z);
        place();
    }

    private void scrolled(ScrollEvent e) {
        closeInline(true);
        if (e.isShortcutDown()) {
            zoomAt(zoom.get() * Math.pow(1.0015, e.getDeltaY()), e.getX(), e.getY());
        } else {
            fit = false;
            panX += e.isShiftDown() && e.getDeltaX() == 0 ? e.getDeltaY() : e.getDeltaX();
            panY += e.isShiftDown() && e.getDeltaX() == 0 ? 0 : e.getDeltaY();
            place();
        }
        e.consume();
    }

    // ---------------------------------------------------------------- Zeichnen

    private Bounds onOverlay(Node n, Bounds local) {
        Bounds s = n.localToScene(local);
        return s == null ? null : overlay.sceneToLocal(s);
    }

    private Bounds boundsOf(Element e) {
        Node n = studio.rendered().node(e);
        if (n == null || n.getScene() == null || !shown(n)) return null;
        return onOverlay(n, n.getLayoutBounds());
    }

    private static boolean shown(Node n) {
        for (Node p = n; p != null; p = p.getParent()) if (!p.isVisible()) return false;
        return true;
    }

    private void drawSelection() {
        marks.getChildren().clear();
        double z = zoom.get();
        grip.resizeRelocate(world.getLayoutX() + testWidth.get() * z - 4, world.getLayoutY() + (testHeight.get() + BAR) * z - 4, 22, 22);

        // Leere Behälter wären sonst unsichtbar.
        studio.doc().root.walk(e -> {
            Catalog.Type t = Catalog.get(e.type);
            if (t != null && t.isContainer() && t.isRegion() && e.children.isEmpty()) {
                Bounds b = boundsOf(e);
                if (b != null && b.getWidth() > 4 && b.getHeight() > 4) marks.getChildren().add(rect(b, "empty"));
            }
        });

        List<Element> all = studio.selection();
        if (all.size() > 1) {
            group(all);
            return;
        }
        Element sel = studio.selected();
        if (sel == null) return;
        Bounds b = boundsOf(sel);
        if (b == null) {
            Element host = sel.parent;
            while (host != null && boundsOf(host) == null) host = host.parent;
            if (host != null) marks.getChildren().add(rect(boundsOf(host), "outline-parent"));
            return;
        }
        if (sel.parent != null && boundsOf(sel.parent) != null) marks.getChildren().add(rect(boundsOf(sel.parent), "outline-parent"));
        spaces(sel);
        marks.getChildren().add(rect(b, "outline"));
        tag(sel.type + "  " + Studio.fmt(Math.round(b.getWidth() / z)) + " × " + Studio.fmt(Math.round(b.getHeight() / z)), b);

        for (Map.Entry<String, Point2D> h : handles(sel, b).entrySet()) {
            Rectangle k = new Rectangle(h.getValue().getX() - 4, h.getValue().getY() - 4, 8, 8);
            k.getStyleClass().add("handle");
            marks.getChildren().add(k);
        }
    }

    /** Mehrere Elemente: jedes umrandet, dazu der gemeinsame Rahmen, auf den sich das Ausrichten bezieht. */
    private void group(List<Element> all) {
        Bounds frame = null;
        for (Element e : all) {
            Bounds b = boundsOf(e);
            if (b == null) continue;
            marks.getChildren().add(rect(b, "outline"));
            frame = union(frame, b);
        }
        if (frame == null) return;
        marks.getChildren().add(rect(new BoundingBox(frame.getMinX() - 5, frame.getMinY() - 5, frame.getWidth() + 10, frame.getHeight() + 10), "outline-parent"));
        tag(all.size() + " Elemente", new BoundingBox(frame.getMinX() - 5, frame.getMinY() - 5, frame.getWidth() + 10, frame.getHeight() + 10));
    }

    private void tag(String text, Bounds b) {
        Label tag = new Label(text);
        tag.getStyleClass().add("mark-tag");
        marks.getChildren().add(tag);
        tag.applyCss();
        tag.autosize();
        double ty = b.getMinY() - tag.getHeight() - 2;
        tag.relocate(Math.max(free.getLeft() + 2, b.getMinX() - 1), ty < free.getTop() ? b.getMaxY() + 3 : ty);
    }

    private static Bounds union(Bounds a, Bounds b) {
        if (a == null) return b;
        double x = Math.min(a.getMinX(), b.getMinX()), y = Math.min(a.getMinY(), b.getMinY());
        return new BoundingBox(x, y, Math.max(a.getMaxX(), b.getMaxX()) - x, Math.max(a.getMaxY(), b.getMaxY()) - y);
    }

    /** Legt Innenabstand und Zwischenräume des gewählten Behälters als Farbflächen über den Entwurf. */
    private void spaces(Element e) {
        if (!(studio.rendered().node(e) instanceof Region r)) return;
        Insets in = r.getInsets();
        double w = r.getWidth(), h = r.getHeight();
        if (e.get("#padding") != null) {
            band(r, 0, 0, w, in.getTop(), "ink-padding");
            band(r, 0, h - in.getBottom(), w, in.getBottom(), "ink-padding");
            band(r, 0, in.getTop(), in.getLeft(), h - in.getTop() - in.getBottom(), "ink-padding");
            band(r, w - in.getRight(), in.getTop(), in.getRight(), h - in.getTop() - in.getBottom(), "ink-padding");
        }
        boolean column = e.type.equals("VBox"), row = e.type.equals("HBox");
        if (column || row) {
            double gap = e.num("spacing", 0);
            for (int i = 1; i < e.children.size() && gap > 0; i++) {
                Node n = studio.rendered().node(e.children.get(i));
                if (n == null) continue;
                Bounds c = n.getBoundsInParent();
                if (column) band(r, in.getLeft(), c.getMinY() - gap, w - in.getLeft() - in.getRight(), gap, "ink-gap");
                else band(r, c.getMinX() - gap, in.getTop(), gap, h - in.getTop() - in.getBottom(), "ink-gap");
            }
        }
        if (r instanceof GridPane g) {
            for (int c = 0; c < g.getColumnCount(); c++) {
                for (int y = 0; y < g.getRowCount(); y++) {
                    Bounds b = onOverlay(g, g.getCellBounds(c, y));
                    if (b.getWidth() > 0 && b.getHeight() > 0) marks.getChildren().add(rect(b, "cell"));
                }
            }
        }
    }

    private void band(Region r, double x, double y, double w, double h, String style) {
        if (w > 0 && h > 0) marks.getChildren().add(rect(onOverlay(r, new BoundingBox(x, y, w, h)), style));
    }

    private static Rectangle rect(Bounds b, String style) {
        Rectangle r = new Rectangle(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
        r.getStyleClass().add(style);
        return r;
    }

    private Map<String, Point2D> handles(Element e, Bounds b) {
        Map<String, Point2D> h = new LinkedHashMap<>();
        if (e == studio.doc().root || Catalog.sizeKeys(e).isEmpty()) return h;
        double x0 = b.getMinX(), x1 = b.getMaxX(), y0 = b.getMinY(), y1 = b.getMaxY(), cx = b.getCenterX(), cy = b.getCenterY();
        h.put("e", new Point2D(x1, cy));
        h.put("s", new Point2D(cx, y1));
        h.put("se", new Point2D(x1, y1));
        if (Studio.isFree(e.parent)) {
            h.put("w", new Point2D(x0, cy));
            h.put("n", new Point2D(cx, y0));
            h.put("nw", new Point2D(x0, y0));
            h.put("ne", new Point2D(x1, y0));
            h.put("sw", new Point2D(x0, y1));
        }
        return h;
    }

    // ---------------------------------------------------------------- Maus

    private String handleAt(double x, double y) {
        Element sel = studio.selected();
        Bounds b = sel == null || studio.selection().size() > 1 ? null : boundsOf(sel);
        if (b == null) return null;
        String best = null;
        double nearest = 9;
        for (var h : handles(sel, b).entrySet()) {
            double d = h.getValue().distance(x, y);
            if (d < nearest) {
                nearest = d;
                best = h.getKey();
            }
        }
        return best;
    }

    /** Das innerste Element unter dem Punkt; später gezeichnete Geschwister liegen oben. */
    private Element hit(double x, double y) {
        return hit(studio.doc().root, x, y);
    }

    private Element hit(Element e, double x, double y) {
        for (int i = e.children.size() - 1; i >= 0; i--) {
            Element f = hit(e.children.get(i), x, y);
            if (f != null) return f;
        }
        Bounds b = boundsOf(e);
        return b != null && b.contains(x, y) ? e : null;
    }

    private void hover(MouseEvent e) {
        if (gripHit(e)) return;
        String h = handleAt(e.getX(), e.getY());
        overlay.setCursor(h == null ? Cursor.DEFAULT : switch (h) {
            case "e", "w" -> Cursor.H_RESIZE;
            case "n", "s" -> Cursor.V_RESIZE;
            case "nw", "se" -> Cursor.NW_RESIZE;
            default -> Cursor.NE_RESIZE;
        });
    }

    private boolean gripHit(MouseEvent e) {
        return grip.getBoundsInParent().contains(e.getX(), e.getY());
    }

    private void pressed(MouseEvent e) {
        overlay.requestFocus();
        if (inline != null) {
            if (inline.getBoundsInParent().contains(e.getX(), e.getY())) return;
            closeInline(true);
        }
        start = new Point2D(e.getX(), e.getY());
        onClick = null;
        if (e.getButton() == MouseButton.MIDDLE) {
            mode = Mode.PAN;
            startW = panX;
            startH = panY;
            return;
        }
        if (e.getButton() != MouseButton.PRIMARY) return;
        if (gripHit(e)) {
            mode = Mode.FRAME;
            startW = testWidth.get();
            startH = testHeight.get();
            return;
        }
        handle = handleAt(e.getX(), e.getY());
        if (handle != null) {
            mode = Mode.RESIZE;
            begin(studio.selected(), List.of(studio.selected()));
            return;
        }
        Element h = hit(e.getX(), e.getY());
        // Ein Griff auf die Auswahl verschiebt sie, auch wenn darin andere Elemente liegen (Alt gedrückt).
        if (e.isAltDown() && h != null) for (Element s : studio.selection()) if (h.isWithin(s)) h = s;
        boolean more = e.isShiftDown() || e.isShortcutDown();
        if (h == null || h == studio.doc().root) {
            // Vom Hintergrund aus zieht die Maus einen Rahmen auf.
            bandBase = more ? studio.selection() : List.of();
            if (!more) studio.select(h);
            mode = Mode.BAND;
            return;
        }
        Element target = h;
        if (more) onClick = () -> studio.toggle(target);
        else if (studio.selection().contains(h) && studio.selection().size() > 1) onClick = () -> studio.select(target);
        else studio.select(h);
        if (e.getClickCount() == 2 && !more) {
            onClick = null;
            studio.select(h);
            editText(h);
            return;
        }
        mode = Mode.PRESSED;
        begin(h, studio.selection().contains(h) ? studio.selection() : List.of(h));
    }

    private void begin(Element e, List<Element> all) {
        studio.endGesture();
        active = e;
        moving = all;
        startAll.clear();
        startBounds = null;
        for (Element m : all) {
            startAll.put(m, new LinkedHashMap<>(m.attrs));
            Node n = studio.rendered().node(m);
            if (n != null) startBounds = union(startBounds, n.getBoundsInParent());
        }
        startAttrs = startAll.get(e);
        Node n = studio.rendered().node(e);
        if (n != null) {
            startW = n.getLayoutBounds().getWidth();
            startH = n.getLayoutBounds().getHeight();
        }
    }

    private void dragged(MouseEvent e) {
        if (mode == Mode.NONE || start == null) return;
        double dx = e.getX() - start.getX(), dy = e.getY() - start.getY(), z = zoom.get();
        switch (mode) {
            case PAN -> {
                fit = false;
                panX = startW + dx;
                panY = startH + dy;
                place();
            }
            case FRAME -> {
                // Während des Ziehens bleibt der Maßstab stehen, sonst liefe der Griff der Maus davon.
                fit = false;
                double w = clamp(startW + 2 * dx / z, 200, 3840), h = clamp(startH + 2 * dy / z, 150, 2160);
                testWidth.set(Math.round(w));
                testHeight.set(Math.round(h));
            }
            case PRESSED -> {
                if (Math.hypot(dx, dy) < 5) return;
                onClick = null;
                if (!studio.selection().contains(active)) studio.select(active);
                boolean together = moving.stream().allMatch(m -> m.parent == active.parent);
                mode = Studio.isFree(active.parent) && together && !e.isShiftDown() ? Mode.MOVE : Mode.DROP;
                dragged(e);
            }
            case MOVE -> {
                Element over = hitContainer(e.getX(), e.getY());
                // Verlässt das Element seinen freien Behälter, wird daraus ein Umhängen.
                if (over != null && over != active.parent && moving.stream().noneMatch(over::isWithin) && !active.parent.isWithin(over)) previewMove(e);
                else {
                    clearDrop();
                    moveFree(dx / z, dy / z, e.isShortcutDown());
                }
            }
            case DROP -> previewMove(e);
            case RESIZE -> resizeActive(dx / z, dy / z, e.isShortcutDown());
            case BAND -> band(e.getX(), e.getY());
            default -> { }
        }
    }

    /** Wählt, was ganz im Rahmen liegt. Bei Behältern reicht der Behälter selbst. */
    private void band(double x, double y) {
        if (start.distance(x, y) < 5) return;
        Bounds area = new BoundingBox(Math.min(x, start.getX()), Math.min(y, start.getY()), Math.abs(x - start.getX()), Math.abs(y - start.getY()));
        List<Element> in = new ArrayList<>(bandBase);
        studio.doc().root.children.forEach(c -> inside(c, area, in));
        studio.select(in.isEmpty() ? List.of() : in);
        guides.getChildren().setAll(rect(area, "band"));
    }

    private void inside(Element e, Bounds area, List<Element> in) {
        Bounds b = boundsOf(e);
        if (b != null && area.contains(b)) in.add(e);
        else e.children.forEach(c -> inside(c, area, in));
    }

    private Element hitContainer(double x, double y) {
        Element h = hitExcept(studio.doc().root, x, y, moving);
        while (h != null && (Catalog.get(h.type) == null || !Catalog.get(h.type).isContainer())) h = h.parent;
        return h;
    }

    private Element hitExcept(Element e, double x, double y, List<Element> skip) {
        if (skip.contains(e)) return null;
        for (int i = e.children.size() - 1; i >= 0; i--) {
            Element f = hitExcept(e.children.get(i), x, y, skip);
            if (f != null) return f;
        }
        Bounds b = boundsOf(e);
        return b != null && b.contains(x, y) ? e : null;
    }

    private void previewMove(MouseEvent e) {
        overlay.setCursor(Cursor.CLOSED_HAND);
        Catalog.Kind kind = Catalog.kindOf(active);
        drop = moving.stream().allMatch(m -> Catalog.kindOf(m) == kind) ? findDrop(kind, moving, e.getX(), e.getY()) : null;
        showDrop(drop);
    }

    private void released(MouseEvent e) {
        Mode done = mode;
        mode = Mode.NONE;
        guides.getChildren().clear();
        overlay.setCursor(Cursor.DEFAULT);
        if (drop != null && (done == Mode.DROP || done == Mode.MOVE)) {
            Drop d = drop;
            drop = null;
            studio.move(moving, d.container, d.slot, d.index, places(d));
        }
        drop = null;
        if (done == Mode.PRESSED && onClick != null) onClick.run();
        onClick = null;
        studio.endGesture();
    }

    /** Plätze für alle bewegten Elemente. In freien Behältern bleibt ihre Lage zueinander erhalten. */
    private List<Map<String, String>> places(Drop d) {
        List<Map<String, String>> out = new ArrayList<>();
        Bounds first = studio.rendered().node(active) == null ? null : boundsOf(active);
        for (Element m : moving) {
            Bounds b = boundsOf(m);
            if (m == active || !Studio.isFree(d.container) || first == null || b == null) {
                out.add(moving.size() > 1 && d.container.type.equals("GridPane") ? cell(d, moving.indexOf(m)) : d.attrs);
                continue;
            }
            out.add(Map.of("layoutX", Studio.fmt(Math.max(0, Studio.num(d.attrs, "layoutX") + (b.getMinX() - first.getMinX()) / zoom.get())),
                    "layoutY", Studio.fmt(Math.max(0, Studio.num(d.attrs, "layoutY") + (b.getMinY() - first.getMinY()) / zoom.get()))));
        }
        return out;
    }

    private static Map<String, String> cell(Drop d, int i) {
        Map<String, String> m = new LinkedHashMap<>(d.attrs);
        m.put("GridPane.rowIndex", String.valueOf((int) Studio.num(d.attrs, "GridPane.rowIndex") + i));
        return m;
    }

    private void moveFree(double dx, double dy, boolean noSnap) {
        if (startBounds == null) return;
        guides.getChildren().clear();
        double[] s = noSnap ? new double[] {dx, dy} : snap(dx, dy);
        studio.edit("move" + active.uid, () -> moving.forEach(m -> Studio.shift(m, startAll.get(m), s[0], s[1])));
    }

    private double num(String k) {
        return Studio.num(startAttrs, k);
    }

    /** Rastet an Kanten und Mitten der Geschwister und des Behälters ein, sonst am 8er-Raster. */
    private double[] snap(double dx, double dy) {
        Node parent = studio.rendered().node(active.parent);
        List<Double> xs = new ArrayList<>(), ys = new ArrayList<>();
        if (parent instanceof Region r) {
            xs.addAll(List.of(0.0, r.getWidth() / 2, r.getWidth()));
            ys.addAll(List.of(0.0, r.getHeight() / 2, r.getHeight()));
        }
        for (Element c : active.parent.children) {
            Node n = moving.contains(c) ? null : studio.rendered().node(c);
            if (n == null) continue;
            Bounds b = n.getBoundsInParent();
            xs.addAll(List.of(b.getMinX(), b.getCenterX(), b.getMaxX()));
            ys.addAll(List.of(b.getMinY(), b.getCenterY(), b.getMaxY()));
        }
        double x = startBounds.getMinX(), y = startBounds.getMinY(), w = startBounds.getWidth(), h = startBounds.getHeight();
        return new double[] {snapAxis(dx, x, w, xs, true, parent), snapAxis(dy, y, h, ys, false, parent)};
    }

    private double snapAxis(double d, double from, double size, List<Double> lines, boolean vertical, Node parent) {
        double best = SNAP / zoom.get(), result = Double.NaN, at = 0;
        for (double line : lines) {
            for (double part : new double[] {0, size / 2, size}) {
                double off = line - (from + d + part);
                if (Math.abs(off) < best) {
                    best = Math.abs(off);
                    result = d + off;
                    at = line;
                }
            }
        }
        if (Double.isNaN(result)) return Math.round((from + d) / GRID) * GRID - from;
        Bounds pb = parent.getLayoutBounds();
        Bounds g = onOverlay(parent, vertical ? new BoundingBox(at, 0, 0, pb.getHeight()) : new BoundingBox(0, at, pb.getWidth(), 0));
        Line l = new Line(g.getMinX(), g.getMinY(), g.getMaxX(), g.getMaxY());
        l.getStyleClass().add("guide");
        guides.getChildren().add(l);
        return result;
    }

    private void resizeActive(double dx, double dy, boolean noSnap) {
        List<String> keys = Catalog.sizeKeys(active);
        Element e = active;
        boolean anchored = e.parent != null && e.parent.type.equals("AnchorPane");
        studio.edit("resize" + e.uid, () -> {
            if (handle.contains("e") || handle.contains("w")) {
                size(e, keys.get(0), handle.contains("w"), dx, startW, anchored, "AnchorPane.leftAnchor", "AnchorPane.rightAnchor", "layoutX", noSnap);
            }
            if (handle.contains("n") || handle.contains("s")) {
                size(e, keys.get(1), handle.contains("n"), dy, startH, anchored, "AnchorPane.topAnchor", "AnchorPane.bottomAnchor", "layoutY", noSnap);
            }
        });
    }

    private void size(Element e, String key, boolean nearSide, double d, double from, boolean anchored, String near, String far, String free, boolean noSnap) {
        double target = Math.max(4, from + (nearSide ? -d : d));
        if (!noSnap) target = Math.max(4, Math.round(target / 4) * 4);
        double grown = target - from;
        boolean hasNear = anchored && startAttrs.get(near) != null, hasFar = anchored && startAttrs.get(far) != null;
        if (hasNear && hasFar) {
            // Beidseitig verankert bestimmt der Abstand die Größe, nicht prefWidth.
            String side = nearSide ? near : far;
            e.set(side, Studio.fmt(num(side) - grown));
            return;
        }
        e.set(key, Studio.fmt(target));
        if (nearSide && hasNear) e.set(near, Studio.fmt(num(near) - grown));
        else if (nearSide && !hasFar) e.set(free, Studio.fmt(num(free) - grown));
        else if (!nearSide && hasFar) e.set(far, Studio.fmt(num(far) - grown));
    }

    // ---------------------------------------------------------------- Einfügen

    /** Wird von der Bausteinleiste gerufen, solange ein neuer Baustein über die Fläche gezogen wird. */
    public void previewNew(Catalog.Kind kind, double sceneX, double sceneY) {
        Point2D p = overlay.sceneToLocal(sceneX, sceneY);
        boolean covered = p.getX() < free.getLeft() || p.getY() < free.getTop() || p.getX() > getWidth() - free.getRight() || p.getY() > getHeight() - free.getBottom();
        drop = covered ? null : findDrop(kind, List.of(), p.getX(), p.getY());
        showDrop(drop);
    }

    public boolean dropNew(Element fresh) {
        return dropNew(fresh, () -> { });
    }

    /** @param before läuft im selben Schritt, etwa um Stile des Bausteins zu ergänzen */
    public boolean dropNew(Element fresh, Runnable before) {
        Drop d = drop;
        clearDrop();
        if (d == null) return false;
        before.run();
        studio.insert(fresh, d.container, d.slot, d.index, d.attrs);
        return true;
    }

    public void clearDrop() {
        drop = null;
        guides.getChildren().clear();
    }

    private void showDrop(Drop d) {
        guides.getChildren().clear();
        if (d == null) return;
        Bounds c = boundsOf(d.container);
        if (c != null) guides.getChildren().add(rect(c, "drop-container"));
        guides.getChildren().add(rect(d.mark, "drop-mark"));
        Label l = new Label(d.label);
        l.getStyleClass().add("drop-label");
        guides.getChildren().add(l);
        l.applyCss();
        l.autosize();
        l.relocate(clamp(d.mark.getMinX(), free.getLeft(), Math.max(free.getLeft(), getWidth() - free.getRight() - l.getWidth())), Math.max(free.getTop(), d.mark.getMinY() - l.getHeight() - 4));
    }

    private Drop findDrop(Catalog.Kind kind, List<Element> moving, double x, double y) {
        Element h = hitExcept(studio.doc().root, x, y, moving);
        for (Element c = h; c != null; c = c.parent) {
            Drop d = dropIn(c, kind, moving, x, y);
            if (d != null) return d;
        }
        return null;
    }

    private Drop dropIn(Element c, Catalog.Kind kind, List<Element> moving, double x, double y) {
        Catalog.Type t = Catalog.get(c.type);
        Bounds area = boundsOf(c);
        if (t == null || area == null) return null;
        List<Catalog.Slot> open = t.slots().stream().filter(s -> Catalog.accepts(s, kind))
                .filter(s -> s.many() || moving.size() < 2 && c.childrenIn(s.name()).stream().allMatch(moving::contains)).toList();
        if (open.isEmpty()) {
            // Reiter haben selbst keine Fläche; der sichtbare nimmt das Element an.
            if (c.type.equals("TabPane") && kind == Catalog.Kind.NODE && studio.rendered().node(c) instanceof javafx.scene.control.TabPane tp) {
                int i = tp.getSelectionModel().getSelectedIndex();
                if (i >= 0 && i < c.children.size() && c.children.get(i).children.isEmpty()) {
                    return new Drop(c.children.get(i), "content", 0, Map.of(), area, "in Reiter " + (i + 1));
                }
            }
            return null;
        }
        String in = Studio.label(c);
        if (c.type.equals("BorderPane")) {
            String zone = zone(area, x, y);
            if (open.stream().noneMatch(s -> s.name().equals(zone))) return null;
            return new Drop(c, zone, 0, Map.of(), zoneBounds(area, zone), in + ", " + zone);
        }
        Catalog.Slot s = open.get(0);
        if (!s.many()) return new Drop(c, s.name(), 0, Map.of(), area, "in " + in);
        Node node = studio.rendered().node(c);
        if (Studio.isFree(c)) {
            Point2D p = node.sceneToLocal(overlay.localToScene(x, y));
            double px = Math.max(0, Math.round(p.getX() / GRID) * GRID), py = Math.max(0, Math.round(p.getY() / GRID) * GRID);
            Bounds m = onOverlay(node, new BoundingBox(px, py, 24, 24));
            return new Drop(c, s.name(), c.children.size(), Map.of("layoutX", Studio.fmt(px), "layoutY", Studio.fmt(py)), m, in + " bei " + Studio.fmt(px) + ", " + Studio.fmt(py));
        }
        if (node instanceof GridPane g) {
            Point2D p = g.sceneToLocal(overlay.localToScene(x, y));
            for (int col = 0; col < Math.max(1, g.getColumnCount()); col++) {
                for (int row = 0; row <= g.getRowCount(); row++) {
                    boolean newRow = row == g.getRowCount();
                    Bounds cell = newRow ? new BoundingBox(columnX(g, col), gridBottom(g), columnW(g, col), Math.max(24, g.getHeight() - gridBottom(g))) : g.getCellBounds(col, row);
                    double hg = g.getHgap() / 2, vg = g.getVgap() / 2;
                    if (p.getX() >= cell.getMinX() - hg && p.getX() <= cell.getMaxX() + hg && p.getY() >= cell.getMinY() - vg && p.getY() <= cell.getMaxY() + vg) {
                        return new Drop(c, s.name(), c.children.size(), Map.of("GridPane.columnIndex", "" + col, "GridPane.rowIndex", "" + row),
                                onOverlay(g, cell), "Spalte " + (col + 1) + ", Zeile " + (row + 1));
                    }
                }
            }
            return null;
        }
        return line(c, s, moving, area, x, y, in);
    }

    private static double columnX(GridPane g, int col) {
        return g.getRowCount() == 0 ? g.getInsets().getLeft() : g.getCellBounds(col, 0).getMinX();
    }

    private static double columnW(GridPane g, int col) {
        return g.getRowCount() == 0 ? g.getWidth() - g.getInsets().getLeft() - g.getInsets().getRight() : g.getCellBounds(col, 0).getWidth();
    }

    private static double gridBottom(GridPane g) {
        return g.getRowCount() == 0 ? g.getInsets().getTop() : g.getCellBounds(0, g.getRowCount() - 1).getMaxY();
    }

    /** Einfügestelle zwischen Geschwistern, die in einer Reihe, Spalte oder im Fluss liegen. */
    private Drop line(Element c, Catalog.Slot s, List<Element> moving, Bounds area, double x, double y, String in) {
        List<Element> kids = c.childrenIn(s.name());
        boolean vertical = switch (c.type) {
            case "VBox", "Accordion", "StackPane" -> true;
            case "SplitPane", "ToolBar" -> "VERTICAL".equals(c.get("orientation"));
            default -> false;
        };
        boolean flow = c.type.equals("FlowPane") || c.type.equals("TilePane");
        int index = 0;
        Bounds prev = null, next = null;
        for (int i = 0; i < kids.size(); i++) {
            Bounds b = boundsOf(kids.get(i));
            if (b == null || moving.contains(kids.get(i))) {
                if (index == i) index = i + 1;
                continue;
            }
            boolean before = flow ? y < b.getMinY() || y <= b.getMaxY() && x < b.getCenterX() : vertical ? y < b.getCenterY() : x < b.getCenterX();
            if (before) {
                next = b;
                break;
            }
            prev = b;
            index = i + 1;
        }
        if (prev == null && next == null) return new Drop(c, s.name(), index, Map.of(), area, "in " + in);
        Bounds m;
        if (vertical) {
            double at = prev != null && next != null ? (prev.getMaxY() + next.getMinY()) / 2 : prev != null ? prev.getMaxY() + 3 : next.getMinY() - 3;
            m = new BoundingBox(area.getMinX() + 4, at - 2, Math.max(8, area.getWidth() - 8), 4);
        } else {
            Bounds ref = next != null ? next : prev;
            double at = next != null ? next.getMinX() - 4 : prev.getMaxX() + 4;
            m = new BoundingBox(at - 2, ref.getMinY(), 4, ref.getHeight());
        }
        return new Drop(c, s.name(), index, Map.of(), m, in + ", Stelle " + (index + 1));
    }

    private static String zone(Bounds a, double x, double y) {
        double fx = (x - a.getMinX()) / a.getWidth(), fy = (y - a.getMinY()) / a.getHeight();
        if (fy < 0.22) return "top";
        if (fy > 0.78) return "bottom";
        if (fx < 0.25) return "left";
        return fx > 0.75 ? "right" : "center";
    }

    private static Bounds zoneBounds(Bounds a, String zone) {
        double x = a.getMinX(), y = a.getMinY(), w = a.getWidth(), h = a.getHeight();
        return switch (zone) {
            case "top" -> new BoundingBox(x, y, w, h * 0.22);
            case "bottom" -> new BoundingBox(x, y + h * 0.78, w, h * 0.22);
            case "left" -> new BoundingBox(x, y + h * 0.22, w * 0.25, h * 0.56);
            case "right" -> new BoundingBox(x + w * 0.75, y + h * 0.22, w * 0.25, h * 0.56);
            default -> new BoundingBox(x + w * 0.25, y + h * 0.22, w * 0.5, h * 0.56);
        };
    }

    // ---------------------------------------------------------------- Text direkt bearbeiten

    private void editText(Element e) {
        Catalog.Type t = Catalog.get(e.type);
        Bounds b = boundsOf(e);
        if (b == null || t == null || t.props().stream().noneMatch(p -> p.key().equals("text"))) return;
        String old = designer.model.FxmlWriter.plain(e.get("text"));
        if (old != null && old.contains("\n")) {
            studio.say("Dieser Text hat mehrere Zeilen. Bearbeite ihn rechts unter „Text“.");
            return;
        }
        TextField f = new TextField(old == null ? "" : old);
        inline = f;
        inlineFor = e;
        f.getStyleClass().add("inline-edit");
        f.setManaged(false);
        overlay.getChildren().add(f);
        f.resizeRelocate(b.getMinX(), b.getMinY(), Math.max(140, b.getWidth()), Math.max(30, b.getHeight()));
        f.requestFocus();
        f.selectAll();
        f.setOnAction(a -> closeInline(true));
        f.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, k -> {
            if (k.getCode() == KeyCode.ESCAPE) {
                closeInline(false);
                k.consume();
            }
        });
        f.focusedProperty().addListener((o, was, is) -> {
            if (!is) closeInline(true);
        });
    }

    private void closeInline(boolean keep) {
        TextField f = inline;
        if (f == null) return;
        inline = null;
        overlay.getChildren().remove(f);
        Element e = inlineFor;
        if (keep && e != null) studio.setAttr(e, "text", designer.model.FxmlWriter.literal(f.getText()));
        overlay.requestFocus();
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Für den Selbsttest: Mitte eines Elements in Fensterkoordinaten. */
    public Point2D centerInScene(Element e) {
        Bounds b = boundsOf(e);
        return b == null ? null : overlay.localToScene(b.getCenterX(), b.getCenterY());
    }
}
