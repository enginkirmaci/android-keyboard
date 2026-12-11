# Soniox Dikte — FUTO Keyboard kişisel fork (v4)

> Durum: **üç tur düşman inceleme** (skill'in döngü sınırı). Yön sabit: doğrudan `SpeechBackend` soyutlaması.
> v4, üçüncü turun bulgularını kapatır (self-join deadlock, `awaitReady` sahibi, terminal hata sahipliği,
> `QueueFull` delikleri, kuyruk boşaltma bütçesi). **Bu son düzeltmeler taze bir eleştirmenden geçmedi**;
> dördüncü tur açılmadı — kalan risk bu dosyada açıkça yazılı.
> v3'e göre: model kapısı gerçek yeri (`AudioRecognizer.init`), `BackendCallbacks`/`BackendError` tanımlandı,
> `PushResult` iki ayrı duruma ayrıldı, `canExpandSpace`/`hardCapMs`, finalize sırası, önyükleme sahipliği,
> dispatcher, ping 5 s, derleme koordinatları.
> Bağlam: kişisel fork, tek kullanıcı, anahtar cihazda, gerçek zamanlı akış, Soniox varsayılan + whisper fallback.

## Problem Statement

FUTO Keyboard'un mikrofon tuşu, cihazda whisper modeli olmadan Türkçe/İngilizce karışık konuşmayı akan metne çeviremiyor. Sebepler, kodda durdukları gerçek yerlerle:

1. **İki ayrı model kapısı var.** (a) `VoiceInputAction.windowImpl` pencereyi kurmadan `tryFindingVoiceInputModelForLocale` çağırıyor; `BuiltInVoiceInputFallbacks` yalnızca `"en"` içerdiği için tr öncelikli kurulumda pencere hiç açılmıyor. (b) İngilizce öncelikli kurulumda pencere açılıyor ama `RecognizerView`'ın alan başlatıcısı `AudioRecognizer`'ı kuruyor, onun `init`'i `verifyModelsExist()` çağırıyor → `ModelDoesNotExistException`. Yani kapıyı yalnızca `windowImpl`'de kaldırmak yetmez; asıl kapı `AudioRecognizer`'ın kurucusunda.
2. `AudioRecognizer` "hepsini kaydet → bitir → çıkar" varsayımıyla kurulu (`floatSamples` + `MultiModelRunner.run(FloatArray)`).
3. `floatSamples` yalnızca ses deposu değil: `position()` hem **saat** (600 ms start-sound eşiği, 2 s mikrofon-kapalı kontrolü) hem **kapasite** (buffer dolu → otomatik bitir) olarak kullanılıyor.
4. `startRecording()` her durumda `preloadModels()` çağırıyor → yerel model zorunlu, ve Soniox seçiliyken `null` model konfigürasyonunda NPE.

## Recommended Direction

`voiceinput-shared` içine `SpeechBackend`. Whisper backend'i bugünkü davranışı (buffer, 30 s + genişleme, `trim`/blank kuralı, partial callback'leri) **birebir** devralır. Soniox backend'i akışı yürütür ve **sınırlı PCM arşivi** tutar (16 kHz mono `ShortArray`, varsayılan 60 s ≈ 1.9 MB) — böylece soket ölürse whisper'a verilecek ses kalır. `AudioRecognizer` artık biriktirmez; biriktirme kararı backend'in.

```kotlin
interface SpeechBackend {
    fun start(config: BackendConfig, callbacks: BackendCallbacks) // idempotent; önyüklemeyi kendi kapsamında başlatır
    suspend fun awaitReady()                                      // önyüklemeyi join eder; finish()'in try'ında çağrılır
    fun push(samples: FloatArray): PushResult
    suspend fun finish(): FinishResult                            // CancellationException dışında istisna atmaz
    fun cancel()                                                  // idempotent: önyükleme + soket kapanır
}

sealed interface PushResult {
    object Ok : PushResult
    object CapacityExhausted : PushResult   // whisper: buffer dolu → kayıt bitsin
    object QueueFull : PushResult           // soniox: soket tıkalı → örnek at, arşiv korur, kayıt sürsün
}

sealed interface FinishResult {
    data class Text(val text: String) : FinishResult
    data class Failed(val error: BackendError) : FinishResult
}

enum class BackendError { NoKey, Network, Auth, Limit, Timeout, ModelMissing, Unknown }

interface BackendCallbacks {                 // Main'e marshal edilir
    fun onPartial(text: String)              // her zaman TAM metin
    fun onFailed(error: BackendError)
}

data class BackendConfig(
    val languages: Set<Language>,            // FUTO aktif locale'leri
    val glossary: List<String>,              // kişisel sözlük terimleri
    val canExpandSpace: Boolean,             // CAN_EXPAND_SPACE (varsayılan true)
    val hardCapMs: Long?                     // null = sınırsız genişleme
)
```

### Sahiplik kuralları (v2'de eksikti)

- **Model doğrulaması ve önyükleme `WhisperBackend`'in.** `verifyModelsExist()` + `MultiModelRunner.preload()` `AudioRecognizer`'dan çıkar; `awaitReady()` bunları join eder. Soniox seçiliyken hiçbiri çalışmaz (sözleşme 4).
- **`start()`'ın bir kapsamı olmalı.** Backend kurucusu pencere `lifecycleScope`'unu alır; `start()` doğrulama + önyüklemeyi `Dispatchers.Default`'ta **başlatır ve döner**. `awaitReady()` `finish()`'in Default blokunun başında, `try` içinde çağrılır. Aksi halde taşınan önyüklemenin fırlatıcısı yoktur ve whisper'da model yüklemesi kayıt bittikten sonraya kayar — her dikteye saniyeler ekler.
- **Backend pencere başına bir kez kurulur; `start()` idempotent.** Bluetooth mikrofon değişimi `createRecorderAndJob`'ı yeniden çalıştırıyor; bugün `floatSamples` alan olduğu için ses hayatta kalıyor. Backend her kayıt başlangıcında yeniden kurulursa hem o ana kadarki ses kaybolur hem Soniox'ta ikinci bir akış açılmaya çalışılır (bağlantı başına tek akış kuralı).
- **`finish()` `Dispatchers.Default`'ta çağrılır.** Bugün `finish()` Main'den (`withContext(Dispatchers.Main)` ve pencere dokunuşu) geliyor; soket beklemesi Main'de ANR olur. `onFinishRecording()` `modelJob`'u Default'ta başlatmaya devam eder.
- **Önyükleme işi `cancel()`/`reset()` ile iptal edilir.** Bugün `reset()` `loadModelJob`'u iptal etmiyor; pencere kapandıktan sonra `modelLoadingFailed()` gelebiliyor.

### Kayıt döngüsü

- `samplesRecorded: Long` — **her eklenen örnek** sayılır; catch-up döngüsündeki `nRead2` de dahil (`AudioRecognizer` bugün orada da buffer'a yazıyor). Saat olarak yalnızca bu kullanılır: `startSoundPassed = samplesRecorded > 16000*0.6`, `blockCheckTimePassed = samplesRecorded > 2*16000`.
- Kapasite **backend'in işi**: `WhisperBackend` içinde `writtenSamples` indeksi tutulur ve `finish()`'te `array().sliceArray(0 until writtenSamples)` kullanılır (kapasite boyutlu diziye sıfır dolgu yapılmaz). `canExpandSpace` açıksa tampon 30 s'lik adımlarla büyür, `hardCapMs` dolduysa `CapacityExhausted`.
- VAD auto-stop **aynen**: `numConsecutiveNonSpeech > 66` × 30 ms ≈ **~2 s** (300 ms yalnızca VAD'ın iç penceresi — v1'de yanlış yazılmıştı).

## Soniox protokolü

| Konu | Değer |
|---|---|
| Endpoint | `wss://stt-rt.soniox.com/transcribe-websocket` |
| Kimlik | Bağlantıda `Authorization: Bearer <key>`; `api_key` alanı gönderilmez (farklı anahtar bugün 400) |
| İlk mesaj | `model: "stt-rt-v6"`, `audio_format: "pcm_s16le"`, `sample_rate: 16000`, `num_channels: 1`, `language_hints` |
| Ses | Binary frame, 100 ms ≈ 3.2 KB; mesaj başına 2 MB; **gerçek zaman hızında** gönder (yığılmış burst bağlantı düşürür) |
| Yanıt | `tokens[]` (+`is_final`), `final_audio_proc_ms`, `total_audio_proc_ms` |
| Bitirme | `{"type":"finalize"}` → `<fin>` → boş text frame `""` → `finished: true` |
| Hata | Anahtar hatası handshake'i düşürmez; `onOpen` sonrası `error_code`/`error_type` frame'i gelir, ardından sunucu kapatır (kapanış kodu dokümanda garanti edilmiyor) |
| Ping | `{"type":"ping","id":n}` **~5 s**'de bir (idle 20 s'nin çeyreği) |
| Model | Yalnızca `stt-rt-v6` (v5 2026-12-15'te kaldırılıyor) |
| Limitler | `context` ≤ 8 000 token; bağlantı başına tek akış; 300 dk |

**Yanlış bilinen üç şey (düzeltildi):**

1. Boş frame akışı bitirir; doküman kalan provisional token'ların finalleşeceğini **garanti etmiyor**. `<fin>` yalnızca `finalize` sonrası gelir → son kelimelerin final olması için `finalize` şart.
2. `finished` frame'i **token taşımaz**; `finished` bitiş sinyalidir, transkript kaynağı değildir (birikimli kurala göre zaten boş ekler; yanlış olan onu yanıt sanmak).
3. `<end>` yalnızca `enable_endpoint_detection` açıkken, `<fin>` yalnızca `finalize` sonrası gelir; ikisi de final token olduğundan birikmiş metinden filtrelenir.

### Token biriktirme

```
her yanıtta:
  finalText   += bu yanıttaki is_final token'lar   // bir kez, tekrar etmez
  provisional  = bu yanıttaki non-final token'lar  // DEĞİŞTİRİLİR
  gösterilen   = finalText + provisional
```

"Son final partisinden bu yana biriken non-final" kuralı `How're` + `How are` → `How'reHow are` üretir; provisional token'lar kuyruk değil, revizyondur.

### Bitirme sırası (tek doğru sıra)

```
1. finish() SİNYAL VERİR ve döner: isRecording=false, recorder.stop(),
   finalize işini modelJob içinde Dispatchers.Default'ta başlatır.
2. Finalize işi (KENDİ coroutine'i) recorderJob'u cancelAndJoin eder.
   ⚠ VAD auto-stop ve buffer-dolu yolları finish()'i recorderJob'un İÇİNDEN çağırıyor;
   join orada yapılırsa coroutine kendi kendini bekler → deadlock, metin hiç gelmez.
   Bu yüzden join daima AYRI işte: modelJob.
3. 200 ms dijital sessizlik push et    (elle bitirmede yarım kelime kırpılmasın — doküman önerisi)
4. kuyruğu boşalt: ≤1.5 s bütçe; yetişmeyen kalan bırakılır (sonsuz bekleme yok)
5. {"type":"finalize"}                 → <fin> bekle (≤2 s)
6. "" gönder                           → finished bekle (≤3 s)
7. metin = birikmiş finalText
```

- `<fin>` gelmezse: finalText boş değilse `Text(finalText)`, boşsa `Failed(Timeout)`.
- `finished` gelmezse: aynı kural; soket kapatılır (doküman "erken kapatma son yanıtları kaybettirebilir" diyor, bu yüzden kapatma yalnızca deadline sonrası).
- `finish()` `CancellationException` dışında istisna atmaz; iptal normal akıştır (yeniden atılır), diğer her şey `Failed(Unknown)`.

## Uygulama dilimleri

1. **Build** — `voiceinput-shared/build.gradle`: `id 'org.jetbrains.kotlin.plugin.serialization'` (**sürümsüz**; plugin kök `build.gradle:6`'da zaten sınıf yolunda), `implementation 'com.squareup.okhttp3:okhttp:4.12.0'`, `testImplementation 'junit:junit:4.13.2'`, `src/test/` oluştur.
2. **`SonioxClient`** — OkHttp WS + `@Serializable` modeller; `TokenAccumulator` ayrı sınıf + JVM testleri (final/provisional değişimi, `<end>/<fin>` filtresi, boş `finished`, hata frame'i, sıra garantisi).
3. **`SpeechBackend` + `WhisperBackend`** — buffer, `writtenSamples`, `verifyModelsExist`, `preload`, `trim`/`isBlankResult` buraya taşınır. **Bu dilimden sonra whisper dikte elle aynı çalışmalı.**
4. **`AudioRecognizer`** — `samplesRecorded` sayacı (catch-up dahil), `push`/`CapacityExhausted`/`QueueFull`, `awaitReady()`, `finish()` Default'ta, `loadModelJob` kaldırılır, `reset()` → `backend.cancel()`.
5. **`SonioxBackend`** — ön-açılış kuyruğu (gerçek zaman hızında boşaltılır, sınırlı), 5 s ping, finalize sırası, hata frame'i → `BackendError`, arşiv + fallback.
6. **`VoiceInputAction`** — backend seçimi **model aramasından önce**; Soniox seçiliyken `tryFindingVoiceInputModelForLocale` çağrılmaz; `model`/`MultiModelRunConfiguration` nullable; `ModelDoesNotExistException` yakalama yolu `onFailed(ModelMissing)`'e taşınır.
7. **Hata yolu** — terminal hataların **tek sahibi** `finish()`'in `FinishResult`'ı; `onFailed` yalnızca finish öncesi arızalar (bağlanamadı, anahtar yok) içindir. `RecognizerView`'a yeni görünüm; `"voiceInput"` sayfasına gidiş **ayrı** callback ile (mevcut `openSettings()` `ModelError` tarafından da kullanılıyor, global değiştirmek model-yok akışını bozar). Pencere hata anında **kapanmaz**: kapanış `inputTransaction`'ı iptal eder, fallback metni de commit edilemez olur. Karar (fallback / hata ekranı / kapat) verildikten sonra kapanır; `cancelled()` `closeActionWindow()` çağırır.
8. **Ayarlar** — backend dropdown'ı; anahtar için **dialog** (maskeli). `SettingTextField` her tuşta DataStore'a yazdığı ve düz metin tuttuğu için sır girişine uygun değil; anahtar `loadSettings` içinde `Dispatchers.Default`'da okunur, loglanmaz.
9. **Manifest** — `INTERNET`; fork README/about'a "modified: cloud STT" notu (lisans zorunluluğu).
10. **Fallback** — `Failed` + arşiv varsa whisper'a görünür biçimde düş ("çevrimdışı" etiketi). Arşiv yalnızca **kabul edilmiş** parçalardan yazılır; commit edilmiş bir metnin üzerine yazılmaz (aksi halde ekrandaki transkript 60 s'lik kuyrukla değişir).
11. **Delik tespiti** — `QueueFull` ile atılan frame sayısı tutulur. Atılan > 0 ise **veya** `final_audio_proc_ms` arşivdeki süreden belirgin küçükse akış delikli sayılır → `Failed(Network)` → arşivden whisper. Delikli metni sessizce commit etmek "metin kaybı yok" iddiasını yalancı çıkarır.

## Karar gerektiren noktalar (bilinçli trade-off)

- **`suppressSymbols`**: `DISALLOW_SYMBOLS` varsayılan `true`, Soniox'ta karşılığı yok → whisper-only etiketle; ayar Soniox seçiliyken gri/etiketli.
- **`cancel()` semantiği**: bugün `cancel()` = `commit(partialText)` (metni yazar). Finalize penceresinde iptal yarım transkript yazar ve geç gelen `finished` TalkBack'e yazılmamış metni okutabilir → `cancelled` bayrağı; geç `finished` `announce`/`closeActionWindow` çağırmaz.
- **Arşiv boyutu**: 60 s varsayılan, `canExpandSpace` ile `hardCapMs`'e kadar büyür; disk değil RAM. Kişisel cihazda kabul.
- **`glossary` sınırı**: 200 terim **kendi koyduğumuz** sınır (dokümanda yalnızca `context` ≤ 8 000 token var); kesişim/tekilleştirme + uzunluk filtresi.

## Key Assumptions to Validate

- [ ] tr+en kod değişimi temiz. `language_hints` **kısıt değil yanlılık**; `language_hints_strict` iki dille **kullanılmaz** (doküman önermiyor).
- [ ] 4G'de ilk partial < 800 ms.
- [ ] Final token'lar tekrarlanmıyor, provisional'lar değişiyor (birim testi + 3 gerçek dikte).
- [ ] `<end>/<fin>` hiçbir koşulda ekranda yok.
- [ ] Uçak modu / soket düşmesi → görünür fallback, metin kaybı yok, commit edilmiş metin ezilmiyor.
- [ ] VAD kapalıyken 20 s'den uzun duraklama → ping akışı canlı tutuyor, `408` yok.
- [ ] Derleme hattı (aşağıdaki 0. gün) gerçekten APK üretiyor.

## 0. gün — derleme

```bash
cd ~/Developments/futo-keyboard
git submodule update --init --depth 1 \
    libs java/assets/layouts java/assets/themes java/res-large translations \
    voiceinput-shared/src/main/ml
# java/assets/futo-swipe: yalnızca kaydırma yazımı; derleme için gerekmiyor (AAR libs/'ten geliyor)

docker run --rm -v "$PWD":/w -w /w ghcr.io/cirruslabs/android-sdk:35 bash -lc '
  apt-get update -qq && apt-get install -y -qq python3 &&
  ./gradlew assembleUnstableDebug'
```

- `preBuild.dependsOn updateLocales` **python3** ister (`tools/make-keyboard-text-py/src/generate.py`); `apt-get update` olmadan kurulum sessizce düşer.
- `ndkVersion 28.2.13676358` + CMake (`externalNativeBuild`) gerekli; ilk derleme NDK+CMake'i indirir (imajda yoksa, ~1 GB).
- `translations` submodule'ü `voiceinput-shared`'ın `res.srcDirs`'inde.
- **`unstableDebug`** (`.unstable` soneki) resmî kurulumun **yanına** kurulur → ayarlar/kişisel sözlük silinmez, günlük klavye bozulmaz. `stableDebug` imza çakışır.

## Not Doing (and Why)

- Proxy + geçici anahtar — tek kullanıcı; altyapı maliyeti faydadan büyük.
- Soniox batch REST — diktede ölü gecikme.
- Whisper'ı silmek — fallback + offline yol.
- Bubble/VAD'i yeniden yazmak — çalışıyor; yalnızca veri kaynağı değişiyor.
- `enable_endpoint_detection` / `translation` / `enable_reconnect` — MVP dışı.
- Upstream PR — repoda AI yazımı PR istenmiyor.
- Keystore ile anahtar sarmalama — kişisel cihazda ertelenebilir.

## Open Questions

- VAD auto-stop ~2 s'de kalsın mı, streaming'de kısaltılsın mı? (Bugünkü davranış bozulmasın diye bırakıldı.)
- v6'nın "period / scratch that" komutları Türkçe'de nasıl davranıyor ve `ModelOutputSanitizer` bunu bekliyor mu?
- `awaitReady()` Soniox'ta ne kadar beklesin: soket açılışı mı, yoksa ilk ses frame'ine kadar mı?
- Arşiv RAM'de mi kalsın, yoksa uzun diktede diske mi taşınsın?

## Doğrulama protokolü (uygulama sonrası kapı)

1. Whisper regresyonu: 5 cümle → aynı metin, aynı auto-stop süresi, aynı ses sırası.
2. Soniox: ilk partial < 800 ms; final token tekrarı yok; `<end>/<fin>` görünmüyor.
3. Uçak modu / soket kesme → görünür fallback, metin kaybı yok, önceden commit edilmiş metin korunuyor.
4. Kayıt sırasında pencereyi kapat → soket kapanıyor, `429` birikmiyor.
5. Finalize sırasında iptal → TalkBack yazılmamış metni okumuyor.
6. Elle bitirme (kelime ortasında) → son kelime kırpılmıyor (200 ms sessizlik adımı çalışıyor).
7. Bluetooth mikrofon kayıt ortasında değişiyor → ses kaybı yok, ikinci akış açılmıyor.
8. Soket ~1 s takılıyor (`QueueFull`) → delikli transkript commit edilmiyor, fallback devreye giriyor.
9. Kuyruk boşaltma bütçesi (1.5 s) aşılıyor → `finish()` asılı kalmıyor, süreli sonuç dönüyor.
10. VAD auto-stop ile bitirilen dikte → deadlock yok, metin geliyor (N-1 regresyon testi).
