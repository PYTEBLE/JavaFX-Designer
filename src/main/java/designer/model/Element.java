package designer.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Ein Knoten im Dokument. Attribute heißen genau wie im FXML ("text", "HBox.hgrow", "fx:id").
 * Schlüssel mit "#" stehen für verschachtelte Eigenschaften, die der Editor als einen Wert behandelt:
 * #padding und #margin (oben rechts unten links), #items (eine Zeile je Eintrag),
 * #cols und #rows (Rasterspuren), #group (Name der ToggleGroup), #icon und #iconSize (Symbol),
 * #data, #xLabel und #yLabel (Werte und Achsen eines Diagramms).
 */
public final class Element {
    private static final Map<String, String> NESTED = Map.ofEntries(Map.entry("#padding", "padding"), Map.entry("#cols", "columnConstraints"), Map.entry("#rows", "rowConstraints"),
            Map.entry("#items", "items"), Map.entry("#image", "image"), Map.entry("#group", "toggleGroup"),
            Map.entry("#icon", "graphic"), Map.entry("#data", "data"), Map.entry("#xLabel", "xAxis"), Map.entry("#yLabel", "yAxis"));
    private static int nextUid = 1;

    public int uid;
    public final String type;
    public String slot = "children";
    public final LinkedHashMap<String, String> attrs = new LinkedHashMap<>();
    public final List<Element> children = new ArrayList<>();
    public final List<Raw> raw = new ArrayList<>();
    /** XML-Kommentare vor diesem Element und solche, die am Ende seines Inhalts stehen. */
    public final List<String> notes = new ArrayList<>(), tail = new ArrayList<>();
    public Element parent;

    public Element(String type) {
        this(type, nextUid++);
    }

    private Element(String type, int uid) {
        this.type = type;
        this.uid = uid;
    }

    /**
     * Setzt oder entfernt ein Attribut. Eine unverändert übernommene Fassung derselben Eigenschaft fällt weg,
     * sonst stünde sie doppelt im FXML.
     */
    public Element set(String key, String value) {
        String nested = NESTED.getOrDefault(key, key);
        raw.removeIf(r -> r.name().equals(nested) || key.equals("#margin") && r.name().endsWith(".margin"));
        if (value == null || value.isEmpty()) attrs.remove(key);
        else attrs.put(key, value);
        return this;
    }

    public String get(String key) {
        return attrs.get(key);
    }

    public double num(String key, double fallback) {
        String v = attrs.get(key);
        if (v == null) return fallback;
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public Element add(String slot, Element child) {
        return insert(slot, childrenIn(slot).size(), child);
    }

    /** Fügt an der Position innerhalb des genannten Platzes ein. */
    public Element insert(String slot, int index, Element child) {
        List<Element> same = childrenIn(slot);
        int at = index >= same.size() ? children.size() : children.indexOf(same.get(Math.max(0, index)));
        child.slot = slot;
        child.parent = this;
        children.add(at, child);
        return this;
    }

    public void detach() {
        if (parent != null) parent.children.remove(this);
        parent = null;
    }

    public List<Element> childrenIn(String slot) {
        return children.stream().filter(c -> c.slot.equals(slot)).toList();
    }

    public int indexInSlot() {
        return parent == null ? 0 : parent.childrenIn(slot).indexOf(this);
    }

    public boolean isWithin(Element ancestor) {
        for (Element e = this; e != null; e = e.parent) if (e == ancestor) return true;
        return false;
    }

    public Element find(int uid) {
        if (this.uid == uid) return this;
        for (Element c : children) {
            Element f = c.find(uid);
            if (f != null) return f;
        }
        return null;
    }

    public void walk(Consumer<Element> visitor) {
        visitor.accept(this);
        for (Element c : children) c.walk(visitor);
    }

    /** Übernimmt die Kennungen aus einer früheren Fassung, soweit sich Elemente wiederfinden. So bleibt die Auswahl beim Tippen im Quellcode stehen. */
    public void recognize(Element old) {
        if (!type.equals(old.type)) return;
        uid = old.uid;
        List<Element> free = new ArrayList<>(old.children);
        Element[] match = new Element[children.size()];
        // Zuerst zählt der Name, dann die Reihenfolge.
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < match.length; i++) {
            Element c = children.get(i);
            String id = c.get("fx:id");
            if (match[i] != null || pass == 0 && id == null) continue;
            boolean named = pass == 0;
            match[i] = free.stream().filter(o -> o.type.equals(c.type) && (!named || id.equals(o.get("fx:id")))).findFirst().orElse(null);
            free.remove(match[i]);
        }
        for (int i = 0; i < match.length; i++) if (match[i] != null) children.get(i).recognize(match[i]);
    }

    /** Kopie für den Verlauf; die Kennungen bleiben gleich, damit die Auswahl erhalten bleibt. */
    public Element snapshot() {
        return copy(true);
    }

    /** Eigenständige Kopie zum Einfügen; bekommt neue Kennungen und verliert die fx:id. */
    public Element duplicate() {
        return copy(false);
    }

    private Element copy(boolean same) {
        Element e = same ? new Element(type, uid) : new Element(type);
        e.slot = slot;
        e.attrs.putAll(attrs);
        if (!same) e.attrs.remove("fx:id");
        e.raw.addAll(raw);
        if (same) {
            e.notes.addAll(notes);
            e.tail.addAll(tail);
        }
        for (Element c : children) {
            Element k = c.copy(same);
            k.parent = e;
            e.children.add(k);
        }
        return e;
    }
}
