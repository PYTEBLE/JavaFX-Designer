package designer.ui;

import designer.Studio;
import designer.Styles;
import designer.model.Doc;
import designer.model.Element;
import designer.model.Rendered;
import designer.model.Theme;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;

/** Die Leiste mit fertigen Stilen. Jede Kachel ist ein Bild echter Bedienelemente mit genau dem CSS, das ein Klick einsetzt. */
public final class Gallery extends BorderPane {
    private static final PseudoClass CHOSEN = PseudoClass.getPseudoClass("chosen");
    private static final double WIDTH = 132, HEIGHT = 78;

    private final Studio studio;
    private final Styles styles;
    private final HBox ownRow = new HBox();
    private final VBox ownGroup;
    private Button ownJump;
    private final Button keep;
    private final HBox strip = new HBox();
    private final ScrollPane scroll = new ScrollPane(strip);
    private final FlowPane jumps = new FlowPane();
    private final VBox left = new VBox();
    private final Button unpaint;
    private final List<Button> tiles = new ArrayList<>();
    private boolean compact;
    private String shown = "";

    public Gallery(Studio studio, Styles styles, Runnable name) {
        this.studio = studio;
        this.styles = styles;
        getStyleClass().add("tray");
        strip.getStyleClass().add("tray-strip");
        Label title = new Label("Stil");
        title.getStyleClass().add("section-head");
        jumps.getStyleClass().add("tray-jumps");
        jumps.setPrefWrapLength(190);
        ownRow.getStyleClass().add("tray-row");
        ownGroup = group("Eigene", ownRow);
        ownJump = (Button) jumps.getChildren().get(0);
        for (Theme.Group g : Theme.Group.values()) {
            HBox row = new HBox();
            row.getStyleClass().add("tray-row");
            if (g == Theme.Group.LIGHT) row.getChildren().add(tile(null));
            Theme.ALL.stream().filter(t -> t.group() == g).forEach(t -> row.getChildren().add(tile(t)));
            group(g.label, row);
        }
        scroll.getStyleClass().add("s-scroll");
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setFitToHeight(true);
        // Ein gewöhnliches Mausrad soll die Leiste zur Seite bewegen.
        scroll.addEventFilter(ScrollEvent.SCROLL, e -> {
            double d = e.getDeltaX() != 0 ? e.getDeltaX() : e.getDeltaY(), extra = extra();
            if (extra > 0) scroll.setHvalue(scroll.getHvalue() - d / extra);
            e.consume();
        });
        unpaint = Inspector.button("Eigene Farben lösen", () -> {
            int n = studio.painted();
            studio.unpaint();
            studio.say(n == 1 ? "Ein Element folgt jetzt wieder dem Stil. Strg Z holt seine Farben zurück." : n + " Elemente folgen jetzt wieder dem Stil. Strg Z holt ihre Farben zurück.");
        });
        unpaint.setTooltip(new javafx.scene.control.Tooltip("Einzeln gefärbte Elemente folgen dem Stil nicht. Hier nimmst du ihre Farben heraus."));
        keep = Inspector.button("Als eigenen Stil speichern", name);
        left.getChildren().addAll(title, jumps, keep, unpaint);
        left.getStyleClass().add("tray-search");
        setLeft(left);
        setCenter(scroll);
        studio.onDocument(this::mark);
        styles.onChange(this::own);
        own();
        mark();
    }

    private VBox group(String label, HBox row) {
        Label head = new Label(label);
        head.getStyleClass().add("tray-head");
        VBox group = new VBox(head, row);
        strip.getChildren().add(group);
        Button b = Inspector.button(label, () -> to(group));
        b.getStyleClass().add("jump");
        jumps.getChildren().add(b);
        return group;
    }

    /** Baut die eigenen Stile neu auf, nachdem einer dazukam oder wegfiel. */
    private void own() {
        tiles.removeAll(ownRow.getChildren());
        ownRow.getChildren().clear();
        for (Styles.Own o : styles.all()) {
            Button b = tile(o.name(), Theme.apply("", o.name(), o.css()), () -> studio.theme(o));
            b.setTooltip(new javafx.scene.control.Tooltip("Rechtsklick löscht"));
            javafx.scene.control.MenuItem away = new javafx.scene.control.MenuItem("„" + o.name() + "“ löschen");
            away.setOnAction(e -> {
                try {
                    styles.delete(o.name());
                    studio.say("Der Stil „" + o.name() + "“ ist gelöscht. Projekte, die ihn benutzen, behalten ihr Aussehen.");
                } catch (IOException x) {
                    studio.say("Löschen ging nicht: " + x.getMessage());
                }
            });
            b.setContextMenu(new javafx.scene.control.ContextMenu(away));
            ownRow.getChildren().add(b);
        }
        for (Node n : List.of(ownGroup, ownJump)) {
            n.setVisible(!ownRow.getChildren().isEmpty());
            n.setManaged(n.isVisible());
        }
        shown = "";
        if (keep != null) mark();
    }

    private double extra() {
        return strip.getWidth() - scroll.getViewportBounds().getWidth();
    }

    private void to(Node group) {
        if (extra() > 0) scroll.setHvalue(Math.min(1, group.getBoundsInParent().getMinX() / extra()));
    }

    /** In niedrigen Fenstern bleiben nur die Namen stehen. */
    public void setCompact(boolean c) {
        if (compact == c) return;
        compact = c;
        for (Node n : List.of(jumps, unpaint, keep)) {
            n.setVisible(!c);
            n.setManaged(!c);
        }
        left.setStyle(c ? "-fx-pref-width: 56; -fx-min-width: 56;" : "");
        tiles.forEach(t -> t.setContentDisplay(c ? javafx.scene.control.ContentDisplay.TEXT_ONLY : javafx.scene.control.ContentDisplay.TOP));
        mark();
    }

    private void mark() {
        String now = Theme.current(studio.doc().sheet.text);
        boolean differs = !String.valueOf(now).equals(shown);
        shown = String.valueOf(now);
        for (Button b : tiles) {
            boolean on = java.util.Objects.equals(b.getUserData(), now);
            b.pseudoClassStateChanged(CHOSEN, on);
            if (on && differs) javafx.application.Platform.runLater(() -> reveal(b));
        }
        unpaint.setVisible(!compact && now != null && studio.painted() > 0);
        unpaint.setManaged(unpaint.isVisible());
    }

    private void reveal(Node n) {
        if (extra() <= 0) return;
        var b = strip.sceneToLocal(n.localToScene(n.getLayoutBounds()));
        double view = scroll.getViewportBounds().getWidth(), from = scroll.getHvalue() * extra();
        if (b.getMinX() < from) scroll.setHvalue(Math.max(0, b.getMinX() - 20) / extra());
        else if (b.getMaxX() > from + view) scroll.setHvalue(Math.min(1, (b.getMaxX() + 20 - view) / extra()));
    }

    private Button tile(Theme t) {
        return tile(t == null ? "Ohne" : t.name(), t == null ? "" : Theme.apply("", t), () -> studio.theme(t));
    }

    private Button tile(String name, String css, Runnable use) {
        Button b = new Button(name, picture(css));
        b.setUserData(css.isEmpty() ? null : name);
        b.setContentDisplay(compact ? javafx.scene.control.ContentDisplay.TEXT_ONLY : javafx.scene.control.ContentDisplay.TOP);
        b.setAlignment(Pos.BOTTOM_LEFT);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.getStyleClass().add("style-tile");
        b.setAccessibleText("Stil " + name);
        b.setOnAction(e -> {
            use.run();
            int n = studio.painted();
            if (!css.isEmpty() && n > 0) studio.say((n == 1 ? "Ein Element hat eine eigene Farbe und behält sie." : n + " Elemente haben eigene Farben und behalten sie.") + " „Eigene Farben lösen“ gleicht sie an.");
        });
        tiles.add(b);
        return b;
    }

    /** Als Bild, damit weder der Editor den Stil noch der Stil den Editor berührt. */
    private static Node picture(String css) {
        Element box = new Element("VBox").set("spacing", "9").set("#padding", "14 16 14 16").set("prefWidth", "220").set("prefHeight", "130");
        box.add("children", new Element("Label").set("text", "Überschrift").set("styleClass", "titel").set("style", "-fx-font-size: 19px;"));
        box.add("children", new Element("TextField").set("text", "Eingabe"));
        box.add("children", new Element("HBox").set("spacing", "8").add("children", new Element("Button").set("text", "Weiter").set("styleClass", "haupt"))
                .add("children", new Element("Button").set("text", "Zurück")));
        Doc d = new Doc(box);
        if (!css.isEmpty()) {
            d.sheet.text = css;
            d.sheet.attach(box);
        }
        try {
            Scene scene = new Scene(Rendered.of(d).root, 220, 130);
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            SnapshotParameters p = new SnapshotParameters();
            double k = WIDTH / 220 * 2;
            p.setTransform(new Scale(k, k));
            ImageView v = new ImageView(scene.getRoot().snapshot(p, null));
            v.setViewport(new javafx.geometry.Rectangle2D(0, 0, WIDTH * 2, HEIGHT * 2));
            v.setFitWidth(WIDTH);
            v.setFitHeight(HEIGHT);
            v.setSmooth(true);
            Rectangle clip = new Rectangle(WIDTH, HEIGHT);
            clip.setArcWidth(14);
            clip.setArcHeight(14);
            StackPane rim = new StackPane(), frame = new StackPane(v, rim);
            rim.getStyleClass().add("style-shot");
            frame.setClip(clip);
            frame.setMaxSize(WIDTH, HEIGHT);
            return frame;
        } catch (IOException e) {
            return new Label(e.getMessage());
        }
    }
}
