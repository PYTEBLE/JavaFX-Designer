package designer.model;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Was ein Element beim Klick tut. Steht lesbar als userData im FXML und stört beim Laden nicht:
 * „Kunde.fxml“ wechselt das Fenster, „Dialog: Kunde.fxml“ öffnet es darüber, „Frage: Wirklich löschen?“ zeigt eine Rückfrage.
 * „Eingaben prüfen; “ davor lässt den Klick nur durch, wenn alle Felder stimmen.
 */
public record Action(boolean check, Kind kind, String text) {
    public enum Kind { NONE, WINDOW, DIALOG, CLOSE, INFO, WARNING, ERROR, QUESTION }

    public static final Action NOTHING = new Action(false, Kind.NONE, "");
    /** Elemente, die sinnvoll etwas auslösen. */
    public static final Set<String> TYPES = Set.of("Button", "ToggleButton", "Hyperlink", "MenuItem", "Label", "Text", "ImageView");

    private static final String KEY = "userData", CHECK = "Eingaben prüfen", CLOSE = "Schließen";
    private static final Map<Kind, String> WORDS = Map.of(Kind.DIALOG, "Dialog: ", Kind.INFO, "Hinweis: ", Kind.WARNING, "Warnung: ", Kind.ERROR, "Fehler: ", Kind.QUESTION, "Frage: ");

    public static Action of(Element e) {
        String v = e.get(KEY);
        if (v == null || e.type.equals("PieChart") || Checks.of(e) != null) return NOTHING;
        boolean check = v.equals(CHECK) || v.startsWith(CHECK + "; ");
        String rest = !check ? v : v.equals(CHECK) ? "" : v.substring(CHECK.length() + 2);
        for (var w : WORDS.entrySet()) if (rest.startsWith(w.getValue())) return new Action(check, w.getKey(), rest.substring(w.getValue().length()));
        if (rest.equals(CLOSE)) return new Action(check, Kind.CLOSE, "");
        if (rest.toLowerCase(Locale.ROOT).endsWith(".fxml")) return new Action(check, Kind.WINDOW, rest);
        // Alles andere hat der Nutzer selbst dort abgelegt.
        return new Action(check, Kind.NONE, "");
    }

    /** Schreibt die Aktion ins Element. */
    public void to(Element e) {
        String rest = kind == Kind.NONE ? "" : kind == Kind.CLOSE ? CLOSE : WORDS.getOrDefault(kind, "") + text;
        e.set(KEY, check ? rest.isEmpty() ? CHECK : CHECK + "; " + rest : rest);
    }

    public boolean opens() {
        return kind == Kind.WINDOW || kind == Kind.DIALOG;
    }

    public boolean tells() {
        return kind == Kind.INFO || kind == Kind.WARNING || kind == Kind.ERROR || kind == Kind.QUESTION;
    }

    /** Passt einen Verweis an, wenn ein Fenster anders heißt oder mit {@code to == null} wegfällt. */
    public static void retarget(Element e, String from, String to) {
        Action a = of(e);
        if (a.opens() && a.text.equals(from)) (to == null ? new Action(a.check, Kind.NONE, "") : new Action(a.check, a.kind, to)).to(e);
    }

    /** Das Ereignis, das bei diesem Element ein Klick ist. */
    public static String event(Element e) {
        return Set.of("Label", "Text", "ImageView").contains(e.type) || !TYPES.contains(e.type) && !e.type.endsWith("MenuItem") ? "onMouseClicked" : "onAction";
    }
}
