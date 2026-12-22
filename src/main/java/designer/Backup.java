package designer;

import designer.model.Doc;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * Hält den ungespeicherten Stand des Projekts in einer eigenen Datei fest, nie in den Dateien des Nutzers.
 * Jedes laufende Programm hat seine Datei; liegt eine ohne laufendes Programm da, ist es abgestürzt.
 */
public final class Backup {
    /** Ein Stand, der nach einem Absturz übrig ist. */
    public record Left(Path path, Instant when, List<String> titles) {}

    private final Path dir;
    private final Path own;
    private String written = "";

    public Backup() {
        this(Home.dir("sicherung"));
    }

    public Backup(Path dir) {
        this.dir = dir;
        ProcessHandle me = ProcessHandle.current();
        own = dir.resolve(me.pid() + "-" + started(me) + "-" + Integer.toHexString(System.identityHashCode(this)) + ".sicherung");
    }

    private static long started(ProcessHandle p) {
        return p.info().startInstant().map(Instant::toEpochMilli).orElse(0L);
    }

    /** Schreibt, wenn es Ungespeichertes gibt und sich seit dem letzten Mal etwas geändert hat; sonst räumt es auf. */
    public void keep(Studio s) throws IOException {
        if (!s.dirty()) {
            clear();
            return;
        }
        Properties p = new Properties();
        List<Doc> all = s.windows();
        p.setProperty("fenster", String.valueOf(all.size()));
        p.setProperty("offen", String.valueOf(all.indexOf(s.doc())));
        for (int i = 0; i < all.size(); i++) {
            Doc d = all.get(i);
            p.setProperty(i + ".name", d.title);
            p.setProperty(i + ".fxml", FxmlWriter.export(d));
            if (d.file != null) p.setProperty(i + ".datei", d.file.toString());
        }
        p.setProperty("css.name", s.doc().sheet.name);
        p.setProperty("css", s.doc().sheet.text);
        if (s.doc().sheet.file != null) p.setProperty("css.datei", s.doc().sheet.file.toString());
        StringWriter w = new StringWriter();
        p.store(w, null);
        // Die erste Zeile ist die Uhrzeit; sie zählt nicht als Änderung.
        String text = w.toString(), body = text.substring(text.indexOf('\n') + 1);
        if (body.equals(written) && Files.exists(own)) return;
        Files.createDirectories(dir);
        Studio.write(own, text);
        written = body;
    }

    public void clear() throws IOException {
        written = "";
        Files.deleteIfExists(own);
    }

    /** Übrig gebliebene Stände, der neueste zuerst. */
    public List<Left> left() {
        List<Left> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (var files = Files.list(dir)) {
            for (Path f : files.filter(x -> x.toString().endsWith(".sicherung")).toList()) {
                if (f.equals(own) || running(f)) continue;
                try {
                    Properties p = load(f);
                    List<String> titles = new ArrayList<>();
                    for (int i = 0; i < Integer.parseInt(p.getProperty("fenster")); i++) titles.add(p.getProperty(i + ".name"));
                    out.add(new Left(f, Files.getLastModifiedTime(f).toInstant(), titles));
                } catch (IOException | RuntimeException e) {
                    System.err.println("Sicherung " + f + " übergangen: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("Sicherungen nicht lesbar: " + e.getMessage());
        }
        out.sort(java.util.Comparator.comparing(Left::when).reversed());
        return out;
    }

    private static boolean running(Path f) {
        String[] id = f.getFileName().toString().split("[-.]");
        try {
            // Kennungen werden wiederverwendet, deshalb zählt auch die Startzeit.
            Optional<ProcessHandle> p = ProcessHandle.of(Long.parseLong(id[0]));
            return p.isPresent() && p.get().isAlive() && started(p.get()) == Long.parseLong(id[1]);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static Properties load(Path f) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        return p;
    }

    /** Öffnet einen übrigen Stand als ungespeichertes Projekt. Die Datei geht erst, wenn er neu gesichert ist. */
    public void restore(Left l, Studio s) throws IOException {
        Properties p = load(l.path);
        List<Doc> all = new ArrayList<>();
        for (int i = 0; i < Integer.parseInt(p.getProperty("fenster")); i++) {
            Doc d = FxmlReader.parse(p.getProperty(i + ".fxml"));
            d.title = p.getProperty(i + ".name");
            String file = p.getProperty(i + ".datei");
            if (file != null && Files.exists(Path.of(file))) d.file = Path.of(file);
            all.add(d);
        }
        Doc active = all.get(Math.max(0, Math.min(all.size() - 1, Integer.parseInt(p.getProperty("offen", "0")))));
        active.sheet.name = p.getProperty("css.name", active.sheet.name);
        active.sheet.text = p.getProperty("css", "");
        String css = p.getProperty("css.datei");
        if (css != null && Files.exists(Path.of(css))) {
            active.sheet.file = Path.of(css);
            active.sheet.savedText = Files.readString(active.sheet.file);
        }
        s.open(all, active);
        for (Doc d : all) s.assumeSaved(d, d.file == null ? null : onDisk(d.file));
        keep(s);
        Files.deleteIfExists(l.path);
    }

    private static String onDisk(Path f) {
        try {
            return FxmlWriter.export(FxmlReader.read(f));
        } catch (IOException e) {
            return null;
        }
    }

    public void discard(Left l) throws IOException {
        Files.deleteIfExists(l.path);
    }
}
