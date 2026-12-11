# Dikte akışı: sessizlikte durma, otomatik Enter, uzun konuşma düzeltmesi

> Durum: uygulandı. Üç ayrı davranış, tek bir ortak amaç için: dikteyi kullanıcı
> parmağını kaldırmadan bitirebilmek ve yazılanın hiçbir parçasını kaybetmemek.

## 1. Sessizlikte otomatik durma

Eskiden karar `AudioRecognizer` içindeki sabit bir sayaca bağlıydı: `hasTalked`
bayrağı dolduysa ve 66 VAD karesi (≈2 s) sessizlik geçtiyse kayıt bitiyordu.
İki yüzden güvenilmezdi:

- `hasTalked` yalnızca 100 ms'lik pencerede RMS > 0.01 ya da 8 ardışık VAD
  konuşma karesi görünce doluyordu. Sessiz konuşan biri için hiç dolmuyor, o
  zaman kayıt hiç kesilmiyordu.
- Süre sabitti; kullanıcı 2 s'yi beklemek zorundaydı ve sunucu tarafındaki
  `vad_silence_threshold_secs` ile ilgisi yoktu.

Yeni davranış `SilenceAutoStop` sınıfında (Android bağımsız, birim testli):

- Kayıt 30 ms'lik VAD kareleriyle beslenir. Bir kare, VAD modeli "konuşma"
  dediğinde **ya da** kare RMS'i 0.008'i geçtiğinde konuşma sayılır. Böylece
  modelin kaçırdığı sessiz konuşma da sayaca girer.
- Konuşma duyulduktan sonra `silence_autostop_secs` (varsayılan **2.5 s**)
  boyunca kesintisiz sessizlik olursa kayıt kendiliğinden biter; bu, elle
  durdurmakla aynı yolu (`finish()`) kullanır, yani metin normal şekilde yazılır.
- Hiç konuşma duyulmazsa 12 s sonra yine biter: mikrofon açık kalmaz, boş kayıt
  temizlenir.
- İlk 0.6 s atlanır; başlangıç sesi ve mikrofonun oturması sayılmaz.
- Süre ayarı **Ses girişi → Auto-stop on silence** altında, −/+ ile 0.5–10 s
  aralığında; anahtar kapalıyken satır görünmez.

## 2. Dikte bitince otomatik Enter

Yeni ayar: **Ses girişi → Press Enter when dictation ends** (varsayılan kapalı).

- Metin commit edildikten sonra 100 ms beklenir (uygulama metni işlesin diye), sonra
  uygulamanın `imeOptions` ile bildirdiği eylem çalıştırılır:
  `performEditorAction(SEND/GO/SEARCH/DONE)`. Klavyenin kendi aksiyon tuşu da bunu
  yapar; ham Enter olayı ise bazı uygulamalarda sadece boş satır açıyordu.
- Uygulama hiçbir eylem bildirmemişse ham `KEYCODE_ENTER` olayı gönderilir; "Enter
  ile gönder" davranışını kendi yakalayan uygulamalar bunu gönder olarak işler.
- Yalnızca metin boş değilse gönderilir; iptal edilen ya da boş kalan dikte
  Enter göndermez.
- Sohbet uygulamalarında mesajı gönderir; çok satırlı editörlerde satır atlar,
  bu yüzden varsayılan kapalı.

Sessizlikte otomatik durma ile birlikte çalışır: kayıt sessizlikte biterse de
aynı `finished()` yolu çalıştığı için Enter yine gönderilir.

## 3. Uzun konuşmada metnin başının kaybolması

Belirti: uzun diktede yazılan ilk kısım silinip yalnızca son söylenen kalıyordu.

Sebep `ElevenLabsClient` içindeydi: `partial_transcript` mesajı **segmentin**
metnini taşır, oturumun tamamını değil. İstemci bu metni olduğu gibi
`onPartial`'a veriyordu; klavye de kısmi metni composing alanına yazdığı için
her yeni segment önceki segmentlerin görünen metnini siliyordu. Commit'ler
birikiyordu ama görünen kısmi metin hep son segmentti; iptal/erken bitiş
yollarında elde kalan metin de yalnızca son segment oluyordu.

Düzeltme:

- `partial_transcript` geldiğinde `TranscriptAccumulator` güncellenir ve
  callback'e **birikmiş tam metin** verilir — `BackendCallbacks.onPartial`
  sözleşmesi zaten "her zaman şu ana kadarki tam metin" diyordu, istemci buna
  uymuyordu.
- `committed_transcript_with_timestamps` da commit sayılır; `include_timestamps`
  açık bir oturumda düz `committed_transcript` yerine bu gelir ve eskiden
  bilinmeyen tip olarak hataya düşüyordu.
- Testler: `ElevenLabsClientTest` (kısmi → tam metin, uzun oturumda segment
  birikimi, zaman damgalı commit).

## 4. Dikteyi geri alma

Undo tuşu `Ctrl+Z` gönderiyordu ve uygulamanın kendi geri alma yığınına güveniyordu.
Dikte metni doğrudan `InputConnection`'a yazıldığı için o yığın metni hiç görmüyor,
tuş da hiçbir şey yapmıyordu.

- Dikte commit edildiğinde metin `LastDictation`'a yazılır.
- Undo'ya basıldığında imlecin hemen solundaki metin hâlâ aynıysa
  `deleteSurroundingText` ile silinir ve kayıt temizlenir.
- Metin değişmişse (kullanıcı yazmaya devam etmişse) ya da imleç taşınmışsa kayıt
  atılır ve eski davranış, `Ctrl+Z`, uygulanır.
- Otomatik Enter açıkken mesaj gittiği için kayıt tutulmaz: geri alınacak bir
  ekleme kalmaz.

## 5. Cümle sonu noktalarını kaldırma

Yeni ayar: **Ses girişi → Remove periods** (varsayılan kapalı).

- Tanıyıcı her cümlenin sonuna nokta koyuyor; sohbet mesajında bu resmi duruyor.
- ElevenLabs realtime uç noktasında noktalamayı kapatan bir parametre **yok**:
  `no_verbatim` yalnız dolgu sözcükleri siler, `transcript_edit` ise deneysel bir
  serbest metin talimatı. Bu yüzden metin klavye tarafında temizlenir ve Whisper
  dahil her motorda çalışır; sokete yeni parametre gönderilmez.
- Kural `SentencePeriods.strip` içinde: hemen ardından harf ya da rakam gelmeyen
  nokta silinir. `3.14`, `example.com` ve `U.S.A.` içindeki ara noktalar kalır;
  `...` tek nokta sayılır ve silinir. Virgül, soru işareti, ünlem dokunulmaz.
- Kısmi metin ve son metin aynı yoldan (`textToType`) geçer: önizleme ile yazılan
  metin aynıdır. Undo kaydı ve otomatik Enter de temizlenmiş metni kullanır.
- Testler: `SentencePeriodsTest`.

## Ayar anahtarları

| Anahtar | Varsayılan | Nerede |
|---|---|---|
| `use_vad_autostop` | açık | Auto-stop on silence |
| `silence_autostop_secs` | `"2.5"` | Stop after silence (0.5–10 s) |
| `auto_enter_after_dictation` | kapalı | Press Enter when dictation ends |
| `strip_sentence_periods` | kapalı | Remove periods |

## Bilinen sınırlar

- Otomatik durma VAD anahtarına bağlı; anahtar kapalıyken 30 ms'lik kare sayacı
  da çalışmaz.
- Çok gürültülü ortamda sürekli konuşma sayılan kareler sayacı sıfırlar; bu
  durumda elle durdurmak gerekir (ayar açıklamasında da yazıyor).
- Eylem bildirmeyen ve Enter'ı yeni satır sayan uygulamalarda (WhatsApp'ın
  varsayılanı gibi) IME'nin yapabileceği bir şey yok; uygulamanın kendi
  "Enter ile gönder" ayarı açılmalı.
- Undo yalnızca **son** diktatörü geri alır; ikinci basış normal `Ctrl+Z`'ye düşer.
- Nokta kaldırma açıkken sıra bildiren nokta da gider: "3. sınıf" → "3 sınıf".
- Önceki metin noktasız bittiği için aynı satıra yapılan bir sonraki dikte küçük
  harfle başlar; `ModelOutputSanitizer` bunu cümle ortası sayar.
