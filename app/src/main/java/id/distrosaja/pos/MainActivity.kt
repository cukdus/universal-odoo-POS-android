package id.distrosaja.pos

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

/**
 * SaJa POS — native Kotlin cashier app for Odoo.
 *
 * First-run flow (as specified by the owner):
 *   Onboarding (server URL) -> Login -> Company / POS selection
 *   -> Printer settings -> Cashier -> Attendance -> Daily revenue
 *   dashboard -> Settings
 *
 * The server URL is stored locally (SharedPreferences) so the same APK
 * works for any Odoo owner. A server can host several companies
 * (multi-company); only companies that have a POS config are listed.
 * The password is kept encrypted with the Android Keystore (see
 * SecureStore) — it is never written in plain text.
 *
 * v0.3.0 adds the working cashier: products are loaded from Odoo,
 * payment creates a pos.order via `pos.order.sync_from_ui` (the same
 * entry point the Odoo 19 web POS uses, so stock and accounting are
 * created), and the receipt is printed over Bluetooth SPP (ESC/POS).
 * A sale that cannot reach Odoo is queued locally and retried with
 * the same order uuid — Odoo dedups by uuid, so a retry never
 * creates a duplicate order.
 *
 * UI note: plain XML views (no Jetpack Compose) — see BUILD_LOG.md.
 */
object Routes {
    const val ONBOARDING = "onboarding"
    const val LOGIN = "login"
    const val COMPANY = "company"
    const val PRINTER = "printer"
    const val CASHIER = "cashier"
    const val ATTENDANCE = "attendance"
    const val DASHBOARD = "dashboard"
    const val SETTINGS = "settings"
}

data class PosConfig(val id: Long, val name: String)
data class CompanyWithPos(val id: Long, val name: String, val configs: List<PosConfig>)

/** A POS payment method that can be used from the app (cash / bank). */
data class PaymentMethod(val id: Long, val name: String, val isCash: Boolean)

class MainActivity : Activity() {

    private lateinit var container: FrameLayout
    private lateinit var titleView: TextView
    private val inflater: LayoutInflater get() = LayoutInflater.from(this)

    private lateinit var prefs: Prefs
    private lateinit var secureStore: SecureStore
    private lateinit var bluetoothPrinter: BluetoothPrinter

    /** Password for the current session (in memory only). */
    private var sessionPassword: String? = null

    /** Cashier state, kept while the app is open. */
    private val cart = Cart()
    private var products: List<CartProduct> = emptyList()
    private var paymentMethods: List<PaymentMethod> = emptyList()
    private var openSessionId: Long = -1
    private var openSessionName: String? = null

    /** Last printed receipt, for the reprint button. */
    private var lastReceipt: ByteArray? = null
    private var lastReceiptOrder: PendingOrder? = null
    private var lastReceiptRef: String? = null

    /** Re-run after the Bluetooth permission dialog is answered. */
    private var pendingPrinterRefresh: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        container = findViewById(R.id.container)
        titleView = findViewById(R.id.title)
        prefs = Prefs(this)
        secureStore = SecureStore(this)
        bluetoothPrinter = BluetoothPrinter(this)
        sessionPassword = secureStore.loadPassword()

        when {
            prefs.serverUrl.isNullOrBlank() -> showScreen(Routes.ONBOARDING)
            prefs.uid <= 0 || sessionPassword.isNullOrBlank() -> showScreen(Routes.LOGIN)
            else -> showScreen(Routes.COMPANY)
        }
    }

    override fun onDestroy() {
        bluetoothPrinter.stopDiscovery()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_BT) {
            val granted = grantResults.isNotEmpty() &&
                grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (granted) pendingPrinterRefresh?.invoke()
            pendingPrinterRefresh = null
        }
    }

    /** Runs [block] off the UI thread; crashes in it are reported via [onError]. */
    private fun runBg(onError: (Exception) -> Unit, block: () -> Unit) {
        Thread {
            try {
                block()
            } catch (e: Exception) {
                runOnUiThread { onError(e) }
            }
        }.start()
    }

    companion object {
        private const val REQUEST_BT = 1001

        /** "distrosaja.id" -> "https://distrosaja.id"; trims and drops a trailing slash. */
        fun normalizeUrl(raw: String): String {
            var url = raw.trim().trimEnd('/')
            if (url.isEmpty()) return url
            if (!url.contains("://")) url = "https://$url"
            return url
        }

        fun friendlyError(e: Exception): String = when (e) {
            is OdooClient.OdooException -> e.message ?: "Terjadi kesalahan di server Odoo"
            is java.net.UnknownHostException -> "Alamat server tidak ditemukan — periksa URL-nya"
            is java.net.ConnectException -> "Tidak dapat terhubung ke server — periksa URL dan internet"
            is java.net.SocketTimeoutException -> "Server tidak menjawab (timeout) — coba lagi"
            is javax.net.ssl.SSLException -> "Koneksi aman (HTTPS) gagal — periksa URL server"
            else -> "Tidak dapat terhubung: ${e.message ?: "kesalahan tidak diketahui"}"
        }
    }

    /** Runtime permissions needed for Bluetooth printer discovery. */
    private fun bluetoothPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    private fun hasBluetoothPermissions(): Boolean =
        bluetoothPermissions().all {
            checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    private fun showScreen(route: String) {
        bluetoothPrinter.stopDiscovery()
        pendingPrinterRefresh = null
        container.removeAllViews()
        when (route) {
            Routes.ONBOARDING -> showOnboarding()
            Routes.LOGIN -> showLogin()
            Routes.COMPANY -> showCompany()
            Routes.PRINTER -> showPrinter()
            Routes.CASHIER -> showCashier()
            Routes.ATTENDANCE -> showAttendance()
            Routes.DASHBOARD -> showDashboard()
            Routes.SETTINGS -> showSettings()
        }
    }

    private fun showOnboarding() {
        titleView.text = "SaJa POS — Server Odoo"
        val view = inflater.inflate(R.layout.screen_onboarding, container, false)
        val urlField = view.findViewById<EditText>(R.id.server_url)
        val status = view.findViewById<TextView>(R.id.status_text)
        urlField.setText(prefs.serverUrl ?: "")
        val testButton = view.findViewById<Button>(R.id.btn_test)
        testButton.setOnClickListener {
            val url = normalizeUrl(urlField.text.toString())
            if (url.isBlank()) {
                status.text = "Isi dulu URL server Odoo-nya."
                return@setOnClickListener
            }
            status.text = "Menghubungi server…"
            testButton.isEnabled = false
            runBg(onError = { e ->
                testButton.isEnabled = true
                status.text = friendlyError(e)
            }) {
                val info = OdooClient(url).testConnection()
                runOnUiThread {
                    testButton.isEnabled = true
                    status.text = when {
                        !info.reachable -> "Tidak dapat terhubung ke server — periksa URL dan internet."
                        info.odooVersion != null -> "Terhubung — Odoo ${info.odooVersion}"
                        else -> "Server menjawab, tapi sepertinya bukan Odoo."
                    }
                }
            }
        }
        view.findViewById<Button>(R.id.btn_save).setOnClickListener {
            val url = normalizeUrl(urlField.text.toString())
            if (url.isBlank()) {
                status.text = "Isi dulu URL server Odoo-nya."
                return@setOnClickListener
            }
            prefs.serverUrl = url
            showScreen(Routes.LOGIN)
        }
        container.addView(view)
    }

    private fun showLogin() {
        titleView.text = "Login Odoo"
        val view = inflater.inflate(R.layout.screen_login, container, false)
        val dbField = view.findViewById<EditText>(R.id.db_name)
        val userField = view.findViewById<EditText>(R.id.username)
        val passField = view.findViewById<EditText>(R.id.password)
        val status = view.findViewById<TextView>(R.id.status_text)
        val loginButton = view.findViewById<Button>(R.id.btn_login)
        dbField.setText(prefs.database ?: "")
        userField.setText(prefs.username ?: "")
        loginButton.setOnClickListener {
            val url = prefs.serverUrl
            val db = dbField.text.toString().trim()
            val login = userField.text.toString().trim()
            val password = passField.text.toString()
            if (url.isNullOrBlank() || db.isEmpty() || login.isEmpty() || password.isEmpty()) {
                status.text = "Isi semua kolom: database, username, dan password."
                return@setOnClickListener
            }
            status.text = "Menghubungkan…"
            loginButton.isEnabled = false
            runBg(onError = { e ->
                loginButton.isEnabled = true
                status.text = friendlyError(e)
            }) {
                val uid = OdooClient(url).authenticate(db, login, password)
                runOnUiThread {
                    loginButton.isEnabled = true
                    if (uid == null) {
                        status.text = "Login gagal — periksa nama database, username, dan password."
                    } else {
                        prefs.database = db
                        prefs.username = login
                        prefs.uid = uid
                        sessionPassword = password
                        secureStore.savePassword(password)
                        showScreen(Routes.COMPANY)
                    }
                }
            }
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.ONBOARDING)
        }
        container.addView(view)
    }

    private fun showCompany() {
        titleView.text = "Pilih Unit Bisnis"
        val view = inflater.inflate(R.layout.screen_company, container, false)
        val status = view.findViewById<TextView>(R.id.status_text)
        val listView = view.findViewById<ListView>(R.id.list_items)
        val url = prefs.serverUrl
        val db = prefs.database
        val uid = prefs.uid
        val password = sessionPassword

        var companies: List<CompanyWithPos> = emptyList()
        var chosenCompany: CompanyWithPos? = null

        fun showCompanies() {
            chosenCompany = null
            status.text = if (companies.isEmpty()) {
                "Tidak ada perusahaan dengan POS di server ini."
            } else {
                "Pilih unit bisnis:"
            }
            val labels = companies.map { "${it.name} — ${it.configs.size} POS" }
            listView.adapter = ArrayAdapter(
                this, android.R.layout.simple_list_item_1, labels
            )
        }

        fun showConfigs(company: CompanyWithPos) {
            chosenCompany = company
            status.text = "${company.name} — pilih konfigurasi POS:"
            val labels = company.configs.map { it.name }
            listView.adapter = ArrayAdapter(
                this, android.R.layout.simple_list_item_1, labels
            )
        }

        fun load() {
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank()
            ) {
                status.text = "Sesi login tidak lengkap — silakan login ulang."
                showScreen(Routes.LOGIN)
                return
            }
            status.text = "Memuat daftar perusahaan…"
            listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, emptyList<String>())
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                val companyRows = client.searchRead(
                    db, uid, password, "res.company", listOf("id", "name")
                )
                val configRows = client.searchRead(
                    db, uid, password, "pos.config", listOf("id", "name", "company_id")
                )
                val byCompany = mutableMapOf<Long, MutableList<PosConfig>>()
                for (i in 0 until configRows.length()) {
                    val row = configRows.getJSONObject(i)
                    val companyRef = row.optJSONArray("company_id") ?: continue
                    val companyId = companyRef.optLong(0, -1)
                    if (companyId < 0) continue
                    byCompany.getOrPut(companyId) { mutableListOf() }.add(
                        PosConfig(row.getLong("id"), row.optString("name"))
                    )
                }
                val loaded = mutableListOf<CompanyWithPos>()
                for (i in 0 until companyRows.length()) {
                    val row = companyRows.getJSONObject(i)
                    val id = row.getLong("id")
                    val configs = byCompany[id] ?: continue
                    if (configs.isNotEmpty()) {
                        loaded.add(CompanyWithPos(id, row.optString("name"), configs))
                    }
                }
                companies = loaded
                runOnUiThread { showCompanies() }
            }
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val company = chosenCompany
            if (company == null) {
                if (position in companies.indices) showConfigs(companies[position])
            } else {
                val config = company.configs.getOrNull(position) ?: return@setOnItemClickListener
                prefs.companyId = company.id
                prefs.companyName = company.name
                prefs.posConfigId = config.id
                prefs.posConfigName = config.name
                showScreen(Routes.PRINTER)
            }
        }
        view.findViewById<Button>(R.id.btn_refresh).setOnClickListener { load() }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            if (chosenCompany != null) showCompanies() else showScreen(Routes.LOGIN)
        }
        container.addView(view)
        load()
    }

    private fun showPrinter() {
        titleView.text = "Setting Printer"
        val view = inflater.inflate(R.layout.screen_printer, container, false)
        val status = view.findViewById<TextView>(R.id.status_text)
        val listView = view.findViewById<ListView>(R.id.list_devices)
        val scanButton = view.findViewById<Button>(R.id.btn_scan)
        val paper58Button = view.findViewById<Button>(R.id.btn_paper_58)
        val paper80Button = view.findViewById<Button>(R.id.btn_paper_80)

        val devices = ArrayList<BluetoothPrinter.Device>()

        fun refreshPaperButtons() {
            val width = prefs.paperWidth
            paper58Button.text = if (width == 32) "✓ 58mm (32 karakter)" else "58mm (32 karakter)"
            paper80Button.text = if (width == 48) "✓ 80mm (48 karakter)" else "80mm (48 karakter)"
        }

        fun refreshDeviceList() {
            val labels = devices.map { device ->
                val mark = if (device.address == prefs.printerMac) " ✓ terpilih" else ""
                "${device.name} — ${device.address}$mark"
            }
            listView.adapter = ArrayAdapter(
                this, android.R.layout.simple_list_item_1, labels
            )
        }

        fun loadBonded() {
            if (!bluetoothPrinter.isSupported()) {
                status.text = "Perangkat ini tidak punya Bluetooth."
                return
            }
            if (!bluetoothPrinter.isEnabled()) {
                status.text = "Bluetooth belum dinyalakan — nyalakan dulu, lalu buka lagi halaman ini."
                return
            }
            if (!hasBluetoothPermissions()) {
                status.text = "Aplikasi butuh izin Bluetooth untuk melihat printer."
                pendingPrinterRefresh = { loadBonded() }
                requestPermissions(bluetoothPermissions(), REQUEST_BT)
                return
            }
            devices.clear()
            try {
                devices.addAll(bluetoothPrinter.bondedDevices())
            } catch (e: SecurityException) {
                status.text = "Izin Bluetooth belum diberikan — ketuk “Cari Printer” untuk meminta izin."
                refreshDeviceList()
                return
            }
            status.text = if (devices.isEmpty()) {
                "Belum ada printer yang dipasangkan. Ketuk “Cari Printer” untuk mencari."
            } else {
                "Ketuk nama printer untuk memilihnya."
            }
            refreshDeviceList()
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val device = devices.getOrNull(position) ?: return@setOnItemClickListener
            prefs.printerMac = device.address
            prefs.printerName = device.name
            status.text = "Printer dipilih: ${device.name}. Ketuk “Tes Cetak” untuk mencoba."
            refreshDeviceList()
        }

        scanButton.setOnClickListener {
            if (!hasBluetoothPermissions()) {
                pendingPrinterRefresh = { scanButton.performClick() }
                requestPermissions(bluetoothPermissions(), REQUEST_BT)
                return@setOnClickListener
            }
            if (!bluetoothPrinter.isEnabled()) {
                status.text = "Bluetooth belum dinyalakan — nyalakan dulu, lalu cari lagi."
                return@setOnClickListener
            }
            status.text = "Mencari printer di sekitar… (12 detik)"
            scanButton.isEnabled = false
            bluetoothPrinter.startDiscovery(
                onFound = { device ->
                    runOnUiThread {
                        if (devices.none { it.address == device.address }) {
                            devices.add(device)
                            refreshDeviceList()
                        }
                    }
                },
                onFinished = {
                    runOnUiThread {
                        scanButton.isEnabled = true
                        status.text = if (devices.isEmpty()) {
                            "Tidak ada printer Bluetooth ditemukan."
                        } else {
                            "Pencarian selesai — ketuk nama printer untuk memilihnya."
                        }
                    }
                }
            )
        }

        paper58Button.setOnClickListener {
            prefs.paperWidth = 32
            refreshPaperButtons()
            status.text = "Ukuran kertas: 58mm (32 karakter per baris)."
        }
        paper80Button.setOnClickListener {
            prefs.paperWidth = 48
            refreshPaperButtons()
            status.text = "Ukuran kertas: 80mm (48 karakter per baris)."
        }

        view.findViewById<Button>(R.id.btn_test).setOnClickListener {
            val mac = prefs.printerMac
            if (mac.isNullOrBlank()) {
                status.text = "Pilih dulu printernya dari daftar."
                return@setOnClickListener
            }
            status.text = "Mencetak tes…"
            val width = prefs.paperWidth
            val paper = if (width == 48) "80mm" else "58mm"
            val bytes = EscPos(width).apply {
                init()
                alignCenter()
                bold(true)
                textLine(prefs.companyName ?: "SaJa POS")
                bold(false)
                textLine("Tes Printer — kertas $paper")
                alignLeft()
                separator()
                textLine("Kalau tulisan ini tercetak dengan rapi,")
                textLine("printer sudah siap dipakai.")
                feed(2)
                cut()
            }.bytes()
            runBg(onError = { e ->
                status.text = "Tes cetak gagal: ${friendlyError(e)}"
            }) {
                bluetoothPrinter.print(mac, bytes)
                runOnUiThread { status.text = "Tes cetak berhasil." }
            }
        }

        view.findViewById<Button>(R.id.btn_done).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.COMPANY)
        }
        refreshPaperButtons()
        container.addView(view)
        loadBonded()
    }

    /** A product as shown in the cashier, with its searchable codes. */
    private data class ShopProduct(val product: CartProduct, val searchText: String)

    /** Prints on the calling (background) thread; null = success. */
    private fun tryPrint(mac: String, bytes: ByteArray): String? {
        return try {
            bluetoothPrinter.print(mac, bytes)
            null
        } catch (e: Exception) {
            e.message ?: "gagal mencetak"
        }
    }

    /** Reads an order back by uuid to get its reference (pos_reference). */
    private fun readOrderRef(
        client: OdooClient,
        db: String,
        uid: Int,
        password: String,
        uuid: String
    ): String? {
        val rows = client.searchRead(
            db, uid, password, "pos.order",
            listOf("name", "pos_reference", "state"),
            odooDomain(Triple("uuid", "=", uuid)), limit = 1
        )
        if (rows.length() == 0) return null
        val row = rows.getJSONObject(0)
        val ref = row.optString("pos_reference").ifEmpty { null }
            ?: row.optString("name")
        return ref.ifEmpty { null }
    }

    private fun showCashier() {
        titleView.text = "Kasir"
        val view = inflater.inflate(R.layout.screen_cashier, container, false)
        val status = view.findViewById<TextView>(R.id.status_text)
        val pendingText = view.findViewById<TextView>(R.id.pending_text)
        val retryButton = view.findViewById<Button>(R.id.btn_retry)
        val searchBox = view.findViewById<EditText>(R.id.search_box)
        val productListView = view.findViewById<ListView>(R.id.list_products)
        val cartListView = view.findViewById<ListView>(R.id.list_cart)
        val totalText = view.findViewById<TextView>(R.id.total_text)
        val methodSpinner = view.findViewById<Spinner>(R.id.method_spinner)
        val tenderedInput = view.findViewById<EditText>(R.id.tendered_input)
        val changeText = view.findViewById<TextView>(R.id.change_text)

        var shopProducts: List<ShopProduct> = emptyList()
        var filteredProducts: List<ShopProduct> = emptyList()
        var selectedMethod: PaymentMethod? = null

        fun refreshProductList() {
            val labels = filteredProducts.map { shop ->
                val p = shop.product
                "${p.name} — ${Money.formatRupiah(p.price)}"
            }
            productListView.adapter = ArrayAdapter(
                this, android.R.layout.simple_list_item_1, labels
            )
        }

        fun updateChangeText() {
            val method = selectedMethod
            if (method == null || !method.isCash) {
                changeText.text = "Kembalian: —"
                return
            }
            val tendered = Money.parseRupiah(tenderedInput.text.toString())
            changeText.text = if (tendered == null) {
                "Kembalian: —"
            } else {
                "Kembalian: ${Money.formatRupiah(Money.change(tendered, cart.total()))}"
            }
        }

        fun refreshCartView() {
            val labels = cart.lines().map { line ->
                "${Receipt.formatQty(line.qty)} x ${line.product.name} — " +
                    Money.formatRupiah(line.amount())
            }
            cartListView.adapter = ArrayAdapter(
                this, android.R.layout.simple_list_item_1, labels
            )
            totalText.text = "Total: ${Money.formatRupiah(cart.total())}"
            updateChangeText()
        }

        fun refreshPendingView() {
            val pending = PendingOrders.decode(prefs.pendingOrdersJson)
            if (pending.isEmpty()) {
                pendingText.text = ""
                retryButton.visibility = View.GONE
            } else {
                pendingText.text = "Menunggu kirim: ${pending.size} pesanan " +
                    "belum sampai ke Odoo (tidak ada internet / server error)."
                retryButton.visibility = View.VISIBLE
            }
        }

        fun applyFilter(query: String) {
            val q = query.trim().lowercase()
            filteredProducts = if (q.isEmpty()) {
                shopProducts
            } else {
                shopProducts.filter { shop ->
                    shop.product.name.lowercase().contains(q) ||
                        shop.searchText.lowercase().contains(q)
                }
            }
            refreshProductList()
        }

        fun loadData() {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            val configId = prefs.posConfigId
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank() || configId <= 0
            ) {
                status.text = "Sesi login / POS belum lengkap — silakan login ulang."
                showScreen(Routes.LOGIN)
                return
            }
            status.text = "Memuat produk dan sesi…"
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                // Open session for this POS config (never auto-open one).
                val sessions = client.searchRead(
                    db, uid, password, "pos.session",
                    listOf("id", "name"),
                    odooDomain(
                        Triple("config_id", "=", configId),
                        Triple("state", "=", "opened")
                    ), limit = 1
                )
                if (sessions.length() > 0) {
                    openSessionId = sessions.getJSONObject(0).getLong("id")
                    openSessionName = sessions.getJSONObject(0).optString("name")
                } else {
                    openSessionId = -1
                    openSessionName = null
                }
                // Saleable products for this POS.
                val productRows = client.searchRead(
                    db, uid, password, "product.product",
                    listOf("id", "name", "lst_price", "default_code", "barcode", "taxes_id", "uom_id"),
                    odooDomain(
                        Triple("sale_ok", "=", true),
                        Triple("available_in_pos", "=", true)
                    ), limit = 500
                )
                val loaded = ArrayList<ShopProduct>()
                for (i in 0 until productRows.length()) {
                    val row = productRows.getJSONObject(i)
                    val taxIds = ArrayList<Long>()
                    val taxArray = row.optJSONArray("taxes_id") ?: JSONArray()
                    for (k in 0 until taxArray.length()) taxIds.add(taxArray.getLong(k))
                    val uomId = row.optJSONArray("uom_id")?.optLong(0, 1L) ?: 1L
                    val code = row.optString("default_code")
                    val barcode = row.optString("barcode")
                    loaded.add(
                        ShopProduct(
                            CartProduct(
                                id = row.getLong("id"),
                                name = row.optString("name"),
                                price = row.optDouble("lst_price"),
                                taxIds = taxIds,
                                uomId = uomId
                            ),
                            searchText = listOf(code, barcode).filter { it.isNotEmpty() }
                                .joinToString(" ")
                        )
                    )
                }
                loaded.sortBy { it.product.name.lowercase() }
                // Payment methods of this POS config (cash / bank only).
                val configRows = client.searchRead(
                    db, uid, password, "pos.config",
                    listOf("payment_method_ids"),
                    odooDomain(Triple("id", "=", configId)), limit = 1
                )
                val methodIds = ArrayList<Long>()
                if (configRows.length() > 0) {
                    val ids = configRows.getJSONObject(0).optJSONArray("payment_method_ids")
                        ?: JSONArray()
                    for (i in 0 until ids.length()) methodIds.add(ids.getLong(i))
                }
                val methods = ArrayList<PaymentMethod>()
                if (methodIds.isNotEmpty()) {
                    val inDomain = JSONArray().apply {
                        put(JSONArray().apply {
                            put("id")
                            put("in")
                            put(JSONArray(methodIds))
                        })
                    }
                    val methodRows = client.searchRead(
                        db, uid, password, "pos.payment.method",
                        listOf("id", "name", "type", "is_cash_count"),
                        inDomain, limit = 20
                    )
                    for (i in 0 until methodRows.length()) {
                        val row = methodRows.getJSONObject(i)
                        if (row.optString("type") !in listOf("cash", "bank")) continue
                        methods.add(
                            PaymentMethod(
                                id = row.getLong("id"),
                                name = row.optString("name"),
                                isCash = row.optString("type") == "cash"
                            )
                        )
                    }
                }
                runOnUiThread {
                    shopProducts = loaded
                    paymentMethods = methods
                    applyFilter(searchBox.text.toString())
                    methodSpinner.adapter = ArrayAdapter(
                        this, android.R.layout.simple_spinner_item,
                        methods.map { it.name }
                    ).apply {
                        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                    }
                    selectedMethod = methods.firstOrNull()
                    status.text = if (openSessionId > 0) {
                        "Sesi: ${openSessionName ?: ""} — ${loaded.size} produk, " +
                            "${methods.size} metode bayar."
                    } else {
                        "Tidak ada sesi POS yang terbuka untuk ${prefs.posConfigName ?: "POS ini"}. " +
                            "Buka dulu sesinya di POS web Odoo, lalu ketuk Muat Ulang."
                    }
                    refreshCartView()
                    refreshPendingView()
                }
            }
        }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString() ?: "")
            }
        })

        productListView.setOnItemClickListener { _, _, position, _ ->
            val shop = filteredProducts.getOrNull(position) ?: return@setOnItemClickListener
            cart.add(shop.product)
            refreshCartView()
        }
        cartListView.setOnItemClickListener { _, _, position, _ ->
            val line = cart.lines().getOrNull(position) ?: return@setOnItemClickListener
            cart.increment(line.product.id)
            refreshCartView()
        }
        cartListView.setOnItemLongClickListener { _, _, position, _ ->
            val line = cart.lines().getOrNull(position) ?: return@setOnItemLongClickListener true
            cart.decrement(line.product.id)
            refreshCartView()
            true
        }

        methodSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?, view: View?, position: Int, id: Long
            ) {
                selectedMethod = paymentMethods.getOrNull(position)
                val cash = selectedMethod?.isCash == true
                tenderedInput.visibility = if (cash) View.VISIBLE else View.GONE
                updateChangeText()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        tenderedInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updateChangeText()
            }
        })

        view.findViewById<Button>(R.id.btn_pay).setOnClickListener {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) {
                status.text = "Sesi login tidak lengkap — silakan login ulang."
                return@setOnClickListener
            }
            if (cart.isEmpty()) {
                status.text = "Keranjang masih kosong — ketuk produk untuk menambah."
                return@setOnClickListener
            }
            if (openSessionId <= 0) {
                status.text = "Tidak ada sesi POS yang terbuka — buka dulu sesinya di POS web Odoo."
                return@setOnClickListener
            }
            val method = selectedMethod
            if (method == null) {
                status.text = "Tidak ada metode bayar untuk POS ini."
                return@setOnClickListener
            }
            val total = cart.total()
            val tendered: Double
            if (method.isCash) {
                val parsed = Money.parseRupiah(tenderedInput.text.toString())
                if (parsed == null) {
                    status.text = "Isi dulu uang yang diterima pembeli."
                    return@setOnClickListener
                }
                if (parsed < total) {
                    status.text = "Uang diterima (${Money.formatRupiah(parsed)}) " +
                        "kurang dari total (${Money.formatRupiah(total)})."
                    return@setOnClickListener
                }
                tendered = parsed
            } else {
                tendered = total
            }
            val change = Money.change(tendered, total)
            val pending = PendingOrder(
                uuid = PosOrderDict.newUuid(),
                sessionId = openSessionId,
                configId = prefs.posConfigId,
                companyId = prefs.companyId,
                userId = uid,
                total = total,
                tendered = tendered,
                change = change,
                methodId = method.id,
                methodName = method.name,
                isCash = method.isCash,
                dateOrder = PosOrderDict.nowUtc(),
                lines = cart.lines().map { line ->
                    PendingLine(
                        productId = line.product.id,
                        name = line.product.name,
                        qty = line.qty,
                        price = line.product.price,
                        taxIds = line.product.taxIds,
                        uomId = line.product.uomId
                    )
                },
                createdAt = System.currentTimeMillis()
            )
            status.text = "Mengirim pesanan ke Odoo…"
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                try {
                    client.syncOrders(
                        db, uid, password,
                        JSONArray().put(PosOrderDict.build(pending))
                    )
                } catch (e: OdooClient.OdooException) {
                    // The server answered and refused: do NOT queue, keep the cart.
                    runOnUiThread {
                        status.text = "Odoo menolak pesanan: ${e.message} " +
                            "Keranjang tetap tersimpan — perbaiki dan coba lagi."
                    }
                    return@runBg
                } catch (e: java.io.IOException) {
                    // Network down (or the answer was lost): queue it, retry
                    // later with the same uuid — Odoo dedups by uuid.
                    val queued = PendingOrders.decode(prefs.pendingOrdersJson) + pending
                    prefs.pendingOrdersJson = PendingOrders.encode(queued)
                    runOnUiThread {
                        cart.clear()
                        tenderedInput.setText("")
                        refreshCartView()
                        refreshPendingView()
                        status.text = "Tidak dapat terhubung ke Odoo — pesanan " +
                            "tersimpan di perangkat (menunggu kirim: ${queued.size}). " +
                            "Ketuk “Kirim Ulang” saat internet kembali."
                    }
                    return@runBg
                }
                val ref = readOrderRef(client, db, uid, password, pending.uuid)
                    ?: "?"
                val receiptBytes = Receipt.build(
                    pending, ref,
                    prefs.companyName ?: "Distro SaJa",
                    prefs.posConfigName ?: "POS",
                    prefs.paperWidth
                )
                lastReceipt = receiptBytes
                lastReceiptOrder = pending
                lastReceiptRef = ref
                val mac = prefs.printerMac
                val printError = if (mac.isNullOrBlank()) {
                    "printer belum dipilih (atur di Settings)"
                } else {
                    tryPrint(mac, receiptBytes)
                }
                runOnUiThread {
                    cart.clear()
                    tenderedInput.setText("")
                    refreshCartView()
                    val changeNote = if (method.isCash && change > 0) {
                        " Kembali ${Money.formatRupiah(change)}."
                    } else {
                        ""
                    }
                    status.text = "Berhasil! Order $ref — " +
                        "${Money.formatRupiah(total)} (${method.name}).$changeNote" +
                        if (printError == null) " Struk tercetak."
                        else " Struk GAGAL dicetak: $printError. Ketuk “Cetak Ulang Struk Terakhir”."
                }
            }
        }

        retryButton.setOnClickListener {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) {
                status.text = "Sesi login tidak lengkap — silakan login ulang."
                return@setOnClickListener
            }
            val queued = PendingOrders.decode(prefs.pendingOrdersJson)
            if (queued.isEmpty()) {
                status.text = "Tidak ada pesanan tertunda."
                return@setOnClickListener
            }
            status.text = "Mengirim ${queued.size} pesanan tertunda…"
            retryButton.isEnabled = false
            runBg(onError = { e ->
                retryButton.isEnabled = true
                status.text = friendlyError(e)
            }) {
                val client = OdooClient(url)
                val remaining = ArrayList<PendingOrder>()
                var sent = 0
                var lastError: String? = null
                for (order in queued) {
                    try {
                        client.syncOrders(
                            db, uid, password,
                            JSONArray().put(PosOrderDict.build(order))
                        )
                        sent++
                        val ref = readOrderRef(client, db, uid, password, order.uuid)
                        if (ref != null) {
                            lastReceiptOrder = order
                            lastReceiptRef = ref
                            lastReceipt = Receipt.build(
                                order, ref,
                                prefs.companyName ?: "Distro SaJa",
                                prefs.posConfigName ?: "POS",
                                prefs.paperWidth
                            )
                        }
                    } catch (e: Exception) {
                        remaining.add(order)
                        lastError = friendlyError(e)
                    }
                }
                prefs.pendingOrdersJson = PendingOrders.encode(remaining)
                runOnUiThread {
                    retryButton.isEnabled = true
                    refreshPendingView()
                    status.text = if (remaining.isEmpty()) {
                        "$sent pesanan terkirim ke Odoo." +
                            if (lastReceipt != null) " Struk terakhir bisa dicetak ulang." else ""
                    } else {
                        "$sent terkirim, ${remaining.size} masih gagal: ${lastError ?: ""}"
                    }
                    if (sent > 0 && lastReceipt != null) {
                        val mac = prefs.printerMac
                        if (!mac.isNullOrBlank()) {
                            runBg(onError = {}) {
                                val err = tryPrint(mac, lastReceipt!!)
                                if (err != null) {
                                    runOnUiThread {
                                        status.text = status.text.toString() +
                                            " Cetak struk gagal: $err."
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        view.findViewById<Button>(R.id.btn_reprint).setOnClickListener {
            val bytes = lastReceipt
            val mac = prefs.printerMac
            when {
                bytes == null -> status.text = "Belum ada struk untuk dicetak ulang."
                mac.isNullOrBlank() -> status.text = "Printer belum dipilih — atur di Setting Printer."
                else -> {
                    status.text = "Mencetak ulang struk…"
                    runBg(onError = { e ->
                        status.text = "Cetak ulang gagal: ${friendlyError(e)}"
                    }) {
                        val err = tryPrint(mac, bytes)
                        runOnUiThread {
                            status.text = if (err == null) {
                                "Struk tercetak ulang."
                            } else {
                                "Cetak ulang gagal: $err"
                            }
                        }
                    }
                }
            }
        }

        view.findViewById<Button>(R.id.btn_clear).setOnClickListener {
            cart.clear()
            tenderedInput.setText("")
            refreshCartView()
            status.text = "Keranjang dibersihkan."
        }

        view.findViewById<Button>(R.id.btn_attendance).setOnClickListener {
            showScreen(Routes.ATTENDANCE)
        }
        view.findViewById<Button>(R.id.btn_dashboard).setOnClickListener {
            showScreen(Routes.DASHBOARD)
        }
        view.findViewById<Button>(R.id.btn_settings).setOnClickListener {
            showScreen(Routes.SETTINGS)
        }
        refreshCartView()
        refreshPendingView()
        container.addView(view)
        loadData()
    }

    /**
     * Attendance (Absensi).
     *
     * Odoo models (standard, no custom logic in Odoo):
     * - hr.employee: the shopkeeper (employee record).
     * - hr.attendance: one record per check-in/check-out, fields
     *   employee_id, check_in, check_out.
     * The hr_attendance module is INSTALLED in production (6 Dec 2026).
     * Known employees at Distro SaJa: "Kasir Distro" (id 4) and "cukdus"
     * (id 1), both checked_out when the module was installed.
     * Employee identification on the device (employee selection vs PIN)
     * is still to be decided with the owner.
     */
    private fun showAttendance() {
        titleView.text = "Absensi"
        val view = inflater.inflate(R.layout.screen_attendance, container, false)
        view.findViewById<Button>(R.id.btn_check_in).setOnClickListener {
            // TODO: create hr.attendance with check_in for the employee.
        }
        view.findViewById<Button>(R.id.btn_check_out).setOnClickListener {
            // TODO: write check_out on today's open hr.attendance record.
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
    }

    /**
     * Daily revenue dashboard (Pendapatan Hari Ini).
     *
     * Odoo models read (no writes):
     * - pos.session: the current (open) POS session.
     * - pos.order: today's orders of that session.
     * - pos.payment: payments of those orders, grouped by payment method
     *   (Cash / Bank) for the breakdown, plus the grand total.
     */
    private fun showDashboard() {
        titleView.text = "Pendapatan Hari Ini"
        val view = inflater.inflate(R.layout.screen_dashboard, container, false)
        view.findViewById<TextView>(R.id.revenue_text).text =
            "Tunai: —\nBank: —\nTotal: —"
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
    }

    private fun showSettings() {
        titleView.text = "Settings"
        val view = inflater.inflate(R.layout.screen_settings, container, false)
        view.findViewById<Button>(R.id.btn_printer_settings).setOnClickListener {
            showScreen(Routes.PRINTER)
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
    }
}
