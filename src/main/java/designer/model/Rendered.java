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
        Rendered r = new Rendered(p);
        doc.root.walk(e -> {
            Object o = loader.getNamespace().get(FxmlWriter.designId(e));
            if (o != null) r.objects.put(e.uid, o);
        });
        return r;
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
