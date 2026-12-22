package designer;

import designer.model.Doc;
import designer.model.FxmlReader;
import designer.model.Raw;
import designer.model.Sheet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Ein Projekt ist ein Ordner: seine FXML-Dateien sind die Fenster, eine CSS-Datei daneben trägt die gemeinsamen Stile. */
public final class Project {
    private static final int MOST = 40;

    private Project() {}

    /** Öffnet eine Datei und mit ihr die übrigen Fenster desselben Ordners. Gibt zurück, was sich nicht lesen ließ. */
    public static List<String> open(Path file, Studio studio) throws IOException {
        Path at = file.toAbsolutePath(), folder = at.getParent();
        Doc active = FxmlReader.read(at);
        List<Doc> all = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<Path> files;
        try (var list = Files.list(folder)) {
            files = list.filter(p -> p.toString().toLowerCase(java.util.Locale.ROOT).endsWith(".fxml") && Files.isRegularFile(p)).sorted().toList();
        }
        for (Path p : files) {
            if (p.getFileName().equals(at.getFileName())) all.add(active);
            else if (all.size() < MOST) {
                try {
                    all.add(FxmlReader.read(p));
                } catch (IOException e) {
                    skipped.add(p.getFileName().toString());
                }
            }
        }
        if (!all.contains(active)) all.add(0, active);
        sheet(active, all, folder);
        studio.open(all, active);
        return skipped;
    }

    /**
     * Holt FXML-Dateien von irgendwo als Kopie ins offene Projekt; die Vorlagen bleiben unberührt.
     * Bilder und CSS-Dateien neben ihnen gelten weiter, bis der Export sie mitnimmt. Gibt zurück, was sich nicht lesen ließ.
     */
    public static List<String> bring(List<Path> files, Studio studio) {
        List<Doc> all = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        for (Path f : files) {
            try {
                Doc d = FxmlReader.read(f);
                Path folder = f.toAbsolutePath().getParent();
                d.file = null;
                d.root.walk(e -> {
                    if (e.type.contains(":")) return;
                    e.attrs.replaceAll((k, v) -> k.equals("stylesheets") ? String.join(", ", java.util.Arrays.stream(v.split(",")).map(s -> located(s.trim(), folder)).toList()) : located(v, folder));
                    e.raw.replaceAll(r -> located(r, folder));
                });
                designer.model.Rendered.of(d);
                all.add(d);
            } catch (IOException | RuntimeException x) {
                skipped.add(f.getFileName() + ": " + x.getMessage());
            }
        }
        studio.bring(all);
        return skipped;
    }

    private static Raw located(Raw r, Path folder) {
        java.util.Map<String, String> attrs = new java.util.LinkedHashMap<>(r.attrs());
        attrs.replaceAll((k, v) -> located(v, folder));
        return new Raw(r.name(), attrs, r.children().stream().map(c -> located(c, folder)).toList(), r.text());
    }

    /** Aus „@bild.png“ wird der volle Ort, wenn es die Datei gibt. */
    private static String located(String v, Path folder) {
        if (!v.startsWith("@") || v.startsWith("@/")) return v;
        try {
            Path p = folder.resolve(new java.net.URI(v.substring(1).replace(" ", "%20")).getPath()).normalize();
            return Files.isRegularFile(p) ? p.toUri().toString() : v;
        } catch (java.net.URISyntaxException | RuntimeException x) {
            return v;
        }
    }

    /** Die gemeinsame Vorlage ist die erste CSS-Datei neben dem FXML, auf die ein Fenster zeigt; das geöffnete zuerst. */
    private static void sheet(Doc active, List<Doc> all, Path folder) throws IOException {
        List<Doc> order = new ArrayList<>(all);
        order.remove(active);
        order.add(0, active);
        for (Doc d : order) {
            for (String ref : Sheet.references(d.root)) {
                String name = Sheet.local(ref);
                if (name == null) continue;
                Path css = folder.resolve(name);
                active.sheet.name = name;
                if (Files.isRegularFile(css)) {
                    active.sheet.file = css;
                    active.sheet.text = active.sheet.savedText = Files.readString(css);
                }
                return;
            }
        }
    }
}
