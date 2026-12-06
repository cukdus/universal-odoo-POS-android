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
   Sejak v0.6.0 onboarding hanya sekali: buka aplikasi berikutnya
   langsung ke Login (langkah 2), dan sesudah login langsung ke
   Kasir bila unit bisnis/POS/printer sudah dipilih.
2. **Login** — username + password + nama database Odoo.
3. **Pilih perusahaan / POS** — aplikasi membaca dulu perusahaan
   (multi-company) yang punya konfigurasi POS di server itu, lalu
   pengguna memilih unit bisnis dan Point of Sale yang dipakai.
4. **Setting printer** — pilih perangkat Bluetooth, ukuran kertas
   **58mm / 80mm**, tes cetak. Bisa dikonfigurasi ulang kapan saja
   dari menu Setting.
5. **Kasir (ala POS web Odoo)** — grid produk bergambar (foto dari
   Odoo, placeholder huruf awal bila kosong), bar kategori POS,
   keranjang dengan tombol − / + / Diskon / Hapus, pelanggan,
   diskon per baris, barcode (ketik/scan lalu Enter), daftar
   pesanan sesi + detailnya, bayar Tunai/Bank, hitung kembalian,
   cetak struk otomatis (ESC/POS) + cetak ulang. Layout
   menyesuaikan orientasi: landscape = grid kiri + keranjang
   kanan, portrait = grid atas + keranjang bawah.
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
| Produk, gambar & harga | `product.product` (`lst_price`, `image_128`, `barcode`, `default_code`), `product.template.pos_categ_ids` |
| Kategori POS | `pos.category` (`id`, `name`) |
| Pelanggan | `res.partner` (cari nama/telepon; tanpa filter customer_rank — semua partner di sini rank 0) |
| Order & pembayaran | `pos.order`, `pos.order.line`, `pos.session`, `pos.payment` |
| Absensi | `hr.employee`, `hr.attendance` (`employee_id`, `check_in`, `check_out`) |
| Harga konsinyasi | `product.supplierinfo` (85% harga jual, per varian bila perlu) |

Catatan harga varian: `product.product.list_price` adalah field terkait
(related) ke harga template dan **tidak** memuat `price_extra` atribut.
Harga jual varian yang benar adalah **`lst_price`**.

## Status versi

Lihat [CHANGELOG.md](CHANGELOG.md). Versi terakhir saat README ini
ditulis: **v0.6.0** (6 Des 2026) — struk cetak kini sama dengan struk
POS web Odoo (nama + alamat/kontak perusahaan dari res.company,
header/footer dari pos.config, "No. Struk:" + tanggal WIB, nama
kasir, Subtotal bila ada diskon, tanpa baris Pajak bila pajak 0);
unit bisnis, POS, dan printer dipilih sekali saja — buka aplikasi
berikutnya langsung ke Login, sesudah login langsung ke Kasir;
ikon launcher baru (struk hijau) dan bisa diganti di Settings
(pilihan bawaan Struk/Keranjang/Toko, atau gambar sendiri sebagai
logo di aplikasi + shortcut layar utama).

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

**Ikon launcher:** 18 file PNG ikon (`mipmap-*/ic_launcher*.png`
dan `drawable/ic_launcher_foreground*.png`) adalah artifact yang
digenerate — tidak di-commit, karena jalur push ke GitHub hanya
menerima file teks. Cukup jalankan build: `build.sh` otomatis
menjalankan `manual-build/icons/make_icons.py` bila ada PNG yang
hilang (butuh Pillow: `pip install Pillow`), atau jalankan generatornya
langsung. Desain ikon tidak berubah bila PNG sudah ada.

## Struktur proyek

```
app/src/main/java/id/distrosaja/pos/
  MainActivity.kt       # navigasi + semua layar (kasir, pelanggan, pesanan sesi)
  OdooClient.kt         # client JSON-RPC Odoo (koneksi, login, search_read)
  ProductGridAdapter.kt # grid produk bergambar (LruCache)
  CartAdapter.kt        # baris keranjang (- / + / Disc / Hapus)
  ShopProduct.kt        # produk + gambar + kategori POS
  ProductImage.kt       # decode base64 image_128, filter kategori, barcode
  Cart.kt               # keranjang + diskon per baris
  PosOrderDict.kt       # dict sync_from_ui (diskon + pelanggan)
  PendingOrders.kt      # antrean offline (diskon + pelanggan)
  Receipt.kt            # struk ESC/POS (diskon + pelanggan)
  Attendance.kt         # logika absensi (UTC Odoo <-> WIB, status hari ini)
  Revenue.kt            # agregasi pendapatan per metode bayar
  Prefs.kt              # penyimpanan preferensi (SharedPreferences)
  SecureStore.kt        # penyimpanan kredensial (Keystore)
manual-build/           # skrip build manual + pom Maven untuk dependensi
  tests/LogicTests.kt   # tes logika JVM (177 assert di v0.6.0)
BUILD_ENV.md            # toolchain & environment build
BUILD_LOG.md            # log pembangunan per tanggal
CHANGELOG.md            # riwayat versi + APK
```

## Yang belum / keputusan terbuka

- Ikon launcher bisa diganti ke gambar sendiri? Tidak — Android
  tidak mengizinkan launcher icon diganti ke bitmap sembarang saat
  aplikasi jalan. Yang bisa: tiga ikon bawaan (Struk/Keranjang/Toko)
  lewat activity-alias, dan gambar sendiri dipakai sebagai logo di
  dalam aplikasi + shortcut layar utama (Settings > "Ubah Ikon
  Aplikasi").
- Identifikasi karyawan saat absen: pilih nama dari daftar, atau pakai
  PIN supaya tidak bisa absen atas nama orang lain (belum diputuskan).
- Tutup sesi dari aplikasi: sengaja TIDAK dibuat — method penutup
  sesi tidak bisa diverifikasi secara read-only, dan penutupan
  mem-posting sesi ke akuntansi. Tutup sesi dari POS web Odoo.
- Belum ada di aplikasi (ada di POS web Odoo): diskon global
  per order (baru diskon per baris), multi-pembayaran dalam satu
  order (baru satu metode), edit/refund order yang sudah dibayar,
  pembayaran sebagian / piutang pelanggan (Customer Account),
  pajak non-0% dihitung di server (aplikasi memakai taxes_id produk
  seperti sebelumnya), stok per produk di tile, scan barcode via
  kamera (baru ketik/manual + scanner keyboard-wedge), mode
  kasir offline penuh (produk dimuat dari server saat buka kasir).
- Desain tampilan: lanjut kode dulu, Figma nanti untuk polish
  (keputusan pemilik 6 Des 2026).
- Build Gradle normal tidak jalan di VM sandbox ini (daemon Gradle
  butuh TCP loopback yang diblokir) — lihat BUILD_LOG.md §2.

## Lisensi

Belum ditentukan.
