package designer;

import designer.model.Css;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import designer.model.Sheet;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Eigene Bausteine: je einer eine FXML-Datei im Datenordner, dazu eine CSS-Datei mit den Stilklassen, die er benutzt.
 * So lassen sie sich auch von Hand weitergeben.
 */
public final class Blocks {
    public record Block(String name, Element element, String css) {
        public Element create() {
            return element.duplicate();
        }

        /** Ein Dokument, das nur diesen Baustein zeigt, etwa für sein Bild in der Leiste. */
        public Doc picture() {
            Doc d = new Doc(new Element("StackPane").add("children", create()));
            d.sheet.text = css;
            d.sheet.attach(d.root);
            return d;
        }
    }

    private final Path dir;
    private final List<Runnable> listeners = new ArrayList<>();

    public Blocks() {
        this(Home.dir("bausteine"));
    }

    public Blocks(Path dir) {
        this.dir = dir;
    }

    public void onChange(Runnable r) {
        listeners.add(r);
    }

    /** Unlesbare Dateien werden übergangen, damit eine kaputte nicht alle anderen versteckt. */
    public List<Block> all() {
        List<Block> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (var files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".fxml")).sorted().toList()) {
                String name = f.getFileName().toString().replaceFirst("\\.fxml$", "");
                try {
                    Path css = dir.resolve(name + ".css");
                    out.add(new Block(name, FxmlReader.read(f).root, Files.exists(css) ? Files.readString(css) : ""));
                } catch (IOException e) {
                    System.err.println("Baustein " + f + " übergangen: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("Bausteine nicht lesbar: " + e.getMessage());
        }
        return out;
    }

    /** Grund, warum ein Name nicht geht, oder null. */
    public static String problem(String name) {
        if (name.isBlank()) return "Der Baustein braucht einen Namen.";
        if (name.length() > 60 || name.startsWith(".") || name.endsWith(".") || name.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")) return "„" + name + "“ geht nicht als Name. Verwende Buchstaben, Ziffern und Leerzeichen.";
        return null;
    }

    public boolean exists(String name) {
        return Files.exists(dir.resolve(name + ".fxml"));
    }

    public void save(String name, Element e, Doc from) throws IOException {
        Files.createDirectories(dir);
        Element own = e.duplicate();
        // Der Platz im bisherigen Behälter gehört nicht zum Baustein.
        own.attrs.keySet().removeIf(k -> k.contains(".") || k.equals("layoutX") || k.equals("layoutY") || k.equals("#margin"));
        own.walk(x -> images(x, from));
        Doc d = new Doc(own);
        d.imports.addAll(from.imports);
        String css = rules(own, Css.own(from.sheet.text));
        Path style = dir.resolve(name + ".css");
        if (css.isEmpty()) Files.deleteIfExists(style);
        else Studio.write(style, css);
        Studio.write(dir.resolve(name + ".fxml"), FxmlWriter.export(d));
        listeners.forEach(Runnable::run);
    }

    public void delete(String name) throws IOException {
        Files.deleteIfExists(dir.resolve(name + ".fxml"));
        Files.deleteIfExists(dir.resolve(name + ".css"));
        listeners.forEach(Runnable::run);
    }

    /** Bildverweise neben dem Projekt gelten anderswo nicht und werden deshalb vollständig ausgeschrieben. */
    private static void images(Element e, Doc from) {
        String v = e.get("#image");
        if (v == null || !v.startsWith("@") || from.file == null) return;
        try {
            Path p = Path.of(from.file.toAbsolutePath().getParent().toUri().resolve(new URI(v.substring(1).replace(" ", "%20"))));
            if (Files.exists(p)) e.set("#image", p.toUri().toString());
        } catch (java.net.URISyntaxException | IllegalArgumentException x) {
            // Der Verweis bleibt, wie er ist.
        }
    }

    static Set<String> classes(Element e) {
        Set<String> out = new LinkedHashSet<>();
        e.walk(x -> {
            if (x.get("styleClass") != null) Arrays.stream(x.get("styleClass").split("[,\\s]+")).filter(s -> !s.isBlank()).forEach(out::add);
        });
        return out;
    }

    private static String rules(Element e, String css) {
        Set<String> used = classes(e);
        StringBuilder out = new StringBuilder();
        for (Css.Rule r : Css.rules(css)) {
            if (used.stream().anyMatch(c -> r.selector().matches(".*\\." + java.util.regex.Pattern.quote(c) + "(?![\\w-]).*"))) out.append(css, r.from(), r.to()).append("\n\n");
        }
        return out.toString();
    }

    /** Ergänzt die Regeln des Bausteins, soweit es sie im Projekt noch nicht gibt. */
    public static String merge(String css, Block b) {
        Set<String> known = new LinkedHashSet<>();
        Css.rules(css).forEach(r -> known.add(r.selector()));
        StringBuilder out = new StringBuilder(css.stripTrailing());
        for (Css.Rule r : Css.rules(b.css)) {
            if (known.contains(r.selector())) continue;
            out.append(out.isEmpty() ? "" : "\n\n").append(b.css, r.from(), r.to());
        }
        return out.isEmpty() ? css : out.append('\n').toString();
    }
}
