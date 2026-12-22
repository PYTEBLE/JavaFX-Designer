package designer.model;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Accordion;
import javafx.scene.control.TabPane;

/** Der Entwurf als echte JavaFX-Knoten, geladen über den FXMLLoader wie später im fertigen Programm. */
public final class Rendered {
    public final Parent root;
    private final Map<Integer, Object> objects = new HashMap<>();

    private Rendered(Parent root) {
        this.root = root;
    }

    public static Rendered of(Doc doc) throws IOException {
        FXMLLoader loader = new FXMLLoader();
        loader.setLocation(base(doc));
        Object loaded;
        try {
            loaded = loader.load(new ByteArrayInputStream(FxmlWriter.design(doc).getBytes(StandardCharsets.UTF_8)));
        } catch (RuntimeException e) {
            throw new IOException(reason(e), e);
        } catch (IOException e) {
            throw new IOException(reason(e), e);
        }
        if (!(loaded instanceof Parent p)) throw new IOException("Das oberste Element muss ein Behälter sein.");
        style(doc, p);
        Rendered r = new Rendered(p);
        doc.root.walk(e -> {
            Object o = loader.getNamespace().get(FxmlWriter.designId(e));
            if (o != null) r.objects.put(e.uid, o);
            if (o instanceof javafx.scene.chart.PieChart pie) Charts.slices(e).forEach(s -> pie.getData().add(new javafx.scene.chart.PieChart.Data(s.name(), s.value())));
        });
        return r;
    }

    /** Hängt die gemeinsame Vorlage an ihrer Stelle in der Reihenfolge an. */
    private static void style(Doc doc, Parent p) {
        int at = 0;
        for (String ref : Sheet.references(doc.root)) {
            if (doc.sheet.name.equals(Sheet.local(ref))) {
                if (doc.sheet.text.isBlank()) return;
                Path file = doc.sheet.file;
                String css = file == null ? doc.sheet.text : Css.absolute(doc.sheet.text, file.toAbsolutePath().getParent().toUri());
                p.getStylesheets().add(Math.min(at, p.getStylesheets().size()), "data:text/css;charset=UTF-8;base64," + java.util.Base64.getEncoder().encodeToString(css.getBytes(StandardCharsets.UTF_8)));
                return;
            }
            at++;
        }
    }

    /** Zeigt Elemente dieser Art so, als läge gerade die Maus darauf; nur für die Leinwand. */
    public void force(Element e, String state) {
        if (state.isEmpty() || !(object(e) instanceof Node n)) return;
        n.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass(state.substring(1)), true);
    }

    private static URL base(Doc doc) throws IOException {
        Path dir = doc.file != null ? doc.file.toAbsolutePath().getParent() : Path.of(System.getProperty("user.home"));
        return dir.resolve("entwurf.fxml").toUri().toURL();
    }

    /** Die eigentliche Ursache ohne die Pfadzeilen, die der FXMLLoader anhängt. */
    private static String reason(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage();
        if (m == null || m.isBlank()) return t.getClass().getSimpleName();
        return m.lines().filter(l -> !l.isBlank()).findFirst().orElse(m).trim();
    }

    public Object object(Element e) {
        return e == null ? null : objects.get(e.uid);
    }

    public Node node(Element e) {
        return object(e) instanceof Node n ? n : null;
    }

    /** Klappt Reiter und Abschnitte so auf, dass das Element zu sehen ist. */
    public void reveal(Element e) {
        for (Element x = e; x != null && x.parent != null; x = x.parent) {
            if (object(x) instanceof javafx.scene.control.Tab tab && object(x.parent) instanceof TabPane pane) pane.getSelectionModel().select(tab);
            if (object(x) instanceof javafx.scene.control.TitledPane tp && object(x.parent) instanceof Accordion acc) {
                tp.setAnimated(false);
                acc.setExpandedPane(tp);
            }
        }
    }
}
