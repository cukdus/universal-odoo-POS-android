# Build Log — SaJa POS

## 2026-12-06 — toolchain setup + scaffold + first debug APK

### 1. Toolchain installed (all under `/home/hatch`, see BUILD_ENV.md)

- OpenJDK 17 via apt first (`openjdk-17-jdk`, 17.0.21.1) — **lost after a
  VM reset** (anything outside `~` is ephemeral). Reinstalled as
  Eclipse Temurin 17.0.21.1 tarball at `/home/hatch/.local/jdk-17`.
- Android command-line tools 19.0 downloaded with curl, installed at
  `/home/hatch/.local/android-sdk/cmdline-tools/latest`.
- `sdkmanager` could not download packages: Java's `HttpURLConnection`
  fails proxy tunnelling through the egress proxy
  (`NoSuchElementException` in `doTunneling`), even with proxy system
  properties + a JKS truststore built from the egress CA bundle
  (121 certs, `/home/hatch/.local/android-sdk/egress-truststore.jks`).
  Workaround: downloaded with curl and unzipped by hand —
  `platform-tools` (adb 1.0.41), `platforms/android-34` (API 34 ext 12,
  `android.jar` present), `build-tools/34.0.0` (aapt2 2.19, d8 8.2.2).
  SHA-1 checksums verified against `repository2-1.xml` (note: the
  first regex grabbed the macOS checksum — the Linux checksums match).
- Gradle 8.7 and Kotlin compiler 2.0.21 and Maven 3.9.9 downloaded
  with curl, installed under `/home/hatch/.local/`.
  (`/tmp` is a 512 MB tmpfs and filled up during downloads — downloads
  moved to `~/workspace/.downloads`.)
- RAM is tight on this VM (~7.7 GB total, ~0.3–1.3 GB available);
  Gradle heap set to `-Xmx1g`. `swapon` on a swapfile is not permitted
  in this container.

### 2. Gradle daemon BLOCKED in this VM

`gradle tasks` / `gradle wrapper` fail with
"Could not receive a message from the daemon" even for an empty
project. Diagnosis (via `--info` + daemon logs in `/root/.gradle` —
note: Java's `user.home` is `/root` because the agent runs as uid 0):
the daemon starts and listens on 127.0.0.1, but the client never
receives a reply. A two-JVM socket test proved the cause: the sandbox
intercepts non-HTTP TCP connections and answers them itself with
"Other TCP connections is turned off for this assistant... switch
other_tcp from Deny to Ask" (Muse settings → Permissions → Direct
network protocols). There is no Gradle flag to avoid the daemon
protocol, so **the Gradle build cannot run in this VM until that
permission is enabled** (user action). `gradlew` was therefore not
generated; the canonical Gradle project is still in place for a
normal machine (see BUILD_ENV.md).

### 3. UI choice: plain XML views (not Jetpack Compose)

Compose was the first choice, but it cannot be verified here:
Gradle is blocked (above), and the Compose dependency closure could
not be fetched either — Maven's Wagon HTTP client also fails through
the egress proxy (`ClientProtocolException`), and hand-resolving the
~100-artifact Compose closure with curl is not viable in this task.
The scaffold therefore uses classic XML views + a plain `Activity`
(the task allows this fallback). The Gradle project keeps the same
structure and can switch back to Compose on a normal dev machine.

### 4. Scaffold (v0.1.0, `id.distrosaja.pos`, minSdk 26 / targetSdk 34)

Navigation / screen structure (all placeholders, no Odoo logic yet):
`Onboarding (server URL)` → `Company / POS selection` →
`Printer settings` → `Cashier` → `Attendance` → `Daily revenue
dashboard` → `Settings` (printer settings reachable again from
Settings). Implemented in `MainActivity.kt` + 8 XML layouts.

### 5. Added scope — Attendance

- Odoo module `hr_attendance` **INSTALLED in production on 6 Dec 2026**
  (verified by the parent agent after a 13 MB DB backup; also recorded
  in `~/MEMORY.md`). The app will use the standard Odoo models, no
  custom attendance logic in Odoo.
- Models/fields: `hr.employee` (employee record) and `hr.attendance`
  (`employee_id`, `check_in`, `check_out` — one record per check-in /
  check-out).
- Employees known at Distro SaJa: **"Kasir Distro" (id 4)** and
  **"cukdus" (id 1)**, both `checked_out` when the module was installed.
- Screen plan (placeholder in the scaffold): employee selection +
  Check In / Check Out buttons + today's attendance status.
- **Open decision (with the user):** how the employee is identified
  on the device — employee selection list vs PIN.

### 6. Added scope — Daily revenue dashboard

- Screen plan (placeholder in the scaffold): total pendapatan hari ini
  from the current POS session, broken down by payment method
  (Cash / Bank) plus grand total.
- Models read (no writes): `pos.session` (current open session),
  `pos.order` (today's orders of that session), `pos.payment`
  (payments of those orders, grouped by payment method).

### 7. Manual verification build (Gradle substitute)

`manual-build/build.sh` (reproducible, no Gradle):
aapt2 compile → aapt2 link (manifest + resources, R.java) → kotlinc
(sources + R.java) → d8 → add classes.dex → zipalign → apksigner
(debug keystore generated once at `manual-build/debug.keystore`).
Fixes applied along the way: manifest needed an explicit `package`
attribute for aapt2; d8 `--output` must be an existing directory;
aapt2 has no `add` subcommand (dex added with Python zipfile);
`--version-code 1 --version-name 0.1.0` passed to aapt2 link so the
APK carries the version. Known harmless warnings: d8 8.2.2 cannot
parse Kotlin 2.0.21 metadata ("malformed kotlin.Metadata") — the dex
still builds and verifies.

### 8. Verification result — APK built and signed

- Path: `app/build/outputs/apk/debug/app-debug.apk`
- Size: **30 KB** (34,907 bytes), SHA-256
  `0eebc0323b03b4851cac13de0272f30888f366c781a492cb27cbc307b92f6fc8`
- `aapt2 dump badging`: package `id.distrosaja.pos`, versionCode 1,
  versionName 0.1.0, compileSdk 34; permissions INTERNET,
  ACCESS_NETWORK_STATE, BLUETOOTH / BLUETOOTH_ADMIN /
  BLUETOOTH_CONNECT / BLUETOOTH_SCAN, ACCESS_FINE_LOCATION.
- APK contents: `AndroidManifest.xml`, all 8 layouts
  (`activity_main` + 7 screens), `resources.arsc`, `classes.dex`
  (contains `id.distrosaja.pos.MainActivity` and its lambdas).
- `apksigner verify`: **Verifies** — v1, v2 and v3 signature schemes
  true, 1 signer (debug keystore).

### 9. What was NOT done / blockers

- No Odoo production access, no credentials used, nothing published.
- `./gradlew assembleDebug` not runnable in this VM (Gradle daemon
  TCP blocked — see §2). Unblocks when the user enables the
  `other_tcp` permission (Muse settings → Permissions → Direct
  network protocols → Ask), or when built on a normal machine.
- No Odoo logic yet (no server-URL saving, no company/POS listing,
  no printer discovery, no cashier/payment, no attendance calls, no
  revenue queries) — scaffold + navigation placeholders only.
- The app has not been installed/run on a physical Android device or
  tested against a real Bluetooth thermal printer.

## 10. 2026-12-06 — slice v0.2.0: onboarding, login, company/POS selection

First real feature slice, fully wired end to end in the UI
(Onboarding -> Login -> Company/POS selection -> Printer placeholder
-> Cashier placeholder). Printer settings, Cashier, Attendance calls
and the revenue dashboard are still placeholders.

### What was implemented

- `OdooClient.kt` — OkHttp 4.12.0 client for Odoo's standard JSON-RPC
  endpoint `POST {url}/jsonrpc` (service "common" /
  "object", NOT the JSON-2 API used by the Muse-side tools):
  - `testConnection()` — `GET {url}/web/version` (public). Shows
    reachable/unreachable and the Odoo version when detectable
    ("19.0-20260817" for distrosaja.id, verified with curl).
  - `authenticate(db, login, password)` — service "common", method
    "authenticate", args `[db, login, password, {}]`; returns uid or
    null on wrong credentials.
  - `searchRead(db, uid, password, model, fields, domain, limit)` —
    service "object", method "execute_kw",
    args `[db, uid, password, model, "search_read", [domain], kwargs]`.
  - All calls in this slice are read-only (authenticate + search_read);
    nothing is created or modified in Odoo. Errors are mapped to plain
    Indonesian messages (wrong credentials, host not found, timeout,
    HTTPS failure).
- `Prefs.kt` — SharedPreferences "saja_pos": server URL, database,
  username, uid, company id/name, POS config id/name. The password is
  NOT stored here.
- `SecureStore.kt` — password encrypted with the Android Keystore
  (AES/GCM, key alias `saja_pos_password`); only IV + ciphertext
  (base64) is kept in SharedPreferences. Chosen over
  EncryptedSharedPreferences: the androidx.security:security-crypto
  artifact (plus its Tink closure) cannot be fetched in this build VM,
  while the Keystore APIs ship in the Android SDK itself.
- `MainActivity.kt` — new `LOGIN` route; launch routing by saved
  state (no URL -> Onboarding; no uid/password -> Login; else ->
  Company). URL normalization: trim, strip trailing slash, prepend
  `https://` when no scheme. Onboarding has a Test Connection button
  plus Save & Continue. Login has database + username + password
  fields with plain-language errors. Company screen loads
  `res.company` search_read (id, name) and `pos.config` search_read
  (id, name, company_id), lists only companies that have at least one
  POS config, then lists that company's POS configs; the chosen
  company + config are saved persistently. Background work on plain
  threads with `runOnUiThread` (no coroutines dependency).
- Layouts: `screen_onboarding.xml` (status text + Tes Koneksi button),
  new `screen_login.xml`, `screen_company.xml` rewritten as a
  ListView + status + Muat Ulang / Kembali.
- JSON parsing uses `org.json` (built into Android). The
  kotlinx-serialization-json and DataStore Preferences dependencies
  declared in v0.1.0 are NOT used and were removed from
  `app/build.gradle.kts` (they remain in `libs.versions.toml`).

### Dependencies fetched with curl (manual-build/deps)

- `okhttp-4.12.0.jar` (789,531 bytes), `okio-jvm-3.6.0.jar`
  (359,580 bytes), `annotations-13.0.jar` (17,536 bytes) — from
  repo1.maven.org. `manual-build/build.sh` now puts them on the
  kotlinc classpath and into d8, and passes
  `--version-name 0.2.0` to aapt2 link. `app/build.gradle.kts`
  versionName bumped to 0.2.0 to match.

### Verification — APK built and signed

- Path: `app/build/outputs/apk/debug/app-debug.apk`
- Size: **3.4 MB** (3,483,549 bytes — OkHttp/okio/kotlin-stdlib now
  included; v0.1.0 was 30 KB)
- `aapt2 dump badging`: package `id.distrosaja.pos`, versionCode 1,
  versionName 0.2.0, compileSdk 34; launchable activity
  `id.distrosaja.pos.MainActivity`.
- `apksigner verify`: **Verifies** — v1, v2, v3 schemes true, 1 signer.
- Dex contains `OdooClient`, `Prefs`, `SecureStore`,
  `okhttp3/OkHttpClient`; APK contains `screen_login.xml`.
- Known harmless warnings (same as v0.1.0): d8 8.2.2 cannot parse
  Kotlin 2.0.21 metadata ("malformed kotlin.Metadata").
- Endpoint check from this VM: `GET https://distrosaja.id/web/version`
  returns `{"version": "19.0-20260817"}`. A direct `POST
  /jsonrpc` authenticate test from this VM was denied by the sandbox
  egress policy (policy_denied for POST /jsonrpc in this session),
  NOT by Odoo — the call itself is standard Odoo JSON-RPC and must be
  verified on the device (see "How to test" below).

### How to test on a device

1. Install `app/build/outputs/apk/debug/app-debug.apk` (sideload).
2. Onboarding: enter `distrosaja.id` (or `https://distrosaja.id`) ->
   Tes Koneksi should show "Terhubung — Odoo 19.0-20260817" ->
   Simpan & Lanjutkan.
3. Login: database `distrosaja`, username + password of an Odoo user
   with POS access. Wrong credentials must show "Login gagal —
   periksa nama database, username, dan password."
4. Company/POS: the list must show the company (or companies) that
   have a POS config; tap one, then tap one of its POS configs — the
   app continues to the Printer settings placeholder.
5. Kill and reopen the app: with a saved login it must go straight to
   Company/POS selection (server URL + credentials are persisted).

### Left for the next slice

- Printer discovery (Bluetooth SPP), printer selection + paper size
  58/80mm, test print, ESC/POS receipt printing.
- Cashier: product list (with variant prices), cart, Cash/Bank
  payment, create pos.order, print receipt.
- Attendance calls: hr.employee list, hr.attendance create/write
  (check-in / check-out); employee identification decision still open
  (selection list vs PIN).
- Daily revenue dashboard queries: pos.session / pos.order /
  pos.payment for today's totals by payment method.
- The app has still not been run on a physical Android device; the
  login/company flow above is verified at the build + endpoint level
  only.

## 2026-12-06 (lanjutan, sore) — v0.2.0: logika Odoo tahap pertama

Setelah laporan v0.1.0, pembangunan berlanjut ke slice pertama:

- `OdooClient.kt` (146 baris): client JSON-RPC minimal — tes koneksi
  via GET `/web/version`, login via `/jsonrpc` `authenticate`,
  `search_read` read-only untuk `res.company` + `pos.config`.
  Tidak ada record Odoo yang dibuat/diubah di slice ini.
- `MainActivity.kt` (394 baris): layar onboarding (input + simpan URL
  server, normalisasi URL, pesan error ramah), login, pilih perusahaan
  (multi-company) + konfigurasi POS, plus placeholder kasir, printer,
  absensi, dashboard, pengaturan.
- `Prefs.kt` (DataStore) + `SecureStore.kt` (penyimpanan kredensial).
- `build.gradle.kts`: versionName menjadi `0.2.0` (versionCode tetap 1).
- APK hasil build manual 6 Des 2026 15:25 WIB:
  `app/build/outputs/apk/debug/app-debug.apk`, **3.483.549 byte**,
  SHA-256 `2a9b61d75cfa6de490de37585843dc4a5d01f06662086d74c6305c65321eb7a8`,
  versionName `0.2.0`. Membesar dari v0.1.0 (30 KB) karena sudah
  menyertakan OkHttp/okio untuk client Odoo.
- Koreksi atas §8–§9 di atas: klaim "belum ada logika Odoo" hanya
  berlaku untuk v0.1.0; di v0.2.0 koneksi + login + pilih
  perusahaan/POS sudah ada (read-only).
- Repo GitHub: **`cukdus/universal-odoo-POS-android`** (dibuat Hana 6 Des
  2026, public). Pembuatan lewat API gagal (403 "Resource not
  accessible by integration" — GitHub App tidak punya izin membuat
  repo); repo dibuat manual oleh Hana, lalu kode + dokumentasi diunggah
  lewat GitHub connector. File APK biner tidak bisa diunggah lewat
  connector itu — hanya file teks — jadi APK dicatat hash-nya di
  CHANGELOG.md dan dibagikan terpisah.

## 2026-12-06 (sore) — v0.2.1: perbaikan targetSdkVersion (install Android 16)

- Laporan Hana: APK v0.2.0 ditolak tablet Xiaomi (HyperOS 3.0.303.0,
  Android 16) dengan "application not installed because incompatible
  with your tablet".
- Diagnosis (`aapt2 dump badging` pada APK v0.2.0): tidak ada
  `sdkVersion`/`targetSdkVersion` di badging; ada
  `uses-implied-permission ... reason='targetSdkVersion < 4'` —
  artinya manifest APK tidak mendeklarasikan `<uses-sdk>` sehingga
  targetSdkVersion default ke 1. Build manual (aapt2 link) tidak
  menjalankan manifest merger Gradle yang biasanya menyuntikkan
  uses-sdk dari build.gradle.kts. Android 15+ memblokir install
  aplikasi dengan target di bawah 24.
- Perbaikan: `<uses-sdk minSdkVersion="26" targetSdkVersion="34" />`
  eksplisit di AndroidManifest.xml + flag `--min-sdk-version 26
  --target-sdk-version 34` di manual-build/build.sh; versionCode 2,
  versionName 0.2.1.
- APK v0.2.1 terverifikasi: `sdkVersion:'26'`
  `targetSdkVersion:'34'`, 3.474.492 byte, SHA-256
  `b0ffe9c9416e5d52d6876cb05566d4e5a715912b933bd71374fb5377b848fe0e`,
  `apksigner verify` lolos.
- Pelajaran: setiap build manual WAJIB dicek `aapt2 dump badging`
  untuk sdkVersion/targetSdkVersion sebelum dikirim — jangan percaya
  angka di build.gradle.kts saja.

## 2026-12-06 — v0.3.0: kasir + printer (rencana, Superpowers)

Brainstorm (pilihan yang dipertimbangkan):
- Jalur pembuatan order: (a) `pos.order.create` + `pos.payment.create`
  langsung — sederhana tapi TIDAK memanggil `action_pos_order_paid` /
  `_create_order_picking`, jadi stok & jurnal bisa tidak terbentuk;
  (b) `pos.order.sync_from_ui` — jalur resmi frontend POS Odoo 19
  (dicek di source server: `pos_order.py`, `sync_from_ui` ->
  `_process_order` -> `_process_saved_order` ->
  `action_pos_order_paid` + `_create_order_picking`). Dipilih (b):
  satu panggilan, stok + jurnal terbentuk seperti kasir web.
- Idempotensi: `_get_open_order` mencari order by `uuid`, jadi
  kirim ulang dengan uuid yang sama TIDAK menduplikasi order — ini
  yang membuat antrean offline aman.
- Kembalian tunai: kirim payment = uang diterima, `amount_return` =
  kembalian; `_process_payment_lines` membuat sendiri payment
  `is_change` untuk kembalian.
- Pajak: tiap produk membawa `taxes_id` (di SaJa: [9] = 0%); disalin
  ke tiap baris order sebagai `tax_ids`. Harga jual varian =
  `lst_price` (bukan `list_price`).
- Metode bayar: hanya type `cash`/`bank` dari `pos.payment.method`
  (Customer Account type `pay_later` disaring keluar).
- Sesi: TIDAK auto-open. Kalau tidak ada `pos.session` state
  `opened` untuk config yang dipilih, aplikasi menampilkan pesan
  untuk membuka sesi dulu di POS web Odoo.
- Printer: Bluetooth classic SPP (UUID SPP standar), koneksi hanya
  saat mencetak (tidak dipegang terus).

Rencana (file):
- Murni/testable di JVM: `Money.kt` (format Rupiah, hitung kembalian),
  `Cart.kt` (keranjang + total), `EscPos.kt` (builder byte ESC/POS),
  `PendingOrders.kt` (serialisasi antrean offline), `PosOrderDict.kt`
  (bangun dict order untuk `sync_from_ui`).
- Android: `BluetoothPrinter.kt` (paired + scan + SPP + tulis byte),
  `OdooClient.kt` (+ `executeKw` generik, `syncOrders`,
  pemuatan produk/metode/sesi), `Prefs.kt` (+ printer MAC/nama,
  lebar kertas, antrean), `MainActivity.kt` (layar Printer + Kasir
  nyata), layout `screen_printer.xml` + `screen_cashier.xml`.
- Tes: `manual-build/tests/LogicTests.kt` (main() dengan assert),
  dijalankan di JVM dengan kotlinc + org.json (diambil via curl ke
  manual-build/deps/json-20240303.jar, test-only, gitignored).

TDD: tulis file murni + tes dulu, jalankan tes sampai hijau, baru
sambungkan ke UI. Verifikasi akhir: build manual, `aapt2 dump
badging` (sdkVersion 26 / targetSdkVersion 34 WAJIB ada), `apksigner
verify`, cek alur UI dari kode (tidak ada perangkat fisik di VM).
TIDAK ada order/mutasi apa pun yang dibuat di Odoo produksi selama
pengembangan — riset model hanya via search_read / fields_get /
baca source.

## 2026-12-06 — v0.3.0: kasir + printer (hasil build)

- TDD: file murni ditulis dulu (Money, Cart, EscPos, PendingOrders,
  PosOrderDict, Receipt) + `manual-build/tests/LogicTests.kt`;
  60 assert HIJAU di JVM sebelum UI disambungkan. Satu perbaikan
  selama tes: urutan definisi fungsi lokal di showCashier
  (refreshCartView memanggil updateChangeText — harus dideklarasi
  dulu). org.json untuk tes diambil via curl
  (json-20240303.jar, SHA-256
  3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed,
  test-only, gitignored).
- Riset model (read-only, tanpa mutasi produksi): `pos.config` id 1
  Distro SaJa (payment_method_ids [2,3,1], sesi terbuka 00007);
  metode: Cash id 1 (cash), Bank id 2 (bank), Customer Account id 3
  (pay_later — disaring keluar); produk `available_in_pos` +
  `taxes_id` [9] (pajak 0%); contoh order/lines/payment dibaca untuk
  meniru field persis (full_product_name, tax_ids, payment_date).
- Jalur order: `pos.order.sync_from_ui` (bukan create langsung) —
  dibuktikan dari source server (`pos_order.py`): sync_from_ui ->
  _process_order -> _process_saved_order -> action_pos_order_paid +
  _create_order_picking. Kembalian ditangani server
  (_process_payment_lines membuat payment is_change). Dedup by uuid
  (_get_open_order) — dasar antrean offline.
- File baru: Money.kt, Cart.kt, EscPos.kt, PendingOrders.kt,
  PosOrderDict.kt, Receipt.kt, BluetoothPrinter.kt;
  OdooClient.kt (+ executeKw, syncOrders, odooDomain); Prefs.kt
  (+ printer MAC/nama, paperWidth, pendingOrdersJson);
  MainActivity.kt (showPrinter + showCashier nyata, izin runtime
  Bluetooth, onDestroy stopDiscovery); layout screen_printer.xml +
  screen_cashier.xml ditulis ulang.
- Build manual pertama langsung berhasil (kotlinc tanpa error).
  Terverifikasi: versionCode 3 / versionName 0.3.0, sdkVersion:'26'
  targetSdkVersion:'34', `apksigner verify` lolos, APK 3.568.700
  byte, SHA-256
  ad9f0cfe2e5383906d9d600a49aa796b34ce2da8f8cfd86041c5c9048c3c324c,
  semua class baru ada di classes.dex.
- TIDAK dibuat: order/payment/session apa pun di Odoo produksi
  selama pengembangan. Pemilik menguji sendiri penjualan kecil di
  perangkatnya.
- Masih placeholder: absensi (check-in/out) dan dashboard
  pendapatan harian. Belum diuji: cetak ke printer fisik, login +
  pilih perusahaan di perangkat (dibatasi kebijakan dari VM),
  penjualan nyata end-to-end.

## 2026-12-06 — v0.4.0: paritas UI POS Odoo (gambar, kategori, layout grid, pelanggan, diskon, daftar order, barcode)

### Brainstorm (alasan)
Pemilik menguji v0.3.0 di tablet Xiaomi: print OK, tapi tampilan
kasir "kurang OK" — tidak ada gambar produk, tidak ada menu seperti
POS Odoo. Minta SEMUA fitur POS Odoo dimasukkan ke APK. Sasaran
v0.4.0: kasir terlihat dan berperilaku seperti POS web Odoo —
grid produk bergambar, kategori, panel keranjang, pelanggan,
diskon, daftar order sesi, barcode, info sesi.

### Riset model (read-only, tanpa mutasi produksi)
- `product.product.image_128` (binary) ADA; sampel ~5 KB base64 per
  produk, sebagian produk kosong (placeholder huruf awal). JANGAN
  pakai image_1920.
- Kategori POS: `product.template.pos_categ_ids` (many2many ke
  `pos.category`) — BUKAN `pos_categ_id` (field itu tidak ada di
  Odoo 19 ini). 19 kategori pos.category; 124 template / 473 varian
  saleable + available_in_pos. Contoh: template "A Way Days"
  pos_categ_ids [4] (T-Shirt).
- `res.partner`: hanya 10 partner, SEMUA customer_rank 0 — jadi
  picker pelanggan TIDAK boleh memfilter customer_rank; cari dengan
  ilike nama/telepon saja.
- `pos.order.line`: full_product_name, qty, price_unit, discount,
  price_subtotal_incl, order_id — terverifikasi.
- Tutup sesi: TIDAK ada cara read-only untuk memverifikasi method
  penutup sesi (fields_get tidak menampilkan method). KEPUTUSAN:
  aplikasi TIDAK memanggil penutup sesi; tombol "Tutup Sesi" hanya
  menampilkan dialog yang menjelaskan penutupan dilakukan di POS
  web Odoo. Jangan menebak nama method.

### Plan
1. TDD dulu: logika murni baru (Cart diskon, CategoryFilter,
   BarcodeLookup, ProductImage base64, PosOrderDict diskon+partner,
   PendingOrders field baru, Receipt diskon+pelanggan) + tes JVM
   di LogicTests.kt; jalankan SEBELUM menyambungkan UI.
2. UI: GridView + tile bergambar (decode lazy + LruCache, placeholder
   huruf awal), bar kategori (chip, "Semua" + 19 kategori),
   layout-land (grid kiri, keranjang kanan) + portrait (grid atas,
   keranjang bawah), baris keranjang dengan tombol - / qty / + /
   Disc / Hapus, dialog pelanggan, dialog diskon per baris,
   layar daftar order sesi + detail order, barcode via tombol
   Enter di kotak cari, bar info sesi + dialog tutup sesi.
3. Pertahankan v0.3.0: bayar Tunai/Bank, sync_from_ui, struk
   otomatis + cetak ulang, antrean offline (uuid dedup), setting
   printer, alur login/perusahaan/POS.
4. Verifikasi: tes JVM hijau, build manual, badging
   sdkVersion:'26' targetSdkVersion:'34', apksigner verify, semua
   class baru ada di classes.dex, tanpa order/payment/session yang
   dibuat di produksi.

### Hasil build v0.4.0
- Tes JVM: 88 assert HIJAU (60 lama + 28 baru). Perbaikan selama
  tes: import JSONObject di LogicTests.kt; satu baris tes yang
  tergabung saat edit (dipisah lagi); perintah run tes butuh
  kotlin-stdlib.jar di classpath java (diperbaiki di header file
  tes).
- Build manual berhasil; terverifikasi: versionCode 4 /
  versionName 0.4.0, sdkVersion:'26' targetSdkVersion:'34',
  `apksigner verify` lolos, APK 3.630.611 byte, SHA-256
  9fb1db18255927eb280fed70ef43942bd9414fea3279f9c9805265bea4e53c23,
  layout-land/screen_cashier.xml ada di APK, semua class baru ada
  di classes.dex.
- File baru: ProductImage.kt (decode base64, filter kategori,
  barcode), ShopProduct.kt, ProductGridAdapter.kt, CartAdapter.kt;
  layout item_product_tile.xml, item_cart_line.xml,
  dialog_customer.xml, screen_session_orders.xml,
  screen_order_detail.xml, layout-land/screen_cashier.xml,
  values/colors.xml + strings.xml; MainActivity.kt (showCashier
  ditulis ulang + showSessionOrders/showOrderDetail/
  showCustomerDialog/showDiscountDialog); Cart.kt (diskon),
  PendingOrders.kt + PosOrderDict.kt + Receipt.kt (diskon &
  pelanggan).
- Perbaikan selama compile: import LinearLayout; applyFilter harus
  dideklarasi sebelum refreshCategoryBar (local fun Kotlin tidak
  bisa forward-reference); adapter dideklarasi lateinit karena
  dibuat setelah local fun.
- TIDAK dibuat: order/payment/session apa pun di Odoo produksi
  selama pengembangan (riset hanya search_read/fields_get).
- Masih belum ada vs POS web Odoo: diskon global per order,
  multi-pembayaran dalam satu order, edit/refund order terbayar,
  Customer Account / piutang, stok per produk di tile, scan barcode
  kamera, kasir offline penuh, absensi + dashboard (masih
  placeholder), tutup sesi dari aplikasi (sengaja tidak dibuat —
  lihat atas).
- Belum diuji di perangkat: tampilan grid/kategori di tablet,
  penjualan nyata end-to-end dengan gambar + diskon + pelanggan.

## 2026-12-06 — v0.4.1: hierarki kategori + pemilih varian (rencana Superpowers)

### Brainstorm — masalah dari uji pemilik (v0.4.0 di tablet)
1. Kategori: bar menampilkan 19 chip datar ("Semua" + semua kategori).
   Pemilik mengharapkan sub-category. BUKAN bug data: riset read-only
   membuktikan `pos.category` punya hierarki nyata — 19 kategori,
   4 induk (Events 1, Accessories 2, Fashion 3, Lifesyle 14 — typo
   "Lifesyle" memang begitu di Odoo) + 15 anak (Bag/Cap/Flag/Hat/
   Scarf di bawah Accessories; Jersey/Polo/Shorts/T-Shirt/Hoodie/
   Jacket/Pants/Shoes di bawah Fashion; Other/Perfume di bawah
   Lifesyle). Penyebabnya kode: v0.4.0 memuat hanya id+name (tanpa
   parent_id) dan merender semua chip dalam satu baris.
2. Varian: grid menampilkan satu tile per `product.product` (varian)
   — 12 tile "NS Kempol" yang identik, tanpa info varian. Pemilik
   tidak bisa memilih lengan/warna. Data varian terverifikasi: NS
   Kempol (template 174) punya 4 atribut — Brand (1 nilai, No
   Surrender), Size M/L/XL, Lengan Panjang (+Rp15.000) / Pendek,
   Color Doreng / Army Green — 12 varian product.product dengan
   `product_template_attribute_value_ids`, lst_price per varian
   (Panjang Rp170.000, Pendek Rp155.000), barcode per varian
   (BR000338 dst). Produk dimuat sebagai variant rows; info varian
   hilang karena `product.template.attribute.value` tidak pernah
   dibaca.

### Plan
- Kategori: muat parent_id; baris 1 = "Semua" + induk; baris 2 =
  anak dari induk terpilih (sembunyi bila tidak ada); filter: induk
  = cocok bila template termasuk induk ATAU keturunannya; anak =
  cocok persis. Logika murni di CategoryTree + tes.
- Varian: kelompokkan variant rows per template → 1 tile per
  template (harga tunggal atau rentang "Rp155.000 – Rp170.000",
  badge jumlah varian). Ketuk template 1 varian = tambah langsung;
  >1 varian = dialog pemilih: tiap atribut multi-nilai (Brand yang
  1 nilai disembunyikan) sebagai tombol pilihan; harga + jumlah
  cocok diperbarui live; tombol Tambah aktif hanya bila tepat 1
  varian cocok; varian terpilih masuk keranjang dengan label
  ("Panjang, Doreng, M") yang tampil di baris keranjang, struk,
  dan full_product_name order Odoo (product_id tetap id varian).
  Barcode tetap menambah varian persis secara langsung.
- TDD: tes logika murni dulu (CategoryTree, VariantSelection),
  jalankan SEBELUM menyambungkan UI.
- Verifikasi: badging sdkVersion 26 / targetSdkVersion 34,
  apksigner verify; tidak ada order produksi yang dibuat saat
  pengembangan (riset read-only saja).

### Hasil build v0.4.1
- Tes logika JVM: 117 assert hijau (24 baru: 11 CategoryTree +
  13 VariantSelection) — dijalankan SEBELUM UI disambungkan.
- Build manual berhasil; APK `app/build/outputs/apk/debug/app-debug.apk`:
  versionName 0.4.1, versionCode 5, 3.671.571 byte, SHA-256
  `12c7c77c7613955f32bbbf27eaa9cbac4ae6f7fc712afc397f91426f336f1649`.
  Badging terverifikasi: `sdkVersion:'26'`, `targetSdkVersion:'34'`;
  `apksigner verify` lolos. Class baru (VariantSelection,
  CategoryTree, CategoryNode, PtavInfo, ShopVariant,
  showVariantDialog) terkonfirmasi ada di classes.dex.
- Dua error kompilasi selama pengembangan (keduanya forward
  reference local fun di Kotlin — `refreshPicker` di dialog varian
  dan `refreshSubcategoryBar` di bar kategori): diperbaiki dengan
  mendeklarasikan fungsi lokal SEBELUM dipakai. Pelajaran: di
  Kotlin, local fun tidak bisa dipanggil sebelum deklarasinya,
  termasuk dari dalam lambda.
- Tidak ada order/payment/session yang dibuat di Odoo produksi
  (riset read-only saja). Tidak ada GitHub release v0.4.1 —
  pemilik menunda ("nanti saja").

### Yang masih belum ada (vs POS web Odoo)
- Diskon global per order; multi-pembayaran dalam satu order;
  edit/refund order yang sudah dibayar; Customer Account/piutang;
  stok per produk di tile; scan barcode via kamera; kasir offline
  penuh; absensi dan dashboard pendapatan harian (masih placeholder).
- Atribut di dialog varian diurutkan menurut id atribut (Size,
  Lengan, Color) — bukan urutan baris atribut Odoo; urutan ini
  deterministik dan sama untuk semua produk di toko ini.

## 2026-12-06 — v0.5.0: Absensi + Dashboard Pendapatan (plan, Superpowers)

Brainstorm: dua layar placeholder terakhir. Absensi = daftar karyawan +
state + create/write hr.attendance (aksi tulis pertama selain order
POS; hanya terjadi dari ketukan pemilik di aplikasi, tidak pernah dari
pengembangan). Dashboard = agregasi read-only pos.order + pos.payment
sesi terbuka. Keduanya memakai ulang pola yang sudah ada: runBg +
OdooClient.searchRead/executeKw, adapter ListView sederhana, Money.

Riset model (read-only, 6 Des 2026):
- hr.employee: name, attendance_state (selection checked_in /
  checked_out), job_title, company_id, active. Karyawan aktif: Kasir
  Distro (id 4, Cashier, checked_out), cukdus (id 1, checked_out).
- hr.attendance: employee_id, check_in, check_out, worked_hours,
  date. Odoo menyimpan datetime dalam UTC.
- pos.payment: payment_method_id, amount, pos_order_id, session_id,
  payment_date. Dashboard: agregasi per nama metode + total + jumlah
  order; Tunai/Bank dikenali dari nama metode (Cash/Tunai, Bank).

Plan:
1. File logika murni baru: Attendance.kt (parse datetime UTC Odoo,
   format WIB, status hari ini dari record terbuka, domain "hari ini"
   dalam UTC) + Revenue.kt (agregasi order + payment per metode).
2. TDD: tambah assert di manual-build/tests/LogicTests.kt, jalankan
   dulu sebelum UI disambungkan.
3. UI: tulis ulang showAttendance (daftar karyawan + status + dialog
   Check In/Out) dan showDashboard (total per metode + daftar order
   sesi + tombol Refresh); update screen_attendance.xml dan
   screen_dashboard.xml. PIN karyawan TIDAK dibuat (keputusan pemilik
   masih terbuka) — absensi memakai daftar pilih nama saja.
4. Bump 0.5.0 / versionCode 6, update README + CHANGELOG, build
   manual, verifikasi badging (sdkVersion 26 / targetSdkVersion 34)
   + apksigner verify.

### Hasil build v0.5.0 (6 Des 2026)
- TDD: 147 assert JVM hijau (29 baru: 18 Attendance + 11 Revenue)
  sebelum UI disambungkan. Satu konstanta epoch di tes sempat salah
  (1796506800000) dan diperbaiki ke nilai terverifikasi 1796526000000
  via `date -d`; daftar file kompilasi tes juga diperbarui (VariantSelection.kt
  + ShopProduct.kt kini ikut dikompilasi — header LogicTests.kt sudah
  diperbaiki).
- Build manual berhasil: APK 3.708.435 byte, SHA-256
  0b3af2a1605af9f00be10cc73afd8e3d3620c1655a972feefcb74c6eeedcd2e9,
  versionName 0.5.0 / versionCode 6, sdkVersion:'26',
  targetSdkVersion:'34', `apksigner verify` lolos. Class baru
  (Attendance, Revenue, EmployeeAttendance) + lambda showAttendance /
  showDashboard terkonfirmasi di classes.dex.
- Dashboard memfilter order hari ini saja (date_order >= awal hari
  WIB dalam UTC) — sesi SaJa sudah terbuka sejak 2 Des, jadi tanpa
  filter ini "hari ini" akan salah. Status absensi mengutamakan
  record terbuka hari itu di atas attendance_state tersimpan (bisa
  tertinggal bila ditulis dari perangkat lain).
- TIDAK dilakukan: tidak satu pun record hr.attendance / order /
  payment / session dibuat di produksi selama pengembangan (riset
  hanya search_read/fields_get read-only). PIN karyawan tidak dibuat
  (keputusan pemilik masih terbuka). Tidak ada GitHub release (pemilik
  menunda). Tidak ada yang dipublikasikan.
- Belum bisa diverifikasi dari VM: tampilan absensi/dashboard di
  tablet dan aksi nyata (check-in/out, dashboard setelah penjualan)
  — baru bisa dipastikan lewat uji pemilik di perangkat.

## 2026-12-06 — v0.6.0: Struk ala POS web Odoo + onboarding sekali saja (plan, Superpowers)

Brainstorm: dua keluhan pemilik setelah uji v0.5.0. (1) Struk cetak
tidak sama dengan desain struk POS web Odoo — struk lama hanya nama
toko + config + "No:" + tanggal UTC mentah, tanpa alamat/telepon/
email/website perusahaan, tanpa nama kasir, tanpa Subtotal, tanpa
footer config. (2) Setiap buka aplikasi ditanya lagi unit bisnis +
setting printer — seharusnya sesudah setup pertama, buka aplikasi
tinggal login (masuk sebagai siapa), langsung ke Kasir.

Riset model (read-only, 6 Des 2026):
- pos.config "Distro SaJa" (id 1): receipt_header = False (kosong),
  receipt_footer = "Barang yang sudah dibeli tidak dapat
  dikembalikan."
- res.company (id 1): Distro SaJa, Jl. B. S. Riyadi 76A, Oro-oro
  Dowo, Malang 65119, Indonesia, +6285196167726,
  distrosaja@gmail.com, https://distrosaja.id
- pos.order: amount_tax selalu 0.0 di semua order yang dicek;
  user_id = "Kasir Distro" (nama kasir tersedia dari res.users).
- Tidak ada nilai hardcoded Distro SaJa di struk baru — semua
  dibaca dari res.company + pos.config saat kasir memuat data.

Plan:
1. Logika murni baru: ReceiptInfo (alamat/telepon/email/website/
   header/footer/kasir) + LaunchRoute (resolve ONBOARDING vs LOGIN,
   afterLogin CASHIER vs COMPANY, migrasi: flag belum pernah ditulis
   tapi company+config tersimpan = setup selesai).
2. TDD: tambah assert di manual-build/tests/LogicTests.kt
   (matriks rute + struk lebar 32/48), jalankan dulu sebelum UI.
3. Receipt.kt: desain ulang sesuai urutan struk POS web — nama
   perusahaan tebal rata tengah, alamat/kontak, receiptHeader,
   "No. Struk:" + tanggal WIB, "Kasir:", "Pelanggan:", baris,
   Subtotal (hanya bila ada diskon), Diskon, Pajak (hanya bila
   tax > 0 — saat ini 0, jadi tidak tampil), TOTAL tebal, Bayar,
   Kembali, footer config, "Terima kasih", potong. QR/barcode TIDAK
   ditambahkan: builder EscPos minimal tidak punya dukungan barcode
   yang teruji dan order tidak membawa URL invoice.
4. Prefs.kt: onboardingDone, cashierName, field perusahaan/struk;
   clearCompanyAndConfig() + clearAllSetup() (tetap simpan
   paperWidth + pendingOrdersJson — antrean offline tidak boleh
   hilang saat reset).
5. MainActivity: onCreate selalu LOGIN bila URL server ada; login
   sukses ambil nama res.users -> cashierName, lalu CASHIER bila
   setup selesai else COMPANY; tombol Selesai printer set flag;
   loadData() kasir verifikasi pos.config masih ada (bila tidak,
   clear + kembali ke COMPANY dengan pesan) dan cache header/footer
   + detail res.company; printer tersimpan tidak ter-pair = peringatan
   non-blocking saja; Settings tambah Ganti Unit Bisnis, Ganti
   Printer (kembali ke Kasir), Ubah Server (ganti URL = hapus
   login/company/config/flag), Atur Ulang Pengaturan Awal (dialog
   konfirmasi -> clearAllSetup -> ONBOARDING); simpan onboarding
   dengan URL berubah = hapus kredensial server lama.
6. Bump 0.6.0 / versionCode 7, update README + CHANGELOG, build
   manual, verifikasi badging (sdkVersion 26 / targetSdkVersion 34)
   + apksigner verify.

### Hasil build v0.6.0 (6 Des 2026)
- TDD: 177 assert JVM hijau (30 baru: 11 LaunchRoute + 19 Receipt
  v0.6.0) sebelum UI disambungkan. Satu tes footer gagal dulu
  karena footer 50 karakter ter-wrap jadi dua baris di lebar 32 —
  tes diperbaiki untuk memeriksa kedua potongan, bukan string utuh.
- Build manual berhasil: APK 3.833.469 byte, SHA-256
  c02dcb16bbe9e911a14c7d89919ffd34c7fc2daa880c4e7aac8fd61ffdf9d7d1,
  versionName 0.6.0 / versionCode 7, sdkVersion:'26',
  targetSdkVersion:'34', `apksigner verify` lolos. Class baru
  (LaunchRoute, ReceiptInfo) + lambda showIconDialog terkonfirmasi
  di classes.dex (1713 class descriptor).
- Struk: diuji di level byte (tes JVM) — alamat/kontak/footer/
  kasir/WIB muncul di lebar 32 dan 48; Subtotal hanya dengan
  diskon; Pajak hanya bila tax > 0. Nilai perusahaan dibaca live
  dari res.company + pos.config saat kasir memuat data dan di-cache
  di Prefs; tidak ada yang di-hardcode.
- Ikon: digambar dengan PIL (manual-build/icons/make_icons.py) —
  struk hijau #02AB37 (bawaan), keranjang biru #1E6FD9, toko oranye
  #E8910C; mipmap 48–192 + adaptive foreground 432 + background
  XML. Manifest: application icon = mipmap-anydpi-v26/ic_launcher.xml
  (adaptive), roundIcon = ic_launcher_round.xml; dua activity-alias
  (.LauncherCart, .LauncherStore, enabled=false, targetActivity
  .MainActivity) terverifikasi di APK via `aapt2 dump xmltree`
  dan `dump badging` (icon='res/mipmap-anydpi-v26/ic_launcher.xml').
  Aliases dideklarasikan langsung di manifest karena build manual
  aapt2 tidak menjalankan manifest merger Gradle — dan terbukti
  masuk ke APK. Satu bug kompilasi sempat muncul: `X to alias ==
  ...` di Kotlin diparse sebagai `(X to alias) == ...` karena
  infix `to` mengikat lebih kuat dari `==` — diperbaiki dengan
  tanda kurung di sekeliling perbandingan.
- Batas jujur ikon: gambar sendiri dari galeri TIDAK bisa jadi
  launcher icon (Android tidak mengizinkan bitmap sembarang sebagai
  ikon launcher saat runtime). Yang diimplementasikan: gambar
  disimpan ke filesDir/custom_logo.png, tampil sebagai logo header
  di aplikasi, dan bisa dibuat pinned shortcut layar utama lewat
  ShortcutManager (butuh konfirmasi pengguna; launcher yang tidak
  mendukung akan menampilkan pesan). Penjelasan ini ada di Settings
  (satu baris di bawah tombol "Ubah Ikon Aplikasi") dan di dialog
  setelah gambar disimpan.
- TIDAK dilakukan: tidak satu pun order/payment/session/attendance
  dibuat di produksi selama pengembangan (riset hanya search_read
  read-only). Tidak ada GitHub release (pemilik menunda). Tidak ada
  yang dipublikasikan. Package name dan debug keystore tidak berubah.
- Belum bisa diverifikasi dari VM: tampilan struk cetak di printer
  (bandingkan dengan struk POS web), alur buka-kedua (harus mendarat
  di Login, bukan pilih unit bisnis), pergantian ikon launcher di
  tablet (launcher kadang butuh buka-tutup aplikasi dulu untuk
  refresh ikon), dan pilihan gambar sendiri + shortcut — semuanya
  baru bisa dipastikan lewat uji pemilik di perangkat.

## 2026-12-06 — v0.6.0 follow-up: ikon digenerate otomatis saat build (tanpa bump versi)

- Masalah: push GitHub v0.6.0 (commit 1c874a01) hanya berisi 61 file
  teks — 18 PNG ikon (15 mipmap + 3 adaptive foreground) tidak bisa
  lewat push-files yang hanya menerima teks, sehingga clone baru
  tidak bisa build (aapt2 gagal: resource mipmap yang dirujuk
  manifest tidak ada).
- Perbaikan (tanpa mengubah desain ikon):
  - `manual-build/build.sh` langkah 0 baru: bila ada satu pun dari
    18 PNG ikon yang hilang, jalankan
    `manual-build/icons/make_icons.py` sebelum aapt2 compile. Bila
    semua PNG sudah ada, tidak ada yang di-generate ulang (build
    tetap cepat, output stabil). Bila Pillow tidak terpasang, build
    berhenti dengan pesan jelas (`pip install Pillow`).
  - `manual-build/icons/make_icons.py`: path res/ kini dihitung
    relatif terhadap lokasi skrip (dulu hardcoded
    /home/hatch/workspace/...), jadi generator jalan dari checkout
    mana pun.
- Verifikasi clean-clone: salinan proyek ke /tmp (tanpa app/build
  dan manual-build/work), 18 PNG dihapus, `bash
  manual-build/build.sh` dari salinan itu berhasil. 18 PNG
  ter-generate ulang dan byte-identik dengan aslinya (deterministik).
  APK hasil: 3.833.469 byte, SHA-256
  877590af1cfeba1dc23601b6998ac1e612491a468372be4c3824e9ab9d602229,
  badging: versionCode 7, versionName 0.6.0, sdkVersion '26',
  targetSdkVersion '34', application icon
  'res/mipmap-anydpi-v26/ic_launcher.xml'. Build in-place di proyek
  asli juga jalan (APK 3.833.469 byte, SHA-256
  9360101c7fe9e49826255ab10a4dc1a37925b411dd54091675e4241a8295015a).
- Perbandingan SHA dengan APK v0.6.0 yang sudah didistribusikan
  (c02dcb16bbe9e911a14c7d89919ffd34c7fc2daa880c4e7aac8fd61ffdf9d7d1,
  3.833.469 byte): SHA berbeda, ukuran byte sama persis. Penyebabnya
  hanya timestamp di dalam zip + blok signature apksigner — semua isi
  APK di luar META-INF (AndroidManifest.xml, resources.arsc,
  classes.dex, semua layout dan semua PNG ikon) diverifikasi
  byte-identik antara APK hasil clean-clone dan APK yang
  didistribusikan. Kode dan resource tidak berubah; tidak ada APK
  yang dikirim ulang.
- README.md: catatan singkat bahwa PNG ikon adalah artifact
  generate (build.sh membuatnya bila hilang; tidak di-commit karena
  jalur push GitHub teks saja).

## 2026-12-06 — v0.7.0: struk dari Receipt Design Odoo + login PIN kasir (plan, Superpowers)

### 1. Brainstorm — dua permintaan pemilik (uji v0.6.0)
- Struk harus mengikuti desain yang Hana pakai di Odoo:
  https://distrosaja.id/odoo/action-824/1 = "Receipt Designs"
  (pos.receipt.design). Dipakai: **"Standard 80 mm" (id 1, default
  config 1)** — desain ke-2 "test standar 80mm" (id 2) JANGAN dipakai.
- Login harus seperti https://distrosaja.id/pos/ui/1/login — pilih
  kasir + masukkan PIN, bukan username/password.

### 2. Riset (read-only via Odoo Direct, terverifikasi 6 Des 2026)
- Desain id 1: paper 80mm, width_mm 72, logo_width_pct 45, font
  condensed 10, render_mode blocks, default_config_ids [1],
  logo (desain) kosong. pos.config 1: receipt_design_id [1,
  'Standard 80 mm'], use_custom_receipt True, receipt_header kosong,
  receipt_footer "Barang yang sudah dibeli tidak dapat dikembalikan."
- 18 blok berurutan: Logo (center), Company Info (center), POS
  Header Text / config_header (center), Separator (dashed), Order
  Info (left), Cashier (left), Customer (left, has_customer),
  Separator (dashed), Order Lines (left, show_discount=true,
  show_unit_price=true, show_product_code=false), Separator
  (solid), Tax Breakdown (has_taxes), Total (bold), Payments,
  Change Due (has_change), Separator (dashed), POS Footer Text /
  config_footer (center), Custom Text (center, "Thank you for your
  purchase!\nOpen Every Day\n09.00 - 21.00"), QR Code (center,
  qr_source portal).
- Preview (preview_html) memberi format pastinya: header perusahaan
  (nama, jalan, "65119 Malang", "Tel: +6285196167726"), "Order
  00042-001-0001" + "06/12/2026 18:58", "Served by <nama kasir>",
  pelanggan (nama/alamat/Tax ID bila ada), baris "nama / qty x Rp
  harga satuan (-10%) / total baris", "Tax 15% (A) on Rp 83.91 /
  Rp 12.59", "TOTAL", "Cash / Rp 260.00", "Change / Rp 9.50",
  footer, custom text. (Preview memakai data demo — yang dipakai
  strukturnya, bukan nilainya.)
- Logo perusahaan ADA di res.company (logo base64 ~100 KB) — blok
  Logo bisa dicetak sebagai raster ESC/POS (GS v 0).
- QR Code TIDAK bisa diisi: pos.order.access_url bernilai "#" untuk
  semua order — tidak ada URL portal yang bisa di-encode. Blok QR
  dilewati (dicatat di sini; bukan QR palsu).
- Tax Breakdown: data per-tarif tidak tersedia saat cetak (aplikasi
  mengirim amount_tax 0.0; tidak ada pajak terkonfigurasi) — bila
  tax > 0, dicetak satu baris "Pajak" total seperti v0.6.0.
- hr.employee punya field `pin` (char); kedua karyawan aktif
  (Kasir Distro id 4, cukdus id 1) SUDAH punya PIN (diverifikasi
  lewat domain pin != False, tanpa pernah membaca nilai PIN).
- Label blok mengikuti desain Odoo (bahasa Inggris: "Order",
  "Served by", "TOTAL", "Change") karena itulah yang dirender
  desainnya; teks custom dari blok Text dicetak verbatim.

### 3. Plan
- Baru: `ReceiptDesign.kt` (pure) — model blok + desain, parse dari
  JSON search_read, evaluasi kondisi (always/has_customer/has_taxes/
  has_change), dan `Receipt.buildWithDesign(...)` yang merender
  blok demi blok sesuai urutan sequence. `Receipt.build(...)`
  v0.6.0 dipertahankan sebagai fallback bila desain tidak termuat
  (offline / config tanpa desain).
- Baru: `RasterImage.kt` (pure) — ARGB IntArray -> byte raster
  ESC/POS (GS v 0, threshold 128) untuk blok Logo; scaling bitmap
  dilakukan di MainActivity (Bitmap.createScaledBitmap), encode-nya
  murni dan teruji JVM.
- Baru: `PinLogin.kt` (pure) — SHA-256 (MessageDigest), hash PIN =
  sha256("<employeeId>:<pin>"), verify, mode login (PIN vs
  password), encode/decode cache karyawan+hash untuk offline.
  PIN mentah tidak pernah disimpan/di-log; yang disimpan hanya hash.
- EscPos: `separator(style)` ("dashed" = "-", "solid" = "=") dan
  `rasterImage(bytes)`.
- Attendance: `formatWibShort` ("dd/MM/yyyy HH:mm") untuk blok
  Order Info.
- PendingOrder: tambah `partnerPhone`, `partnerAddress` (default ""
  — order antrean lama tetap bisa di-decode).
- MainActivity: loadData() memuat desain struk (pos.config
  receipt_design_id -> pos.receipt.design + blocks) + logo
  perusahaan (bila ada blok Logo) dan men-cache-nya (desain JSON di
  Prefs, logo di filesDir/receipt_logo.png); pembayaran/retry
  memakai buildWithDesign bila desain ada. showLogin() bercabang:
  kredensial service tersimpan + setup selesai -> layar PIN;
  selebihnya login password seperti biasa. Layar PIN baru
  (screen_pin_login.xml): daftar karyawan + pad numerik + tombol
  Masuk + "Login dengan password". Ganti Kasir dari layar Kasir
  (kedua layout) -> layar PIN. Settings tambah "Login dengan
  Password" (fallback pemilik). Absensi menandai kasir yang login
  dengan " — Anda".
- TDD dulu: tes render blok (urutan, kondisi, separator solid,
  diskon inline, custom text verbatim, QR dilewati, fallback),
  tes raster, tes PIN (vektor SHA-256, benar/salah, tanpa PIN,
  cache offline), tes mode login. Baru sambung UI, lalu build +
  badging.

### 4. Hasil build
- TDD dulu: 234 assert JVM hijau (177 lama + 57 baru: 30 Receipt
  Design/render + 5 RasterImage + 3 separator + 3 formatWibShort +
  2 PendingOrders partner + 13 PinLogin + 1 kondisi). Tiga tes
  sempat gagal saat pertama jalan dan diperbaiki di sisi TES
  (bukan kode): pemisah di struk mengandung byte perintah ESC
  alignment sehingga dicek dengan `contains` bukan persamaan
  baris penuh; kasus "tanpa kembalian" memakai order contoh yang
  ternyata punya kembalian Rp40.000, jadi dipakai copy dengan
  change 0.
- APK: `app/build/outputs/apk/debug/app-debug.apk` — 3.882.698
  byte, SHA-256
  af8e7057246c362693508f04239b53124b15010a060bfe1a4783d6f25027084b.
  `apksigner verify` lolos. Badging: package
  `id.distrosaja.pos`, versionCode 8, versionName 0.7.0,
  sdkVersion '26', targetSdkVersion '34', icon adaptive.
  `PinLogin`, `ReceiptDesign`, `RasterImage`, `showPinLogin`,
  `buildWithDesign`, `buildReceiptBytes` terkonfirmasi di
  classes.dex; `res/layout/screen_pin_login.xml` ada di APK;
  "Ganti Kasir" dan "Login dengan Password" terkonfirmasi di
  xmltree layout kasir/settings.
- Satu jejak R8 ("Should never be called") muncul di log build
  saat langkah d8, sama seperti build sebelumnya — build tetap
  selesai (exit 0) dan classes.dex terisi; bukan error.
- Yang TIDAK dilakukan (sesuai batas): tidak satu pun
  order/payment/session/attendance dibuat atau ditutup di produksi
  (riset hanya search_read/fields_get/read); tidak ada nilai PIN
  atau password yang dicetak/di-log/disimpan — PIN hanya dibaca ke
  memori untuk di-hash; tidak ada yang dipublikasikan; tidak ada
  GitHub release (pemilik menunda); package name dan debug
  keystore tidak berubah.
- Yang masih belum ada / belum bisa diverifikasi dari VM:
  tampilan layar PIN dan struk cetak dari desain di printer fisik,
  login PIN offline, pergantian kasir di tablet — semuanya baru
  bisa dipastikan lewat uji pemilik di perangkat. Tetap belum ada
  vs POS web: diskon global, multi-pembayaran, edit/refund order,
  piutang pelanggan, stok di tile, scan barcode via kamera, tutup
  sesi dari aplikasi (sengaja), polish Figma.
- Alur uji pemilik: (1) Tutup aplikasi lalu buka lagi — harus
  mendarat di layar PIN (daftar kasir), bukan login password.
  (2) Ketuk "Kasir Distro", masukkan PIN -> langsung ke Kasir;
  nama kasir tampil di Absensi dengan "— Anda". (3) Buat satu
  penjualan kecil, bayar tunai — bandingkan struk cetak dengan
  desain "Standard 80 mm" di Odoo: logo di atas, alamat + Tel,
  "Order <ref>" + tanggal dd/MM/yyyy HH:mm WIB, "Served by
  <nama>", baris "2 x Rp... (-10%)", separator solid "=" sebelum
  TOTAL, "Cash" + tendered, "Change" + kembalian, footer config,
  "Thank you for your purchase! Open Every Day 09.00 - 21.00".
  (4) "Ganti Kasir" -> kembali ke layar PIN; pilih kasir lain.
  (5) PIN salah -> pesan "PIN salah", boleh coba lagi.

## v0.7.1 — PIN login via pos.session.load_data + logo alpha + QR (6 Des 2026)

### Rencana (Superpowers: brainstorm -> plan -> TDD -> verifikasi)

Umpan balik pemilik (uji v0.7.0 di tablet): (1) layar PIN tidak
menampilkan daftar kasir — hanya tombol masukkan PIN — jadi login
pakai password; (2) hasil print sangat tidak sesuai desain;
(3) blok QR dipertanyakan — secara logika sesi POS harusnya bisa
mengeluarkan QR.

### Riset akar masalah (read-only, terverifikasi)

1. **PIN list kosong — AKAR: hak akses akun kasir.** Akun service
   (res.users id 7, distrosaja@gmail.com) TIDAK punya grup
   "Employees / Officer" (hr.group_hr_user, id 65) — grupnya hanya
   1, 9, 18, 21, 22, 41, 55, 59 (Point of Sale / User), 71, 73
   (dicek langsung di DB). ir.model.access hr.employee: read hanya
   untuk hr.group_hr_user + Administrator. Simulasi di odoo shell
   sebagai user 7 membuktikan: `hr.employee.search_read` (dengan
   ATAU tanpa field `pin`) GAGAL AccessError ("fields pin not
   available for employee public profiles" / "field version_id").
   Jadi load() layar PIN selalu masuk catch OdooException, daftar
   tetap kosong, hanya pad + tombol Masuk yang terlihat.
   **Jalur yang benar (dipakai POS web sendiri):**
   `pos.session.load_data(['hr.employee'])` — pos_hr
   (`pos_hr/models/hr_employee.py`) memuat hr.employee lewat
   `pos.load.mixin` dengan `_load_pos_data_read` yang sengaja
   bypass hak akses + `get_barcodes_and_pin_hashed()` (sudo,
   hash SHA-1 PIN). Simulasi sebagai user 7: load_data pada sesi
   terbuka 12 mengembalikan 2 karyawan (id '4'/'1' sebagai
   STRING, name, user_id, work_contact_id, _role cashier/manager,
   _barcode SHA-1, _pin SHA-1 40 hex). Syarat: grup
   point_of_sale.group_pos_user (dipenuhi) + ada sesi terbuka.
   Perbaikan: PIN login memakai load_data; verifikasi PIN jadi
   SHA-1(entered) vs _pin (bukan SHA-256 "id:pin" v0.7.0); hash
   SHA-1 yang di-cache untuk offline (sudah hash, aman disimpan).
   Bila tidak ada sesi terbuka -> pesan jelas + fallback cache +
   tombol login password. Layar PIN tidak pernah lagi tampil
   kosong tanpa penjelasan: ada tombol "Coba Lagi".
   Catatan terkait (di luar 3 isu, dilaporkan ke pemilik, TIDAK
   diubah di Odoo): layar Absensi juga membaca hr.employee langsung
   -> akan gagal dengan cara yang sama; daftarnya dialihkan ke
   hasil load_data yang sama. Dan hr.attendance CREATE = False
   untuk user 7 (hanya grup "Attendances / Officer" id 88 yang
   boleh create) -> check-in lewat aplikasi akan ditolak Odoo
   sampai pemilik memberi hak itu — keputusan pemilik, bukan kode.

2. **Struk "sangat tidak sesuai" — AKAR UTAMA: logo.** Logo
   perusahaan (res.company) adalah PNG 1920x1600 RGBA, 85%
   pikselnya transparan (2.608.373 transparan vs 463.627 opaque,
   dicek dengan PIL). RasterImage.encode MENGABAIKAN alpha:
   piksel transparan RGB (0,0,0) -> luminance 0 -> dicetak HITAM.
   Hasilnya: balok hitam raksasa di atas struk. Perbaikan: alpha
   < 128 -> putih (kertas); hitam hanya bila alpha >= 128 DAN
   luminance < 128.
   Divergensi lain vs preview desain (preview_html id 1):
   company_info desainer mencetak nama, street,
   "{zip} {city}" ("65119 Malang"), "Tel: {phone}" — TANPA email /
   website / negara. v0.7.0 mencetak "Malang 65119" + email +
   website + negara. Perbaikan: blok company_info di
   buildWithDesign memakai format desainer (zip dulu, prefix
   "Tel: ", tanpa email/website/negara); layout fallback v0.6.0
   tidak diubah. Tambahan: penanda layout di layar kasir
   ("Struk: desain 'Standard 80 mm'" / "Struk: layout standar
   (desain tidak termuat)") supaya fallback tidak lagi diam-diam.

3. **QR — NILAI ASLI ADA.** Desainer struk adalah addon pihak
   ketiga `sdlc_pos_receipt_designer` (bukan core Odoo). Blok QR
   (id 18, qr_source "portal", qr_size 96) di
   `designed_receipt.js:qrCodeSrc` meng-encode
   `{baseUrl}/pos/ticket/validate?access_token={token}` — sama
   dengan QR struk klasik Odoo (`order_receipt.js:qrCode`).
   Perusahaan mengaktifkan ticket QR
   (point_of_sale_use_ticket_qr_code=true, display
   qr_code_and_url). Token ada di pos.order.access_token
   (UUID, dibuat `_ensure_access_token()` saat sync_from_ui);
   access_url "#" memang bukan URL-nya — itu jebakan v0.7.0.
   Perbaikan: sesudah sync, baca access_token lewat readOrderRef
   yang diperluas; URL dibangun dari serverUrl + token; blok
   qrcode dirender dengan perintah ESC/POS QR standar GS ( k
   (model 2, EC level M, ukuran modul diturunkan dari qr_size:
   max(2, qr_size / 49)); URL tidak dicetak sebagai teks (blok
   desain hanya QR). Bila token tidak didapat, blok dilewati.
   Catatan: printer harus mendukung GS ( k (umumnya ya); bila
   printer pemilik tidak mendukung, fallback berikutnya adalah
   QR raster (butuh encoder QR di Kotlin) — dilaporkan bila
   terjadi.

### Bukti foto pemilik (19:25 & 19:26 WIB, 6 Des 2026) — mengonfirmasi + menambah akar masalah

Screenshot layar PIN (19.25.17): judul "Login Kasir", teks "Pilih
kasir, lalu masukkan PIN", pad tampil, daftar kasir KOSONG, pesan
error persis seperti prediksi riset di atas: "Tidak bisa membaca
PIN karyawan dari Odoo: The fields "pin", which you are trying to
read, are not available for employee public profiles." Tombol MASUK
nonaktif, "LOGIN DENGAN PASSWORD" tampil. BUKAN bug layout —
ListView ada (tinggi 180dp) tapi load-nya gagal. Root cause #1
TERBUKTI 100%.

Foto struk (19.26.06): dua temuan baru.
(a) Struk pertama tercetak dengan layout FALLBACK ("Terima kasih"
hanya ada di layout v0.6.0, bukan di desain) — jadi pada penjualan
itu desain TIDAK termuat. Penyebab pastinya tidak bisa dipastikan
dari VM (load desain di-catch diam-diam di v0.7.0; semua field
desain/blok dicek via ir.model.fields: TIDAK ada field groups,
jadi bukan pembatasan field; kemungkinan transient). Perbaikan:
kegagalan load desain kini DICATAT (designLoadError) dan tampil di
layar Kasir; ada tombol "Muat Ulang" untuk retry (pesan "ketuk
Muat Ulang" di v0.7.0 menunjuk tombol yang tidak ada).
(b) Kotak hitam pekat setelah "Terima kasih" = logo raster dengan
bug alpha (kotak hitam berisi coretan putih kecil = artwork logo
yang terang di atas latar transparan yang tercetak hitam) —
root cause #2 TERBUKTI oleh foto.
(c) "Cetak Ulang" menghasilkan halaman panjang penuh huruf 'a'
kecil berpola diagonal — BUKAN struk. Mekanisme: job print ditulis
sekaligus lalu socket ditutup 300 ms kemudian; struk raster ~8 KB
terpotong di tengah perintah GS v 0 (yang mendeklarasikan 7 KB
data gambar), printer menunggu sisa data raster dan menelan teks
berikutnya sebagai data gambar (pola diagonal = shear lebar
baris). Perbaikan: tulis bertahap 1 KB + jeda 100 ms, tunggu drain
(500 ms + 1 ms/8 byte, maks 3 detik; ~1,5 detik untuk 8 KB),
satu kunci antrean untuk semua job print (payment/retry/reprint/
test berjalan di thread berbeda dan bisa tumpang tindih).

### Implementasi v0.7.1 (selesai 6 Des 2026)

- PinLogin.kt: sha1Hex, verifySha1, verifyPin (dispatch sha1/
  sha256), parseLoadDataEmployees + parseLoadDataResponse (id
  string/angka, _pin SHA-1/false, _role), PinCacheEntry.hashAlgo
  ("sha1" baru, "sha256" legacy), PinCashier.role.
- MainActivity: loadPosEmployees() (pos.session.load_data pada
  sesi terbuka; null bila tidak ada sesi), showPinLogin memakai
  load_data + tombol "Coba Lagi" + pesan kosong yang jelas,
  showAttendance memakai load_data yang sama (attendance_state
  tidak tersedia dari load_data — buildEmployee percaya record
  terbuka), readOrderRef mengembalikan (ref, ticketUrl),
  buildReceiptBytes(qrUrl), designLoadError + penanda layout di
  status Kasir, tombol "Muat Ulang" (btn_reload, portrait +
  landscape), field "qr_size" ditambahkan ke pembacaan blok desain.
- RasterImage.kt: alpha < 128 -> putih (kertas).
- EscPos.kt: qrCode() (GS ( k), PrintPacing (chunkCount,
  drainWaitMs) — logika murni, dites JVM.
- BluetoothPrinter.kt: tulis bertahap + drain wait + PRINT_LOCK.
- Receipt.kt: designCompanyLines() (zip dulu, "Tel: ", tanpa
  email/website/negara), layoutNote(), buildWithDesign(qrUrl).
- ReceiptDesign.kt: ReceiptBlock.qrSize (default 96).
- Layout: screen_pin_login.xml (+btn_pin_retry), screen_cashier.xml
  + layout-land (+btn_reload).
- Versi: 0.7.1 / versionCode 9 (build.gradle.kts + build.sh).

### TDD + verifikasi (6 Des 2026)

- LogicTests.kt: 286 assert, SEMUA LOLOS (dijalankan ulang dari
  compile bersih; 2 kegagalan awal adalah ekspektasi tes yang
  salah — urutan sort nama di parse load_data, dan "Tel:" yang kini
  benar berasal dari Company Info — diperbaiki tesnya, bukan kode
  produksi).
- Build: manual-build/build.sh, selesai; APK 3.899.082 byte,
  SHA-256 ed9e13437c07084042355f7be691067c7c4c18ae49b5681f4ec550cd3300bd5c.
  `aapt2 dump badging`: versionCode='9' versionName='0.7.1',
  sdkVersion:'26', targetSdkVersion:'34'. (Jejak R8 "Should never
  be called" di log build adalah peringatan non-fatal yang sudah
  ada di build sebelumnya; classes.dex tetap terbentuk.)
- TIDAK dibuat GitHub release (ditunda pemilik) dan TIDAK dikirim
  via WAHA pada giliran ini — APK menunggu di
  app/build/outputs/apk/debug/app-debug.apk.

### Masih butuh pemilik (di Odoo — TIDAK dilakukan sendiri)

- **Check-in Absensi akan ditolak Odoo** sampai pemilik memberi
  hak: user Kasir Distro (id 7) belum punya grup "Attendances /
  Officer: Manage all attendances" (id 88) — hr.attendance CREATE
  = False untuknya. Cara memberi: Odoo -> Settings -> Users &
  Companies -> Users -> Kasir Distro -> tab Access Rights ->
  centang "Attendances / Officer" (atau via Employees -> Kasir
  Distro -> Attendance). Sampai itu diberi, daftar Absensi kini
  tampil (load_data), tapi tap Check In akan gagal dengan pesan
  error.
- **Tidak ada perubahan hak lain yang dibutuhkan:** PIN login dan
  desain struk kini memakai jalur yang SUDAH bisa dibaca akun
  kasir (load_data + pos.receipt.design); tidak perlu grup HR
  Officer.
- Bila QR tidak tercetak (kotak kosong / tidak ada QR): printer
  mungkin tidak mendukung GS ( k — laporkan merek/model printer
  (masih belum diketahui) supaya fallback QR raster bisa dibuat.

## v0.7.2 — Logo ESC * + nilai Odoo False + wrap struk (6 Des 2026)

### Brainstorm (foto pemilik, uji v0.7.1)

Login PIN SUDAH OK (pemilik mengonfirmasi). Struk v0.7.1 dari foto
19.48.24 (Test Product Rp1, bayar Bank): isi sudah benar (info
toko, Order 260-1-000005, Served by Kasir Distro, TOTAL, footer,
custom text, QR asli tercetak) — tersisa 3 cacat:

(a) Sepertiga atas struk = karakter acak (area logo). v0.7.0 logo
    jadi kotak hitam (alpha diabaikan); v0.7.1 alpha -> putih, tapi
    printer tetap mencetak sampah karakter, bukan gambar. Encoder
    GS v 0 (RasterImage.encode) sudah dicek byte-per-byte dan
    BENAR per spesifikasi (GS 76 30 00 xL xH yL yH, MSB-first,
    rowBytes = ceil(w/8)); jalur kirim juga benar (ByteArray
    langsung ke BluetoothPrinter.print, tanpa konversi String).
    Bukti dari foto: QR (GS ( k) tercetak baik, teks tercetak baik
    — hanya raster GS v 0 yang gagal. Kesimpulan: printer ini
    (merek/model masih belum diketahui) tidak menangani GS v 0
    dengan benar. Perintah gambar yang jauh lebih tua dan lebih
    universal adalah ESC * (bit-image, m=33, 24-dot double
    density) — didukung hampir semua printer thermal ESC/POS.
    Keputusan: logo pindah ke ESC *; RasterImage (GS v 0) dihapus
    supaya tidak ada kode mati. Bila ESC * pun gagal di printer
    ini, langkah berikut adalah melewati blok Logo (dicatat).
(b) Baris literal "false" di bawah "Tel:". Penyebab TERBUKTI:
    pos.config receipt_header = JSON false (kosong) dan
    `JSONObject.optString()` mengubah nilai boolean false menjadi
    string "false" — lalu blok config_header mencetaknya karena
    "false".isNotBlank() = true. Jebakan yang sama ada di semua
    optString atas data Odoo (street2, email, website, dsb.).
    Perbaikan: helper murni `JSONObject.optOdooString()` (false /
    null / "false" -> "") dipakai di semua pembacaan string Odoo
    yang tampil di struk (dan semua optString data Odoo di
    MainActivity), plus sanitasi di Prefs.currentReceiptInfo()
    untuk nilai "false" yang mungkin sudah ter-cache dari versi
    lama.
(c) Footer wrap hilang spasi: "tidak dapatdikembalikan".
    Penyebab TERBUKTI di kode: `EscPos.text()` menggabungkan
    baris hasil `wrap()` TANPA line feed di antaranya — jadi
    "Barang yang sudah dibeli tidak dapat" + "dikembalikan."
    tercetak satu baris, spasi di titik potong hilang karena
    trimEnd/trimStart. Perbaikan: text() menyisipkan LF antar
    baris hasil wrap (tanpa LF di akhir — kontrak "no trailing
    newline" tetap). Tes lama lolos walau ada bug ini karena hanya
    memeriksa substring di dalam baris kedua.

### Rencana (TDD dulu)

1. Tes baru di LogicTests.kt (HARUS gagal dulu): BitImage ESC *
   byte-per-byte (header ESC * m=33, nL/nH = jumlah kolom,
   3 byte per kolom per slice, MSB = dot atas, slice 24 dot,
   ESC 3 24 di depan + ESC 2 di belakang, alpha < 128 -> putih,
   threshold 128, input kosong -> array kosong, panjang total
   sesuai rumus); optOdooString (false/null/hilang/"false" ->
   "", string normal utuh); text() menyisipkan LF antar baris
   wrap (footer persis 50 karakter di lebar 32 dan 48; text()
   tanpa LF akhir).
2. Implementasi: BitImage.kt baru; RasterImage.kt dihapus
   (beserta tes GS v 0-nya — diganti tes BitImage; pemakaian di
   MainActivity.buildReceiptLogoRaster pindah ke BitImage);
   OdooJson.kt baru (helper); EscPos.text() tambah LF antar
   baris; MainActivity pakai optOdooString; Prefs sanitasi
   "false" di currentReceiptInfo().
3. Verifikasi: LogicTests hijau, build.sh, badging
   sdkVersion:'26' + targetSdkVersion:'34', ukuran + SHA-256.

### Implementasi (selesai 6 Des 2026)

- `BitImage.kt` (baru, murni): `encode(argb, width, height)` ->
  ESC 3 24 + slice ESC * 33 nL nH (3 byte/kolom, MSB = dot atas,
  24 dot per slice) + LF per slice + ESC 2. Threshold 128,
  alpha < 128 -> putih (sama seperti RasterImage). Input kosong /
  0 -> array kosong (blok Logo dilewati).
- `OdooJson.kt` (baru, murni): `JSONObject.optOdooString(key)` /
  `(key, default)` + `sanitizeOdooText(value)`.
- `EscPos.kt`: `text()` menyisipkan LF antar baris hasil wrap
  (tanpa LF akhir); KDoc `rasterImage()` diperbarui ke ESC *.
- `MainActivity.kt`: `buildReceiptLogoRaster()` memakai
  `BitImage.encode`; semua `optString("...")` atas data Odoo
  diganti `optOdooString("...")` (46 situs; `optString(1)` pada
  JSONArray many2one dibiarkan — sudah terlindungi guard
  `length() > 1`, dan `optJSONArray` mengembalikan null bila
  nilainya false); cek `!= "false"` pada access_token yang kini
  mubazir dihapus.
- `Prefs.kt`: `currentReceiptInfo()` memakai `sanitizeOdooText`
  untuk semua field (menutup nilai "false" yang ter-cache dari
  versi lama).
- `Receipt.kt`: KDoc `logoRaster` diperbarui (ESC *).
- `RasterImage.kt` DIHAPUS (GS v 0 tidak dipakai lagi — tidak ada
  kode mati). Tes GS v 0 di LogicTests diganti tes BitImage;
  `fakeLogo` dan cek logo di tes desain pindah ke BitImage
  (`\u001B*`); daftar compile di header tes diperbarui
  (BitImage.kt + OdooJson.kt).
- Versi: 0.7.2 / versionCode 10 (build.gradle.kts + build.sh).

### TDD + verifikasi (6 Des 2026)

- LogicTests.kt: **304 assert, SEMUA LOLOS** (sebelumnya 286;
  +26 baru v0.7.2 — 13 BitImage, 8 optOdooString, 5 text/LF —
  minus 8 tes RasterImage yang dihapus). Tes baru ditulis dulu
  dan gagal compile (BitImage/OdooJson belum ada) sebelum
  implementasi — merah-hijau tercatat.
- Bukti byte-level (a): encoder GS v 0 lama diverifikasi benar
  per spesifikasi (header 1D 76 30 00, xL/xH = rowBytes,
  yL/yH = height, MSB-first) dan jalur kirim ByteArray langsung
  tanpa konversi String — jadi sampah karakter di foto HANYA bisa
  berasal dari printer yang tidak mengeksekusi GS v 0. Logo
  perusahaan asli dicek read-only via Odoo Direct: PNG 1920x1600
  RGBA, 84,9% piksel transparan; di-scale ke 259x215 (45% dari
  576 dot) -> data raster 7.095 byte. Perintah pengganti ESC *
  untuk ukuran yang sama: 9 slice x (5 + 777 + 1) + 5 = 7.052
  byte (dites byte-per-byte).
- Bukti (b): `pos.config` id 1 `receipt_header` = JSON `false`
  (dicek read-only) + `JSONObject.optString()` mengembalikan
  "false" untuk boolean false -> baris "false" di foto. Perilaku
  optString pada `false`/`null` tidak dites dari VM terhadap
  printer — perilaku org.json sudah dikenal dan dites via
  JSONObject di JVM.
- Bukti (c): `EscPos.text()` lama menggabungkan baris wrap tanpa
  LF — direproduksi di tes dengan string footer persis
  ("Barang yang sudah dibeli tidak dapat dikembalikan.", 50
  karakter, lebar 48) -> "tidak dapatdikembalikan." sebelum
  perbaikan, "tidak dapat\ndikembalikan." sesudahnya.
- Build: manual-build/build.sh, selesai; APK 3.899.082 byte,
  SHA-256 1820c2efbf2231c1aab807649a794cf5ec29cfe5c94a52ca01c92fc3d5424dde.
  `aapt2 dump badging`: versionCode='10' versionName='0.7.2',
  sdkVersion:'26', targetSdkVersion:'34'. `apksigner verify` lolos.
  classes.dex terverifikasi berisi `BitImage` + `optOdooString`
  dan TIDAK berisi `RasterImage`. (Ukuran APK sama persis dengan
  v0.7.1 — kebetulan; SHA-256 berbeda.)
- TIDAK dibuat GitHub release (ditunda pemilik) dan APK menunggu
  di app/build/outputs/apk/debug/app-debug.apk untuk dikirim
  parent via WAHA; source belum di-push (menunggu parent).

### Masih butuh pemilik (di Odoo — TIDAK dilakukan sendiri)

- **Check-in Absensi** masih butuh grup "Attendances / Officer"
  (id 88) untuk Kasir Distro (id 7) — dari v0.7.1, belum ada
  kabar sudah diberi atau belum.
- Bila logo MASIH tercetak sampah karakter dengan ESC * di
  v0.7.2, laporkan merek/model printer — langkah berikut adalah
  melewati blok Logo (tidak mencetak gambar sama sekali) karena
  perintah gambar printer itu tidak bisa diandalkan. Bila logo
  tercetak benar, tidak ada yang perlu dilakukan.
- "Served by" dibiarkan format pair (kiri-kanan satu baris)
  seperti di foto pemilik — sesuai render modul desainer.

## v0.8.0 — Desain struk milik aplikasi, lepas dari Receipt Design Odoo (plan, Superpowers)

### Brainstorm (keputusan pemilik, 6 Des 2026)
- Struk v0.7.2 sudah sesuai untuk Distro SaJa, TAPI bergantung pada
  modul pihak ketiga Receipt Designer (pos.receipt.design). Pengguna
  lain yang tidak memakai modul itu bisa dapat struk lebih hancur
  lagi (desain tidak termuat -> fallback diam-diam / layout lama).
- Keputusan: HAPUS ketergantungan desain struk dari Odoo. Aplikasi
  kembali ke struk pertamanya (layout v0.3.0-v0.6.0) sebagai desain
  bawaan aplikasi, dan Desain Struk diatur di Settings aplikasi.
  Data tetap dari Odoo: nama toko, alamat, kontak (res.company);
  receipt_header/footer pos.config HANYA jadi nilai awal teks
  header/footer aplikasi.
- Alternatif yang ditolak: tetap membaca desain Odoo bila ada dan
  fallback ke desain aplikasi bila tidak ada — justru itu yang
  membuat perilaku tidak konsisten antar pengguna; satu desain
  (milik aplikasi) untuk semua.

### Plan
1. TDD dulu di manual-build/tests/LogicTests.kt: kelas baru
   ReceiptDesignSettings (defaults, JSON round-trip, JSON
   rusak/parsial -> defaults), Receipt.lines() per toggle,
   previewText, build() dengan desain (logo/QR on-off, header/
   footer), determinisme byte (struk hanya fungsi order + info +
   desain — tidak ada pembacaan desain Odoo). Tes lama yang
   memakai ReceiptDesign/buildWithDesign/layoutNote/
   designCompanyLines/addressLines dihapus/diganti.
2. Baru: ReceiptDesignSettings.kt (pure Kotlin + org.json,
   disimpan sebagai satu JSON di Prefs).
3. Receipt.kt: hapus buildWithDesign + layoutNote; build() baru
   dirender dari Receipt.lines() (sealed ReceiptLine) + previewText()
   dari garis yang sama (pratinjau == cetakan) + sampleOrder().
   Urutan blok: Logo -> nama toko -> info toko -> teks header ->
   separator -> No. Struk + tanggal WIB -> Kasir -> Pelanggan ->
   separator -> baris barang -> separator -> Subtotal/Diskon ->
   TOTAL -> Bayar -> Kembali -> separator -> teks footer ->
   "Terima kasih" -> QR -> potong. Semua perbaikan cetak
   v0.7.1-v0.7.2 dipertahankan: logo BitImage ESC * (alpha
   dihormati), optOdooString (tidak pernah "false"), wrap dengan
   LF, QR GS ( k dari access_token, dilewati bila tidak ada token.
   Format info toko mengikuti yang sudah disetujui pemilik di
   v0.7.2: jalan, jalan 2, "{zip} {city}", "Tel: {phone}";
   negara TIDAK dicetak (tidak ada di desain yang disetujui).
4. Hapus ReceiptDesign.kt; MainActivity: hapus pemuatan desain
   (pos.receipt.design/block tidak lagi dibaca — grep akhir harus
   nol), hapus field receiptDesign/designLoadError, hapus
   penanda layout + error desain di layar Kasir; btn_reload tetap
   (muat ulang produk/sesi, bukan desain); logo tetap diambil
   dari res.company sekali saja; header/footer pos.config hanya
   di-seed sekali ke settings aplikasi (flag receiptDesignSeeded;
   ganti unit bisnis me-reset flag agar seed dari config baru).
5. Prefs: settings desain + flag seed; hapus receiptDesignJson.
6. Settings: tombol "Desain Struk" -> layar baru
   (screen_receipt_design.xml): switch Logo / Info toko /
   Alamat / Telepon / Email / Website / Kasir / Pelanggan /
   Kode QR / "Terima kasih", EditText teks header/footer,
   pratinjau teks live (monospace, dari data toko asli bila ada),
   "Kembalikan ke Bawaan" (toggle bawaan + header/footer dari
   nilai Odoo yang tersimpan), Simpan, Kembali.
7. Versi 0.8.0 / versionCode 11 (build.gradle.kts +
   manual-build/build.sh); README, CHANGELOG, BUILD_LOG.
8. Verifikasi: LogicTests hijau, build.sh, badging (sdk 26 /
   target 34, versionCode 11), grep "pos.receipt.design" nol
   di app/src/main/java, classes.dex tanpa ReceiptDesign.

### v0.8.0 — hasil (6 Des 2026)

- Selesai sesuai rencana di atas. Yang dihapus: ReceiptDesign.kt
  (seluruh jalur load/render desain Odoo), field receiptDesign /
  designLoadError di MainActivity, penanda "Struk: desain ..." +
  error desain di layar Kasir, pembacaan pos.config
  receipt_design_id / use_custom_receipt, Prefs receiptDesignJson /
  currentReceiptDesign(). grep "pos.receipt.design" di
  app/src/main/java hanya tersisa komentar/dokumentasi (tidak ada
  pembacaan model); grep ReceiptDesign hanya ReceiptDesignSettings
  + route RECEIPT_DESIGN.
- Yang baru: ReceiptDesignSettings.kt (data class + JSON toleran),
  Receipt.kt ditulis ulang (sealed ReceiptLine, lines(),
  previewText(), sampleOrder(); build() render dari lines()),
  layar Desain Struk (screen_receipt_design.xml + showReceiptDesign()
  di MainActivity; tombol di Settings), Prefs
  receiptDesignSettings + receiptDesignSeeded (ganti unit bisnis
  hanya me-reset flag seed, bukan toggle pengguna).
- Bug saat penulisan ulang: baris Pajak sempat hilang (helper mati
  taxAmount() selalu 0.0) — diperbaiki: lines() menerima taxAmount
  dan mencetak "Pajak" bila > 0; build() meneruskannya.
- Build: kotlinc sempat gagal sekali — showReceiptDesign()
  lupa argumen width di previewText() (diperbaiki).
  Build kedua selesai: APK 3.911.452 byte,
  SHA-256 1698c07f3c5f07a0df9bfa187b258d785c258554749d0e79ffdce56b1eb97633.
  aapt2 dump badging: versionCode 11, versionName 0.8.0,
  sdkVersion 26, targetSdkVersion 34. apksigner verify: Verifies
  (v2 + v3). classes.dex: 0x ReceiptDesign, 3x
  ReceiptDesignSettings; semua kelas hadir (MainActivity,
  Receipt, ReceiptLine, BitImage, dst).
- Catatan: log build menampilkan satu stack trace internal R8
  ("Should never be called") di tengah proses, tapi build
  berlanjut sampai DONE dan APK terverifikasi lengkap — tampak
  non-fatal; bila build berikutnya gagal di titik yang sama,
  selidiki d8/R8 (build-tools 34.0.0).
- Tes: LogicTests.kt **301 assert, SEMUA LOLOS** (sebelumnya 304
  di v0.7.2; bagian desain lama diganti ~40 tes v0.8.0).
- Belum diverifikasi dari VM (butuh perangkat + printer pemilik):
  tampilan layar Desain Struk di HP, pratinjau vs hasil cetak
  nyata, toggle logo off/on lalu cetak, dan seed header/footer
  dari pos.config pada instalasi baru.

### v0.8.1 — rencana (6 Des 2026, dari foto struk order 260-1-000007)

Pemilik: struk sudah OK secara keseluruhan, TAPI logo tidak di
tengah (tercetak di kiri atas) dan jarak logo ke info toko terlalu
jauh. Isi lain sudah benar — jangan diubah.

Rencana (Superpowers: brainstorm -> plan -> TDD -> verifikasi):
1. Akar masalah 1 (logo kiri): Receipt.build cabang Logo hanya
   memanggil esc.rasterImage() + feed(1) tanpa perintah alignment;
   init() (ESC @) mereset alignment ke kiri, dan ESC * mencetak di
   posisi horizontal saat itu. Bukti pola perbaikan sudah bekerja
   di printer ini: blok QR memakai alignCenter() sebelum qrCode()
   dan QR tercetak di tengah di foto yang sama. Perbaikan: bungkus
   gambar dengan alignCenter() sebelum dan alignLeft() sesudah
   (pulihkan alignment agar blok berikutnya tidak terpengaruh).
   Harus jalan di kedua lebar kertas (58mm/384 dot, 80mm/576 dot)
   — ESC a berlaku untuk grafik, bukan hanya teks.
2. Akar masalah 2 (jarak jauh): buildReceiptLogoRaster() di
   MainActivity me-scale SELURUH kanvas 1920x1600 ke 45% lebar
   kertas (~259x216 dot), padahal artwork hanya menempati sebagian
   kanvas (~85% transparan). Margin transparan bawah (dan atas)
   tercetak sebagai baris dot kosong. Perbaikan: TRIM border
   transparan dulu (bounding box piksel alpha >= 128, padding
   kecil) SEBELUM di-scale; gambar yang sepenuhnya transparan
   -> lewati blok Logo (jangan cetak ruang kosong). feed(1) setelah
   gambar dipertahankan — itu satu-satunya baris kosong yang
   dibutuhkan (slice terakhir sudah maju melewati baris dot
   terakhir lewat LF-nya sendiri).
3. TDD dulu: tes trim (border transparan hilang, artwork utuh,
   gambar transparan penuh -> null, ambang alpha 128), tes
   centering di Receipt.build pada lebar 32 dan 48 (urutan byte:
   ESC a 1 -> ESC * -> ESC a 0 -> nama toko), tes tepat satu LF
   antara akhir gambar (ESC 2) dan nama toko.
4. Versi 0.8.1 / versionCode 12 (build.gradle.kts +
   manual-build/build.sh); README, CHANGELOG, BUILD_LOG.
5. Verifikasi: LogicTests hijau, build.sh, badging (sdk 26 /
   target 34, versionCode 12, versionName 0.8.1), apksigner verify.

### v0.8.1 — hasil (6 Des 2026)

- Selesai sesuai rencana di atas. Yang berubah: BitImage.kt
  (baru: TrimmedImage + trimTransparent, ambang alpha 128 sama
  seperti isBlack, padding default 4, clamp ke kanvas),
  Receipt.kt (cabang Logo: alignCenter -> rasterImage -> feed(1)
  -> alignLeft), MainActivity.buildReceiptLogoRaster() (trim
  sebelum scale; null bila sepenuhnya transparan -> blok Logo
  dilewati).
- Tes: LogicTests.kt 313 assert, SEMUA LOLOS (301 + 12 baru
  v0.8.1). Tes ditulis dulu dan gagal compile (trimTransparent
  belum ada) sebelum implementasi — merah lalu hijau.
- Build: APK 3.915.548 byte,
  SHA-256 ee908142f006b9470cdf42c08fa78c7031bf9bedc016499a48ba54c78f0c3d83.
  aapt2 dump badging: versionCode 12, versionName 0.8.1,
  sdkVersion 26, targetSdkVersion 34. apksigner verify: Verifies.
  classes.dex berisi trimTransparent. Catatan: log build
  menampilkan satu stack trace internal R8 ("Should never be
  called") di tengah proses d8 seperti di v0.8.0 — non-fatal,
  build berlanjut sampai DONE.
- Belum diverifikasi dari VM (butuh perangkat + printer pemilik):
  logo benar-benar tercetak di tengah dan jarak ke info toko
  sudah dekat di kertas. Bila ESC a ternyata tidak memengaruhi
  ESC * di printer ini (QR yang tercetak di tengah adalah GS ( k,
  bukan ESC *), langkah berikut adalah memberi offset kiri
  (paperDots - imageDots) / 2 pada bitmap sebelum encode.

## v0.9.0 — Terapkan desain Penpot (Apple iOS) ke aplikasi (plan, Superpowers)

### Brainstorm (keputusan pemilik, 7 Des 2026)
- Pemilik meninjau desain Penpot "Universal Odoo POS — Polish" dan
  menyetujui: "sudah oke, sekarang terapkan pada apk-nya".
- Sumber desain: file Penpot (migrasi dari Figma
  0T5oAUEduaQmVGJ4O4X9Th) + paket lokal
  ~/workspace/penpot-migration/ (tokens.json, frames-inventory.md,
  MIGRATION-REPORT.md). Warna sistem Apple iOS Light — BUKAN
  neubrutalism. Hijau #02AB37 hanya di logo "SAJA".
- Font: Inter di desain; aplikasi memakai sans-serif bawaan
  platform (Roboto) — tidak membundel file font (butuh unduhan +
  verifikasi checksum; Inter di Figma/Penpot pun hanya pengganti
  SF Pro). Dicatat sebagai penyederhanaan.

### Plan
1. TDD dulu: logika dropdown kasir di PinLogin.kt
   (cashierLabel, chooseCashier, cashierLabels) + teks cart bar
   di Cart.kt — tulis assert di LogicTests.kt, jalankan, HARUS
   gagal compile dulu (fungsi belum ada).
2. colors.xml: palet iOS Light; nama warna lama dipertahankan dan
   dipetakan ulang (pos_accent -> #007AFF dst.) supaya pemakaian
   lama (chip, variant picker) ikut berubah. Tambah warna baru
   (success, background, surface, separator, text_secondary,
   warning, brand_green logo-only).
3. Drawable baru (rounded card 16dp, tombol primary/secondary/
   success/danger, chip aktif/nonaktif, input, keypad key) +
   styles di themes.xml (windowBackground Grey6).
4. PIN login: ListView diganti Spinner (dropdown) — label sama
   seperti sebelumnya + placeholder "— Pilih kasir —"; pilih
   kasir tanpa PIN -> pesan + seleksi kembali ke sebelumnya;
   PIN tetap diverifikasi SHA-1 via load_data (v0.7.1). Varian
   landscape (layout-land/screen_pin_login.xml) dua kolom, ID sama.
5. Kasir responsif, satu logika showCashier():
   - Portrait HP (layout/): satu kolom + cart bar bawah (jumlah
     barang + total + tombol Bayar) yang membuka sheet keranjang
     (dialog_cart.xml: baris keranjang, Subtotal/Total, Tunai/Bank,
     uang diterima, kembalian, Bayar) + baris navigasi
     (Absensi/Pendapatan/Settings/Ganti Kasir) di atas cart bar.
   - Landscape HP (layout-land/): dua kolom dipadatkan seperti
     sekarang + tile horizontal (layout-land/item_product_tile.xml).
   - Tablet (layout-sw600dp/): dua kolom seperti landscape
     sekarang, di kedua orientasi.
   - ID view cart/pembayaran diikat dari panel yang aktif (view
     utama atau view sheet); refreshCartView() ikut memperbarui
     cart bar. Sheet ditutup setelah bayar berhasil / antre offline.
6. Restyle semua layar lain (login, onboarding, company, printer,
   attendance, dashboard, settings, receipt design, session
   orders, order detail, customer dialog, item tile/cart line):
   warna + style tombol, ID tidak berubah. Struk cetak (ESC/POS)
   TIDAK berubah — monokrom.
7. Bump versi 0.9.0 / code 13 di build.gradle.kts + build.sh.
8. Verifikasi: LogicTests hijau, build.sh, badging (sdk 26 /
   target 34, code 13, name 0.9.0), apksigner verify, aapt2 dump
   resources (ketiga varian screen_cashier + dialog_cart ada).
   Render di perangkat hanya bisa dipastikan pemilik (tablet +
   HP, portrait + landscape).

## v0.9.0 — Hasil implementasi (7 Des 2026)

- TDD: 16 assert baru di LogicTests.kt (dropdown kasir + teks cart
  bar) — gagal compile dulu seperti rencana, lalu 329 assert
  SEMUA LOLOS setelah PinLogin.kt (cashierLabel/cashierLabels/
  chooseCashier) + Cart.kt (cartBarText/cartBarPayLabel) diisi.
- colors.xml: palet iOS Light; nama lama dipetakan ulang
  (pos_accent #007AFF, pos_tile_bg #F2F2F7, pos_initial #8E8E93,
  pos_price #000000, pos_chip_bg #E5E5EA, pos_chip_text #000000,
  pos_danger #FF3B30) + token baru (ios_blue/green/red/orange/
  yellow/teal/indigo/purple/pink, ios_grey1-6, pos_success
  #34C759, pos_background #F2F2F7, pos_surface, pos_separator,
  pos_text_primary/secondary, pos_warning #FF9500,
  pos_brand_green #02AB37 — logo saja).
- Drawable baru: card_bg (16dp), btn_primary/secondary/success/
  danger (selector pressed + disabled, 12dp), chip_selected/
  unselected (18dp), input_bg, key_bg, tile_bg. themes.xml:
  windowBackground Grey6 + styles PosButtonPrimary/Success/
  Secondary/Danger/Small, PosTitle, PosSectionTitle, PosCaption.
- Font: sans-serif platform dengan weight (bukan bundel Inter —
  Inter di Figma/Penpot hanya pengganti SF Pro).
- PIN login: ListView -> Spinner (cashier_spinner) + placeholder
  "— Pilih kasir —" + hint; tanpa PIN -> pesan + seleksi kembali;
  PIN tetap SHA-1 via pos.session.load_data. Layout landscape
  dua kolom, ID sama. showPinLogin: listener dipasang setelah
  render pertama (render awal tidak memicu pilihan); tombol Coba
  Lagi juga mereset spinner ke placeholder.
- Kasir responsif, satu showCashier(): layout/ portrait HP
  (satu kolom + nav row + cart bar bawah -> bottom sheet
  dialog_cart.xml), layout-land/ landscape HP (dua kolom, panel
  keranjang kartu putih, tile horizontal), layout-sw600dp/
  tablet (salinan layout-land, kedua orientasi). Panel keranjang
  diikat dari cartPanel (view utama / view sheet); refreshCartView
  ikut memperbarui cart bar; sheet ditutup setelah bayar berhasil
  dan setelah antre offline. Chip kategori + tombol nilai dialog
  varian memakai drawable chip; tombol Tambah memakai btn_primary.
- Restyle 13 layout lain (XML saja, ID tidak berubah): root
  background Grey6 + style tombol (utama primary, sisanya
  secondary, reset danger); item_cart_line tanpa background
  (item list transparan); tile portrait memakai tile_bg.
- Build: ./manual-build/build.sh sukses. Jejak stack R8
  ("Should never be called") muncul di tengah log tapi build
  lanjut sampai DONE dan APK hasil akhirnya lolos semua
  verifikasi (badging, apksigner, xmltree) — diperlakukan sebagai
  peringatan internal d8/R8 yang tidak fatal, bukan kegagalan.
  Perbaikan kecil saat build: deklarasi var
  shopProducts/filteredProducts/selectedMethod sempat ganda
  setelah edit showCashier — dihapus duplikatnya, build lolos.
- Verifikasi: badging package id.distrosaja.pos versionCode 13
  versionName 0.9.0 sdkVersion 26 targetSdkVersion 34;
  apksigner verify: 1 signer; aapt2 dump resources + xmltree:
  layout/screen_cashier, layout-land/screen_cashier,
  layout-sw600dp-v13/screen_cashier, layout/dialog_cart,
  layout-land/item_product_tile semua ada; dex: 0 kemunculan
  "pos.receipt.design" (string "ReceiptDesign" yang ada berasal
  dari Routes.RECEIPT_DESIGN / showReceiptDesign milik aplikasi
  sendiri, bukan model Odoo).
- APK: 3.937.083 byte, SHA-256
  4515fcf7da368a0723f90170fe7df95ff51643270294b15b5e885412e67e84ea.
- Masih belum bisa diverifikasi dari VM (hanya pemilik di
  perangkat): tampilan warna/kartu di tablet + HP, dropdown kasir
  dengan banyak kasir, cart bar + bottom sheet di portrait HP,
  tile horizontal di landscape HP, padding/overflow teks di layar
  sempit.

## v0.10.0 — Tujuh revisi pemilik dari uji v0.9.0 di tablet (plan, Superpowers)

### Brainstorm (foto pemilik, 7 Des 2026 01:04 WIB)

Pemilik menguji v0.9.0 di tablet dan mengirim foto beranotasi
(`WhatsApp_Image_2026-12-07_at_00.46.2x.jpeg` dan
`Screenshot_2026-12-06_165920.png` — yang terakhir menampilkan menu
POS web Odoo dengan "Reload Data" sebagai acuan penyimpanan lokal).
Enam revisi awal, lalu revisi 7 (tombol Masuk landscape) dan
perincian revisi 7 (kotak PIN per digit, Masuk di bawah isian PIN),
lalu KOREKSI revisi 5 (orientasi tidak dikunci):

1. Badge stok di kartu produk (total `qty_available` varian;
   "Habis" merah bila 0).
2. Cetak ulang pindah dari panel keranjang ke halaman Pesanan
   (satu tombol per pesanan) + menu hamburger (☰) untuk Absensi,
   Pendapatan Hari Ini, Settings, Ganti Kasir.
3. PESANAN, TUTUP SESI, MUAT ULANG juga masuk menu hamburger.
4. Stok varian di dialog pilih varian ("M — sisa 3", "L — Habis");
   varian 0 stok tidak bisa dipilih (perilaku POS standar).
5. Tablet portrait = 1 kolom + orientasi mengikuti rotasi.
6. Cache data lokal agar kasir tetap jalan saat koneksi putus
   (seperti POS web Odoo).
7. Tombol "Masuk" login PIN tidak terlihat di landscape.

### Plan

- TDD dulu: logika murni baru di file terpisah yang bisa diuji JVM
  — `DataCache.kt` (encode/decode cache + teks banner offline),
  `CashierMenu.kt` (daftar 7 item menu), `VariantSelection.kt`
  (stok per nilai atribut), `ShopProduct.kt` (badge stok total),
  `PinLogin.kt` (kotak PIN, `MAX_PIN_LENGTH` = 12, batas pad yang
  sudah ada sejak v0.7.0), `Cart.kt` (encode/decode untuk
  pemulihan saat rotasi).
- `qty_available` diuji keterbacaannya lewat Odoo Direct
  (fields_get + search_read, admin key) SEBELUM dihubungkan ke UI;
  hasil: field ada (float, computed, tidak tersimpan) dan terbaca
  dengan nilai nyata. Keterbacaan oleh akun layanan tidak bisa
  diuji langsung (tanpa kata sandi, tidak boleh reset) — diambil
  lewat search_read terpisah best-effort (try/catch): bila tidak
  terbaca, badge hilang, kasir tetap jalan.
- Layout per orientasi: `layout/` (HP portrait, 1 kolom),
  `layout-land/` (HP landscape, 2 kolom),
  `layout-sw600dp-port/` (tablet portrait, 1 kolom — BARU),
  `layout-sw600dp-land/` (tablet landscape, 2 kolom — BARU);
  `layout-sw600dp/` lama (2 kolom untuk kedua orientasi) dihapus.
  Satu logika `showCashier()` untuk semua.
- Build hanya lewat manual-build/build.sh; verifikasi badging +
  apksigner + aapt2 dump resources/xmltree + 0 kemunculan
  `pos.receipt.design` di dex.
- **KOREKSI revisi 5 (pemilik, 7 Des 2026 01:08 WIB):** instruksi
  awal "kunci orientasi saat aplikasi dibuka" SALAH. Yang benar:
  orientasi TIDAK dikunci; yang mengikuti orientasi adalah
  TAMPILANNYA. Akar masalah v0.9.0: manifest mendeklarasikan
  `configChanges="orientation|screenSize|keyboardHidden"` sehingga
  activity tidak pernah di-recreate saat diputar. Perbaikan:
  `configChanges` tinggal `"keyboardHidden"`, tanpa
  `requestedOrientation` di mana pun; layout per-orientasi di atas
  yang menangani pergantian tampilan. Rotasi memulihkan keranjang
  + kasir terpilih + rute lewat onSaveInstanceState.
- **Perincian revisi 7 (pemilik, 7 Des 2026 01:12 WIB, dari foto
  login landscape v0.9.0):** tombol "Masuk" ditaruh DI BAWAH
  isian PIN (kolom kiri); isian PIN berupa kotak-kotak per digit
  (border + radius, gaya kartu putih iOS; digit terisi tampil
  "•", kotak kosong tetap terlihat; jumlah kotak mengikuti panjang
  PIN yang didukung — 12, batas pad yang sudah ada); layar tetap
  bisa di-scroll sebagai pengaman; landscape dua kolom (kiri:
  dropdown + kotak PIN + Masuk; kanan: keypad); portrait satu
  kolom (dropdown, kotak PIN, Masuk, keypad). Verifikasi PIN
  (SHA-1 via `pos.session.load_data`) TIDAK berubah.

### Implementasi (selesai 7 Des 2026)

- File baru: `DataCache.kt`, `CashierMenu.kt`,
  `drawable/stock_badge.xml` (hijau), `drawable/stock_badge_out.xml`
  (merah), `drawable/pin_box.xml`, `layout/item_session_order.xml`
  (baris pesanan + tombol "Cetak Ulang", `focusable="false"` agar
  klik baris tetap jalan).
- `PosModels.kt`: data class PaymentMethod/PosCategory/SessionOrder
  dipindah keluar dari MainActivity.kt agar file murni/tes bisa
  memakainya (MainActivity tetap kompilasi, paket sama).
- `MainActivity.kt`: `loadData()` mengambil `qty_available` lewat
  search_read terpisah (limit 500, per id produk) dan menempelkannya
  ke `ShopVariant.qtyAvailable`; cache disimpan di thread latar
  setelah muat berhasil (produk tanpa imageBase64, kategori,
  metode, sesi, pesanan, waktu simpan); gagal muat → `loadFromCacheOrError`
  → `applyCachedData` + banner offline; `cachedOrders` diperbarui
  tiap muat Pesanan berhasil. `showCashier()`: satu `btn_menu` +
  PopupMenu dari `CashierMenu.items`; listener lama diekstrak ke
  fun lokal `openOrders()` / `closeSessionDialog()` /
  `reloadData()`; teks status yang menyebut "Cetak Ulang Struk
  Terakhir" diubah menunjuk halaman Pesanan. `showVariantDialog()`:
  chip menampilkan sisa stok, nilai 0 stok dinonaktifkan (alpha
  0.5), "Tambah" hanya untuk 1 varian tersedia, pemeriksaan ganda
  di handler klik. `showSessionOrders()`: adapter kustom
  (BaseAdapter) + `reprintOrder()` (baca pos.order + pos.order.line
  + pos.payment best-effort, bangun PendingOrder uuid
  "reprint-<id>", struk lewat builder yang sama, QR bila ada
  access_token) + fallback cache. `showPinLogin()`: 12 kotak PIN
  dibangun di kode, keypad berukuran dp (portrait 88×64dp,
  landscape 72×48dp).
- Layout ditulis ulang: `screen_cashier.xml` (portrait HP),
  `layout-land/screen_cashier.xml`, `layout-sw600dp-port/` dan
  `layout-sw600dp-land/screen_cashier.xml` (baru),
  `screen_pin_login.xml` + `layout-land/screen_pin_login.xml`
  (ScrollView; landscape dua kolom ScrollView), `dialog_cart.xml`
  (btn_reprint dihapus), `item_product_tile.xml` +
  `layout-land/item_product_tile.xml` (badge `tile_stock`),
  `screen_session_orders.xml` (banner offline).
- Manifest: `configChanges="orientation|screenSize|keyboardHidden"`
  → `"keyboardHidden"` (dengan komentar soal bug kunci v0.9.0).
  Versi: versionCode 14, versionName 0.10.0 (build.gradle.kts +
  build.sh).
- Perbaikan saat build: local fun `applyCachedData` harus
  dideklarasikan SEBELUM `loadFromCacheOrError` yang memanggilnya
  (local fun Kotlin tidak bisa dipanggil sebelum definisi) —
  urutan ditukar, build lolos.

### TDD + verifikasi (7 Des 2026)

- 379 assert JVM LALU SEMUA (329 lama + 50 baru: badge stok,
  ketersediaan varian, cache round-trip, teks banner offline,
  daftar menu hamburger, kotak PIN). Satu ekspektasi tes sempat
  salah (mengira Size M stok tak diketahui padahal varian Size 589)
  — implementasi yang benar, tes diperbaiki.
- Build: ./manual-build/build.sh sukses. Jejak stack R8
  ("Should never be called") muncul di tengah log seperti v0.9.0
  — peringatan internal d8/R8 yang tidak fatal, build lanjut
  sampai DONE.
- Verifikasi: badging package id.distrosaja.pos versionCode 14
  versionName 0.10.0 sdkVersion 26 targetSdkVersion 34; apksigner
  verify: 1 signer, Verified; aapt2 dump resources: 4 varian
  layout/screen_cashier (default, land, sw600dp-port-v13,
  sw600dp-land-v13), layout/dialog_cart, layout-land/
  item_product_tile, layout/screen_pin_login + layout-land/
  screen_pin_login, layout/item_session_order; xmltree: kedua
  layout PIN login berisi btn_pin_enter (id 0x7f030012, 1×);
  landscape PIN: 4 Button, 2 ScrollView, 1 Spinner; keempat
  layout kasir berisi btn_menu (id 0x7f03000c, 1×); manifest
  configChanges hanya 0x20 (keyboardHidden), tanpa
  screenOrientation; dex: 0 kemunculan "pos.receipt.design".
  (Catatan: aapt2 menormalisasi qualifier sw600dp-port/land
  menjadi `layout-sw600dp-port-v13` / `layout-sw600dp-land-v13`
  di dalam APK — itu nama hasil kompilasi, bukan file sumber.)
- APK: 3.974.345 byte, SHA-256
  5dcb81a4d67e75f0a024eccb3a279312a3890db3b03a7f708de5fac013d1b18e.
- Masih belum bisa diverifikasi dari VM (hanya pemilik di
  perangkat): badge stok di tile, menu hamburger, cetak ulang per
  pesanan, chip varian habis (abu-abu, tidak bisa dipilih),
  pergantian layout saat tablet diputar (dan keranjang bertahan),
  banner offline + kasir dari cache saat Wi-Fi/data mati, tombol
  Masuk di bawah kotak PIN di landscape HP/tablet, keypad yang
  muat di tinggi landscape.
- Keputusan yang perlu diketahui pemilik (revisi 4): varian
  dengan stok 0 TIDAK bisa dipilih/ditambah — perilaku POS
  standar; bila pemilik ingin varian habis tetap bisa dijual
  (misalnya untuk pre-order), itu perubahan satu baris.
- Catatan revisi 7: 12 kotak PIN karena pad menerima sampai 12
  digit (batas lama sejak v0.7.0); bila PIN pemilik 4 digit,
  8 kotak sisanya tetap kosong — jumlah kotak bisa diubah satu
  baris bila pemilik mau.

## v0.11.0 — Notifikasi pesanan web di aplikasi (7 Des 2026)

### Brainstorm
Pemilik: "pada aplikasi, tambahkan icon notifikasi adanya
pembelian dalam web, dan masukkan informasi pembelian web pada
pesanan POS sehingga kasir bisa segera memproses pesanan. detail
pesanan juga ada detail pelanggan". Jadi: (1) ikon lonceng +
badge jumlah pesanan web yang perlu diproses di header kasir,
(2) pesanan web masuk ke halaman Pesanan (tab "Pesanan Web"
di samping "Pesanan Kasir"), (3) detail pesanan web lengkap
dengan data pelanggan + cetak slip pengepakan (bukan struk POS).
Semua read-only — tidak ada perubahan status, tidak ada
validasi delivery dari aplikasi.

### Probe Odoo (read-only, 7 Des 2026, via Odoo Direct)
- `sale.order` fields_get: `delivery_status` ADA (selection
  pending/started/partial/full), `state` (draft/sent/sale/
  cancel/reserve), `partner_shipping_id` ADA.
- `sale.order.line` fields: product_id, product_uom_qty,
  price_unit, price_subtotal, name — semua ada.
- `res.partner` read (id 17 Rusmiasih): name, phone, email,
  street, street2, city, zip, country_id — semua terbaca.
- Data nyata: S00007 state sale, delivery_status full,
  Rp525.000, 3 baris (termasuk baris pengiriman Rp0
  "[Delivery_007] Standard delivery" / "Pengiriman standar").
  S00009/S00010 cancel, delivery_status JSON false.
- **Apakah akun kasir (Kasir Distro, res.users id 7) bisa
  membaca sale.order? TIDAK BISA DIVERIFIKASI dari luar.**
  JSON-2 mengembalikan HTTP 500 untuk SETIAP query yang
  menyentuh `groups_id` (read/search_read res.users,
  search res.groups, domain groups_id) dan MCP gateway gagal
  untuk res.users. `ir.model.access` sale.order (perm_read):
  Sales/User-Own-Documents-Only (22), Sales/Administrator
  (24), Accounting/Invoicing (27), Accounting/Accountant (29),
  Inventory/User (41), Portal (10), Show Accounting
  Features-Readonly (26) — TIDAK ADA "Point of Sale / User".
  Jadi bila Kasir Distro hanya punya akses POS, bacaan
  sale.order dari aplikasi akan gagal (AccessError).
- Keputusan: muat pesanan web BEST-EFFORT (try/catch seperti
  qty_available v0.10.0) — gagal baca TIDAK menggagalkan
  kasir; tab Pesanan Web menampilkan pesan yang jelas.
  Bila lonceng tidak pernah muncul, tindakan pemilik di Odoo
  web: Settings → Users → Kasir Distro → beri grup
  "Inventory / User" (atau "Sales / User") — sama polanya
  dengan pemberian grup Attendances/Officer dulu. Grup itu
  TIDAK diubah dari sini (di luar wewenang tugas ini).

### Plan
1. `WebOrder.kt` (baru, murni): model WebOrder/WebOrderLine/
   WebCustomer + logika `WebOrders` (badge count, grouping,
   status pill, urutan tampil, baris alamat) + slip pengepakan
   di `Receipt.kt` (`webSlipLines`/`buildWebSlip` — jelas
   "PESANAN WEB", tanpa blok Bayar/QR/footer struk).
2. `DataCache`: CachedShopData + `webOrders` (default
   emptyList — cache lama v0.10.0 tetap bisa di-decode).
3. `MainActivity`: `fetchWebOrders` (sale.order + bulk
   res.partner + bulk sale.order.line, satu panggilan tiap
   model), lonceng di 4 layout kasir, tab Kasir/Web di
   halaman Pesanan, dialog detail pesanan web + cetak slip,
   integrasi cache + refresh badge (muat kasir, Muat Ulang,
   buka halaman Pesanan).
4. Layout: `ic_bell.xml` (vector, BUKAN emoji), `badge_bg.xml`,
   `item_web_order.xml`, `dialog_web_order.xml`, tab bar di
   `screen_session_orders.xml`.
5. TDD dulu (tes merah), lalu implementasi (hijau), build,
   verifikasi badging/resources/dex, dokumen.

### TDD + verifikasi (7 Des 2026)

- Tes ditulis DULU (merah: `WebOrder.kt` belum ada — kotlinc
  "source file or directory not found"), lalu implementasi
  sampai hijau. 415 assert JVM LALU SEMUA (379 lama + 36 baru:
  badge count, grouping/status pill, urutan tampil, baris
  alamat, cache round-trip pesanan web + decode cache lama,
  isi slip pengepakan). Satu gangguan saat tes merah: `java`
  tidak ada di PATH exec — kotlinc butuh
  `JAVA_HOME=/home/hatch/.local/jdk-17` di PATH.
- Build: ./manual-build/build.sh sukses. Jejak stack R8
  ("Should never be called") muncul di tengah log seperti
  v0.9.0/v0.10.0 — peringatan internal d8/R8 yang tidak fatal,
  build lanjut sampai DONE.
- Verifikasi: badging package id.distrosaja.pos versionCode 15
  versionName 0.11.0 sdkVersion 26 targetSdkVersion 34;
  apksigner verify: 1 signer, Verified; aapt2 dump resources:
  4 varian layout/screen_cashier (default, land,
  sw600dp-port-v13, sw600dp-land-v13), layout/screen_session_orders,
  layout/item_web_order, layout/dialog_web_order,
  drawable/ic_bell, drawable/badge_bg; xmltree (id dicek lewat
  nilai heksanya, karena xmltree hanya mencetak @0x…):
  keempat layout kasir berisi btn_bell (0x7f030003, 1×) +
  bell_badge (0x7f030001, 1×) + btn_menu (1×); session_orders
  berisi btn_tab_kasir/btn_tab_web/web_scroll/web_list (1×);
  item_web_order berisi web_order_pill (1×); dialog_web_order
  berisi btn_print_web_slip/btn_close_web_detail/web_detail_header
  (1×); dex: 0 kemunculan "pos.receipt.design".
- APK: 4.023.790 byte, SHA-256
  345dc5945460d744107adb61867a550afa4974b1de6e38ce8fc383bb20496e0f.
- Perbaikan saat implementasi: blok lonceng yang disisipkan ke
  4 layout kasir sempat berisi baris kosong ganda (escape `\n`
  di heredoc exec berubah jadi newline ganda) — dibersihkan
  dengan skrip triple-quoted, lalu diverifikasi ulang lewat
  xmltree.
- Masih belum bisa diverifikasi dari VM (hanya pemilik di
  perangkat): lonceng + badge di tablet/HP, tab Pesanan Web,
  detail pesanan web (data pelanggan), cetak slip pengepakan,
  perilaku offline (lonceng dari cache).
- Keputusan yang perlu diketahui pemilik: (1) muat pesanan web
  best-effort — bila akun kasir tidak punya akses baca
  sale.order, lonceng tidak pernah terisi dan tab Pesanan Web
  menampilkan alasannya; perbaikannya adalah pemberian grup
  "Inventory / User" (atau "Sales / User") ke Kasir Distro di
  Odoo web, BUKAN dari aplikasi. (2) Draft/sent TIDAK dihitung
  di badge (tindak lanjut pembayaran = tim WhatsApp). (3) Baris
  pengiriman Rp0 ("Pengiriman standar") ikut tampil di detail
  dan slip — itu baris order_line Odoo yang sebenarnya.

## v0.12.0 — Sembilan revisi pemilik dari uji v0.11.0 di tablet (plan, Superpowers, 7 Des 2026)

### Brainstorm
Pemilik menguji v0.11.0 di tablet dan meminta 9 revisi (7 Des
2026 01:54 WIB): (1) rotasi landscape→portrait memuat ulang
produk dari server sehingga pelanggan menunggu lama; buka halaman
lain lalu kembali juga memuat ulang. (2) Di landscape, kolom
keranjang bergulir naik-turun seluruhnya — seharusnya hanya
daftar barang ("catatan keranjang") yang bergulir. (3) Saklar
untuk menampilkan/menyembunyikan produk yang habis di semua
varian. (4) Metode bayar di modal, lalu konfirmasi bayar &
cetak struk bersamaan. (5) Menu ☰ dan teks sesi "Sesi: Distro
SaJa/xxxxxx" SATU baris dengan logo aplikasi, supaya kolom produk
benar-benar penuh. (6) Stok di pemilih varian ditulis angka saja
("M — 3"). (7) Tombol hapus baris keranjang jadi ikon. (8) Di
portrait, sheet keranjang bisa ditarik sampai 2/3 layar.
(9) Kotak pencarian punya tombol × untuk menghapus teks.

### Plan (TDD)
Logika murni baru (diuji JVM dulu, merah→hijau): ShopDataStore
(simpan data toko di memori per server|database|POS, survives
rotasi karena process-level, BUKAN process restart), ProductFilter
(kategori + pencarian + saklar barang habis), PaymentValidation
(validasi modal bayar: tunai butuh uang ≥ total, bank tidak butuh
apa-apa; pesan kesalahan Bahasa Indonesia). VariantSelection.qtyText
diubah jadi angka saja. Prefs.showOutOfStock (default true, TIDAK
dihapus clearAllSetup — ini preferensi tampilan).
Layout: header satu baris (logo + sesi + lonceng + ☰) di 4 varian
screen_cashier; kotak pencarian dibungkus FrameLayout + tombol ×
+ baris saklar; panel keranjang landscape direstruktur (ListView
weight=1, baris bawah [BAYAR | ikon tong sampah]); dialog_cart
ditulis ulang (gagang + ListView weight 1 + baris bawah sama);
dialog_payment baru (total, Tunai/Bank, uang diterima, kembalian,
error, "Bayar & Cetak Struk", "Batal"); item_cart_line: tombol
hapus jadi ImageButton ikon. Drawable baru: ic_trash, ic_close,
sheet_handle (semua vector buatan tangan — tanpa material library,
jadi TIDAK ada BottomSheetDialog/BottomSheetBehavior; drag sheet
diimplementasi kustom pada Dialog biasa).
MainActivity: showCashier menyembunyikan app_header di layar
kasir; loadCashierData() memakai ShopDataStore dulu, baru
loadData(); loadData menyimpan hasil ke ShopDataStore (DENGAN
gambar — cache disk tetap tanpa gambar); onSaveInstanceState
menyimpan kategori + pencarian; submitPayment() diekstrak dari
handler btn_pay lama; openPaymentModal() baru; btn_clear jadi
ImageButton + AlertDialog konfirmasi.

### Hasil implementasi (7 Des 2026)
- Perbaikan saat implementasi: (1) `loadCashierData()` pertama
  diletakkan SEBELUM `loadData()` dan kompilasi gagal
  ("unresolved reference 'loadData'") — fungsi lokal Kotlin
  harus dideklarasikan sebelum dipakai; dipindah ke sesudah
  `loadData()`. (2) Handler btn_clear lama masih memanggil
  `tenderedInput.setText("")` — dihapus bersama spinner/input
  lama. (3) `outOfStockSwitch.isChecked` di-set SEBELUM
  listener dipasang, supaya tidak memicu filter ganda saat bind.
- Tes JVM: **435 assert lolos, 0 gagal** (415 lama + 20 baru:
  ShopDataStore, ProductFilter, PaymentValidation, qtyText).
- Build: ./manual-build/build.sh sukses. Jejak stack R8
  ("Should never be called") muncul di tengah log seperti
  v0.9.0–v0.11.0 — peringatan internal d8/R8 yang tidak fatal,
  build lanjut sampai DONE.
- Verifikasi: badging package id.distrosaja.pos versionCode 16
  versionName 0.12.0 sdkVersion 26 targetSdkVersion 34;
  apksigner verify: 1 signer, Verified; aapt2 dump resources:
  4 varian layout/screen_cashier (default, land,
  sw600dp-port-v13, sw600dp-land-v13), layout/dialog_payment,
  layout/dialog_cart, drawable/ic_trash, ic_close, sheet_handle;
  xmltree (id dicek lewat nilai heksanya): keempat layout kasir
  berisi header_logo (0x7f03003b) + session_text (0x7f030054)
  + btn_bell (0x7f030004) + btn_menu (0x7f030013); layout
  landscape berisi btn_pay (0x7f030018) + btn_clear (0x7f03000a)
  + list_cart (0x7f030040); dialog_payment berisi pay_total_text
  (0x7f03004d) + btn_pay_cash (0x7f03001a) + btn_pay_bank
  (0x7f030019) + pay_tendered_input (0x7f03004c) + pay_change_text
  (0x7f03004a) + pay_error_text (0x7f03004b) + btn_confirm_pay
  (0x7f03000e) + btn_cancel_pay (0x7f030005); dialog_cart berisi
  cart_sheet_handle (0x7f03002f); dex: 0 kemunculan
  "pos.receipt.design".
- APK: 4.040.466 byte, SHA-256
  d16838fdf4a4ef4d3dae96e2e60bfacbfa5b9d26b9e04e6fdf8311e0ae63f7ac.
- Perubahan per layar: Kasir (semua orientasi/ukuran) — header
  satu baris berlogo; saklar "Tampilkan barang habis" + tombol
  × di bawah/di dalam pencarian; landscape: keranjang hanya
  baris yang bergulir + baris bawah [BAYAR | ikon tong sampah];
  portrait: sheet keranjang bisa ditarik ke 2/3 layar. Modal
  bayar baru (portrait + landscape, bisa digulir bila perlu).
  Pemilih varian: "M — 3" / "L — 0". Baris keranjang: hapus
  jadi ikon tong sampah. Struk tercetak TIDAK berubah isinya.
- Masih belum bisa diverifikasi dari VM (hanya pemilik di
  perangkat): kecepatan rotasi (harus instan, tanpa muat ulang),
  kembali dari halaman lain tanpa muat ulang, gulir keranjang
  landscape, dialog konfirmasi hapus keranjang, saklar barang
  habis, modal bayar + cetak struk bersamaan, header satu baris
  di tablet/HP, chip varian angka saja, ikon hapus baris, tarik
  sheet sampai 2/3, tombol × pencarian.
- Keputusan yang perlu diketahui pemilik: (1) saklar barang
  habis default ON (perilaku lama dipertahankan); produk dengan
  stok tak diketahui TIDAK PERNAH disembunyikan. (2) Varian stok
  0 tetap tidak bisa dipilih (satu baris kode bila pemilik mau
  varian habis bisa dijual, mis. pre-order). (3) Modal bayar
  hanya menampilkan SATU metode Tunai + SATU Bank pertama —
  bila satu POS punya dua metode Bank, yang kedua tidak tampil
  di modal (Distro SaJa hanya punya satu Tunai + satu Bank).
  (4) Sheet keranjang memakai drag kustom (bukan
  BottomSheetBehavior — tidak ada material library di proyek);
  perilaku snap/gagang perlu diuji pemilik di tablet. (5) "Muat
  Ulang" tetap memuat dari server seperti biasa; data memori
  tidak bertahan bila aplikasi ditutup total (proses mati) —
  saat dibuka lagi, cache disk yang dipakai bila offline.

## v0.13.0 — 7 Desember 2026 (Figma single-box PIN)

- Perintah pemilik: lanjutkan Kotlin dengan desain dari Figma
  (file "Universal Odoo POS — Polish", salinan impor di akun
  belajar, fileKey v64ZeDHwjX28IuGq1sibKk). Figma dibaca ulang
  secukupnya (limit MCP Starter berulang — hanya metadata 2
  halaman + konteks frame PIN tablet + dialog varian).
- Diff Figma vs APK v0.12.0: SATU perubahan — login PIN kini
  SATU field (bukan 12 kotak per digit). Alasan pemilik: panjang
  PIN tiap pekerja tidak diketahui, jadi kotak per digit tidak
  cocok. Frame PIN tablet (6:147, Field PIN 33:2 480x44) dan HP
  portrait (20:2, 33:4 342x36) + landscape (20:46, 33:6 360x36)
  semuanya sudah single-box ("• • • •" di dalamnya). Dialog
  varian Figma sudah "M — 3" / "L — 0" (angka saja, cocok
  v0.12.0); kasir (badge stok, lonceng, saklar habis, BAYAR +
  tong sampah, modal bayar, banner offline, tab Pesanan Web)
  semuanya sudah cocok — tidak ada delta lain.
- Implementasi: `pin_field` (EditText, numberPassword,
  letterSpacing 0.35 seperti "• • • •" Figma, hint "Masukkan
  PIN", 48dp, drawable baru `pin_field_bg.xml` — putih, stroke
  Grey4 #D1D1D6, radius 8dp persis Figma) di layout portrait +
  landscape, di posisi yang sama (dropdown → field → Masuk →
  keypad). Field display-only (tidak focusable, tanpa keyboard
  lunak); pad numerik satu-satunya input. `pin_box.xml` dihapus
  (tidak ada referensi tersisa). `PinLogin.pinBoxStates`
  diganti helper murni baru: `maskedPin` ("•" × digit, clamp
  12), `appendPinDigit` (hanya 0-9, cap 12), `backspacePin`,
  `canSubmitPin` (Masuk aktif bila PIN terisi + kasir dipilih).
  MainActivity memakai helper itu; verifikasi SHA-1 via
  load_data TIDAK berubah; max 12 digit TIDAK berubah.
- TDD: LogicTests.kt 447 assert, SEMUA LOLOS (435 lama − 5 tes
  kotak PIN + 17 tes field baru: masking 0/1/4/12/lebih,
  append digit/cap/non-digit, backspace, Masuk aktif/nonaktif).
- Verifikasi: badging package id.distrosaja.pos versionCode 17
  versionName 0.13.0 sdkVersion 26 targetSdkVersion 34;
  apksigner verify lolos; resources: pin_field 3 ref, pin_boxes
  0; kedua layout berisi EditText pin_field; dex: maskedPin ada,
  pinBoxStates 0; manifest configChanges hanya keyboardHidden.
  APK: app-debug.apk, 4.040.471 byte, SHA-256
  32a6d5b995cb45377590083183d1718edbf177f0c9f8c3fafbfa8a3fc1f905b9.
- Satu kali build gagal dulu: warna `pos_text` tidak ada —
  nama benar `pos_text_primary` (diperbaiki di kedua layout).
- Tersisa (sisi Figma, bukan APK): frame "01 — PIN Login
  (Dropdown Terbuka)" (15:9) masih menampilkan PIN dot 1–4
  lama — perlu diperbarui di Figma bila frame itu dipakai lagi.
- Masih belum bisa diverifikasi dari VM (hanya pemilik di
  perangkat): field PIN menampilkan "•" berjarak saat mengetik,
  Masuk di bawah field di portrait + landscape HP/tablet,
  PIN pendek (4 digit) dan panjang (mis. 8–12 digit) sama-sama
  lolos, backspace + tombol C, rotasi saat PIN terisi (field
  kembali kosong setelah recreate — perilaku sama seperti
  v0.10.0; PIN tidak dipertahankan saat rotasi).

## 2026-12-07 — v0.14.0: redesign total mengikuti Figma (visual saja)

- Perintah pemilik (7 Des 2026 11:12 WIB): "di apk v0.13.0 design
  tampilan tidak 100% ikut seperti design yang ada di figma, masih
  menggunakan di penpot sebelumnya, redesign total seperti design
  yang ada di figma". Superpowers: brainstorm → plan → TDD →
  verifikasi (pengingat diberikan di awal tugas).
- Figma TIDAK bisa dibaca ulang live: limit MCP Starter masih
  terblokir saat pengerjaan (probe `get_metadata` ditolak ~11:13
  WIB; jangan hammer retry). Spesifikasi dari
  `~/workspace/penpot-migration/frames-inventory.md` +
  `tokens.json`, `~/workspace/figma-fixed-header/README.md`, dan
  CHANGELOG v0.10.0–v0.12.0. Bila Figma dan dokumen migrasi
  berbeda, Figma menang. Frame "01 — PIN Login (Dropdown
  Terbuka)" yang masih menampilkan PIN dot lama diabaikan —
  yang diikuti 3 frame PIN utama (single-box).
- Audit per layar vs Figma (delta terbesar): PIN tanpa
  logo/judul/subjudul + spinner teks polos + keypad 88x64/72x48
  label 20sp + tombol bawah abu penuh; search putih + stroke
  radius 10; chip nonaktif Grey5 tanpa stroke; tile radius 12
  tanpa stroke, nama 13sp regular, harga hitam tebal; cart bar
  kartu + elevasi; modal bayar tombol pill radius 18; tab
  Pesanan pill radius 18; absensi + pendapatan list teks polos
  (simple_list_item_1); toggle Switch bawaan abu; tombol primer
  48dp 16sp radius 12 (radius sudah benar, tinggi/teks belum).
- Implementasi (semua di `app/src/main/res/` + 2 file Kotlin):
  drawable baru search_bg (Grey6 radius 12), dropdown_bg
  (putih radius 16 stroke Grey4), tile_bg_land (radius 12
  stroke Grey5), tile_image_bg (Grey6 radius 8), seg_track /
  seg_selected / seg_unselected, logo_bg / logo_bg_hp /
  logo_bg_land (hijau #02AB37), avatar_bg (oval Grey6),
  pill_green, ic_search, ic_chevron_down,
  color/toggle_track.xml (hijau ON / Grey5 OFF); chip_unselected
  → putih + stroke Grey4; tile_bg → radius 16 + stroke Grey5;
  key_bg → radius 16; input_bg → radius 12; card_bg → +
  stroke Grey5; themes: PosButtonPrimary/Success 56dp 17sp
  bold, PosButtonSmall 13sp; judul app header 28sp bold.
  Layout baru: item_cashier_dropdown(.xml + _row),
  item_attendance_row, item_revenue_order,
  layout-sw600dp-port/screen_pin_login.xml,
  layout-sw600dp-land/screen_pin_login.xml. Layout diubah:
  4 varian PIN, 4 varian kasir (default/land/sw600dp-port/
  sw600dp-land — sw600dp-land sempat terlewat, ketahuan dari
  `aapt2 dump resources`, lalu disamakan dengan search 48dp
  tablet), 2 tile, dialog_cart, item_cart_line,
  dialog_payment, screen_session_orders, item_session_order,
  item_web_order, dialog_web_order, screen_order_detail,
  activity_main, screen_attendance, screen_dashboard (rewrite
  jadi kartu), screen_receipt_design, screen_settings.
- Kode (`MainActivity.kt` saja + baru `CashierSpinnerAdapter.kt`):
  keypad per form factor (tablet portrait 160x72/28sp, HP
  portrait 96x64/24sp, landscape 110x52/22sp); spinner memakai
  CashierSpinnerAdapter (avatar + nama + role, check biru,
  tanpa-PIN redup; posisi 0 placeholder — indeks sama seperti
  listener lama); chip kategori 15sp/36dp/12dp (helper dp()
  baru di level class — dp() lokal showPinLogin hanya berlaku
  di sana); modal bayar + tab Pesanan → seg drawables; dialog
  varian → kartu match 17sp semibold ("label — harga"), chip
  15sp/36dp, Tambah 17sp/56dp; absensi → adapter kartu +
  checkInAction/checkOutAction (forward-reference local fun
  tidak bisa — satu build gagal dulu dengan "unresolved
  reference doCheckIn/doCheckOut", diperbaiki via var aksi);
  dashboard → kartu total + 3 kartu metode + adapter baris
  dengan pill metode dari paymentTriples. TIDAK ada perubahan
  perilaku/logika; struk cetak tidak disentuh; 0 referensi
  pos.receipt.design di dex (tetap).
- Guardrail dipatuhi: header portrait kasir TETAP di dalam
  ScrollView (perintah pemilik 11:11 WIB, "Figma saja dulu") —
  hanya tampilan disamakan; file Figma tidak disentuh.
- Versi: versionCode 18, versionName 0.14.0 — di
  `app/build.gradle.kts` DAN `manual-build/build.sh` (aapt2 link
  hardcode --version-code/--version-name; build pertama sempat
  menghasilkan 0.13.0 karena build.sh belum diubah).
- TDD: LogicTests.kt 447 assert, SEMUA LOLOS, 0 gagal (tidak ada
  file logika murni yang berubah; tes dijalankan setelah semua
  perubahan; file tes tidak disentuh).
- Verifikasi: badging package id.distrosaja.pos versionCode 18
  versionName 0.14.0 sdkVersion 26 targetSdkVersion 34;
  apksigner verify lolos; resources: semua drawable/layout baru
  ada; screen_pin_login 4 varian (default/sw600dp-port/land/
  sw600dp-land), screen_cashier 4 varian; dex:
  CashierSpinnerAdapter ada, pos.receipt.design 0. Jejak R8
  ("Should never be called") muncul lagi di log d8 — non-fatal,
  sudah ada di build sebelumnya. APK: app-debug.apk, 4.070.764
  byte, SHA-256
  8ca9c7184e6c66c5d883ff6598e96c7cb1751b45dc3099d8fe2154bdc28711dd.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Tersisa / catatan jujur: (1) tile landscape tablet tetap
  horizontal (seperti frame HP landscape Figma; orientasi tile
  tablet-landscape di Figma belum terverifikasi live — bila
  pemilik mau tile vertikal di tablet landscape, itu follow-up);
  (2) layar Onboarding/Login/Company/Printer + dialog pelanggan
  tidak punya frame Figma — hanya gaya tombol/input global baru;
  (3) menu hamburger tetap PopupMenu sistem; (4) semua rendering
  di perangkat hanya bisa diverifikasi pemilik (tablet/HP).

## v0.14.1 — perbaikan slop UI + edge-to-edge + header tetap (7 Des 2026)

- Perintah pemilik (~11:49 WIB): "design UI apk masih banyak
  yang slop" (tanpa menyebut layar tertentu). Tugas: audit slop
  sendiri di semua layout/d drawable + view yang dibangun runtime,
  lalu perbaiki sebagai v0.14.1. Standar: skill
  `design-taste-frontend` (milik pemilik) diadaptasi ke XML
  Android — satu sistem, tanpa violet/gradien, gambar produk asli,
  tanpa teks palsu, tepi rata, ikon asli.
- Koreksi pemilik 11:53 WIB (menggantikan guardrail awal):
  (1) edge-to-edge — tanpa margin halaman di tiap tepi;
  (2) search + kategori HARUS bisa di-scroll (ikut naik bersama
  produk); (3) header tetap di APK — penundaan 11:11 WIB
  ("Figma saja dulu") DIBATALKAN; (4) isi header TETAP SEMUA —
  logo, sesi, lonceng, menu (jawaban pemilik ~11:53:58 WIB).
- Audit ditulis dulu di `SLOP_AUDIT_0.14.1.md` (12 temuan).
  Temuan utama: SEMUA tombol tampil ALL CAPS — penyebabnya
  `TextAppearance.Material.Button` AOSP (`textAllCaps=true`),
  aplikasi tidak pernah meng-override (grep 0 hit). Lainnya:
  glif teks ☰/✓/⌫; chip cramped (tanpa padding horizontal,
  minWidth 88dp warisan Material); warna hardcoded (#FFFFFF 12×,
  #D70015, #C7C7CC); elevasi 2dp di cart panel landscape
  (satu-satunya di aplikasi); latar ganda dialog (cart sheet +
  modal bayar); padding pixel mentah (dialog varian 48/16/48/8,
  addButton topMargin 24, header/baris pesanan web); ukuran
  −/+ 16sp vs jumlah 14sp; placeholder tile 40sp bold terlalu
  keras; input pencarian pelanggan tanpa background; komentar
  radius key_bg salah (12 vs 16); margin ganda
  (activity 24dp + layar 12–16dp). Dicek dan BUKAN slop:
  tanpa gradien/violet (ios_indigo/ios_purple tidak dipakai);
  banner offline kuning fungsional; ukuran teks 14/16sp sesuai
  Figma; PopupMenu hamburger komponen native; tombol
  AlertDialog tetap all-caps platform; gambar image_128 memang
  diambil dan tampil saat online (cache disk sengaja tanpa
  gambar sejak v0.10.0).
- Figma: probe `get_metadata` ditolak limit Starter (~11:13
  WIB) — tidak ada frame dibaca ulang; spesifikasi dari
  frames-inventory.md + tokens.json + figma-fixed-header/README
  + CHANGELOG. File Figma tidak disentuh.
- Perbaikan: (a) tema `PosButtonBase` (textAllCaps=false,
  minWidth 0, minHeight 48, tanpa stateListAnimator) sebagai
  buttonStyle aplikasi; (b) vektor baru ic_menu/ic_check/
  ic_backspace (Material) + cast ImageButton/ImageView di
  MainActivity/CashierSpinnerAdapter/keypad; (c) chip kategori +
  varian padding dp(16) + minimumWidth 0; (d) warna hardcoded
  diganti token (ios_red_dark #D70015 baru); (e) elevasi cart
  landscape dihapus; (f) jendela dialog transparan +
  sheet_bg (radius atas 16dp saja) + hapus tombol "Tutup"
  di cart sheet (binding btn_close_cart ikut dihapus);
  (g) semua padding/margin mentah → dp(); (h) cart line
  15sp + pembatas 1dp ios_grey5; (i) placeholder tile 24sp/
  16sp Grey2 tanpa bold; (j) dialog_customer input_bg +
  12dp + 15sp; (k) komentar key_bg diperbaiki.
- Struktur kasir (koreksi pemilik): 4 layout kasir
  direstrukturisasi — header DI LUAR ScrollView (tetap) di
  semua orientasi; search + chip kategori + grid DI DALAM
  ScrollView; `GridView` 340dp diganti `ExpandableGridView`
  baru (GridView yang mengukur tinggi penuh konten; trade-off:
  tanpa daur ulang view untuk baris di luar layar — aman
  untuk puluhan tile sederhana); landscape: header tetap di
  atas, baris horizontal [ScrollView kiri | panel keranjang
  tetap kanan]. Padding halaman 0dp di activity_main, 4
  layout kasir, 4 layout PIN login, screen_session_orders,
  screen_printer.
- Guardrail dipatuhi: visual saja — PIN, stok, lonceng,
  pesanan web, modal bayar, cache offline, struk cetak,
  absensi, pendapatan tidak berubah; tidak ada file logika
  murni yang berubah.
- Versi: versionCode 19, versionName 0.14.1 — di
  `app/build.gradle.kts` DAN `manual-build/build.sh`
  (keduanya diubah; build pertama v0.14.1 langsung benar).
- TDD: LogicTests.kt 447 assert, SEMUA LOLOS, 0 gagal
  (tidak ada file logika murni yang berubah; tes dijalankan
  setelah semua perubahan; file tes tidak disentuh).
- Verifikasi: badging package id.distrosaja.pos versionCode 19
  versionName 0.14.1 sdkVersion 26 targetSdkVersion 34;
  apksigner verify lolos; resources: ic_menu/ic_check/
  ic_backspace/sheet_bg ada (8 hit), screen_cashier 4 varian;
  xmltree APK hasil compile: portrait header (baris 22)
  DI ATAS ScrollView (baris 104) yang berisi search (185),
  chip (249/265), ExpandableGridView (284); landscape header
  (16) di atas baris horizontal (97) + ScrollView (103);
  dex: ExpandableGridView ada, btn_close_cart 0,
  pos.receipt.design 0; tidak ada `<GridView` tersisa di
  layout kasir; tidak ada glif ☰/✓/⌫ di atribut view
  (hanya di komentar XML). Jejak R8 ("Should never be called")
  muncul lagi di log d8 — non-fatal, sudah ada di build
  sebelumnya. APK: app-debug.apk, 4.075.147 byte, SHA-256
  75552d49751035594e980434e09ef524ecaf7bd39729079fec8532da3f95da1d.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Tersisa / catatan jujur: (1) rendering di perangkat hanya bisa
  dinilai pemilik (tablet/HP) — bandingkan semua layar kasir,
  PIN login, Pesanan, Absensi, Pendapatan, Settings dengan
  Figma; (2) Figma MCP Starter masih terblokir saat build —
  tidak ada perbandingan langsung dengan frame; (3) tile
  landscape tablet tetap horizontal (seperti frame HP landscape
  Figma; orientasi tile tablet-landscape di Figma belum
  terverifikasi live); (4) layar Onboarding/Login/Company/
  Printer + dialog pelanggan tidak punya frame Figma — hanya
  gaya tombol/input global baru; (5) menu hamburger tetap
  PopupMenu sistem; (6) PIN yang sedang diketik tetap hilang
  saat rotasi (perilaku lama v0.10.0, bukan regresi).

## v0.14.2 — HOTFIX force close cold start (7 Des 2026)

- Laporan pemilik ~12:28 WIB (v0.14.1): buka aplikasi lain lalu
  kembali ke POS -> force close. Stack trace: ClassCastException
  TextView cannot be cast to Button di
  MainActivity.showPinLogin, rantai onCreate -> showScreen ->
  showLogin -> showPinLogin.
- Akar masalah (terbukti dari kode, bukan asumsi): v0.14.0 mengubah
  tiga tombol bawah layar login PIN (btn_pin_retry "Coba Lagi",
  btn_password_login "Login dengan password", btn_back "Kembali")
  dari <Button> menjadi link teks biru <TextView> di keempat
  varian screen_pin_login (default/land/sw600dp-port/sw600dp-land),
  sementara MainActivity.showPinLogin masih findViewById<Button>
  untuk ketiganya. Crash hanya saat cold start karena proses yang
  dibuat ulang menjalankan onCreate -> showPinLogin; saat aplikasi
  masih hangat di background, Activity lama di-resume dan cast
  yang salah tidak pernah dieksekusi.
- Perbaikan: ketiga cast diubah ke TextView (MainActivity.kt,
  showPinLogin). Tampilan/desain TIDAK berubah — hotfix crash.
- Audit lengkap (164 findViewById): skrip
  manual-build/audit_casts.py memeriksa setiap cast terhadap tag
  XML di layout yang di-inflate call site-nya (semua varian).
  Hasil: TIDAK ada mismatch lain. btn_back memang TextView di
  pin_login tapi Button di semua layar lain — semua call site lain
  sudah benar. ExpandableGridView extends GridView jadi cast ke
  GridView aman. btn_close_cart (dihapus v0.14.1) tanpa referensi.
  Dua jebakan audit dicatat: (1) Holder di CartAdapter punya
  komentar berisi ')' yang memotong parsing regex — audit
  Python + tes Kotlin kini memakai paren-balancing dan strip
  komentar; (2) android.R.layout.simple_list_item_1 harus
  dikecualikan dari resolusi layout.
- Regression test baru manual-build/tests/ViewCastTests.kt
  (JVM murni, main sendiri; header LogicTests.kt diperbarui
  dengan perintah jalannya): memeriksa statis semua cast vs tag
  XML. Dijalankan SEBELUM perbaikan -> GAGAL dengan tepat 3
  mismatch (btn_pin_retry/btn_password_login/btn_back);
  SESUDAH perbaikan -> LOLOS (164 checks, 0 gagal).
  LogicTests.kt 447 assert tetap lolos, 0 gagal.
- Versi: build.gradle.kts + manual-build/build.sh 19/0.14.1 ->
  20/0.14.2 (periksa hardcode build.sh seperti insiden v0.14.0).
- Verifikasi: badging package id.distrosaja.pos versionCode 20
  versionName 0.14.2 sdkVersion 26 targetSdkVersion 34;
  apksigner verify lolos. APK: app-debug.apk, 4.075.147 byte,
  SHA-256 5b13dc248b5d4911103a590ce6ae8deaa3c11f6435d1655f19d97a63b1ee66f9.
  Jejak R8 ("Should never be called") muncul lagi di log d8 —
  non-fatal, sudah ada di build sebelumnya.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Catatan jujur: crash ini TIDAK bisa direproduksi di VM (tanpa
  emulator/perangkat) — bukti yang ada adalah pembuktian statis
  (cast TextView ke Button pasti meledak di runtime) + tes
  regresi gagal-sebelum/lolos-sesudah. Pemilik memverifikasi di
  perangkat: buka aplikasi, pindah ke aplikasi lain, kembali
  (tidak boleh crash); ulangi setelah aplikasi dimatikan paksa
  dari Recent Apps.

## v0.15.0 — keranjang expandable (7 Des 2026)

- Perintah pemilik ~18:00 WIB + koreksi 18:01 (landscape = floating
  icon, bukan panel collapse) + koreksi 18:02 (portrait mirip video +
  full kiri-kanan). Video referensi blu dipelajari dari frame ffmpeg
  (/tmp/vidframes f01/f05/f09/f13 + /tmp/sheet-frames f_001/f_004):
  collapsed = handle + baris ringkasan saja, konten atas terlihat
  penuh; expanded = sheet naik dekat atas, bar atas tetap kelihatan,
  latar meredup; lepas drag snap ke keadaan terdekat.
- TDD: 32 assert baru CartSheet/GridColumns di LogicTests.kt (badge,
  snap, tinggi collapsed/expanded, drag progress, dim, kolom grid) —
  MERAH dulu (CartSheet.kt belum ada), lalu HIJAU: 479 assert lolos,
  0 gagal. ViewCastTests 172 checks, 0 gagal (8 id baru).
- File baru: app/.../CartSheet.kt (logika murni), drawable ic_cart,
  ic_chevron_up, fab_bg. dialog_cart.xml ditulis ulang (baris
  ringkasan di atas + body di bawah, id cart_sheet_summary_row /
  cart_sheet_body / cart_sheet_chevron). 4 layout kasir ditulis
  ulang: portrait root FrameLayout (konten + cart_dim + container
  sheet, padding bawah 112dp); landscape panel kanan dihapus,
  ScrollView full-width + FAB + badge (padding bawah 72dp);
  header_row dapat id di keempatnya (untuk ukur tinggi header).
- MainActivity.showCashier ditulis ulang bagian keranjang:
  portraitSheetMode / landscapeFabMode, applySheetState /
  setSheetHeightPx / recomputeSheetMax, drag+tap di summary row,
  chevron toggle, dim tap collapse, back handler (collapse dulu /
  tutup jendela), openCartWindow (Dialog BOTTOM|END, 90% max 480dp
  x 80%), closeCartAfterPayment, badge FAB di refreshCartView,
  cartSheetExpanded di-simpan saat rotasi. cart_bar/cart_bar_pay +
  openCartSheet (Dialog) dihapus; grep memastikan tidak ada sisa.
- Insiden build: percobaan pertama back handler memakai
  OnBackPressedDispatcher + androidx.activity — GAGAL (androidx
  tidak ada di classpath manual-build; proyek ini plain
  android.app.Activity tanpa androidx). Diganti override
  onBackPressed() + @Deprecated pada override (permintaan compiler)
  + @Suppress("DEPRECATION") untuk super — warning hilang.
  Jejak R8 ("Should never be called", metadata Kotlin) muncul lagi
  di log d8 — non-fatal, sudah ada di build sebelumnya.
- Versi: build.gradle.kts + manual-build/build.sh 20/0.14.2 ->
  21/0.15.0 (periksa hardcode build.sh seperti insiden v0.14.0).
- Verifikasi: badging package id.distrosaja.pos versionCode 21
  versionName 0.15.0 sdkVersion 26 targetSdkVersion 34;
  apksigner verify lolos (1 signer); aapt2 dump resources: 4 varian
  screen_cashier (default/land/sw600dp-port/sw600dp-land) +
  dialog_cart + drawable baru + semua id baru ada; dex memuat
  CartSheet/GridColumns (53 referensi); audit_casts.py OK.
  APK: app-debug.apk, 4.095.842 byte, SHA-256
  7131c9e7c92f380bdf9fe0018dcd5b4edf651ea58d0668ddc453ac69ba812d00.
- Figma: probe get_metadata ~18:02 WIB ditolak limit Starter —
  tanpa retry; fitur ini didefinisikan dari kata pemilik + video,
  file Figma tidak disentuh.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Catatan jujur: perilaku drag/snap/dim, posisi FAB, dan jumlah
  kolom di layar nyata TIDAK bisa diverifikasi di VM (tanpa
  emulator/perangkat) — bukti yang ada adalah tes logika (479
  assert) + verifikasi statis layout/resource/dex + build lolos.
  Pemilik memverifikasi di perangkat: collapse/expand di portrait
  dan landscape, rotasi saat sheet terbuka dan tertutup, tambah
  barang dan lihat grid melebar/menyempit, bayar dari baris
  ringkasan yang collapsed.

## v0.15.1 — 7 Des 2026 (perbaikan 9 cacat UI v0.15.0 + keranjang landscape penuh)
- Perintah pemilik ~19:07 WIB (8 foto beranotasi tablet) + perintah
  baru keranjang landscape ~19:20 WIB. Skill: antislop (R-03/R-05/
  R-11/R-25, satu sistem) + design-taste-frontend. Hanya visual/
  layout — logika tidak berubah.
- TDD dulu: LayoutTests.kt BARU (49 checks statis XML/drawable/
  sumber) — 45/47 gagal sebelum perbaikan (red), hijau setelahnya.
  DialogGeometry.kt baru + 9 assert baru di LogicTests (total 489).
  ViewCastTests 173 checks, 0 gagal; audit_casts.py OK.
- Perbaikan: (1) modal Pembayaran lebar eksplisit 90% layar maks
  560dp, sama portrait+landscape (DialogGeometry.paymentWidthPx,
  setLayout setelah show()); (2)+(8) tile bertinggi tetap —
  portrait nama 40dp/harga 40dp (2 baris)/varian 18dp, landscape
  36/36/18dp, badge 20dp; adapter INVISIBLE bukan GONE; (3) search
  putih + stroke Grey4 1dp; Bayar pindah ke baris bawah di samping
  trash (baris atas hanya × + ringkasan) — bayar dari collapsed
  TIDAK bisa lagi, sheet harus di-expand dulu; (4) "Pilih
  Pelanggan" -> "Pelanggan"; (5)+(9) margin halaman 16dp di semua
  layar konten (MENGGANTIKAN edge-to-edge v0.14.1; sheet tetap
  full-bleed); (6) login portrait: padding 16dp, disabled primary
  biru muda #99CAFF / sukses hijau muda #AEE9BD (bukan abu #C7C7CC),
  hint PIN tanpa letter-spacing via ZeroLetterSpacingSpan BARU
  (tidak ada LetterSpacingSpan di SDK — percobaan import gagal
  build, diganti MetricAffectingSpan yang mereset
  TextPaint.letterSpacing ke 0); (7) foto tile clipToOutline=true
  + sudut atas 10dp (portrait) / 6dp (landscape); (10) keranjang
  landscape TOP|END, y = tinggi header, tinggi = layar − header
  (penuh sampai bawah), latar cart_panel_land_bg (sudut kiri 16dp,
  kanan 0).
- Tinggi collapsed sheet 104dp -> 84dp (Bayar keluar dari baris
  ringkasan).
- Build: manual-build/build.sh; versionCode 22, versionName 0.15.1
  sdkVersion 26 targetSdkVersion 34; apksigner verify lolos
  (1 signer); aapt2 dump resources: 4 varian screen_cashier +
  4 varian screen_pin_login + dialog_cart + item_product_tile
  (default + land) + drawable baru; dex memuat DialogGeometry +
  ZeroLetterSpacingSpan. APK: app-debug.apk, 4.100.100 byte,
  SHA-256 b0d22ee126ab6875ae5eea5c0dcc30c882d87ffb834ba459b232d6b7bc613156.
- Figma: probe get_metadata ~18:02 WIB ditolak limit Starter —
  tanpa retry; fitur ini didefinisikan dari kata pemilik + foto,
  file Figma tidak disentuh.
- TIDAK push GitHub, TIDAK kirim WhatsApp (distribusi oleh parent
  agent setelah verifikasi independen).
- Catatan jujur: tampilan di layar nyata TIDAK bisa diverifikasi di
  VM (tanpa emulator/perangkat) — bukti yang ada adalah tes statis
  (49 checks) + tes logika (489 assert) + build lolos. Pemilik
  memverifikasi di perangkat: modal bayar portrait + landscape,
  grid nama/harga panjang, search, baris bawah keranjang, tombol
  "Pelanggan", login portrait, sudut foto tile, margin tepi,
  keranjang landscape menempel header.

## 2026-12-07 — v0.15.2: 6 cacat UI dari tes pemilik atas v0.15.1 (plan, Superpowers)

Brainstorm (foto pemilik, 6 foto beranotasi ~20:13 WIB; Figma MCP
masih terblokir limit Starter — probe `get_metadata` ~20:15 WIB
ditolak, tanpa retry; spesifikasi dari foto + layout + CHANGELOG):

1. **Baris keranjang** — Disc + trash duduk di tengah baris setelah
   +, dan "Disc 0%" sempit kiri-kanan. Penyebab: satu baris datar
   [− qty + Disc trash]; PosButtonSmall tidak menetapkan padding
   horizontal. Opsi: (a) spacer weight-1 di baris datar — Disc +
   trash ke kanan, tapi tetap satu grup dengan kuantitas; (b) dua
   grup bersarang + spacer — kuantitas kiri, Disc + trash kanan,
   pemisah tegas. Dipilih (b): grup kiri (−/qty/+), spacer
   weight-1, grup kanan (Disc + trash); Disc paddingStart/End 16dp
   eksplisit. Satu layout (item_cart_line.xml) dipakai sheet
   portrait + jendela landscape.
2. **Tile landscape horizontal** — Figma/frame Penpot lama (gambar
   kiri, teks kanan); portrait sudah vertikal sejak v0.9.0. Opsi:
   (a) vertikal dengan register kecil landscape (13sp/36dp) —
   tetap dua desain; (b) salin persis tile portrait (15sp/40dp,
   gambar 100dp, tile_bg/tile_image_bg) — satu desain, dua
   orientasi. Dipilih (b); drawable khusus landscape
   (tile_bg_land, tile_image_bg_land) dihapus.
3. **"Cetak Ulang" terpotong** — pill teks wrap_content mengukur
   lebih lebar di baris pertama daripada baris lain (foto 3), dan
   pill "Bank" di Pendapatan terpotong di tepi kanan (foto 6).
   Opsi: (a) tambah margin kanan saja — pill tetap bervariasi;
   (b) ganti ikon printer 48dp tetap + samakan padding sisi semua
   baris pesanan (16dp). Dipilih (b): `ic_print.xml` baru (vektor
   Material, biru), cast Button → ImageButton; session/web/revenue
   rows semua paddingStart/End 16dp di dalam margin halaman 16dp.
4. **Margin + header tidak seragam** — Absensi, Pendapatan,
   Company, Settings, Detail Pesanan, Login password, Onboarding,
   Desain Struk TIDAK punya padding halaman (konten menempel tepi);
   Pesanan + Printer sudah 16dp. Akar masalah header Pesanan yang
   hilang (foto 3): lonceng + item "Pesanan" di menu ☰ memanggil
   `showSessionOrders()` langsung, melewati `showScreen` — header
   tetap GONE dari kasir. Perbaikan: semua layar dalam padding
   16dp; kedua pemanggil lewat `showScreen(Routes.SESSION_ORDERS)`;
   tab web dari lonceng dibawa flag `pendingSessionOrdersWebTab`.
5. **Login: bar header + logo tidak tengah** — `app_header`
   (logo kecil + "Login Kasir") tampil di atas logo SAJA besar.
   Perbaikan: kondisi sembunyi di `showScreen` jadi
   `CASHIER || LOGIN` (satu tempat, semua varian login); logo
   `layout_gravity="center_horizontal"` di kolom kiri landscape
   (portrait sudah tengah). Header layar lain tidak tersentuh.
6. **Tombol bawah bertumpuk** — Muat Ulang + Kembali full-width
   bertumpuk di Absensi + Pendapatan. Perbaikan: satu
   LinearLayout horizontal, masing-masing weight 1, gap 8dp.
   Satu layout per layar dipakai portrait + landscape.

Plan: TDD dulu — LayoutTests 49 → 101 checks (52 baru, ditulis
dulu, 43 gagal sebelum perbaikan: 9 lolos lebih dulu karena
sudah benar di v0.15.1 — mis. register tile yang sudah sama,
"share one row" yang lolos vakum karena kedua tombol memang
satu parent root). Satu tes sempat salah arah: cek "tidak ada
teks Cetak Ulang" ikut menangkap contentDescription ikon baru —
diperbaiki jadi cek `android:text="Cetak Ulang"` saja. Baru
implementasi, lalu tes + build + badging.

### Hasil build v0.15.2
- TDD: **LayoutTests 101 checks lolos, 0 gagal** (49 lama + 52
  baru); **LogicTests 489 assert lolos** (tidak ada file logika
  murni yang berubah); **ViewCastTests 173 checks, 0 gagal**;
  `audit_casts.py` OK (cast reprint Button → ImageButton
  terverifikasi terhadap tag XML baru).
- Build manual berhasil: APK `app-debug.apk`, **4.100.015 byte**,
  SHA-256
  f2b069bbdceb94a0f3848457edc30738e6277566cccc36b881275f8829fde7ca,
  versionName 0.15.2 / versionCode 23, sdkVersion:'26',
  targetSdkVersion:'34', `apksigner verify` lolos. aapt2 dump
  resources: item_product_tile default + land (land vertikal,
  gambar 100dp, clipToOutline), item_session_order ImageButton
  48dp + ic_print, ic_print ada, tile_bg_land /
  tile_image_bg_land TIDAK ada, screen_dashboard padding 16dp,
  logo login land layout_gravity 0x01 (center_horizontal), baris
  keranjang (spacer weight-1 + Disc padding 16dp).
- TIDAK dilakukan: tidak ada push GitHub, tidak ada kirim
  WhatsApp (distribusi oleh parent agent setelah verifikasi
  independen). Figma tidak disentuh. Tidak ada perilaku/logika
  yang berubah (PIN SHA-1, stok, lonceng + pesanan web, modal
  bayar, cache offline, struk, absensi, pendapatan, header tetap
  kasir, sheet expandable, baris bawah keranjang).
- Observasi dari foto 2 yang TIDAK masuk 6 perbaikan: tombol
  "Pelanggan" di kasir landscape tampil sebagai pill abu-abu yang
  hampir menyatu dengan latar — tidak diubah (bukan bagian dari
  daftar pemilik); tercatat di CHANGELOG v0.15.2 untuk ditanyakan.
- Belum bisa diverifikasi dari VM: tampilan keenam perbaikan di
  layar nyata (Disc/trash kanan + padding lega, tile landscape
  vertikal, ikon cetak + margin kanan, header + margin seragam,
  login tanpa bar header dan logo tengah, tombol satu baris) —
  baru bisa dipastikan lewat uji pemilik di perangkat.

## 2026-12-07 — v0.15.3: 3 cacat UI dari tes pemilik atas v0.15.2 (plan, Superpowers)

Brainstorm (2 foto modal varian + perintah pemilik ~20:39 WIB;
Figma MCP masih terblokir limit Starter — probe `get_metadata`
~20:45 WIB ditolak, tanpa retry; spesifikasi dari foto + layout +
CHANGELOG):

1. **Tombol "Pelanggan" putih-abu + satu sistem pill** — pill lama
   (PosButtonSmall + `btn_secondary`: isi Grey5 tanpa stroke,
   radius 12dp, 13sp/36dp) hampir menyatu dengan latar Grey6;
   teks terlalu dekat dengan border; chip kategori harus sama
   besar dengan pill Pelanggan. Opsi: (a) ubah `PosButtonSmall`
   itu sendiri — menolak: dipakai juga tombol − / + / Disc di
   baris keranjang (v0.15.2), ikut berubah; (b) style baru
   `PosPill` + drawable baru `pill_secondary.xml` (isi putih +
   stroke Grey4 1dp, radius 18dp) hanya untuk Pelanggan, dan
   samakan angka di `chipFor` + chip varian. Dipilih (b). Satu
   spec: tinggi min 44dp (R-03 tap target), teks 15sp, padding
   16dp horizontal / 8dp vertikal, radius 18dp — Pelanggan (4
   varian layout kasir), chip kategori, chip varian. Pill status
   non-interaktif (status pesanan web, status absensi) bukan
   bagian sistem ini — label status, bukan tombol.
2. **Modal varian terpotong/terjepit** — tiap grup atribut memakai
   satu baris `LinearLayout` horizontal: portrait memotong baris
   di tepi kanan (4 dari 6 chip terlihat), landscape menjepit chip
   terakhir sampai teks membungkus vertikal. Opsi: (a) buat baris
   bisa di-scroll horizontal — menolak: pemilik minta semua
   varian terlihat, scroll menyembunyikan; (b) Flexbox Google —
   menolak: tidak ada di classpath build manual (hanya
   OkHttp/okio/JSON), menambah library berisiko merusak build
   demi satu container; (c) ViewGroup pembungkus buatan sendiri
   dengan logika baris murni yang bisa dites JVM. Dipilih (c):
   `FlowLayout.kt` + `FlowRows.kt` (12dp antar chip, 8dp antar
   baris; anak diukur AT_MOST selebar baris; margin kanan 12dp
   per chip dihapus karena gap FlowLayout sudah 12dp). Aturan
   stok nol (abu-abu + tidak bisa dipilih) tidak berubah.
3. **Total keranjang kurang menonjol** — "Total: RpX" di atas
   permukaan putih yang sama dengan isi keranjang. Opsi: (a) teks
   lebih besar/tebal saja — menolak: sudah 20sp bold; (b) band
   latar Grey5 #E5E5EA (satu tingkat lebih gelap dari putih,
   radius 8dp, padding 12dp/8dp) di sekeliling baris total.
   Dipilih (b); `dialog_cart.xml` satu layout untuk sheet
   portrait + jendela landscape, jadi satu band menutup keduanya.
   Baris bawah (trash + Bayar) tidak disentuh.

Plan: TDD dulu — LayoutTests 101 → 136 checks (35 baru) +
LogicTests +9 assert FlowRows, ditulis dulu (merah: 21 FAIL
layout + `FlowRows` unresolved). Satu tabrakan nama saat menulis
tes: `cartDoc`/`payBtn`/`clearBtn` sudah dipakai di `main()` yang
sama — diganti `cartDoc3`/`payBtn3`/`clearBtn3`. Baru
implementasi, lalu tes + build + badging.

### Hasil build v0.15.3
- TDD: **LayoutTests 136 checks lolos, 0 gagal** (101 lama + 35
  baru); **LogicTests 497 assert lolos** (488 lama + 9 baru
  FlowRows); **ViewCastTests 173 checks, 0 gagal**;
  `audit_casts.py` OK (tidak ada id/tipe view yang berubah).
- Build manual berhasil: APK `app-debug.apk`, **4.108.360 byte**,
  SHA-256
  622cf0c2811e5f737f5db300329f143b1262bd39449221909506859b08960f79,
  versionName 0.15.3 / versionCode 24, sdkVersion:'26',
  targetSdkVersion:'34', `apksigner verify` lolos. aapt2 dump
  resources: `pill_secondary` + `total_band_bg` ada, style
  `PosPill` ada, keempat varian `screen_cashier` ada; aapt2 dump
  xmltree: band total (`@0x7f02002f`) teracu di `dialog_cart.xml`
  terkompilasi; `FlowLayout` + `FlowRows` ada di `classes.dex`.
  (Catatan: d8 mencetak satu jejak stack internal R8 di tengah
  log, tapi build berlanjut sampai DONE dengan exit 0 dan semua
  verifikasi di atas lolos — bukan kegagalan.)
- TIDAK dilakukan: tidak ada push GitHub, tidak ada kirim
  WhatsApp (distribusi oleh parent agent setelah verifikasi
  independen). Figma tidak disentuh. Tidak ada perilaku/logika
  yang berubah (PIN SHA-1, stok, lonceng + pesanan web, modal
  bayar, cache offline, struk, absensi, pendapatan, header tetap
  kasir, sheet expandable, baris bawah keranjang, seleksi varian
  + stok nol).
- Belum bisa diverifikasi dari VM: tampilan ketiga perbaikan di
  layar nyata (pill Pelanggan putih-abu + padding lega + chip
  kategori sama besar; modal varian 6 chip membungkus rapi di
  portrait + landscape; band total Grey5 di sheet + jendela) —
  baru bisa dipastikan lewat uji pemilik di perangkat.
