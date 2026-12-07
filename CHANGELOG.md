# Changelog — SaJa POS (`id.distrosaja.pos`)

Format: versi, tanggal, isi, dan APK hasil build (nama file, ukuran,
SHA-256) supaya setiap versi terdokumentasi dengan jelas.

## v0.15.3 — 7 Desember 2026

**Perbaikan 3 cacat UI dari tes pemilik atas v0.15.2 di tablet
(2 foto modal varian + perintah ~20:39 WIB). Skill UIUX: antislop
(R-03/R-05/R-11/R-25, satu sistem) + design-taste-frontend. Hanya
visual/layout — logika (PIN SHA-1, stok, lonceng + pesanan web,
modal bayar, cache offline, struk, absensi, pendapatan, header
tetap kasir, sheet expandable, baris bawah keranjang, seleksi
varian) tidak berubah. Figma masih terblokir limit MCP Starter
(probe `get_metadata` ~20:45 WIB ditolak) — dikerjakan dari foto
pemilik + spek tertulis, tanpa retry.**

1. **Tombol "Pelanggan": putih-abu, padding lega, satu sistem pill
   dengan chip kategori** (perintah pemilik: "YES, restyle ke putih
   abu2", jarak border-ke-teks terlalu mepet, ukuran pill kategori
   harus sama dengan pill Pelanggan) — pill lama
   (PosButtonSmall + `btn_secondary`: isi Grey5 #E5E5EA tanpa
   stroke, radius 12dp, 13sp/36dp) hampir menyatu dengan latar
   Grey6 #F2F2F7; CHANGELOG v0.15.2 sudah mencatatnya sebagai
   observasi. Kini SATU sistem pill: tinggi min 44dp (R-03 tap
   target), teks 15sp, padding 16dp horizontal / 8dp vertikal,
   radius 18dp — dipakai tombol Pelanggan (style baru `PosPill` +
   drawable baru `pill_secondary.xml`: isi putih + stroke Grey4
   1dp, pressed Grey5), chip kategori (`chipFor` di MainActivity),
   dan chip varian. Tombol Pelanggan diubah di KEEMPAT varian
   layout kasir (portrait/landscape, HP/tablet). Guardrail:
   `PosButtonSmall` TIDAK diubah — tombol − / + / Disc di baris
   keranjang tetap memakainya.
2. **Modal varian: chip kini membungkus ke beberapa baris**
   (foto: modal "Athena Perfume", 6 varian) — portrait: hanya 4
   dari 6 chip terlihat, sisanya terpotong di tepi kanan dengan
   area kosong besar di bawah; landscape: chip terakhir terjepit
   sampai teksnya membungkus vertikal ("Britne y Fanta sy —").
   Akar masalah: tiap grup atribut memakai satu baris
   `LinearLayout` horizontal yang tidak bisa membungkus. Kini
   `FlowLayout` — ViewGroup pembungkus buatan sendiri
   (`FlowLayout.kt`, logika pemecah baris murni di `FlowRows.kt`)
   dengan jarak 12dp antar chip dan 8dp antar baris; anak diukur
   AT_MOST selebar baris, jadi chip yang sangat panjang pun
   mendapat barisnya sendiri, tidak pernah terjepit. Alasan tidak
   pakai Flexbox Google: build manual tidak punya resolusi
   dependensi (classpath hanya OkHttp/okio/JSON) — Flexbox tidak
   tersedia di sana, dan menambah library tidak layak demi satu
   container. Margin kanan 12dp per chip dihapus (diganti gap
   FlowLayout — kalau dipertahankan, jarak jadi 24dp). Chip varian
   ikut sistem pill (44dp, padding 16dp/8dp). Aturan stok nol tetap:
   varian habis abu-abu + tidak bisa dipilih; judul modal, kotak
   info "N varian cocok — pilih Varian.", tombol "Tambah ke
   Keranjang", dan "Batal" tidak berubah.
3. **Baris total keranjang: latar sedikit lebih gelap** (perintah
   pemilik) — "Total: RpX" kini di atas band Grey5 #E5E5EA
   (drawable baru `total_band_bg.xml`, radius 8dp, padding
   12dp/8dp), satu tingkat lebih gelap dari permukaan keranjang
   yang putih. `dialog_cart.xml` adalah satu layout yang dipakai
   sheet portrait DAN jendela landscape, jadi satu band menutup
   keduanya. Baris bawah (trash kiri + Bayar kanan, v0.15.1)
   TIDAK berubah.

**TDD:** `LayoutTests.kt` 101 → **136 checks** (35 baru: sistem
pill, FlowLayout, band total, plus guardrail PosButtonSmall +
baris bawah keranjang); `LogicTests.kt` 488 → **497 assert**
(9 baru: `FlowRows` — kosong, satu chip, muat satu baris,
bungkus di batas, pas-pasan, satu lebih, chip terlalu lebar
dapat baris sendiri, gap nol, kasus Athena 6 chip jadi 3 baris);
`ViewCastTests.kt` **173 checks, 0 gagal** (tidak ada id/tipe
view yang berubah); `audit_casts.py` OK. Tes ditulis DULU
(merah: 21 FAIL layout + `FlowRows` unresolved), lalu
implementasi, lalu hijau + build.

**Hasil build:** APK `app-debug.apk`, **4.108.360 byte**, SHA-256
622cf0c2811e5f737f5db300329f143b1262bd39449221909506859b08960f79,
versionName 0.15.3 / versionCode 24, sdkVersion:'26',
targetSdkVersion:'34', `apksigner verify` lolos. `aapt2 dump
resources`: `pill_secondary` + `total_band_bg` ada, style
`PosPill` ada, keempat varian `screen_cashier` ada;
`aapt2 dump xmltree`: band total teracu di `dialog_cart.xml`
terkompilasi; `FlowLayout` + `FlowRows` ada di `classes.dex`.
- TIDAK dilakukan: tidak ada push GitHub, tidak ada kirim
  WhatsApp (distribusi oleh parent agent setelah verifikasi
  independen). Figma tidak disentuh. Tidak ada perilaku/logika
  yang berubah.
- Belum bisa diverifikasi dari VM: tampilan ketiga perbaikan di
  layar nyata (pill Pelanggan putih-abu + padding lega + chip
  kategori sama besar; modal varian 6 chip membungkus rapi di
  portrait + landscape; band total Grey5 di sheet + jendela) —
  baru bisa dipastikan lewat uji pemilik di perangkat.

## v0.15.2 — 7 Desember 2026

**Perbaikan 6 cacat UI dari tes pemilik atas v0.15.1 di tablet
(6 foto beranotasi, ~20:13 WIB). Skill UIUX: antislop (R-03/R-05/
R-11/R-25, satu sistem) + design-taste-frontend. Hanya visual/layout
— logika (PIN SHA-1, stok, lonceng + pesanan web, modal bayar, cache
offline, struk, absensi, pendapatan, header tetap kasir, sheet
expandable, baris bawah keranjang) tidak berubah.**

1. **Baris keranjang: "Disc 0%" sempit + Disc/trash di tengah
   baris** (foto: jendela keranjang landscape, "A Way Days, L,
   − 1 + Disc 0% + trash" dilingkari panah ke kanan) — baris
   kedua kini DUA grup dengan spacer weight-1 di antaranya:
   kuantitas (− / jumlah / +) di KIRI, Disc + trash di KANAN.
   Pill Disc dapat padding horizontal eksplisit 16dp kiri-kanan
   (dulu teks menempel ke tepi pill — PosButtonSmall tidak
   menetapkan padding horizontal). Satu layout
   (`item_cart_line.xml`) dipakai sheet portrait + jendela
   landscape, jadi satu perbaikan menutup keduanya. Baris bawah
   (trash kiri + Bayar kanan, v0.15.1) TIDAK berubah.
2. **Tile produk landscape masih horizontal** (foto: kasir
   landscape, gambar kiri + teks kanan) — tile landscape kini
   kartu VERTIKAL yang SAMA dengan portrait: gambar di atas
   (100dp, sudut atas melengkung 10dp), nama 15sp/40dp + harga
   15sp/40dp + varian 18dp + badge 20dp di bawah. Struktur,
   spacing, dan tipografi identik (tes parity per register);
   yang berbeda hanya jumlah kolom grid (landscape tetap lebih
   banyak kolom). Drawable khusus landscape (`tile_bg_land`,
   `tile_image_bg_land`) dihapus — tidak lagi dirujuk. Tinggi
   tile seragam v0.15.1 dipertahankan (register tetap + INVISIBLE
   bukan GONE untuk slot kosong).
3. **"Cetak Ulang" terpotong di tepi kanan** (foto: Pesanan
   Kasir, pill baris pertama terpotong di tepi layar) — pill
   teks diganti tombol IKON printer (`ic_print.xml`, vektor
   Material baru, biru #007AFF seperti ikon lain, 48dp persegi
   sehingga tap target ≥ 44px dan lebar baris tidak lagi
   bervariasi seperti pill wrap_content). Cast di MainActivity
   diubah Button → ImageButton (audit cast tetap hijau).
   Penyebab yang sama menimpa pill "Bank" di Pendapatan (foto 6):
   SEMUA baris pesanan kini punya padding sisi 16dp yang sama
   (session + web + revenue) di dalam margin halaman 16dp yang
   sama — tidak ada pill/ikon yang bisa terpotong di tepi kanan.
4. **Margin + header tidak seragam antar halaman dalam** —
   Absensi dan Pendapatan (dan Company, Settings, Detail Pesanan,
   Login password, Onboarding, Desain Struk) TIDAK punya padding
   halaman sama sekali (konten menempel ke tepi layar, foto 4 +
   6), sementara Pesanan + Printer sudah 16dp. Kini SEMUA layar
   non-kasir memakai margin halaman 16dp yang sama + SATU header
   yang sama (logo 48dp + judul 28sp bold di `activity_main`,
   dengan margin atas kontainer 12dp). Akar masalah Pesanan tanpa
   header: lonceng + item "Pesanan" di menu ☰ memanggil
   `showSessionOrders()` langsung, melewati `showScreen` — header
   tetap GONE dari kasir. Keduanya kini lewat
   `showScreen(Routes.SESSION_ORDERS)`; tab Pesanan Web dari
   lonceng dibawa lewat flag `pendingSessionOrdersWebTab` yang
   dikonsumsi `showSessionOrders()`.
5. **Login: ada bar header + logo tidak di tengah** (foto:
   login landscape, "Login Kasir" dicoret merah, logo SAJA hijau
   di kiri atas kolom kiri) — bar header (`app_header`) kini
   disembunyikan untuk rute LOGIN juga (sebelumnya hanya kasir),
   di semua varian portrait + landscape, HP + tablet. Logo SAJA
   kini `center_horizontal` di kolom kiri landscape (portrait
   sudah di tengah — dipertahankan). Judul "Masuk sebagai kasir",
   subtitle, dropdown, field PIN, tombol Masuk, keypad, dan link
   bawah TIDAK berubah. Header layar lain tidak tersentuh
   (sembunyi hanya lewat kondisi rute di `showScreen`).
6. **Tombol bawah Pendapatan + Absensi bertumpuk** (foto 4 + 6:
   "Muat Ulang" dan "Kembali" full-width bertumpuk, ruang kosong
   besar di atasnya) — keduanya kini SEBARIS dalam satu
   `LinearLayout` horizontal (masing-masing weight 1, gap 8dp)
   di Pendapatan DAN Absensi. Satu layout per layar dipakai
   portrait + landscape, jadi satu baris memperbaiki kedua
   orientasi sekaligus.

**TDD:** `LayoutTests.kt` 49 → **101 checks** (52 baru: parity
tile portrait/landscape per register, regroup baris keranjang +
padding Disc, ikon cetak 48dp + tidak ada lagi pill "Cetak Ulang",
margin kanan baris pesanan, margin 16dp semua layar dalam,
header lewat showScreen + flag tab web, header login hilang +
logo tengah 4 varian, baris tombol satu-baris); ditulis dulu —
43/52 gagal sebelum perbaikan, lalu hijau. `LogicTests.kt` tetap
**489 assert lolos** (tidak ada file logika murni yang berubah);
`ViewCastTests.kt` **173 checks, 0 gagal**; `audit_casts.py` OK.
Figma: probe `get_metadata` ~20:15 WIB ditolak limit Starter —
tanpa retry; file Figma tidak disentuh.

- APK: `app-debug.apk`, 4.100.015 byte, SHA-256
  f2b069bbdceb94a0f3848457edc30738e6277566cccc36b881275f8829fde7ca.
- Verifikasi: badging `id.distrosaja.pos` versionCode 23
  versionName 0.15.2 sdkVersion 26 targetSdkVersion 34; apksigner
  verify lolos (1 signer); aapt2 dump resources: item_product_tile
  default + land (land: orientation vertikal, gambar 100dp,
  clipToOutline), item_session_order (ImageButton 48dp +
  ic_print), ic_print ada di APK, tile_bg_land /
  tile_image_bg_land TIDAK ada, screen_dashboard padding 16dp,
  logo login land layout_gravity center_horizontal, baris keranjang
  (spacer weight-1 + Disc padding 16dp).
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Catatan jujur: tampilan di layar nyata (Disc/trash di kanan
  dengan padding lega, tile landscape vertikal seperti portrait,
  ikon cetak di baris pesanan, header + margin seragam, login
  tanpa bar header dan logo tengah, tombol satu baris) TIDAK bisa
  diverifikasi di VM (tanpa emulator/perangkat) — bukti yang ada
  adalah tes statis + tes logika + build lolos. Pemilik
  memverifikasi di perangkat. Satu observasi dari foto 2 yang
  TIDAK masuk 6 perbaikan: tombol "Pelanggan" di kasir landscape
  tampil sebagai pill abu-abu yang hampir menyatu dengan latar —
  tidak diubah karena bukan bagian dari daftar pemilik; tanyakan
  bila mau diperbaiki.

## v0.15.1 — 7 Desember 2026

**Perbaikan 9 cacat UI dari tes pemilik atas v0.15.0 di tablet
(8 foto beranotasi, ~19:07 WIB) + 1 perintah baru keranjang
landscape (~19:20 WIB). Skill UIUX: antislop (R-03/R-05/R-11/R-25,
satu sistem) + design-taste-frontend. Hanya visual/layout — logika
(PIN SHA-1, stok, lonceng + pesanan web, modal bayar, cache offline,
struk, absensi, pendapatan, header tetap, sheet expandable)
tidak berubah.**

1. **Modal Pembayaran sempit + tidak konsisten** (foto: modal
   terbuka di atas sheet, portrait + landscape) — modal membungkus
   konten (~290dp di tablet). Kini lebar eksplisit: 90% layar,
   dibatasi 560dp, ATURAN SAMA di portrait dan landscape
   (`DialogGeometry.paymentWidthPx`, `setLayout` setelah `show()`).
2. **Tile produk tidak konsisten, ada yang tumpang tindih** (foto:
   grid "Semua" baris tengah bertumpuk; harga dua baris
   "Rp150.000 – Rp170.000") — akar masalah: tinggi teks
   `wrap_content` + badge/varian `GONE` mengubah tinggi baris.
   Kini SEMUA register teks bertinggi tetap (portrait: nama 40dp,
   harga 40dp/2 baris, varian 18dp/1 baris; landscape: 36/36/18dp;
   badge 20dp) + `maxLines` + `ellipsize`; adapter memakai
   `INVISIBLE` (bukan `GONE`) saat slot kosong — semua tile
   terukur sama tingginya, tidak ada yang bisa tumpang tindih.
   Badge ada DI DALAM area gambar 100dp yang tetap, jadi tidak
   pernah terpotong di tepi bawah tile.
3. **Kotak pencarian tak terlihat** (foto: search tanpa border) —
   `search_bg.xml` kini putih + stroke Grey4 1dp (dulu Grey6 tanpa
   stroke, menyatu dengan latar Grey6). JUGA: tombol **Bayar pindah
   ke baris bawah** di samping trash (dulu di baris ringkasan atas);
   baris atas kini hanya close (×) + ringkasan. Konsekuensi:
   bayar dari baris ringkasan yang collapsed TIDAK bisa lagi —
   sheet harus di-expand dulu (perintah eksplisit pemilik).
4. **Tombol pelanggan** — "Pilih Pelanggan" → **"Pelanggan"** di
   keempat layout kasir. Label "Pelanggan: Umum" tetap.
5. **Jarak tepi tombol tidak konsisten / terpotong** (foto:
   "Pilih Pelanggan" dan Bayar terpotong di tepi kanan) — butir 9
   di bawah memperbaikinya; tombol Bayar kini di baris bawah
   dengan `minWidth` 88dp + padding 16dp.
6. **Login portrait berantakan** (foto: portrait vs landscape) —
   (a) padding 16dp di kolom login keempat varian; (b) tombol
   Masuk saat disabled kini biru muda `#99CAFF` (dan hijau muda
   `#AEE9BD` untuk tombol sukses), bukan lempeng abu-abu `#C7C7CC`;
   (c) hint "Masukkan PIN" tidak lagi ikut `letterSpacing` 0.35
   (dulu "M a s u k k a n P I N") — `ZeroLetterSpacingSpan`
   (baru; tidak ada `LetterSpacingSpan` di SDK) mereset spacing
   hint ke 0, titik-titik PIN tetap berjarak.
7. **Foto produk sudut atas harus melengkung** — area gambar kini
   `clipToOutline=true` + sudut atas 10dp (konsentris dengan kartu
   16dp − padding 6dp), bawah 8dp; landscape 6dp (kartu 12dp).
8. **Tinggi kartu konsisten** — sama dengan butir 2: tinggi tetap
   di semua orientasi dan jumlah kolom.
9. **Jarak tepi terlalu rapat — MENGGANTIKAN edge-to-edge v0.14.1**
   — margin halaman 16dp yang konsisten di SEMUA layar konten
   (header + isi kasir keempat varian, login, Pesanan, printer).
   Sheet keranjang tetap full-bleed kiri-kanan (perintah pemilik
   v0.15.0).
10. **Keranjang landscape penuh, tanpa jarak dengan header**
    (perintah baru) — jendela keranjang kini `TOP|END`, `y` =
    tinggi header, tinggi = tinggi layar − header (penuh sampai
    bawah), lebar 90% dibatasi 480dp (`DialogGeometry`); latar
    baru `cart_panel_land_bg` (sudut kiri membulat 16dp, sudut
    kanan lurus — menempel header/tepi kanan/bawah). Grid tetap
    terlihat di samping/belakang panel.

**Tinggi collapsed sheet 104dp → 84dp** (Bayar keluar dari baris
ringkasan: 16 + 5 + 8 + 36 + 16); padding bawah grid tetap cukup
(112dp portrait / 72dp landscape).

**TDD:** `LayoutTests.kt` BARU (49 checks statis XML/drawable/
sumber — ditulis dulu, 45/47 gagal sebelum perbaikan, lalu hijau);
`DialogGeometry.kt` baru (9 assert baru); `LogicTests.kt` total
489 assert lolos; `ViewCastTests.kt` 173 checks, 0 gagal;
`audit_casts.py` OK. Figma: probe `get_metadata` ~18:02 WIB
ditolak limit Starter — tanpa retry; file Figma tidak disentuh.

- APK: `app-debug.apk`, 4.100.100 byte, SHA-256
  b0d22ee126ab6875ae5eea5c0dcc30c882d87ffb834ba459b232d6b7bc613156.
- Verifikasi: badging `id.distrosaja.pos` versionCode 22
  versionName 0.15.1 sdkVersion 26 targetSdkVersion 34; apksigner
  verify lolos (1 signer); aapt2 dump resources: 4 varian
  screen_cashier + 4 varian screen_pin_login + dialog_cart +
  item_product_tile (default + land) + drawable baru
  (cart_panel_land_bg, tile_image_bg_land); dex memuat
  DialogGeometry + ZeroLetterSpacingSpan.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Catatan jujur: tampilan di layar nyata (lebar modal, tinggi tile
  seragam, border search, panel landscape menempel header, login
  portrait) TIDAK bisa diverifikasi di VM (tanpa emulator/perangkat)
  — bukti yang ada adalah tes statis + tes logika + build lolos.
  Pemilik memverifikasi di perangkat: modal bayar portrait +
  landscape, grid nama/harga panjang, search, baris bawah keranjang,
  tombol "Pelanggan", login portrait, sudut foto tile, margin tepi,
  keranjang landscape menempel header.

## v0.15.0 — 7 Desember 2026

**Keranjang jadi expandable (perintah pemilik ~18:00 WIB + 2 koreksi,
video referensi blu 6,6 detik).** Bukan panel kanan yang bisa
di-collapse (brief awal poin 4 diganti pemilik): landscape memakai
floating icon, portrait memakai bottom sheet mirip video.

**Portrait — bottom sheet in-layout (bukan Dialog lagi).** Keempat
layout kasir portrait (`layout/`, `layout-sw600dp-port/`) kini root
`FrameLayout`: kolom konten + overlay dim (`cart_dim`) + sheet
container (`cart_sheet_container`, full-bleed kiri-kanan, sudut atas
membulat saja). Sheet (`dialog_cart.xml`) punya DUA keadaan seperti
video: COLLAPSED = hanya handle + satu baris ringkasan ("Keranjang ·
N barang — Total RpX" + chevron + tombol Bayar hijau); EXPANDED =
sheet naik menampilkan baris-baris keranjang + ringkasan + Bayar,
dengan header tetap aplikasi (logo + sesi + lonceng + menu) TETAP
kelihatan di atasnya — sheet tidak pernah menutupi header atau
seluruh layar. Saat expanded, latar di belakang sheet meredup
(dim 0,4, seperti video). Drag di baris ringkasan (handle ada di
dalamnya) mulus; lepas drag → snap ke keadaan terdekat (seri →
expanded). Tap baris ringkasan / chevron = toggle; tap latar redup
= collapse; back = collapse dulu; setelah bayar sukses sheet
collapse. Tinggi collapsed 104dp (handle 5dp + baris ringkasan 48dp
+ padding 16dp + jarak); expanded max = tinggi layar − tinggi header
(diukur setelah layout; sebelum itu estimasi 56dp, lalu dihitung
ulang sekali lewat `view.post`) − 16dp. Body sheet (baris keranjang,
diskon, total, trash) hanya terlihat saat expanded/drag — collapsed
hanya ringkasan. Grid portrait: kolom TETAP (2 HP / 3 tablet), yang
bertambah adalah BARIS produk karena hanya baris ringkasan tipis
yang tersisa di bawah (padding bawah konten 112dp supaya baris
terakhir bisa di-scroll penuh di atas sheet).

**Landscape — floating icon + jendela melayang.** Panel kanan tetap
DIHAPUS dari kedua layout landscape (`layout-land/`,
`layout-sw600dp-land/`); grid produk memakai SELURUH lebar layar
(auto_fit 140dp): HP landscape 3 → **5 kolom**, tablet landscape
5 → **8 kolom**. Yang terlihat hanya floating icon keranjang (FAB
56dp biru #007AFF, sudut kanan bawah, margin 16dp, di atas konten,
tidak menutupi header tetap) dengan BADGE merah jumlah barang
(sembunyi bila keranjang kosong, "99+" di atas 99 — sama seperti
badge lonceng). Ketuk FAB → jendela keranjang TERBUKA sebagai panel
melayang (Dialog, bawah-kanan, lebar 90% layar max 480dp, tinggi
80% layar, dim ringan 0.2, grid tetap kelihatan di samping/
belakangnya): baris-baris keranjang + ringkasan (jumlah barang +
total yang harus dibayar) + tombol Bayar (modal pembayaran yang
sama). Tutup: ketuk FAB lagi / tombol × (chevron jadi `ic_close`)
/ tap di luar / back. Total TIDAK ada di ikon — badge hanya angka
jumlah barang. Padding bawah konten 72dp supaya baris terakhir
tidak tertutup FAB.

**Bayar dari baris ringkasan (collapsed) langsung membuka modal
bayar** — tidak perlu expand dulu. Setelah bayar sukses (atau
offline masuk antrean), sheet collapse / jendela landscape tertutup
(`closeCartAfterPayment()`). Keadaan expanded tersimpan saat rotasi
(`onSaveInstanceState`); grid tidak reload dari server
(ShopDataStore tetap, v0.12.0).

**TDD:** file logika murni baru `CartSheet.kt` (State
COLLAPSED/EXPANDED, `badgeText`, `snapState`, `collapsedHeightPx`,
`expandedMaxHeightPx`, `dragProgress`, `dimAlpha`) + `GridColumns`
(`columns` per orientasi + lebar tersedia) — 32 assert baru di
LogicTests.kt: **479 assert lolos, 0 gagal** (447 lama + 32 baru).
ViewCastTests **172 checks, 0 gagal** (164 lama + 8 id baru:
`header_row`, `cart_sheet_container`, `cart_dim`,
`cart_sheet_summary_row`, `cart_sheet_body`, `cart_sheet_chevron`,
`btn_cart_fab`, `cart_fab_badge`); `manual-build/audit_casts.py`
OK, no cast mismatches.

**Teknis:** `MainActivity` adalah plain `android.app.Activity`
tanpa androidx — back di-handle lewat `override onBackPressed()`
(bukan `OnBackPressedDispatcher`, yang butuh androidx; percobaan
pertama gagal build karena `androidx.activity` tidak ada di
classpath manual-build). Override diberi `@Deprecated` sesuai
permintaan compiler kotlinc (override dari member deprecated harus
ditandai deprecated) + `@Suppress("DEPRECATION")` untuk pemanggilan
`super`. `cart_bar` / `cart_bar_pay` + `openCartSheet()` (Dialog)
dihapus — tidak ada referensi sisa (grep). `btn_pay` / `btn_clear`
tetap di-bind lewat `cartPanel` yang sama di kedua mode.

**Tidak berubah:** modal bayar, PIN login, badge/aturan stok,
lonceng + pesanan web, cache offline + banner, cetak struk, absensi,
pendapatan, header tetap, edge-to-edge, search/kategori ikut scroll.

**Figma:** limit MCP Starter masih terblokir saat pengerjaan
(probe `get_metadata` ditolak ~18:02 WIB, tanpa retry) — fitur ini
baru, didefinisikan dari kata pemilik + video, bukan frame Figma;
file Figma tidak disentuh.

- APK: `app-debug.apk`, 4.095.842 byte, SHA-256
  7131c9e7c92f380bdf9fe0018dcd5b4edf651ea58d0668ddc453ac69ba812d00.

## v0.14.2 — 7 Desember 2026

**HOTFIX force close saat aplikasi dibuka ulang (cold start).**
Laporan pemilik ~12:28 WIB, v0.14.1:
`ClassCastException: android.widget.TextView cannot be cast to
android.widget.Button` di `MainActivity.showPinLogin`. Penyebab:
v0.14.0 mengubah tiga tombol bawah layar login PIN ("Coba Lagi",
"Login dengan password", "Kembali") menjadi link teks biru
(`<TextView>`) mengikuti Figma, tapi `MainActivity.kt` masih
`findViewById<Button>` untuk ketiganya — cast pertama
(`btn_pin_retry`) meledak setiap kali proses dibuat ulang
(onCreate → showLogin → showPinLogin). Saat aplikasi masih hangat
di background, onCreate tidak dipanggil sehingga tidak crash —
persis seperti laporan pemilik (pindah ke aplikasi lain, kembali,
force close).

Perbaikan: ketiga cast diubah ke `TextView` (MainActivity.kt,
showPinLogin); tampilan/desain TIDAK berubah sama sekali —
ini hotfix crash, bukan redesign.

**Audit semua cast (164 `findViewById` diperiksa):** tidak ada
mismatch lain. `btn_back` memang `<TextView>` di 4 varian
screen_pin_login tapi `<Button>` di semua layar lain — setiap
call site lain sudah benar (diperiksa per layout yang di-inflate,
bukan global). `ExpandableGridView` extends `GridView`, jadi
cast ke `GridView` aman. `btn_close_cart` (dihapus v0.14.1)
tidak punya referensi tersisa.

**Regression test baru** `manual-build/tests/ViewCastTests.kt`
(+ `manual-build/audit_casts.py`, versi Python dari audit yang
sama): memeriksa statis setiap cast terhadap tag XML di layout
yang di-inflate (semua varian). GAGAL pada kode v0.14.1 (tepat
3 mismatch) dan LOLOS setelah perbaikan (164 checks, 0 gagal).
LogicTests.kt 447 assert tetap lolos. Nomor baris stack trace
pemilik (856) sedikit berbeda dari source saat ini karena file
berkembang — rantai fungsinya identik (onCreate → showScreen →
showLogin → showPinLogin).

- APK: `app-debug.apk`, 4.075.147 byte, SHA-256
  5b13dc248b5d4911103a590ce6ae8deaa3c11f6435d1655f19d97a63b1ee66f9.

## v0.14.1 — 7 Desember 2026

Perbaikan slop UI (perintah pemilik: "design UI apk masih banyak
yang slop"). Audit lengkap di `SLOP_AUDIT_0.14.1.md` (12 temuan).
**Limit MCP Figma Starter masih terblokir saat pengerjaan**
(probe `get_metadata` ditolak ~11:13 WIB), jadi tidak ada frame
yang dibaca ulang live — spesifikasi dari
`~/workspace/penpot-migration/frames-inventory.md` + `tokens.json`,
`~/workspace/figma-fixed-header/README.md`, dan CHANGELOG
v0.10.0–v0.14.0. **Visual saja — tidak ada perilaku atau logika
yang berubah** (PIN single-box SHA-1, badge stok + aturan 0-stok,
menu hamburger, lonceng + pesanan web, validasi modal bayar,
cache offline + banner, drag sheet keranjang, tombol × pencarian,
saklar barang habis, cetak struk, absensi, pendapatan). Struk
cetak TIDAK berubah.

**Koreksi pemilik (11:53 WIB, menggantikan guardrail awal):**
(1) **edge-to-edge** — tidak ada lagi margin halaman di kiri/
kanan/atas/bawah di semua layar (konten sampai ke tepi layar;
jarak antar elemen di dalam tetap nyaman); (2) **search +
kategori ikut di-scroll** — kotak pencarian + chip kategori
(parent + sub) dipindahkan ke DALAM ScrollView di keempat layout
kasir, naik bersama grid produk; (3) **header tetap di APK**
— penundaan 11:11 WIB ("Figma saja dulu") dibatalkan; header
dipindahkan KE LUAR ScrollView di semua orientasi, termasuk
portrait; (4) **isi header tetap semua** — logo SAJA + sesi +
lonceng + badge + ☰, tidak ada yang dihapus.

Per temuan audit:

- **(1) ALL CAPS di semua tombol** — penyebab: AOSP
  `TextAppearance.Material.Button` (`textAllCaps=true`) dan
  aplikasi tidak pernah meng-override. Perbaikan: style baru
  `PosButtonBase` (`textAllCaps=false`, `minWidth=0dp`,
  `minHeight=48dp`, `stateListAnimator=@null`) sebagai
  `android:buttonStyle` di `Theme.SaJaPOS`; keempat style
  `PosButton*` diwariskan dari `PosButtonBase`. Kini label
  tampil seperti Figma: "Masuk", "Bayar", "Tunai"/"Bank",
  "Fashion", "Panjang", "Disc 0%", "Cetak Ulang", "Check In".
- **(2) Ikon glif teks** — "☰" (menu), "✓" (centang
  dropdown), "⌫" (hapus keypad) diganti vektor Material baru:
  `ic_menu.xml`, `ic_check.xml`, `ic_backspace.xml`. Menu kini
  `ImageButton` (MainActivity `btn_menu` di-cast ke
  `ImageButton`); centang dropdown kini `ImageView`
  (`CashierSpinnerAdapter` di-cast ke `ImageView`); tombol hapus
  keypad kini `ImageButton` (ukuran + penanganan klik sama).
- **(3) Chip cramped** — `chipFor` (kategori) dan chip varian:
  padding horizontal dp(16) + `minimumWidth = 0` (default
  Material memaksa lebar ≥ 88dp dan teks menempel ke tepi pil).
- **(4) Warna hardcoded** — `#FFFFFF` (12 tempat) →
  `@android:color/white`; `btn_danger` pressed `#D70015` →
  `@color/ios_red_dark` (baru, #D70015); `sheet_handle`
  `#C7C7CC` → `@color/ios_grey3`.
- **(5) Elevasi cart panel** — `android:elevation="2dp"` di
  layout landscape dihapus (satu-satunya elevasi di aplikasi).
- **(6) Latar ganda dialog** — cart sheet & modal bayar:
  latar jendela dialog dibuat transparan
  (`ColorDrawable(Color.TRANSPARENT)`) dan bentuk digambar
  oleh root view (`sheet_bg` baru — putih, radius atas 16dp
  saja, bawah kotak — untuk sheet; `card_bg` untuk modal).
  Tombol "Tutup" di cart sheet dihapus (tidak ada di Figma;
  sheet bisa ditutup lewat drag handle / tap luar / back) —
  binding `btn_close_cart` di MainActivity juga dihapus.
- **(7) Padding pixel mentah** — dialog varian
  `setPadding(48, 16, 48, 8)` → dp(24)/dp(16)/dp(24)/dp(8);
  `addButton.topMargin = 24` → dp(24); header grup pesanan web
  → `textSize` 15f + padding dp(); margin baris pesanan web →
  dp(8). (`dp()` member MainActivity sudah ada.)
- **(8) Cart line** — −/+ 16sp → 15sp, jumlah 14sp → 15sp
  (satu ukuran), plus pembatas 1dp `ios_grey5` di bawah setiap
  baris.
- **(9) Placeholder tile** — huruf awal produk 40sp bold
  Grey1 → 24sp (tile portrait) / 16sp (tile landscape), Grey2,
  tanpa bold (lebih tenang). Gambar produk asli dari Odoo
  (`image_128`) tetap tampil bila server mengembalikannya.
- **(10) Input pencarian pelanggan** — `dialog_customer.xml`:
  EditText polos (garis bawah Material) → `input_bg` +
  padding 12dp + 15sp (sama seperti kotak pencarian kasir).
- **(11) Radius key_bg** — komentar "radius 12" diperbaiki
  jadi 16 (kode sudah 16; hanya komentar).
- **(12) Margin ganda** — `activity_main.xml` 24dp +
  layout kasir 12–16dp → semua padding halaman 0dp
  (edge-to-edge): `activity_main`, 4 layout kasir, 4 layout
  PIN login, `screen_session_orders`, `screen_printer`.
- **Struktur kasir baru** — 4 layout kasir direstrukturisasi:
  portrait (HP + tablet): header di luar ScrollView (tetap),
  di dalam ScrollView: status/offline/banner/pelanggan/
  pencarian/saklar/chip/grid; grid `GridView` (tinggi tetap
  340dp, scroll internal) → `ExpandableGridView` baru
  (GridView yang mengukur tinggi penuh kontennya, supaya
  ScrollView luar yang menggerakkan semuanya; trade-off:
  semua baris di-layout sekaligus, tanpa daur ulang view —
  aman untuk puluhan tile sederhana). Landscape (HP +
  tablet): header tetap di atas, baris horizontal [ScrollView
  kiri (konten yang sama) | panel keranjang tetap kanan];
  cart panel: header Total tetap, HANYA daftar baris yang
  scroll, baris bawah [BAYAR | ikon tempat sampah] tetap.

Bukti & catatan jujur: verifikasi `get_metadata` Figma ditolak
limit Starter — tidak ada perbandingan langsung dengan frame
Figma. Rendering di perangkat hanya bisa dinilai pemilik
(tablet/HP). File Figma tidak disentuh.

- APK: `app-debug.apk`, 4.075.147 byte, SHA-256
  `75552d49751035594e980434e09ef524ecaf7bd39729079fec8532da3f95da1d`

## v0.14.0 — 7 Desember 2026

Redesign TOTAL tampilan mengikuti desain Figma (perintah pemilik:
"di apk v0.13.0 design tampilan tidak 100% ikut seperti design
yang ada di figma, masih menggunakan di penpot sebelumnya,
redesign total seperti design yang ada di figma"). File Figma
"Universal Odoo POS — Polish", salinan impor di akun belajar
(fileKey `v64ZeDHwjX28IuGq1sibKk`). **Limit MCP Figma Starter
masih terblokir saat pengerjaan** (probe `get_metadata` ditolak
~11:13 WIB), jadi tidak ada frame yang dibaca ulang live —
spesifikasi diambil dari `~/workspace/penpot-migration/
frames-inventory.md` + `tokens.json` (catatan setia desain
Figma), `~/workspace/figma-fixed-header/README.md`, dan
CHANGELOG v0.10.0–v0.12.0; bila Figma dan dokumen migrasi
berbeda, Figma yang menang. **Visual saja — tidak ada perilaku
atau logika yang berubah** (PIN single-box SHA-1, badge stok +
aturan 0-stok, menu hamburger, lonceng + pesanan web, validasi
modal bayar, cache offline + banner, drag sheet keranjang,
tombol × pencarian, saklar barang habis, cetak struk,
absensi, pendapatan). Struk cetak TIDAK berubah.

Per layar (delta vs v0.13.0 — yang sudah cocok tidak diubah):

- **PIN login (4 varian layout):** logo "SAJA" hijau #02AB37
  (tablet 120×120 radius 24 "SAJA" 28sp bold, HP portrait
  80×80 radius 20 "SAJA" 22sp, HP landscape 64×64 radius 16
  "SAJA" 18sp) + judul "Masuk sebagai kasir" (tablet 28sp,
  HP portrait 22sp, HP landscape 20sp bold) + subjudul Grey1
  (17/14/13sp); dropdown baru `dropdown_bg` (putih, radius
  16, stroke Grey4) tinggi 64dp tablet / 56dp HP, dengan
  avatar 32dp + nama 17sp semibold + role 13sp Grey1 dan
  chevron `ic_chevron_down` (adapter baru
  `CashierSpinnerAdapter.kt`; baris tanpa PIN redup + "Belum
  ada PIN", baris terpilih ber-check biru); field PIN tetap
  48dp HP / 64dp tablet; tombol Masuk kini 56dp 17sp bold
  (`PosButtonPrimary`/`PosButtonSuccess` naik jadi 56dp 17sp
  bold); keypad baru `key_bg` radius 16, ukuran per form
  factor — tablet portrait 160×72 label 28sp, HP portrait
  96×64 label 24sp, landscape 110×52 label 22sp; tiga tombol
  bawah kini link teks biru 15sp berjajar (bukan tombol abu
  penuh). Layout tablet baru: `layout-sw600dp-port/` dan
  `layout-sw600dp-land/screen_pin_login.xml`.
- **Kasir (4 varian layout):** search baru `search_bg` (Grey6,
  tanpa stroke, radius 12) tinggi 48dp tablet / 44dp HP
  portrait / 40dp HP landscape, ikon kaca pembesar
  `ic_search` Grey1; chip kategori 15sp, tinggi 36dp, chip
  nonaktif kini putih + stroke Grey4 (`chip_unselected` baru);
  header satu baris: teks sesi 17sp bold, lonceng + ☰ kini
  ikon polos tanpa latar abu; teks pelanggan 17sp bold; label
  saklar barang habis 15sp + toggle iOS (hijau ON / Grey5 OFF,
  knob putih, `toggle_track`); cart bar portrait kini bar datar
  putih + garis pemisah Grey5 1px (tanpa elevasi kartu), tombol
  Bayar 48dp; panel keranjang landscape: judul "Keranjang"
  20sp bold, total 20sp bold, diskon 13sp. **Header portrait
  TETAP di dalam ScrollView** (perintah pemilik 11:11 WIB:
  perbaikan header portrait ditunda, "Figma saja dulu") —
  hanya tampilannya yang disamakan Figma.
- **Tile produk:** kartu putih radius 16 + stroke Grey5
  (`tile_bg` baru; landscape `tile_bg_land` radius 12),
  area gambar Grey6 radius 8 (`tile_image_bg`, 100dp
  portrait / 48×48 landscape), nama 15sp semibold
  (13sp landscape), harga 15sp BIRU regular (13sp landscape,
  dulu hitam tebal).
- **Keranjang & baris keranjang:** sheet: handle 34×5dp,
  judul "Keranjang" 20sp bold, total 20sp bold, diskon 13sp;
  baris: nama 17sp semibold, jumlah 17sp semibold, varian
  13sp Grey1, diskon 13sp.
- **Dialog varian:** kartu match putih radius 16, 17sp
  semibold — kini menampilkan label varian ("M, Panjang,
  Doreng — Rp170.000"); label grup 15sp bold; chip 15sp,
  tinggi 36dp, jarak 12dp; tombol "Tambah ke Keranjang" 17sp,
  tinggi 56dp.
- **Modal bayar:** segmented control Figma — track Grey6
  radius 12 + padding 4dp, segmen terpilih biru
  (`seg_selected`), tidak terpilih putih (`seg_unselected`),
  tombol 48dp 17sp semibold; total 20sp bold; input + kembalian
  + error 15sp.
- **Pesanan:** tab Pesanan Kasir/Web kini segmented control
  yang sama (track Grey6, 48dp, 15sp semibold); baris kasir
  16sp; baris web: nama 17sp semibold, sub 13sp Grey1, pill
  13sp (pill nonaktif kini putih + stroke Grey4); detail web
  order: header 17sp bold, isi 15sp, total 17sp bold; detail
  pesanan kasir: header 17sp bold, isi 15sp.
- **Absensi:** baris teks polos diganti kartu Figma
  (`item_attendance_row.xml`): avatar 56dp, nama 20sp
  semibold, role 15sp Grey1, pill status 32dp ("Masuk 08:02"
  hijau / "Pulang 17:30" biru / "Belum masuk" putih-stroke),
  tombol aksi 44dp (Check In hijau / Check Out biru) yang
  langsung mencatat — ketuk baris tetap membuka dialog detail
  seperti sebelumnya. (Perbaikan build: adapter di dalam
  `load()` tidak bisa forward-reference `doCheckIn`/
  `doCheckOut` — dilewatkan `checkInAction`/`checkOutAction`.)
- **Pendapatan:** teks ringkasan diganti kartu Figma
  (`screen_dashboard.xml` baru): kartu total (label 15sp
  Grey1, nilai 34sp bold, jumlah 15sp Grey1) + 3 kartu metode
  110dp (Tunai/Bank/Lainnya: nama 15sp Grey1, nilai 20sp
  bold, jumlah 13sp Grey1) + baris pesanan
  (`item_revenue_order.xml`, 60dp: ref 17sp semibold, sub
  13sp Grey1, pill metode 90×32 — Tunai hijau / Bank biru /
  lain abu / "Belum dibayar" untuk draft).
- **Desain Struk & Settings:** 10 toggle kini toggle iOS
  (hijau/Grey5, knob putih), label 17sp, header seksi 17sp
  bold, field teks `input_bg` radius 12; Settings: teks
  pengantar 15sp, catatan 13sp Grey1.
- **Global:** semua kartu putih kini radius 16 + stroke Grey5
  (`card_bg`); input putih radius 10 → 12 (`input_bg`);
  tombol primer/sukses 48dp 16sp → 56dp 17sp bold; tombol
  kecil 12sp → 13sp; judul header aplikasi 22sp → 28sp bold
  (judul layar Figma) + ellipsize. Ikon baru: `ic_search`,
  `ic_chevron_down`; drawable baru: `search_bg`,
  `dropdown_bg`, `tile_bg_land`, `tile_image_bg`, `seg_track`,
  `seg_selected`, `seg_unselected`, `logo_bg` / `logo_bg_hp` /
  `logo_bg_land`, `avatar_bg`, `pill_green`; warna baru
  `color/toggle_track.xml`.
- Yang sengaja TIDAK diubah: tile landscape tablet tetap
  horizontal (seperti frame HP landscape Figma; orientasi
  tile tablet-landscape di Figma belum terverifikasi live —
  bila pemilik mau tile vertikal di tablet landscape, itu
  follow-up); layar Onboarding/Login/Company/Printer dan
  dialog pelanggan tidak punya frame Figma — hanya mendapat
  gaya tombol/input global baru; menu hamburger tetap
  PopupMenu sistem.
- Tes JVM: **447 assert lolos, 0 gagal** (tidak ada file
  logika murni yang berubah — perubahan hanya layout/style +
  `MainActivity.kt` presentasional + `CashierSpinnerAdapter.kt`
  baru; tes dijalankan ulang setelah semua perubahan logika,
  file tes tidak disentuh).
- APK: `app-debug.apk`, 4.070.764 byte, SHA-256
  `8ca9c7184e6c66c5d883ff6598e96c7cb1751b45dc3099d8fe2154bdc28711dd`.

## v0.13.0 — 7 Desember 2026

Satu perubahan dari Figma (perintah pemilik: lanjutkan Kotlin
dengan desain dari Figma — file "Universal Odoo POS — Polish",
salinan impor di akun belajar). Diff Figma vs APK v0.12.0 hanya
menemukan satu delta: **login PIN kini SATU field** (bukan 12
kotak per digit). Alasan pemilik: panjang PIN tiap pekerja
tidak diketahui, jadi kotak per digit tidak cocok.

- **Field PIN tunggal:** `pin_field` (EditText, `numberPassword`
  — digit tampil sebagai "•", `letterSpacing` 0.35 seperti
  "• • • •" di Figma, hint "Masukkan PIN", tinggi 48dp, drawable
  baru `pin_field_bg.xml` — putih, stroke Grey4 #D1D1D6, radius
  8dp persis Figma) di layout portrait + landscape, di posisi
  yang sama: dropdown → field → Masuk → keypad. Field hanya
  tampilan (tidak focusable, tanpa keyboard lunak); pad numerik
  satu-satunya input. Tombol "Masuk" tetap di bawah field di
  kolom kiri. `pin_box.xml` dihapus (tidak ada referensi
  tersisa). Verifikasi PIN (SHA-1 via `pos.session.load_data`)
  TIDAK berubah; batas 12 digit TIDAK berubah; perilaku rotasi
  dan semua fitur v0.10.0–v0.12.0 dipertahankan.
- **Logika murni baru di `PinLogin.kt`:** `maskedPin` ("•" ×
  digit, clamp 12), `appendPinDigit` (hanya 0–9, cap 12),
  `backspacePin`, `canSubmitPin` (Masuk aktif bila PIN terisi +
  kasir dipilih). `pinBoxStates` (kotak per digit) dihapus.
  MainActivity memakai helper itu untuk keypad (C / ⌫ / digit)
  dan tombol Masuk.
- **Figma yang dibaca ulang:** frame PIN tablet (Field PIN
  480×44) + HP portrait (342×36) + HP landscape (360×36)
  semuanya single-box; dialog varian Figma sudah "M — 3" /
  "L — 0" (angka saja, cocok v0.12.0); kasir (badge stok,
  lonceng, saklar habis, BAYAR + tong sampah, modal bayar,
  banner offline, tab Pesanan Web, cetak ulang per pesanan)
  semuanya sudah cocok — tidak ada delta lain. Tersisa sisi
  Figma (bukan APK): frame "01 — PIN Login (Dropdown Terbuka)"
  masih menampilkan PIN dot 1–4 lama.
- Tes JVM: **447 assert lolos, 0 gagal** — bagian baru: masking
  PIN (0/1/4/12/lebih dari 12), append (digit, cap, non-digit),
  backspace, Masuk aktif/nonaktif (17 tes baru menggantikan 5
  tes kotak PIN lama).
- APK: `app-debug.apk`, 4.040.471 byte, SHA-256
  `32a6d5b995cb45377590083183d1718edbf177f0c9f8c3fafbfa8a3fc1f905b9`.

## v0.12.0 — 7 Desember 2026

Sembilan revisi dari pemilik setelah menguji v0.11.0 di tablet
(7 Des 2026 01:54 WIB): tidak ada lagi jeda muat ulang saat
rotasi/pindah halaman, kolom keranjang landscape tidak lagi
bergulir utuh, ada saklar barang habis, bayar lewat modal,
header satu baris berlogo, stok varian angka saja, tombol hapus
jadi ikon, sheet keranjang portrait bisa ditarik sampai 2/3
layar, dan tombol × di pencarian.

- **(1) Muat sekali, pakai berkali-kali:** produk, kategori,
  metode bayar, dan header sesi dimuat SATU kali per sesi
  aplikasi dan disimpan di memori (`ShopDataStore.kt`, kunci
  server|database|POS). Rotasi maupun kembali dari halaman lain
  memakai data memori itu — TANPA panggilan server, tanpa jeda.
  Server hanya dipanggil saat muat pertama setelah login, saat
  \"Muat Ulang\" ditekan, atau saat tidak ada data memori dan
  tidak ada cache. Cache disk `pos_cache.json` (v0.10.0) tetap
  jadi fallback offline. Query pencarian dan filter kategori
  ikut tersimpan saat rotasi (onSaveInstanceState). Keranjang
  tetap utuh saat rotasi seperti sebelumnya.
- **(2) Keranjang landscape: hanya daftar barang yang
  bergulir.** Panel keranjang di layout landscape (HP + tablet)
  direstruktur: header (Total + diskon) dan baris aksi bawah
  FIXED, hanya ListView baris keranjang yang bergulir.
  **BAYAR dan BERSIHKAN KERANJANG kini satu baris:**
  tombol BAYAR (lebar penuh, hijau) + tombol ikon tong sampah
  48dp di sampingnya. Ketuk ikon tong sampah → dialog
  konfirmasi \"Hapus semua barang di keranjang?\" (Hapus/Batal)
  sebelum keranjang dikosongkan. Bottom sheet portrait memakai
  struktur yang sama (baris bergulir, baris aksi fixed).
- **(3) Saklar \"Tampilkan barang habis\":** di bawah kotak
  pencarian di keempat layout kasir. ON (default — perilaku
  lama): produk yang total stoknya 0 di semua varian tetap
  tampil dengan badge \"Habis\"; OFF: produk itu disembunyikan
  dari grid. Status saklar tersimpan di Prefs (tahan rotasi,
  pindah halaman, dan restart aplikasi). Logika murni di
  `ProductFilter.kt` (produk dengan stok tak diketahui tidak
  pernah disembunyikan).
- **(4) Bayar lewat modal:** panel keranjang TIDAK lagi
  menampilkan spinner metode bayar + kolom uang diterima.
  Ketuk BAYAR → modal `dialog_payment.xml`: Total, pilihan
  metode Tunai/Bank (tombol tersegmentasi), kolom uang diterima
  (hanya Tunai) dengan pratinjau kembalian langsung, dan tombol
  **\"Bayar & Cetak Struk\"**. Konfirmasi melakukan pembayaran
  (alur `pos.order.sync_from_ui` yang sama, antrean offline
  tidak berubah) DAN mencetak struk otomatis dalam satu
  langkah. Validasi di dalam modal (`PaymentValidation.kt`):
  uang tunai kurang / kosong menampilkan pesan kesalahan di
  modal tanpa menutupnya. Isi struk dan cetak ulang dari
  halaman Pesanan tidak berubah.
- **(5) Header satu baris berlogo:** keempat layout kasir kini
  punya satu baris header: logo aplikasi \"SAJA\" (40dp, ikut
  ikon launcher/logo kustom yang dipilih di Settings) +
  \"Sesi: Distro SaJa/xxxxxx\" (ellipsis bila sempit) + lonceng
  + menu ☰. Kolom produk di bawahnya kini benar-benar penuh
  dan tidak terbelah baris menu/sesi. Header besar lama di
  layar kasir disembunyikan (GONE) — layar lain (Absensi,
  Pendapatan, Settings) tetap memakai header seperti biasa.
- **(6) Stok varian angka saja:** chip pemilih varian kini
  \"M — 3\", bukan \"M — sisa 3\" (kata \"sisa\" dihapus). Varian
  stok 0 tampil \"0\", tetap abu-abu dan tidak bisa dipilih.
- **(7) Hapus baris keranjang jadi ikon:** tombol teks
  \"Hapus\" di tiap baris keranjang diganti tombol ikon tong
  sampah (`ic_trash.xml`, vector — BUKAN emoji). Ketuk
  langsung menghapus satu baris itu tanpa konfirmasi
  (konfirmasi hanya untuk mengosongkan seluruh keranjang,
  revisi 2).
- **(8) Sheet keranjang portrait bisa ditarik:** tidak ada
  BottomSheetDialog di proyek (tanpa material library), jadi
  dipakai drag kustom pada Dialog biasa: gagang (handle abu
  `sheet_handle.xml`) di atas sheet — seret ke atas sampai
  **2/3 tinggi layar** (tidak pernah menutupi layar penuh),
  lepas untuk snap ke ujung terdekat, ketuk gagang untuk
  beralih peek/terbuka. Peek awal 360dp. Berlaku untuk HP dan
  tablet portrait.
- **(9) Tombol × di pencarian:** tombol × (`ic_close.xml`)
  di dalam kotak pencarian, hanya muncul bila ada teks;
  diketuk → teks terhapus dan daftar produk penuh kembali
  (sama seperti pencarian kosong).
- Tes JVM: **435 assert lolos, 0 gagal** — bagian baru:
  ShopDataStore (simpan/ambil/kunci salah/bersih/dari cache),
  ProductFilter (saklar ON/OFF + pencarian + kategori induk),
  PaymentValidation (tunai/bank, uang kurang/kosong, hitung
  kembalian), label chip varian angka saja.
- APK: `app-debug.apk`, 4.040.466 byte, SHA-256
  `d16838fdf4a4ef4d3dae96e2e60bfacbfa5b9d26b9e04e6fdf8311e0ae63f7ac`.

## v0.11.0 — 7 Desember 2026

Notifikasi pesanan web di aplikasi (permintaan pemilik 7 Des 2026
01:20 WIB): kasir langsung tahu ada pembelian dari web dan bisa
memprosesnya dari halaman Pesanan, lengkap dengan detail pelanggan.

- **Ikon lonceng + badge di header kasir:** di samping menu ☰ di
  keempat layout kasir (HP portrait/landscape, tablet portrait/
  landscape). Lonceng berupa vector drawable (`ic_bell.xml`,
  BUKAN emoji); badge merah menampilkan jumlah pesanan web yang
  perlu diproses ("99+" di atas 99), hilang bila 0. Diketuk →
  halaman Pesanan langsung di tab "Pesanan Web" (pesanan web
  tidak butuh sesi POS terbuka). Badge diperbarui saat kasir
  dimuat, saat Muat Ulang, dan saat halaman Pesanan dibuka.
- **Tab "Pesanan Web" di halaman Pesanan:** di samping
  "Pesanan Kasir" (pos.order sesi). Pesanan web dikelompokkan:
  Perlu diproses dulu (terbaru dulu), lalu Menunggu pembayaran
  (draft/sent — TIDAK dihitung di badge, tindak lanjut pembayaran
  adalah tugas tim WhatsApp), lalu Sudah terkirim/selesai,
  Dibatalkan terakhir dan redup. Setiap baris: nomor pesanan,
  tanggal, nama pelanggan, total, dan pill status.
- **Detail pesanan web:** diketuk → dialog berisi nomor + tanggal
  + status, DETAIL PELANGGAN (nama, telepon, email, alamat kirim),
  baris pesanan (produk + varian, qty, harga, subtotal), dan
  Total. Tombol "Cetak Slip" mencetak SLIP PENGEPAKAN (bukan
  struk POS): jelas tertulis "PESANAN WEB" dan "Slip pengepakan —
  bukan struk penjualan", tanpa blok Bayar/QR/footer struk.
  Read-only — aplikasi tidak pernah mengubah status pesanan atau
  memvalidasi delivery.
- **Offline:** pesanan web ikut tersimpan di `pos_cache.json`
  (bagian `web_orders`: pelanggan + baris), jadi lonceng dan
  detail tetap jalan saat offline dengan banner yang sama seperti
  produk. Cache lama v0.10.0 (tanpa `web_orders`) tetap bisa
  di-decode.
- **Catatan akses (probe 7 Des 2026):** field sale.order
  (`delivery_status`, `state`, `partner_shipping_id`),
  sale.order.line, dan res.partner semuanya terbaca (data nyata:
  S00007 sale/full Rp525.000, Rusmiasih). TAPI apakah akun kasir
  (Kasir Distro) bisa membaca sale.order TIDAK BISA diverifikasi
  dari luar — JSON-2 500 untuk setiap query `groups_id`, MCP
  gagal untuk res.users; `ir.model.access` memberi baca
  sale.order ke grup Sales/Accounting/Inventory/Portal, BUKAN
  ke "Point of Sale / User". Karena itu muat pesanan web
  BEST-EFFORT (try/catch): bila gagal, kasir tetap jalan dan tab
  Pesanan Web menampilkan alasannya. Bila lonceng tidak pernah
  terisi, pemilik perlu memberi grup "Inventory / User" (atau
  "Sales / User") ke Kasir Distro di Odoo web — pemberian grup
  itu TIDAK dilakukan dari aplikasi.
- Logika murni di `WebOrder.kt` baru (`badgeCount`, grouping,
  status pill, urutan tampil, baris alamat) + slip di
  `Receipt.webSlipLines`/`buildWebSlip`; cache diperluas di
  `DataCache.kt`.
- APK: `app-debug.apk`, 4.023.790 byte, SHA-256
  `345dc5945460d744107adb61867a550afa4974b1de6e38ce8fc383bb20496e0f`.

## v0.10.0 — 7 Desember 2026

Tujuh revisi pemilik dari uji v0.9.0 di tabletnya (foto 7 Des 2026
01:04 WIB). Semua perilaku lama dipertahankan kecuali yang disebut.

- **Revisi 1 — badge stok di kartu produk:** setiap tile produk
  menampilkan badge total stok (jumlah `qty_available` seluruh
  variannya): "Stok N" hijau, "Habis" merah bila total 0, badge
  hilang bila stok tidak terbaca. `qty_available` diambil lewat
  search_read terpisah (best-effort, dibungkus try/catch) agar
  kasir tidak rusak bila field tidak terbaca; field diverifikasi
  ada dan terbaca (probe Odoo Direct, admin key) sebelum dihubungkan
  ke UI. Logika murni di ShopProduct.kt (`totalQty`,
  `stockBadgeText`).
- **Revisi 2 — cetak ulang pindah ke halaman Pesanan:** tombol
  "CETAK ULANG STRUK TERAKHIR" dihapus dari panel keranjang.
  Setiap baris di halaman Pesanan kini punya tombol "Cetak Ulang"
  yang mencetak struk PESANAN ITU (baris + pembayaran +
  access_token/QR dibaca dari Odoo, struk dibangun ulang dengan
  builder struk aplikasi yang sama; `reprintOrder()` di
  MainActivity.kt, layout baris baru `item_session_order.xml`).
- **Revisi 2 + 3 — menu hamburger (☰):** header kasir kini hanya
  teks sesi + tombol ☰. Menu berisi 7 item berurutan: Pesanan,
  Tutup Sesi, Muat Ulang, Absensi, Pendapatan Hari Ini, Settings,
  Ganti Kasir. Header "Sesi: ... + PESANAN / TUTUP SESI / MUAT
  ULANG" dan tombol nav bawah dihapus dari layout; perilaku setiap
  aksi sama persis (Tutup Sesi tetap hanya dialog penjelasan —
  penutupan sesi tetap di POS web Odoo). BERSIHKAN KERANJANG tetap
  di panel keranjang. Logika menu murni di CashierMenu.kt.
- **Revisi 4 — stok varian di dialog pilih varian:** tiap chip
  atribut menampilkan sisa stok variannya ("M — sisa 3",
  "L — Habis"; stok dihitung dari varian yang cocok dengan pilihan
  atribut LAIN). Varian 0 stok tampil abu-abu (alpha 0.5) dan
  TIDAK bisa dipilih/ditambah — perilaku POS standar; pemilik
  bisa minta diubah. Tombol "Tambah ke Keranjang" aktif hanya bila
  tepat 1 varian TERSEDIA cocok (aturan lama + stok), dengan
  info "Varian ini habis." bila satu-satunya yang cocok habis.
  Logika murni di VariantSelection.kt
  (`availableQtyForValue`, `qtyText`).
- **Revisi 5 — KOREKSI pemilik: orientasi TIDAK dikunci.**
  Instruksi awal (kunci orientasi saat aplikasi dibuka) SALAH dan
  diganti pemilik 7 Des 2026 01:08 WIB: yang mengikuti orientasi
  adalah TAMPILANNYA. Tablet portrait = 1 kolom
  (`layout-sw600dp-port/screen_cashier`, satu kolom + cart bar +
  bottom sheet seperti HP portrait); tablet landscape = 2 kolom
  (`layout-sw600dp-land/screen_cashier`); HP portrait 1 kolom, HP
  landscape 2 kolom seperti sebelumnya. Memutar device HARUS
  mengganti layout secara live (recreate activity standar Android).
  Akar masalah v0.9.0: manifest mendeklarasikan
  `configChanges="orientation|screenSize|keyboardHidden"` sehingga
  activity tidak pernah di-recreate — kini hanya
  `configChanges="keyboardHidden"`, tanpa `requestedOrientation`
  di mana pun. Rotasi memulihkan keranjang + kasir terpilih +
  rute lewat onSaveInstanceState (companion `rotating` hanya
  membedakan recreate karena rotasi dari proses yang mati — login
  PIN tetap diminta bila proses di-restart).
- **Revisi 6 — cache data lokal (tahan offline):** setelah login
  berhasil, produk + kategori + metode bayar + header sesi +
  daftar pesanan sesi disimpan sebagai JSON di internal storage
  (`pos_cache.json`, tanpa gambar produk, tanpa kredensial/PIN/
  hash PIN). Bila muat dari server gagal tapi cache ada, kasir
  langsung tampil dari cache dengan banner "Offline — data
  terakhir <tanggal, jam>" dan tetap bisa dipakai penuh (tambah
  ke keranjang + bayar mengantre offline lewat PendingOrders
  seperti biasa). "Muat Ulang" (di menu ☰) memaksa muat baru dari
  server dan menyegarkan cache. Bila tidak ada cache dan tidak ada
  koneksi, tetap tampil pesan jujur seperti sebelumnya. Halaman
  Pesanan juga memakai cache (daftar pesanan terakhir) saat
  offline. Logika murni di DataCache.kt (encode/decode round-trip
  + teks banner).
- **Revisi 7 — tombol "Masuk" login PIN selalu terjangkau:**
  isian PIN kini kotak-kotak per digit (12 kotak = batas pad yang
  sudah ada sejak v0.7.0, `PinLogin.MAX_PIN_LENGTH`; kotak putih
  ber-border radius 8dp gaya iOS, digit terisi tampil "•",
  kotak kosong tetap terlihat). Tombol "Masuk" ditaruh DI BAWAH
  kotak PIN di kolom kiri (bukan di bawah keypad). Portrait satu
  kolom: dropdown → kotak PIN → Masuk → keypad; landscape dua
  kolom (kiri: dropdown + kotak PIN + Masuk; kanan: keypad) dan
  kedua kolom bisa di-scroll sebagai pengaman. Keypad memakai
  ukuran dp (portrait 88×64dp, landscape 72×48dp) menggantikan
  piksel mentah lama yang membuat pad terlalu tinggi di layar
  padat. Verifikasi PIN (SHA-1 via `pos.session.load_data`) dan
  semua perilaku lain TIDAK berubah.
- **TDD:** 379 assert JVM lolos (329 lama + 50 baru: badge stok,
  ketersediaan varian, cache round-trip, teks banner offline,
  daftar menu hamburger, kotak PIN).
- **Verifikasi:** badging package id.distrosaja.pos versionCode 14
  versionName 0.10.0 sdkVersion 26 targetSdkVersion 34; apksigner
  verify: 1 signer; aapt2 dump resources + xmltree: 4 varian
  layout/screen_cashier (default, land, sw600dp-port-v13,
  sw600dp-land-v13), layout/dialog_cart, layout-land/
  item_product_tile, layout/screen_pin_login + layout-land/
  screen_pin_login (keduanya berisi btn_pin_enter; landscape:
  4 Button, 2 ScrollView, 1 Spinner), layout/item_session_order
  (1 Button Cetak Ulang + 1 TextView); semua 4 layout kasir
  berisi btn_menu; manifest configChanges hanya keyboardHidden
  (0x20), tanpa screenOrientation; dex: 0 kemunculan
  "pos.receipt.design".
- APK: 3.974.345 byte, SHA-256
  5dcb81a4d67e75f0a024eccb3a279312a3890db3b03a7f708de5fac013d1b18e.
- Masih belum bisa diverifikasi dari VM (hanya pemilik di
  perangkat): badge stok di tile, menu hamburger, cetak ulang per
  pesanan, chip varian habis, pergantian layout saat tablet
  diputar (dan keranjang bertahan), banner offline + kasir dari
  cache saat Wi-Fi/data mati, tombol Masuk di bawah kotak PIN di
  landscape HP/tablet.

## v0.9.0 — 7 Desember 2026

- **Implementasi desain Penpot "Universal Odoo POS — Polish" yang
  disetujui pemilik** (Apple iOS system colors, BUKAN neubrutalism;
  font tetap sans-serif platform — Inter di Figma/Penpot hanya
  pengganti SF Pro, tidak dibundel): `colors.xml` palet iOS Light
  (Blue #007AFF, Green #34C759, Red #FF3B30, Orange #FF9500,
  Yellow #FFCC00, Teal #5AC8FA, Grey1 #8E8E93 … Grey6 #F2F2F7;
  nama lama dipetakan ulang — pos_accent kini #007AFF dst.),
  drawable baru (card 16dp, tombol primary/secondary/success/
  danger dengan state pressed + disabled, chip aktif/nonaktif,
  input, keypad key, tile) + styles `PosButton*` / `PosTitle` /
  `PosSectionTitle` / `PosCaption` di themes.xml
  (windowBackground Grey6). Hijau #02AB37 tinggal di logo "SAJA".
- **PIN login — dropdown kasir** (bukan list): Spinner
  `cashier_spinner` + placeholder "— Pilih kasir —" + hint
  "Ketuk untuk mengganti kasir"; kasir tanpa PIN -> pesan
  penjelasan + seleksi kembali ke kasir sebelumnya; PIN tetap
  diverifikasi **SHA-1 via `pos.session.load_data`** persis v0.7.1
  (logika di PinLogin.kt: `cashierLabel` / `cashierLabels` /
  `chooseCashier`). Varian landscape dua kolom, ID view sama.
- **Kasir responsif, satu logika `showCashier()`** (tidak ada
  fork per layout):
  - Portrait HP (`layout/screen_cashier.xml`): satu kolom —
    header + status sesi + pencarian + chip kategori +
    grid 2 kolom — dengan **cart bar di bawah** (jumlah barang +
    total + tombol Bayar) yang membuka **bottom sheet keranjang**
    (`layout/dialog_cart.xml`: baris keranjang, Subtotal/Total,
    Tunai/Bank, uang diterima, kembalian, Bayar, Cetak Ulang,
    Bersihkan, Tutup); baris navigasi Absensi/Pendapatan/
    Settings/Ganti Kasir di atas cart bar. Sheet ditutup setelah
    bayar berhasil / antre offline.
  - Landscape HP (`layout-land/`): dua kolom dipadatkan, panel
    keranjang berupa kartu putih; tile produk horizontal
    (`layout-land/item_product_tile.xml`: gambar 64dp kiri,
    nama+harga kanan).
  - Tablet (`layout-sw600dp/`, kedua orientasi): dua kolom
    seperti landscape, panel keranjang kartu putih.
  - Chip kategori + tombol nilai dialog varian kini memakai
    drawable chip (bukan `setBackgroundColor`); tombol "Tambah
    ke Keranjang" memakai style primary.
- **Restyle semua layar lain** (XML saja, ID tidak berubah):
  login, onboarding, company, printer, attendance, dashboard,
  settings, receipt design, session orders, order detail,
  customer dialog, item tile/cart line — background Grey6 +
  style tombol (aksi utama primary, sisanya secondary, reset
  danger). **Struk cetak (ESC/POS) TIDAK berubah** — monokrom;
  `pos.receipt.design` tetap tidak dibaca (0 kemunculan di dex).
- **Tes:** LogicTests.kt 329 assert, SEMUA LOLOS (313 lama +
  16 baru: label dropdown kasir, pilih kasir, tanpa PIN kembali
  ke sebelumnya, teks cart bar + label tombol Bayar).
- **APK:** `Universal-Odoo-POS-v0.9.0.apk`, 3.937.083 byte,
  SHA-256 `4515fcf7da368a0723f90170fe7df95ff51643270294b15b5e885412e67e84ea`.

## v0.8.1 — 6 Desember 2026

- **Logo struk di tengah + jarak ke info toko dipangkas (foto struk
  order 260-1-000007):** (a) `Receipt.build` kini membungkus blok
  Logo dengan `ESC a 1` (center) sebelum dan `ESC a 0` (left)
  sesudah gambar — v0.8.0 mengirim gambar tanpa perintah alignment
  sama sekali, jadi ESC * mencetak di posisi kiri (init ESC @
  mereset alignment ke kiri). Pola yang sama sudah terbukti di
  printer ini: blok QR memakai alignCenter dan tercetak di tengah.
  Berlaku di kedua lebar kertas (58mm/384 dot, 80mm/576 dot).
  (b) Logo kini di-TRIM dulu (`BitImage.trimTransparent`, baru):
  bounding box piksel alpha >= 128 + padding kecil, SEBELUM
  di-scale ke 45% lebar kertas — logo perusahaan adalah PNG
  1920x1600 yang artwork-nya hanya menempati sebagian kanvas
  (~85% transparan), dan me-scale seluruh kanvas membuat margin
  transparan tercetak sebagai jarak kosong yang jauh ke info toko.
  Gambar yang sepenuhnya transparan -> blok Logo dilewati (bukan
  ruang kosong). Satu `feed(1)` setelah gambar dipertahankan —
  itu satu-satunya baris kosong yang dibutuhkan.
- **Tes:** LogicTests.kt 313 assert, SEMUA LOLOS (301 + 12 baru:
  trim — border transparan hilang, artwork utuh, transparan penuh
  -> null, ambang alpha 128, padding ter-clamp, piksel putih opaque
  dipertahankan; centering — urutan byte ESC a 1 -> ESC * ->
  ESC a 0 -> nama toko di lebar 32 dan 48; tepat satu LF antara
  akhir gambar (ESC 2) dan nama toko).
- **APK:** `Universal-Odoo-POS-v0.8.1.apk`, 3.915.548 byte,
  SHA-256 `ee908142f006b9470cdf42c08fa78c7031bf9bedc016499a48ba54c78f0c3d83`.

## v0.8.0 — 6 Desember 2026

- **Desain struk milik aplikasi (keputusan pemilik):** struk v0.7.2
  sudah sesuai untuk Distro SaJa, tapi pemilik memutuskan
  ketergantungan pada Receipt Design Odoo harus dihapus — pengguna
  lain yang tidak memakai modul tambahan Receipt Designer (pihak
  ketiga) akan mendapat struk yang lebih hancur lagi. Aplikasi kini
  memakai **desain struknya sendiri** (layout dasar v0.3.0–v0.6.0)
  dan **tidak lagi membaca `pos.receipt.design` /
  `pos.receipt.design.block` sama sekali** (`ReceiptDesign.kt`
  dihapus; grep akhir nol; `classes.dex` tanpa `ReceiptDesign`).
  Semua perbaikan cetak v0.7.1–v0.7.2 dipertahankan: logo BitImage
  ESC \* (alpha dihormati), `optOdooString` (tidak pernah "false"),
  wrap dengan LF, tulis Bluetooth bertahap + drain wait, QR GS ( k
  dari `access_token` (dilewati bila tidak ada token).
- **Layar "Desain Struk" di Settings** (baru): toggle Tampilkan
  logo (ON), Info toko (ON) dengan sub-toggle Alamat (ON) /
  Telepon (ON) / Email (OFF) / Website (OFF), Kasir (ON),
  Pelanggan (ON), Kode QR (ON), "Terima kasih" (ON); teks header &
  footer yang bisa diedit (nilai awal dari `pos.config`
  `receipt_header` / `receipt_footer`, di-seed sekali saja —
  setelah itu milik aplikasi, tidak mengikuti perubahan Odoo);
  **pratinjau teks live** dari struk contoh (data toko asli bila
  ada; logo/QR tampil sebagai `[Logo]` / `[Kode QR]`); tombol
  **"Kembalikan ke Bawaan"** dan **Simpan**. Switch menyimpan
  langsung + memperbarui pratinjau; teks header/footer disimpan
  lewat tombol Simpan.
- **Data tetap dari Odoo:** nama toko, alamat, telepon, email,
  website dari `res.company`; logo dari `res.company` (sekali
  saja); order (ref, tanggal WIB, kasir, baris, total, bayar,
  kembalian, pelanggan, `access_token`) seperti sebelumnya.
  Cetak ulang memakai desain yang sama.
- **Bug yang diperbaiki saat penulisan ulang:** baris Pajak sempat
  hilang dari `Receipt.lines()` (helper mati yang selalu
  mengembalikan 0.0) — kini `lines()` menerima `taxAmount` dan
  mencetak "Pajak" bila > 0 (tes "receipt shows Pajak when tax > 0"
  hijau lagi).
- **Tes:** LogicTests.kt 301 assert, SEMUA LOLOS (bagian desain
  v0.7.0 diganti tes v0.8.0: default settings, round-trip JSON,
  JSON kosong/rusak/sebagian, tiap toggle menyembunyikan bloknya,
  preview tanpa byte ESC, determinisme build).
- **APK:** `Universal-Odoo-POS-v0.8.0.apk`, 3.911.452 byte,
  SHA-256 `1698c07f3c5f07a0df9bfa187b258d785c258554749d0e79ffdce56b1eb97633`.

## v0.7.2 — 6 Desember 2026

- **Logo struk pindah ke ESC \* (Issue a):** printer pemilik tidak
  menangani perintah raster GS v 0 (encoder GS v 0 sudah benar per
  spesifikasi, tapi area logo tercetak sebagai karakter acak di foto
  v0.7.1 — sementara QR dan teks tercetak baik). Logo kini dicetak
  dengan perintah bit-image ESC \* (m=33, 24-dot double-density,
  ESC 3 24 + ESC 2) yang didukung hampir semua printer thermal.
  `RasterImage.kt` (GS v 0) dihapus; `BitImage.kt` menggantikannya
  (threshold dan alpha sama seperti sebelumnya).
- **Baris "false" hilang (Issue b):** `JSONObject.optString()`
  mengubah nilai JSON `false` dari Odoo (mis. `receipt_header`
  yang kosong) menjadi string literal "false". Helper baru
  `optOdooString()` (false/null/"false" -> "") kini dipakai di
  semua pembacaan string data Odoo yang tampil di struk dan layar,
  plus sanitasi nilai "false" yang mungkin sudah ter-cache di
  `Prefs.currentReceiptInfo()`.
- **Wrap footer diperbaiki (Issue c):** `EscPos.text()` menggabungkan
  baris hasil `wrap()` tanpa line feed di antaranya, sehingga
  footer 50 karakter tercetak "tidak dapatdikembalikan". Kini ada
  LF antar baris hasil wrap (tanpa LF di akhir).
- **APK:** `Universal-Odoo-POS-v0.7.2.apk`, 3.899.082 byte,
  SHA-256 `1820c2efbf2231c1aab807649a794cf5ec29cfe5c94a52ca01c92fc3d5424dde`.

## v0.7.1 — 6 Desember 2026

- **Login PIN diperbaiki (Issue 1):** daftar kasir kini dimuat lewat
  `pos.session.load_data(['hr.employee'])` — cara POS web Odoo
  memuat kasir — karena akun service tidak boleh membaca
  `hr.employee` langsung (AccessError, terbukti dari screenshot
  pemilik: "fields 'pin' ... not available for employee public
  profiles"). PIN diverifikasi dengan SHA-1, hash yang dikembalikan
  Odoo (`pos_hr.get_barcodes_and_pin_hashed`); cache offline
  menyimpan hash + algoritmanya ("sha1", cache lama v0.7.0 tetap
  dikenali sebagai "sha256"). Layar PIN tidak lagi menampilkan pad
  kosong: bila daftar gagal dimuat / tidak ada sesi POS terbuka,
  tampil pesan jelas + tombol **"Coba Lagi"** + "Login dengan
  password" selalu terlihat. Peran kasir tampil di daftar
  ("(Manager)" bila manager). Layar Absensi memakai jalur yang sama
  untuk daftar karyawan (sebelumnya juga membaca `hr.employee`
  langsung dan akan gagal dengan cara yang sama).
- **Struk diperbaiki (Issue 2, bukti foto pemilik):** (a) logo kini
  menghormati transparansi PNG — piksel transparan dicetak putih
  (kertas), bukan hitam; sebelumnya logo 1920×1600 yang 85%-nya
  transparan tercetak sebagai **kotak hitam pekat** (terlihat di
  foto). (b) Company Info mengikuti desainer Odoo persis: "65119
  Malang", "Tel: +6285196167726", tanpa email/website/negara.
  (c) Layar Kasir kini menampilkan penanda layout yang dipakai
  ("Struk: desain 'Standard 80 mm'." atau "Struk: layout standar
  (desain tidak termuat).") + alasan bila desain gagal dimuat —
  v0.7.0 memakai layout fallback secara diam-diam (struk di foto
  pemilik bertuliskan "Terima kasih", yang hanya ada di fallback).
  Tombol **"Muat Ulang"** baru di layar Kasir memuat ulang produk,
  sesi, dan desain struk (pesan "ketuk Muat Ulang" sebelumnya
  menunjuk tombol yang tidak ada). (d) Print Bluetooth ditulis
  bertahap (1 KB per tulis + jeda 100 ms, kunci antrean satu job,
  tunggu drain ~1,5 detik untuk struk raster 8 KB sebelum socket
  ditutup) — sebelumnya job ditulis sekaligus dan socket ditutup
  300 ms kemudian; ekor job raster terpotong di tengah perintah
  GS v 0 dan printer menelan teks berikutnya sebagai data gambar
  (**halaman penuh huruf 'a' diagonal** di hasil Cetak Ulang).
- **Blok QR diimplementasikan (Issue 3):** nilai QR ternyata ADA —
  `pos.order.access_token` (UUID per order) + URL
  `{base}/pos/ticket/validate?access_token=…` (yang di-encode QR
  struk POS web; `access_url` "#" memang bukan nilainya). Struk
  kini mencetak QR (perintah ESC/POS GS ( k, model 2, EC level M,
  ukuran modul dari `qr_size` desain, 96 -> 2 dot) bila token bisa
  dibaca; bila tidak, blok dilewati — tidak pernah QR palsu.
- **APK:** `app-debug.apk` — 3.899.082 byte, SHA-256
  `ed9e13437c07084042355f7be691067c7c4c18ae49b5681f4ec550cd3300bd5c`
  (versionCode 9, versionName 0.7.1, sdkVersion 26,
  targetSdkVersion 34, terverifikasi via `aapt2 dump badging`).
- **Tes:** 286 assert JVM lolos (LogicTests.kt).

## v0.7.0 — 6 Desember 2026

- **Struk dari Receipt Design Odoo ("Standard 80 mm"):** struk
  dirender blok demi blok dari desain yang terhubung ke POS config
  (`pos.config receipt_design_id` -> `pos.receipt.design` +
  `pos.receipt.design.block`, urut sequence) — Logo perusahaan
  (raster ESC/POS dari logo `res.company`, lebar 45% kertas),
  Company Info, config_header, Separator dashed/solid sesuai blok,
  Order Info ("Order <ref>" + tanggal dd/MM/yyyy HH:mm WIB),
  Cashier ("Served by <nama>"), Customer (nama/alamat/Tel/Tax ID,
  hanya bila ada pelanggan), Order Lines (qty x harga satuan
  (-diskon%) + total baris), Tax Breakdown (satu baris "Pajak"
  bila pajak > 0), Total (bold), Payments (nama metode +
  tendered), Change Due (hanya bila ada kembalian), config_footer,
  Custom Text verbatim ("Thank you for your purchase! Open Every
  Day 09.00 - 21.00"). Desain di-cache di Prefs (offline tetap
  pakai desain); bila desain tidak termuat, dipakai layout v0.6.0.
  **Blok QR dilewati:** pos.order tidak punya URL portal
  (access_url "#") sehingga tidak ada yang bisa di-encode — bukan
  QR palsu. Tidak ada nilai Distro SaJa yang di-hardcode.
- **Login PIN kasir (seperti login POS web Odoo):** buka aplikasi
  berikutnya menampilkan daftar karyawan aktif + pad numerik —
  pilih nama, masukkan PIN. Panggilan API tetap memakai akun
  service yang tersimpan; PIN hanya mengidentifikasi siapa yang
  menjaga kasir (nama dipakai di struk "Served by" dan ditandai
  "— Anda" di Absensi). PIN mentah tidak pernah disimpan/di-log:
  yang disimpan hanya hash SHA-256 ("<employeeId>:<pin>") untuk
  login offline; kasir tanpa hash tersimpan butuh internet.
  Kasir tanpa PIN tampil "Belum ada PIN" dan tidak bisa login PIN.
  PIN salah: pesan jelas, field dibersihkan, boleh coba lagi
  (tanpa lockout, seperti POS web). **"Login dengan password"**
  tetap ada (layar PIN + Settings) sebagai fallback pemilik;
  **"Ganti Kasir"** di layar Kasir mengganti kasir dengan satu
  ketukan. Alur onboarding pertama (URL server -> login password
  -> unit bisnis/POS -> printer) tidak berubah.
- **APK:** `app-debug.apk` — 3.882.698 byte, SHA-256
  `af8e7057246c362693508f04239b53124b15010a060bfe1a4783d6f25027084b`.

## v0.6.0 — 6 Desember 2026

- **Struk ala POS web Odoo:** nama perusahaan tebal rata tengah,
  alamat/kontak dari `res.company` (jalan, kota + kode pos, negara,
  telepon, email, website), `receipt_header` dari `pos.config`,
  `No. Struk: <ref>` + tanggal WIB (dulu `No:` + tanggal UTC mentah),
  `Kasir: <nama pengguna>`, `Pelanggan:` bila ada; `Subtotal` hanya
  bila ada diskon, `Diskon` total, `Pajak` hanya bila pajak > 0
  (saat ini 0, jadi tidak tampil); footer dari `pos.config`
  ("Barang yang sudah dibeli tidak dapat dikembalikan.") lalu
  "Terima kasih". Tidak ada nilai Distro SaJa yang di-hardcode —
  semua dibaca dari Odoo saat kasir memuat data. QR/barcode TIDAK
  ditambahkan (builder EscPos minimal tidak punya dukungan barcode
  yang teruji; order tidak membawa URL invoice).
- **Onboarding sekali saja:** unit bisnis, POS, dan printer dipilih
  sekali saat setup pertama. Buka aplikasi berikutnya langsung ke
  Login; sesudah login langsung ke Kasir bila setup selesai.
  Migrasi: instalasi v0.5.x yang tidak pernah menulis flag dianggap
  selesai bila company + POS tersimpan. Login mengambil nama
  `res.users` untuk baris `Kasir:` di struk. Bila POS config
  tersimpan sudah tidak ada di Odoo, aplikasi kembali ke pilih unit
  bisnis dengan pesan jelas. Printer tersimpan yang tidak ter-pair
  hanya jadi peringatan non-blocking. Settings tambah: Ganti Unit
  Bisnis, Ganti Printer (kembali ke Kasir), Ubah Server (ganti URL
  = hapus login/company/POS), Atur Ulang Pengaturan Awal (dialog
  konfirmasi; ukuran kertas + antrean offline tetap tersimpan).
- **Ikon aplikasi:** ikon launcher baru (struk putih di hijau
  #02AB37, dibuat dengan PIL — bukan lagi ikon robot Android
  bawaan), plus adaptive icon + round icon. Settings > "Ubah Ikon
  Aplikasi": tiga pilihan bawaan (Struk hijau / Keranjang biru /
  Toko oranye) diganti lewat activity-alias di manifest; gambar
  sendiri dari galeri dipakai sebagai logo di dalam aplikasi (header)
  dan bisa dibuat shortcut layar utama (ShortcutManager pinned
  shortcut) — ikon launcher TIDAK bisa diganti ke gambar sendiri
  oleh Android, dan itu dijelaskan di Settings.
- Tes logika JVM: 177 assert (30 baru: 11 LaunchRoute + 19 Receipt
  v0.6.0).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.6.0`, versionCode `7`
- Ukuran: **3.833.469 byte (±3,7 MB)**
- SHA-256:
  `c02dcb16bbe9e911a14c7d89919ffd34c7fc2daa880c4e7aac8fd61ffdf9d7d1`

## v0.5.0 — 6 Desember 2026

- **Absensi (berfungsi):** daftar karyawan aktif dari `hr.employee`
  dengan status hari ini (Masuk jam berapa + lama bekerja, atau
  Pulang, atau Belum absen). Ketuk karyawan → dialog Check In /
  Check Out: Check In membuat `hr.attendance` (check_in = sekarang,
  UTC), Check Out menulis check_out pada record terbuka hari itu.
  Waktu tampil dalam WIB; identifikasi karyawan memakai daftar
  pilih nama (PIN tidak dibuat — keputusan pemilik masih terbuka).
- **Dashboard Pendapatan Hari Ini (berfungsi, read-only):** dari
  sesi POS yang terbuka — total per metode bayar (Tunai/Bank/Lainnya),
  total keseluruhan, jumlah order dibayar, plus daftar order hari
  ini (ketuk untuk detail). Hanya order berstatus paid/done yang
  dihitung; draft ditampilkan tapi tidak masuk total. Tombol Muat
  Ulang. Bila tidak ada sesi terbuka, tampil pesan untuk membuka
  sesi di POS web Odoo.
- Tes logika JVM: 147 assert (29 baru: 18 Attendance + 11 Revenue).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.5.0`, versionCode `6`
- Ukuran: **3.708.435 byte (±3,6 MB)**
- SHA-256:
  `0b3af2a1605af9f00be10cc73afd8e3d3620c1655a972feefcb74c6eeedcd2e9`

## v0.4.1 — 6 Desember 2026

- **Kategori berhirarki (dua baris):** baris 1 = "Semua" + kategori
  induk (Events, Accessories, Fashion, Lifesyle — 4 induk dari 19
  kategori `pos.category`); memilih induk menampilkan baris 2 berisi
  sub-kategorinya (mis. T-Shirt, Hoodie, Jacket di bawah Fashion).
  Filter: induk cocok bila produk termasuk induk ATAU keturunannya;
  sub-kategori cocok persis.
- **Pemilih varian:** satu tile per template produk (bukan per
  varian) — harga tunggal, atau rentang bila varian beda harga
  ("Rp155.000 – Rp170.000"), plus badge jumlah varian. Ketuk produk
  bervarian membuka dialog pilihan per atribut multi-nilai (Lengan,
  Warna, Size; atribut 1 nilai seperti Brand disembunyikan): harga
  dan jumlah varian yang cocok diperbarui live, tombol Tambah aktif
  hanya bila tepat 1 varian cocok. Varian terpilih masuk keranjang
  dengan label ("Panjang, Doreng, M") yang tampil di baris keranjang,
  struk, dan `full_product_name` order Odoo; `product_id` order tetap
  id varian (`product.product`). Produk 1 varian tetap tambah
  langsung; barcode tetap menambah varian persis secara langsung.
- Tes logika JVM: 117 assert hijau (93 lama + 24 baru: CategoryTree,
  VariantSelection).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.4.1`, versionCode `5`
- Ukuran: **3.671.571 byte (±3,6 MB)**
- SHA-256:
  `12c7c77c7613955f32bbbf27eaa9cbac4ae6f7fc712afc397f91426f336f1649`

## v0.4.0 — 6 Desember 2026

- **Kasir ala POS web Odoo:** grid produk bergambar (foto
  `image_128` dari Odoo, decode lazy + LruCache; produk tanpa gambar
  menampilkan huruf awal), bar kategori POS (19 kategori, "Semua" +
  filter via `product.template.pos_categ_ids`), panel keranjang di
  kanan (landscape) / bawah (portrait).
- **Keranjang:** tombol − / qty / + per baris, tombol Diskon per
  baris (0–100%, tercermin di total, order Odoo, dan struk),
  tombol Hapus per baris.
- **Pelanggan:** pilih dari `res.partner` (cari nama/telepon),
  tampil di keranjang dan struk, tersimpan di order Odoo
  (`partner_id`); bisa dikosongkan kembali ke "Umum".
- **Barcode:** ketik/scan kode di kotak cari lalu Enter — produk
  langsung masuk keranjang (cocok persis barcode / kode internal).
- **Pesanan sesi:** daftar order sesi yang sedang terbuka (ref,
  total, status, pelanggan) + detail isinya (read-only).
- **Info sesi:** nama sesi tampil di kasir; tombol "Tutup Sesi"
  hanya menampilkan dialog penjelasan (tutup sesi dari POS web
  Odoo) — aplikasi TIDAK menutup sesi.
- Tetap seperti v0.3.0: bayar Tunai/Bank, order via
  `sync_from_ui`, struk otomatis + cetak ulang, antrean offline
  (uuid dedup), setting printer.
- Tes logika JVM: 88 assert hijau (`manual-build/tests/LogicTests.kt`:
  60 lama + 28 baru — diskon keranjang, filter kategori, barcode,
  decode gambar, diskon+pelanggan di PosOrderDict/PendingOrders/
  Receipt).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.4.0`, versionCode `4`
- Ukuran: **3.630.611 byte (±3,5 MB)**
- SHA-256:
  `9fb1db18255927eb280fed70ef43942bd9414fea3279f9c9805265bea4e53c23`
- Terverifikasi: `sdkVersion:'26'` `targetSdkVersion:'34'`,
  `apksigner verify` lolos, semua class baru ada di classes.dex
  (ProductGridAdapter, CartAdapter, ProductImage, CategoryFilter,
  BarcodeLookup, ShopProduct, PosCategory, SessionOrder).

## v0.3.0 — 6 Desember 2026

- **Kasir (berfungsi):** produk dimuat dari Odoo (`sale_ok` +
  `available_in_pos`, harga = `lst_price`), kotak pencarian
  (nama/kode/barcode), ketuk produk untuk masuk keranjang (ketuk item
  keranjang +1, tahan −1), total dihitung di aplikasi.
- **Bayar:** metode dari `pos.config` (hanya type `cash`/`bank`;
  Customer Account `pay_later` disaring keluar). Tunai: isi uang
  diterima, kembalian dihitung. Bank: langsung sebesar total.
- **Order dibuat di Odoo via `pos.order.sync_from_ui`** (jalur resmi
  POS web Odoo 19) — stok dan jurnal terbentuk seperti penjualan
  web. Sesi harus sudah terbuka di Odoo; aplikasi TIDAK membuka sesi
  sendiri. Setelah berhasil, nomor referensi order ditampilkan.
- **Printer (berfungsi):** daftar printer paired + scan Bluetooth,
  pilih printer, kertas 58mm (32 karakter) / 80mm (48 karakter),
  tes cetak, tersimpan di Settings. Cetak struk ESC/POS otomatis
  setelah bayar + tombol cetak ulang.
- **Antrean offline:** kalau Odoo tidak terjangkau saat bayar,
  pesanan disimpan di perangkat ("Menunggu kirim") dan bisa dikirim
  ulang dengan tombol yang sama; uuid order yang sama dipakai ulang
  sehingga Odoo tidak menduplikasi order. Kalau Odoo menolak
  pesanan (bukan gangguan jaringan), keranjang tetap tersimpan dan
  pesanan tidak masuk antrean.
- Tes logika JVM: 60 assert hijau (`manual-build/tests/LogicTests.kt`:
  Money, Cart, EscPos, PendingOrders, PosOrderDict, Receipt).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.3.0`, versionCode `3`
- Ukuran: **3.568.700 byte (±3,5 MB)**
- SHA-256:
  `ad9f0cfe2e5383906d9d600a49aa796b34ce2da8f8cfd86041c5c9048c3c324c`
- Terverifikasi: `sdkVersion:'26'` `targetSdkVersion:'34'`,
  `apksigner verify` lolos, semua class baru ada di classes.dex.

## v0.2.1 — 6 Desember 2026

- **Perbaikan install di Android 16 (Xiaomi/HyperOS):** APK v0.2.0
  ditolak tablet dengan "application not installed because
  incompatible". Penyebab: build manual (aapt2) tidak menjalankan
  manifest merger Gradle, dan manifest tidak mendeklarasikan
  `<uses-sdk>` — akibatnya `targetSdkVersion` APK default ke 1
  (terbukti di `aapt2 dump badging`: `targetSdkVersion < 4`), dan
  Android 15+ memblokir install aplikasi dengan target di bawah 24.
  Perbaikan: `<uses-sdk minSdkVersion="26"
  targetSdkVersion="34" />` ditulis eksplisit di
  `AndroidManifest.xml`, plus `--min-sdk-version 26
  --target-sdk-version 34` di `manual-build/build.sh`. Terverifikasi:
  badging kini menunjukkan `sdkVersion:'26'`
  `targetSdkVersion:'34'`.
- Tidak ada perubahan fitur dari v0.2.0.

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.2.1`, versionCode `2`
- Ukuran: **3.474.492 byte (±3,4 MB)**
- SHA-256:
  `b0ffe9c9416e5d52d6876cb05566d4e5a715912b933bd71374fb5377b848fe0e`

## v0.2.0 — 6 Desember 2026

- Onboarding: input + simpan URL server Odoo, tes koneksi
  (`/web/version`), normalisasi URL.
- Login Odoo: username + password + nama database via JSON-RPC
  (`/jsonrpc` `authenticate`).
- Pilih perusahaan / POS: baca `res.company` dan `pos.config` dari
  server (multi-company), pilih unit bisnis lalu konfigurasi POS-nya.
- Kerangka layar: kasir, printer, absensi, dashboard pendapatan harian,
  pengaturan (placeholder, logika menyusul).
- `OdooClient.kt`: client JSON-RPC minimal (connection test, login,
  `search_read` read-only). Tidak ada record Odoo yang dibuat/diubah
  di versi ini.
- `Prefs.kt` (DataStore) + `SecureStore.kt` (penyimpanan kredensial).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.2.0`, versionCode `1`
- Ukuran: **3.483.549 byte (±3,4 MB)**
- SHA-256:
  `2a9b61d75cfa6de490de37585843dc4a5d01f06662086d74c6305c65321eb7a8`
- `aapt2 dump badging`: package `id.distrosaja.pos`, compileSdk 34;
  izin INTERNET, ACCESS_NETWORK_STATE, BLUETOOTH, BLUETOOTH_ADMIN,
  BLUETOOTH_CONNECT, BLUETOOTH_SCAN, ACCESS_FINE_LOCATION.

Catatan: file APK (biner) tidak disimpan di repo ini — GitHub
connector yang dipakai untuk mengunggah hanya menerima file teks.
APK per versi dibagikan terpisah dan hash-nya dicatat di sini supaya
bisa diverifikasi.

## v0.1.0 — 6 Desember 2026

- Scaffold awal: proyek Gradle Kotlin (Kotlin 2.0.21, AGP 8.5.2,
  Gradle 8.7), minSdk 26, targetSdk/compileSdk 34.
- UI: XML views (bukan Jetpack Compose — dependensi Compose tidak
  bisa diunduh di lingkungan build ini; lihat BUILD_LOG.md §3).
- Struktur navigasi: Onboarding → Perusahaan/POS → Printer → Kasir →
  Absensi → Dashboard → Settings.
- Toolchain terpasang di bawah `/home/hatch` (JDK Temurin 17, Android
  SDK API 34, Gradle 8.7, kotlinc 2.0.21) — lihat BUILD_ENV.md.
- `manual-build/build.sh`: build manual tanpa Gradle daemon
  (aapt2 → kotlinc → d8 → zipalign → apksigner).

APK (debug, signed dengan debug keystore):

- File: `app-debug.apk` (build `app/build/outputs/apk/debug/`)
- versionName `0.1.0`, versionCode `1`
- Ukuran: **34.907 byte (±30 KB)**
- SHA-256:
  `0eebc0323b03b4851cac13de0272f30888f366c781a492cb27cbc307b92f6fc8`
- `apksigner verify`: Verifies (skema v1+v2+v3, 1 signer).

Keterbatasan v0.1.0: belum ada logika Odoo sama sekali (hanya
placeholder layar); belum di-install di perangkat fisik; belum diuji
dengan printer termal Bluetooth.
