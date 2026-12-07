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
2. **Login** — sejak v0.7.0, login untuk pemakaian sehari-hari
   adalah **PIN kasir** seperti halaman login POS web Odoo: pilih
   nama kasir, masukkan PIN di pad numerik. Sejak v0.13.0 PIN
   ditampilkan di **satu field** (digit tampil sebagai "•",
   seperti Figma) — bukan lagi kotak per digit — karena panjang
   PIN tiap pekerja tidak diketahui. Panggilan API Odoo tetap
   memakai akun service yang tersimpan; PIN hanya menandai siapa
   yang menjaga kasir (nama kasir dipakai di struk "Served by"
   dan ditandai "— Anda" di Absensi). PIN mentah tidak pernah
   disimpan/di-log — yang di-cache hanya hash SHA-256-nya untuk
   login offline. Kasir tanpa PIN tampil "Belum ada PIN" dan tidak
   bisa login PIN. **"Login dengan password"** tetap ada sebagai
   fallback (layar PIN dan Settings) untuk login pertama / akun
   pemilik. "Ganti Kasir" di layar Kasir mengganti kasir dengan
   satu ketukan.
3. **Pilih perusahaan / POS** — aplikasi membaca dulu perusahaan
   (multi-company) yang punya konfigurasi POS di server itu, lalu
   pengguna memilih unit bisnis dan Point of Sale yang dipakai.
4. **Setting printer** — pilih perangkat Bluetooth, ukuran kertas
   **58mm / 80mm**, tes cetak. Bisa dikonfigurasi ulang kapan saja
   dari menu Setting.
5. **Kasir (ala POS web Odoo)** — grid produk bergambar (foto dari
   Odoo, placeholder huruf awal bila kosong), bar kategori POS,
   keranjang dengan tombol − / + / Diskon / Hapus (ikon), pelanggan,
   diskon per baris, barcode (ketik/scan lalu Enter), daftar
   pesanan sesi + detailnya, bayar Tunai/Bank lewat **modal
   pembayaran** (total, pilihan Tunai/Bank, uang diterima +
   pratinjau kembalian, tombol "Bayar & Cetak Struk"), cetak
   struk otomatis (ESC/POS) + cetak ulang. Layout menyesuaikan
   orientasi: landscape = grid kiri + keranjang kanan (hanya
   daftar barang yang bergulir), portrait = grid atas + sheet
   keranjang bawah yang bisa ditarik sampai 2/3 layar. Produk
   dimuat sekali per sesi aplikasi dan dipakai ulang saat rotasi
   atau kembali dari halaman lain (tanpa muat ulang dari server);
   saklar "Tampilkan barang habis" menyembunyikan produk yang
   stoknya 0 di semua varian; kotak pencarian punya tombol ×.
6. **Absensi** — penjaga toko absen masuk/pulang dari aplikasi yang
   sama, memakai modul absensi bawaan Odoo (`hr.attendance`).
7. **Pendapatan hari ini** — total penjualan hari itu dari sesi POS
   yang sedang berjalan, dipecah per metode bayar (Tunai/Bank) plus
   total keseluruhan.
8. **Mode offline** — order disimpan dulu kalau internet putus,
   terkirim otomatis begitu online lagi.
9. **Pesanan web (v0.11.0)** — ikon lonceng + badge di header kasir
   menunjukkan pesanan dari website yang perlu diproses; halaman
   Pesanan punya tab "Pesanan Web" (dikelompokkan: perlu diproses /
   menunggu pembayaran / terkirim / dibatalkan) dan detail pesanan
   web berisi data pelanggan (telepon, email, alamat kirim) +
   tombol "Cetak Slip" untuk slip pengepakan. Read-only: aplikasi
   tidak mengubah status pesanan web.

## Model Odoo yang dipakai

| Fitur | Model / field |
| --- | --- |
| Koneksi & login | `/web/version`, `/jsonrpc` (`authenticate`) |
| Perusahaan & POS | `res.company`, `pos.config` |
| Produk, gambar & harga | `product.product` (`lst_price`, `image_128`, `barcode`, `default_code`), `product.template.pos_categ_ids` |
| Kategori POS | `pos.category` (`id`, `name`) |
| Pelanggan | `res.partner` (cari nama/telepon; tanpa filter customer_rank — semua partner di sini rank 0) |
| Order & pembayaran | `pos.order`, `pos.order.line`, `pos.session`, `pos.payment` |
| Pesanan web (v0.11.0) | `sale.order` (`delivery_status`, `state`, `partner_shipping_id`), `sale.order.line`, `res.partner` — **read-only**; muat best-effort karena akun kasir mungkin tidak punya akses baca `sale.order` (lihat CHANGELOG v0.11.0) |
| Absensi | `hr.employee`, `hr.attendance` (`employee_id`, `check_in`, `check_out`) |
| Login PIN kasir | `hr.employee` (`pin` — dibaca untuk di-hash, tidak pernah disimpan mentah) |
| Desain struk | **Desain milik aplikasi** (Settings > "Desain Struk", tersimpan di Prefs) — data toko tetap dari Odoo: nama/alamat/kontak dari `res.company`, teks header/footer awal dari `pos.config.receipt_header` / `receipt_footer`. `pos.receipt.design` **tidak lagi dibaca** sejak v0.8.0 (modul Receipt Designer pihak ketiga; pemilik Odoo lain mungkin tidak punya) |
| Harga konsinyasi | `product.supplierinfo` (85% harga jual, per varian bila perlu) |

Catatan harga varian: `product.product.list_price` adalah field terkait
(related) ke harga template dan **tidak** memuat `price_extra` atribut.
Harga jual varian yang benar adalah **`lst_price`**.

## Status versi

Lihat [CHANGELOG.md](CHANGELOG.md). Versi terakhir saat README ini
ditulis: **v0.15.3** (7 Des 2026) — perbaikan 3 cacat UI dari tes
pemilik atas v0.15.2 di tablet: tombol "Pelanggan" jadi putih-abu
(putih + stroke Grey4, satu sistem pill 44dp/15sp/16dp dengan chip
kategori dan chip varian); chip varian di modal kini membungkus ke
beberapa baris (FlowLayout buatan sendiri — Flexbox tidak tersedia
di build manual) sehingga semua varian terbaca, tidak ada yang
terpotong atau terjepit; baris "Total: RpX" di keranjang kini di atas
band Grey5 yang sedikit lebih gelap (sheet portrait + jendela
landscape, satu layout). Versi sebelumnya **v0.15.2** (7 Des 2026) — perbaikan 6 cacat UI dari tes
pemilik atas v0.15.1 di tablet: baris keranjang di-regroup (kuantitas
kiri, Disc + trash kanan, pill Disc padding 16dp); tile produk
landscape kini kartu vertikal yang sama dengan portrait; "Cetak Ulang"
jadi ikon printer 48dp + semua baris pesanan padding sisi 16dp yang
sama; margin halaman 16dp + satu header yang sama di semua layar
dalam (Pesanan kini dapat headernya kembali — lonceng/menu dulu
melewati `showScreen`); login tanpa bar header dan logo SAJA di
tengah di semua varian; tombol Muat Ulang + Kembali sebaris di
Pendapatan dan Absensi. Versi sebelumnya **v0.15.1** (7 Des 2026) —
perbaikan 9 cacat UI dari tes pemilik atas v0.15.0 di tablet +
keranjang landscape penuh tanpa jarak dengan header: modal
Pembayaran lebar eksplisit (90% layar, maks 560dp, sama di portrait
+ landscape); tile produk bertinggi tetap (nama/harga/varian/badge)
sehingga tidak ada yang tumpang tindih dan badge tidak terpotong;
search putih + border Grey4;
tombol Bayar pindah ke baris bawah di samping trash; tombol
"Pelanggan"; login portrait rapi (padding 16dp, tombol disabled
biru/hijau muda, hint PIN tanpa letter-spacing); sudut atas foto
tile melengkung mengikuti kartu; margin halaman 16dp di semua layar
(menggantikan edge-to-edge v0.14.1; sheet keranjang tetap
full-bleed); keranjang landscape menempel di bawah header tetap
sampai bawah layar. Tinggi collapsed sheet 104dp → 84dp. Versi
sebelumnya **v0.15.0** (7 Des 2026) — keranjang jadi expandable:
portrait = bottom sheet in-layout mirip video referensi (collapsed
hanya handle + baris ringkasan jumlah barang + total + Bayar,
expanded naik sampai di bawah header tetap dengan latar meredup,
drag + snap ke keadaan terdekat, full kiri-kanan); landscape =
panel kanan tetap dihapus, grid full-width (HP 3 → 5 kolom, tablet
5 → 8 kolom), keranjang jadi floating icon biru + badge merah jumlah
barang di kanan bawah — ketuk membuka jendela melayang (baris
keranjang + ringkasan + Bayar). Bayar bisa dari baris ringkasan
tanpa expand dulu (v0.15.0; di v0.15.1 Bayar pindah ke baris bawah
di samping trash, jadi sheet harus di-expand dulu). Sebelumnya v0.14.2: HOTFIX force close saat
aplikasi dibuka ulang (cold start): tiga link teks layar login
PIN (`btn_pin_retry`, `btn_password_login`, `btn_back`) masih
di-cast ke `Button` padahal sudah `<TextView>` sejak v0.14.0 —
diperbaiki ke `TextView`, tampilan tidak berubah. Regression
test baru `manual-build/tests/ViewCastTests.kt` memeriksa semua
164 cast `findViewById` terhadap tag XML-nya (gagal pada v0.14.1,
lolos setelah perbaikan). Sebelumnya v0.14.1: perbaikan slop UI
(tombol tidak lagi ALL CAPS, ikon vektor asli, chip tidak sempit)
+ edge-to-edge (tanpa margin halaman), header kasir tetap (fixed)
di SEMUA orientasi — logo SAJA + sesi + lonceng + ☰ tetap lengkap —
dan kotak pencarian + chip kategori ikut di-scroll di dalam
ScrollView bersama grid produk. Visual saja — PIN single-box
SHA-1, stok, lonceng, cache offline, dan semua perilaku
v0.10.0–v0.14.0 tidak berubah. Struk cetak tidak berubah.
Struk cetak tidak berubah. Logo struk tetap **di tengah**
dan border transparannya dipangkas sebelum di-scale (v0.8.1), jadi
tidak ada lagi jarak kosong yang jauh ke info toko (foto struk order
260-1-000007). Struk memakai **desain milik
aplikasi sendiri**, diatur di Settings > "Desain Struk" (toggle logo /
info toko / alamat / telepon / email / website / kasir / pelanggan /
QR / "Terima kasih", teks header & footer yang bisa diedit, pratinjau
teks live, tombol "Kembalikan ke Bawaan"). Ketergantungan pada
Receipt Design Odoo (`pos.receipt.design`, modul pihak ketiga)
**dihapus**: pemilik Odoo lain yang tidak memakai modul itu tetap
mendapat struk yang benar. Data toko (nama, alamat, kontak) tetap
diambil dari Odoo; teks header/footer Odoo hanya menjadi nilai awal
desain aplikasi.
Sebelumnya v0.7.2: logo struk pindah ke ESC \*
(karena printer pemilik tidak menangani raster GS v 0 — area logo
tercetak karakter acak di foto v0.7.1), nilai Odoo `false` tidak
lagi tercetak sebagai baris "false" (`optOdooString`), dan footer
tidak lagi kehilangan spasi di titik wrap (LF antar baris).
Sebelumnya v0.7.1: login PIN diperbaiki (daftar
kasir via `pos.session.load_data`, verifikasi SHA-1), logo struk
menghormati transparansi PNG, Company Info mengikuti desainer Odoo,
print
Bluetooth ditulis bertahap supaya tidak terpotong, dan blok QR
kini tercetak dari URL tiket `pos/ticket/validate?access_token=…`.
Struk dirender dari desain milik aplikasi (bukan lagi Receipt Design
Odoo); login sehari-hari memakai
**PIN kasir** (pilih nama + pad numerik, seperti login POS web
Odoo) dengan "Login dengan password" sebagai fallback.
Tetap berlaku dari v0.6.0: unit bisnis, POS, dan printer dipilih
sekali saja (buka berikutnya langsung ke Login), dan ikon launcher
bisa diganti di Settings.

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
  Receipt.kt            # struk ESC/POS (diskon + pelanggan) + slip pengepakan pesanan web (v0.11.0)
  ReceiptDesignSettings.kt  # desain struk milik aplikasi: toggle + teks + JSON
  BitImage.kt           # logo perusahaan -> bit-image ESC * (alpha dihormati)
  PinLogin.kt           # login PIN kasir: SHA-256, mode login, cache offline
  FlowRows.kt           # logika murni pemecah baris FlowLayout (v0.15.3)
  FlowLayout.kt         # ViewGroup pembungkus baris chip varian (v0.15.3)
  Attendance.kt         # logika absensi (UTC Odoo <-> WIB, status hari ini)
  Revenue.kt            # agregasi pendapatan per metode bayar
  WebOrder.kt           # pesanan web (sale.order): badge, grouping, status pill, alamat pelanggan (v0.11.0)
  DataCache.kt          # cache lokal pos_cache.json (produk, kategori, metode, sesi, pesanan, pesanan web)
  ShopDataStore.kt      # simpan data toko di memori per sesi aplikasi — rotasi/pindah halaman tanpa muat ulang (v0.12.0)
  ProductFilter.kt      # filter grid: kategori + pencarian + saklar barang habis (v0.12.0)
  PaymentValidation.kt  # validasi modal bayar: tunai butuh uang ≥ total (v0.12.0)
  CashierMenu.kt        # item menu hamburger kasir
  Prefs.kt              # penyimpanan preferensi (SharedPreferences)
  SecureStore.kt        # penyimpanan kredensial (Keystore)
manual-build/           # skrip build manual + pom Maven untuk dependensi
  tests/LogicTests.kt   # tes logika JVM (497 assert di v0.15.3)
  tests/ViewCastTests.kt # tes regresi cast view (173 checks, v0.15.1)
  tests/LayoutTests.kt  # tes regresi layout statis (136 checks, v0.15.3)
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
- Identifikasi karyawan saat absen: pilih nama dari daftar; kasir
  yang login dengan PIN (v0.7.0) ditandai "— Anda" di daftar
  absensi. PIN khusus absensi (supaya tidak bisa absen atas nama
  orang lain) tidak dibuat — PIN login kasir sudah mengidentifikasi
  siapa yang menjaga kasir.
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
