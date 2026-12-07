# Slop Audit — v0.14.1 (7 Des 2026, sebelum perbaikan)

Sumber: baca semua layout (default/land/sw600dp/sw600dp-port/sw600dp-land),
semua drawable/warna/style, dan kode pembangun view runtime
(MainActivity.kt, ProductGridAdapter.kt, CashierSpinnerAdapter.kt).
Figma MCP limit MASIH terblokir (probe `get_metadata` ditolak ~11:13 WIB);
spesifikasi Figma dari `~/workspace/penpot-migration/frames-inventory.md`,
`tokens.json`, `~/workspace/figma-fixed-header/README.md`, CHANGELOG.

## Temuan #1 — SEMUA tombol tampil HURUF KAPITAL (penyebab utama "slop")
Bukti: framework `Widget.Material.Button` → `TextAppearance.Material.Button`
menyetel `textAllCaps=true`; aplikasi TIDAK PERNAH meng-override di mana pun
(grep `textAllCaps|AllCaps` = 0 hasil). Akibatnya SEMUA `Button` merender
label kalimat jadi KAPITAL: "MASUK", "BAYAR", "TAMBAH KE KERANJANG",
"TUNAI"/"BANK", "PESANAN KASIR"/"PESANAN WEB", "DISC 0%", "CETAK ULANG",
"PILIH PELANGGAN", "CHECK IN"/"CHECK OUT", "GANTI UNIT BISNIS",
"KIRIM ULANG PESANAN TERTUNDA". Figma memakai sentence case di semua tombol.
Kena juga: chip kategori ("FASHION", "T-SHIRT") dan chip varian ("PANJANG",
"DORENG") yang dibuat di kode sebagai `Button(this)` mentah.
Perbaikan: style dasar `PosButtonBase` (textAllCaps=false, minWidth=0dp,
stateListAnimator=@null) dijadikan `android:buttonStyle` di tema;
`PosButton*` di-parent ke sana. Sekali jalan, semua Button (XML + kode)
ikut — kecuali tombol AlertDialog sistem (platform default, dibiarkan).

## Temuan #2 — Glyph teks, bukan ikon vektor
- `☰` (Button teks) sebagai menu hamburger di 4 layout kasir → vektor
  `ic_menu.xml` + ImageButton (cast di MainActivity:2520 harus ikut berubah).
- `✓` (TextView) sebagai centang di `item_cashier_dropdown_row.xml` →
  vektor `ic_check.xml` + ImageView (cast di CashierSpinnerAdapter).
- `⌫` (teks tombol keypad) → vektor `ic_backspace.xml`; tombol hapus
  keypad jadi ImageButton dengan `key_bg` yang sama.
- `−`/`+` di baris keranjang dipertahankan sebagai teks (simbol standar,
  komponen −/+ Figma juga begitu), tapi ukurannya diseragamkan
  (16sp→15sp, qty 14sp→15sp).

## Temuan #3 — Chip kategori/varian sempit & terpaksa lebar
`chipFor` dan chip varian: tanpa padding horizontal (teks menempel ke tepi
pill), `minWidth` 88dp warisan default Material (chip pendek seperti
"Semua"/"M" dipaksa 88dp), plus allCaps (#1).
Perbaikan: padding 16dp kiri/kanan, `minimumWidth = 0`.

## Temuan #4 — Warna hardcode (satu sistem)
- `#FFFFFF` di 12 tempat → `@android:color/white`.
- `#D70015` (pressed btn_danger) → warna baru `ios_red_dark`.
- `#C7C7CC` (sheet_handle) → `@color/ios_grey3`.
- `Color.WHITE` di kode (chip/segment/tab/pill): dibiarkan — memang putih,
  tidak ada beda visual.

## Temuan #5 — Placeholder tile terlalu berisik
Huruf awal 40sp bold (portrait) / 20sp bold (landscape) di tile tanpa gambar
mendominasi tile. Gambar asli `image_128` MEMANG dimuat dan tampil saat
online (memory cache menyimpannya); disk cache sengaja membuang gambar
(keputusan v0.10.0), jadi tile offline menampilkan inisial — itu bukan bug,
tapi inisialnya dibuat lebih tenang: 24sp/16sp, Grey2, tanpa bold.
Teks default layout ("Kasir Distro", "260-1-000007", "Rp175.000", "Tunai",
"K", "?") diperiksa: semuanya di-bind adapter saat runtime, tidak pernah
tampil — dibiarkan (hanya teks pratinjau).

## Temuan #6 — Radius/elevasi tidak satu sistem
- Panel keranjang landscape punya `android:elevation="2dp"` — satu-satunya
  elevasi di aplikasi; kartu lain datar + stroke. Elevasi dihapus.
- Komentar `key_bg` menyebut radius 12, kode 16 — komentar diperbaiki
  (radius 16 sesuai Figma).
- Skala radius lain koheren (tombol/input 12, kartu/tile/dropdown 16,
  chip 18, field PIN 8) — dipertahankan.

## Temuan #7 — Dialog: latar ganda + tombol mubazir
- Cart sheet & modal bayar memakai `Dialog` polos + root `card_bg`:
  latar jendela dialog default tampil di belakang kartu (pembulatan
  ganda + celah tepi). Perbaikan: latar jendela transparan; sheet pakai
  drawable baru `sheet_bg` (sudut atas 16dp saja, bawah kotak — sheet
  menempel ke bawah layar).
- Tombol "Tutup" di cart sheet tidak ada di Figma; dialog sudah
  cancelable + handle drag + tombol back. Tombol dihapus (binding
  `btn_close_cart` di kode dibersihkan).

## Temuan #8 — Padding/margin piksel mentah di kode (bug densitas)
`setPadding(48,16,48,8)` (dialog varian), `topMargin = 24` (tombol Tambah),
`setPadding(4,…,4,8)` (header grup pesanan web), `setMargins(0,0,0,8)`
(baris pesanan web) — semuanya piksel mentah, bukan dp: tampil beda di
tiap densitas layar. Semua diganti `dp(...)`. Header grup juga 14sp → 15sp
(masuk skala teks).

## Temuan #9 — Baris keranjang tanpa pemisah
Baris-baris keranjang menempel tanpa garis pemisah. Tambah divider 1dp
Grey5 di bawah tiap `item_cart_line`.

## Temuan #10 — Field cari pelanggan tanpa latar
`customer_search` di `dialog_customer.xml` tanpa background (underline
default Material) sementara semua input lain memakai `input_bg`/`search_bg`.
Ditambah `input_bg` + padding 12dp + 15sp.

## Temuan #11 — Margin halaman berlapis (DIGANTI perintah pemilik:
## edge-to-edge, tanpa margin halaman)
Root activity padding 24dp + padding layar 12–16dp = margin efektif
24–40dp (kasir 36dp → grid lebih sempit dari Figma: tile ~155dp vs 171dp).
Perintah pemilik 7 Des 2026 ~11:53 WIB: HAPUS SEMUA margin halaman —
konten sampai ke tepi layar. Perbaikan: padding root activity → 0;
padding dalam layout kasir (4) → 0; padding PIN (4) → 0; padding
Pesanan 12dp → 0; padding printer 16dp → 0; layar lain (tanpa padding
sendiri) otomatis 0. Jarak antar elemen (gap 8dp) dan padding dalam kartu
tetap. Dialog (overlay) paddingnya dipertahankan.

## Temuan #12 — Header tidak tetap; search + kategori tidak bisa di-scroll
(Penundaan 11:11 WIB "Figma saja dulu" DIBATALKAN perintah pemilik
~11:53 WIB — header tetap kini wajib di APK.)
- Portrait (HP + tablet): header ADA DI DALAM ScrollView (ikut tergulir);
  GridView tinggi tetap 340dp dan menggulir sendiri, sehingga ScrollView
  luar tidak pernah bergerak → search + chip tidak pernah naik. Tablet
  portrait: grid 340dp menyisakan ruang kosong besar di bawah.
- Landscape (HP + tablet): header di dalam kolom kiri; grid (weight 1)
  menggulir sendiri; search + chip tetap.
Perbaikan: header dipindah KE LUAR/DI ATAS area scroll (fixed) di semua
orientasi; search + switch + chip + grid masuk ke ScrollView; GridView
diganti `ExpandableGridView` (subclass GridView yang mengukur tinggi
penuh kontennya — pola ExpandableHeightGridView standar — supaya
ScrollView luar yang menggulir semuanya). Isi header TETAP SEMUA
(logo + sesi + lonceng + badge + ☰) sesuai jawaban pemilik.
Struktur baru landscape: root vertikal → header full-width → baris
horizontal [ScrollView kiri | panel keranjang kanan tetap].

## Diperiksa, BUKAN slop (tidak diubah)
- Tanpa gradien, tanpa violet/lavender di mana pun (`ios_indigo`/
  `ios_purple` didefinisikan tapi tidak dipakai).
- Banner offline kuning (#FFCC00): status peringatan fungsional, token iOS.
- Ukuran teks 14sp/16sp: cocok Figma (subtitle PIN 14sp, baris pesanan
  16sp).
- Menu hamburger PopupMenu: komponen sistem Android (native).
- Tombol AlertDialog tetap kapital (default platform, dialog sistem).
- "Memuat…" dkk. adalah status loading nyata, bukan teks palsu.
- Gambar produk: `image_128` dimuat online; cache disk tanpa gambar
  adalah keputusan v0.10.0 (bukan bug) — lihat #5.

---

## Status akhir — v0.14.1 SELESAI (7 Des 2026, ~12:05 WIB)

Semua 12 temuan di atas sudah diperbaiki. Koreksi pemilik
11:53 WIB (edge-to-edge, search+kategori ikut di-scroll,
header tetap di APK, isi header tetap semua) juga sudah
diterapkan — lihat CHANGELOG.md v0.14.1 + BUILD_LOG.md.

- 447 assert JVM lolos, 0 gagal.
- APK: `app/build/outputs/apk/debug/app-debug.apk`,
  4.075.147 byte, SHA-256
  `75552d49751035594e980434e09ef524ecaf7bd39729079fec8532da3f95da1d`,
  badging versionCode 19 / versionName 0.14.1 / sdkVersion 26 /
  targetSdkVersion 34, apksigner verify lolos.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh
  parent agent setelah verifikasi independen).
- Yang TIDAK bisa diverifikasi di sini: rendering di perangkat
  (tidak ada emulator) dan perbandingan langsung dengan frame
  Figma (limit MCP Starter masih terblokir) — pemilik perlu
  membandingkan layar di tablet/HP dengan Figma.
