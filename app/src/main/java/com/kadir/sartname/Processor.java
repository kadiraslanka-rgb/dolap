package com.kadir.sartname;

import java.util.List;

/** Dosyaları okur, yapay zekâdan işlem listesini alır, Word'e uygular. Android'den bağımsızdır. */
public final class Processor {

    public interface Progress { void step(String message); }

    public static final class Output {
        public byte[] docx;
        public String fileName;
        public String summary;
    }

    public static Output run(byte[] target, String targetName, byte[] reference, String refName,
                             String apiKey, String model, Progress pr) throws Exception {
        pr.step("Dosyalar okunuyor…");
        DocxDoc doc;
        boolean fromDoc = false;
        if (DocxDoc.isDocx(target)) doc = DocxDoc.load(target);
        else if (DocReader.isDoc(target)) { doc = DocxDoc.fromParagraphs(DocReader.paragraphs(target)); fromDoc = true; }
        else throw new IllegalArgumentException("Düzenlenecek dosya Word (.docx veya .doc) değil");

        List<String> refParas;
        if (DocxDoc.isDocx(reference)) refParas = DocxDoc.load(reference).allTexts();
        else if (DocReader.isDoc(reference)) refParas = DocReader.paragraphs(reference);
        else throw new IllegalArgumentException("Örnek dosya Word (.docx veya .doc) değil");

        StringBuilder tl = new StringBuilder();
        int filled = 0;
        for (int i = 0; i < doc.size(); i++) {
            String t = doc.text(i).trim();
            if (t.isEmpty()) continue;
            tl.append('[').append(i).append("] ").append(t).append('\n');
            filled++;
        }
        if (filled == 0) throw new IllegalArgumentException("Düzenlenecek dosyada metin bulunamadı");
        tl.append("(Belgenin son dolu paragrafı: [").append(doc.lastFilled()).append("])\n");
        StringBuilder rl = new StringBuilder();
        for (String t : refParas) if (!t.trim().isEmpty()) rl.append(t.trim()).append('\n');
        if (rl.length() == 0) throw new IllegalArgumentException("Örnek dosyada metin bulunamadı");

        final String[] stage = {""};
        Gemini.Wait w = (s, why) -> {
            if (s < 0) pr.step(stage[0] + "\nModel: " + why);
            else if (s == 0) pr.step(why + "…");
            else pr.step(why + " (" + s + " sn)…");
        };

        stage[0] = "Yapay zekâ iki şartnameyi karşılaştırıyor (1/2)…\nBu adım birkaç dakika sürebilir.";
        pr.step(stage[0]);
        String r1 = Gemini.generate(apiKey, model, Prompts.PASS1, Prompts.pass1User(tl.toString(), rl.toString()), w);
        List<Object> ops = Json.list(Json.map(Json.parseLoose(r1)).get("islemler"));
        DocxDoc.Report rep = new DocxDoc.Report();
        pr.step("Değişiklikler Word'e işleniyor…");
        doc.apply(ops, rep);

        stage[0] = "Tekrar kontrolü yapılıyor (2/2)…";
        pr.step(stage[0]);
        try {
            String r2 = Gemini.generate(apiKey, model, Prompts.PASS2, Prompts.pass2User(doc.markedListing()), w);
            List<Object> ops2 = Json.list(Json.map(Json.parseLoose(r2)).get("islemler"));
            doc.applyCleanup(ops2, rep);
        } catch (Exception e) {
            rep.problems.add("Tekrar kontrolü yapılamadı: " + e.getMessage());
        }

        pr.step("Word dosyası hazırlanıyor…");
        doc.finish();
        Output out = new Output();
        out.docx = doc.save();
        String base = targetName == null ? "sartname" : targetName.replaceAll("(?i)\\.(docx|doc)$", "");
        out.fileName = base + " - duzenlenmis.docx";

        StringBuilder s = new StringBuilder();
        s.append("Mavi ekleme: ").append(rep.added).append('\n');
        s.append("Kırmızı + yerine mavi: ").append(rep.changed).append('\n');
        s.append("Yeni madde: ").append(rep.newParas).append('\n');
        if (rep.removed > 0) s.append("Temizlenen tekrar: ").append(rep.removed).append('\n');
        if (rep.failed > 0) s.append("Uygulanamayan öneri: ").append(rep.failed).append(" (metin dosyada bulunamadı)\n");
        if (fromDoc) s.append("\nNot: Düzenlenecek dosya .doc olduğu için çıktı sade biçimli .docx olarak hazırlandı (numaralandırma ve özel biçimler korunmaz).\n");
        if (!rep.problems.isEmpty()) {
            s.append("\nAyrıntı:\n");
            int k = 0;
            for (String p : rep.problems) { if (k++ >= 15) { s.append("…\n"); break; } s.append("• ").append(p).append('\n'); }
        }
        out.summary = s.toString();
        return out;
    }

    private Processor() { }
}
