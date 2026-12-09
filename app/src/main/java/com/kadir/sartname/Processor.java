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
                             List<String> apiKeys, String model, Progress pr) throws Exception {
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

        boolean any = false;
        for (int i = 0; i < doc.size(); i++) if (!doc.text(i).trim().isEmpty()) { any = true; break; }
        if (!any) throw new IllegalArgumentException("Düzenlenecek dosyada metin bulunamadı");

        StringBuilder rl = new StringBuilder();
        for (String t : refParas) if (!t.trim().isEmpty() && !t.trim().matches("^[0-9.]+$")) rl.append(t.trim()).append('\n');

        // Örnek dosyayı başlık bilgisini koruyarak parçalara böl
        List<String> chunks = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        String heading = "";
        int inChunk = 0, r = 0;
        for (String t0 : refParas) {
            String t = t0.trim();
            if (t.isEmpty() || t.matches("^[0-9.]+$")) continue;
            r++;
            if (cur.length() == 0 && !heading.isEmpty()) cur.append("(Bu bölüm şu başlığın devamıdır: ").append(heading).append(")\n");
            cur.append("(R").append(r).append(") ").append(t).append('\n');
            inChunk++;
            if (isHeading(t)) heading = t;
            if (inChunk >= 22 || cur.length() > 4500) {
                chunks.add(cur.toString());
                cur.setLength(0);
                inChunk = 0;
            }
        }
        if (cur.length() > 0) chunks.add(cur.toString());
        if (chunks.isEmpty()) throw new IllegalArgumentException("Örnek dosyada metin bulunamadı");

        final String[] stage = {""};
        Gemini.Wait w = (s, why) -> {
            if (s < 0) pr.step(stage[0] + "\nModel: " + why);
            else if (s == 0) pr.step(why + "…");
            else pr.step(why + " (" + s + " sn)…");
        };

        DocxDoc.Report rep = new DocxDoc.Report();
        int total = chunks.size();
        for (int k = 0; k < total; k++) {
            stage[0] = "Örnek dosya madde madde karşılaştırılıyor: bölüm " + (k + 1) + " / " + total
                    + "\nEklenen: " + (rep.added + rep.newParas) + "  ·  Kırmızı/mavi: " + rep.changed;
            pr.step(stage[0]);
            String listing = doc.markedListing() + "(Belgenin son dolu paragrafı: [" + doc.lastFilled() + "])\n";
            String resp;
            try {
                resp = Gemini.generate(apiKeys, model, Prompts.PASS1, Prompts.pass1User(listing, chunks.get(k), k + 1, total), w);
            } catch (Exception e) {
                rep.problems.add("Bölüm " + (k + 1) + " karşılaştırılamadı: " + e.getMessage());
                continue;
            }
            List<Object> ops = new java.util.ArrayList<>();
            try {
                java.util.Map<String, Object> root = Json.map(Json.parseLoose(resp));
                for (Object m : Json.list(root.get("maddeler"))) ops.addAll(Json.list(Json.map(m).get("islemler")));
                ops.addAll(Json.list(root.get("islemler")));
            } catch (Exception e) {
                rep.problems.add("Bölüm " + (k + 1) + " yanıtı okunamadı: " + e.getMessage());
                continue;
            }
            doc.apply(ops, rep);
        }

        stage[0] = "Son kontrol: gözden kaçan farklar aranıyor…";
        pr.step(stage[0]);
        try {
            String r3 = Gemini.generate(apiKeys, model, Prompts.PASS3,
                    Prompts.pass3User(doc.markedListing() + "(Belgenin son dolu paragrafı: [" + doc.lastFilled() + "])\n", rl.toString()), w);
            doc.apply(Json.list(Json.map(Json.parseLoose(r3)).get("islemler")), rep);
        } catch (Exception e) {
            rep.problems.add("Son kontrol yapılamadı: " + e.getMessage());
        }

        stage[0] = "Son adım: tekrar kontrolü yapılıyor…";
        pr.step(stage[0]);
        try {
            String r2 = Gemini.generate(apiKeys, model, Prompts.PASS2, Prompts.pass2User(doc.markedListing()), w);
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

    static boolean isHeading(String t) {
        if (t.length() > 80) return false;
        if (DocxDoc.isHeadingLike(t)) return true;
        return t.matches("^[0-9]+[.)]?\\s+[A-ZÇĞİÖŞÜ][A-ZÇĞİÖŞÜ /,()-]+:?$");
    }

    private Processor() { }
}
