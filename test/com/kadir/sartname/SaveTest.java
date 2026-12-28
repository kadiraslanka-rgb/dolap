package com.kadir.sartname;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Android üzerinde (app_process) ve masaüstünde aynı şekilde çalışan kayıt testi. args: girdi.docx çıktı klasörü */
public final class SaveTest {
    static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n); return o.toByteArray();
    }
    static void put(File f, byte[] d) throws IOException { try (OutputStream o = new FileOutputStream(f)) { o.write(d); } }
    static byte[] part(byte[] docx) throws IOException {
        ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(docx)); ZipEntry e;
        while ((e = z.getNextEntry()) != null) if (e.getName().equals("word/document.xml")) return read(z);
        return null;
    }

    static byte[] edit(DocxDoc d) throws Exception {
        int p = -1;
        for (int i = 0; i < d.size(); i++) if (d.text(i).contains("C30")) p = i;
        if (p < 0) throw new IllegalStateException("test paragrafı yok");
        DocxDoc.Report rep = new DocxDoc.Report();
        String ops = "{\"islemler\":[{\"islem\":\"degistir\",\"p\":" + p + ",\"eski\":\"C30\",\"yeni\":\"C35 & <üstü> \\u000b\\uD83D\"},"
                + "{\"islem\":\"ekle\",\"p\":" + p + ",\"sonra\":\"\",\"metin\":\"TS 500'e uygun \\\"şartlı\\\" 😀\\nsatır\"},"
                + "{\"islem\":\"paragraf\",\"p\":" + p + ",\"stil\":" + p + ",\"metin\":\"Yeni madde: ışık, ğüşöç\"}]}";
        d.apply(Json.list(Json.map(Json.parseLoose(ops)).get("islemler")), rep);
        if (rep.failed != 0) throw new IllegalStateException(rep.problems.toString());
        d.finish();
        byte[] out = d.save();
        String x = new String(part(out), StandardCharsets.UTF_8);
        for (String s : new String[]{"C35 &amp; &lt;üstü&gt;", "😀 satır", "Yeni madde: ışık, ğüşöç"})
            if (!x.contains(s)) throw new IllegalStateException("eksik: " + s);
        return out;
    }

    /** Karşılaştırma için 1.3 sürümünün kaydedicisi. */
    static byte[] old(byte[] xml) throws Exception {
        javax.xml.parsers.DocumentBuilderFactory f = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        org.w3c.dom.Document dom = f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        javax.xml.transform.Transformer tf = javax.xml.transform.TransformerFactory.newInstance().newTransformer();
        tf.setOutputProperty("encoding", "UTF-8"); tf.setOutputProperty("standalone", "yes");
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        tf.transform(new javax.xml.transform.dom.DOMSource(dom), new javax.xml.transform.stream.StreamResult(o));
        return o.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        try {
            byte[] in; try (InputStream i = new FileInputStream(a[0])) { in = read(i); }
            File dir = new File(a[1]);
            put(new File(dir, "docx.docx"), edit(DocxDoc.load(in)));
            put(new File(dir, "doc.docx"), edit(DocxDoc.fromParagraphs(Arrays.asList("TEKNİK ŞARTNAME", "Beton sınıfı C30 olacaktır. A & B <x>", "", "Son"))));
            try { put(new File(dir, "old.xml"), old(part(in))); } catch (Throwable t) { System.out.println("ESKI KAYDEDICI HATA: " + t); }
            byte[] wps; try (InputStream i = new FileInputStream(a[0].replace("ornek", "wps"))) { wps = read(i); }
            ZipInputStream zi = new ZipInputStream(new ByteArrayInputStream(wps)); int n = 0;
            try { while (zi.getNextEntry() != null) { n++; read(zi); } } catch (Throwable t) { System.out.println("eski okuyucu: " + t); }
            int all = ZipIn.read(wps).size();
            System.out.println("WPS dosyasi: eski okuyucu " + n + " parca, yeni okuyucu " + all + " parca");
            byte[] o = edit(DocxDoc.load(wps));
            if (ZipIn.read(o).size() != all || !Arrays.equals(ZipIn.read(wps).get("word/media/image2.png"), ZipIn.read(o).get("word/media/image2.png")))
                throw new IllegalStateException("parça kaybı");
            put(new File(dir, "wps.docx"), o);
            System.out.println("TEST TAMAM");
        } catch (Throwable t) { t.printStackTrace(System.out); System.out.println("TEST BASARISIZ"); System.exit(1); }
    }
}
