package designer.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;
import javafx.scene.Group;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;

/** Ein Symbol aus Lucide, 16 Pixel groß; die Farbe kommt aus der Stilvorlage. */
final class Icon extends StackPane {
    private static final Properties PATHS = new Properties();

    static {
        try (InputStream in = Icon.class.getResourceAsStream("/designer/icons.properties")) {
            PATHS.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private final SVGPath path = new SVGPath();

    Icon(String name) {
        path.getStyleClass().add("icon-path");
        path.getTransforms().add(new Scale(2 / 3.0, 2 / 3.0));
        getChildren().add(new Group(path));
        setMinSize(18, 18);
        setMaxSize(18, 18);
        setMouseTransparent(true);
        show(name);
    }

    /** Eines der Symbole, die der Nutzer in seinen Entwurf setzen kann. */
    static Icon of(designer.model.Symbols.Symbol s) {
        Icon i = new Icon("foreign");
        i.path.setContent(s.path());
        return i;
    }

    void show(String name) {
        path.setContent(PATHS.getProperty(name, PATHS.getProperty("foreign")));
    }
}
