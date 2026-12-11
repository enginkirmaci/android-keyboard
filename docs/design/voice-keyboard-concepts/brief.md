# Sesli Klavye — Üç Yön

## Problem cümlesi

**How might we** — mevcut klavyenin görsel dilini hiç bozmadan, harf tuşlarını tamamen kaldırıp tek büyük mikrofonu merkeze alarak konuşmayı tek ve belirgin bir eylem yapabiliriz?

## Önerilen yön

Üç konsept de aynı tuvali paylaşıyor: `#121418` panel, `#1F2125` yardımcı tuşlar, tek `#AAC8F9` vurgu, DM Sans, 15–30 px köşe yarıçapı. Değişen şey, mikrofonun etrafındaki yapı.

- **Solo** — varsayılan. Tek odak, dört köşede dört yardımcı. Kısa dikte için en hızlı okunan yön.
- **Deck** — uzun dikte. Ses seviyesi ve süre güven verir; alt ray'daki geri al / duraklat / iptal, ekrandan çıkmadan düzeltmeye izin verir.
- **Halo** — tek elle kullanım. Halka oturumun tamamını anlatır; mikrofon durunca ✓'ye dönüşür, ayrı bir bitir tuşu gerekmez.

Henüz tek bir kazanan seçmedim; üçü de aynı ürünün farklı anlarına cevap veriyor. Solo'yu varsayılan, Deck'i uzun dikte, Halo'yu "hızlı not" akışı için öneriyorum.

## Kararlar

- **Dikte metni üstteki metin alanında görünüyor.** Panel metni tekrarlamıyor; yalnızca durum (süre / kelime sayısı) ve kapanış eylemini taşıyor. Bu yüzden Deck'teki canlı transcript kaldırıldı, kelime sayısına dönüştü. Metin alanı canlı güncellendiği için ayrı bir "insert" adımı yok; ✓ oturumu kapatıyor.
- **Kayıt modu: dokun–dokun** (mevcut davranış). Basılı tut–bırak uygulama ayarıyla yönetilecek; tasarımda mod değiştirici yok, mikrofon her iki modda da aynı.

## Doğrulanacak varsayımlar

- [ ] Kayıt modu dokun–dokun olduğunda mikrofonun kendisi tek başına yeterince açık; ayrı bir "başlat" tuşu gerekmiyor. → 5 kişiyle ilk-dokunuş testi.
- [ ] Canlı metin panelde olmadığı için kelime sayısı yeterli geri bildirim veriyor. → dikte bitiminde "kaç kelimeydi?" sorusu.
- [ ] Kısa diktede 3 yardımcı (geri, dil, iptal) yeterli; düzeltme ihtiyacı kayıt uzadıkça artıyor. → 60 sn'lik dikte testi, "geri al" dokunuş sayısı.
- [ ] Halka, 60 sn kayıt limitini sayı okumadan anlatıyor. → 5 sn'lik hızlı testte "ne kadar kaldı?" sorusu.
- [ ] Canlı metin varken ✓ ile kapatmak, oturumu otomatik kapatmaktan daha kontrollü. → iki prototip, kapanış süresi ve yanlış kapanış sayısı.

## MVP (bu teslim)

- 3 konsept × 3 durum: hazır / dinliyor / bitir. Panel 472×362, sunum 1560 px.
- Metin alanı panelin dışında; artifact'lar yalnızca klavye panelini gösteriyor.
- Aynı token seti ve aynı ikon dili; 4 / 6 / 3 yardımcı tuş. Harf tuşu yok.
- Kendi kendine yeten HTML artifact'ları: font, renk, durumlar ve mikro hareketler gömülü.
- Sadece görsel. Mikrofon izni, STT, metin düzenleme akışı yok.

## Yapmayacaklarımız

- Yeni renk, font, gölge ya da cam efekti — referans klavyenin dışına çıkmıyoruz.
- Harf, sayı, emoji tuşları; klavye yüksekliğinde responsive değişiklik.
- Gerçek ses dalgası verisi, kayıt animasyonu prototipi, STT entegrasyonu.
- Hata durumları (izin reddi, çevrimdışı), onboarding, ayarlar ekranı.

## Açık sorular

- Dikte bitince oturum otomatik mi kapanacak, kullanıcı ✓'ye mi basacak?
- Dil değişimi kayıt sırasında yapılabilir mi, yoksa kayıt bitince mi?
- Tek elle kullanım hedefi var mı; sağ/sol el?
- Kelime sayısı yerine süre mi gösterilsin (özellikle Deck'te)?
