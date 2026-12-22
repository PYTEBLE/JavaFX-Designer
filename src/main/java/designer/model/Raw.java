package designer.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ein FXML-Teilbaum, den der Editor nicht selbst bearbeitet, aber unverändert erhält. */
public record Raw(String name, Map<String, String> attrs, List<Raw> children, String text) {

    public static Raw of(String name, Map<String, String> attrs, Raw... children) {
        return new Raw(name, new LinkedHashMap<>(attrs), List.of(children), "");
    }

    /** Alle Klassennamen (großgeschriebene Elemente) in diesem Teilbaum. */
    public List<String> classNames() {
        List<String> out = new ArrayList<>();
        collect(out);
        return out;
    }

    private void collect(List<String> out) {
        String last = name.substring(name.lastIndexOf('.') + 1);
        if (!name.contains(":") && !last.isEmpty() && Character.isUpperCase(last.charAt(0))) out.add(name);
        int dot = name.indexOf('.');
        // Statische Eigenschaft wie HBox.margin: die Klasse davor braucht ebenfalls einen Import.
        if (dot > 0 && Character.isUpperCase(name.charAt(0)) && Character.isLowerCase(last.charAt(0))) out.add(name.substring(0, dot));
        for (Raw c : children) c.collect(out);
    }
}
