package designer.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Werte und Achsen von Diagrammen. Der Editor zeigt sie als Text, im FXML stehen sie als echte Datenreihen:
 * je Zeile eine Reihe wie „Umsatz: Jan 12; Feb 18,5“, beim Kreis je Zeile ein Stück wie „Nord 40“.
 * Die Stücke eines Kreises kann der FXMLLoader nicht erzeugen. Sie stehen als Text in userData, im Programm setzt sie der Controller.
 */
public final class Charts {
    private static final Set<String> AXES = Set.of("BarChart", "StackedBarChart", "LineChart", "AreaChart");

    record Point(String name, double value) {}

    private Charts() {}

    public static boolean is(String type) {
        return AXES.contains(type) || type.equals("PieChart");
    }

    /** Zeilen oder Stücke, denen eine Zahl fehlt; für einen Hinweis neben dem Feld. */
    public static List<String> problems(String type, String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String line : text.lines().filter(l -> !l.isBlank()).toList()) {
            if (type.equals("PieChart")) {
                if (point(line) == null) out.add(line.trim());
            } else if (line.indexOf(':') < 0) out.add(line.trim());
            else for (String p : line.substring(line.indexOf(':') + 1).split(";")) if (!p.isBlank() && point(p) == null) out.add(p.trim());
        }
        return out;
    }

    static List<Raw> write(Element e) {
        List<Raw> out = new ArrayList<>();
        if (AXES.contains(e.type)) {
            // Ohne Achsen lässt sich ein solches Diagramm nicht laden.
            if (e.raw.stream().noneMatch(r -> r.name().equals("xAxis"))) out.add(axis("xAxis", "CategoryAxis", e.get("#xLabel")));
            if (e.raw.stream().noneMatch(r -> r.name().equals("yAxis"))) out.add(axis("yAxis", "NumberAxis", e.get("#yLabel")));
        }
        String text = e.get("#data");
        if (text == null || e.type.equals("PieChart")) return out;
        List<Raw> all = new ArrayList<>();
        for (String line : text.lines().filter(l -> !l.isBlank()).toList()) {
            int colon = line.indexOf(':');
            if (colon < 0) continue;
            List<Raw> points = new ArrayList<>();
            for (String part : line.substring(colon + 1).split(";")) {
                Point p = point(part);
                // Als Ausdruck, weil ein einfaches Attribut hier Text bliebe und die Zahlenachse daran scheitert.
                if (p != null) points.add(Raw.of("XYChart.Data", attrs("XValue", FxmlWriter.literal(p.name), "YValue", "${" + Symbols.number(p.value) + "}")));
            }
            all.add(Raw.of("XYChart.Series", attrs("name", FxmlWriter.literal(line.substring(0, colon).trim())), Raw.of("data", Map.of(), list(points))));
        }
        out.add(Raw.of("data", Map.of(), list(all)));
        return out;
    }

    /** Die Stücke eines Kreisdiagramms; bei allem anderen leer. */
    static List<Point> slices(Element e) {
        if (!e.type.equals("PieChart") || e.get("#data") == null) return List.of();
        return e.get("#data").lines().map(Charts::point).filter(java.util.Objects::nonNull).toList();
    }

    public static boolean needsCode(Element e) {
        return !slices(e).isEmpty();
    }

    /** Stellt die Werte eines gelesenen Kreises her, wenn sein userData von hier stammt. */
    static void adopt(Element e) {
        String v = FxmlWriter.plain(e.get("userData"));
        if (!e.type.equals("PieChart") || v == null || v.isBlank() || !problems(e.type, v).isEmpty()) return;
        e.set("userData", null).set("#data", v);
    }

    /** Übernimmt eine Eigenschaft in die Textform. False, wenn sie sich darin nicht vollständig ausdrücken lässt. */
    static boolean read(Element e, Raw r) {
        if (!r.attrs().isEmpty() || r.children().size() != 1) return false;
        Raw only = r.children().get(0);
        if (AXES.contains(e.type) && (r.name().equals("xAxis") || r.name().equals("yAxis"))) {
            boolean x = r.name().equals("xAxis");
            if (!only.name().equals(x ? "CategoryAxis" : "NumberAxis") || !only.children().isEmpty() || !Set.of("label", "side").containsAll(only.attrs().keySet())) return false;
            String side = only.attrs().get("side"), label = only.attrs().get("label");
            if (side != null && !side.equals(x ? "BOTTOM" : "LEFT") || dynamic(label)) return false;
            e.set(x ? "#xLabel" : "#yLabel", FxmlWriter.plain(label));
            return true;
        }
        if (!AXES.contains(e.type) || !r.name().equals("data") || !only.name().equals("FXCollections")) return false;
        List<String> lines = new ArrayList<>();
        for (Raw item : only.children()) {
            String line = series(item);
            if (line == null) return false;
            lines.add(line);
        }
        e.set("#data", String.join("\n", lines));
        return true;
    }

    private static String series(Raw r) {
        String name = r.attrs().getOrDefault("name", "");
        if (!r.name().equals("XYChart.Series") || !Set.of("name").containsAll(r.attrs().keySet()) || r.children().size() != 1 || dynamic(name) || name.contains(":")) return null;
        Raw data = r.children().get(0);
        if (!data.name().equals("data") || data.children().size() != 1 || !data.children().get(0).name().equals("FXCollections")) return null;
        List<String> points = new ArrayList<>();
        for (Raw p : data.children().get(0).children()) {
            String x = p.attrs().get("XValue"), y = p.attrs().get("YValue");
            if (!p.name().equals("XYChart.Data") || p.attrs().size() != 2 || x == null || y == null || dynamic(x) || x.contains(";") || !y.matches("\\$\\{.*}")) return null;
            String n = y.substring(2, y.length() - 1);
            if (!numeric(n)) return null;
            points.add(FxmlWriter.plain(x) + " " + n);
        }
        return FxmlWriter.plain(name) + ": " + String.join("; ", points);
    }

    private static boolean dynamic(String v) {
        return v != null && !v.isEmpty() && "%$@".indexOf(v.charAt(0)) >= 0;
    }

    private static boolean numeric(String v) {
        return v != null && v.matches("-?\\d+(\\.\\d+)?");
    }

    /** „Jan 12,5“: Das letzte Wort ist die Zahl, alles davor der Name. */
    private static Point point(String part) {
        String s = part.trim();
        int gap = s.lastIndexOf(' ');
        String n = s.substring(gap + 1).replace(',', '.');
        return gap < 1 || !numeric(n) ? null : new Point(s.substring(0, gap).trim(), Double.parseDouble(n));
    }

    private static Raw axis(String name, String type, String label) {
        return Raw.of(name, Map.of(), Raw.of(type, label == null ? Map.of() : Map.of("label", FxmlWriter.literal(label))));
    }

    private static Raw list(List<Raw> items) {
        return new Raw("FXCollections", Map.of("fx:factory", "observableArrayList"), items, "");
    }

    private static Map<String, String> attrs(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }
}
