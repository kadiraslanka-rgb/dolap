package com.kadir.sartname;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * DOM ağacını XML olarak yazar. Android'in ve masaüstü Java'nın hazır yazıcıları farklı davrandığı için
 * ikisinde de birebir aynı ve geçerli çıktı versin diye kendi yazıcımız kullanılır.
 */
final class XmlOut {
    private static final String XMLNS = "http://www.w3.org/2000/xmlns/";

    static byte[] write(Document d) {
        StringBuilder b = new StringBuilder(1 << 16);
        b.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
        Map<String, String> scope = new HashMap<>();
        scope.put("xml", "http://www.w3.org/XML/1998/namespace");
        node(d.getDocumentElement(), scope, b);
        return b.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void node(Node n, Map<String, String> outer, StringBuilder b) {
        switch (n.getNodeType()) {
            case Node.TEXT_NODE:
            case Node.CDATA_SECTION_NODE:
                escape(n.getNodeValue(), false, b);
                return;
            case Node.ENTITY_REFERENCE_NODE:
                for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) node(c, outer, b);
                return;
            case Node.ELEMENT_NODE:
                break;
            default:
                return; // yorum ve işlem yönergeleri Word için gereksiz
        }
        String name = n.getNodeName();
        NamedNodeMap at = n.getAttributes();
        Map<String, String> scope = outer;
        StringBuilder attrs = new StringBuilder();
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < at.getLength(); i++) {
            Attr a = (Attr) at.item(i);
            String an = a.getNodeName();
            if (!an.equals("xmlns") && !an.startsWith("xmlns:")) continue;
            if (!seen.add(an)) continue;
            if (scope == outer) scope = new HashMap<>(outer);
            scope.put(an.equals("xmlns") ? "" : an.substring(6), a.getValue());
            attr(an, a.getValue(), attrs);
        }
        scope = declare(name, n.getNamespaceURI(), true, scope, outer, seen, attrs);
        for (int i = 0; i < at.getLength(); i++) {
            Attr a = (Attr) at.item(i);
            String an = a.getNodeName();
            if (an.equals("xmlns") || an.startsWith("xmlns:") || XMLNS.equals(a.getNamespaceURI())) continue;
            if (!seen.add(an)) continue;
            scope = declare(an, a.getNamespaceURI(), false, scope, outer, seen, attrs);
            attr(an, a.getValue(), attrs);
        }

        b.append('<').append(name).append(attrs);
        if (n.getFirstChild() == null) { b.append("/>"); return; }
        b.append('>');
        for (Node c = n.getFirstChild(); c != null; c = c.getNextSibling()) node(c, scope, b);
        b.append("</").append(name).append('>');
    }

    /** Ön ek bu kapsamda doğru adrese bağlı değilse bildirimi ekler. */
    private static Map<String, String> declare(String name, String uri, boolean element, Map<String, String> scope,
                                               Map<String, String> outer, Set<String> seen, StringBuilder attrs) {
        int c = name.indexOf(':');
        String p = c < 0 ? "" : name.substring(0, c);
        if (p.isEmpty() && !element) return scope;
        String want = uri == null ? "" : uri;
        String have = scope.get(p) == null ? "" : scope.get(p);
        if (want.equals(have) || (want.isEmpty() && !p.isEmpty())) return scope;
        String an = p.isEmpty() ? "xmlns" : "xmlns:" + p;
        if (!seen.add(an)) return scope;
        Map<String, String> s = scope == outer ? new HashMap<>(outer) : scope;
        s.put(p, want);
        attr(an, want, attrs);
        return s;
    }

    private static void attr(String name, String value, StringBuilder b) {
        b.append(' ').append(name).append("=\"");
        escape(value, true, b);
        b.append('"');
    }

    private static void escape(String s, boolean attribute, StringBuilder b) {
        if (s == null) return;
        s = clean(s);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '\r': b.append("&#13;"); break;
                case '"': b.append(attribute ? "&quot;" : "\""); break;
                case '\n': b.append(attribute ? "&#10;" : "\n"); break;
                case '\t': b.append(attribute ? "&#9;" : "\t"); break;
                default: b.append(c);
            }
        }
    }

    /** XML 1.0'da yasak olan karakterleri (denetim karakterleri, eşi olmayan yarım karakterler) atar. */
    static String clean(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) b.append(c).append(s.charAt(++i));
            } else if (c == '\t' || c == '\n' || c == '\r' || (c >= 0x20 && c < 0xD800) || (c > 0xDFFF && c < 0xFFFE)) {
                b.append(c);
            }
        }
        return b.toString();
    }

    private XmlOut() { }
}
