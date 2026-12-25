# ElevenLabs Scribe seçenekleri — masaüstü paneliyle eşitlik

> Durum: uygulandı. Amaç, omarchy-scribe panelindeki tanıyıcı ayarlarının aynısını
> telefonun dikte motoruna taşımak: cümle sonunda kesme (`turn_prediction`), 2.5 s
> yedek sessizlik, `tr + en` karışık konuşma.

## Ne değişti

`ElevenLabsProtocol.buildUrl` artık masaüstü istemcisinin gönderdiği parametreleri
de üretiyor. Önceden yalnız `model_id`, `audio_format`, `commit_strategy=manual` ve
dil ipuçları vardı; sessizlik eşiği, çok dilli mod, arka plan filtresi ve keepalive
hiç gönderilmiyordu.

| Parametre | Kaynak | Not |
|---|---|---|
| `model_id` | `ELEVENLABS_MODEL` | `scribe_v3_live` varsayılan |
| `audio_format` | sabit | `pcm_16000` |
| `commit_strategy` | `ELEVENLABS_COMMIT` | `turn_prediction` / `vad` / `manual` |
| `vad_silence_threshold_secs` | `ELEVENLABS_SILENCE_SECS` | 0.192–3.0 aralığına kırpılır |
| `num_channels` | sabit | 1 |
| `language_code` | klavyenin ilk etkin dili | sıra korunur |
| `secondary_languages` | kalan etkin diller | en fazla 3 |
| `keyterms` | kişisel sözlük | 50 terim sınırı |
| `filter_background_audio` | `ELEVENLABS_FILTER_BACKGROUND` | yalnız v3 Live, yalnız açıkken |
| `multilang_mode` | `ELEVENLABS_MULTILANG` | yalnız v3 Live, yalnız açıkken |
| `keepalive_interval_ms` | `ELEVENLABS_KEEPALIVE_MS` | yalnız v3 Live, 500–10000 ms |

## Model kapısı

Turn prediction ve yeni bağlantı seçenekleri yalnız Scribe v3 Live'da var; eski
model bunları `invalid_request` ile reddedip soketi kapatıyor. Bu yüzden:

- `scribe_v2_realtime` seçilirse `turn_prediction` sessizce `vad`a düşürülür,
- `filter_background_audio`, `multilang_mode` ve `keepalive_interval_ms` hiç gönderilmez.

Kural `ElevenLabsProtocol.effectiveCommitStrategy` ve `isV3Live` içinde; URL testleri
`ElevenLabsProtocolTest` dosyasında.

## Dil

Dil artık klavyenin etkin dillerinden (`BackendConfig.languages`) türetilmiyor.
Ses girişi → ElevenLabs altında **Main language** ve **Secondary languages**
ayarları var: ana dil 2-3 harfli bir kod, ikinciller virgülle ayrılmış kodlar
(ör. `en, de`; en fazla 3, tekrarlar atılır). İlk açılışta varsayılan seçimler
klavyenin etkin dillerinden gelir: ana dil klavyenin geçerli dili, ikinciller
diğer etkin diller. Ayarlar ilk açıldığında bu değerler kaydedilir; sonrasında
yalnızca ayardaki seçim kullanılır. Ana dil hem Live hem Batch'te `language_code` olarak gider; ikinciller yalnız Live'da
`secondary_languages` olarak gönderilir. Batch yalnız ana dili kullanır. `auto`
yok: ana dil her zaman gönderilir, boş veya geçersiz ikinciller yok sayılır.

## Varsayılanlar

Varsayılanlar masaüstü panelindeki değerlerle aynı: `scribe_v3_live`,
`turn_prediction`, `2.5`, çok dilli açık, arka plan filtresi ve keepalive kapalı.
Dil ayarlarının ilk değerleri klavyenin etkin dillerinden alınır; kullanıcı
değiştirdikten sonra bu seçimler geçerli kalır.
Çok dilli mod kısa yabancı cümleleri de yazıya dökebildiği için İngilizce ağırlıklı
kullanımda kapatılabilir; ayar `Ses girişi → Dictation engine → ElevenLabs` altında.

## Bilinen sınırlar

- Keepalive yalnız proxy/VPN boşta soket kapatıyorsa gerekir; varsayılan kapalı.
- `commit_strategy=turn_prediction` ile sunucu cümle sonunda commit eder; `finish()`
  yine de açık commit gönderir, `commit_throttled` ölümcül değil.
- Arka plan filtresi çok sessiz konuşanı da düşürebilir; varsayılan kapalı.

## Batch modu

Ayarlar → Ses girişi → ElevenLabs altında **Dictation mode** (Live / Batch) seçilir.
Batch seçilince kayıt sırasında soket açılmaz; kayıt bittiğinde WAV tek istekte
`/v1/speech-to-text` Scribe batch ucuna gider (`scribe_v3`, model reddedilirse
`scribe_v2`). Canlı metin yoktur; transkript hazır olunca bir kez yazılır.

Batch'e özel kontroller yalnız Batch seçiliyken görünür ve varsayılanları
masaüstüyle aynıdır: `no_verbatim` açık (dolgu/tekrar/yanlış başlangıçlar
atılır), **Remove hesitation sounds** açık (modelin bıraktığı `eee` / `ııı`
gibi tek başına uzatılmış tereddüt sesleri istemcide temizlenir; kapatılırsa
bu sesler transkriptte kalır), `numbers_format=digits`, `tag_audio_events` kapalı (metinde
`[kahkaha]`/`[müzik]` gibi etiketler olmaz). Canlıya özel model, commit,
silence, keepalive, arka plan filtresi ve çok dilli mod Batch'te gizlenir.

Yerel Whisper zaten kaydın tamamını durduktan sonra işlediği için Batch
seçeneği ElevenLabs bulut motoruna aittir; yerel motor seçiliyken ayarlarda
bunu anlatan bir not görünür.
