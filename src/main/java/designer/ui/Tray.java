package designer.ui;

import designer.Studio;
import designer.model.Catalog;
import designer.model.Doc;
import designer.model.Element;
import designer.model.Rendered;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;

/** Die Leiste mit Bausteinen. Jede Kachel zeigt das echte Bedienelement, nicht ein Symbol dafür. */
public final class Tray extends BorderPane {
    private final Studio studio;
    private final Canvas canvas;
    private final Pane ghostLayer;
    private final HBox strip = new HBox();
    private final TextField search = new TextField();
    private final Label none = new Label("Kein Baustein heißt so.");
    private final List<Tile> tiles = new ArrayList<>();
    private Label ghost;
    private boolean compact;
    private Node jumpList;

    public Tray(Studio studio, Canvas canvas, Pane ghostLayer) {
        this.studio = studio;
        this.canvas = canvas;
        this.ghostLayer = ghostLayer;
        getStyleClass().add("tray");
        search.setPromptText("Baustein suchen");
        search.setAccessibleText("Baustein suchen");
        search.getStyleClass().add("s-field");
        search.textProperty().addListener(o -> filter());
        search.setOnAction(e -> tiles.stream().filter(Node::isVisible).findFirst().ifPresent(t -> {
            studio.add(Catalog.create(t.type.name()));
            search.clear();
        }));
        // Als Filter, weil das Textfeld Escape sonst selbst verbraucht.
        search.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                search.clear();
                canvas.requestFocus();
                e.consume();
            }
        });
        strip.getStyleClass().add("tray-strip");
        for (Catalog.Group g : Catalog.Group.values()) {
            Label head = new Label(g.label);
            head.getStyleClass().add("tray-head");
            head.setMinWidth(Region.USE_PREF_SIZE);
            HBox row = new HBox();
            row.getStyleClass().add("tray-row");
            for (Catalog.Type t : Catalog.in(g)) {
                Tile tile = new Tile(t);
                tiles.add(tile);
                row.getChildren().add(tile);
            }
            VBox group = new VBox(head, row);
            group.getStyleClass().add("tray-group");
            strip.getChildren().add(group);
        }
        none.getStyleClass().add("tray-none");
        none.setVisible(false);
        none.setManaged(false);
        strip.getChildren().add(none);
        ScrollPane scroll = new ScrollPane(strip);
        scroll.getStyleClass().add("s-scroll");
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setFitToHeight(true);
        // Ein gewöhnliches Mausrad soll die Leiste zur Seite bewegen.
        scroll.addEventFilter(ScrollEvent.SCROLL, e -> {
            double d = e.getDeltaX() != 0 ? e.getDeltaX() : e.getDeltaY();
            double extra = strip.getWidth() - scroll.getViewportBounds().getWidth();
            if (extra > 0) scroll.setHvalue(scroll.getHvalue() - d / extra);
            e.consume();
        });
        FlowPane jumps = new FlowPane();
        jumps.getStyleClass().add("tray-jumps");
        for (int i = 0; i < Catalog.Group.values().length; i++) {
            Node target = strip.getChildren().get(i);
            Button b = Inspector.button(Catalog.Group.values()[i].label, () -> {
                search.clear();
                double extra = strip.getWidth() - scroll.getViewportBounds().getWidth();
                if (extra > 0) scroll.setHvalue(Math.min(1, target.getBoundsInParent().getMinX() / extra));
            });
            b.getStyleClass().add("jump");
            jumps.getChildren().add(b);
        }
        jumps.setPrefWrapLength(160);
        jumpList = jumps;
        VBox left = new VBox(search, jumps);
        left.getStyleClass().add("tray-search");
        setLeft(left);
        setCenter(scroll);
    }

    public void focusSearch() {
        search.requestFocus();
        search.selectAll();
    }

    /** In niedrigen Fenstern bleiben nur die Namen stehen. */
    public void setCompact(boolean c) {
        if (compact == c) return;
        compact = c;
        // In niedrigen Fenstern reicht die Höhe nur für das Suchfeld.
        jumpList.setVisible(!c);
        jumpList.setManaged(!c);
        tiles.forEach(t -> {
            t.picture.setVisible(!c);
            t.picture.setManaged(!c);
        });
    }

    private void filter() {
        String q = search.getText().trim().toLowerCase(Locale.GERMAN);
        for (Tile t : tiles) {
            boolean show = q.isEmpty() || t.type.name().toLowerCase(Locale.ROOT).contains(q) || t.type.label().toLowerCase(Locale.GERMAN).contains(q);
            t.setVisible(show);
            t.setManaged(show);
        }
        boolean any = false;
        for (Node g : strip.getChildren()) {
            if (!(g instanceof VBox box)) continue;
            boolean show = ((HBox) box.getChildren().get(1)).getChildren().stream().anyMatch(Node::isVisible);
            g.setVisible(show);
            g.setManaged(show);
            any |= show;
        }
        none.setVisible(!any);
        none.setManaged(!any);
    }

    private final class Tile extends VBox {
        final Catalog.Type type;
        final StackPane picture = new StackPane();
        private boolean dragged;

        Tile(Catalog.Type type) {
            this.type = type;
            getStyleClass().add("tile");
            setFocusTraversable(true);
            setAccessibleText(type.label() + ", " + type.name());
            setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
            picture.getStyleClass().add("tile-picture");
            picture.setMinHeight(44);
            picture.setPrefHeight(44);
            picture.getChildren().add(preview());
            Label name = new Label(type.label());
            name.getStyleClass().add("tile-name");
            Label cls = new Label(type.name());
            cls.getStyleClass().add("tile-class");
            setAlignment(Pos.BOTTOM_LEFT);
            getChildren().addAll(picture, name, cls);
            setOnMousePressed(e -> dragged = false);
            setOnMouseDragged(e -> {
                dragged = true;
                if (ghost == null) {
                    ghost = new Label(type.label());
                    ghost.getStyleClass().add("ghost");
                    ghost.setMouseTransparent(true);
                    ghost.setManaged(false);
                    ghostLayer.getChildren().add(ghost);
                    ghost.applyCss();
                    ghost.autosize();
                }
                var p = ghostLayer.sceneToLocal(e.getSceneX(), e.getSceneY());
                ghost.relocate(p.getX() + 14, p.getY() + 12);
                canvas.previewNew(type.kind(), e.getSceneX(), e.getSceneY());
            });
            setOnMouseReleased(e -> {
                ghostLayer.getChildren().remove(ghost);
                ghost = null;
                boolean done = !dragged || canvas.dropNew(Catalog.create(type.name()));
                if (!dragged) studio.add(Catalog.create(type.name()));
                if (done) search.clear();
                else if (!contains(e.getX(), e.getY())) {
                    studio.say("Hier passt „" + type.label() + "“ nicht hin. Lass es über einem Behälter im Fenster los.");
                }
            });
            setOnKeyPressed(e -> {
                if (e.getCode() == KeyCode.ENTER || e.getCode() == KeyCode.SPACE) {
                    studio.add(Catalog.create(type.name()));
                    e.consume();
                }
            });
        }

        private Node preview() {
            if (type.group() == Catalog.Group.LAYOUT && Diagram.has(type.name())) return new Diagram(type.name());
            Element e = Catalog.create(type.name());
            if (type.group() == Catalog.Group.PART) {
                Label l = new Label("+");
                l.getStyleClass().add("tile-plus");
                return l;
            }
            if (type.name().equals("ImageView")) return new Diagram("ImageView");
            try {
                Element box = new Element("StackPane").add("children", e);
                Node n = Rendered.of(new Doc(box)).root;
                Group g = new Group(n);
                // Die Vorschau soll wie im Entwurf aussehen, nicht wie der Editor.
                n.getStyleClass().add("root");
                n.setStyle("-fx-font-family: System; -fx-font-size: 12px; -fx-background-color: transparent;");
                g.setMouseTransparent(true);
                g.setFocusTraversable(false);
                n.setDisable(false);
                Scale s = new Scale(1, 1);
                g.getTransforms().add(s);
                Group outer = new Group(g);
                n.lookupAll("*").forEach(x -> x.setFocusTraversable(false));
                g.layoutBoundsProperty().addListener((o, a, b) -> shrink(s, b));
                return outer;
            } catch (IOException x) {
                return new Label(type.name());
            }
        }

        private void shrink(Scale s, Bounds b) {
            double k = Math.min(1, Math.min(104 / Math.max(1, b.getWidth()), 42 / Math.max(1, b.getHeight())));
            s.setX(k);
            s.setY(k);
        }
    }

    /** Behälter haben kein eigenes Aussehen; das Schema zeigt, wie sie ihre Kinder anordnen. */
    static final class Diagram extends Pane {
        Diagram(String type) {
            setMinSize(64, 42);
            setMaxSize(64, 42);
            getStyleClass().add("diagram");
            for (double[] r : shape(type)) {
                Rectangle k = new Rectangle(r[0], r[1], r[2], r[3]);
                k.getStyleClass().add(r.length > 4 ? "diagram-b" : "diagram-a");
                getChildren().add(k);
            }
        }

        static boolean has(String type) {
            return shape(type).length > 0;
        }

        private static double[][] shape(String t) {
            return switch (t) {
                case "VBox" -> new double[][] {{4, 4, 56, 9}, {4, 16, 56, 9, 1}, {4, 28, 56, 9}};
                case "HBox" -> new double[][] {{4, 4, 16, 34}, {24, 4, 16, 34, 1}, {44, 4, 16, 34}};
                case "BorderPane" -> new double[][] {{4, 4, 56, 7}, {4, 13, 12, 16}, {18, 13, 28, 16, 1}, {48, 13, 12, 16}, {4, 31, 56, 7}};
                case "GridPane" -> new double[][] {{4, 4, 17, 15}, {24, 4, 36, 15, 1}, {4, 22, 17, 15}, {24, 22, 36, 15, 1}};
                case "AnchorPane" -> new double[][] {{12, 9, 28, 12, 1}, {0, 14, 12, 2}, {24, 0, 2, 9}, {44, 27, 14, 9}};
                case "StackPane" -> new double[][] {{6, 4, 52, 34}, {20, 13, 24, 16, 1}};
                case "FlowPane" -> new double[][] {{4, 4, 22, 9}, {29, 4, 14, 9, 1}, {46, 4, 14, 9}, {4, 16, 12, 9, 1}, {19, 16, 30, 9}, {4, 28, 18, 9}};
                case "TilePane" -> new double[][] {{4, 4, 16, 15}, {24, 4, 16, 15, 1}, {44, 4, 16, 15}, {4, 22, 16, 15, 1}, {24, 22, 16, 15}};
                case "Pane" -> new double[][] {{6, 6, 20, 10}, {34, 14, 22, 8, 1}, {14, 26, 14, 10}};
                case "ScrollPane" -> new double[][] {{4, 4, 48, 34}, {55, 4, 5, 34}, {55, 8, 5, 12, 1}};
                case "SplitPane" -> new double[][] {{4, 4, 20, 34}, {26, 4, 3, 34, 1}, {31, 4, 29, 34}};
                case "TabPane" -> new double[][] {{4, 4, 18, 8, 1}, {24, 4, 18, 8}, {4, 12, 56, 26, 1}};
                case "TitledPane" -> new double[][] {{4, 4, 56, 9, 1}, {4, 14, 56, 24}};
                case "Accordion" -> new double[][] {{4, 4, 56, 8, 1}, {4, 13, 56, 14}, {4, 28, 56, 8, 1}};
                case "Region" -> new double[][] {{4, 10, 8, 22}, {14, 20, 36, 2, 1}, {52, 10, 8, 22}};
                case "Group" -> new double[][] {{12, 8, 18, 18}, {26, 16, 22, 18, 1}};
                case "ImageView" -> new double[][] {{6, 4, 52, 34}, {12, 24, 40, 10, 1}, {42, 9, 9, 9, 1}};
                default -> new double[0][];
            };
        }
    }
}
