package designer.ui;

import designer.Studio;
import designer.model.Catalog;
import designer.model.Element;
import designer.model.FxmlWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Das FXML als bedienbare Gliederung: Was hier steht, steht so auch in der Datei. */
public final class Structure extends StackPane {
    public enum View { TREE, SOURCE, CSS }

    private final Studio studio;
    private final VBox rows = new VBox();
    private final ScrollPane scroll = new ScrollPane(rows);
    private final TextArea source = new TextArea();
    private final TextArea css = new TextArea();
    private final List<Row> list = new ArrayList<>();
    private Row over;
    private String where;
    private boolean collapse;

    public Structure(Studio studio) {
        this.studio = studio;
        rows.getStyleClass().add("rows");
        scroll.getStyleClass().add("s-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        source.setEditable(false);
        source.getStyleClass().add("source");
        source.setAccessibleText("FXML-Quelltext");
        source.setVisible(false);
        css.getStyleClass().add("source");
        css.setAccessibleText("Gemeinsame CSS-Datei");
        css.setPromptText("Noch keine gemeinsamen Stile.\n\nHier kannst du CSS auch von Hand schreiben, es wirkt sofort in allen Fenstern:\n\n.button:hover {\n    -fx-background-color: #1f6feb;\n}");
        css.setVisible(false);
        css.textProperty().addListener(o -> typed());
        getChildren().addAll(scroll, source, css);
        studio.onDocument(this::rebuild);
        studio.onSelection(this::mark);
        rebuild();
    }

    /** Zeigt die Gliederung, das FXML oder die gemeinsame CSS-Datei. */
    public void show(View v) {
        scroll.setVisible(v == View.TREE);
        source.setVisible(v == View.SOURCE);
        css.setVisible(v == View.CSS);
        if (v == View.SOURCE) source.setText(FxmlWriter.export(studio.doc()));
        if (v == View.CSS) css.setText(studio.doc().sheet.text);
    }

    private void typed() {
        String now = css.getText();
        if (!css.isVisible() || now.equals(studio.doc().sheet.text)) return;
        studio.shared("css", () -> studio.doc().sheet.text = now);
    }

    private void rebuild() {
        double v = scroll.getVvalue();
        rows.getChildren().clear();
        list.clear();
        add(studio.doc().root, 0);
        scroll.setVvalue(v);
        if (source.isVisible()) {
            double top = source.getScrollTop();
            source.setText(FxmlWriter.export(studio.doc()));
            source.setScrollTop(top);
        }
        if (css.isVisible() && !css.getText().equals(studio.doc().sheet.text)) {
            double top = css.getScrollTop();
            css.setText(studio.doc().sheet.text);
            css.setScrollTop(top);
        }
        mark();
    }

    private void add(Element e, int depth) {
        Row r = new Row(e, depth);
        list.add(r);
        rows.getChildren().add(r);
        for (Element c : e.children) add(c, depth + 1);
    }

    private void mark() {
        for (Row r : list) {
            boolean on = studio.selection().contains(r.element);
            r.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("chosen"), on);
            if (on && r.element == studio.selected()) javafx.application.Platform.runLater(() -> bringIntoView(r));
        }
    }

    private void bringIntoView(Row r) {
        double view = scroll.getViewportBounds().getHeight(), all = rows.getHeight();
        if (r.getParent() == null || all <= view) return;
        double top = r.getBoundsInParent().getMinY(), bottom = r.getBoundsInParent().getMaxY(), now = scroll.getVvalue() * (all - view);
        if (top < now) scroll.setVvalue(top / (all - view));
        else if (bottom > now + view) scroll.setVvalue((bottom - view) / (all - view));
    }

    private static String detail(Element e) {
        for (String k : List.of("text", "promptText")) {
            String v = e.get(k);
            if (v != null) return "„" + v.replace('\n', ' ') + "“";
        }
        if (e.get("#items") != null) return e.get("#items").lines().count() + " Einträge";
        if (!e.children.isEmpty()) return e.children.size() == 1 ? "1 Kind" : e.children.size() + " Kinder";
        return "";
    }

    private final class Row extends HBox {
        final Element element;

        Row(Element e, int depth) {
            element = e;
            getStyleClass().add("row");
            for (int i = 0; i < Math.min(depth, 12); i++) {
                Region stem = new Region();
                stem.getStyleClass().add("stem");
                getChildren().add(stem);
            }
            Catalog.Type t = Catalog.get(e.type);
            Icon icon = new Icon(t == null ? "foreign" : e.type);
            icon.getStyleClass().add(t == null ? "icon-foreign" : t.isContainer() ? "icon-box" : "icon-leaf");
            Label tag = new Label(e.type);
            tag.getStyleClass().add("tag");
            tag.setMinWidth(Region.USE_PREF_SIZE);
            HBox text = new HBox();
            Catalog.Type pt = e.parent == null ? null : Catalog.get(e.parent.type);
            if (pt != null && pt.slots().size() > 1) {
                Label slot = new Label(e.slot);
                slot.getStyleClass().add("slot");
                slot.setMinWidth(Region.USE_PREF_SIZE);
                text.getChildren().add(slot);
            }
            text.getChildren().add(tag);
            if (e.get("fx:id") != null) {
                Label id = new Label(e.get("fx:id"));
                id.getStyleClass().add("fxid");
                id.setMinWidth(Region.USE_PREF_SIZE);
                text.getChildren().add(id);
            }
            String d = detail(e);
            if (!d.isEmpty()) {
                Label l = new Label(d);
                l.getStyleClass().add("detail");
                text.getChildren().add(l);
            }
            text.getStyleClass().add("row-text");
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            getChildren().addAll(icon, text);
            setAccessibleText(e.type + " " + d);

            setOnMousePressed(m -> {
                // Erst den Fokus holen, damit eine offene Eingabe noch beim alten Element ankommt.
                Structure.this.requestFocus();
                collapse = false;
                if (m.getButton() != MouseButton.PRIMARY) return;
                if (m.isShortcutDown()) studio.toggle(element);
                else if (m.isShiftDown() && studio.selected() != null) range(studio.selected(), element);
                else if (studio.selection().size() > 1 && studio.selection().contains(element)) collapse = true;
                else studio.select(element);
            });
            setOnMouseDragged(this::drag);
            setOnMouseReleased(m -> {
                Row target = over;
                String w = where;
                clear();
                if (target != null) drop(target.element, w);
                else if (collapse) studio.select(element);
            });
        }

        /** Alle Zeilen von hier bis dort. Was in einem anderen gewählten Element liegt, fällt dabei weg. */
        private void range(Element from, Element to) {
            List<Element> order = list.stream().map(x -> x.element).toList();
            int a = order.indexOf(from), b = order.indexOf(to);
            List<Element> in = new ArrayList<>(order.subList(Math.min(a, b), Math.max(a, b) + 1));
            in.removeIf(e -> e != from && e != to && (from.isWithin(e) || to.isWithin(e)));
            if (a > b) java.util.Collections.reverse(in);
            studio.select(in);
        }

        private List<Element> moving() {
            return studio.selection().contains(element) ? studio.selection() : List.of(element);
        }

        private void drag(MouseEvent m) {
            clear();
            collapse = false;
            if (moving().contains(studio.doc().root) || moving().stream().anyMatch(e -> Catalog.kindOf(e) != Catalog.kindOf(element))) return;
            for (Row r : list) {
                var b = r.localToScene(r.getLayoutBounds());
                if (m.getSceneY() < b.getMinY() || m.getSceneY() >= b.getMaxY() || moving().stream().anyMatch(r.element::isWithin)) continue;
                double f = (m.getSceneY() - b.getMinY()) / b.getHeight();
                String w = roomIn(r.element) != null && (f > 0.3 && f < 0.7 || r.element.parent == null) ? "in" : f < 0.5 ? "before" : "after";
                if (!w.equals("in") && !sibling(r.element)) return;
                over = r;
                where = w;
                r.getStyleClass().add("drop-" + w);
                return;
            }
        }

        private void clear() {
            if (over != null) over.getStyleClass().removeAll("drop-in", "drop-before", "drop-after");
            over = null;
            where = null;
        }

        private Catalog.Slot roomIn(Element c) {
            Catalog.Type t = Catalog.get(c.type);
            if (t == null) return null;
            boolean several = moving().size() > 1;
            return t.slots().stream().filter(s -> Catalog.accepts(s, Catalog.kindOf(element)) && (s.many() || !several && c.childrenIn(s.name()).isEmpty())).findFirst().orElse(null);
        }

        private boolean sibling(Element target) {
            if (target.parent == null || Catalog.get(target.parent.type) == null) return false;
            Catalog.Slot s = Catalog.get(target.parent.type).slot(target.slot);
            return s != null && s.many() && Catalog.accepts(s, Catalog.kindOf(element));
        }

        private void drop(Element target, String w) {
            List<Element> all = moving();
            List<Map<String, String>> none = java.util.Collections.nCopies(all.size(), Map.of());
            if (w.equals("in")) {
                Catalog.Slot s = roomIn(target);
                studio.move(all, target, s.name(), target.childrenIn(s.name()).size(), none);
            } else {
                studio.move(all, target.parent, target.slot, target.indexInSlot() + (w.equals("after") ? 1 : 0), none);
            }
        }
    }
}
