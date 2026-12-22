package designer.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.TextInputControl;

/**
 * Regeln für Eingabefelder. Sie stehen lesbar als userData im FXML, etwa „Pflichtfeld; E-Mail; ab 6 Zeichen“.
 * Vorschau und erzeugter Controller prüfen nach denselben Mustern.
 */
public final class Checks {
    public enum Content { ANY, NUMBER, MAIL }

    public record Rule(boolean required, Content content, int min) {
        public boolean isEmpty() {
            return !required && content == Content.ANY && min <= 0;
        }
    }

    public static final Set<String> TEXTS = Set.of("TextField", "PasswordField", "TextArea");
    public static final Set<String> FIELDS = Set.of("TextField", "PasswordField", "TextArea", "ComboBox", "ChoiceBox", "DatePicker", "CheckBox");
    /** Roter Rand um ein Feld, unabhängig vom Stil des Fensters. */
    public static final String MARK = ";-fx-effect: dropshadow(one-pass-box, #e5484d, 6, 1, 0, 0);";

    private static final String NUMBER = "[-+]?\\d+([.,]\\d+)?", MAIL = "[^@\\s]+@[^@\\s]+\\.[^@\\s]+";
    private static final Pattern MIN = Pattern.compile("ab (\\d{1,4}) Zeichen");

    private record Case(String java, String message) {}

    private Checks() {}

    /** Die Regel eines Feldes oder null. */
    public static Rule of(Element e) {
        String v = e.get("userData");
        if (v == null || !FIELDS.contains(e.type)) return null;
        boolean required = false;
        Content content = Content.ANY;
        int min = 0;
        for (String p : v.split(";")) {
            Matcher m = MIN.matcher(p.trim());
            if (p.trim().equals("Pflichtfeld")) required = true;
            else if (p.trim().equals("Zahl")) content = Content.NUMBER;
            else if (p.trim().equals("E-Mail")) content = Content.MAIL;
            else if (m.matches()) min = Integer.parseInt(m.group(1));
            else return null;
        }
        if (!TEXTS.contains(e.type)) return required ? new Rule(true, Content.ANY, 0) : null;
        return new Rule(required, content, min);
    }

    public static void set(Element e, Rule r) {
        List<String> parts = new ArrayList<>();
        if (r.required) parts.add("Pflichtfeld");
        if (r.content != Content.ANY) parts.add(r.content == Content.NUMBER ? "Zahl" : "E-Mail");
        if (r.min > 0) parts.add("ab " + r.min + " Zeichen");
        e.set("userData", String.join("; ", parts));
    }

    /** Alle Felder eines Fensters, für die eine Regel gilt. */
    public static List<Element> in(Doc d) {
        List<Element> out = new ArrayList<>();
        d.root.walk(e -> {
            if (of(e) != null) out.add(e);
        });
        return out;
    }

    private static String missing(String type) {
        return switch (type) {
            case "ComboBox", "ChoiceBox" -> "Bitte auswählen.";
            case "DatePicker" -> "Bitte ein Datum wählen.";
            case "CheckBox" -> "Bitte ankreuzen.";
            default -> "Bitte ausfüllen.";
        };
    }

    private static String atLeast(int n) {
        return n == 1 ? "Mindestens ein Zeichen." : "Mindestens " + n + " Zeichen.";
    }

    private static final String NO_NUMBER = "Bitte eine Zahl eingeben.", NO_MAIL = "Bitte eine E-Mail-Adresse eingeben.";

    /** Was am Inhalt eines echten Feldes nicht stimmt, oder null. */
    public static String problem(Element e, Object field) {
        Rule r = of(e);
        if (r == null) return null;
        if (field instanceof CheckBox c) return c.isSelected() ? null : missing(e.type);
        if (field instanceof ChoiceBox<?> c) return c.getValue() != null ? null : missing(e.type);
        if (field instanceof ComboBoxBase<?> c) return c.getValue() != null ? null : missing(e.type);
        if (!(field instanceof TextInputControl t)) return null;
        String s = t.getText() == null ? "" : t.getText();
        if (s.isBlank()) return r.required ? missing(e.type) : null;
        if (r.content == Content.NUMBER && !s.trim().matches(NUMBER)) return NO_NUMBER;
        if (r.content == Content.MAIL && !s.trim().matches(MAIL)) return NO_MAIL;
        return s.length() < r.min ? atLeast(r.min) : null;
    }

    private static List<Case> cases(Element e, String id) {
        Rule r = of(e);
        List<Case> out = new ArrayList<>();
        if (!TEXTS.contains(e.type)) {
            out.add(new Case(e.type.equals("CheckBox") ? "!" + id + ".isSelected()" : id + ".getValue() == null", missing(e.type)));
            return out;
        }
        String text = id + ".getText()", filled = r.required ? "" : "!" + text + ".isBlank() && ";
        if (r.required) out.add(new Case(text + ".isBlank()", missing(e.type)));
        if (r.content == Content.NUMBER) out.add(new Case(filled + "!" + text + ".trim().matches(\"" + ControllerWriter.quoted(NUMBER) + "\")", NO_NUMBER));
        if (r.content == Content.MAIL) out.add(new Case(filled + "!" + text + ".trim().matches(\"" + ControllerWriter.quoted(MAIL) + "\")", NO_MAIL));
        if (r.min > 0) out.add(new Case(filled + text + ".length() < " + r.min, atLeast(r.min)));
        return out;
    }

    // ---------------------------------------------------------------- Java

    static final String BEGIN = "    // Eingaben prüfen: Anfang. Der JavaFX Designer schreibt diesen Abschnitt bei jedem Export neu.\n", END = "    // Eingaben prüfen: Ende.\n";
    static final List<String> IMPORTS = List.of("java.util.LinkedHashMap", "java.util.List", "java.util.Map", "javafx.animation.PauseTransition", "javafx.geometry.Bounds",
            "javafx.scene.control.Control", "javafx.scene.control.Tooltip", "javafx.util.Duration");

    /** Die Prüfmethode für alle Felder mit Regel; sie brauchen dafür eine fx:id. */
    static String java(List<Element> fields) {
        StringBuilder b = new StringBuilder("\n").append(BEGIN);
        if (fields.isEmpty()) return b.append("    private boolean eingabenPruefen() {\n        return true;\n    }\n").append(END).toString();
        b.append("    private boolean eingabenPruefen() {\n        Map<Control, String> fehler = new LinkedHashMap<>();\n");
        for (Element e : fields) {
            String id = e.get("fx:id"), start = "        if (";
            for (Case c : cases(e, id)) {
                b.append(start).append(c.java).append(") fehler.put(").append(id).append(", \"").append(ControllerWriter.quoted(c.message)).append("\");\n");
                start = "        else if (";
            }
        }
        b.append("\n        // Falsche Felder bekommen einen roten Rand, beim ersten steht, was fehlt.\n        String rot = \"").append(MARK).append("\";\n")
                .append("        for (Control feld : List.<Control>of(").append(String.join(", ", fields.stream().map(e -> e.get("fx:id")).toList())).append(")) {\n");
        return b.append("""
                            String stil = feld.getStyle() == null ? "" : feld.getStyle().replace(rot, "");
                            feld.setStyle(fehler.containsKey(feld) ? stil + rot : stil);
                        }
                        if (fehler.isEmpty()) return true;
                        Control erstes = fehler.keySet().iterator().next();
                        erstes.requestFocus();
                        Tooltip hinweis = new Tooltip(fehler.get(erstes));
                        hinweis.setAutoHide(true);
                        Bounds rand = erstes.localToScreen(erstes.getLayoutBounds());
                        if (rand != null) hinweis.show(erstes, rand.getMinX(), rand.getMaxY() + 4);
                        PauseTransition ende = new PauseTransition(Duration.seconds(4));
                        ende.setOnFinished(e -> hinweis.hide());
                        ende.play();
                        return false;
                    }
                """).append(END).toString();
    }
}
