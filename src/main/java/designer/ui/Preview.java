package designer.ui;

import designer.Studio;
import designer.model.Action;
import designer.model.Checks;
import designer.model.Doc;
import designer.model.Element;
import designer.model.Rendered;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

/** Der Entwurf zum Ausprobieren. Klicks tun hier dasselbe wie der Controller, den der Export schreibt. */
final class Preview {
    private final Studio studio;
    private final Stage owner;
    private Stage stage;

    Preview(Studio studio, Stage owner) {
        this.studio = studio;
        this.owner = owner;
    }

    void show(Doc d, double w, double h) throws IOException {
        if (stage == null) {
            stage = new Stage();
            stage.initOwner(owner);
        }
        // Ein Dialog von vorhin gehört nicht mehr zu dem, was jetzt gezeigt wird.
        for (Window o : List.copyOf(Window.getWindows())) if (o instanceof Stage s && s.getOwner() == stage) s.hide();
        fill(stage, d, w, h);
        stage.show();
        stage.toFront();
    }

    private void fill(Stage s, Doc d, double w, double h) throws IOException {
        s.setScene(scene(s, d, w, h));
        s.setTitle("Vorschau: " + d.name());
        s.sizeToScene();
    }

    private Scene scene(Stage s, Doc d, double w, double h) throws IOException {
        Rendered r = Rendered.of(d);
        List<Element> fields = Checks.in(d);
        d.root.walk(e -> {
            Action a = Action.of(e);
            boolean check = a.check() && !fields.isEmpty();
            if (a.kind() == Action.Kind.NONE && !check) return;
            // Erst nach dem Klick handeln, sonst verschwindet das Fenster mitten in dessen Verarbeitung.
            Runnable go = () -> javafx.application.Platform.runLater(() -> {
                if (!check || passes(r, fields)) act(s, a);
            });
            Object o = r.object(e);
            if (o instanceof ButtonBase b) b.setOnAction(x -> go.run());
            else if (o instanceof MenuItem m) m.setOnAction(x -> go.run());
            else if (o instanceof Node n) n.setOnMouseClicked(x -> go.run());
        });
        return new Scene(r.root, w, h);
    }

    private void act(Stage s, Action a) {
        if (a.opens()) {
            Doc to = studio.window(a.text());
            if (to == null) return;
            try {
                if (a.kind() == Action.Kind.WINDOW) {
                    fill(s, to, to.width(), to.height());
                    return;
                }
                Stage dialog = new Stage();
                dialog.initOwner(s);
                dialog.initModality(Modality.WINDOW_MODAL);
                fill(dialog, to, to.width(), to.height());
                dialog.show();
            } catch (IOException e) {
                studio.say("„" + to.name() + "“ lässt sich nicht zeigen: " + e.getMessage());
            }
        } else if (a.kind() == Action.Kind.CLOSE) s.hide();
        else if (a.tells()) {
            Alert.AlertType type = switch (a.kind()) {
                case WARNING -> Alert.AlertType.WARNING;
                case ERROR -> Alert.AlertType.ERROR;
                case QUESTION -> Alert.AlertType.CONFIRMATION;
                default -> Alert.AlertType.INFORMATION;
            };
            Alert alert = a.kind() == Action.Kind.QUESTION ? new Alert(type, a.text(), ButtonType.YES, ButtonType.NO) : new Alert(type, a.text());
            alert.initOwner(s);
            alert.setHeaderText(null);
            alert.getDialogPane().getStylesheets().addAll(s.getScene().getRoot().getStylesheets());
            alert.show();
        }
    }

    private static boolean passes(Rendered r, List<Element> fields) {
        Map<Node, String> wrong = new LinkedHashMap<>();
        List<Node> all = new ArrayList<>();
        for (Element e : fields) {
            Node n = r.node(e);
            if (n == null) continue;
            all.add(n);
            String p = Checks.problem(e, n);
            if (p != null) wrong.put(n, p);
        }
        for (Node n : all) {
            String style = n.getStyle() == null ? "" : n.getStyle().replace(Checks.MARK, "");
            n.setStyle(wrong.containsKey(n) ? style + Checks.MARK : style);
        }
        if (wrong.isEmpty()) return true;
        Node first = wrong.keySet().iterator().next();
        first.requestFocus();
        Tooltip hint = new Tooltip(wrong.get(first));
        hint.setAutoHide(true);
        var at = first.localToScreen(first.getLayoutBounds());
        if (at != null) hint.show(first, at.getMinX(), at.getMaxY() + 4);
        PauseTransition end = new PauseTransition(Duration.seconds(4));
        end.setOnFinished(x -> hint.hide());
        end.play();
        return false;
    }
}
