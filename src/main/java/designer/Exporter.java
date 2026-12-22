package designer;

import designer.model.Action;
import designer.model.Charts;
import designer.model.Checks;
import designer.model.ControllerWriter;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlWriter;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Schreibt den Entwurf zum Weiterverwenden an einen anderen Ort: ausgewählte Dateien oder ein ganzes Maven-Projekt.
 * Der Entwurf selbst bleibt dabei, wie er ist.
 */
public final class Exporter {
    /** Was exportiert wird. Bei einem Projekt gehören FXML, CSS und Controller immer dazu. */
    public record Options(boolean project, boolean fxml, boolean css, boolean controllers, List<Doc> windows, Doc first, String name, String pkg) {}

    /** {@code missing} sind Bilder, die es nicht mehr gibt, {@code foreign} Klassen, die nur der Nutzer hat,
     * {@code open} Methoden mit eigenem Code, denen die gewählte Aktion noch fehlt. */
    public record Result(Path folder, List<String> written, List<String> kept, Set<String> missing, Set<String> foreign, List<String> open) {}

    private enum Mode { REPLACE, KEEP, EXTEND }

    private record Item(Mode mode, String text, Doc doc, Path source) {}

    private static final String JAVA = "src/main/java/", RESOURCES = "src/main/resources/";

    private final Options o;
    private final Map<String, Item> items = new LinkedHashMap<>();
    private final Set<String> missing = new LinkedHashSet<>(), foreign = new LinkedHashSet<>();
    /** Ordner für FXML, CSS und Bilder innerhalb des Ziels. */
    private final String place;
    private final String base;

    private Exporter(Options o) {
        this.o = o;
        place = o.project ? RESOURCES + o.pkg.replace('.', '/') + "/" : "";
        base = o.project ? "/" + o.pkg.replace('.', '/') + "/" : "";
        plan();
    }

    /** Die Dateien, die entstehen, mit Pfad ab dem Zielordner. */
    public static List<String> files(Options o) {
        return List.copyOf(new Exporter(o).items.keySet());
    }

    /** Vorhandene Dateien, die ersetzt würden. Eigener Java-Code ist nie dabei. */
    public static List<String> replaced(Options o, Path folder) {
        return new Exporter(o).items.entrySet().stream().filter(e -> e.getValue().mode == Mode.REPLACE && Files.exists(folder.resolve(e.getKey()))).map(Map.Entry::getKey).toList();
    }

    public static Result run(Options o, Path folder) throws IOException {
        Exporter x = new Exporter(o);
        List<String> written = new ArrayList<>(), kept = new ArrayList<>(), open = new ArrayList<>();
        for (var e : x.items.entrySet()) {
            Path to = folder.resolve(e.getKey());
            Item i = e.getValue();
            Files.createDirectories(to.toAbsolutePath().getParent());
            boolean there = Files.exists(to);
            if (i.source != null) {
                if (!there || !Files.isSameFile(i.source, to)) Files.copy(i.source, to, StandardCopyOption.REPLACE_EXISTING);
            } else if (there && i.mode == Mode.KEEP) {
                kept.add(e.getKey());
                continue;
            } else if (there && i.mode == Mode.EXTEND) {
                String old = Files.readString(to), next = ControllerWriter.extend(old, i.doc, x.base, open);
                if (next.equals(old)) {
                    kept.add(e.getKey());
                    continue;
                }
                Studio.write(to, next);
            } else Studio.write(to, i.text);
            written.add(e.getKey());
        }
        return new Result(folder, written, kept, x.missing, x.foreign, open);
    }

    /** Fenster, denen ein Controller fehlt, ohne den ihr FXML nicht lädt oder unvollständig bleibt. */
    public static List<Doc> withoutController(List<Doc> windows) {
        return windows.stream().filter(d -> !d.fxRoot && blank(d.controller) && needsController(d)).toList();
    }

    /** Für Methoden, Meldungen, Dialoge, Prüfungen und die Werte von Kreisdiagrammen. */
    public static boolean needsController(Doc d) {
        boolean[] any = {!Checks.in(d).isEmpty()};
        d.root.walk(e -> {
            Action a = Action.of(e);
            any[0] |= Charts.needsCode(e) || a.tells() || a.kind() == Action.Kind.DIALOG || a.kind() == Action.Kind.CLOSE;
        });
        return any[0] || handles(d);
    }

    public static boolean handles(Doc d) {
        boolean[] any = {false};
        d.root.walk(e -> any[0] |= e.attrs.entrySet().stream().anyMatch(a -> a.getKey().matches("on[A-Z]\\w*") && a.getValue().startsWith("#")));
        return any[0];
    }

    // ---------------------------------------------------------------- Plan

    private void plan() {
        boolean fxml = o.project || o.fxml, css = o.project || o.css, controllers = o.project || o.controllers;
        String app = "App", main = "Main";
        for (Doc d : o.windows) {
            if (!blank(d.controller) && d.controller.endsWith("App")) app = "AppStart";
            if (!blank(d.controller) && d.controller.endsWith("Main")) main = "MainStart";
        }
        if (o.project) {
            items.put("pom.xml", new Item(Mode.KEEP, pom(main), null, null));
            String src = JAVA + o.pkg.replace('.', '/') + "/";
            items.put(src + main + ".java", new Item(Mode.KEEP, main(main, app), null, null));
            items.put(src + app + ".java", new Item(Mode.KEEP, app(app), null, null));
        }
        List<Doc> ready = o.windows.stream().map(this::prepared).toList();
        if (fxml) for (Doc d : ready) items.put(place + d.title, new Item(Mode.REPLACE, FxmlWriter.export(d), null, null));
        if (css && !o.windows.isEmpty()) sheet();
        if (controllers) for (Doc d : ready) {
            if (blank(d.controller)) continue;
            String path = o.project ? JAVA + d.controller.replace('.', '/') : d.controller.substring(d.controller.lastIndexOf('.') + 1);
            items.put(path + ".java", new Item(Mode.EXTEND, ControllerWriter.write(d, base), d, null));
        }
    }

    /** Eine Kopie des Fensters, wie sie am neuen Ort stehen muss. */
    private Doc prepared(Doc d) {
        Doc c = new Doc(d.root.snapshot());
        c.title = d.title;
        c.file = d.file;
        c.fxRoot = d.fxRoot;
        c.imports.addAll(d.imports);
        c.instructions.addAll(d.instructions);
        c.controller = blank(d.controller) ? null : d.controller.trim();
        boolean links = !d.fxRoot && links(c);
        if (o.project && c.controller == null && !d.fxRoot && (links || needsController(c))) c.controller = ControllerWriter.className(d);
        if (o.project && c.controller != null && !c.controller.contains(".")) c.controller = o.pkg + "." + c.controller;
        if (c.controller != null && (o.project || o.controllers)) wire(c);
        if (o.project || o.fxml) c.root.walk(e -> image(e, d));
        if (o.project || o.css) sheets(c.root, d);
        if (c.controller != null) names(c);
        c.root.walk(e -> {
            if (!c.renderable(e) && !e.type.contains(":")) foreign.add(e.type);
        });
        return c;
    }

    private Doc target(Element e) {
        Action a = Action.of(e);
        return !a.opens() ? null : o.windows.stream().filter(w -> !w.fxRoot && w.title.equalsIgnoreCase(a.text())).findFirst().orElse(null);
    }

    private boolean links(Doc c) {
        boolean[] any = {false};
        c.root.walk(e -> any[0] |= target(e) != null);
        return any[0];
    }

    /** Was in der Vorschau beim Klick geschieht, soll es auch im Programm tun. */
    private void wire(Doc c) {
        boolean checks = !Checks.in(c).isEmpty();
        c.root.walk(e -> {
            Action a = Action.of(e);
            Doc to = target(e);
            boolean check = a.check() && checks;
            if (a.opens() ? to == null && !check : a.kind() == Action.Kind.NONE && !check) return;
            String event = Action.event(e);
            if (e.get(event) != null) return;
            if (to == null || check) {
                e.set(event, "#" + ControllerWriter.methodName(c, e));
                return;
            }
            boolean menu = e.type.endsWith("MenuItem"), action = event.equals("onAction");
            String name = "oeffne" + ControllerWriter.className(to).replaceFirst("Controller$", "") + (a.kind() == Action.Kind.DIALOG ? "Dialog" : "");
            // Je Ereignisart eine eigene Methode, weil sich ihre Parameter unterscheiden.
            e.set(event, "#" + name + (menu ? "AusMenue" : action ? "" : "PerKlick"));
        });
    }

    /** Der Controller erreicht Kreisdiagramme und geprüfte Felder nur über ihre fx:id. */
    private static void names(Doc c) {
        Set<String> taken = new LinkedHashSet<>();
        c.root.walk(e -> taken.add(e.get("fx:id")));
        c.root.walk(e -> {
            if (Checks.of(e) != null && e.get("fx:id") == null) {
                e.set("fx:id", ControllerWriter.fieldName(c, e));
                taken.add(e.get("fx:id"));
            }
            if (!Charts.needsCode(e) || e.get("fx:id") != null) return;
            String id = "kreisdiagramm";
            for (int i = 2; !taken.add(id); i++) id = "kreisdiagramm" + i;
            e.set("fx:id", id);
        });
    }

    private void image(Element e, Doc d) {
        String v = e.get("#image");
        if (v == null) return;
        try {
            Path from;
            String rel = null;
            if (v.startsWith("@") && !v.startsWith("@/")) {
                if (d.file == null) return;
                rel = new URI(v.substring(1).replace(" ", "%20")).getPath();
                from = d.file.toAbsolutePath().getParent().resolve(rel).normalize();
                if (rel.contains("..")) rel = null;
            } else if (v.startsWith("file:")) from = Path.of(new URI(v.replace(" ", "%20")));
            else return;
            if (!Files.isRegularFile(from)) {
                missing.add(from.getFileName().toString());
                return;
            }
            if (rel == null) {
                rel = free("bilder/" + from.getFileName(), from);
                e.set("#image", "@" + new URI(null, null, rel, null).getRawPath());
            }
            items.put(place + rel, new Item(Mode.REPLACE, null, null, from));
        } catch (URISyntaxException | IllegalArgumentException x) {
            missing.add(v);
        }
    }

    private void sheet() {
        var s = o.windows.get(0).sheet;
        if (s.text.isBlank() || o.windows.stream().noneMatch(w -> s.isUsedBy(w.root))) return;
        items.put(place + s.name, new Item(Mode.REPLACE, s.text, null, null));
        if (s.file != null) assets(s.text, s.file, s.name);
    }

    /** Stilvorlagen, die ein Fenster zusätzlich zur gemeinsamen hat, etwa nach einem Import. */
    private void sheets(Element root, Doc d) {
        for (String ref : designer.model.Sheet.references(root)) {
            if (d.sheet.name.equals(designer.model.Sheet.local(ref))) continue;
            Path from;
            String name;
            try {
                if (ref.startsWith("file:")) {
                    from = Path.of(new URI(ref.replace(" ", "%20")));
                    name = free("stile/" + from.getFileName(), from);
                } else if (designer.model.Sheet.local(ref) != null && d.file != null) {
                    name = designer.model.Sheet.local(ref);
                    from = d.file.toAbsolutePath().getParent().resolve(name);
                } else continue;
                if (!Files.isRegularFile(from)) {
                    missing.add(from.getFileName().toString());
                    continue;
                }
                items.put(place + name, new Item(Mode.REPLACE, null, null, from));
                assets(Files.readString(from), from, name);
                if (ref.startsWith("file:")) swap(root, ref, "@" + new URI(null, null, name, null).getRawPath());
            } catch (IOException | URISyntaxException | IllegalArgumentException x) {
                missing.add(ref);
            }
        }
    }

    /** Zwei gleichnamige Dateien aus verschiedenen Ordnern dürfen sich nicht verdrängen. */
    private String free(String wish, Path from) {
        int dot = wish.lastIndexOf('.');
        String n = wish;
        for (int i = 2; items.get(place + n) != null && !from.equals(items.get(place + n).source); i++) n = wish.substring(0, dot) + i + wish.substring(dot);
        return n;
    }

    private static void swap(Element root, String from, String to) {
        String v = root.get("stylesheets");
        if (v != null) root.attrs.put("stylesheets", v.replace(from, to));
        root.raw.replaceAll(r -> !r.name().equals("stylesheets") ? r : new designer.model.Raw(r.name(), r.attrs(), r.children().stream().map(c -> {
            Map<String, String> attrs = new LinkedHashMap<>(c.attrs());
            attrs.replaceAll((k, x) -> x.equals(from) ? to : x);
            return new designer.model.Raw(c.name(), attrs, c.children(), c.text());
        }).toList(), r.text()));
    }

    /** Bilder und Schriften, auf die eine CSS-Datei zeigt. */
    private void assets(String css, Path file, String name) {
        int slash = name.lastIndexOf('/');
        var m = java.util.regex.Pattern.compile("url\\(\\s*[\"']?([^\"')]+)[\"']?\\s*\\)").matcher(css);
        while (m.find()) {
            String rel = m.group(1).trim();
            if (rel.contains(":") || rel.contains("..") || rel.startsWith("/")) continue;
            Path from = file.toAbsolutePath().getParent().resolve(rel);
            if (Files.isRegularFile(from)) items.put(place + name.substring(0, slash + 1) + rel, new Item(Mode.REPLACE, null, null, from));
            else missing.add(rel);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    // ---------------------------------------------------------------- Projektdateien

    private String app(String app) {
        String title = o.first.title.replaceFirst("(?i)\\.fxml$", "");
        return """
                package %s;

                import java.io.IOException;
                import javafx.application.Application;
                import javafx.fxml.FXMLLoader;
                import javafx.scene.Parent;
                import javafx.scene.Scene;
                import javafx.stage.Stage;

                public class %s extends Application {
                    @Override
                    public void start(Stage stage) throws IOException {
                        Parent root = FXMLLoader.load(getClass().getResource("%s"));
                        stage.setTitle("%s");
                        stage.setScene(new Scene(root));
                        stage.show();
                    }
                }
                """.formatted(o.pkg, app, escape(o.first.title), escape(title));
    }

    private String main(String main, String app) {
        return """
                package %s;

                import javafx.application.Application;

                /** Startet das Programm. Als eigene Klasse, weil Java eine Application-Klasse nicht direkt vom Klassenpfad startet. */
                public class %s {
                    public static void main(String[] args) {
                        Application.launch(%s.class, args);
                    }
                }
                """.formatted(o.pkg, main, app);
    }

    private String pom(String main) {
        Set<String> modules = new LinkedHashSet<>(List.of("controls", "fxml"));
        for (Doc d : o.windows) d.root.walk(e -> {
            String c = d.resolve(e.type);
            if (c != null && c.startsWith("javafx.scene.web")) modules.add("web");
            if (c != null && c.startsWith("javafx.scene.media")) modules.add("media");
        });
        StringBuilder deps = new StringBuilder();
        for (String m : modules) deps.append("    <dependency>\n      <groupId>org.openjfx</groupId>\n      <artifactId>javafx-").append(m).append("</artifactId>\n      <version>${javafx.version}</version>\n    </dependency>\n");
        String id = o.name.toLowerCase(java.util.Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
                  <modelVersion>4.0.0</modelVersion>
                  <groupId>%s</groupId>
                  <artifactId>%s</artifactId>
                  <version>1.0-SNAPSHOT</version>

                  <properties>
                    <maven.compiler.release>17</maven.compiler.release>
                    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
                    <javafx.version>21.0.13</javafx.version>
                  </properties>

                  <dependencies>
                %s  </dependencies>

                  <build>
                    <plugins>
                      <plugin>
                        <artifactId>maven-compiler-plugin</artifactId>
                        <version>3.13.0</version>
                      </plugin>
                      <plugin>
                        <groupId>org.openjfx</groupId>
                        <artifactId>javafx-maven-plugin</artifactId>
                        <version>0.0.8</version>
                        <configuration>
                          <mainClass>%s.%s</mainClass>
                        </configuration>
                      </plugin>
                    </plugins>
                  </build>
                </project>
                """.formatted(o.pkg, id.isEmpty() ? "app" : id, deps, o.pkg, main);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
