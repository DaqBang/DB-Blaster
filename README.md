# DB Blaster

App Android untuk hantar mesej WhatsApp / WA Business ke senarai pelanggan sendiri.

## Build (dari telefon, tanpa PC)

1. Buat repo baru di GitHub, upload semua fail dalam folder ini (termasuk `.github/`).
2. Tab **Actions** → workflow **Build APK** jalan sendiri setiap kali push.
3. Siap (~4 min) → buka run → muat turun artifact `DBBlaster-apk` → pasang APK.

## Guna

1. **Hidupkan Accessibility** → pilih *DB Blaster* → ON.
   Android 13+: kalau butang kelabu, pergi Tetapan → Apps → DB Blaster → ⋮ → *Allow restricted settings* dulu.
2. (Pilihan) **Pengesan STOP**: pelanggan yang balas STOP masuk senarai opt-out secara automatik.
3. Import CSV (`nama,nombor`) atau tampal senarai. Nombor `012-3456789` ditukar jadi `60123456789`.
4. Tulis mesej. `{nama}` = nama pelanggan, `{Hai|Salam|Hello}` = pilih rawak.
5. Pilih WhatsApp atau WA Business, tetapkan jeda & had harian, tekan **MULA KEMPEN**.
6. Biarkan skrin hidup dan telefon tidak berkunci. Set skrin tamat masa ke 10–30 minit.

## Skrin lain

- **Hantar Terus**: hantar ke satu nombor tanpa simpan kenalan. Boleh tekan Send automatik.
- **Chatbot**: balas ikut kata kunci (cth. `harga, price` → senarai pakej). `*` = balasan lalai.
  Mesej alu-aluan dihantar sekali kepada penghantar baru. Perlu *Pengesan STOP & Chatbot* hidup.
  Chat group diabaikan.
- **WA Web**: WhatsApp Web dalam app. Menu *Mula kempen* hantar senarai yang sama tanpa app WhatsApp
  (teks sahaja). Sesuai untuk tablet / telefon kedua. Log masuk guna *Log masuk dengan nombor telefon*.
- **Mod Laju** (skrin utama): jeda 3–8 s. Lebih cepat, risiko ban lebih tinggi.

## Cara ia berfungsi

- Teks sahaja: buka `api.whatsapp.com/send?phone=..&text=..` dalam WhatsApp, tekan Send.
- Dengan gambar: kongsi gambar + kapsyen terus ke chat nombor tu (`jid`), tekan Send.
- Selepas setiap mesej: balik ke Home, tunggu jeda rawak, sambung seterusnya.
- Nombor bukan pengguna WhatsApp atau tiada respons 25 saat → ditanda *gagal*, terus ke nombor seterusnya.
- Accessibility hanya membaca skrin `com.whatsapp` dan `com.whatsapp.w4b`.

## Tetapan lalai

Jeda 25–60 s, had 150/hari, footer STOP hidup.

## Struktur

```
app/src/main/java/com/ketick/blaster/
  MainActivity.kt     UI
  AutoSendService.kt  enjin kempen + klik Send
  ReplyListener.kt    kesan balasan STOP + chatbot auto-reply
  DirectMessageActivity.kt  Hantar Terus
  ChatbotActivity.kt  peraturan chatbot + mesej alu-aluan
  WebWhatsappActivity.kt    WA Web + kempen melalui web
  Ui.kt               pembantu bina skrin
  Db.kt               SQLite: contacts, optout, rules, seen
  Util.kt             format nombor, template, tetapan
```
