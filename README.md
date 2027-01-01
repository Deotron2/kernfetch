# Kernfetch

**Your phone, as a terminal.** An Android app and home screen widgets that show live device state in a neofetch/btop style. No cloud, no account, no ads, no tracking.

![neofetch widget](app/src/main/res/drawable-nodpi/widget_onizleme_neofetch.png)
![btop widget](app/src/main/res/drawable-nodpi/widget_onizleme_btop.png)

- **Live pages:** device, CPU, network, storage, battery, display, temperature and sensors, with graphs
- **Built-in terminal:** hardware tests, `report`, `audit`, `du`, history and tab completion
- **Security audit:** lock screen, patch age, bootloader, root signs, encryption. It only reads and explains
- **Storage map:** treemap by app and category, without reading your files
- **Widgets:** overview, battery, storage, network, heat, or build your own from blocks
- **Private by design:** internet is used only by `ping` and `traceroute`, and is off by default

Android 8.0+ (minSdk 26). Kotlin and Jetpack Compose. English and Turkish.

Build: `./derle.sh` (needs JDK and the Android SDK). Tests: `./gradlew :app:testReleaseUnitTest`. See [PRIVACY.md](PRIVACY.md).

License: [GPL-3.0](LICENSE). Copyright (C) 2026-2027 A. Halim Özcan.

Fonts: VT323 and JetBrains Mono, both under the SIL Open Font License (`lisanslar/`).

---

# Türkçe

Telefonun anlık durumunu terminal görünümünde gösteren Android uygulaması ve ana ekran widget'ları. Bulut, hesap, reklam ve izleme yok; yalnızca telefonun kendi verisini gösterir.

## Uygulama

- Kolay ve Gelişmiş mod: Gelişmiş (varsayılan) tam uygulamadır, Kolay sade ana ekran — genel sonuç, 7 kontrol, hızlı kontrol, rapor paylaşma, widget ekleme, telefon ayrıntıları. Üstteki `[ advanced ]` / `[ easy ]` ile geçilir (Ayarlar → Görünüm'de de).
- Pano ve sayfalar: cihaz, sistem, işlemci, ağ, depolama, pil, ekran, sıcaklık, sensörler (sensör listesi, kamera optiği, GPU ve güvenlik özetleri ilgili sayfalarda).
- Linux açılışı gibi giriş ekranı (en fazla 1 saniye).
- Sistem sayfasında "Güvenlik ve kilit" bölümü (önyükleme doğrulaması, bootloader, root belirtileri, SELinux, şifreleme, yama yaşı); pil sayfasında sağlık yüzdesine göre pil değerlendirmesi.
- Sensör ayrıntı grafikleri: sensör satırına dokununca türe göre canlı grafik (eksen çizgileri, ışık için logaritmik ölçek, yakınlık basamağı, yön/eğim/yuvarlanma) ve min/ort/maks; uzun basınca kopyalama aynen sürer.
- Yazı tipi seçimi: VT323 (varsayılan), JetBrains Mono, sistem; Ayarlar → Görünüm'de. Widget'lara bir sonraki çizimde yansır.
- Parıltı seçeneği (Ayarlar, varsayılan kapalı): başlıklarda ve çerçevelerde statik yumuşak ışıma; widget'lara dokunmaz. Donanım klavyesi kısayolları: karşılama (N/Enter ileri, S/Esc atla), widget ayarı (S/Enter kaydet, Esc iptal), rapor penceresi (Ctrl+harf; etiket kutusuna yazmayı bozmasın). Etiketlerde kısayol harfi altı çizili.
- Temalar: Slate, Violet, Amber, Frost, Lilac, Dusk ve gizli Phosphor.
- Türkçe ve İngilizce; dil Ayarlar'dan seçilebilir. Ekran yenileme 1/2/5 sn.
- Güvenlik sekmesi ve `audit` komutu (`audit -v` ham değerleri de yazar): ekran kilidi, biyometrik sınıfı, yama yaşı, bootloader, olası root (sezgisel), hata ayıklama (tek başına normal; kilitsizle birleşince uyarı), erişilebilirlik, klavye, SMS uygulaması, kullanıcı sertifikası, özel DNS, şifreleme vb. Altında "bilmeye değer" kartları (telefonuna uyanlar üstte). Yalnızca okur ve uyarır, hiçbir ayarı değiştirmez; okunamayan "kontrol edilemedi" diye listelenir; ilgili sistem ayarını `[ open settings ]` açar. Rapora kısa özet eklenir.
- Depolama haritası (Depolama sekmesinin en üstündeki kart, `[ open map ]`) ve `du` komutu: hangi uygulama/kategori ne kadar yer kaplıyor, blok (treemap) ve büyükten küçüğe liste. Dosya gezgini değildir: dosyalarınızı okumaz/değiştirmez, yeni izin istemez; yalnızca `StorageStatsManager` boyutlarını gösterir. Diğer uygulamaların boyutu ve resim/video/ses toplamları isteğe bağlı kullanım erişimi ister; verilmezse yalnızca toplam, boş, kendi uygulamamız ve "sistem ve diğer" görünür. Sonuç 5 dk önbelleklenir.
- Uygulamalar sekmesi ve `apps` komutu: ana ekranda simgesi olan uygulamaların kaynağı (mağaza / mağaza dışı / sistem), verilmiş riskli izinleri ve basit bir risk puanı; filtre ve sıralama. Yalnızca okur, hiçbir uygulamayı kapatmaz/silmez; `[ app settings ]` sistemin ayar sayfasını açar. `QUERY_ALL_PACKAGES` kullanılmaz: yalnızca ana ekranda simgesi olan uygulamalar görünür. Boyutlar kullanım erişimi varsa gösterilir. "Mağaza dışı" zararlı demek değildir; "yüksek" yalnızca "dikkatle bak" demektir.
- Ayarlar: sıcaklık birimi (°C/°F), sekmeleri gösterme/gizleme ve sıralama. Satıra uzun basınca "etiket: değer" kopyalanır; sayfadaki "paylaş" düğmesi sayfayı düz metin rapor olarak paylaşır. "cd paleti": başlıktaki prompta dokununca sayfa adı ya da açıklamasıyla arayıp herhangi bir sayfaya atlanır.

## Widget'lar

- 15 widget: Temizleyici (4x1: `[ RAM ]` arka plan uygulamalarını kapatır, `[ DISK ]` kendi önbelleğimizi siler ve sistem önbellek penceresini açar; sonuç ölçülen değerdir), Kern (4x4: saat, telefon kartı, 24 saatlik pil sıcaklığı grafiği), kernfetch, monitor, Cihaz kartı, Terminal,
  Özet (4x1), Saat ve özet, RAM, Depolama, Pil, Ağ hızı, Pil sağlığı, Isı (2x1) ve Kendin kur (4x2). Seçici önizlemeleri `res/drawable-nodpi/widget_onizleme_*.png` (tasarım değişirse yeniden üret: `WidgetResimTest.onizlemeUret` yorumundaki komut).
- Her widget kopyasında dokununca eylem: yenile, uygulamayı aç, sekme aç, fener, RAM temizle (Temizleyici hariç).
- Uygulamadaki widget galerisi gerçek boyutta önizleme gösterir ve widget'ı ana ekrana ekler.
- Kendin kur: 1-6 blok (RAM, depolama, pil, CPU, ısı, ağ, pil sağlığı, saat, cihaz); ayar ekranında ekle/çıkar, sürükle ya da ▲▼ ile sırala. Düzen `layoutBlocks`, katalog `Blocks.kt`, kopya başına liste `WidgetBlocks` (`widget_bloklar`). Geliştirici notu: yeni blok = `Blocks.ALL`'a bir satır; çizimi `Widgets.miniPanel` ya da `*In(c, s, l, t, r, b)` işlevleriyle yap.
- Her widget kopyasına ayrı tema, yazı tipi ve saydamlık (eklerken ve sonradan; Kern liste widget'ı hariç).
- Arka plan ölçümü 15/30/60 dakikada bir (Ayarlar), yalnızca ana ekranda en az bir widget varken çalışır. Widget'a dokununca hemen yenilenir.

## Terminal

- Her ana sayfada sağ altta siyah "terminal" düğmesi; komutlar için `help`.
- Not ve yapılacaklar, tema ve `export PS1`, gizli komutlar ve başarımlar.
- Komut geçmişi (↑/↓), TAB ile tamamlama, tuş satırı (TAB ↑ ↓ - ^C), iki parmakla yazı boyutu, uzun basıp kopyalama.
- Gizli komutlar: `moo`, `quote`, `choo`, `rain`.
- Test sekmesi: donanım testlerini (`test <ad>`, `test all`) listeler; dokununca terminalde çalıştırır.
- Şarj soketi, SIM, NFC, kulaklık, kamera ve mikrofon testleri — mikrofon/kamera için uygulama izin istemez, sistem uygulamasını açar.
- Hoparlör sol-sağ, Wi-Fi ve sinyal testleri; IMEI için çevirici kısayolu (`imei`, *#06#).
- Telefon kontrol raporu (`report`): test sonuçları, pil ve güvenlik durumu tek rapor; paylaşılabilir. Kalıcı rapor geçmişi, etiket ve PDF paylaşma (`report save <etiket>`, `reports`, Test sekmesinde `history`).
- Termal stres testi (`test stress`): ağır CPU yükünde kısılma ölçümü, canlı frekans grafiği ve işlemci sıcaklığı; `test all` çalıştırmaz.
- Yenileme hızı testi (`test refresh`): en yüksek modu ister, gerçek Hz'i ölçer.
- `ping` ve `traceroute` (Ağ araçları açıksa).

## Gizlilik

- İnternet izni yalnızca terminaldeki `ping` ve `traceroute` içindir. Ayarlar'daki "Ağ araçları" varsayılan olarak kapalıdır;
  kapalıyken uygulama hiçbir yere bağlanmaz.
- Gizlilik ekranı her izni nedeniyle listeler ve Android'in bu uygulama için saydığı trafiği gösterir.
- Hesap, reklam ya da istatistik toplama yok.

## Derleme

```bash
./derle.sh
```

`versions/` klasöründe: `Kernfetch-<sürüm>.aab` Play Console'a yüklenir, `Kernfetch-<sürüm>.apk` telefonda denemek içindir.
İlk çalıştırmada Play **yükleme anahtarı** oluşur (`yukleme-anahtari.jks`, `imza.properties`); git'e girmez, yedekle.
Play App Signing açık olduğu için yükleme anahtarı kaybolursa Play Console'dan sıfırlatılabilir.

Testler: `./gradlew :app:testReleaseUnitTest` (widget resimleri `app/build/widget-resimleri/` altına çizilir).
Waydroid oturumu açıksa `derle.sh` APK'yı oraya da kurar; elle kurmak için `./waydroid.sh [sürüm]`.
