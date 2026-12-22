package designer.model;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Attr;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.w3c.dom.ProcessingInstruction;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

/** Liest FXML. Was der Editor nicht kennt, landet unverändert in {@link Element#raw}. */
public final class FxmlReader {
    private final Doc doc = new Doc(null);

    private FxmlReader() {}

    public static Doc read(Path file) throws IOException {
        Doc d = parse(Files.readString(file));
        d.file = file;
        d.title = file.getFileName().toString();
        return d;
    }

    public static Doc parse(String xml) throws IOException {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            var builder = f.newDocumentBuilder();
            builder.setErrorHandler(null);
            // Ein BOM am Anfang ist erlaubt, der XML-Leser stolpert aber darüber.
            var dom = builder.parse(new InputSource(new StringReader(xml.startsWith("\uFEFF") ? xml.substring(1) : xml)));
            return new FxmlReader().document(dom);
        } catch (SAXParseException e) {
            throw new IOException("Zeile " + e.getLineNumber() + ": " + e.getMessage(), e);
        } catch (SAXException | javax.xml.parsers.ParserConfigurationException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private Doc document(org.w3c.dom.Document dom) throws IOException {
        NodeList top = dom.getChildNodes();
        List<String> notes = new ArrayList<>();
        for (int i = 0; i < top.getLength(); i++) {
            if (top.item(i) instanceof org.w3c.dom.Comment m) notes.add(m.getData());
            if (!(top.item(i) instanceof ProcessingInstruction pi)) continue;
            if (pi.getTarget().equals("import")) doc.imports.add(pi.getData().trim());
            else doc.instructions.add((pi.getTarget() + " " + pi.getData()).trim());
        }
        org.w3c.dom.Element r = dom.getDocumentElement();
        String type = r.getTagName();
        if (type.equals("fx:root")) {
            doc.fxRoot = true;
            type = r.getAttribute("type");
            r.removeAttribute("type");
        }
        if (type.isEmpty() || !Character.isUpperCase(type.charAt(0))) throw new IOException("Das ist keine FXML-Datei: Das erste Element heißt „" + r.getTagName() + "“.");
        if (r.hasAttribute("fx:controller")) {
            doc.controller = r.getAttribute("fx:controller");
            r.removeAttribute("fx:controller");
        }
        doc.root = noted(element(r, type), notes);
        return doc;
    }

    private Element element(org.w3c.dom.Element x, String type) {
        Element e = new Element(type);
        var atts = x.getAttributes();
        for (int i = 0; i < atts.getLength(); i++) {
            Attr a = (Attr) atts.item(i);
            if (a.getName().equals("xmlns") || a.getName().startsWith("xmlns:")) continue;
            if (a.getName().equals("toggleGroup") && a.getValue().startsWith("$") && !a.getValue().startsWith("${")) e.set("#group", a.getValue().substring(1));
            else e.attrs.put(a.getName(), a.getValue());
        }
        Catalog.Type t = Catalog.get(type);
        // Ein Kommentar gehört zum nächsten Element danach.
        List<String> notes = new ArrayList<>();
        for (Node at = x.getFirstChild(); at != null; at = at.getNextSibling()) {
            if (at instanceof org.w3c.dom.Comment m) notes.add(m.getData());
            if (!(at instanceof org.w3c.dom.Element c)) continue;
            String n = c.getTagName();
            if (t == null) {
                e.raw.add(raw(c));
            } else if (t.slot(n) != null) {
                boolean allNodes = kids(c).stream().allMatch(k -> fits(t.slot(n), k.getTagName()));
                if (allNodes && (t.slot(n).many() || kids(c).size() <= 1)) {
                    for (Node in = c.getFirstChild(); in != null; in = in.getNextSibling()) {
                        if (in instanceof org.w3c.dom.Comment m) notes.add(m.getData());
                        if (in instanceof org.w3c.dom.Element k) e.add(n, noted(element(k, k.getTagName()), notes));
                    }
                } else e.raw.add(raw(c));
            } else if (isClass(n) && !t.slots().isEmpty() && !type.equals("BorderPane") && fits(t.slots().get(0), n)) {
                e.add(t.slots().get(0).name(), noted(element(c, n), notes));
            } else {
                nested(e, c);
            }
        }
        e.tail.addAll(notes);
        Charts.adopt(e);
        String text = ownText(x);
        if (!text.isEmpty() && t != null && t.props().stream().anyMatch(p -> p.key().equals("text"))) e.set("text", text);
        return e;
    }

    private static Element noted(Element e, List<String> notes) {
        e.notes.addAll(notes);
        notes.clear();
        return e;
    }

    private static boolean isClass(String tag) {
        return !tag.contains(":") && !tag.contains(".") && Character.isUpperCase(tag.charAt(0));
    }

    private static boolean fits(Catalog.Slot slot, String tag) {
        if (tag.equals("fx:include")) return slot.kind() == Catalog.Kind.NODE;
        if (!isClass(tag)) return false;
        Catalog.Type t = Catalog.get(tag);
        return t == null ? slot.kind() == Catalog.Kind.NODE : Catalog.accepts(slot, t.kind());
    }

    private void nested(Element e, org.w3c.dom.Element c) {
        String n = c.getTagName();
        Raw r = raw(c);
        List<Raw> k = r.children();
        if (Charts.is(e.type) && Charts.read(e, r)) return;
        if (r.attrs().isEmpty()) {
            if (n.equals("graphic") && Symbols.read(e, r)) return;
            if ((n.equals("padding") || n.endsWith(".margin")) && k.size() == 1 && k.get(0).name().equals("Insets") && k.get(0).children().isEmpty()) {
                String v = insets(k.get(0).attrs());
                if (v != null) {
                    e.set(n.equals("padding") ? "#padding" : "#margin", v);
                    return;
                }
            }
            if (n.equals("columnConstraints") || n.equals("rowConstraints")) {
                boolean cols = n.startsWith("c");
                String v = Tracks.fromRaw(k, cols);
                if (v != null && !v.isEmpty()) {
                    e.set(cols ? "#cols" : "#rows", v);
                    return;
                }
            }
            if (n.equals("image") && k.size() == 1 && k.get(0).name().equals("Image") && k.get(0).children().isEmpty() && k.get(0).attrs().keySet().equals(java.util.Set.of("url"))) {
                e.set("#image", k.get(0).attrs().get("url"));
                return;
            }
            if (n.equals("toggleGroup") && k.size() == 1 && k.get(0).name().equals("ToggleGroup") && k.get(0).attrs().containsKey("fx:id")) {
                e.set("#group", k.get(0).attrs().get("fx:id"));
                return;
            }
            if (n.equals("items") && k.size() == 1 && k.get(0).name().equals("FXCollections") && !k.get(0).children().isEmpty()
                    && k.get(0).children().stream().allMatch(s -> s.name().equals("String") && s.attrs().size() == 1 && s.attrs().containsKey("fx:value"))) {
                e.set("#items", String.join("\n", k.get(0).children().stream().map(s -> s.attrs().get("fx:value")).toList()));
                return;
            }
        }
        e.raw.add(r);
    }

    private static String insets(Map<String, String> a) {
        if (a.keySet().equals(java.util.Set.of("topRightBottomLeft"))) {
            String v = a.get("topRightBottomLeft");
            return String.join(" ", v, v, v, v);
        }
        if (!java.util.Set.of("top", "right", "bottom", "left").containsAll(a.keySet())) return null;
        return String.join(" ", a.getOrDefault("top", "0"), a.getOrDefault("right", "0"), a.getOrDefault("bottom", "0"), a.getOrDefault("left", "0"));
    }

    private static Raw raw(org.w3c.dom.Element x) {
        Map<String, String> attrs = new LinkedHashMap<>();
        var atts = x.getAttributes();
        for (int i = 0; i < atts.getLength(); i++) attrs.put(atts.item(i).getNodeName(), atts.item(i).getNodeValue());
        return new Raw(x.getTagName(), attrs, kids(x).stream().map(FxmlReader::raw).toList(), ownText(x));
    }

    private static List<org.w3c.dom.Element> kids(org.w3c.dom.Element x) {
        List<org.w3c.dom.Element> out = new ArrayList<>();
        for (Node n = x.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof org.w3c.dom.Element k) out.add(k);
        return out;
    }

    private static String ownText(org.w3c.dom.Element x) {
        StringBuilder b = new StringBuilder();
        for (Node n = x.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof org.w3c.dom.Text t) b.append(t.getData());
        return b.toString().trim();
    }
}
