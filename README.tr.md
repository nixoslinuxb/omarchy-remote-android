# Omarchy Remote (Android)

[Omarchy](https://omarchy.org) çalışan bir bilgisayar için, `yhcramo.remote` bar
eklentisiyle birlikte çalışan bir medya kumandası. Bilgisayarda gösterilen QR
kodunu tarayın; telefon orada çalan her şeyin kumandasına dönüşür.

Yalnızca Android 16 (API 36); Kotlin ve Jetpack Compose ile yazılmıştır.

[English](README.md)

## Testler

```bash
./gradlew :app:testDebugUnitTest
```

JVM birim testleri istek hatası eşlemesini (servis yeniden başlarken oluşan TLS
hatası sertifika değişikliği sayılıp eşleşmeyi silmemeli), eski bilgisayarlar
için izin kapılarını ve bar sayfası yardımcılarını (halka ses matematiği, hava
simgeleri, biçimlendirme) kapsar. GitHub Actions her push'ta testleri çalıştırır
ve hata ayıklama APK'sı üretir (`.github/workflows/ci.yml`).

## İzinler ve onaylar

Telefonun komut çalıştırabilen ya da bilgisayarı değiştirebilen işlemleri
**bilgisayarda** verilen bir yetkidir (`omarchy-remote perms <telefon> allow
terminal`); telefon bilgisayarın cevabını terminal sayfasında ve bir eylem
reddedildiğinde bildirimlerde gösterir. Eşleşmeyi kaldırma, sistem güncellemesi
başlatma ve bir Bluetooth cihazını unutma işlemleri telefondan önce onay ister.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="19%" alt="Dokunmatik yüzey sayfası" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="19%" alt="Omarchy tuş atamalarından kısayollar" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="19%" alt="Tarayıcı kısayolları" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="19%" alt="Terminal sayfası" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="19%" alt="Telefon klavyesi açık dokunmatik yüzey" />
</p>

Dokunmatik yüzey, Omarchy tuş atamaları listesi, tarayıcı kısayolları, terminal
sayfası ve telefon klavyesi açık dokunmatik yüzey.

## Telefonda bar widget'ları

Kumanda sayfasındaki **Bar** düğmesi (ızgara simgesi), bilgisayarın Omarchy
barında duran widget'ları telefonun kendi sayfaları olarak açar: her satırda tek
bir SVG simge, widget'ın adı ve canlı bir özet bulunan cam bir liste; bir satıra
dokununca o widget'ın animasyonlu sayfası açılır:

- **Hava durumu** — konum, animasyonlu durum simgesi, sıcaklık, hissedilen,
  nem, rüzgar, sonraki 24 saat ve 7 günlük aralık grafiği (bilgisayar üzerinden
  Open-Meteo).
- **Sistem** — CPU / GPU / RAM / disk için animasyonlu halkalar, sıcaklıklar ve
  makine bilgileri (çalışma süresi, çekirdekler); iki saniyede bir yenilenir.
- **Dünya saatleri** — barın Dünya saatleri widget'ındaki her şehir; canlı
  saniyeler, gece/gündüz simgesi ve telefonun saatinden farkı.
- **Saat** — saniye halkası ve çentikleri olan büyük bir saat.
- **Çalışma alanları** — üstte numaralı sekmeler (1, 2, 3, 4 …) olarak çalışma
  alanları (numaraya dokununca bilgisayar o alana geçer); altta açık
  uygulamalar simge kutucukları olarak. Bir uygulama kutucuğunu basılı tutup bir
  çalışma alanı numarasına bırakınca o pencere o alana taşınır.
- **Ses** — varsayılan çıkış için ses halkası, sürgü, sustur ve adım düğmeleri;
  çıkışın adıyla.
- **Ağ** — IP, indirme/yükleme hızları ve ağ geçidine ping ile kablolu/kablosuz
  özet; kayıtlı kablolu ve kablosuz bağlantılar (dokununca etkinleşir); bağlı
  cihazlar; Wi-Fi radyo anahtarı ve yakındaki Wi-Fi ağları (dokununca katılır;
  şifreli olanlar parola ister).
- **Bluetooth** — radyo aç/kapa ve eşleşmiş cihazlar (bağlan/bağlantıyı kes).
- **Ses** — büyük bir halka ses kontrolüdür (yay boyunca sürükleyin); halkanın
  içindeki simge susturur / susturmayı kaldırır; alttaki çıkış cihazları
  varsayılan çıkışı değiştirir.
- **Çalışma alanları** — ayrıca önceki / sonraki çalışma alanı düğmeleri.
- **Güncellemeler** — bilgisayarda bir terminalde `omarchy-update` başlat ya da
  yeniden denetle.
- **Monitörler** — parlaklık sürgüsü, ölçek çipleri, yenileme hızı çipleri ve
  tek bir masaüstü yazı boyutu sürgüsü (shell, GTK uygulamaları ve terminaller).
- **Ajanlar** — Omarchy'nin topladığı yapay zeka ajanı kullanımı: hazır
  ajanlar, bugünün istem ve token sayıları, sıfırlanma zamanlı hız sınırı
  çubukları, en çok kullanılan modeller ve 7 günlük etkinlik şeridi.
- **Güç** — pil ve güç profili çipleri (Güç tasarrufu / Dengeli / Performans).
- **Monitörler** — ayrıca döndürme çipleri (0° / 90° / 180° / 270°).
- **Bluetooth** — ayrıca yakındaki cihazları tarar ve yeni cihazları eşleştirir.
- **Hava durumu** — °C / °F anahtarı ve konum alanı (şehir adı bilgisayarın Hava
  durumu widget'ına kaydedilir).
- **Ses** — ayrıca giriş cihazlarını (mikrofonlar) listeler, varsayılan kaynağı
  seçmenizi sağlar.
- **Sistem** — ayrıca CPU'ya göre en çok kullanan süreçleri gösterir.
- **Uygulamalar (omarchy.menu)** — bilgisayarın uygulamaları yalnız simgeli
  ızgara olarak (her uygulamanın kendi simgesi, üstte arama alanı); simgeye
  dokununca uygulama bilgisayarda açılır.
- **Göstergeler, Tepsi, Shure MV7+** — barın durum göstergeleri, tepsi öğeleri
  ve mikrofon paneli için salt okunur sayfalar.
- **Güç, Klavye düzeni** — güç profili / pil, etkin klavye düzeni.

Sayfalar açıkken yalnız kendi verisini sorgular; liste görünürken yenilenir.
Veriler bilgisayardaki eklentiden gelir (`GET /api/bar`, `GET /api/bar/<id>`,
`POST /api/bar/<id>/action`), bu yüzden eklenti 1.4.38 veya daha yeni olmalıdır.

## Ayna düzeltmeleri (1.1.39)

- Telefon, bilgisayarın görüşü kendi durumuyla farklı olduğunda erişilebilirlik/kontrol
  durumunu yeniden bildirir; böylece kontrol servis yeniden başlamasından sonra da
  yaşar.
- Ayna kaynak değişiklikleri yoklama döngüsüyle yürütülür; uygulama arka plandayken
  de ekran ile kamera arasında geçiş çalışır.
- Kamera aynası kodlayıcının giriş yüzeyini kullanır (`start()` öncesinde
  oluşturulur); YUV yedeği somut bir renk biçimi seçer ve uygun düzeni besler.
- Ekran yakalama uzun kenarda 1600 px ile sınırlanır; böylece kodlayıcı istenen
  kare hızını korur.

## Kamera yönü ve kaynak geçişi (1.1.40)

Kamera başlığı sensör yönünü (rotation) ve aynalama bayrağını taşır; bilgisayar
kamera görüntüsünü dik gösterir. Ayna penceresi etkin kaynağa göre boyutlanır;
Kamera -> Ekran geçişi büyük kare bir pencere yerine telefonun dikey biçimini
korur.

## Ayna hızlı girdi, kamera çevirme, uyarlanabilir kalite (1.1.42)

- **Hızlı girdi**: `MirrorFastInput`, isteğe bağlı sanal HID yardımcısına
  (`tools/uhid/UhidServer.java`, `tools/uhid/omarchy-uhid.dex` olarak derlenir)
  127.0.0.1 üzerinden tek kullanımlık bir token ile bağlanır ve göreli fare
  hareketi, düğmeler, tekerlek ve HID tuşlarını iletir. Erişilebilirlik hâlâ
  yedektir.
- **Kamera çevirme**: kamera aynası girdi akışını dinler ve arka ile ön kamera
  arasında geçiş yapar; başlığın yeni yön/aynalama bayraklarını taşıması için
  kodlayıcıyı yeniden kurar.
- **Uyarlanabilir kalite** (`MirrorQualityLadder`, birim testli): 10 sn içinde
  üç kuyruk taşması fps/bitrate'i üçte bir düşürür ve kodlayıcı/yükleme yeniden
  başlar; 30 sn sakinlik istenen tavana geri çıkarır.
- **Kodek seçimi**: bilgisayarın istediği `auto`/`hevc`/`h264`/`av1`.

## Ayna toparlanması (1.1.41)

Sınırlı çerçeve kuyruğu kodlayıcıyı asla bloklamaz; bir keyframe beklerken
donanım kodlayıcı senkron kare isteğini yok sayarsa kodlayıcı 2,5 sn sonra
yeniden kurulur ve görüntü devam eder. Her yükleme başlangıcı eski kareleri
atar ve bir IDR ister.

## Ayna gecikmesi

Telefon tarafındaki ayna, kodlayıcıyı asla bloklamayan sınırlı bir
`MirrorFrameQueue` kullanır; taşma birikimi atar ve istenen keyframe'den devam
eder. `FEATURE_LowLatency` ilan eden donanım kodlayıcılar tercih edilir ve
çalışma hızı/gecikme ipuçları verilir; izleyicinin keyframe istekleri akış
başında ve kod çözücü hatalarından sonra karşılanır. Ayna penceresi bir fps ve
girdi-görüntü gecikmesi HUD'u gösterir.

## Tasarım

- **Uygulama simgesi**: Omarchy'nin kendi kare işareti, kurulu
  `/usr/share/icons/hicolor/256x256/apps/omarchy.png` varlığından alınıp vektöre
  çizilir ve `#101315` uyarlanabilir simge arka planında Omarchy yeşiline
  (`#9ECE6A`) boyanır. Eski PNG mipmap'ler aynı varlıktan üretilir.
- **Açılış ekranı**: sistem açılış ekranı ve uygulama içi açılış ekranı aynı
  işareti gösterir (`assets/omarchy-mark.svg`), ilk gördüğünüz şey Omarchy olur.
- **Sıvı cam**: yarı saydam, ince kenarlıklı cam yüzeylerin altında bulanık renk
  arka planı. Düz gri kartlar yok.
- **Yalnız simgeli kontroller**: her dokunulabilir kontrol cam bir kapsülde tek
  bir modern SVG simgedir. Hiçbir yerde metin düğmesi yoktur.
- **SVG varlıkları**: `assets/icons/*.svg`, Coil ile çözülür ve çizim anında
  renklendirilir.

## Özellikler

- Oynat / duraklat, sonraki, önceki ve geçen / toplam süreli bir **sarma sürgüsü**
- Kapak resmi, başlık ve oynat/duraklat içeren **dinamik ada** hapı; dokununca
  önceki/sonraki kontrolleri açılır
- **Sarma çubuğu**, oynatıcı sarabilirse görünür (bazı oynatıcılar süreyi yalnız
  duraklatılmışken yayınlar); başparmağı bıraktığınızda o saniye istenir ve
  oynatıcı vardığını bildirene kadar başparmak orada kalır
- Kilit ekranı ve bildirim gölgesi medya kontrolleri (MediaSession), **sarma
  çubuğu** dahil: oturum `ACTION_SEEK_TO` duyurur, sistem çubuğunu sürüklemek
  bilgisayardaki oynatıcıyı sarar
- **Kapak resmi üzerinde kaydırma**: basılı tut, sağa sürükle önceki parça, sola
  sürükle sonraki
- Ses sürgüsü; adım atmak için ses simgelerine dokunun, **susturmak için birini
  uzun basın**
- **Oynatıcı seçici**: birkaç oynatıcı veya tarayıcı sekmesi medya yayınlıyorsa
  kumandanın hangisini süreceğini seçin
- **Ekran aynası**: bilgisayarın ayna penceresi açılınca telefon sistemin ekran
  yakalama iznini bir kez ister ve kendi ekranını eşleşmiş bağlantı üzerinden
  yayınlar; bilgisayar gösterir ve üzerine dokunabilir, uzun basabilir, kaydırabilir,
  çift dokunabilir ve yazabilir; sağ tık Geri, orta tık Ana ekran. Yön tuşları,
  Home/End, Page Up/Down, Tab, ileri Delete ve Ctrl+C/X/V/A odaklı alanda işler;
  alan dışında yön tuşları kaydırır. **Ekran kapalı** (pencerede Ctrl+O) ayna
  bilgisayarda sürerken telefonun ekran panelini karartır. Ayna açıkken pano iki
  yönde eşitlenir (hassas işaretli klipler atlanır). USB kablo, adb veya scrcpy
  yoktur. Kontrol, uygulamanın açmayı önerdiği erişilebilirlik servisine ihtiyaç
  duyar; o olmadan ayna yalnız izlenir. Telefonun bildiriminden durdurmak
  bilgisayardaki pencereyi kapatır.
- **Mesajlaşma bildirimleri**: telefondan iletilir, yanıtla ve okundu işaretle
  eylemleriyle. İletilen kart `canReply`/`canRead` taşır; bilgisayar yalnız
  bildirimin gerçekten desteklediği eylemleri sunar (takvim hatırlatıcısı ikisini
  de sunmaz). WhatsApp/Telegram metnini doğrudan verir; özel düzen çizen
  uygulamalar (LineageOS Mesajlar) `READ_SMS` ile SMS gelen kutusundan okunur ve
  "Okundu işaretle" uygulamanın kendi okundu eylemini tetikler.
- **Dokunmatik yüzey sayfası**: fare simgesi bir yüzey açar; sürüklemek
  bilgisayarın imlecini birebir hareket ettirir, sol / orta / sağ tık düğmeleri
  vardır. **Kaydırma**: yüzeyde bir parmağı basılı tutup ikinci parmağı yukarı
  veya aşağı sürükleyin.
- **Dokunmatik yüzey sayfasında klavye**: sağ üstteki klavye simgesi telefon
  klavyesini açar ve bilgisayarın odaklı penceresine yazar; kapatmak için tekrar
  dokunun. Backspace ve Return gerçek tuş olarak gönderilir.
- **Kısayollar sayfası**: dokunmatik yüzeydeki ⌘ simgesi tüm Omarchy tuş
  atamalarını arama kutusuyla listeler; bir satıra dokunmak o kombinasyonu
  bilgisayarda çalıştırır. Sağ üstteki küre simgesi yaygın uygulama içi
  kısayollara geçer (Ctrl+W, Ctrl+Tab, Ctrl+Shift+Tab, Ctrl+L, …); bunlar odaklı
  pencereye gerçek tuş basışı olarak gönderilir.
- **Terminal sayfası**: terminal simgesi yazdığınız satırı gösterir ve Enter ile
  gönderir; bilgisayar bir terminal penceresi açıp çalıştırır, böylece sudo
  parolasını orada sorar.
- Sistem geri hareketi (veya ‹ oku) önceki ekrana döner.
- Uygulama eşleşmeyi uygulama yeniden başlamasında, ekran kilidinde ve geçici ağ
  kaybında korur. Yalnızca bilgisayar servisi gerçekten durdurduğunda (bağlantı
  reddi, `/health` yoklamasıyla doğrulanır), bilgisayar yeniden başladığında
  (sertifika değişti) veya elle eşleşmeyi kaldırdığınızda QR ekranına döner.
- Yalnız QR ile eşleştirme; elle bağlantı girişi yoktur. Kod tek kullanımlık bir
  anahtar taşır; uygulama bunu kendi token'ıyla değişir — böylece birden çok
  telefon tek bilgisayara eşleşir, her birinin kendi panosu, dosyaları ve
  mesajları olur.
- **Oyun ikinci ekranı**: bilgisayarda tam ekran bir oyun başlayınca (Steam,
  Epic/Heroic veya yerel tam ekran oyun) telefon kendiliğinden ikinci ekrana
  geçer: canlı **FPS**, **CPU / GPU / RAM / disk** kullanımı ve sıcaklıklar
  özgün SVG simgeli sıvı cam kartlarda, ve bilgisayarın ses sürgüsü (ses simgeleri
  uzun basınca susturur). Oyundan çıkınca kumanda sayfasına dönülür; kapatma
  simgesi oyun bitene kadar panoyu gizler. FPS için bilgisayarda rusthud gerekir
  (eklentinin yardımcı kurulumuyla kurulur; eklenti README'sine bakın).
- **Çalarken canlı video**: medya sayfası açıkken ve bir şey çalarken kapak alanı
  bilgisayardaki **oynatıcı penceresinin canlı videosuna** döner. Bilgisayar
  pencereyi `gpu-screen-recorder` ile yakalar, H.264 + AAC'ye çevirir; telefon
  doğrudan bir SurfaceView'a çözer (donanım H.264 kod çözücü, ses için AudioTrack).
  Bilgisayarın kullanıcısı isteği onaylayana kadar hiçbir şey yakalanmaz: medya
  sayfası bilgisayarın barında Allow'a basılana kadar (veya `omarchy-remote
  live-allow` çalıştırılana kadar) "Waiting for approval" gösterir, ret kapak
  resmine döner. Onaylı pencere bilgisayarda tam ekrana geçince yakalama yeni
  boyutta yeniden başlar ve telefon videosu sürer; pencere gizlenir veya
  örtülürse yayın duraklar ("Live view paused") ve görünür olunca devam eder.
  Canlı görüntünün sağ alt köşesindeki tam ekran simgesi videoyu yatay tam ekran
  açar; oynarken kendi üzerinde sönen ve dokununca dönen sıvı cam kontrol katmanı
  vardır (çıkış, başlık, sarma çubuğu, önceki / oynat-duraklat / sonraki, ses).
  Birden çok telefon aynı anda izleyebilir — her biri aynı canlı yayını paralel
  alır. Ses telefonda yalnız kulaklık (kablolu, Bluetooth veya USB) bağlıyken
  çalar: kulaklık yoksa telefon sessiz kalır, çıkarılınca ses hemen durur. Medya
  sayfasından çıkmak veya uygulamayı arka plana atmak yayını bitirir; oynatıcı
  penceresi bilgisayarda görünmüyorsa sayfa kapak resmini göstermeye devam eder.
- Kapak resmi, başlık, sanatçı, albüm, canlı çalma durumu
- **Bilgisayardan telefon dosyalarına göz atma**: bilgisayar bir telefonun
  dosyalarını açtığında (Telefon Dosyaları penceresi veya bağlı `~/Phones/<telefon>`
  klasörü), Android'in **tüm dosyalara erişim** izni gerekir; uygulama düğmesi
  sistem ekranını açan bir **Telefon dosyalarını paylaş** kartı gösterir (ve izin
  verilmeden önce bilgisayar istediğinde bir bildirim söyler). Bilgisayar sonra
  telefonun paylaşılan depolamasını listeler, dosyaları veya tüm klasörleri kendine
  kopyalar; bilgisayardan dosya ve klasörleri görüntülediği klasöre kopyalayabilir
  (ve orada öğe oluşturabilir, yeniden adlandırabilir veya silebilir). Kopyalar
  gizli bir geçici dosyayla yerine taşınır; bu yolları yalnız eşleşmiş bilgisayar
  kullanabilir. Erişim yalnız eşleşmiş TLS bağlantısı üzerindendir ve Android
  ayarlarından her zaman kapatılabilir.
- **Kilitle ve sunum**: **sunum** düğmesi bilgisayarı kilitlemek, sunum modunu
  başlatmak, slayt ilerletmek (önceki / sonraki), bilgisayarın ekranını
  karartmak veya fareyi izleyen bir lazer işaretçi göstermek için bir sayfa açar.
- **Bilgisayardan bildirimler**: son masaüstü bildirimleri kumanda sayfasında
  **BİLGİSAYAR** altında, en yeni önce olmak üzere kapatma düğmeli görünür.
  Gelen aramalar telefonun kendi Yanıtla / Reddet düğmeleriyle bilgisayara
  iletilir; böylece arama bardan yanıtlanabilir.
- **Anında oyun klipleri**: ikinci ekran oyun çalışırken bir klip düğmesi
  gösterir; son 30 saniyeyi bilgisayarın `~/Videos/Game Clips` klasörüne kaydeder
  (bilgisayarda `gpu-screen-recorder` gerekir). Sonuç ikinci ekranın altında cam
  bir bildirim olarak çıkar ("Clip saved: Replay_….mp4") ve klip yazılırken düğme
  kaydediliyor simgesiyle devre dışı kalır; böylece yanlışlıkla çift dokunma altı
  saniyelik bir artık kaydetmez. FPS kartı son ~90 saniyenin grafiğini çizer.
- **Devam ettirilebilir aktarımlar**: bilgisayardan gönderilen bir dosya bağlantı
  kopunca baştan başlamak yerine ulaştığı bayttan devam eder ve ilerlemeyi gösteren
  "duraklatıldı — yeniden deneniyor" bildirimiyle kendiliğinden yeniden dener.
- **Ekran görüntüleri**: kumanda sayfasındaki ekran görüntüsü düğmesi (ve oyun
  ikinci ekranında klip düğmesinin yanında) bilgisayardan ekranını yakalamasını
  ister. Resim orada `~/Pictures/Screenshots/` altına kaydedilir ve telefona
  `Downloads/OmarchyRemote/` içinde "File received" bildirimiyle ulaşır; telefon
  "Screenshot saved: …" gösterir.
- **Pano gönder**: tek dokunuş telefon panosunu bilgisayara kopyalar. Başka bir
  telefon bağlıysa küçük bir sayfa önce hedefi sorar: bilgisayar mı, bağlı
  telefonlardan biri mi. Başka bir telefona gönderilen bir tekliftir, alıcı kabul
  etmelidir.
- **Pano al**: barın yapıştır simgesine basıldığında bir sonraki yoklama
  bilgisayarın panosunu bu telefona koyar (kısa bir bildirimle). Başka bir
  telefondan paylaşılan pano, gönderenin adını taşıyan ve kabul / reddet
  düğmeleri olan bir kart olarak görünür; metin ancak kabul edilince bu telefonun
  panosuna düşer.
- **Başka telefondan dosya al**: başka bir telefonun paylaştığı dosyalar aynı
  alındı bildirimiyle `Downloads/OmarchyRemote/` içine gelir. Telefon-telefon
  aktarımları sınırlıdır (dosya başına 1 GiB, telefon başına 2 GiB / 200 dosya
  kuyruk)
- **Klasör gönder**: klasör düğmesi sistem klasör seçicisini açar; göndermeden
  önce bir klasör birkaç kez eklenebilir, böylece birden çok klasör tek partide
  gider. Klasör ağacı bilgisayarda (`~/Documents/omarchy-remote/<klasör>/...`) ve
  başka bir telefonda (`Downloads/OmarchyRemote/<klasör>/...`) korunur.
  Bilgisayardan alınan klasör dosyaları aynı yapıyı korur.
- **Doğrudan telefon-telefon (P2P)**: başka bir telefon gönderme sayfasındaki
  satırında şimşek simgesi gösteriyorsa pano, dosyalar ve klasörler bilgisayar
  üzerinden değil, telefonun kendisindeki pinli TLS dinleyicisi üzerinden doğrudan
  o telefona gider. Bilgisayar yalnız iki telefonu tanıştırır; doğrudan yol
  başarısız olursa paylaşım bilgisayar aktarımına döner. Pano paylaşımları yine
  alıcının kabul kartını bekler.
- **Pil ve Telefonu bul**: telefon pilini bildirir, bilgisayarın barı bunu
  gösterebilir; bilgisayar (barın zil düğmesi veya `omarchy-remote ring`) bulmayı
  istediğinde en fazla bir dakika çalar / titreşir, bildirimde Durdur eylemi
  vardır.
- **Bilgisayardan alırken klasör yapısı**: bilgisayardaki bir klasörden
  kuyruğa alınan dosyalar `Downloads/OmarchyRemote/` altında kendi klasör yoluyla
  gelir
- **Dosya veya fotoğraf gönder**: bir veya birkaçını seçin; her biri
  `~/Documents/omarchy-remote/` altına düşer, "Sent n of m" sayacıyla sırayla
  gönderilir. Başka bir telefon bağlıysa aynı cihaz sayfası dosyaların bilgisayar
  için mi yoksa bağlı telefonlardan biri için mi olduğunu sorar; aktarılan dosyalar
  o telefonun giden kutusunda bekler ve onun `Downloads/OmarchyRemote/` içine
  ulaşır
- **Dosya al**: bilgisayarda **Send to phone** ile kuyruğa alınan dosyalar
  indirilir ve telefonda `Downloads/OmarchyRemote/` içine kaydedilir. Gerçek bir
  Android bildirimi **File received** (veya sebebiyle **File not received**)
  bildirir; böylece sonuç uygulama arka plandayken veya ekran kapalıyken de
  görünür.
- Büyük aktarımlar iki yönde de akışla yapılır; boyut sınırı yoktur
- Kamera tarayıcılı QR eşleştirme (elle bağlantı girişi yoktur)
- Sertifika pinleme: uygulama yalnız SHA-256 parmak izi QR kodundan gelen
  sertifikaya güvenir

## Bildirimler

Uygulama Android'in `NotificationListenerService`'ini kullanır; böylece mesajlaşma
bildirimlerini iletebilir ve bildirimin kendi RemoteInput eylemiyle yanıtlayabilir.
SMS veya mesajlaşma izni gerekmez. İlk çalıştırmada bildirim erişimini bir kez
verin.

Bilgisayar bu iletimi bardan (zil simgesi) susturabilir.

## Lisanslama

Her bağımlılık açık kaynaktır ve CameraX'in BSD parçaları dışında hepsi
Apache-2.0'dır:

| Bileşen | Lisans |
|---|---|
| Kotlin, kotlinx, Compose (JetBrains) | Apache-2.0 |
| AndroidX (activity, lifecycle, core, compose) | Apache-2.0 |
| CameraX | Apache-2.0 + BSD |
| OkHttp, Okio | Apache-2.0 |
| Coil 3 (görsel/SVG yükleme) | Apache-2.0 |
| Androidsvg (Coil üzerinden) | Apache-2.0 |
| ZXing core | Apache-2.0 |
| Guava / AutoValue annotations (geçişli) | Apache-2.0 |
| jspecify (geçişli) | Apache-2.0 |
| HiddenApiBypass (LSPosed) | Apache-2.0 |

Tescilli veya kapalı kaynak paket kullanılmaz. Simgeler bu proje için yazılmış
özgün SVG'lerdir; üçüncü taraf simge lisansı geçerli değildir.

## Eşleştirme ve güven

Eşleştirme yükü:

```
https://<bilgisayar-ip>:8765/#t=<token>&f=<sha256-parmak-izi>
```

- Token URL parçasında (fragment) durur, sunucuya asla gönderilmez.
- Bilgisayar her başlangıçta yeni sertifika ve yeni token üretir; yeniden
  başlatmak yeni bir QR kodu taramayı gerektirir.
- Uygulama parmak izi uyuşmayan her sertifikayı reddeder; yanlış pin tek bir istek
  gönderilmeden TLS el sıkışmasında başarısız olur.
- Token özel bir `SharedPreferences` dosyasında saklanır ve yedekleme ile cihaz
  aktarımından hariç tutulur.

## Gereksinimler

- Bilgisayar ve telefon aynı Wi-Fi ağında
- Bilgisayarda `omarchy-remote` çalışıyor (bar simgesinden başlatılır)
- Android 16 / API 36

## Derleme

JDK 21 ve platform 36 içeren bir Android SDK gerekir.

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=$HOME/sdk
./gradlew :app:assembleDebug     # kurulabilir hata ayıklama APK'sı
./gradlew :app:assembleRelease   # küçültülmüş sürüm APK'sı
```

Çıktılar:

```
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk            # imzalı
app/build/outputs/apk/release/app-release-unsigned.apk   # imzasız
```

Sürüm imzalama, proje kökündeki `keystore.properties` dosyasını okur:

```properties
storeFile=keystore/omarchy-remote.jks
storePassword=...
keyAlias=omarchy-remote
keyPassword=...
```

Hem keystore hem de özellik dosyası git tarafından yok sayılır.

Bu dosya olmadan düz `assembleRelease` imzasız bir APK üretir; dağıtıcıların
derlediği budur: F-Droid ve diğer depolar kaynaktan derleyip kendi anahtarlarıyla
imzalar. Yerel sürüm kurulumu için imzalamayı açıkça isteyin; böylece eksik
keystore kurulamayan bir APK bırakmak yerine başarısız olur:

```bash
./gradlew :app:assembleRelease -Pomarchy.requireSigning
```

## Kurulum

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Araç zinciri

| Bileşen | Sürüm |
|---|---|
| Gradle | 9.2.0 |
| Android Gradle Plugin | 8.13.0 |
| Kotlin | 2.4.21 |
| Compose BOM | 2025.10.01 |
| Coil (SVG) | 3.5.0 |
| OkHttp | 5.2.1 |
| CameraX | 1.5.1 |
| ZXing core | 3.5.3 |

Kullanımdan kaldırılmış kütüphane yoktur: Compose Material ikonları SVG
varlıklarının lehine kaldırıldı ve uygulama kodu kullanımdan kaldırılmış hiçbir
API çağırmaz. Derleme sırasında kalan tek kullanımdan kaldırma notu Android Gradle
Plugin'in kendi bağımlılıklarını çoklu dize gösterimiyle bildirmesinden gelir;
bu gelecekteki Gradle 10 için eklentinin konusudur, bu uygulamanın değil.

## Yapı

| Dosya | Rol |
|---|---|
| `MainActivity.kt` | Activity, kamera izni, eşleştirme ve kumanda arası yönlendirme |
| `PairScreen.kt` | Cam eşleştirme ekranı, QR tarayıcı katmanı, elle bağlantı girişi |
| `QrScanner.kt` | CameraX önizleme + ZXing çözme |
| `RemoteClient.kt` | QR ayrıştırma, pinli TLS, HTTP çağrıları, eşleştirme saklama |
| `RemoteViewModel.kt` | Yoklama durumu, komutlar, kapak resmi yükleme |
| `RemoteScreen.kt` | Cam kumanda arayüzü, yalnız simgeli oynatma kontrolleri |
| `Glass.kt` | `AssetIcon`, `GlassIconButton`, cam panel değiştiricisi |
| `LiquidBackdrop.kt` | Camın arkasındaki bulanık renk alanları |
| `Theme.kt` | Omarchy renk paleti |
| `OmarchyRemoteApp.kt` | SVG çözücülü Coil görsel yükleyici |

## Sınırlar

- Aynı anda tek bilgisayar. Değiştirmek için eşleşmeyi kaldırın.
- Uygulama saniyede bir yoklar; push bağlantısı değildir.
- Telefon Android 16 (API 36) çalıştırmalıdır; eski sürümler desteklenmez.

## İmzalama güvenliği

Sürüm anahtarı bu depoda asla yaşamaz. `keystore.properties` bir sürüm
derlemesi için parola yöneticisinden yeniden oluşturulur ve sonrasında silinir.

Bunun böyle kalması için paketle gelen kancayı her kopyada bir kez etkinleştirin:

```bash
git config core.hooksPath githooks
```

`keystore.properties`, `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, özel anahtarlar
ve birebir `storePassword=` veya `keyPassword=` değeri sahneleyen herhangi bir
dosyayı işlemeye reddeder.
