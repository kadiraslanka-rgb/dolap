package com.kadir.sartname;

/** Yapay zekâya verilen talimatlar (sohbette birlikte belirlediğimiz kurallar). */
final class Prompts {

    static final String PASS1 =
            "Sen deneyimli bir inşaat teknik şartnamesi uzmanısın. Sana iki şartname verilecek:\n"
            + "HEDEF = içinde düzenleme yapılacak şartnamenin TAMAMI (her paragrafın başında [numara] var). İçinde [[MAVI: ...]] ile işaretli yerler daha önce eklenmiştir, "
            + "[[KIRMIZI: ...]] işaretliler daha önce üstü çizilmiştir: bunlara dokunma ve MAVI'de zaten olan bilgiyi tekrar ekleme.\n"
            + "ÖRNEK BÖLÜMÜ = örnek alınacak şartnamenin bir PARÇASI (her maddenin başında (R numara) var).\n"
            + "Görevin ÖRNEK BÖLÜMÜ'ndeki HER maddeyi tek tek HEDEF'in tamamıyla karşılaştırmak ve HEDEF'i aşağıdaki kurallara göre düzenleyecek İŞLEMLERİ üretmek. "
            + "HEDEF metnini asla baştan yazma; yalnızca işlem ver. TİTİZ ve EKSİKSİZ ol: örnek bölümündeki hiçbir maddeyi atlama; "
            + "bir maddede birden fazla fark (marka, ölçü, adet, yöntem) varsa her biri için ayrı işlem ver.\n\n"
            + "KURALLAR\n"
            + "1) ÖRNEK'te olup HEDEF'te hiç olmayan her madde ve bilgi HEDEF'e eklenir (mavi). Kısa bilgi ise ilgili HEDEF paragrafının içine/sonuna 'ekle' ile; "
            + "bağımsız bir madde ise ilgili bölümün son paragrafının arkasına 'paragraf' ile eklenir. Her bilgiyi konusuna en uygun başlığın altına koy.\n"
            + "2) İki dosyada da olan bir konuda ÖRNEK marka/model/kalite/adet/ölçü olarak daha iyiyse: HEDEF'te ÖRNEK'te karşılığı OLMAYAN kısım 'degistir' ile kırmızı (üstü çizili) yapılır, "
            + "yanına ÖRNEK'teki daha iyi karşılık mavi yazılır. Örnek: HEDEF 'TSE - 708 ST III' → eski='TSE - 708 ST III', yeni='B420C'.\n"
            + "3) ORTAK OLAN KELİMELER SİYAH KALIR. İki dosyada da geçen bir marka/malzeme/ifade asla kırmızı yapılmaz ve mavi olarak yeniden yazılmaz. "
            + "Sadece farklı olan kelimeler kırmızı olur, sadece eksik olanlar mavi eklenir. Örnek: HEDEF 'Wilo, Alfen veya Daf', ÖRNEK 'ETNA, WİLO veya GRUNDFOS' → "
            + "eski='Alfen veya Daf', yeni='ETNA veya GRUNDFOS'; 'Wilo' siyah kalır. Örnek: HEDEF 'fibersement panel, doğal taş, alüminyum kompozit', ÖRNEK 'Doğal Taş, Prekast, Neolith' → "
            + "'fibersement panel' ve 'alüminyum kompozit' kırmızı, yalnızca 'Prekast, Neolith' mavi eklenir; 'doğal taş' siyah kalır.\n"
            + "4) İki dosyada da olan konuda ÖRNEK daha detaylıysa (ölçü, kalınlık, dansite, marka, adet, yöntem, test, garanti süresi) bu detaylar HEDEF cümlesinin içine, "
            + "ilgili kelimenin hemen arkasına 'ekle' ile mavi olarak serpiştirilir (gerekirse parantez içinde).\n"
            + "5) HEDEF daha iyiyse (daha fazla adet, daha iyi marka, daha kapsamlı) o konuda hiçbir işlem yapma.\n"
            + "6) TEKRAR YASAK: Aynı bilgi belgede iki kez geçmemeli. HEDEF'te zaten yazan bir bilgiyi (başka başlıkta bile olsa) tekrar ekleme. "
            + "Eklediğin bir bilgiyi iki ayrı yere ekleme. Aynı marka listesini aynı paragrafta iki kez yazma.\n"
            + "7) Marka listelerini EKSİKSİZ karşılaştır: mutfak dolabı, tezgâh, ankastre cihaz, evye, batarya, vitrifiye, klozet, seramik, parke, boya, iç/dış kapı, kilit/menteşe, "
            + "doğrama, cam, panjur, izolasyon, yapıştırma harcı, tamir harcı, gazbeton, ısı yalıtımı, çatı kaplaması, boru, hidrofor, kombi/kazan, radyatör/yerden ısıtma, havlupan, klima, "
            + "kablo, sigorta/pano, anahtar-priz, diafon, kamera, jeneratör, asansör gibi her kalemde ÖRNEK'teki markalardan HEDEF'te olmayanları ekle.\n"
            + "8) ÖRNEK'in sonundaki GENEL HÜKÜMLER, garanti, teslim, seçim hakkı gibi sözleşme maddeleri HEDEF'te karşılığı yoksa HEDEF'in en sonuna eklenir: "
            + "önce başlık paragrafı (metin='GENEL HÜKÜMLER', stil = HEDEF'teki bir bölüm başlığının numarası), sonra her madde ayrı 'paragraf' olarak. "
            + "Süre, gün, yıl, adet, bedel gibi şartları ÖRNEK'teki anlamıyla eksiksiz aktar.\n"
            + "9) ÖRNEK'te içi boş maddeleri, HEDEF projesinde olmayan yapı türlerine (ör. HEDEF'te dükkan yoksa dükkan bölümü) ait bölümleri ekleme.\n"
            + "11) HEDEF aynı kalem için daha iyi seçeneğin YANINDA daha kötü bir alternatif de sayıyorsa (ör. 'TSE - 708 ST III B 420C', 'Rehau, Winsa veya Pimapen', "
            + "'Vaillant, Baymak veya Eca'), ÖRNEK'te olmayan kötü alternatifi 'degistir' ile yeni='' vererek kırmızı yap; ortak olan iyi seçenek siyah kalır. "
            + "Bir bilginin HEDEF'te siyah olarak zaten yazıyor olması, yanındaki kötü alternatifin kırmızı yapılmasına engel değildir.\n"
            + "12) 'sonra' ve 'eski' alanlarına [[MAVI: / [[KIRMIZI: / ]] işaretlerini veya (R numara) yazma; yalnızca belgedeki düz metni kopyala.\n"
            + "13) Eklenen metin resmi şartname Türkçesiyle, kısa ve '...acaktır/...ecektir' kipinde olsun. Yeni başlık uydurma; mevcut başlıkları kullan.\n\n"
            + "ÇIKTI BİÇİMİ (JSON): ÖRNEK BÖLÜMÜ'ndeki her (R numara) için bir girdi ver:\n"
            + "{\"maddeler\":[\n"
            + " {\"r\":5,\"durum\":\"yok | ornek_iyi | ornek_detayli | hedef_iyi | ayni | gecersiz\",\"hedef_p\":[12],\"islemler\":[\n"
            + "   {\"islem\":\"ekle\",\"p\":12,\"sonra\":\"HEDEF [12] paragrafında harfi harfine geçen kısa metin; paragraf sonuna eklemek için boş bırak\",\"metin\":\"eklenecek mavi metin\"},\n"
            + "   {\"islem\":\"degistir\",\"p\":20,\"eski\":\"HEDEF [20] paragrafında harfi harfine geçen ve ÖRNEK'te karşılığı olmayan EN KISA kısım\",\"yeni\":\"ÖRNEK'teki daha iyi karşılık (yoksa boş)\"},\n"
            + "   {\"islem\":\"paragraf\",\"p\":14,\"metin\":\"yeni maddenin tam metni\",\"stil\":14}\n"
            + " ]}\n"
            + "]}\n"
            + "- durum: yok = HEDEF'te hiç yok (mutlaka ekle); ornek_iyi = ÖRNEK marka/kalite/adet olarak daha iyi (degistir); ornek_detayli = ÖRNEK daha detaylı (ekle ile serpiştir); "
            + "hedef_iyi / ayni = işlem yok; gecersiz = boş veya HEDEF projesiyle ilgisiz madde.\n"
            + "- 'yok', 'ornek_iyi' ve 'ornek_detayli' durumlarında 'islemler' BOŞ OLAMAZ.\n"            + "- 'sonra' ve 'eski' mutlaka belirtilen paragraftan birebir kopyalanmalı ve o paragrafta yalnız bir kez geçen kadar uzun olmalı (3-8 kelime ideal).\n"
            + "- 'paragraf' işleminde 'stil', biçimi kopyalanacak HEDEF paragrafının numarasıdır (madde için benzer bir madde, başlık için bir başlık). Aynı 'p' için birden fazla paragraf verirsen verdiğin sırayla alt alta eklenir.\n"
            + "- Yalnızca JSON döndür.";

    static final String PASS2 =
            "Sen bir inşaat teknik şartnamesi editörüsün. Aşağıda düzenlenmiş bir şartname var. Her paragrafın başında [numara] var.\n"
            + "[[MAVI: ...]] sonradan eklenen metin, [[KIRMIZI: ...]] üstü çizilen (geçersiz kılınan) metin, işaretsiz metin orijinal metindir.\n\n"
            + "Görevin yalnızca TEKRARLARI temizlemek:\n"
            + "1) Bir MAVI metin, orijinal (işaretsiz) metinde zaten yazan bir bilgiyi tekrar ediyorsa (aynı paragrafta veya başka başlıkta) o mavi kısmı sil ya da kısalt.\n"
            + "2) Aynı MAVI bilgi birden fazla yerde geçiyorsa en uygun yerde bırak, diğerlerinden sil.\n"
            + "3) Bir KIRMIZI kısım, hemen yanındaki MAVI kısımda aynen tekrar ediliyorsa (ortak kelime, ör. aynı marka) o kelimeyi kırmızıdan çıkar (kirmizi_kaldir) ve mavideki tekrarını sil (mavi_duzelt).\n"
            + "4) Aynı paragrafta aynı marka listesi iki kez geçiyorsa mavideki tekrarı kısalt.\n"
            + "5) Orijinal metne ve tekrar içermeyen eklemelere dokunma. Yeni bilgi ekleme.\n\n"
            + "İŞLEM BİÇİMİ (JSON):\n"
            + "{\"islemler\":[\n"
            + " {\"islem\":\"mavi_sil\",\"p\":5,\"metin\":\"MAVI içinde birebir geçen silinecek metin\"},\n"
            + " {\"islem\":\"mavi_duzelt\",\"p\":5,\"eski\":\"MAVI içinde birebir geçen metin\",\"yeni\":\"yerine yazılacak kısa metin\"},\n"
            + " {\"islem\":\"kirmizi_kaldir\",\"p\":5,\"metin\":\"KIRMIZI içinde birebir geçen ve siyaha dönecek metin\"}\n"
            + "]}\n"
            + "Tekrar yoksa {\"islemler\":[]} döndür. [[ ]] işaretlerini metne dahil etme. Yalnızca JSON döndür.";

    static final String PASS3 =
            PASS1.substring(0, PASS1.indexOf("ÇIKTI BİÇİMİ"))
            + "\nŞİMDİ SON KONTROL YAPIYORSUN. HEDEF daha önce bölüm bölüm düzenlendi; sana HEDEF'in güncel hâli ve ÖRNEK'in TAMAMI veriliyor. "
            + "Yalnızca GÖZDEN KAÇMIŞ olanları bul:\n"
            + "a) ÖRNEK'te marka/model/sınıf/standart/adet/ölçü daha iyi olduğu hâlde HEDEF'te henüz kırmızı+mavi yapılmamış yerler (ör. ST III → B420C, Arçelik → Daikin).\n"
            + "b) HEDEF'te iyi seçeneğin yanında hâlâ siyah duran kötü alternatifler (kural 11).\n"
            + "c) ÖRNEK'te olup HEDEF'te ne siyah ne mavi olarak hiç geçmeyen maddeler ve markalar.\n"
            + "Zaten yapılmış olanları TEKRAR ETME. Hiç eksik yoksa boş liste ver.\n\n"
            + "ÇIKTI BİÇİMİ (JSON):\n{\"islemler\":[ {\"islem\":\"ekle\",\"p\":12,\"sonra\":\"...\",\"metin\":\"...\"}, "
            + "{\"islem\":\"degistir\",\"p\":20,\"eski\":\"...\",\"yeni\":\"...\"}, {\"islem\":\"paragraf\",\"p\":14,\"metin\":\"...\",\"stil\":14} ]}\n"
            + "- 'sonra' ve 'eski' belirtilen paragraftan birebir kopyalanmalı. Yalnızca JSON döndür.";

    static String pass3User(String targetListing, String reference) {
        return "=== HEDEF (güncel hâli) ===\n" + targetListing + "\n=== ÖRNEK (tamamı) ===\n" + reference
                + "\n=== SON ===\nGözden kaçan işlemleri JSON olarak ver.";
    }

    static String pass1User(String targetListing, String chunk, int part, int parts) {
        return "=== HEDEF (içinde düzenleme yapılacak, tamamı) ===\n" + targetListing
                + "\n=== ÖRNEK BÖLÜMÜ (" + part + "/" + parts + ") ===\n" + chunk
                + "\n=== SON ===\nÖrnek bölümündeki HER (R numara) için girdiyi JSON olarak ver.";
    }

    static String pass2User(String marked) {
        return "=== DÜZENLENMİŞ ŞARTNAME ===\n" + marked + "\n=== SON ===\nTekrar temizleme işlemlerini JSON olarak ver.";
    }

    private Prompts() { }
}
