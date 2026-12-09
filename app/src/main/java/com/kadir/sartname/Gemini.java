package com.kadir.sartname;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Google Gemini API (ücretsiz katman destekli) istemcisi. */
final class Gemini {

    interface Wait { void waiting(int seconds, String why); }

    static String generate(String apiKey, String model, String system, String user, Wait wait) throws Exception {
        String body = "{"
                + "\"systemInstruction\":{\"parts\":[{\"text\":" + Json.quote(system) + "}]},"
                + "\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":" + Json.quote(user) + "}]}],"
                + "\"generationConfig\":{\"temperature\":0.2,\"maxOutputTokens\":65536,\"responseMimeType\":\"application/json\"}"
                + "}";
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + URLEncoder.encode(model, "UTF-8")
                + ":generateContent";
        int attempt = 0;
        while (true) {
            attempt++;
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(30_000);
            c.setReadTimeout(600_000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", apiKey.trim());
            try (OutputStream o = c.getOutputStream()) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            String resp = read(code >= 400 ? c.getErrorStream() : c.getInputStream());
            c.disconnect();
            if (code == 200) return extractText(resp);
            boolean retry = code == 429 || code == 500 || code == 503 || code == 504;
            if (retry && attempt < 5) {
                int secs = code == 429 ? 40 : 15;
                if (wait != null) wait.waiting(secs, code == 429 ? "Ücretsiz kota sınırı, bekleniyor" : "Sunucu yoğun, tekrar deneniyor");
                Thread.sleep(secs * 1000L);
                continue;
            }
            throw new RuntimeException(errorMessage(code, resp));
        }
    }

    private static String extractText(String resp) {
        Map<String, Object> m = Json.map(Json.parse(resp));
        List<Object> cands = Json.list(m.get("candidates"));
        if (cands.isEmpty()) {
            Map<String, Object> fb = Json.map(m.get("promptFeedback"));
            throw new RuntimeException("Yapay zekâ yanıt vermedi" + (fb.isEmpty() ? "" : " (" + Json.str(fb, "blockReason") + ")"));
        }
        Map<String, Object> cand = Json.map(cands.get(0));
        StringBuilder b = new StringBuilder();
        for (Object p : Json.list(Json.map(cand.get("content")).get("parts"))) {
            Map<String, Object> part = Json.map(p);
            if (Json.bool(part, "thought")) continue;
            b.append(Json.str(part, "text"));
        }
        if (b.length() == 0) throw new RuntimeException("Yapay zekâ boş yanıt döndürdü (" + Json.str(cand, "finishReason") + ")");
        if ("MAX_TOKENS".equals(Json.str(cand, "finishReason")))
            throw new RuntimeException("Yanıt çok uzun olduğu için kesildi. Ayarlardan daha güçlü bir model seçip tekrar deneyin.");
        return b.toString();
    }

    private static String errorMessage(int code, String resp) {
        String msg = resp;
        try {
            msg = Json.str(Json.map(Json.map(Json.parse(resp)).get("error")), "message");
        } catch (Exception ignored) { }
        if (code == 400 && msg.toLowerCase().contains("api key")) return "API anahtarı geçersiz. Ayarlar'dan anahtarı kontrol edin.";
        if (code == 403) return "API anahtarının bu modele erişimi yok (403). " + msg;
        if (code == 404) return "Model bulunamadı (404). Ayarlar'dan başka model seçin. " + msg;
        if (code == 429) return "Ücretsiz kota doldu (429). Bir süre sonra tekrar deneyin veya başka model seçin.";
        return "Yapay zekâ hatası (" + code + "): " + msg;
    }

    private static String read(InputStream in) throws java.io.IOException {
        if (in == null) return "";
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        in.close();
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    private Gemini() { }
}
