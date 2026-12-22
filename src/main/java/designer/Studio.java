package designer;

import designer.model.Action;
import designer.model.Catalog;
import designer.model.Css;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import designer.model.Rendered;
import designer.model.Sheet;
import designer.model.Style;
import designer.model.Theme;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javafx.geometry.Bounds;

/** Der Zustand des Editors: Projekt, Auswahl, Verlauf. Alle Änderungen laufen über {@link #edit}. */
public final class Studio {
    /** Eingefrorener Stand eines Fensters. Der Text gehört dazu, damit Vergleiche nicht jedes Mal neu schreiben. */
    private record Page(Doc doc, Element root, String controller, String title, Head head, String text) {}

    /** Was im Quellcode über dem ersten Element steht. */
    private record Head(boolean fxRoot, List<String> imports, List<String> instructions) {
        static Head of(Doc d) {
            return new Head(d.fxRoot, List.copyOf(d.imports), List.copyOf(d.instructions));
        }

        void to(Doc d) {
            d.fxRoot = fxRoot;
            d.imports.clear();
            d.imports.addAll(imports);
            d.instructions.clear();
            d.instructions.addAll(instructions);
        }
    }

    private record State(List<Page> pages, Doc active, String css, List<Integer> selection) {}

    private static final int HISTORY_LIMIT = 200;
    private static final Pattern NAME = Pattern.compile("[\\p{L}_$][\\p{L}\\p{N}_$]*");
    /** Verweis auf ein anderes Fenster; steht im FXML, ist im Programm mit getUserData() lesbar und stört beim Laden nicht. */
    public static final String LINK = "userData";

    private final Deque<State> undo = new ArrayDeque<>();
    private final Deque<State> redo = new ArrayDeque<>();
    private final List<Runnable> documentListeners = new ArrayList<>();
    private final List<Runnable> selectionListeners = new ArrayList<>();
    private final Map<Doc, Page> frozen = new IdentityHashMap<>();
    private final Map<Doc, String> saved = new IdentityHashMap<>();
    private final Set<Doc> renamed = new HashSet<>();
    private Consumer<String> notifier = m -> { };

    private List<Doc> windows = new ArrayList<>();
    private Doc doc;
    private Rendered rendered;
    private List<Element> selection = List.of();
    private List<Element> clipboard = List.of();
    private String lastKey;
    private long lastEdit;
    /** Zustand, den die gewählten Elemente auf der Leinwand vorführen, etwa ":hover". */
    private String shown = "";

    public Studio(Doc start) throws IOException {
        open(start);
    }

    public Doc doc() {
        return doc;
    }

    /** Alle Fenster des Projekts. */
    public List<Doc> windows() {
        return List.copyOf(windows);
    }

    public Doc window(String title) {
        return windows.stream().filter(d -> d.title.equalsIgnoreCase(title)).findFirst().orElse(null);
    }

    public Rendered rendered() {
        return rendered;
    }

    /** Das zuletzt gewählte Element oder null. */
    public Element selected() {
        return selection.isEmpty() ? null : selection.get(selection.size() - 1);
    }

    /** Alle gewählten Elemente; keines davon liegt in einem anderen. */
    public List<Element> selection() {
        return selection;
    }

    public void onDocument(Runnable r) {
        documentListeners.add(r);
    }

    public void onSelection(Runnable r) {
        selectionListeners.add(r);
    }

    public void setNotifier(Consumer<String> n) {
        notifier = n;
    }

    public void say(String message) {
        notifier.accept(message);
    }

    /** Beginnt ein neues Projekt mit diesem einen Fenster. */
    public void open(Doc next) throws IOException {
        open(List.of(next), next);
    }

    /** Ersetzt das Projekt. Scheitert das Laden, bleibt das bisherige offen. */
    public void open(List<Doc> all, Doc active) throws IOException {
        Rendered r = Rendered.of(active);
        for (Doc d : all) d.sheet = active.sheet;
        windows = new ArrayList<>(all);
        doc = active;
        rendered = r;
        selection = List.of();
        shown = "";
        undo.clear();
        redo.clear();
        frozen.clear();
        saved.clear();
        renamed.clear();
        for (Doc d : all) saved.put(d, FxmlWriter.export(d));
        lastKey = null;
        fireDocument();
        fireSelection();
    }

    /** Merkt vor, dass die Datei auf der Platte anders aussieht; null heißt, es gibt noch keine. */
    public void assumeSaved(Doc d, String text) {
        saved.put(d, text);
        fireDocument();
    }

    /** Wechselt zu einem anderen Fenster des Projekts. */
    public void show(Doc d) {
        if (d == doc || !windows.contains(d)) return;
        try {
            Rendered r = Rendered.of(d);
            doc = d;
            rendered = r;
        } catch (IOException e) {
            say("„" + d.title + "“ lässt sich nicht anzeigen: " + e.getMessage());
            return;
        }
        selection = List.of();
        shown = "";
        lastKey = null;
        fireDocument();
        fireSelection();
    }

    public void addWindow(Doc d) {
        if (change(null, () -> {
            d.sheet = doc.sheet;
            d.title = freeTitle(d.title);
            if (windows.stream().anyMatch(w -> d.sheet.isUsedBy(w.root))) d.sheet.attach(d.root);
            windows.add(d);
            doc = d;
            selection = List.of();
        }, true)) fireSelection();
    }

    /** Holt fremde Fenster dazu, als ein Schritt. Wer eigene Stilvorlagen mitbringt, behält sein Aussehen. */
    public void bring(List<Doc> all) {
        if (all.isEmpty()) return;
        if (change(null, () -> {
            boolean styled = windows.stream().anyMatch(w -> doc.sheet.isUsedBy(w.root));
            Sheet sheet = doc.sheet;
            for (Doc d : all) {
                String was = d.title;
                d.sheet = sheet;
                d.title = freeTitle(d.title);
                // Verweise der neuen Fenster untereinander ziehen mit, wenn einer der Namen schon vergeben war.
                if (!was.equals(d.title)) for (Doc o : all) o.root.walk(e -> Action.retarget(e, was, d.title));
                if (styled && Sheet.references(d.root).isEmpty()) sheet.attach(d.root);
                windows.add(d);
            }
            doc = all.get(0);
            selection = List.of();
        }, true)) fireSelection();
    }

    /** Nimmt ein Fenster aus dem Projekt. Eine vorhandene Datei bleibt im Ordner. */
    public void removeWindow(Doc d) {
        if (windows.size() < 2) return;
        if (change(null, () -> {
            int at = windows.indexOf(d);
            windows.remove(d);
            if (doc == d) {
                doc = windows.get(Math.min(at, windows.size() - 1));
                selection = List.of();
            }
            links(d.title, null);
        }, true)) fireSelection();
    }

    /** Benennt ein Fenster um; Verweise darauf ziehen mit, die Datei beim nächsten Speichern. */
    public boolean rename(Doc d, String name) {
        String n = name.trim();
        if (!n.toLowerCase(java.util.Locale.ROOT).endsWith(".fxml")) n += ".fxml";
        if (n.equals(d.title)) return true;
        String next = n;
        if (n.length() < 6 || n.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")) {
            say("„" + name + "“ geht nicht als Dateiname.");
            return false;
        }
        boolean same = n.equalsIgnoreCase(d.title);
        if (!same && (window(n) != null || folder() != null && Files.exists(folder().resolve(n)))) {
            say("„" + n + "“ gibt es schon.");
            return false;
        }
        renamed.add(d);
        return change(null, () -> {
            links(d.title, next);
            d.title = next;
        }, true);
    }

    private void links(String from, String to) {
        for (Doc w : windows) w.root.walk(e -> {
            Action.retarget(e, from, to);
        });
    }

    private String freeTitle(String wish) {
        String stem = wish.replaceFirst("(?i)\\.fxml$", ""), t = stem + ".fxml";
        for (int i = 2; window(t) != null || folder() != null && Files.exists(folder().resolve(t)); i++) t = stem + i + ".fxml";
        return t;
    }

    /** Der Ordner des Projekts oder null, solange nichts gespeichert ist. */
    public Path folder() {
        return windows.stream().map(d -> d.file).filter(java.util.Objects::nonNull).map(f -> f.toAbsolutePath().getParent()).findFirst().orElse(null);
    }

    public boolean dirty() {
        return doc.sheet.dirty() || windows.stream().anyMatch(this::dirty);
    }

    public boolean dirty(Doc d) {
        return !page(d).text.equals(saved.get(d)) || d.file != null && !d.file.getFileName().toString().equals(d.title);
    }

    /** Dateien im Ordner, die beim Speichern ersetzt würden, ohne dass sie zu diesem Projekt gehören. Für {@code agreed} hat der Nutzer schon zugestimmt. */
    public List<String> clashes(Path folder, Doc agreed) {
        List<String> out = new ArrayList<>();
        for (Doc d : windows) if (d != agreed && foreign(folder.resolve(d.title), d.file)) out.add(d.title);
        if (sheetNeeded() && foreign(folder.resolve(doc.sheet.name), doc.sheet.file)) out.add(doc.sheet.name);
        return out;
    }

    private static boolean foreign(Path target, Path own) {
        return Files.exists(target) && !target.toAbsolutePath().equals(own);
    }

    private boolean sheetNeeded() {
        return !doc.sheet.text.isBlank() || doc.sheet.file != null;
    }

    /** Speichert das aktuelle Fenster unter diesem Namen und alle anderen samt CSS-Datei daneben. */
    public void save(Path file) throws IOException {
        Path target = file.toAbsolutePath(), folder = target.getParent();
        String name = target.getFileName().toString();
        if (!name.equals(doc.title)) {
            // Unter neuem Namen gespeichert wird eine zweite Datei; die bisherige bleibt.
            renamed.remove(doc);
            retitle(doc, name);
        }
        for (Doc d : windows) FxmlReader.parse(page(d).text);
        Sheet sheet = doc.sheet;
        Path css = folder.resolve(sheet.name);
        // Die CSS-Datei zuerst: Bricht das Speichern ab, zeigt kein FXML auf eine Datei, die es nicht gibt.
        if (sheetNeeded() && (sheet.dirty() || !css.equals(sheet.file))) {
            Files.createDirectories(css.getParent());
            write(css, sheet.text);
            sheet.file = css;
            sheet.savedText = sheet.text;
        }
        for (Doc d : windows) {
            Path to = folder.resolve(d.title), old = d.file;
            if (to.equals(old) && !dirty(d)) continue;
            write(to, page(d).text);
            saved.put(d, page(d).text);
            d.file = to;
            // Umbenannt im selben Ordner: Die Datei unter dem alten Namen ist nun überholt.
            if (renamed.remove(d) && old != null && !old.equals(to) && folder.equals(old.getParent()) && windows.stream().noneMatch(w -> old.equals(w.file)) && !sameFile(old, to)) Files.deleteIfExists(old);
        }
        lastKey = null;
        fireDocument();
    }

    /**
     * Gibt einem Fenster überall den Namen seiner Datei, auch in früheren Ständen. Als eigener Schritt im Verlauf
     * würde Rückgängig nach dem Speichern nur den Dateinamen ändern.
     */
    private void retitle(Doc d, String name) {
        String old = d.title;
        links(old, name);
        d.title = name;
        frozen.clear();
        Map<Page, Page> done = new IdentityHashMap<>();
        for (Deque<State> steps : List.of(undo, redo)) {
            List<State> all = steps.stream().map(s -> new State(s.pages.stream().map(p -> done.computeIfAbsent(p, x -> retitled(x, d, old, name))).toList(), s.active, s.css, s.selection)).toList();
            steps.clear();
            steps.addAll(all);
        }
    }

    private static Page retitled(Page p, Doc d, String old, String name) {
        Element root = p.root.snapshot();
        root.walk(e -> {
            Action.retarget(e, old, name);
        });
        Doc like = new Doc(root);
        like.controller = p.controller;
        p.head.to(like);
        return new Page(p.doc, root, p.controller, p.doc == d ? name : p.title, p.head, FxmlWriter.export(like));
    }

    private static boolean sameFile(Path a, Path b) throws IOException {
        // Unter Windows sind „Haupt.fxml“ und „haupt.fxml“ dieselbe Datei.
        return Files.exists(a) && Files.isSameFile(a, b);
    }

    /** Schreibt erst daneben und tauscht dann: Ein Abbruch lässt die alte Datei heil. */
    public static void write(Path target, String text) throws IOException {
        Path temp = Files.createTempFile(target.toAbsolutePath().getParent(), ".jfxd", ".tmp");
        try {
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    // ---------------------------------------------------------------- Auswahl

    public void select(Element e) {
        select(e == null ? List.of() : List.of(e));
    }

    public void select(List<Element> wanted) {
        // Liegt eines im anderen, zählt nur das äußere; sonst würde es doppelt bewegt oder gelöscht.
        List<Element> next = wanted.stream().distinct().filter(e -> wanted.stream().noneMatch(o -> o != e && e.isWithin(o))).toList();
        if (next.equals(selection)) return;
        showState("");
        selection = next;
        lastKey = null;
        rendered.reveal(selected());
        fireSelection();
    }

    /** Nimmt ein Element zur Auswahl dazu oder wieder heraus. */
    public void toggle(Element e) {
        List<Element> next = new ArrayList<>(selection);
        if (!next.remove(e)) {
            next.removeIf(o -> o.isWithin(e) || e.isWithin(o));
            next.add(e);
        }
        select(next);
    }

    public String shownState() {
        return shown;
    }

    /** Führt auf der Leinwand vor, wie die Auswahl etwa unter der Maus aussieht. */
    public void showState(String state) {
        if (shown.equals(state)) return;
        shown = state;
        try {
            rendered = Rendered.of(doc);
        } catch (IOException e) {
            say(e.getMessage());
        }
        afterRender();
        fireDocument();
    }

    private void afterRender() {
        rendered.reveal(selected());
        selection.forEach(e -> rendered.force(e, shown));
    }

    private void pick(Element e) {
        pick(e == null ? List.of() : List.of(e));
    }

    private void pick(List<Element> all) {
        shown = "";
        selection = List.copyOf(all);
    }

    // ---------------------------------------------------------------- Ändern

    /**
     * Führt eine Änderung am aktuellen Fenster oder an der Stilvorlage aus.
     * Lässt sich das Ergebnis nicht laden, wird sie zurückgenommen und begründet.
     *
     * @param key gleiche Schlüssel kurz nacheinander ergeben einen gemeinsamen Schritt im Verlauf; null trennt immer
     */
    public boolean edit(String key, Runnable change) {
        return change(key, change, false);
    }

    /** @param wide true, wenn die Änderung auch andere Fenster des Projekts berührt */
    private boolean change(String key, Runnable change, boolean wide) {
        State before = state();
        try {
            change.run();
            if (wide) frozen.clear();
            else frozen.remove(doc);
            if (same(before)) return true;
            rendered = Rendered.of(doc);
        } catch (IOException | RuntimeException e) {
            frozen.clear();
            restore(before, before.active);
            fireDocument();
            fireSelection();
            say("Nicht übernommen: " + e.getMessage());
            return false;
        }
        long now = System.currentTimeMillis();
        boolean merge = key != null && key.equals(lastKey) && now - lastEdit < 1200 && !undo.isEmpty();
        if (!merge) {
            undo.push(before);
            if (undo.size() > HISTORY_LIMIT) undo.removeLast();
        }
        redo.clear();
        lastKey = key;
        lastEdit = now;
        afterRender();
        fireDocument();
        return true;
    }

    private boolean same(State before) {
        if (!doc.sheet.text.equals(before.css) || before.active != doc || before.pages.size() != windows.size()) return false;
        for (int i = 0; i < windows.size(); i++) {
            Page a = before.pages.get(i), b = page(windows.get(i));
            if (a.doc != b.doc || !a.title.equals(b.title) || !a.text.equals(b.text)) return false;
        }
        return true;
    }

    /**
     * Ersetzt das aktuelle Fenster durch diesen Quellcode. Lässt er sich nicht laden, bleibt das Fenster, wie es ist.
     *
     * @return null oder der Grund, warum es nicht ging
     */
    public String source(String xml) {
        Doc next;
        try {
            next = FxmlReader.parse(xml);
            next.file = doc.file;
            next.sheet = doc.sheet;
            next.root.recognize(doc.root);
            if (FxmlWriter.export(next).equals(page(doc).text)) return null;
            Rendered.of(next);
        } catch (IOException | RuntimeException e) {
            return e.getMessage() == null ? "Dieser Quellcode lässt sich nicht laden." : e.getMessage();
        }
        List<Integer> chosen = selection.stream().map(e -> e.uid).toList();
        if (edit("quellcode", () -> {
            doc.root = next.root;
            doc.controller = next.controller;
            Head.of(next).to(doc);
            pick(chosen.stream().map(u -> doc.root.find(u)).filter(java.util.Objects::nonNull).toList());
        })) fireSelection();
        return null;
    }

    /** Beendet das Zusammenfassen, etwa nach dem Loslassen der Maus. */
    public void endGesture() {
        lastKey = null;
    }

    private Page page(Doc d) {
        return frozen.computeIfAbsent(d, x -> new Page(x, x.root.snapshot(), x.controller, x.title, Head.of(x), FxmlWriter.export(x)));
    }

    private State state() {
        return new State(windows.stream().map(this::page).toList(), doc, doc.sheet.text, selection.stream().map(e -> e.uid).toList());
    }

    private void restore(State s, Doc active) {
        windows = new ArrayList<>(s.pages.stream().map(Page::doc).toList());
        for (Page p : s.pages) {
            if (frozen.get(p.doc) == p) continue;
            p.doc.root = p.root.snapshot();
            p.doc.controller = p.controller;
            p.doc.title = p.title;
            p.head.to(p.doc);
            frozen.put(p.doc, p);
        }
        doc = active;
        doc.sheet.text = s.css;
        selection = s.selection.stream().map(u -> doc.root.find(u)).filter(java.util.Objects::nonNull).toList();
        try {
            rendered = Rendered.of(doc);
        } catch (IOException e) {
            throw new IllegalStateException("Ein früherer Stand ließ sich nicht laden", e);
        }
        afterRender();
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public void undo() {
        step(undo, redo);
    }

    public void redo() {
        step(redo, undo);
    }

    private void step(Deque<State> from, Deque<State> to) {
        if (from.isEmpty()) return;
        State now = state(), next = from.pop();
        to.push(now);
        restore(next, next.pages.size() == now.pages.size() ? changedWindow(now, next) : next.active);
        lastKey = null;
        fireDocument();
        fireSelection();
    }

    /** Das Fenster, in dem sich der Schritt zeigt, auch wenn inzwischen ein anderes offen ist. */
    private Doc changedWindow(State now, State next) {
        List<Doc> changed = new ArrayList<>();
        for (int i = 0; i < now.pages.size(); i++) {
            Page a = now.pages.get(i), b = next.pages.get(i);
            if (a.doc != b.doc) return next.active;
            if (!a.text.equals(b.text) || !a.title.equals(b.title)) changed.add(a.doc);
        }
        return changed.isEmpty() || changed.contains(doc) ? doc : changed.get(0);
    }

    public void setAttr(Element e, String key, String value) {
        edit(e.uid + key, () -> e.set(key, value));
    }

    /** Mehrere Änderungen, die im Verlauf ein Schritt sein sollen. */
    public void together(Runnable r) {
        int before = undo.size();
        r.run();
        while (undo.size() > before + 1) undo.pop();
    }

    /** Setzt eine Angabe in der gemeinsamen Stilvorlage. */
    public void setShared(String selector, String property, String value) {
        shared("css" + selector + property, () -> {
            doc.sheet.text = Css.set(doc.sheet.text, selector, property, value);
            // Symbole tragen dieselbe Farbe wie die Beschriftung daneben.
            if (property.equals("-fx-text-fill")) doc.sheet.text = Css.set(doc.sheet.text, selector, "-symbol", value);
        });
    }

    /** Setzt einen fertigen Stil für das ganze Projekt ein; null nimmt ihn heraus. Eigene Stile bleiben. */
    public void theme(Theme t) {
        shared(null, () -> doc.sheet.text = Theme.apply(doc.sheet.text, t));
    }

    /** Setzt einen gespeicherten Stil ein. */
    public void theme(Styles.Own own) {
        shared(null, () -> doc.sheet.text = Theme.apply(doc.sheet.text, own.name(), own.css()));
    }

    /**
     * Speichert den ganzen jetzigen Stil samt eigenen Angaben unter einem Namen. Im Projekt gehören die Angaben danach
     * zu diesem Stil, sonst blieben sie beim Wechsel zu einem anderen hängen.
     */
    public void keepStyle(String name, Styles styles) throws IOException {
        String flat = Theme.flat(doc.sheet.text);
        // Bilder neben dem Projekt gelten anderswo nur mit vollem Pfad.
        styles.save(name, doc.sheet.file == null ? flat : Css.absolute(flat, doc.sheet.file.toAbsolutePath().getParent().toUri()));
        shared(null, () -> doc.sheet.text = Theme.apply("", name, flat));
    }

    private static final List<String> COLORS = List.of("-fx-background-color", "-fx-text-fill", "-fx-border-color", "-fx-fill");

    private static boolean painted(Element e) {
        return COLORS.stream().anyMatch(c -> Style.get(e, c) != null);
    }

    /** Wie viele Elemente eigene Farben tragen und deshalb einem Stil nicht folgen. */
    public int painted() {
        int[] n = {0};
        for (Doc d : windows) d.root.walk(e -> n[0] += painted(e) ? 1 : 0);
        return n[0];
    }

    /** Nimmt die eigenen Farben aller Elemente heraus, damit der Stil überall gilt. */
    public void unpaint() {
        change(null, () -> windows.forEach(d -> d.root.walk(e -> {
            if (painted(e)) COLORS.forEach(c -> Style.set(e, c, null));
        })), true);
    }

    /** Ändert die Stilvorlage und bindet sie in alle Fenster ein, die noch keine eigene haben. */
    public boolean shared(String key, Runnable change) {
        Sheet sheet = doc.sheet;
        boolean missing = !sheet.isUsedBy(doc.root) || windows.stream().anyMatch(d -> Sheet.references(d.root).isEmpty());
        if (missing && sheet.text.isEmpty() && sheet.file == null && folder() != null) {
            for (int i = 2; Files.exists(folder().resolve(sheet.name)); i++) sheet.name = "stil" + i + ".css";
        }
        return change(key, () -> {
            change.run();
            if (missing) for (Doc d : windows) if (d == doc || Sheet.references(d.root).isEmpty()) sheet.attach(d.root);
        }, missing);
    }

    /** Setzt die fx:id; sie muss ein eindeutiger Java-Name sein, sonst ließe sich die Datei nicht verwenden. */
    public boolean setFxId(Element e, String id) {
        if (!id.isEmpty()) {
            if (!NAME.matcher(id).matches() || javax.lang.model.SourceVersion.isKeyword(id)) {
                say("„" + id + "“ geht nicht als fx:id. Erlaubt sind Buchstaben, Ziffern und _, nicht mit einer Ziffer am Anfang.");
                return false;
            }
            boolean[] taken = {false};
            doc.root.walk(x -> taken[0] |= x != e && (id.equals(x.get("fx:id")) || id.equals(x.get("#group"))));
            if (taken[0]) {
                say("Die fx:id „" + id + "“ ist schon vergeben.");
                return false;
            }
        }
        return edit(null, () -> e.set("fx:id", id));
    }

    public void insert(Element child, Element container, String slot, int index, Map<String, String> attrs) {
        if (edit(null, () -> {
            place(child, container, slot, index, attrs);
            pick(child);
        })) fireSelection();
    }

    /** Hängt Elemente gemeinsam um, in ihrer Reihenfolge. {@code attrs} gibt je Element die Angaben für den neuen Platz. */
    public void move(List<Element> all, Element container, String slot, int index, List<Map<String, String>> attrs) {
        if (all.stream().anyMatch(container::isWithin)) return;
        int before = (int) all.stream().filter(e -> e.parent == container && e.slot.equals(slot) && e.indexInSlot() < index).count();
        edit(null, () -> {
            all.forEach(Element::detach);
            for (int i = 0; i < all.size(); i++) place(all.get(i), container, slot, index - before + i, attrs.get(i));
        });
    }

    public void move(Element e, Element container, String slot, int index, Map<String, String> attrs) {
        move(List.of(e), container, slot, index, List.of(attrs));
    }

    private static void place(Element e, Element container, String slot, int index, Map<String, String> attrs) {
        // Angaben wie HBox.hgrow gelten nur im bisherigen Behälter.
        e.attrs.keySet().removeIf(k -> k.contains(".") && !k.startsWith(container.type + "."));
        boolean free = isFree(container);
        if (!free) {
            e.attrs.remove("layoutX");
            e.attrs.remove("layoutY");
        }
        attrs.forEach(e::set);
        container.insert(slot, index, e);
    }

    public static boolean isFree(Element container) {
        return container != null && (container.type.equals("AnchorPane") || container.type.equals("Pane") || container.type.equals("Group"));
    }

    /** Die Auswahl ohne das oberste Element, das sich weder löschen noch kopieren lässt. */
    private List<Element> movable() {
        return selection.stream().filter(e -> e != doc.root).toList();
    }

    public void delete() {
        List<Element> all = movable();
        if (all.isEmpty()) return;
        Element parent = all.get(all.size() - 1).parent;
        if (edit(null, () -> {
            all.forEach(Element::detach);
            pick(parent);
        })) fireSelection();
    }

    public void copy() {
        if (!movable().isEmpty()) clipboard = inOrder(movable()).stream().map(Element::duplicate).toList();
    }

    private List<Element> inOrder(List<Element> all) {
        List<Element> order = new ArrayList<>();
        doc.root.walk(order::add);
        return all.stream().sorted(Comparator.comparingInt(order::indexOf)).toList();
    }

    public void paste() {
        if (!clipboard.isEmpty()) add(clipboard.stream().map(Element::duplicate).toList(), true);
    }

    public void duplicate() {
        List<Element> all = inOrder(movable());
        if (all.isEmpty()) return;
        for (Element e : all) {
            Catalog.Type t = Catalog.get(e.parent.type);
            if (t == null || t.slot(e.slot) == null || !t.slot(e.slot).many()) {
                say("Hier ist nur Platz für ein Element.");
                return;
            }
        }
        List<Element> copies = all.stream().map(Element::duplicate).toList();
        if (edit(null, () -> {
            for (int i = 0; i < copies.size(); i++) {
                Element e = all.get(i), c = copies.get(i);
                place(c, e.parent, e.slot, e.indexInSlot() + 1, Map.of());
                if (isFree(e.parent)) shift(c, 16, 16);
            }
            pick(copies);
        })) fireSelection();
    }

    private record Spot(Element container, String slot, int index, Map<String, String> attrs) {}

    /** Fügt dort ein, wo die Auswahl es zulässt: in ihr, sonst direkt dahinter, sonst weiter oben. */
    public void add(Element child) {
        add(List.of(child), false);
    }

    /** @param keepPlace true, wenn vorhandene Koordinaten leicht versetzt weitergelten sollen */
    public void add(List<Element> children, boolean keepPlace) {
        Element from = selected() == null ? doc.root : selected();
        for (Element c : children) {
            if (spot(from, null, c) == null) {
                say("„" + label(c) + "“ passt hier nicht hinein. " + hint(Catalog.kindOf(c)));
                return;
            }
        }
        if (edit(null, () -> {
            Element last = null;
            for (Element c : children) {
                // Hinter einem eben eingefügten Element geht es daneben weiter, nicht darin.
                Spot s = last == null ? spot(from, null, c) : spot(last.parent, last, c);
                if (s == null) throw new IllegalStateException("Hier ist nicht genug Platz für alle Elemente.");
                boolean placed = keepPlace && isFree(s.container) && c.attrs.keySet().stream().anyMatch(k -> k.startsWith("layout") || k.startsWith(s.container.type + "."));
                place(c, s.container, s.slot, s.index, placed ? Map.of() : s.attrs);
                if (placed) shift(c, 16, 16);
                last = c;
            }
            pick(children);
        })) fireSelection();
    }

    private Spot spot(Element from, Element after, Element child) {
        Catalog.Kind kind = Catalog.kindOf(child);
        for (Element c = from; c != null; after = c, c = c.parent) {
            Catalog.Type t = Catalog.get(c.type);
            if (t == null) continue;
            for (Catalog.Slot s : t.slots()) {
                if (!Catalog.accepts(s, kind)) continue;
                int count = c.childrenIn(s.name()).size();
                if (!s.many() && count > 0) continue;
                int index = after != null && after.slot.equals(s.name()) ? after.indexInSlot() + 1 : count;
                return new Spot(c, s.name(), index, isFree(c) ? Map.of("layoutX", fmt(24 + 16 * (count % 12)), "layoutY", fmt(24 + 16 * (count % 12)))
                        : c.type.equals("GridPane") ? nextCell(c) : Map.of());
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- Lage

    /** Verschiebt ein Element; verankerte Seiten behalten ihren Anker mit neuem Abstand. */
    public static void shift(Element e, double dx, double dy) {
        shift(e, Map.copyOf(e.attrs), dx, dy);
    }

    /** Wie {@link #shift(Element, double, double)}, aber gemessen an früheren Angaben; so summieren sich Mausbewegungen nicht auf. */
    public static void shift(Element e, Map<String, String> from, double dx, double dy) {
        shift(e, from, "AnchorPane.leftAnchor", "AnchorPane.rightAnchor", "layoutX", dx);
        shift(e, from, "AnchorPane.topAnchor", "AnchorPane.bottomAnchor", "layoutY", dy);
    }

    private static void shift(Element e, Map<String, String> from, String near, String far, String free, double d) {
        if (from.get(near) == null && from.get(far) == null) {
            if (d != 0 || !java.util.Objects.equals(from.get(free), e.get(free))) e.set(free, fmt(num(from, free) + d));
            return;
        }
        if (from.get(near) != null) e.set(near, fmt(num(from, near) + d));
        if (from.get(far) != null) e.set(far, fmt(num(from, far) - d));
    }

    public static double num(Map<String, String> attrs, String key) {
        try {
            return Double.parseDouble(attrs.getOrDefault(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** True, wenn alle gewählten Elemente frei im selben Behälter liegen. */
    public boolean freeTogether() {
        List<Element> all = movable();
        return !all.isEmpty() && isFree(all.get(0).parent) && all.stream().allMatch(e -> e.parent == all.get(0).parent);
    }

    public void nudge(double dx, double dy) {
        List<Element> all = movable();
        if (freeTogether()) edit("nudge" + ids(all), () -> all.forEach(e -> shift(e, dx, dy)));
        else if (all.size() == 1) reorder((int) Math.signum(dx + dy));
    }

    private static String ids(List<Element> all) {
        return all.stream().map(e -> e.uid).toList().toString();
    }

    public enum Align { LEFT, CENTER, RIGHT, TOP, MIDDLE, BOTTOM, SPREAD_X, SPREAD_Y }

    /** Richtet die Auswahl an ihrem gemeinsamen Rahmen aus oder verteilt sie mit gleichen Abständen. */
    public void align(Align how) {
        if (!freeTogether() || selection.size() < 2) return;
        Map<Element, Bounds> at = new IdentityHashMap<>();
        for (Element e : selection) if (rendered.node(e) != null) at.put(e, rendered.node(e).getBoundsInParent());
        double x0 = at.values().stream().mapToDouble(Bounds::getMinX).min().orElse(0), x1 = at.values().stream().mapToDouble(Bounds::getMaxX).max().orElse(0);
        double y0 = at.values().stream().mapToDouble(Bounds::getMinY).min().orElse(0), y1 = at.values().stream().mapToDouble(Bounds::getMaxY).max().orElse(0);
        boolean across = how == Align.SPREAD_X;
        edit(null, () -> {
            if (how == Align.SPREAD_X || how == Align.SPREAD_Y) {
                List<Element> row = at.keySet().stream().sorted(Comparator.comparingDouble(e -> across ? at.get(e).getMinX() : at.get(e).getMinY())).toList();
                double used = at.values().stream().mapToDouble(b -> across ? b.getWidth() : b.getHeight()).sum();
                double gap = ((across ? x1 - x0 : y1 - y0) - used) / Math.max(1, row.size() - 1), next = across ? x0 : y0;
                for (Element e : row) {
                    Bounds b = at.get(e);
                    shift(e, across ? next - b.getMinX() : 0, across ? 0 : next - b.getMinY());
                    next += (across ? b.getWidth() : b.getHeight()) + gap;
                }
                return;
            }
            at.forEach((e, b) -> shift(e, switch (how) {
                case LEFT -> x0 - b.getMinX();
                case CENTER -> (x0 + x1) / 2 - b.getCenterX();
                case RIGHT -> x1 - b.getMaxX();
                default -> 0;
            }, switch (how) {
                case TOP -> y0 - b.getMinY();
                case MIDDLE -> (y0 + y1) / 2 - b.getCenterY();
                case BOTTOM -> y1 - b.getMaxY();
                default -> 0;
            }));
        });
    }

    /** Gibt allen gewählten Elementen die Breite oder Höhe des zuletzt gewählten. */
    public void sameSize(boolean width) {
        if (rendered.node(selected()) == null) return;
        Bounds like = rendered.node(selected()).getLayoutBounds();
        double size = Math.round(width ? like.getWidth() : like.getHeight());
        String near = width ? "AnchorPane.leftAnchor" : "AnchorPane.topAnchor", far = width ? "AnchorPane.rightAnchor" : "AnchorPane.bottomAnchor";
        edit(null, () -> {
            for (Element e : selection) {
                List<String> keys = Catalog.sizeKeys(e);
                if (keys.isEmpty()) continue;
                // Beidseitig verankert bestimmen die Anker die Größe; dann muss einer davon weichen.
                if (e.get(near) != null) e.set(far, null);
                e.set(width ? "maxWidth" : "maxHeight", null);
                e.set(keys.get(width ? 0 : 1), fmt(size));
            }
        });
    }

    private static String hint(Catalog.Kind kind) {
        return switch (kind) {
            case TAB -> "Reiter gehören in „Reiter“ (TabPane).";
            case COLUMN -> "Spalten gehören in eine Tabelle.";
            case MENU, ITEM -> "Menüs gehören in eine Menüleiste.";
            default -> "Wähle zuerst einen Behälter mit freiem Platz.";
        };
    }

    public static String label(Element e) {
        Catalog.Type t = Catalog.get(e.type);
        return t == null ? e.type : t.label();
    }

    private static Map<String, String> nextCell(Element grid) {
        int cols = grid.get("#cols") == null ? 2 : grid.get("#cols").split(",").length;
        Set<Integer> used = new HashSet<>();
        for (Element c : grid.children) used.add((int) c.num("GridPane.rowIndex", 0) * 1000 + (int) c.num("GridPane.columnIndex", 0));
        int i = 0;
        while (used.contains(i / cols * 1000 + i % cols)) i++;
        return Map.of("GridPane.columnIndex", "" + i % cols, "GridPane.rowIndex", "" + i / cols);
    }

    /** Legt einen neuen Behälter um die Auswahl. */
    public void wrap(String type) {
        List<Element> all = inOrder(movable());
        if (all.isEmpty() || all.stream().anyMatch(e -> Catalog.kindOf(e) != Catalog.Kind.NODE)) {
            say("Wähle zuerst ein Element, um das der Behälter gelegt werden soll.");
            return;
        }
        Element first = all.get(0), parent = first.parent;
        if (all.stream().anyMatch(e -> e.parent != parent || !e.slot.equals(first.slot))) {
            say("Ein gemeinsamer Behälter geht nur um Elemente, die schon im selben Behälter liegen.");
            return;
        }
        // Von links nach rechts oder oben nach unten, so wie sie gerade zu sehen sind.
        List<Element> kids = isFree(parent) && all.size() > 1 ? all.stream().filter(e -> rendered.node(e) != null)
                .sorted(Comparator.comparingDouble(e -> type.equals("HBox") ? rendered.node(e).getBoundsInParent().getMinX() : rendered.node(e).getBoundsInParent().getMinY())).toList() : all;
        double x = kids.stream().filter(e -> rendered.node(e) != null).mapToDouble(e -> rendered.node(e).getBoundsInParent().getMinX()).min().orElse(0);
        double y = kids.stream().filter(e -> rendered.node(e) != null).mapToDouble(e -> rendered.node(e).getBoundsInParent().getMinY()).min().orElse(0);
        if (edit(null, () -> {
            Element box = new Element(type);
            if (type.equals("VBox") || type.equals("HBox")) box.set("spacing", "12");
            int index = first.indexInSlot();
            String slot = first.slot;
            // Der Behälter übernimmt den Platz, den die Elemente bisher hatten.
            for (Element e : kids) {
                for (String k : List.copyOf(e.attrs.keySet())) {
                    if (!k.contains(".") && !k.equals("layoutX") && !k.equals("layoutY") && !k.equals("#margin")) continue;
                    String v = e.attrs.remove(k);
                    if (kids.size() == 1) box.set(k, v);
                }
                e.detach();
            }
            if (kids.size() > 1 && isFree(parent)) box.set("layoutX", fmt(Math.round(x))).set("layoutY", fmt(Math.round(y)));
            parent.insert(slot, index, box);
            for (Element e : kids) box.add(Catalog.get(type).slots().get(0).name(), e);
            pick(box);
        })) fireSelection();
    }

    /** Verschiebt die Auswahl unter ihren Geschwistern. */
    public void reorder(int by) {
        Element e = selected();
        if (e == null || e.parent == null || selection.size() > 1) return;
        int size = e.parent.childrenIn(e.slot).size(), at = e.indexInSlot() + by;
        if (at < 0 || at >= size) return;
        edit(null, () -> {
            Element p = e.parent;
            String slot = e.slot;
            e.detach();
            p.insert(slot, at, e);
        });
    }

    public static String fmt(double v) {
        double r = Math.round(v * 100) / 100.0;
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }

    private void fireDocument() {
        documentListeners.forEach(Runnable::run);
    }

    private void fireSelection() {
        selectionListeners.forEach(Runnable::run);
    }
}
