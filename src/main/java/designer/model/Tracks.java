package designer.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rasterspuren in Kurzschrift: "auto, 120, 30%, füllt". */
final class Tracks {
    private Tracks() {}

    static List<Raw> toRaw(String text, boolean cols) {
        List<Raw> out = new ArrayList<>();
        String name = cols ? "ColumnConstraints" : "RowConstraints";
        for (String t : text.split(",")) {
            String v = t.trim();
            Map<String, String> a = new LinkedHashMap<>();
            if (v.endsWith("%")) a.put(cols ? "percentWidth" : "percentHeight", number(v.substring(0, v.length() - 1), v));
            else if (v.equalsIgnoreCase("füllt")) a.put(cols ? "hgrow" : "vgrow", "ALWAYS");
            // -Infinity heißt "nie schmaler als der Inhalt"; ohne das drückt JavaFX Beschriftungen auf "…" zusammen.
            else if (v.isEmpty() || v.equalsIgnoreCase("auto")) a.put(cols ? "minWidth" : "minHeight", "-Infinity");
            else a.put(cols ? "prefWidth" : "prefHeight", number(v, v));
            out.add(Raw.of(name, a));
        }
        return out;
    }

    private static String number(String s, String original) {
        try {
            if (Double.parseDouble(s.trim()) >= 0) return s.trim();
        } catch (NumberFormatException ignored) {
            // fällt unten durch
        }
        throw new IllegalArgumentException("„" + original + "“ ist keine Spur. Möglich sind auto, füllt, eine Zahl oder eine Zahl mit %.");
    }

    /** Kurzschrift oder null, wenn die Vorgaben mehr enthalten, als sie ausdrücken kann. */
    static String fromRaw(List<Raw> constraints, boolean cols) {
        List<String> out = new ArrayList<>();
        for (Raw r : constraints) {
            if (!r.children().isEmpty() || r.attrs().size() != 1) return null;
            var a = r.attrs().entrySet().iterator().next();
            String k = a.getKey(), v = a.getValue();
            if (k.equals(cols ? "percentWidth" : "percentHeight")) out.add(v + "%");
            else if (k.equals(cols ? "prefWidth" : "prefHeight")) out.add(v);
            else if (k.equals(cols ? "hgrow" : "vgrow") && v.equals("ALWAYS")) out.add("füllt");
            else if (k.equals(cols ? "minWidth" : "minHeight") && v.equals("-Infinity")) out.add("auto");
            else return null;
        }
        return String.join(", ", out);
    }
}
