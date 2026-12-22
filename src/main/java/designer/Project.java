package designer;

import designer.model.Doc;
import designer.model.FxmlReader;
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
