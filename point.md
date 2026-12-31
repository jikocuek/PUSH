# Catatan Diskusi: Proyek PUSH

Untuk lanjut di akun lain: unggah file ini bersama `PUSH-v11_8-full.zip`, lalu tulis "lanjutkan dari point.md".

## Tentang proyek
- Aplikasi Android "PUSH" (`com.jikocuek.push`), Kotlin + Jetpack Compose, untuk push file/ZIP dari HP ke GitHub
- APK di-build oleh GitHub Actions (`.github/workflows/build.yml`)

## Preferensi
- Setiap poin diskusi dicatat di point.md, terutama sebelum limit token

## 31 Des 2026: v11.7 ke v11.8
Permintaan: Streak Pet dengan animasi lebih hidup, efek realistis, dan preview GIF.

Dikerjakan:
- File baru `app/src/main/java/com/gitpush/app/ui/PetArt.kt`: semua gambar dan animasi pet
- `screens/Pet.kt`: jam animasi, sentuhan, balon kata, adegan 240dp
- Animasi: napas, kedip, lirikan, telinga, ekor, menguap, melambai, lompat squash-stretch, tidur (23.00-05.00)
- Efek: langit sesuai jam, api streak, kunang-kunang, aura, sayap, halo, mahkota, ledakan evolusi
- `versionName` 11.8, `RILIS.md` diperbarui
- Setelan "animasi" dan "haptik" tetap dihormati; logika hitung streak tidak diubah

Status:
- [x] Kode dan preview GIF selesai
- [ ] APK belum di-build (perlu push ke GitHub)
- [ ] Belum diuji di HP (kelancaran dan baterai)

Catatan preview: GIF dirender di komputer dari kode `PetArt.kt` dengan tiruan API Compose; kartu, teks, dan angka hari di sekitarnya hanya contoh.
