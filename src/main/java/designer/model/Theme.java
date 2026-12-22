package designer.model;

import java.util.List;
import javafx.scene.paint.Color;

/**
 * Ein fertiger Stil für ein ganzes Projekt. Er steht als eigener Abschnitt am Anfang der CSS-Datei;
 * alles, was der Nutzer selbst gestaltet, folgt danach und bleibt beim Wechsel des Stils erhalten.
 */
public record Theme(String name, Group group, String ground, String surface, String field, String line, String text, String quiet,
                    String accent, String second, String bar, int radius, String font, Look look) {
    public enum Group {
        LIGHT("Hell"), DARK("Dunkel"), COLOR("Bunt"), SPECIAL("Besonders");

        public final String label;

        Group(String label) {
            this.label = label;
        }
    }

    /** Machart: schlicht, alle Knöpfe farbig, nur Umrisse, weiche Schatten, Relief, Leuchten, harte Kanten. */
    public enum Look { PLAIN, FULL, OUTLINE, SOFT, BEVEL, GLOW, HARD }

    private static final String START = "/* Farbvorlage: ", END = "/* Ende der Farbvorlage */\n";
    private static final String SANS = "\"Segoe UI\"";

    public static final List<Theme> ALL = List.of(
            light("Klar", "#f4f6f9", "#ffffff", "#d3d9e3", "#1a1f29", "#59616f", "#1f6feb", "#e1ebfe", 7, Look.PLAIN),
            light("Schnee", "#ffffff", "#ffffff", "#d4d4d8", "#18181b", "#5f5f68", "#18181b", "#f4f4f5", 6, Look.PLAIN),
            light("Himmel", "#eaf5ff", "#ffffff", "#bcdcf5", "#0c2a43", "#40617c", "#0369a1", "#cfe8fb", 10, Look.PLAIN),
            light("Minze", "#ecf9f3", "#ffffff", "#b7e2cf", "#0f2e24", "#45665a", "#047857", "#cdf0e0", 10, Look.PLAIN),
            light("Flieder", "#f5f1ff", "#ffffff", "#d8ccf7", "#2a1b4a", "#655687", "#6d28d9", "#e6dcff", 12, Look.PLAIN),
            light("Rosé", "#fff1f6", "#ffffff", "#f6c9da", "#4a1530", "#875069", "#be185d", "#ffdce9", 14, Look.PLAIN),
            light("Nebel", "#e6eaee", "#f7f9fa", "#c2cbd3", "#23303a", "#51606c", "#33566e", "#d3dbe2", 4, Look.PLAIN),

            dark("Nacht", "#16181d", "#22252d", "#3a404c", "#f1f3f7", "#a4acba", "#3d8bff", "#1c1f26", 7, Look.PLAIN),
            dark("Schwarz", "#000000", "#141414", "#383838", "#fafafa", "#a8a8a8", "#fafafa", "#0c0c0c", 6, Look.PLAIN),
            dark("Mitternacht", "#0b1224", "#152040", "#2c3b66", "#e8eeff", "#9fb0d8", "#38bdf8", "#101a35", 10, Look.PLAIN),
            dark("Tannengrün", "#0d1a15", "#172a22", "#2c4a3d", "#e8f6ef", "#9cbcae", "#34d399", "#12221b", 8, Look.PLAIN),
            dark("Amethyst", "#171226", "#251c3c", "#44356b", "#f3eeff", "#b7a8dc", "#a78bfa", "#1e1732", 12, Look.PLAIN),
            dark("Grafit", "#2a2d32", "#383c43", "#525862", "#f3f4f6", "#b9bec8", "#5eead4", "#32353b", 5, Look.PLAIN),
            dark("Bernstein", "#17181c", "#24262c", "#3e414a", "#f6f3ea", "#b5b2a8", "#fbbf24", "#1d1f24", 6, Look.PLAIN),

            new Theme("Beere", Group.COLOR, "#fdf4ff", "#ffffff", "#ffffff", "#ecc8f5", "#3b0f4a", "#7a4a87", "#9333ea", "#db2777", "#7e22ce", 16, SANS, Look.FULL),
            new Theme("Ozean", Group.COLOR, "#e8f8fb", "#ffffff", "#ffffff", "#a9dbe6", "#06303d", "#3d6470", "#0369a1", "#0f766e", "#075985", 12, SANS, Look.FULL),
            new Theme("Sonnenaufgang", Group.COLOR, "#fff7ed", "#ffffff", "#ffffff", "#fcd3ae", "#43200a", "#7d5638", "#ff9f43", "#ff7eb3", "#ffd166", 18, SANS, Look.FULL),
            new Theme("Limette", Group.COLOR, "#f7fee7", "#ffffff", "#ffffff", "#cbe89a", "#1f2e07", "#55673a", "#a3e635", "#facc15", "#365314", 10, SANS, Look.FULL),
            new Theme("Bonbon", Group.COLOR, "#ffe4f1", "#fff7fb", "#ffffff", "#f9b4d5", "#4b1036", "#8a4570", "#67e8f9", "#f0abfc", "#be185d", 22, SANS, Look.FULL),
            new Theme("Polarlicht", Group.COLOR, "#0a1128", "#142044", "#101a38", "#2f4480", "#eafcff", "#a7bfe0", "#2dd4bf", "#a78bfa", "#111c40", 14, SANS, Look.FULL),
            new Theme("Papagei", Group.COLOR, "#fffbe6", "#ffffff", "#ffffff", "#f1dc80", "#1d2b4f", "#55618a", "#1d4ed8", "#1d4ed8", "#ffd60a", 8, SANS, Look.FULL),

            new Theme("Hoher Kontrast", Group.SPECIAL, "#000000", "#000000", "#000000", "#ffffff", "#ffffff", "#ffffff", "#ffff00", "#ffff00", "#000000", 0, SANS, Look.OUTLINE),
            new Theme("Terminal", Group.SPECIAL, "#050a05", "#0a140a", "#050a05", "#1f7a35", "#4ade80", "#3fb768", "#4ade80", "#4ade80", "#0a140a", 0, "\"Consolas\"", Look.OUTLINE),
            new Theme("Blaupause", Group.SPECIAL, "#0f3d7a", "#12478d", "#0d3569", "#8fb8ee", "#ffffff", "#c3dafa", "#ffffff", "#ffffff", "#0d3569", 0, "\"Consolas\"", Look.OUTLINE),
            new Theme("Fenster 95", Group.SPECIAL, "#c0c0c0", "#c0c0c0", "#ffffff", "#808080", "#000000", "#3f3f3f", "#000080", "#000080", "#000080", 0, "\"Tahoma\"", Look.BEVEL),
            new Theme("Neon", Group.SPECIAL, "#0d0221", "#1a0b38", "#12052c", "#7b2cbf", "#fdf4ff", "#c9a9ea", "#ff4fd8", "#22d3ee", "#160830", 10, SANS, Look.GLOW),
            new Theme("Wolke", Group.SPECIAL, "#e9edf5", "#f8faff", "#ffffff", "#e0e6f1", "#2b3350", "#5a6484", "#4f5bd5", "#4f5bd5", "#f8faff", 20, SANS, Look.SOFT),
            new Theme("Plakat", Group.SPECIAL, "#ffffff", "#ffffff", "#ffffff", "#000000", "#000000", "#333333", "#ffdd00", "#ffdd00", "#ff90e8", 0, "\"Arial\"", Look.HARD),
            new Theme("Zeitung", Group.SPECIAL, "#ffffff", "#ffffff", "#ffffff", "#8a8a8a", "#111111", "#555555", "#111111", "#111111", "#ffffff", 0, "\"Georgia\"", Look.OUTLINE));

    private static Theme light(String name, String ground, String surface, String line, String text, String quiet, String accent, String bar, int radius, Look look) {
        return new Theme(name, Group.LIGHT, ground, surface, "#ffffff", line, text, quiet, accent, accent, bar, radius, SANS, look);
    }

    private static Theme dark(String name, String ground, String surface, String line, String text, String quiet, String accent, String bar, int radius, Look look) {
        return new Theme(name, Group.DARK, ground, surface, ground, line, text, quiet, accent, accent, bar, radius, SANS, look);
    }

    /** Womit neue Projekte beginnen. */
    public static Theme first() {
        return ALL.get(0);
    }

    // ---------------------------------------------------------------- Abschnitt in der CSS-Datei

    /** Wo der eigene Teil der Datei beginnt. Fehlt eine der Marken, gehört alles dem Nutzer. */
    static int end(String css) {
        if (!css.startsWith(START)) return 0;
        int at = css.indexOf(END);
        return at < 0 ? 0 : at + END.length();
    }

    /** Name der eingesetzten Vorlage oder null. */
    public static String current(String css) {
        return end(css) == 0 ? null : css.substring(START.length(), css.indexOf(" */"));
    }

    /** Setzt die Vorlage ein oder nimmt sie mit null heraus. */
    public static String apply(String css, Theme t) {
        return t == null ? css.substring(end(css)).stripLeading() : apply(css, t.name, t.css());
    }

    /** Setzt einen Stil mit diesem Namen und Inhalt ein, etwa einen selbst gespeicherten. */
    public static String apply(String css, String name, String body) {
        String own = css.substring(end(css)).stripLeading();
        return START + name + " */\n" + body.replace(END.trim(), "").stripTrailing() + "\n" + END + (own.isEmpty() ? "" : "\n" + own);
    }

    /** Alles zusammen ohne die Marken: der eingesetzte Stil und dahinter die eigenen Angaben. */
    public static String flat(String css) {
        int end = end(css);
        if (end == 0) return css;
        String own = css.substring(end).strip();
        return css.substring(css.indexOf('\n') + 1, end - END.length()).stripTrailing() + "\n" + (own.isEmpty() ? "" : "\n" + own + "\n");
    }

    /** Schwarz oder Weiß, je nachdem, was auf beiden Farben besser zu lesen ist. */
    static String on(String a, String b) {
        double white = Math.min(contrast("#ffffff", a), contrast("#ffffff", b)), black = Math.min(contrast("#000000", a), contrast("#000000", b));
        return white >= 4.5 || white > black ? "#ffffff" : "#000000";
    }

    public static double contrast(String a, String b) {
        double x = light(a), y = light(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    private static double light(String hex) {
        Color c = Color.web(hex);
        return 0.2126 * lin(c.getRed()) + 0.7152 * lin(c.getGreen()) + 0.0722 * lin(c.getBlue());
    }

    private static double lin(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static String mix(String a, String b, double by) {
        Color c = Color.web(a).interpolate(Color.web(b), by);
        return String.format("#%02x%02x%02x", Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
    }

    public String onAccent() {
        return on(accent, second);
    }

    public String onBar() {
        return contrast(text, bar) >= 4.5 ? text : on(bar, bar);
    }

    private String fill(double by) {
        // Beim Überfahren entfernt sich die Fläche von der Schriftfarbe, dann bleibt sie immer lesbar.
        String away = onAccent().equals("#ffffff") ? "#000000" : "#ffffff";
        String a = mix(accent, away, by), b = mix(second, away, by);
        return a.equals(b) ? a : "linear-gradient(to right, " + a + ", " + b + ")";
    }

    /** Die erste Reihe trägt die Signalfarbe, die übrigen liegen auf dem Farbkreis weit genug auseinander. */
    private String chartColors() {
        Color c = Color.web(accent);
        boolean dark = light(ground) < 0.2, grey = c.getSaturation() < 0.15;
        double hue = grey ? 215 : c.getHue();
        double[] turn = {165, 45, 285, 110, 325, 205, 75};
        StringBuilder b = new StringBuilder("    CHART_COLOR_1: -fx-accent;\n");
        for (int i = 0; i < turn.length; i++) {
            Color k = Color.hsb(hue + turn[i], dark ? 0.55 : 0.72, dark ? 0.92 : 0.72);
            b.append(String.format("    CHART_COLOR_%d: #%02x%02x%02x;%n", i + 2, Math.round(k.getRed() * 255), Math.round(k.getGreen() * 255), Math.round(k.getBlue() * 255)).replace("\r", ""));
        }
        return b.toString();
    }

    private String css() {
        boolean full = look == Look.FULL, flat = accent.equals(second);
        int width = look == Look.HARD || name.equals("Hoher Kontrast") ? 2 : 1;
        String r = radius + "px";
        StringBuilder b = new StringBuilder("""
                .root {
                    -fx-font-family: %s;
                    -fx-font-size: 14px;
                    -fx-base: %s;
                    -fx-background: %s;
                    -fx-control-inner-background: %s;
                    -fx-control-inner-background-alt: %s;
                    -fx-accent: %s;
                    -fx-focus-color: -fx-accent;
                    -fx-faint-focus-color: transparent;
                    -fx-selection-bar: -fx-accent;
                    -fx-selection-bar-non-focused: -fx-accent;
                    -fx-text-base-color: %s;
                    -fx-text-background-color: %s;
                    -fx-text-inner-color: %s;
                    -flaeche: %s;
                    -linie: %s;
                    -leise: %s;
                    -akzent: %s;
                    -akzent-darauf: %s;
                    -akzent-gedrueckt: %s;
                    -auf-akzent: %s;
                    -leiste: %s;
                    -auf-leiste: %s;
                    -symbol: -fx-text-base-color;
                %s}
                .symbol { -fx-stroke: -symbol; }
                .label { -fx-text-fill: -fx-text-background-color; }
                """.formatted(font, surface, ground, field, mix(field, surface, 0.5), accent, text, text, text, surface, line, quiet,
                flat ? "-fx-accent" : fill(0), fill(0.14), fill(0.26), onAccent(), bar, onBar(), chartColors()));
        b.append("""

                .button, .toggle-button, .menu-button, .split-menu-button, .combo-box, .choice-box, .color-picker {
                    -fx-background-color: -flaeche;
                    -fx-background-insets: 0;
                    -fx-background-radius: %1$s;
                    -fx-border-color: -linie;
                    -fx-border-width: %2$dpx;
                    -fx-border-radius: %1$s;
                    -fx-text-fill: -fx-text-base-color;
                    -symbol: -fx-text-base-color;
                    -fx-cursor: hand;
                }
                .button, .toggle-button { -fx-padding: 6px 14px; }
                .button:hover, .toggle-button:hover, .menu-button:hover, .combo-box:hover, .choice-box:hover { -fx-background-color: %3$s; }
                .button:focused, .toggle-button:focused, .menu-button:focused, .combo-box:focused, .choice-box:focused { -fx-border-color: -fx-accent; }
                .button:pressed, .toggle-button:pressed { -fx-background-color: %4$s; }
                """.formatted(r, width, mix(surface, text, 0.07), mix(surface, text, 0.14)));
        b.append("""
                %1$s {
                    -fx-background-color: -akzent;
                    -fx-border-color: %2$s;
                    -fx-text-fill: -auf-akzent;
                    -symbol: -auf-akzent;
                }
                %3$s { -fx-background-color: -akzent-darauf; }
                %4$s { -fx-background-color: -akzent-gedrueckt; }
                """.formatted(full ? ".button, .button:default, .haupt, .toggle-button:selected" : ".button:default, .haupt, .toggle-button:selected",
                look == Look.HARD || look == Look.BEVEL ? "-linie" : "transparent",
                full ? ".button:hover, .button:default:hover, .haupt:hover" : ".button:default:hover, .haupt:hover",
                full ? ".button:pressed, .button:default:pressed, .haupt:pressed" : ".button:default:pressed, .haupt:pressed"));
        b.append("""

                .text-field, .password-field, .text-area {
                    -fx-background-color: -fx-control-inner-background;
                    -fx-background-insets: 0;
                    -fx-background-radius: %1$s;
                    -fx-border-color: -linie;
                    -fx-border-width: %2$dpx;
                    -fx-border-radius: %1$s;
                    -fx-text-fill: -fx-text-inner-color;
                    -fx-prompt-text-fill: -leise;
                    -fx-highlight-fill: -fx-accent;
                    -fx-highlight-text-fill: -auf-akzent;
                }
                .text-field, .password-field { -fx-padding: 6px 10px; }
                .text-field:focused, .password-field:focused, .text-area:focused { -fx-border-color: -fx-accent; }
                .text-area .content { -fx-background-color: transparent; }
                .combo-box > .list-cell, .choice-box > .label { -fx-text-fill: -fx-text-base-color; -fx-background-color: transparent; }
                .date-picker { -fx-background-color: transparent; -fx-border-color: transparent; }
                .date-picker > .arrow-button { -fx-background-color: -flaeche; -fx-border-color: -linie; }
                .spinner { -fx-background-color: transparent; }
                .spinner .increment-arrow-button, .spinner .decrement-arrow-button { -fx-background-color: -flaeche; -fx-background-insets: 0; -fx-border-color: -linie; }
                .spinner .increment-arrow-button:hover, .spinner .decrement-arrow-button:hover { -fx-background-color: -linie; }

                .check-box, .radio-button { -fx-text-fill: -fx-text-background-color; }
                .check-box > .box, .radio-button > .radio { -fx-background-color: -fx-control-inner-background; -fx-background-insets: 0; -fx-border-color: -leise; -fx-border-width: %2$dpx; }
                .check-box > .box { -fx-background-radius: %3$dpx; -fx-border-radius: %3$dpx; }
                .radio-button > .radio { -fx-background-radius: 1em; -fx-border-radius: 1em; }
                .check-box:selected > .box, .radio-button:selected > .radio { -fx-background-color: -fx-accent; -fx-border-color: -fx-accent; }
                .check-box:selected > .box > .mark, .radio-button:selected > .radio > .dot { -fx-background-color: %4$s; -fx-background-insets: 0; }

                .slider .track { -fx-background-color: -linie; -fx-background-insets: 0; -fx-background-radius: %1$s; }
                .slider .thumb { -fx-background-color: -fx-accent; -fx-background-insets: 0; }
                .axis { -fx-tick-label-fill: -leise; }
                .progress-bar > .track { -fx-background-color: -linie; -fx-background-insets: 0; -fx-background-radius: %1$s; }
                .progress-bar > .bar { -fx-background-color: -akzent; -fx-background-insets: 0; -fx-background-radius: %1$s; }
                .hyperlink, .hyperlink:visited { -fx-text-fill: %5$s; -symbol: %5$s; -fx-border-color: transparent; }

                .table-view, .list-view, .tree-view, .scroll-pane, .split-pane, .titled-pane > .content {
                    -fx-background-color: -fx-control-inner-background;
                    -fx-background-insets: 0;
                    -fx-border-color: -linie;
                }
                .scroll-pane, .split-pane { -fx-background-color: transparent; -fx-border-color: transparent; }
                .scroll-pane > .viewport { -fx-background-color: transparent; }
                .table-view .column-header, .table-view .filler, .table-view .column-header-background { -fx-background-color: -flaeche; -fx-border-color: transparent transparent -linie transparent; }
                .table-view .column-header .label { -fx-text-fill: -leise; -fx-font-weight: bold; }
                .table-row-cell:selected, .list-cell:filled:selected, .tree-cell:filled:selected { -fx-background-color: -fx-accent; -fx-text-background-color: -auf-akzent; -fx-text-fill: -auf-akzent; }
                .split-pane > .split-pane-divider { -fx-background-color: -linie; -fx-padding: 0 1px; }
                .separator .line { -fx-border-color: -linie transparent transparent transparent; -fx-border-width: 1px; }
                .separator:vertical .line { -fx-border-color: transparent transparent transparent -linie; }
                .tab-pane > .tab-header-area > .tab-header-background { -fx-background-color: -flaeche; }
                .tab { -fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 5px 12px; }
                .tab:selected { -fx-background-color: -fx-background; -fx-border-color: -fx-accent transparent transparent transparent; -fx-border-width: 2px; }
                .tab .tab-label { -fx-text-fill: -fx-text-base-color; }
                .titled-pane > .title { -fx-background-color: -flaeche; -fx-background-insets: 0; -fx-border-color: -linie; }
                .menu-bar, .tool-bar, .context-menu { -fx-background-color: -flaeche; -fx-background-insets: 0; -fx-border-color: transparent transparent -linie transparent; }
                .menu-bar > .container > .menu-button { -fx-background-color: transparent; -fx-background-radius: 0; -fx-border-color: transparent; }
                .menu-bar > .container > .menu-button:hover, .menu-bar > .container > .menu-button:showing { -fx-background-color: -fx-accent; }
                .menu-bar .label, .context-menu .label { -fx-text-fill: -fx-text-base-color; }
                .menu:hover, .menu:showing, .menu-item:focused { -fx-background-color: -fx-accent; -symbol: -auf-akzent; }
                .menu:hover > .label, .menu:showing > .label, .menu-item:focused > .label { -fx-text-fill: -auf-akzent; }
                .scroll-bar, .scroll-bar .track { -fx-background-color: transparent; -fx-border-color: transparent; }
                .scroll-bar .thumb { -fx-background-color: -linie; -fx-background-insets: 2px; -fx-background-radius: 6px; }

                .chart-plot-background, .chart-legend { -fx-background-color: transparent; }
                .chart-vertical-grid-lines, .chart-horizontal-grid-lines { -fx-stroke: -linie; }
                .chart-alternative-row-fill, .chart-alternative-column-fill { -fx-fill: transparent; -fx-stroke: transparent; }
                .chart-pie-label { -fx-fill: -fx-text-background-color; }
                .chart-pie-label-line { -fx-stroke: -leise; }

                /* Klassen für eigene Elemente: Überschrift, Nebentext, farbige Leiste, abgesetzte Fläche */
                .titel { -fx-font-size: 28px; -fx-font-weight: bold; }
                .leise { -fx-text-fill: -leise; }
                .leiste { -fx-background-color: -leiste; -fx-text-background-color: -auf-leiste; -symbol: -auf-leiste; }
                .flaeche { -fx-background-color: -flaeche; }
                """.formatted(r, width, Math.min(5, radius), onAccent().equals(on(accent, accent)) ? "-auf-akzent" : on(accent, accent),
                contrast(accent, ground) >= 4.5 ? "-fx-accent" : "-fx-text-background-color"));
        String extra = switch (look) {
            case SOFT -> """

                    .button, .toggle-button, .text-field, .password-field, .combo-box { -fx-border-color: transparent; -fx-effect: dropshadow(gaussian, rgba(60,75,120,0.20), 12, 0, 0, 3); }
                    .button:pressed { -fx-effect: innershadow(gaussian, rgba(60,75,120,0.30), 8, 0, 0, 2); }
                    .flaeche, .leiste { -fx-effect: dropshadow(gaussian, rgba(60,75,120,0.16), 24, 0, 0, 4); }
                    """;
            case BEVEL -> """

                    .button, .toggle-button, .combo-box, .choice-box { -fx-border-color: #ffffff #404040 #404040 #ffffff; -fx-border-width: 2px; }
                    .button:hover, .toggle-button:hover { -fx-background-color: #cccccc; }
                    .button:default:hover, .haupt:hover, .toggle-button:selected:hover { -fx-background-color: -akzent-darauf; }
                    .button:pressed, .toggle-button:selected { -fx-border-color: #404040 #ffffff #ffffff #404040; }
                    .text-field, .password-field, .text-area, .table-view, .list-view { -fx-border-color: #606060 #ffffff #ffffff #606060; -fx-border-width: 2px; }
                    """;
            case GLOW -> """

                    .button:hover, .toggle-button:hover { -fx-border-color: -fx-accent; -fx-effect: dropshadow(gaussian, -fx-accent, 16, 0.25, 0, 0); }
                    .button:default, .haupt { -fx-effect: dropshadow(gaussian, -fx-accent, 14, 0.2, 0, 0); }
                    .text-field:focused, .password-field:focused { -fx-effect: dropshadow(gaussian, -fx-accent, 12, 0.2, 0, 0); }
                    .titel { -fx-effect: dropshadow(gaussian, -fx-accent, 18, 0.2, 0, 0); }
                    """;
            case HARD -> """

                    .button, .toggle-button { -fx-font-weight: bold; -fx-effect: dropshadow(one-pass-box, black, 0, 1, 3, 3); }
                    .button:pressed { -fx-effect: null; -fx-translate-x: 3px; -fx-translate-y: 3px; }
                    .titel { -fx-font-size: 34px; }
                    """;
            case OUTLINE -> """

                    .button:hover, .toggle-button:hover { -fx-background-color: -fx-accent; -fx-text-fill: -auf-akzent; -symbol: -auf-akzent; }
                    """;
            default -> "";
        };
        return b.append(extra).toString();
    }
}
