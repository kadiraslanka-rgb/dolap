package com.kadir.sartname;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * .docx belgesini açar, paragrafların metnini verir ve renkli (mavi ekleme / kırmızı üstü çizili) düzenlemeleri uygular.
 */
public final class DocxDoc {
    public static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    public static final String BLUE = "1F4E9E";
    public static final String RED = "FF0000";

    private final Map<String, byte[]> entries;
    private final Document dom;
    private final List<Element> orig;              // ilk yüklemedeki paragraflar (modelin gördüğü numaralar)
    private final Map<Element, Element> cursor = new IdentityHashMap<>();
    private List<Element> current;                  // 2. tur için yeniden numaralanmış paragraflar

    public static boolean isDocx(byte[] d) { return d.length > 4 && d[0] == 'P' && d[1] == 'K'; }

    private DocxDoc(Map<String, byte[]> entries, Document dom) {
        this.entries = entries;
        this.dom = dom;
        this.orig = collectParas();
        for (Element p : orig) normalize(p);
        this.current = orig;
    }

    // ------------------------------------------------------------------ yükle / kaydet

    public static DocxDoc load(byte[] data) throws Exception {
        Map<String, byte[]> m = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                m.put(e.getName(), readAll(z));
            }
        }
        byte[] doc = m.get("word/document.xml");
        if (doc == null) throw new IllegalArgumentException("Bu dosya geçerli bir Word (.docx) değil");
        return new DocxDoc(m, parse(doc));
    }

    /** .doc'tan okunan paragraflardan sade bir .docx kurar. */
    public static DocxDoc fromParagraphs(List<String> paras) throws Exception {
        StringBuilder body = new StringBuilder();
        for (String t : paras) {
            boolean head = isHeadingLike(t);
            body.append("<w:p><w:pPr><w:spacing w:after=\"60\"/><w:jc w:val=\"").append(head ? "left" : "both").append("\"/></w:pPr>");
            if (!t.isEmpty()) {
                body.append("<w:r><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/>")
                        .append(head ? "<w:b/>" : "").append("<w:sz w:val=\"22\"/></w:rPr><w:t xml:space=\"preserve\">")
                        .append(esc(XmlOut.clean(t))).append("</w:t></w:r>");
            }
            body.append("</w:p>");
        }
        String docXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"" + W + "\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>"
                + body + "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" w:left=\"1134\" w:header=\"709\" w:footer=\"709\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>";
        Map<String, byte[]> m = new LinkedHashMap<>();
        m.put("[Content_Types].xml", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "</Types>").getBytes(StandardCharsets.UTF_8));
        m.put("_rels/.rels", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                + "</Relationships>").getBytes(StandardCharsets.UTF_8));
        m.put("word/_rels/document.xml.rels", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>").getBytes(StandardCharsets.UTF_8));
        m.put("word/styles.xml", ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:styles xmlns:w=\"" + W + "\"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\"/>"
                + "<w:sz w:val=\"22\"/><w:lang w:val=\"tr-TR\"/></w:rPr></w:rPrDefault><w:pPrDefault/></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style></w:styles>").getBytes(StandardCharsets.UTF_8));
        m.put("word/document.xml", docXml.getBytes(StandardCharsets.UTF_8));
        return new DocxDoc(m, parse(m.get("word/document.xml")));
    }

    static boolean isHeadingLike(String t) {
        if (t.isEmpty() || t.length() > 70) return false;
        int letters = 0, upper = 0;
        for (char c : t.toCharArray()) {
            if (Character.isLetter(c)) { letters++; if (Character.isUpperCase(c)) upper++; }
        }
        return letters >= 3 && upper >= letters * 0.8;
    }

    /** Belgeyi yazar ve vermeden önce yeniden açıp eksiksiz, geçerli bir Word dosyası olduğunu doğrular. */
    public byte[] save() throws Exception {
        entries.put("word/document.xml", XmlOut.write(dom));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        byte[] data = out.toByteArray();
        verify(data);
        return data;
    }

    private void verify(byte[] data) {
        String why = null;
        try {
            List<String> back = load(data).allTexts();
            List<Element> now = collectParas();
            if (back.size() != now.size()) why = "paragraf sayısı tutmuyor";
            for (int i = 0; why == null && i < now.size(); i++)
                if (!back.get(i).equals(XmlOut.clean(paraText(now.get(i))))) why = (i + 1) + ". paragraf tutmuyor";
        } catch (Exception e) {
            why = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        if (why != null) throw new IllegalStateException("Hazırlanan Word dosyası doğrulanamadı (" + why + ")");
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) { }
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------------ paragraf / koşu yapısı

    private List<Element> collectParas() {
        NodeList bodies = dom.getElementsByTagNameNS(W, "body");
        List<Element> out = new ArrayList<>();
        if (bodies.getLength() == 0) return out;
        NodeList ps = ((Element) bodies.item(0)).getElementsByTagNameNS(W, "p");
        for (int i = 0; i < ps.getLength(); i++) out.add((Element) ps.item(i));
        return out;
    }

    private static boolean is(Node n, String local) {
        return n instanceof Element && W.equals(n.getNamespaceURI()) && local.equals(n.getLocalName());
    }

    private static Element child(Element e, String local) {
        for (Node c = e.getFirstChild(); c != null; c = c.getNextSibling()) if (is(c, local)) return (Element) c;
        return null;
    }

    /** Paragrafın kendi koşuları (iç içe paragraflar, silinmiş metin hariç). */
    private List<Element> runs(Element p) {
        List<Element> out = new ArrayList<>();
        NodeList rs = p.getElementsByTagNameNS(W, "r");
        for (int i = 0; i < rs.getLength(); i++) {
            Element r = (Element) rs.item(i);
            Node a = r.getParentNode();
            boolean ok = true;
            while (a != null && a != p) {
                if (is(a, "p") || is(a, "del") || is(a, "moveFrom")) { ok = false; break; }
                a = a.getParentNode();
            }
            if (ok) out.add(r);
        }
        return out;
    }

    /** Birden fazla içerik taşıyan koşuları tek içerikli koşulara böler. */
    private void normalize(Element p) {
        for (Element r : runs(p)) {
            List<Node> content = new ArrayList<>();
            Element rPr = null;
            for (Node c = r.getFirstChild(); c != null; c = c.getNextSibling()) {
                if (!(c instanceof Element)) continue;
                if (is(c, "rPr")) rPr = (Element) c; else content.add(c);
            }
            if (content.size() <= 1) continue;
            Node parent = r.getParentNode();
            for (Node c : content) {
                Element nr = dom.createElementNS(W, "w:r");
                if (rPr != null) nr.appendChild(rPr.cloneNode(true));
                nr.appendChild(c); // taşı: metin kutusu paragrafları belgeden kopmasın
                parent.insertBefore(nr, r);
            }
            parent.removeChild(r);
        }
    }

    private static String runText(Element r) {
        StringBuilder b = new StringBuilder();
        for (Node c = r.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (is(c, "t")) b.append(c.getTextContent());
            else if (is(c, "tab")) b.append('\t');
            else if (is(c, "br") || is(c, "cr")) b.append('\n');
            else if (is(c, "noBreakHyphen")) b.append('-');
        }
        return b.toString();
    }

    private String paraText(Element p) {
        StringBuilder b = new StringBuilder();
        for (Element r : runs(p)) b.append(runText(r));
        return b.toString();
    }

    public int size() { return orig.size(); }

    public String text(int i) { return paraText(orig.get(i)); }

    public List<String> allTexts() {
        List<String> l = new ArrayList<>();
        for (Element p : orig) l.add(paraText(p));
        return l;
    }

    private Element tOf(Element r) { return child(r, "t"); }

    private void setText(Element r, String s) {
        Element t = tOf(r);
        if (t == null) {
            t = dom.createElementNS(W, "w:t");
            r.appendChild(t);
        }
        t.setTextContent(s);
        t.setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
    }

    /** pos karakter konumunda koşu sınırı yoksa koşuyu böler. */
    private void boundary(Element p, int pos) {
        int off = 0;
        for (Element r : runs(p)) {
            String t = runText(r);
            int L = t.length();
            if (pos > off && pos < off + L && tOf(r) != null) {
                Element nr = (Element) r.cloneNode(true);
                setText(r, t.substring(0, pos - off));
                setText(nr, t.substring(pos - off));
                r.getParentNode().insertBefore(nr, r.getNextSibling());
                return;
            }
            off += L;
        }
    }

    private List<Element> range(Element p, int s, int e) {
        boundary(p, s);
        boundary(p, e);
        List<Element> out = new ArrayList<>();
        int off = 0;
        for (Element r : runs(p)) {
            int L = runText(r).length();
            if (L > 0 && off >= s && off + L <= e) out.add(r);
            off += L;
        }
        return out;
    }

    // ------------------------------------------------------------------ biçim

    private static final List<String> RPR_ORDER = Arrays.asList("rStyle", "rFonts", "b", "bCs", "i", "iCs", "caps", "smallCaps",
            "strike", "dstrike", "outline", "shadow", "emboss", "imprint", "noProof", "snapToGrid", "vanish", "webHidden", "color",
            "spacing", "w", "kern", "position", "sz", "szCs", "highlight", "u", "effect", "bdr", "shd", "fitText", "vertAlign",
            "rtl", "cs", "em", "lang", "eastAsianLayout", "specVanish", "oMath");

    private Element rPr(Element r) {
        Element pr = child(r, "rPr");
        if (pr == null) {
            pr = dom.createElementNS(W, "w:rPr");
            r.insertBefore(pr, r.getFirstChild());
        }
        return pr;
    }

    private void setProp(Element pr, String local, String val) {
        Element old = child(pr, local);
        if (old != null) pr.removeChild(old);
        if (val == null) return;
        Element e = dom.createElementNS(W, "w:" + local);
        if (!val.isEmpty()) e.setAttributeNS(W, "w:val", val);
        int idx = RPR_ORDER.indexOf(local);
        Node before = null;
        for (Node c = pr.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element) {
                int ci = RPR_ORDER.indexOf(c.getLocalName());
                if (ci < 0 || ci > idx) { before = c; break; }
            }
        }
        pr.insertBefore(e, before);
    }

    private void styleBlue(Element r) {
        Element pr = rPr(r);
        setProp(pr, "b", "");
        setProp(pr, "bCs", "");
        setProp(pr, "strike", null);
        setProp(pr, "dstrike", null);
        setProp(pr, "highlight", null);
        setProp(pr, "color", BLUE);
    }

    private static final String ORIG = "sartname.orig";
    private static final Object NO_RPR = new Object();
    private static final org.w3c.dom.UserDataHandler KEEP = new org.w3c.dom.UserDataHandler() {
        @Override public void handle(short op, String key, Object data, Node src, Node dst) {
            if (op == NODE_CLONED && dst != null) dst.setUserData(key, data, this);
        }
    };

    private void styleRed(Element r) {
        if (r.getUserData(ORIG) == null) {
            Element pr = child(r, "rPr");
            r.setUserData(ORIG, pr == null ? NO_RPR : pr.cloneNode(true), KEEP);
        }
        Element pr = rPr(r);
        setProp(pr, "b", "");
        setProp(pr, "bCs", "");
        setProp(pr, "strike", "");
        setProp(pr, "color", RED);
    }

    private static String colorOf(Element r) {
        Element pr = child(r, "rPr");
        if (pr == null) return "";
        Element c = child(pr, "color");
        return c == null ? "" : c.getAttributeNS(W, "val");
    }

    private Element newRunLike(Element ref, String text) {
        Element nr = dom.createElementNS(W, "w:r");
        Element pr = ref == null ? null : child(ref, "rPr");
        if (pr != null) nr.appendChild(pr.cloneNode(true));
        setText(nr, XmlOut.clean(text.replaceAll("[\\r\\n\\t]+", " ")));
        styleBlue(nr);
        return nr;
    }

    private Element firstTextRun(Element p) {
        for (Element r : runs(p)) if (runText(r).trim().length() > 0 && !BLUE.equalsIgnoreCase(colorOf(r)) && !RED.equalsIgnoreCase(colorOf(r))) return r;
        for (Element r : runs(p)) if (tOf(r) != null) return r;
        return null;
    }

    // ------------------------------------------------------------------ metin bulma (boşluk toleranslı)

    /** hay içinde needle'ı arar; tam eşleşme yoksa boşluk/tırnak farklarını yok sayar. {başlangıç, bitiş} döner. */
    static String cleanNeedle(String n) {
        if (n == null) return "";
        return n.replace("[[MAVI:", "").replace("[[KIRMIZI:", "").replace("]]", "").replace("[[", "")
                .replaceAll("\\(R[0-9]+\\)", "").trim();
    }

    static int[] find(String hay, String needle) {
        needle = cleanNeedle(needle);
        if (needle.isEmpty()) return null;
        int[] r = find0(hay, needle, false);
        return r != null ? r : find0(hay, needle, true);
    }

    private static int[] find0(String hay, String needle, boolean fold) {
        int i = fold ? -1 : hay.indexOf(needle);
        if (i >= 0) return new int[]{i, i + needle.length()};
        StringBuilder h = new StringBuilder();
        List<Integer> map = new ArrayList<>();
        boolean sp = false;
        for (int k = 0; k < hay.length(); k++) {
            char c = fold ? fold(hay.charAt(k)) : norm(hay.charAt(k));
            if (Character.isWhitespace(c)) { if (!sp) { h.append(' '); map.add(k); sp = true; } continue; }
            sp = false;
            h.append(c);
            map.add(k);
        }
        StringBuilder n = new StringBuilder();
        sp = false;
        for (char c0 : needle.trim().toCharArray()) {
            char c = fold ? fold(c0) : norm(c0);
            if (Character.isWhitespace(c)) { if (!sp) { n.append(' '); sp = true; } continue; }
            sp = false;
            n.append(c);
        }
        String hs = h.toString(), ns = n.toString();
        int j = hs.indexOf(ns);
        if (j < 0) j = hs.toLowerCase(new java.util.Locale("tr")).indexOf(ns.toLowerCase(new java.util.Locale("tr")));
        if (j < 0 || ns.isEmpty()) return null;
        int start = map.get(j);
        int end = map.get(j + ns.length() - 1) + 1;
        return new int[]{start, end};
    }

    /** Türkçe harf, büyük/küçük ve noktalama farklarını yok sayan katlama (1 karaktere 1 karakter). */
    private static char fold(char c) {
        c = norm(c);
        switch (c) {
            case 'ı': case 'İ': case 'I': return 'i';
            case 'ş': case 'Ş': return 's';
            case 'ğ': case 'Ğ': return 'g';
            case 'ü': case 'Ü': return 'u';
            case 'ö': case 'Ö': return 'o';
            case 'ç': case 'Ç': return 'c';
            case 'â': case 'Â': return 'a';
            case 'î': case 'Î': return 'i';
            case 'û': case 'Û': return 'u';
            case ',': case ';': case ':': return ',';
            default: return Character.toLowerCase(c);
        }
    }

    private static char norm(char c) {
        switch (c) {
            case '’': case '‘': case '`': return '\'';
            case '“': case '”': return '"';
            case ' ': return ' ';
            case '–': case '—': return '-';
            case 'â': return 'a';
            default: return c;
        }
    }

    // ------------------------------------------------------------------ 1. tur işlemleri (orijinal numaralar)

    public static final class Report {
        public int added, changed, newParas, failed, removed;
        public final List<String> problems = new ArrayList<>();
    }

    public void apply(List<Object> ops, Report rep) {
        final List<Element> snap = new ArrayList<>(current);
        List<Map<String, Object>> later = new ArrayList<>();
        for (Object o : ops) {
            Map<String, Object> op = Json.map(o);
            String kind = Json.str(op, "islem");
            int p = Json.integer(op, "p", -1);
            try {
                if (p < 0 || p >= snap.size()) throw new IllegalArgumentException("paragraf numarası geçersiz");
                if ("paragraf".equals(kind)) { later.add(op); continue; }
                Element para = snap.get(p);
                if ("ekle".equals(kind)) {
                    insert(para, Json.str(op, "sonra"), Json.str(op, "metin"));
                    rep.added++;
                } else if ("degistir".equals(kind)) {
                    replace(para, Json.str(op, "eski"), Json.str(op, "yeni"));
                    rep.changed++;
                } else throw new IllegalArgumentException("bilinmeyen işlem: " + kind);
            } catch (Exception e) {
                rep.failed++;
                rep.problems.add("[" + p + "] " + kind + ": " + e.getMessage());
            }
        }
        for (Map<String, Object> op : later) {
            int p = Json.integer(op, "p", -1);
            try {
                int st = Json.integer(op, "stil", -1);
                newParagraph(snap.get(p), Json.str(op, "metin"), st >= 0 && st < snap.size() ? snap.get(st) : snap.get(p));
                rep.newParas++;
            } catch (Exception e) {
                rep.failed++;
                rep.problems.add("[" + p + "] paragraf: " + e.getMessage());
            }
        }
        current = collectParas();
    }

    private void insert(Element p, String anchor, String text) {
        if (text.trim().isEmpty()) throw new IllegalArgumentException("boş metin");
        String pt = paraText(p);
        if (anchor == null || cleanNeedle(anchor).isEmpty()) {
            if (!pt.isEmpty() && !pt.endsWith(" ") && !text.startsWith(" ")) text = " " + text;
            Element ref = null;
            for (Element r : runs(p)) if (runText(r).length() > 0) ref = r;
            Element nr = newRunLike(ref != null ? ref : firstTextRun(p), text);
            if (ref != null) ref.getParentNode().insertBefore(nr, ref.getNextSibling());
            else p.appendChild(nr);
            return;
        }
        int[] f = find(pt, anchor);
        if (f == null) throw new IllegalArgumentException("'" + cut(cleanNeedle(anchor)) + "' paragrafta bulunamadı");
        List<Element> rs = range(p, f[0], f[1]);
        if (rs.isEmpty()) throw new IllegalArgumentException("konum bulunamadı");
        Element last = rs.get(rs.size() - 1);
        char before = pt.charAt(f[1] - 1);
        boolean glue = text.startsWith(" ") || ",.;:)".indexOf(text.charAt(0)) >= 0 || Character.isWhitespace(before) || before == '(';
        if (!glue) text = " " + text;
        Element nr = newRunLike(last, text);
        last.getParentNode().insertBefore(nr, last.getNextSibling());
    }

    private void replace(Element p, String old, String neu) {
        String pt = paraText(p);
        int[] f = find(pt, old);
        if (f == null) throw new IllegalArgumentException("'" + cut(cleanNeedle(old)) + "' paragrafta bulunamadı");
        List<Element> rs = range(p, f[0], f[1]);
        if (rs.isEmpty()) throw new IllegalArgumentException("konum bulunamadı");
        List<Element> black = new ArrayList<>();
        for (Element r : rs) if (!BLUE.equalsIgnoreCase(colorOf(r)) && !RED.equalsIgnoreCase(colorOf(r))) black.add(r);
        if (black.isEmpty()) {
            // tamamen daha önce eklenmiş (mavi) metin: kırmızı yapmak yerine mavinin kendisini düzelt
            boolean allBlue = true;
            for (Element r : rs) if (!BLUE.equalsIgnoreCase(colorOf(r))) allBlue = false;
            if (!allBlue) throw new IllegalArgumentException("zaten kırmızı yapılmış");
            String nv = neu == null ? "" : neu.trim();
            setText(rs.get(0), nv.isEmpty() ? "" : (pt.substring(0, f[0]).endsWith(" ") ? nv : " " + nv));
            for (int k = 1; k < rs.size(); k++) rs.get(k).getParentNode().removeChild(rs.get(k));
            if (nv.isEmpty()) rs.get(0).getParentNode().removeChild(rs.get(0));
            return;
        }
        for (Element r : black) styleRed(r);
        if (neu != null && !neu.trim().isEmpty()) {
            if (!neu.startsWith(" ") && !neu.startsWith(",")) neu = " " + neu;
            Element last = black.get(black.size() - 1);
            Element nr = newRunLike(last, neu);
            last.getParentNode().insertBefore(nr, last.getNextSibling());
        }
    }

    private void newParagraph(Element after, String text, Element style) {
        if (text.trim().isEmpty()) throw new IllegalArgumentException("boş metin");
        Element anchor = cursor.containsKey(after) ? cursor.get(after) : after;
        Element np = dom.createElementNS(W, "w:p");
        Element ppr = child(style, "pPr");
        if (ppr != null) {
            Element c = (Element) ppr.cloneNode(true);
            Element sect = child(c, "sectPr");
            if (sect != null) c.removeChild(sect);
            np.appendChild(c);
        }
        Element ref = firstTextRun(style);
        Element nr = newRunLike(ref, text.trim());
        np.appendChild(nr);
        anchor.getParentNode().insertBefore(np, anchor.getNextSibling());
        cursor.put(after, np);
    }

    /** Belgenin son dolu paragrafının numarası (orijinal sıraya göre). */
    public int lastFilled() {
        for (int i = current.size() - 1; i >= 0; i--) if (!paraText(current.get(i)).trim().isEmpty()) return i;
        return 0;
    }

    // ------------------------------------------------------------------ 2. tur (tekrar kontrolü)

    /** İşaretli metin: [[MAVI: ...]] ve [[KIRMIZI: ...]] ile, güncel numaralarla. */
    public String markedListing() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < current.size(); i++) {
            Element p = current.get(i);
            StringBuilder s = new StringBuilder();
            String mode = "";
            for (Element r : runs(p)) {
                String t = runText(r);
                if (t.isEmpty()) continue;
                String c = colorOf(r).toUpperCase();
                String m = c.equals(BLUE) ? "MAVI" : c.equals(RED) ? "KIRMIZI" : "";
                if (!m.equals(mode)) {
                    if (!mode.isEmpty()) s.append("]]");
                    if (!m.isEmpty()) s.append("[[").append(m).append(": ");
                    mode = m;
                }
                s.append(t);
            }
            if (!mode.isEmpty()) s.append("]]");
            if (s.toString().trim().isEmpty()) continue;
            b.append('[').append(i).append("] ").append(s).append('\n');
        }
        return b.toString();
    }

    public void applyCleanup(List<Object> ops, Report rep) {
        for (Object o : ops) {
            Map<String, Object> op = Json.map(o);
            String kind = Json.str(op, "islem");
            int p = Json.integer(op, "p", -1);
            try {
                if (p < 0 || p >= current.size()) throw new IllegalArgumentException("paragraf numarası geçersiz");
                Element para = current.get(p);
                if ("mavi_sil".equals(kind)) {
                    editBlue(para, Json.str(op, "metin"), "");
                    rep.removed++;
                } else if ("mavi_duzelt".equals(kind)) {
                    editBlue(para, Json.str(op, "eski"), Json.str(op, "yeni"));
                    rep.removed++;
                } else if ("kirmizi_kaldir".equals(kind)) {
                    unRed(para, Json.str(op, "metin"));
                    rep.removed++;
                } else throw new IllegalArgumentException("bilinmeyen işlem: " + kind);
            } catch (Exception e) {
                rep.problems.add("tekrar kontrolü [" + p + "] " + kind + ": " + e.getMessage());
            }
        }
        // tamamen boşalan yeni paragrafları kaldır
        for (Element p : collectParas()) {
            if (orig.contains(p)) continue;
            if (paraText(p).trim().isEmpty() && p.getParentNode() != null) p.getParentNode().removeChild(p);
        }
        current = collectParas();
    }

    private void editBlue(Element p, String old, String neu) {
        String pt = paraText(p);
        int[] f = find(pt, old);
        if (f == null) throw new IllegalArgumentException("'" + cut(old) + "' bulunamadı");
        List<Element> rs = range(p, f[0], f[1]);
        for (Element r : rs) if (!BLUE.equalsIgnoreCase(colorOf(r))) throw new IllegalArgumentException("yalnızca eklenen (mavi) metin değiştirilebilir");
        if (rs.isEmpty()) return;
        setText(rs.get(0), neu == null ? "" : neu);
        for (int k = 1; k < rs.size(); k++) rs.get(k).getParentNode().removeChild(rs.get(k));
        if (neu == null || neu.isEmpty()) rs.get(0).getParentNode().removeChild(rs.get(0));
    }

    private void unRed(Element p, String text) {
        String pt = paraText(p);
        int[] f = find(pt, text);
        if (f == null) throw new IllegalArgumentException("'" + cut(text) + "' bulunamadı");
        List<Element> rs = range(p, f[0], f[1]);
        for (Element r : rs) {
            if (!RED.equalsIgnoreCase(colorOf(r))) continue;
            Object saved = r.getUserData(ORIG);
            Element pr = child(r, "rPr");
            if (saved instanceof Element) {
                if (pr != null) r.removeChild(pr);
                r.insertBefore(((Element) saved).cloneNode(true), r.getFirstChild());
            } else {
                if (pr != null) r.removeChild(pr);
                if (saved == null) { // kayıt yoksa en azından kırmızı biçimi kaldır
                    if (pr != null) {
                        r.insertBefore(pr, r.getFirstChild());
                        setProp(pr, "color", null);
                        setProp(pr, "strike", null);
                        setProp(pr, "b", null);
                        setProp(pr, "bCs", null);
                    }
                }
            }
        }
    }

    private static String cut(String s) { return s.length() > 40 ? s.substring(0, 40) + "…" : s; }

    // ------------------------------------------------------------------ son biçim düzeltmesi

    /** Tüm mavi koşular kalın ve üstü çizilmemiş, tüm kırmızılar kalın ve üstü çizili olsun. */
    public void finish() {
        for (Element p : collectParas()) {
            for (Element r : runs(p)) {
                String c = colorOf(r);
                if (BLUE.equalsIgnoreCase(c)) styleBlue(r);
                else if (RED.equalsIgnoreCase(c)) {
                    Element pr = rPr(r);
                    setProp(pr, "b", "");
                    setProp(pr, "bCs", "");
                    setProp(pr, "strike", "");
                }
            }
        }
    }

    /** Değişiklik sayımı için: belgedeki mavi/kırmızı karakter sayısı. */
    public int[] colorStats() {
        int b = 0, r = 0;
        for (Element p : collectParas())
            for (Element x : runs(p)) {
                String c = colorOf(x);
                if (BLUE.equalsIgnoreCase(c)) b += runText(x).length();
                else if (RED.equalsIgnoreCase(c)) r += runText(x).length();
            }
        return new int[]{b, r};
    }

}
