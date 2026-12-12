# Yalnız sesli klavye paneli

> Durum: yön seçildi (A — okunaklı Solo), uygulanmadı.
> Tasarım: `docs/design/voice-keyboard-concepts/01-solo.html` (köşe tuşları README'de).

## Problem Statement

**How might we** — görmesi kısmen zayıf birinin, küçük harf tuşlarına hiç ihtiyaç
duymadan, her denetimi büyük, okunaklı ve karıştırılmaz bir panelle konuşarak her
uygulamada mesaj yazıp göndermesini sağlayabiliriz?

## Recommended Direction

**Okunaklı Solo.** Ayar açıkken Solo paneli klavyenin yerini alır: ortada 150 px
mikrofon, köşelerde dört tuş (klavye, emoji, geri al, gönder). Akış: dokun, konuş,
metni uygulamanın kendi metin alanında gözden geçir, Gönder. Akışa yeni bir şey
eklenmez; iş, Solo'nun her parçasını biraz görebilen ama iyi göremeyen biri için
kullanılır hale getirmekte. Dört değişiklik, hepsi mevcut renk ve token'larla:

- **Çeyrek hedefler.** Köşe tuşlarının görünümü aynı kalır ama panelin kendi
  çeyreğindeki her dokunuş o tuşa sayılır; etkin hedef klavye alanının yaklaşık
  dörtte biri olur. Orta alan mikrofonundur.
- **İkonların altında etiket.** "Keyboard", "Emoji", "Undo", "Send" okunur
  boyutta; kimse 21 px'lik bir ikonu tanımak zorunda kalmaz.
- **Okunur durum metni.** Durum satırı ("00:12", "18 words") ve ipucu ("Tap to
  speak", "Tap to finish") soluk griden ana metin rengine
  (`--text` #E4E6EA) ve daha büyük boyuta geçer. Gönder'in pasif hali %30'a
  solmak yerine açıkça gösterilir (çerçeveli, etiketi hâlâ okunur).
- **Her duruma ses ve titreşim:** dinlemeye başladı, durdu, geri alındı,
  gönderildi. Bakmadan ne olduğu anlaşılır. Mevcut `ENABLE_SOUND` ayarının
  üzerine kurulur.

Neden diğerleri değil: panelde büyük yazıyla gözden geçirme (B) ve sesli geri
okuma (C) birer adım ekliyor ve brief'i değiştiriyor. A, dile getirilen asıl
sorunu (küçük hedefler) en az yeni davranışla çözüyor ve daha büyük bir şey
yapmadan önce uygulamanın kendi alanında gözden geçirmenin yeterli olup
olmadığını gösteriyor.

## Key Assumptions to Validate

- [ ] **Kullanıcı, gözden geçirmek için uygulamanın metin alanını yeterince
  okuyabiliyor** (vazgeçilmez). Kendi yazı boyutu ve yakınlaştırmasıyla
  WhatsApp'ta ve bir başka sohbet uygulamasında 20 kelimelik bir mesaj dikte
  etsin, sonra okusun. Okuyamıyorsa B (panelde büyük yazıyla gözden geçirme)
  geri gelir.
- [ ] **Çeyrek hedefler, mikrofon çevresinde yanlış tuşa basmaya yol açmıyor.**
  5 dakikalık denemede yanlış eylemi tetikleyen dokunuşları say.
- [ ] **Etiketler ve parlak durum metni, ses olmadan da durumu anlatıyor.**
  Denemenin ortasında telefonu sessize al, "şu an dinliyor mu?" diye sor.
- [ ] **Sessizlikte otomatik durma burada doğru varsayılan.** Bekliyorlar mı,
  yoksa mikrofona dokunup mu durduruyorlar; düşüncelerinin ortasında kesiyor mu?

## MVP Scope

**İçinde:**

- "Yalnız sesli klavye" ayarı. Açıkken klavye, harf tuşları yerine paneli
  gösterir.
- Solo düzeni ve üç durumu (hazır, dinliyor, gözden geçir); dört tuş mevcut
  davranışlara bağlı:
  - Klavye: normal düzene geçer.
  - Emoji: mevcut emoji menüsünü açar.
  - Geri al: `LastDictation`'ı kullanır.
  - Gönder: otomatik Enter'ın kullandığı editör eylemi.
- Çeyrek hedefler, etiketler, okunur durum ve ipucu metni, açıkça pasif Gönder.
- Dört durum için ses ve titreşim.
- ~~Panel açıkken otomatik Enter kapalı: gözden geçirme adımı Gönder'dir.~~ **Değişti (2026-12-12):** "Dikte bitince Enter'a bas" ayarı açıksa panel de dikte bitince gönderir.

**Dışında:** aşağıdaki liste.

## Not Doing (and Why)

- **Metni panelde göstermek (B):** ilk varsayım test edilene kadar bilerek
  ertelendi. O test başarısız olursa ilk eklenecek şey bu.
- **Sesli geri okuma (C):** yavaş, kalabalıkta rahatsız edici; bu kullanıcıdan
  daha zayıf görenler için.
- **Sesli komutlar ("gönder", "geri al"):** diktenin kendisiyle çakışıyor; v1'de
  yalnız tuşlar.
- **TalkBack öncelikli tasarım:** hedef kullanıcı ekran okuyucu kullanmıyor.
  Temel etiketler yine var; TalkBack bozulmaz ama ona göre ayarlanmaz.
- **Hareketle denetim (kaydırınca gönder):** keşfedilmesi zor, zayıf görüşle
  geri bildirimini görmek de zor.
- **Panelde dil değiştirici:** emoji tuşu için kaldırıldı; dil ayarlarda kalıyor.
- **Yeni renk, daha yüksek panel, yatay düzen:** brief'in sınırları geçerli;
  okunaklılık boyuttan ve mevcut token'lardan geliyor.

## Open Questions

- ~~**Geri alma kapsamı**~~ — **Karar (2026-12-12): hepsi birden.** Paneldeki
  Geri al tek basışta, panel açıldığından ya da son Gönder'den beri girilen her
  şeyi (bütün dikteler ve aradaki emojiler) siler. İmleç o noktanın gerisine
  taşınmışsa ya da metin seçiliyse `Ctrl+Z`'ye düşer. Eylem çubuğundaki undo
  tuşu bugünkü gibi yalnız son dikteyi geri alır. Ayrıntı: `tasks/plan.md`.
- **Geri dönüş:** Klavye tuşu harf düzenine geçtikten sonra kullanıcı sesli
  panele nasıl döner? Mikrofon tuşuyla mı, yoksa bir sonraki metin alanı
  açıldığında kendiliğinden mi?
- **Emojiden sonra:** Emoji seçilince sesli panel geri mi gelir, emoji menüsü
  açık mı kalır?
- **Başlangıç durumu:** Panel açılır açılmaz dinlemeye mi başlamalı, yoksa
  mikrofona dokunulmasını mı beklemeli?
