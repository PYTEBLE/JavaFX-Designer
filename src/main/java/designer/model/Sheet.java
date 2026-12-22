package designer.model;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Die CSS-Datei, die sich alle Fenster eines Projekts teilen. */
public final class Sheet {
    /** Pfad ab dem Ordner der FXML-Dateien, mit Schrägstrichen. */
    public String name = "stil.css";
    public String text = "";
    public String savedText = "";
    /** Wo sie zuletzt gespeichert wurde; null, solange es die Datei nicht gibt. */
    public Path file;

    public boolean dirty() {
        return !text.equals(savedText);
    }

    /** Verweise auf Stilvorlagen im obersten Element, so wie sie im FXML stehen. */
    public static List<String> references(Element root) {
        List<String> out = new ArrayList<>();
        String v = root.get("stylesheets");
        if (v != null) Arrays.stream(v.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(out::add);
        for (Raw r : root.raw) {
            if (r.name().equals("stylesheets")) r.children().stream().map(c -> c.attrs().get("value")).filter(java.util.Objects::nonNull).forEach(out::add);
        }
        return out;
    }

    /** Dateiname zu einem Verweis wie "@stil.css"; null, wenn er nicht neben das FXML zeigt. */
    public static String local(String reference) {
        if (!reference.startsWith("@") || reference.startsWith("@/")) return null;
        try {
            String p = new URI(reference.substring(1).replace(" ", "%20")).getPath();
            return p == null || p.contains("..") || p.contains(":") || !p.endsWith(".css") ? null : p;
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    public boolean isUsedBy(Element root) {
        return references(root).stream().anyMatch(r -> name.equals(local(r)));
    }

    public void attach(Element root) {
        if (isUsedBy(root)) return;
        String ref = "@" + name.replace(" ", "%20");
        for (int i = 0; i < root.raw.size(); i++) {
            Raw r = root.raw.get(i);
            if (!r.name().equals("stylesheets")) continue;
            List<Raw> more = new ArrayList<>(r.children());
            more.add(Raw.of("URL", Map.of("value", ref)));
            root.raw.set(i, new Raw(r.name(), r.attrs(), more, r.text()));
            return;
        }
        String old = root.get("stylesheets");
        root.set("stylesheets", old == null ? ref : old + ", " + ref);
    }
}
