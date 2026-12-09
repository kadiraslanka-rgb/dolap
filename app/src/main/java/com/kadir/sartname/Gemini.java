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

    static final class Busy extends RuntimeException { Busy(String m) { super(m); } }
    static final class Quota extends RuntimeException { Quota(String m) { super(m); } }

    private static int keyIndex = 0;

    /**
     * Seçilen modeli ve anahtarı dener. Anahtarın kotası dolarsa sıradaki anahtara,
     * model meşgulse sıradaki ücretsiz modele geçer.
     */
    static String generate(List<String> keys, String model, String system, String user, Wait wait) throws Exception {
        if (keys.isEmpty()) throw new RuntimeException("API anahtarı girilmemiş");
        String[] all = {model, "gemini-2.5-flash", "gemini-3-flash-preview", "gemini-2.5-pro", "gemini-3.5-flash"};
        java.util.LinkedHashSet<String> models = new java.util.LinkedHashSet<>(java.util.Arrays.asList(all));
        String lastMsg = "Yapay zekâ sunucularına ulaşılamadı";
        for (int round = 0; round < 2; round++) {
            for (String m : models) {
                int tried = 0;
                while (tried < keys.size()) {
                    int k = keyIndex % keys.size();
                    try {
                        if (wait != null) wait.waiting(-1, m + (keys.size() > 1 ? "  ·  Anahtar " + (k + 1) + "/" + keys.size() : ""));
                        return generateOne(keys.get(k), m, system, user, wait);
                    } catch (Quota q) {
                        lastMsg = q.getMessage();
                        tried++;
                        keyIndex++;
                        if (wait != null && keys.size() > 1) wait.waiting(0, "Anahtar " + (k + 1) + " kotası doldu, sıradaki anahtara geçiliyor");
                    } catch (Busy b) {
                        lastMsg = b.getMessage();
                        if (wait != null) wait.waiting(0, m + " meşgul, başka modele geçiliyor");
                        break;
                    }
                }
            }
            if (round == 0) {
                if (wait != null) wait.waiting(60, "Tüm anahtar/modeller dolu, 1 dakika bekleniyor");
                Thread.sleep(60_000L);
            }
        }
        throw new RuntimeException(lastMsg + "\n\nTüm anahtarların kotası dolmuş olabilir. Ayarlar'dan yeni bir anahtar ekleyin veya daha sonra tekrar deneyin.");
    }

    private static String generateOne(String apiKey, String model, String system, String user, Wait wait) throws Exception {
        String body = "{"
                + "\"systemInstruction\":{\"parts\":[{\"text\":" + Json.quote(system) + "}]},"
                + "\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":" + Json.quote(user) + "}]}],"
                + "\"generationConfig\":{\"temperature\":0.2,\"maxOutputTokens\":65536,\"responseMimeType\":\"application/json\"}"
                + "}";
        String url = "https://generativelanguage.googleapis.com/v1beta/models/" + URLEncoder.encode(model, "UTF-8")
                + ":streamGenerateContent?alt=sse";
        int attempt = 0;
        while (true) {
            attempt++;
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(30_000);
            c.setReadTimeout(300_000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setRequestProperty("x-goog-api-key", apiKey.trim());
            int code;
            try {
                try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                code = c.getResponseCode();
            } catch (java.io.IOException io) {
                code = 599;
            }
            if (code == 200) {
                try {
                    return readStream(c.getInputStream());
                } catch (java.net.SocketTimeoutException te) {
                    code = 504;
                } finally {
                    c.disconnect();
                }
            }
            String resp = code == 599 ? "bağlantı hatası" : read(c.getErrorStream());
            c.disconnect();
            boolean busy = code == 500 || code == 502 || code == 503 || code == 504 || code == 599;
            if (code == 429) {
                boolean daily = resp.toLowerCase().contains("per day") || resp.toLowerCase().contains("perday");
                if (!daily && attempt < 2) {
                    if (wait != null) wait.waiting(30, "Dakikalık kota sınırı (429), bekleniyor");
                    Thread.sleep(30_000L);
                    continue;
                }
                throw new Quota(errorMessage(code, resp));
            }
            if (code == 400 && resp.toLowerCase().contains("api key")) throw new Quota(errorMessage(code, resp));
            if (busy && attempt < 2) {
                if (wait != null) wait.waiting(10, "Sunucu yoğun (" + code + "), tekrar deneniyor");
                Thread.sleep(10_000L);
                continue;
            }
            if (busy || code == 404) throw new Busy(errorMessage(code, resp));
            throw new RuntimeException(errorMessage(code, resp));
        }
    }

    /** SSE akışını okuyup düşünce olmayan metin parçalarını birleştirir. */
    private static String readStream(InputStream in) throws Exception {
        StringBuilder text = new StringBuilder();
        String finish = "";
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String js = line.substring(5).trim();
                if (js.isEmpty()) continue;
                Map<String, Object> m = Json.map(Json.parse(js));
                if (m.containsKey("error")) throw new RuntimeException(Json.str(Json.map(m.get("error")), "message"));
                for (Object co : Json.list(m.get("candidates"))) {
                    Map<String, Object> cand = Json.map(co);
                    if (cand.containsKey("finishReason")) finish = Json.str(cand, "finishReason");
                    for (Object p : Json.list(Json.map(cand.get("content")).get("parts"))) {
                        Map<String, Object> part = Json.map(p);
                        if (Json.bool(part, "thought")) continue;
                        text.append(Json.str(part, "text"));
                    }
                }
            }
        }
        if ("MAX_TOKENS".equals(finish))
            throw new RuntimeException("Yanıt çok uzun olduğu için kesildi. Ayarlardan Gemini 2.5 Pro seçip tekrar deneyin.");
        if (text.length() == 0) throw new Busy("Yapay zekâ boş yanıt döndürdü (" + finish + ")");
        return text.toString();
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
