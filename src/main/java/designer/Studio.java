package designer;

import designer.model.Catalog;
import designer.model.Doc;
import designer.model.Element;
import designer.model.FxmlReader;
import designer.model.FxmlWriter;
import designer.model.Rendered;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Der Zustand des Editors: Entwurf, Auswahl, Verlauf. Alle Änderungen laufen über {@link #edit}. */
public final class Studio {
    private record State(Element root, String controller, int selected) {}

    private static final int HISTORY_LIMIT = 200;
    private static final Pattern NAME = Pattern.compile("[\\p{L}_$][\\p{L}\\p{N}_$]*");

    private final Deque<State> undo = new ArrayDeque<>();
    private final Deque<State> redo = new ArrayDeque<>();
    private final List<Runnable> documentListeners = new ArrayList<>();
    private final List<Runnable> selectionListeners = new ArrayList<>();
    private Consumer<String> notifier = m -> { };

    private Doc doc;
    private Rendered rendered;
    private Element selected;
    private Element clipboard;
    private String savedText = "";
    private String lastKey;
    private long lastEdit;

    public Studio(Doc start) throws IOException {
        open(start);
    }

    public Doc doc() {
        return doc;
    }

    public Rendered rendered() {
        return rendered;
    }

    public Element selected() {
        return selected;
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

    /** Ersetzt den Entwurf. Scheitert das Laden, bleibt der bisherige offen. */
    public void open(Doc next) throws IOException {
        Rendered r = Rendered.of(next);
        doc = next;
        rendered = r;
        selected = null;
        undo.clear();
        redo.clear();
        lastKey = null;
        savedText = FxmlWriter.export(doc);
        fireDocument();
        fireSelection();
    }

    public boolean dirty() {
        return !FxmlWriter.export(doc).equals(savedText);
    }

    public void save(Path file) throws IOException {
        String text = FxmlWriter.export(doc);
        FxmlReader.parse(text);
        Path target = file.toAbsolutePath();
        // Erst daneben schreiben, dann tauschen: Ein Abbruch lässt die alte Datei heil.
        Path temp = Files.createTempFile(target.getParent(), ".jfxd", ".tmp");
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
        doc.file = target;
        savedText = text;
        lastKey = null;
        fireDocument();
    }

    public void select(Element e) {
        if (e == selected) return;
        selected = e;
        lastKey = null;
        rendered.reveal(e);
        fireSelection();
    }

    /**
     * Führt eine Änderung aus. Lässt sich das Ergebnis nicht laden, wird sie zurückgenommen und begründet.
     *
     * @param key gleiche Schlüssel kurz nacheinander ergeben einen gemeinsamen Schritt im Verlauf; null trennt immer
     */
    public boolean edit(String key, Runnable change) {
        State before = state();
        String textBefore = FxmlWriter.export(doc);
        try {
            change.run();
            if (FxmlWriter.export(doc).equals(textBefore)) return true;
            rendered = Rendered.of(doc);
        } catch (IOException | RuntimeException e) {
            restore(before);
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
        rendered.reveal(selected);
        fireDocument();
        return true;
    }

    /** Beendet das Zusammenfassen, etwa nach dem Loslassen der Maus. */
    public void endGesture() {
        lastKey = null;
    }

    private State state() {
        return new State(doc.root.snapshot(), doc.controller, selected == null ? -1 : selected.uid);
    }

    private void restore(State s) {
        doc.root = s.root.snapshot();
        doc.controller = s.controller;
        selected = s.selected < 0 ? null : doc.root.find(s.selected);
        try {
            rendered = Rendered.of(doc);
        } catch (IOException e) {
            throw new IllegalStateException("Ein früherer Stand ließ sich nicht laden", e);
        }
        rendered.reveal(selected);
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
        to.push(state());
        restore(from.pop());
        lastKey = null;
        fireDocument();
        fireSelection();
    }

    public void setAttr(Element e, String key, String value) {
        edit(e.uid + key, () -> e.set(key, value));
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

    public void insert(Element child, Element container, String slot, int index, java.util.Map<String, String> attrs) {
        if (edit(null, () -> {
            place(child, container, slot, index, attrs);
            selected = child;
        })) fireSelection();
    }

    public void move(Element e, Element container, String slot, int index, java.util.Map<String, String> attrs) {
        if (container.isWithin(e)) return;
        int target = e.parent == container && e.slot.equals(slot) && e.indexInSlot() < index ? index - 1 : index;
        edit(null, () -> {
            e.detach();
            place(e, container, slot, target, attrs);
        });
    }

    private static void place(Element e, Element container, String slot, int index, java.util.Map<String, String> attrs) {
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

    public void delete() {
        if (selected == null || selected == doc.root) return;
        Element e = selected, parent = e.parent;
        if (edit(null, () -> {
            e.detach();
            selected = parent;
        })) fireSelection();
    }

    public void copy() {
        if (selected != null && selected != doc.root) clipboard = selected.duplicate();
    }

    public void paste() {
        if (clipboard == null) return;
        add(clipboard.duplicate());
    }

    public void duplicate() {
        if (selected == null || selected == doc.root) return;
        Element e = selected;
        Catalog.Type t = Catalog.get(e.parent.type);
        if (t == null || t.slot(e.slot) == null || !t.slot(e.slot).many()) {
            say("Hier ist nur Platz für ein Element.");
            return;
        }
        Element copy = e.duplicate();
        java.util.Map<String, String> shift = isFree(e.parent)
                ? java.util.Map.of("layoutX", fmt(e.num("layoutX", 0) + 16), "layoutY", fmt(e.num("layoutY", 0) + 16)) : java.util.Map.of();
        insert(copy, e.parent, e.slot, e.indexInSlot() + 1, shift);
    }

    /** Fügt dort ein, wo die Auswahl es zulässt: in ihr, sonst direkt dahinter, sonst weiter oben. */
    public void add(Element child) {
        Catalog.Kind kind = Catalog.kindOf(child);
        Element from = selected == null ? doc.root : selected;
        Element after = null;
        for (Element c = from; c != null; after = c, c = c.parent) {
            Catalog.Type t = Catalog.get(c.type);
            if (t == null) continue;
            for (Catalog.Slot s : t.slots()) {
                if (!Catalog.accepts(s, kind)) continue;
                int count = c.childrenIn(s.name()).size();
                if (!s.many() && count > 0) continue;
                int index = after != null && after.slot.equals(s.name()) ? after.indexInSlot() + 1 : count;
                java.util.Map<String, String> pos = isFree(c) ? java.util.Map.of("layoutX", fmt(24 + 16 * (count % 12)), "layoutY", fmt(24 + 16 * (count % 12)))
                        : c.type.equals("GridPane") ? nextCell(c) : java.util.Map.of();
                insert(child, c, s.name(), index, pos);
                return;
            }
        }
        say("„" + label(child) + "“ passt hier nicht hinein. " + hint(kind));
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

    private static java.util.Map<String, String> nextCell(Element grid) {
        int cols = grid.get("#cols") == null ? 2 : grid.get("#cols").split(",").length;
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (Element c : grid.children) used.add((int) c.num("GridPane.rowIndex", 0) * 1000 + (int) c.num("GridPane.columnIndex", 0));
        int i = 0;
        while (used.contains(i / cols * 1000 + i % cols)) i++;
        return java.util.Map.of("GridPane.columnIndex", "" + i % cols, "GridPane.rowIndex", "" + i / cols);
    }

    /** Legt einen neuen Behälter um die Auswahl. */
    public void wrap(String type) {
        if (selected == null || selected == doc.root || Catalog.kindOf(selected) != Catalog.Kind.NODE) {
            say("Wähle zuerst ein Element, um das der Behälter gelegt werden soll.");
            return;
        }
        Element e = selected;
        if (edit(null, () -> {
            Element box = new Element(type);
            if (type.equals("VBox") || type.equals("HBox")) box.set("spacing", "12");
            Element parent = e.parent;
            int index = e.indexInSlot();
            // Der Behälter übernimmt den Platz, den das Element bisher hatte.
            for (String k : List.copyOf(e.attrs.keySet())) {
                if (k.contains(".") || k.equals("layoutX") || k.equals("layoutY") || k.equals("#margin")) box.set(k, e.attrs.remove(k));
            }
            String slot = e.slot;
            e.detach();
            parent.insert(slot, index, box);
            box.add(Catalog.get(type).slots().get(0).name(), e);
            selected = box;
        })) fireSelection();
    }

    /** Verschiebt die Auswahl unter ihren Geschwistern. */
    public void reorder(int by) {
        if (selected == null || selected.parent == null) return;
        Element e = selected;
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
