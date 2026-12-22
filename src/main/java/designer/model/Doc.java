package designer.model;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Ein Fenster-Entwurf. Das Dateiformat ist FXML selbst, es gibt kein eigenes Projektformat. */
public final class Doc {
    static final List<String> FX_PACKAGES = List.of("javafx.scene.layout", "javafx.scene.control", "javafx.scene.shape", "javafx.scene.text",
            "javafx.scene.image", "javafx.scene.paint", "javafx.scene.effect", "javafx.scene.media", "javafx.scene.chart", "javafx.scene",
            "javafx.geometry", "javafx.collections", "javafx.scene.transform", "javafx.scene.web", "javafx.scene.canvas", "java.lang", "java.net");

    public Element root;
    public String controller;
    public boolean fxRoot;
    /** Wo der Entwurf zuletzt gespeichert wurde; null, solange es keine Datei gibt. */
    public Path file;
    /** Name im Projekt und beim nächsten Speichern, immer mit Endung. */
    public String title = "Unbenannt.fxml";
    /** Die gemeinsame Stilvorlage des Projekts. */
    public Sheet sheet = new Sheet();
    /** Importe der geöffneten Datei; eigene Klassen des Projekts bleiben so erhalten. */
    public final Set<String> imports = new TreeSet<>();

    /** Übrige Anweisungen im Kopf, etwa die Skriptsprache; sie werden nur weitergereicht. */
    public final List<String> instructions = new java.util.ArrayList<>();

    public Doc(Element root) {
        this.root = root;
    }

    public double width() {
        return root.num("prefWidth", 960);
    }

    public double height() {
        return root.num("prefHeight", 640);
    }

    /** Voller Klassenname zu einem Elementnamen oder null, wenn er sich nicht auflösen lässt. */
    public String resolve(String name) {
        Catalog.Type t = Catalog.get(name);
        String explicit = imports.stream().filter(i -> i.endsWith("." + name)).findFirst().orElse(null);
        if (explicit != null) return explicit;
        if (t != null) return t.pkg() + "." + name;
        if (name.contains(".")) {
            // Innere Klassen wie XYChart.Data; mit kleinem Anfang ist es schon der volle Name.
            if (Character.isUpperCase(name.charAt(0))) for (String pkg : FX_PACKAGES) if (classExists(pkg + "." + name.replace('.', '$'))) return pkg + "." + name.replace('.', '$');
            return name;
        }
        for (String pkg : FX_PACKAGES) {
            if (classExists(pkg + "." + name)) return pkg + "." + name;
        }
        return null;
    }

    static boolean classExists(String fqcn) {
        try {
            Class.forName(fqcn, false, Doc.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** Nur Klassen aus JavaFX und einfache Werte werden beim Bearbeiten wirklich erzeugt. */
    boolean trusted(String name) {
        String c = resolve(name);
        if (c == null) return false;
        boolean plain = List.of("java.lang.String", "java.lang.Double", "java.lang.Integer", "java.lang.Boolean", "java.lang.Float", "java.lang.Long", "java.net.URL").contains(c);
        return plain || c.startsWith("javafx.") && classExists(c);
    }

    /** True, wenn der Editor diesen Knoten darstellen kann. Eigene Klassen erscheinen als Platzhalter. */
    public boolean renderable(Element e) {
        return !e.type.contains(":") && trusted(e.type);
    }

    public String name() {
        return title;
    }
}
