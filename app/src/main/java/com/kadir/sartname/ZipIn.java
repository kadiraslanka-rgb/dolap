package com.kadir.sartname;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Inflater;

/**
 * Zip'i sondaki dizinden okur. ZipInputStream baştan sona akarak okuduğu için, WPS'in boyutunu yalnızca
 * dizine yazdığı sıkıştırılmamış resimlerde sessizce duruyor ve sonraki zorunlu parçalar kayboluyordu.
 */
final class ZipIn {
    static Map<String, byte[]> read(byte[] d) throws Exception {
        int end = -1;
        for (int i = d.length - 22; i >= 0 && i >= d.length - 22 - 65535; i--)
            if (DocReader.i32(d, i) == 0x06054b50) { end = i; break; }
        if (end < 0) throw new IllegalArgumentException("Word dosyası eksik veya bozuk (dizin bulunamadı)");
        int count = DocReader.u16(d, end + 10), p = DocReader.i32(d, end + 16);
        Map<String, byte[]> m = new LinkedHashMap<>();
        for (int k = 0; k < count; k++) {
            if (p < 0 || p + 46 > d.length || DocReader.i32(d, p) != 0x02014b50) throw new IllegalArgumentException("Word dosyası bozuk (dizin okunamadı)");
            int method = DocReader.u16(d, p + 10), crc = DocReader.i32(d, p + 16), cs = DocReader.i32(d, p + 20), us = DocReader.i32(d, p + 24);
            int nl = DocReader.u16(d, p + 28), next = p + 46 + nl + DocReader.u16(d, p + 30) + DocReader.u16(d, p + 32), lo = DocReader.i32(d, p + 42);
            String name = new String(d, p + 46, nl, StandardCharsets.UTF_8);
            p = next;
            if (name.endsWith("/")) continue;
            int at = lo + 30 + DocReader.u16(d, lo + 26) + DocReader.u16(d, lo + 28);
            if (cs < 0 || us < 0 || at + cs > d.length) throw new IllegalArgumentException("Word dosyası bozuk: " + name);
            byte[] o = new byte[us];
            if (method == 0) System.arraycopy(d, at, o, 0, us);
            else if (method == 8) {
                Inflater f = new Inflater(true);
                try {
                    f.setInput(d, at, cs);
                    int n = 0, r;
                    while (n < us && (r = f.inflate(o, n, us - n)) > 0) n += r;
                    if (n != us) throw new IllegalArgumentException("Word dosyası bozuk: " + name);
                } finally { f.end(); }
            } else throw new IllegalArgumentException("Desteklenmeyen sıkıştırma: " + name);
            CRC32 c = new CRC32();
            c.update(o);
            if ((int) c.getValue() != crc) throw new IllegalArgumentException("Word dosyası bozuk: " + name);
            m.put(name, o);
        }
        return m;
    }

    private ZipIn() { }
}
