package designer;

import designer.model.Theme;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Eigene Stile: je einer eine CSS-Datei im Datenordner, in jedem Projekt wählbar. */
public final class Styles {
    public record Own(String name, String css) {}

    private final Path dir;
    private final List<Runnable> listeners = new ArrayList<>();

    public Styles() {
        this(Home.dir("stile"));
    }

    public Styles(Path dir) {
        this.dir = dir;
    }

    public void onChange(Runnable r) {
        listeners.add(r);
    }

    /** Unlesbare Dateien werden übergangen, damit eine kaputte nicht alle anderen versteckt. */
    public List<Own> all() {
        List<Own> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (var files = Files.list(dir)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".css")).sorted().toList()) {
                try {
                    out.add(new Own(f.getFileName().toString().replaceFirst("\\.css$", ""), Files.readString(f)));
                } catch (IOException e) {
                    System.err.println("Stil " + f + " übergangen: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("Stile nicht lesbar: " + e.getMessage());
        }
        return out;
    }

    /** Grund, warum ein Name nicht geht, oder null. */
    public static String problem(String name) {
        if (name.isBlank()) return "Der Stil braucht einen Namen.";
        if (name.equalsIgnoreCase("Ohne") || Theme.ALL.stream().anyMatch(t -> t.name().equalsIgnoreCase(name))) return "„" + name + "“ heißt schon ein mitgelieferter Stil. Wähle einen anderen Namen.";
        return Blocks.problem(name);
    }

    public boolean exists(String name) {
        return Files.exists(dir.resolve(name + ".css"));
    }

    public void save(String name, String css) throws IOException {
        Files.createDirectories(dir);
        Studio.write(dir.resolve(name + ".css"), css);
        listeners.forEach(Runnable::run);
    }

    public void delete(String name) throws IOException {
        Files.deleteIfExists(dir.resolve(name + ".css"));
        listeners.forEach(Runnable::run);
    }
}
