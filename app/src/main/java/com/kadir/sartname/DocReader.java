package com.kadir.sartname;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Eski Word 97-2003 (.doc) dosyasından ana metni paragraf paragraf okur.
 * Dış kütüphane kullanmaz: OLE2 (Compound File) okuyucu + parça tablosu (piece table) çözücü.
 */
public final class DocReader {

    public static boolean isDoc(byte[] d) {
        return d.length > 8 && (d[0] & 0xFF) == 0xD0 && (d[1] & 0xFF) == 0xCF && (d[2] & 0xFF) == 0x11 && (d[3] & 0xFF) == 0xE0;
    }

    public static List<String> paragraphs(byte[] data) {
        Cfb cfb = new Cfb(data);
        byte[] wd = cfb.stream("WordDocument");
        if (wd == null) throw new IllegalArgumentException("Bu .doc dosyası okunamadı (WordDocument yok)");
        if (u16(wd, 0) != 0xA5EC) throw new IllegalArgumentException("Bu dosya Word 97-2003 biçiminde değil");
        int flags = u16(wd, 0x0A);
        if ((flags & 0x0100) != 0) throw new IllegalArgumentException("Şifreli .doc dosyası açılamaz");
        boolean table1 = (flags & 0x0200) != 0;
        byte[] tbl = cfb.stream(table1 ? "1Table" : "0Table");
        if (tbl == null) throw new IllegalArgumentException("Bu .doc dosyasının tablo akışı bulunamadı");

        int pos = 32;
        int csw = u16(wd, pos); pos += 2 + csw * 2;
        int cslw = u16(wd, pos); int rgLw = pos + 2; pos += 2 + cslw * 4;
        pos += 2; // cbRgFcLcb
        int rgFcLcb = pos;
        int ccpText = i32(wd, rgLw + 3 * 4);
        int fcClx = i32(wd, rgFcLcb + 33 * 8);
        int lcbClx = i32(wd, rgFcLcb + 33 * 8 + 4);
        if (lcbClx <= 0) throw new IllegalArgumentException("Bu .doc dosyasında metin tablosu yok");

        int p = fcClx;
        while (p < fcClx + lcbClx && (tbl[p] & 0xFF) == 1) {
            int cb = u16(tbl, p + 1);
            p += 3 + cb;
        }
        if ((tbl[p] & 0xFF) != 2) throw new IllegalArgumentException("Bu .doc dosyasının parça tablosu çözülemedi");
        int lcb = i32(tbl, p + 1);
        int plc = p + 5;
        int n = (lcb - 4) / 12;
        Charset cp1252 = Charset.forName("windows-1252");
        StringBuilder text = new StringBuilder();
        for (int k = 0; k < n; k++) {
            int cpS = i32(tbl, plc + k * 4);
            int cpE = i32(tbl, plc + (k + 1) * 4);
            if (cpS >= ccpText) break;
            if (cpE > ccpText) cpE = ccpText;
            int pcd = plc + (n + 1) * 4 + k * 8;
            int fc = i32(tbl, pcd + 2);
            int cnt = cpE - cpS;
            if (cnt <= 0) continue;
            if ((fc & 0x40000000) != 0) {
                int off = (fc & 0x3FFFFFFF) / 2;
                text.append(new String(wd, off, Math.min(cnt, wd.length - off), cp1252));
            } else {
                text.append(new String(wd, fc, Math.min(cnt * 2, wd.length - fc), StandardCharsets.UTF_16LE));
            }
        }
        return split(clean(text.toString()));
    }

    /** Alan kodlarını (\u0013 kod \u0014 sonuç \u0015) temizler, özel karakterleri düzeltir. */
    static String clean(String t) {
        StringBuilder b = new StringBuilder();
        // yığın: her alan için "kod kısmında mıyız"
        java.util.ArrayDeque<Boolean> st = new java.util.ArrayDeque<>();
        for (int k = 0; k < t.length(); k++) {
            char c = t.charAt(k);
            if (c == 0x13) { st.push(true); continue; }
            if (c == 0x14) { if (!st.isEmpty()) { st.pop(); st.push(false); } continue; }
            if (c == 0x15) { if (!st.isEmpty()) st.pop(); continue; }
            boolean inCode = false;
            for (Boolean x : st) if (x) { inCode = true; break; }
            if (inCode) continue;
            switch (c) {
                case 0x07: b.append('\r'); break;          // tablo hücre sonu
                case 0x0B: b.append(' '); break;           // satır sonu
                case 0x0C: b.append('\r'); break;          // sayfa/bölüm sonu
                case 0x1E: b.append('-'); break;           // bölünmez tire
                case 0x1F: break;                          // isteğe bağlı tire
                case 0x09: b.append('\t'); break;
                case 0x0D: b.append('\r'); break;
                default:
                    if (c >= 0x20 || c == '\t') b.append(c);
            }
        }
        return b.toString();
    }

    static List<String> split(String t) {
        List<String> out = new ArrayList<>();
        for (String s : t.split("\r", -1)) out.add(s.replace(' ', ' ').trim());
        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) out.remove(out.size() - 1);
        return out;
    }

    static int u16(byte[] b, int o) { return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8); }

    static int i32(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8) | ((b[o + 2] & 0xFF) << 16) | ((b[o + 3] & 0xFF) << 24);
    }

    /** Asgari OLE2 Compound File okuyucu. */
    static final class Cfb {
        final byte[] d;
        final int secSize;
        final int miniSize;
        final int cutoff;
        final int[] fat;
        int[] miniFat = new int[0];
        byte[] miniStream = new byte[0];
        final List<String> names = new ArrayList<>();
        final List<int[]> entries = new ArrayList<>(); // {type, start, size}

        Cfb(byte[] data) {
            d = data;
            if (!isDoc(d)) throw new IllegalArgumentException("Geçerli bir .doc dosyası değil");
            secSize = 1 << u16(d, 0x1E);
            miniSize = 1 << u16(d, 0x20);
            cutoff = i32(d, 0x38);
            int csectFat = i32(d, 0x2C);
            int dirStart = i32(d, 0x30);
            int miniFatStart = i32(d, 0x3C);
            int difStart = i32(d, 0x44);
            int csectDif = i32(d, 0x48);

            List<Integer> fatSecs = new ArrayList<>();
            for (int k = 0; k < 109 && fatSecs.size() < csectFat; k++) fatSecs.add(i32(d, 0x4C + k * 4));
            int dif = difStart;
            for (int k = 0; k < csectDif && dif >= 0 && fatSecs.size() < csectFat; k++) {
                int base = off(dif);
                int per = secSize / 4 - 1;
                for (int m = 0; m < per && fatSecs.size() < csectFat; m++) fatSecs.add(i32(d, base + m * 4));
                dif = i32(d, base + per * 4);
            }
            fat = new int[fatSecs.size() * (secSize / 4)];
            int idx = 0;
            for (int s : fatSecs) {
                int base = off(s);
                for (int m = 0; m < secSize / 4; m++) fat[idx++] = i32(d, base + m * 4);
            }

            byte[] dir = chain(dirStart, -1);
            for (int e = 0; e + 128 <= dir.length; e += 128) {
                int nl = u16(dir, e + 0x40);
                String name = nl >= 2 ? new String(dir, e, nl - 2, StandardCharsets.UTF_16LE) : "";
                int type = dir[e + 0x42] & 0xFF;
                int start = i32(dir, e + 0x74);
                int size = i32(dir, e + 0x78);
                names.add(name);
                entries.add(new int[]{type, start, size});
            }
            if (!entries.isEmpty() && entries.get(0)[0] == 5) {
                miniStream = chain(entries.get(0)[1], entries.get(0)[2]);
                if (miniFatStart >= 0) {
                    byte[] mf = chain(miniFatStart, -1);
                    miniFat = new int[mf.length / 4];
                    for (int k = 0; k < miniFat.length; k++) miniFat[k] = i32(mf, k * 4);
                }
            }
        }

        int off(int sec) { return (sec + 1) * secSize; }

        byte[] chain(int start, int size) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            int s = start, guard = 0;
            while (s >= 0 && s < fat.length && guard++ < 1_000_000) {
                int base = off(s);
                if (base + secSize > d.length) { o.write(d, base, Math.max(0, d.length - base)); break; }
                o.write(d, base, secSize);
                s = fat[s];
            }
            byte[] r = o.toByteArray();
            if (size >= 0 && size < r.length) r = java.util.Arrays.copyOf(r, size);
            return r;
        }

        byte[] miniChain(int start, int size) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            int s = start, guard = 0;
            while (s >= 0 && s < miniFat.length && guard++ < 1_000_000) {
                int base = s * miniSize;
                if (base + miniSize > miniStream.length) break;
                o.write(miniStream, base, miniSize);
                s = miniFat[s];
            }
            byte[] r = o.toByteArray();
            if (size < r.length) r = java.util.Arrays.copyOf(r, size);
            return r;
        }

        byte[] stream(String name) {
            for (int k = 0; k < names.size(); k++) {
                if (names.get(k).equals(name) && entries.get(k)[0] == 2) {
                    int[] e = entries.get(k);
                    return e[2] < cutoff ? miniChain(e[1], e[2]) : chain(e[1], e[2]);
                }
            }
            return null;
        }
    }
}
