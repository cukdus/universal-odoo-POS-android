# SaJa POS — Aplikasi Kasir Android untuk Odoo

Aplikasi kasir Android **native Kotlin** untuk Odoo POS, dengan dukungan
**printer termal Bluetooth (ESC/POS)**, **absensi karyawan**, dan
**pendapatan harian**. Dibuat untuk Distro SaJa, tapi dirancang generik:
server Odoo apa pun bisa dipakai dengan memasukkan URL-nya saat pertama
kali aplikasi dibuka.

- Package: `id.distrosaja.pos`
- Bahasa: Kotlin (native Android, XML views — bukan Jetpack Compose)
- minSdk 26 · targetSdk / compileSdk 34
- Odoo yang dipakai saat pengembangan: **Odoo 19 Community**
  (`19.0-20260817`), Distro SaJa — https://distrosaja.id

## Alur aplikasi

1. **Onboarding** — pertama kali dibuka, aplikasi meminta **URL server
   Odoo** lalu menyimpannya. URL yang sama dipakai untuk semua Odoo
   lain, jadi aplikasi ini bisa dipakai pemilik Odoo mana pun.
2. **Login** — username + password + nama database Odoo.
3. **Pilih perusahaan / POS** — aplikasi membaca dulu perusahaan
   (multi-company) yang punya konfigurasi POS di server itu, lalu
   pengguna memilih unit bisnis dan Point of Sale yang dipakai.
4. **Setting printer** — pilih perangkat Bluetooth, ukuran kertas
   **58mm / 80mm**, tes cetak. Bisa dikonfigurasi ulang kapan saja
   dari menu Setting.
5. **Kasir** — cari produk, keranjang, bayar Tunai/Bank, hitung
   kembalian, cetak struk otomatis (ESC/POS) + cetak ulang.
6. **Absensi** — penjaga toko absen masuk/pulang dari aplikasi yang
   sama, memakai modul absensi bawaan Odoo (`hr.attendance`).
7. **Pendapatan hari ini** — total penjualan hari itu dari sesi POS
   yang sedang berjalan, dipecah per metode bayar (Tunai/Bank) plus
   total keseluruhan.
8. **Mode offline** — order disimpan dulu kalau internet putus,
   terkirim otomatis begitu online lagi.

## Model Odoo yang dipakai

| Fitur | Model / field |
| --- | --- |
| Koneksi & login | `/web/version`, `/jsonrpc` (`authenticate`) |
| Perusahaan & POS | `res.company`, `pos.config` |
| Produk & harga | `product.product` (`lst_price` = harga jual varian) |
| Order & pembayaran | `pos.order`, `pos.session`, `pos.payment` |
| Absensi | `hr.employee`, `hr.attendance` (`employee_id`, `check_in`, `check_out`) |
| Harga konsinyasi | `product.supplierinfo` (85% harga jual, per varian bila perlu) |

Catatan harga varian: `product.product.list_price` adalah field terkait
(related) ke harga template dan **tidak** memuat `price_extra` atribut.
Harga jual varian yang benar adalah **`lst_price`**.

## Status versi

Lihat [CHANGELOG.md](CHANGELOG.md). Versi terakhir saat README ini
ditulis: **v0.3.0** (6 Des 2026) — kasir berfungsi penuh (produk,
keranjang, bayar Tunai/Bank, order dibuat di Odoo via `sync_from_ui`,
struk ESC/POS via Bluetooth, antrean offline) dan setting printer
nyata (pilih printer Bluetooth, kertas 58/80mm, tes cetak). Yang
masih placeholder: absensi dan dashboard pendapatan harian.

File APK hasil build dicatat per versi di CHANGELOG.md (nama file,
ukuran, SHA-256). APK adalah build debug (signed dengan debug keystore
di `manual-build/debug.keystore`, bukan keystore rilis).

## Build

### Cara normal (di mesin pengembangan biasa)

```bash
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

### Cara manual (tanpa Gradle daemon)

Dipakai saat Gradle daemon tidak bisa jalan (misalnya di sandbox yang
memblokir koneksi TCP internal Gradle). Lihat
[BUILD_ENV.md](BUILD_ENV.md) dan [BUILD_LOG.md](BUILD_LOG.md):

```bash
bash manual-build/build.sh
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Persyaratan: JDK 17, Android SDK (platform android-34, build-tools
34.0.0). `manual-build/build.sh` memakai `aapt2` → `kotlinc` → `d8` →
`zipalign` → `apksigner`.

## Struktur proyek

```
app/src/main/java/id/distrosaja/pos/
  MainActivity.kt   # navigasi + semua layar
  OdooClient.kt     # client JSON-RPC Odoo (koneksi, login, search_read)
  Prefs.kt          # penyimpanan preferensi (DataStore)
  SecureStore.kt    # penyimpanan kredensial
manual-build/       # skrip build manual + pom Maven untuk dependensi
BUILD_ENV.md        # toolchain & environment build
BUILD_LOG.md        # log pembangunan per tanggal
CHANGELOG.md        # riwayat versi + APK
```

## Yang belum / keputusan terbuka

- Identifikasi karyawan saat absen: pilih nama dari daftar, atau pakai
  PIN supaya tidak bisa absen atas nama orang lain (belum diputuskan).
- Uji cetak di printer termal fisik (merek/model printer menentukan
  penyesuaian ESC/POS).
- Aplikasi belum pernah di-install di perangkat Android fisik.
- Build Gradle normal tidak jalan di VM sandbox ini (daemon Gradle
  butuh TCP loopback yang diblokir) — lihat BUILD_LOG.md §2.

## Lisensi

Belum ditentukan.
