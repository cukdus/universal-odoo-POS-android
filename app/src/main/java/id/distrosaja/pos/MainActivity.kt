package id.distrosaja.pos

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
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
 * From v0.6.0 the company, POS config and printer are chosen ONCE:
 * on later opens the app goes straight to Login (the server URL is
 * remembered), and after a successful login straight to the Cashier
 * when setup is done — the password is the only thing asked again.
 * Settings can still change the company, the printer, the server
 * URL, or reset everything to first-run state.
 *
 * From v0.7.0 the returning login is a cashier PIN login, like the
 * Odoo web POS login page: pick an employee, type the PIN on a
 * numeric pad. The Odoo API calls still use the saved service
 * account behind the scenes; the PIN only identifies who is
 * operating the till. "Login dengan password" stays as a fallback
 * (PIN screen and Settings), and "Ganti Kasir" on the Cashier
 * screen switches cashier with one tap. The raw PIN is never
 * stored or logged — only its SHA-256 hash is cached, for offline
 * login (see PinLogin.kt).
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
    const val RECEIPT_DESIGN = "receipt_design"
    const val SESSION_ORDERS = "session_orders"
}

data class PosConfig(val id: Long, val name: String)
data class CompanyWithPos(val id: Long, val name: String, val configs: List<PosConfig>)

class MainActivity : Activity() {

    private lateinit var container: FrameLayout
    private lateinit var titleView: TextView
    private val inflater: LayoutInflater get() = LayoutInflater.from(this)

    private lateinit var prefs: Prefs
    private lateinit var secureStore: SecureStore
    private lateinit var bluetoothPrinter: BluetoothPrinter

    /** dp -> px, for views built in code (v0.14.0: chip heights,
     * variant-dialog chips, keypad keys). showPinLogin keeps its
     * own local dp() — this member covers every other screen. */
    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    /** Password for the current session (in memory only). */
    private var sessionPassword: String? = null

    /**
     * True when the user explicitly asked for the password login
     * (PIN screen / Settings fallback) — showLogin then shows the
     * password form even when PIN login would apply. Reset once used.
     */
    private var forcePasswordLogin: Boolean = false

    /**
     * True when the Pesanan page must open on the "Pesanan Web" tab
     * (v0.15.2): the bell sets this, then routes through
     * showScreen(Routes.SESSION_ORDERS) so the shared app header is
     * restored — showSessionOrders() consumes the flag as its
     * default argument and resets it. The hamburger "Pesanan" item
     * leaves it false (Kasir tab).
     */
    private var pendingSessionOrdersWebTab: Boolean = false

    /** Pre-built ESC * bit-image bytes of the company logo (v0.7.0); null when no logo file exists. */
    private var receiptLogoRaster: ByteArray? = null

    /** Customer details for the receipt's Customer block (v0.7.0). */
    private var selectedPartnerPhone: String = ""
    private var selectedPartnerAddress: String = ""
    private var selectedPartnerVat: String = ""

    /** Cashier state, kept while the app is open. */
    private val cart = Cart()
    // v0.15.0: the portrait sheet's expanded state survives rotation
    // (saved in onSaveInstanceState) — the cart itself is restored
    // the same way (KEY_SAVED_CART).
    private var cartSheetExpanded = false

    // v0.15.0: back first collapses the expanded portrait cart
    // sheet (set in showCashier, cleared in showScreen). Returning
    // true means "handled, do not finish the activity".
    private var cashierBackHandler: (() -> Boolean)? = null
    private var products: List<CartProduct> = emptyList()
    private var categories: List<PosCategory> = emptyList()
    private var selectedCategoryId: Long? = null
    /** Root category whose children the second bar shows (null = "Semua"). */
    private var selectedParentId: Long? = null
    private var selectedPartnerId: Long = -1
    private var selectedPartnerName: String = ""
    private var paymentMethods: List<PaymentMethod> = emptyList()
    private var openSessionId: Long = -1
    private var openSessionName: String? = null

    /** Last printed receipt, for the reprint button. */
    private var lastReceipt: ByteArray? = null
    private var lastReceiptOrder: PendingOrder? = null
    private var lastReceiptRef: String? = null

    /** Current screen route, for rotation restore (v0.10.0). */
    private var currentRoute: String = Routes.LOGIN

    /**
     * Cashier filter state, kept across rotation (v0.12.0, revisi
     * 1): the search text and the selected category are restored
     * in onCreate so a rotation does not reset the grid the
     * cashier is looking at. [currentSearchQuery] is updated by
     * the search box's TextWatcher; [pendingSearchQuery] holds
     * the restored value until showCashier puts it back.
     */
    private var currentSearchQuery: String = ""
    private var pendingSearchQuery: String? = null

    /** Last successfully loaded session orders, for the offline cache (v0.10.0, revisi 6). */
    private var cachedOrders: List<SessionOrder> = emptyList()

    /**
     * Web orders (sale.order) for the bell badge + Pesanan Web tab
     * (v0.11.0). Loaded best-effort with the cashier load and
     * refreshed when the Pesanan page opens; cached in
     * pos_cache.json so the bell works offline too.
     */
    private var webOrders: List<WebOrder> = emptyList()

    /** Last web-order load failure, if any (null = never attempted or last load OK). */
    private var webOrdersError: String? = null

    /** The bell badge view of the CURRENT cashier screen (null when another screen is shown). */
    private var bellBadgeView: TextView? = null

    /** Local data cache file (v0.10.0, revisi 6): filesDir/pos_cache.json. */
    private fun cacheFile(): File = File(filesDir, "pos_cache.json")

    /** Key for the in-memory shop data store (v0.12.0, revisi 1). */
    private fun shopDataKey(): String =
        "${prefs.serverUrl}|${prefs.database}|${prefs.posConfigId}"

    /**
     * Writes [data] to the cache file. Best-effort: a failed write
     * must never break the cashier.
     */
    private fun saveCacheData(data: CachedShopData) {
        try {
            FileOutputStream(cacheFile()).use {
                it.write(DataCache.encode(data).toByteArray(Charsets.UTF_8))
            }
        } catch (_: Exception) {
            // Ignore — the cache is a convenience, not a requirement.
        }
    }

    /** Reads the cache file, or null when missing/corrupt. */
    private fun readCacheData(): CachedShopData? {
        val file = cacheFile()
        if (!file.exists()) return null
        return try {
            DataCache.decode(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    /** Re-run after the Bluetooth permission dialog is answered. */
    private var pendingPrinterRefresh: (() -> Unit)? = null

    /**
     * Where the printer screen's Back button returns to: COMPANY
     * during first setup, CASHIER when opened from Settings
     * ("Ganti Printer").
     */
    private var printerReturnTo: String = Routes.COMPANY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        container = findViewById(R.id.container)
        titleView = findViewById(R.id.title)
        prefs = Prefs(this)
        secureStore = SecureStore(this)
        bluetoothPrinter = BluetoothPrinter(this)
        sessionPassword = secureStore.loadPassword()
        refreshHeaderLogo()

        // v0.10.0 (koreksi revisi 5): rotation recreates the
        // activity (configChanges no longer handles orientation),
        // so a rotation must NOT send a logged-in cashier back to
        // the PIN screen, and must NOT empty a half-filled cart.
        // `rotating` is a same-process flag (see onDestroy): it is
        // true only for a rotation recreate, never for a fresh
        // launch or a process restart — so a fresh launch still
        // asks for the PIN as before.
        val restoredRoute = if (rotating && savedInstanceState != null) {
            cart.restore(Cart.decode(savedInstanceState.getString(KEY_SAVED_CART, "")))
            // v0.15.0: restore the portrait sheet's expanded state too.
            cartSheetExpanded = savedInstanceState.getBoolean(KEY_SAVED_CART_SHEET_EXPANDED, false)
            selectedPartnerId = savedInstanceState.getLong(KEY_SAVED_PARTNER_ID, -1L)
            selectedPartnerName = savedInstanceState.getString(KEY_SAVED_PARTNER_NAME, "") ?: ""
            selectedPartnerPhone = savedInstanceState.getString(KEY_SAVED_PARTNER_PHONE, "") ?: ""
            selectedPartnerAddress = savedInstanceState.getString(KEY_SAVED_PARTNER_ADDRESS, "") ?: ""
            selectedPartnerVat = savedInstanceState.getString(KEY_SAVED_PARTNER_VAT, "") ?: ""
            // v0.12.0 (revisi 1): restore the grid filter too, so
            // a rotation does not reset the search / category.
            selectedCategoryId = savedInstanceState.getLong(KEY_SAVED_CATEGORY_ID, -1L)
                .let { if (it < 0) null else it }
            selectedParentId = savedInstanceState.getLong(KEY_SAVED_PARENT_ID, -1L)
                .let { if (it < 0) null else it }
            pendingSearchQuery = savedInstanceState.getString(KEY_SAVED_SEARCH, null)
            savedInstanceState.getString(KEY_SAVED_ROUTE, null)
        } else {
            null
        }
        rotating = false
        if (restoredRoute != null && restoredRoute != Routes.LOGIN &&
            restoredRoute != Routes.ONBOARDING
        ) {
            // The orders page needs the open session id, which is
            // only known after the cashier loads — a rotation there
            // returns to the cashier (one tap from the orders page).
            showScreen(
                if (restoredRoute == Routes.SESSION_ORDERS) Routes.CASHIER
                else restoredRoute
            )
            return
        }
        // v0.6.0: setup is asked once. When a server URL is saved the
        // app always opens on Login; Login routes on to the Cashier
        // when setup is done (see LaunchRoute).
        when (LaunchRoute.resolve(prefs.serverUrl)) {
            LaunchTarget.ONBOARDING -> showScreen(Routes.ONBOARDING)
            else -> showScreen(Routes.LOGIN)
        }
    }

    // v0.15.0: the back button first collapses the expanded
    // portrait cart sheet (or closes the landscape floating cart
    // window); only when nothing handles it does the activity
    // finish (as before). This is a plain android.app.Activity
    // with no androidx dependency, so onBackPressed() is
    // overridden directly instead of using a dispatcher.
    // @Deprecated on the override itself is what the compiler asks
    // for here (an override of a deprecated member must itself be
    // marked deprecated or suppressed); the framework still calls
    // it, nothing in our code calls it directly.
    @Deprecated("Back handling lives in cashierBackHandler; this override only dispatches to it.")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (cashierBackHandler?.invoke() == true) return
        super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_SAVED_CART, cart.encode())
        // v0.15.0: the portrait sheet's expanded state.
        outState.putBoolean(KEY_SAVED_CART_SHEET_EXPANDED, cartSheetExpanded)
        outState.putString(KEY_SAVED_ROUTE, currentRoute)
        outState.putLong(KEY_SAVED_PARTNER_ID, selectedPartnerId)
        outState.putString(KEY_SAVED_PARTNER_NAME, selectedPartnerName)
        outState.putString(KEY_SAVED_PARTNER_PHONE, selectedPartnerPhone)
        outState.putString(KEY_SAVED_PARTNER_ADDRESS, selectedPartnerAddress)
        outState.putString(KEY_SAVED_PARTNER_VAT, selectedPartnerVat)
        // v0.12.0 (revisi 1): the grid filter survives rotation.
        outState.putLong(KEY_SAVED_CATEGORY_ID, selectedCategoryId ?: -1L)
        outState.putLong(KEY_SAVED_PARENT_ID, selectedParentId ?: -1L)
        outState.putString(KEY_SAVED_SEARCH, currentSearchQuery)
    }

    override fun onDestroy() {
        if (isChangingConfigurations) rotating = true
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
        private const val REQUEST_PICK_LOGO = 1002

        /**
         * True while the activity is being recreated for a rotation
         * (v0.10.0, koreksi revisi 5). Set in onDestroy only when
         * isChangingConfigurations; a companion-object flag lives
         * only in this process, so a process restart never restores
         * a logged-in route — a fresh launch still asks for the PIN.
         */
        var rotating = false

        /** Instance-state keys for the rotation restore (v0.10.0). */
        private const val KEY_SAVED_CART = "saved_cart_json"
        // v0.15.0: the portrait cart sheet's expanded state.
        private const val KEY_SAVED_CART_SHEET_EXPANDED = "cart_sheet_expanded"
        private const val KEY_SAVED_ROUTE = "saved_route"
        private const val KEY_SAVED_PARTNER_ID = "saved_partner_id"
        private const val KEY_SAVED_PARTNER_NAME = "saved_partner_name"
        private const val KEY_SAVED_PARTNER_PHONE = "saved_partner_phone"
        private const val KEY_SAVED_PARTNER_ADDRESS = "saved_partner_address"
        private const val KEY_SAVED_PARTNER_VAT = "saved_partner_vat"
        /** Grid filter keys (v0.12.0, revisi 1). */
        private const val KEY_SAVED_CATEGORY_ID = "saved_category_id"
        private const val KEY_SAVED_PARENT_ID = "saved_parent_id"
        private const val KEY_SAVED_SEARCH = "saved_search_query"

        /** Launcher icon choices (see AndroidManifest aliases). */
        const val ICON_DEFAULT = "default"
        const val ICON_CART = "cart"
        const val ICON_STORE = "store"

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
        currentRoute = route
        bluetoothPrinter.stopDiscovery()
        pendingPrinterRefresh = null
        // v0.12.0 (revisi 5): on the cashier screen the activity
        // header (logo + title) is hidden — the logo + session
        // text + bell + ☰ menu sit on ONE line inside the cashier
        // layout, so the product column is full height and not
        // split by a menu row. v0.15.2 (owner photo 5): the LOGIN
        // screens hide it too — no "Login Kasir" bar above the big
        // SAJA logo. Every other screen keeps the header.
        findViewById<View>(R.id.app_header)?.visibility =
            if (route == Routes.CASHIER || route == Routes.LOGIN) View.GONE else View.VISIBLE
        // The bell badge belongs to the cashier screen being left.
        bellBadgeView = null
        // v0.15.0: the cashier's back handler (collapse the sheet)
        // belongs to the cashier screen being left, too.
        cashierBackHandler = null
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
            Routes.RECEIPT_DESIGN -> showReceiptDesign()
            Routes.SESSION_ORDERS -> showSessionOrders()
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
            val oldUrl = prefs.serverUrl
            if (oldUrl != null && oldUrl != url) {
                // Server changed: the saved login, company, POS and
                // printer belong to the old server — forget them.
                prefs.clearLogin()
                prefs.clearCompanyAndConfig()
                prefs.database = null
                prefs.username = null
                prefs.cashierName = null
                sessionPassword = null
            }
            prefs.serverUrl = url
            showScreen(Routes.LOGIN)
        }
        container.addView(view)
    }

    private fun showLogin() {
        // v0.7.0: returning opens with saved service credentials
        // and completed setup go to the cashier PIN login instead
        // of the password form — unless the owner explicitly asked
        // for the password login (PIN screen / Settings fallback).
        if (!forcePasswordLogin) {
            val hasSavedCredentials = !prefs.database.isNullOrBlank() &&
                !prefs.username.isNullOrBlank() && sessionPassword != null
            val setupDone = LaunchRoute.effectiveOnboardingDone(
                prefs.onboardingDone, prefs.companyId, prefs.posConfigId
            )
            if (PinLogin.resolveLoginMode(hasSavedCredentials, setupDone) == LoginMode.PIN) {
                showPinLogin()
                return
            }
        }
        forcePasswordLogin = false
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
                    if (uid == null) {
                        loginButton.isEnabled = true
                        status.text = "Login gagal — periksa nama database, username, dan password."
                    } else {
                        prefs.database = db
                        prefs.username = login
                        prefs.uid = uid
                        prefs.cashierEmployeeId = -1
                        sessionPassword = password
                        secureStore.savePassword(password)
                        // Fetch the user's display name for the receipt
                        // ("Kasir: <name>"), then route: straight to the
                        // Cashier when first setup is done, otherwise
                        // to company/POS selection. A failed name lookup
                        // must not block login — the receipt simply
                        // omits the cashier line.
                        status.text = "Login berhasil — memuat…"
                        runBg(onError = { _ -> routeAfterLogin() }) {
                            val name = try {
                                val rows = OdooClient(url).searchRead(
                                    db, uid, password, "res.users",
                                    listOf("name"),
                                    odooDomain(Triple("id", "=", uid)),
                                    limit = 1
                                )
                                if (rows.length() > 0) rows.getJSONObject(0).optOdooString("name") else ""
                            } catch (_: Exception) {
                                ""
                            }
                            if (name.isNotEmpty()) prefs.cashierName = name
                            runOnUiThread { routeAfterLogin() }
                        }
                    }
                }
            }
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.ONBOARDING)
        }
        container.addView(view)
    }

    /**
     * Cashier PIN login (v0.7.0), like the Odoo web POS login page:
     * pick an employee, type the PIN on the numeric pad.
     *
     * The Odoo API calls still use the saved service account
     * (Kasir Distro user) behind the scenes; the PIN only says WHO
     * is operating the till. Online, the employee `pin` values are
     * read into memory, hashed immediately (PinLogin.pinHash), and
     * only the hashes are kept — the raw PIN is never logged,
     * stored, or written to a file. Offline, the cached hashes are
     * used; a cashier with no cached hash needs a connection.
     * Employees without a PIN are shown with "Belum ada PIN" and
     * cannot log in with a PIN. A wrong PIN clears the field and
     * can be retried (no lockout, like the web POS).
     */
    private fun showPinLogin() {
        titleView.text = "Login Kasir"
        val view = inflater.inflate(R.layout.screen_pin_login, container, false)
        // v0.9.0: cashiers in a DROPDOWN (Spinner) instead of a
        // ListView — the design uses a dropdown because many
        // cashiers may work each day.
        val spinner = view.findViewById<Spinner>(R.id.cashier_spinner)
        val pinField = view.findViewById<android.widget.EditText>(R.id.pin_field)
        val pad = view.findViewById<android.widget.GridLayout>(R.id.pin_pad)
        val status = view.findViewById<TextView>(R.id.status_text)
        val enterButton = view.findViewById<Button>(R.id.btn_pin_enter)

        // v0.13.0 (Figma single-box PIN): the PIN is shown in ONE
        // field (numberPassword — digits masked as "•", spaced by
        // letterSpacing like Figma's "• • • •"). The field is
        // display-only; the numeric pad below is the only input.
        // The old per-digit boxes (pin_boxes, v0.10.0) are gone.
        // v0.15.1 (owner photo): the HINT must NOT inherit the
        // field's 0.35 letter spacing — it rendered as
        // "M a s u k k a n P I N". Only the masked dots are spaced,
        // so the hint gets an explicit ZeroLetterSpacingSpan (there
        // is no framework LetterSpacingSpan; this MetricAffectingSpan
        // resets TextPaint.letterSpacing to 0 for the hint only).
        val pinHintText = pinField.hint?.toString().orEmpty()
        if (pinHintText.isNotEmpty()) {
            pinField.hint = SpannableString(pinHintText).apply {
                setSpan(ZeroLetterSpacingSpan(), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

        var cashiers: List<PinCashier> = emptyList()
        // employeeId -> SHA-1 hash of the PIN (from load_data), in
        // memory only. The hash algorithm is kept per employee so
        // legacy v0.7.0 SHA-256 caches still verify offline.
        var pinHashes: Map<Long, String> = emptyMap()
        var pinAlgos: Map<Long, String> = emptyMap()
        var selected: PinCashier? = null
        var selectedPosition = 0
        val enteredPin = StringBuilder()
        var offlineMode = false

        fun refreshPinField() {
            // The field holds the raw digits; its numberPassword
            // transformation masks them as "•". The raw PIN lives
            // only in enteredPin (memory) and is never logged.
            pinField.setText(enteredPin.toString())
            enterButton.isEnabled = PinLogin.canSubmitPin(enteredPin.toString(), selected != null)
        }

        // Dropdown selection: PinLogin.chooseCashier is the pure
        // state machine (see LogicTests); the listener only wires
        // it to the Spinner. A cashier without a PIN cannot be
        // chosen — the spinner reverts to the previous position.
        val cashierSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?, view: View?, position: Int, id: Long
            ) {
                if (position == selectedPosition) return
                val cashier = cashiers.getOrNull(position - 1)
                if (position > 0 && cashier != null && !cashier.hasPin) {
                    val choice = PinLogin.chooseCashier(
                        cashiers, position, selected, prefs.cashierEmployeeId
                    )
                    status.text = choice.status
                    spinner.setSelection(selectedPosition)
                    return
                }
                val choice = PinLogin.chooseCashier(
                    cashiers, position, selected, prefs.cashierEmployeeId
                )
                selected = choice.selected
                selectedPosition = position
                // Keep the dropdown check mark in sync (the adapter
                // draws the blue ✓ on the selected row).
                (spinner.adapter as? CashierSpinnerAdapter)?.selectedPosition = position
                enteredPin.clear()
                refreshPinField()
                if (choice.status.isNotEmpty()) status.text = choice.status
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        var spinnerListenerAttached = false

        fun renderCashiers() {
            val previousId = selected?.employeeId
            // v0.14.0 (Figma dropdown): avatar + name + role rows
            // instead of the plain-text spinner items.
            val adapter = CashierSpinnerAdapter(
                this, cashiers, prefs.cashierEmployeeId
            )
            spinner.adapter = adapter
            val restore = cashiers.indexOfFirst { it.employeeId == previousId }
            selectedPosition = if (restore >= 0) restore + 1 else 0
            adapter.selectedPosition = selectedPosition
            spinner.setSelection(selectedPosition, false)
            // Attach the listener only after the first render, so
            // the initial adapter/selection never fires as a choice.
            if (!spinnerListenerAttached) {
                spinner.onItemSelectedListener = cashierSelectedListener
                spinnerListenerAttached = true
            }
        }

        fun verifyAndEnter() {
            val cashier = selected ?: return
            val pin = enteredPin.toString()
            if (pin.isEmpty()) return
            val expected = pinHashes[cashier.employeeId]
            if (expected.isNullOrEmpty()) {
                status.text = "Kasir ini belum punya PIN — atur PIN-nya di Odoo (Employees)."
                enteredPin.clear()
                refreshPinField()
                return
            }
            if (PinLogin.verifyPin(pin, cashier.employeeId, expected, pinAlgos[cashier.employeeId] ?: "sha1")) {
                prefs.cashierName = cashier.name
                prefs.cashierEmployeeId = cashier.employeeId
                enteredPin.clear()
                val mode = if (offlineMode) " (offline)" else ""
                status.text = "Selamat datang, ${cashier.name}$mode."
                routeAfterLogin()
            } else {
                status.text = "PIN salah — coba lagi."
                enteredPin.clear()
                refreshPinField()
            }
        }

        fun load() {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank()
            ) {
                status.text = "Sesi login tidak lengkap — silakan login dengan password."
                return
            }
            status.text = "Memuat daftar kasir…"
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                val configId = prefs.posConfigId
                try {
                    // v0.7.1: cashiers come from pos.session.load_data
                    // (see loadPosEmployees) — the way the web POS
                    // loads them. A direct hr.employee read fails
                    // for the service account (AccessError), which is
                    // why v0.7.0 showed an empty list + bare pad.
                    if (configId <= 0) {
                        runOnUiThread {
                            status.text = "Unit bisnis belum dipilih — " +
                                "login dengan password dulu, lalu pilih unit bisnis."
                        }
                        return@runBg
                    }
                    val loaded = loadPosEmployees(client, db, uid, password, configId)
                    if (loaded == null) {
                        // No open POS session: load_data needs one.
                        val cached = PinLogin.decodeCache(prefs.pinCacheJson)
                        runOnUiThread {
                            if (cached.isEmpty()) {
                                status.text = "Belum ada sesi POS yang terbuka, jadi daftar " +
                                    "kasir tidak bisa dimuat. Buka dulu sesinya di POS web " +
                                    "Odoo, lalu ketuk “Coba Lagi” — atau login dengan password."
                            } else {
                                offlineMode = true
                                cashiers = cached.map {
                                    PinCashier(it.employeeId, it.name, it.jobTitle, it.hasPin)
                                }
                                pinHashes = cached
                                    .filter { it.hasPin && it.pinHash.isNotEmpty() }
                                    .associate { it.employeeId to it.pinHash }
                                pinAlgos = cached.associate { it.employeeId to it.hashAlgo }
                                status.text = "Belum ada sesi POS yang terbuka — memakai " +
                                    "daftar kasir tersimpan. Buka sesinya di POS web Odoo, " +
                                    "lalu ketuk “Coba Lagi”."
                                renderCashiers()
                            }
                        }
                        return@runBg
                    }
                    // Cache hashes only — the raw PIN never leaves memory.
                    val cache = loaded.employees.map {
                        PinCacheEntry(
                            it.employeeId, it.name, it.jobTitle, it.hasPin,
                            loaded.pinHashes[it.employeeId] ?: "", "sha1"
                        )
                    }
                    prefs.pinCacheJson = PinLogin.encodeCache(cache)
                    runOnUiThread {
                        cashiers = loaded.employees
                        pinHashes = loaded.pinHashes
                        pinAlgos = loaded.pinHashes.keys.associateWith { "sha1" }
                        offlineMode = false
                        status.text = when {
                            loaded.employees.isEmpty() -> "Tidak ada kasir yang bisa dimuat " +
                                "dari sesi POS ini. Periksa hak akses / koneksi, atau " +
                                "login dengan password."
                            loaded.employees.none { it.hasPin } -> "Daftar kasir dimuat, tapi tidak ada yang punya PIN — atur PIN di Odoo (Employees), atau login dengan password."
                            else -> "Pilih kasir dari dropdown, lalu masukkan PIN."
                        }
                        renderCashiers()
                    }
                } catch (e: OdooClient.OdooException) {
                    // The server answered but refused: say so clearly
                    // instead of pretending to be offline.
                    runOnUiThread {
                        status.text = "Tidak bisa memuat daftar kasir dari Odoo: ${e.message} " +
                            "Coba “Coba Lagi” atau “Login dengan password”."
                    }
                } catch (e: java.io.IOException) {
                    // Network down: fall back to the cached cashiers + hashes.
                    val cached = PinLogin.decodeCache(prefs.pinCacheJson)
                    runOnUiThread {
                        if (cached.isEmpty()) {
                            status.text = "Tidak ada internet dan belum ada kasir tersimpan — " +
                                "login kasir butuh internet untuk pertama kali. " +
                                "Coba “Login dengan password”."
                        } else {
                            offlineMode = true
                            cashiers = cached.map {
                                PinCashier(it.employeeId, it.name, it.jobTitle, it.hasPin)
                            }
                            pinHashes = cached
                                .filter { it.hasPin && it.pinHash.isNotEmpty() }
                                .associate { it.employeeId to it.pinHash }
                            pinAlgos = cached.associate { it.employeeId to it.hashAlgo }
                            status.text = "Offline — memakai daftar kasir tersimpan."
                            renderCashiers()
                        }
                    }
                }
            }
        }

        // Numeric pad: 1-9, C, 0, backspace.
        // v0.10.0 (revisi 7): the keys are sized in dp and shrink in
        // landscape (48dp tall) so the pad fits a short landscape
        // screen; portrait keeps the roomy keys. The old code used
        // raw pixels (160x120), which made the pad far too tall on
        // dense screens — part of why "Masuk" was cut off.
        // v0.14.0 (Figma keypad keys): tablet portrait 160x72
        // label 28sp, phone portrait 96x64 label 24sp, landscape
        // 110x52 label 22sp (tablet landscape uses the landscape
        // size — its keypad column is narrower than portrait's).
        val isLandscape =
            resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val isTablet = resources.configuration.smallestScreenWidthDp >= 600
        val (keyWidth, keyHeight, keyTextSize) = when {
            isLandscape -> Triple(dp(110), dp(52), 22f)
            isTablet -> Triple(dp(160), dp(72), 28f)
            else -> Triple(dp(96), dp(64), 24f)
        }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "⌫")
        for (key in keys) {
            // v0.14.1: the delete key is an ImageButton with the
            // ic_backspace vector (not the "⌫" text glyph); the
            // other keys stay text Buttons. Same size, same
            // background, same click handling.
            val button: View = if (key == "⌫") {
                ImageButton(this).apply {
                    setImageResource(R.drawable.ic_backspace)
                    setColorFilter(resources.getColor(R.color.pos_text_primary, theme))
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(16), dp(16), dp(16), dp(16))
                    setBackgroundResource(R.drawable.key_bg)
                }
            } else {
                Button(this).apply {
                    text = key
                    textSize = keyTextSize
                    setBackgroundResource(R.drawable.key_bg)
                }
            }
            button.setOnClickListener {
                when (key) {
                    "C" -> enteredPin.clear()
                    "⌫" -> {
                        val shortened = PinLogin.backspacePin(enteredPin.toString())
                        enteredPin.clear()
                        enteredPin.append(shortened)
                    }
                    else -> {
                        val extended = PinLogin.appendPinDigit(enteredPin.toString(), key[0])
                        enteredPin.clear()
                        enteredPin.append(extended)
                    }
                }
                refreshPinField()
            }
            val params = android.widget.GridLayout.LayoutParams().apply {
                width = keyWidth
                height = keyHeight
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            button.layoutParams = params
            pad.addView(button)
        }

        enterButton.setOnClickListener { verifyAndEnter() }
        // v0.7.1: retry the cashier load (e.g. after opening the POS
        // session in web Odoo, or after a transient failure) — the
        // screen must never strand the user on a bare pad.
        // v0.14.2 hotfix: these three are blue TEXT LINKS (TextView) in
        // screen_pin_login since v0.14.0 (Figma), not Buttons — casting
        // them to Button crashed every cold start (ClassCastException
        // in showPinLogin). setOnClickListener works on any View.
        view.findViewById<TextView>(R.id.btn_pin_retry).setOnClickListener {
            selected = null
            selectedPosition = 0
            enteredPin.clear()
            refreshPinField()
            load()
        }
        view.findViewById<TextView>(R.id.btn_password_login).setOnClickListener {
            forcePasswordLogin = true
            showScreen(Routes.LOGIN)
        }
        view.findViewById<TextView>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.ONBOARDING)
        }
        container.addView(view)
        refreshPinField()
        load()
    }

    /**
     * Where a successful login leads (v0.6.0): straight to the
     * Cashier when first setup is done (flag set, or migrated from
     * a saved company + POS config), otherwise to company/POS
     * selection. The migration writes the flag so later opens take
     * the same shortcut.
     */
    private fun routeAfterLogin() {
        if (LaunchRoute.effectiveOnboardingDone(
                prefs.onboardingDone, prefs.companyId, prefs.posConfigId
            )
        ) {
            prefs.onboardingDone = true
        }
        when (LaunchRoute.afterLogin(prefs.onboardingDone, prefs.companyId, prefs.posConfigId)) {
            LaunchTarget.CASHIER -> showScreen(Routes.CASHIER)
            else -> showScreen(Routes.COMPANY)
        }
    }

    // ---- App icon (v0.6.0) ----
    //
    // The launcher icon is one of three built-in choices (receipt /
    // cart / store), switched with activity-aliases declared in
    // AndroidManifest.xml. A custom image picked from the gallery
    // CANNOT become the launcher icon — Android does not allow
    // swapping it to an arbitrary bitmap at runtime — so it becomes
    // the in-app header logo instead, and the user can add a
    // home-screen shortcut with that image (ShortcutManager pinned
    // shortcut). The Settings screen says this in one line.

    private fun customLogoFile(): File = File(filesDir, "custom_logo.png")

    /** Which launcher-icon alias is currently enabled. */
    private fun currentIconAlias(): String {
        val pm = packageManager
        val cart = ComponentName(packageName, "id.distrosaja.pos.LauncherCart")
        if (pm.getComponentEnabledSetting(cart) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        ) return ICON_CART
        val store = ComponentName(packageName, "id.distrosaja.pos.LauncherStore")
        if (pm.getComponentEnabledSetting(store) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        ) return ICON_STORE
        return ICON_DEFAULT
    }

    /** Header logo: the custom image when set, else the current launcher icon. */
    private fun refreshHeaderLogo() {
        val logoView = findViewById<ImageView>(R.id.app_logo) ?: return
        setLogoImage(logoView)
    }

    /**
     * Puts the app logo (custom image when set, else the current
     * launcher icon) into any ImageView — the activity header
     * (refreshHeaderLogo) and the cashier header row (v0.12.0,
     * revisi 5, which sits on one line with the session text).
     */
    private fun setLogoImage(logoView: ImageView) {
        val customFile = customLogoFile()
        if (prefs.customLogo && customFile.exists()) {
            val bitmap = BitmapFactory.decodeFile(customFile.absolutePath)
            if (bitmap != null) {
                logoView.setImageBitmap(bitmap)
                return
            }
        }
        logoView.setImageResource(
            when (currentIconAlias()) {
                ICON_CART -> R.mipmap.ic_launcher_cart
                ICON_STORE -> R.mipmap.ic_launcher_store
                else -> R.mipmap.ic_launcher
            }
        )
    }

    /** Enables one launcher component and disables the other two. */
    private fun switchLauncherIcon(alias: String) {
        val pm = packageManager
        val components = mapOf(
            ComponentName(packageName, "id.distrosaja.pos.MainActivity") to (alias == ICON_DEFAULT),
            ComponentName(packageName, "id.distrosaja.pos.LauncherCart") to (alias == ICON_CART),
            ComponentName(packageName, "id.distrosaja.pos.LauncherStore") to (alias == ICON_STORE)
        )
        for ((component, enabled) in components) {
            pm.setComponentEnabledSetting(
                component,
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        refreshHeaderLogo()
        Toast.makeText(
            this,
            "Ikon diubah. Bila ikon di layar utama belum berubah, tutup aplikasi lalu buka lagi.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun showIconDialog() {
        val items = ArrayList<String>()
        items.add("Struk (hijau) — bawaan")
        items.add("Keranjang (biru)")
        items.add("Toko (oranye)")
        items.add("Gambar sendiri…")
        if (prefs.customLogo) items.add("Hapus gambar sendiri")
        val current = when (currentIconAlias()) {
            ICON_CART -> 1
            ICON_STORE -> 2
            else -> 0
        }
        AlertDialog.Builder(this)
            .setTitle("Ubah Ikon Aplikasi")
            .setSingleChoiceItems(items.toTypedArray(), current) { dialog, which ->
                when (which) {
                    0 -> switchLauncherIcon(ICON_DEFAULT)
                    1 -> switchLauncherIcon(ICON_CART)
                    2 -> switchLauncherIcon(ICON_STORE)
                    3 -> pickCustomLogo()
                    4 -> removeCustomLogo()
                }
                dialog.dismiss()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun pickCustomLogo() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(
            Intent.createChooser(intent, "Pilih gambar logo"),
            REQUEST_PICK_LOGO
        )
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_LOGO && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            saveCustomLogo(uri)
        }
    }

    private fun saveCustomLogo(uri: android.net.Uri) {
        try {
            val input = contentResolver.openInputStream(uri) ?: return
            val bitmap = BitmapFactory.decodeStream(input)
            input.close()
            if (bitmap == null) {
                Toast.makeText(this, "Gambar tidak bisa dibaca.", Toast.LENGTH_LONG).show()
                return
            }
            val scaled = if (bitmap.width > 512 || bitmap.height > 512) {
                val scale = 512f / maxOf(bitmap.width, bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).toInt(),
                    (bitmap.height * scale).toInt(),
                    true
                )
            } else {
                bitmap
            }
            FileOutputStream(customLogoFile()).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            prefs.customLogo = true
            refreshHeaderLogo()
            AlertDialog.Builder(this)
                .setTitle("Gambar sendiri disimpan")
                .setMessage(
                    "Gambar ini sekarang jadi logo di dalam aplikasi. " +
                        "Ikon launcher tidak bisa diganti ke gambar sendiri " +
                        "oleh Android — mau dibuatkan shortcut layar utama " +
                        "dengan gambar ini?"
                )
                .setPositiveButton("Buat Shortcut") { _, _ -> createPinnedShortcut(scaled) }
                .setNegativeButton("Tidak", null)
                .show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal menyimpan gambar: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun removeCustomLogo() {
        customLogoFile().delete()
        prefs.customLogo = false
        refreshHeaderLogo()
        Toast.makeText(this, "Gambar sendiri dihapus — logo kembali ke bawaan.", Toast.LENGTH_LONG).show()
    }

    /** Home-screen shortcut with the custom image (needs user confirmation). */
    private fun createPinnedShortcut(bitmap: Bitmap) {
        val sm = getSystemService(ShortcutManager::class.java)
        if (sm == null || !sm.isRequestPinShortcutSupported) {
            Toast.makeText(this, "Launcher ini tidak mendukung shortcut khusus.", Toast.LENGTH_LONG).show()
            return
        }
        val info = ShortcutInfo.Builder(this, "saja-pos-custom")
            .setShortLabel("SaJa POS")
            .setIcon(Icon.createWithBitmap(bitmap))
            .setIntent(
                Intent(this, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                }
            )
            .build()
        sm.requestPinShortcut(info, null)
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
                        PosConfig(row.getLong("id"), row.optOdooString("name"))
                    )
                }
                val loaded = mutableListOf<CompanyWithPos>()
                for (i in 0 until companyRows.length()) {
                    val row = companyRows.getJSONObject(i)
                    val id = row.getLong("id")
                    val configs = byCompany[id] ?: continue
                    if (configs.isNotEmpty()) {
                        loaded.add(CompanyWithPos(id, row.optOdooString("name"), configs))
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
                printerReturnTo = Routes.COMPANY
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
            // First setup is now complete: company, POS and printer
            // are remembered, so later opens skip these screens.
            prefs.onboardingDone = true
            showScreen(Routes.CASHIER)
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(printerReturnTo)
        }
        refreshPaperButtons()
        container.addView(view)
        loadBonded()
    }

    /** Prints on the calling (background) thread; null = success. */
    private fun tryPrint(mac: String, bytes: ByteArray): String? {
        return try {
            bluetoothPrinter.print(mac, bytes)
            null
        } catch (e: Exception) {
            e.message ?: "gagal mencetak"
        }
    }

    /**
     * Loads cashiers the way the web POS does (v0.7.1):
     * `pos.session.load_data(['hr.employee'])` on the currently open
     * session. A direct hr.employee read FAILS for the cashier
     * service account (no HR Officer group — AccessError, "fields
     * 'pin' not available for employee public profiles"), which is
     * why v0.7.0 showed an empty cashier list. load_data bypasses
     * that (pos_hr `_load_pos_data_read`) and returns the employees
     * with `_pin` as a SHA-1 hex hash and `_role` (cashier/manager).
     * Returns null when there is no open POS session — PIN login
     * then cannot load cashiers and must use the cached list.
     * Note: on an AccessError for a model, load_data answers with
     * an empty list for that model instead of raising, so an empty
     * result is a valid (if useless) answer, not a crash.
     */
    private fun loadPosEmployees(
        client: OdooClient,
        db: String,
        uid: Int,
        password: String,
        configId: Long
    ): LoadDataCashiers? {
        val sessions = client.searchRead(
            db, uid, password, "pos.session",
            listOf("id"),
            odooDomain(
                Triple("config_id", "=", configId),
                Triple("state", "=", "opened")
            ), limit = 1
        )
        if (sessions.length() == 0) return null
        val sessionId = sessions.getJSONObject(0).getLong("id")
        val args = JSONArray().apply {
            put(JSONArray().put(sessionId))
            put(JSONArray().put("hr.employee"))
        }
        val response = client.executeKw(
            db, uid, password, "pos.session", "load_data", args
        )
        val obj = response as? JSONObject ?: return LoadDataCashiers(emptyList(), emptyMap())
        return PinLogin.parseLoadDataResponse(obj)
    }

    /**
     * Reads an order back by uuid to get its reference
     * (pos_reference) AND its ticket-validation URL for the receipt
     * QR block (v0.7.1): `{base}/pos/ticket/validate?access_token=…`.
     * The URL is what the web POS receipt QR encodes (designer
     * qr_source "portal"); pos.order.access_url itself is "#" and
     * is useless. Returns (reference, ticketUrl); the URL is null
     * when the token could not be read, and then the QR block is
     * skipped rather than faked.
     */
    private fun readOrderRef(
        client: OdooClient,
        db: String,
        uid: Int,
        password: String,
        uuid: String
    ): Pair<String?, String?> {
        val rows = client.searchRead(
            db, uid, password, "pos.order",
            listOf("name", "pos_reference", "state", "access_token"),
            odooDomain(Triple("uuid", "=", uuid)), limit = 1
        )
        if (rows.length() == 0) return Pair(null, null)
        val row = rows.getJSONObject(0)
        val ref = row.optOdooString("pos_reference").ifEmpty { null }
            ?: row.optOdooString("name")
        val token = row.optOdooString("access_token").takeIf { it.isNotEmpty() }
        val base = (prefs.serverUrl ?: "").trimEnd('/')
        val ticketUrl = if (token != null && base.isNotEmpty()) {
            "$base/pos/ticket/validate?access_token=$token"
        } else {
            null
        }
        return Pair(ref.ifEmpty { null }, ticketUrl)
    }

    /**
     * Receipt bytes for a sale (v0.8.0): the app's OWN design
     * (Settings > "Desain Struk"), rendered from the saved design
     * settings. The Odoo receipt design (pos.receipt.design) is
     * no longer read — v0.7.0-v0.7.2 depended on it, and an Odoo
     * owner without the third-party Receipt Designer module got a
     * broken receipt.
     */
    private fun buildReceiptBytes(order: PendingOrder, ref: String, qrUrl: String? = null): ByteArray {
        return Receipt.build(
            order, ref,
            prefs.companyName ?: "Distro SaJa",
            prefs.posConfigName ?: "POS",
            prefs.paperWidth,
            prefs.currentReceiptInfo(),
            // Orders are sent with amount_tax 0.0 (no tax
            // configured in this Odoo) — no tax line.
            0.0,
            design = prefs.receiptDesignSettings,
            logoRaster = receiptLogoRaster,
            qrUrl = qrUrl
        )
    }

    /** Saved company logo for the receipt Logo block (v0.7.0). */
    private fun receiptLogoFile(): File = File(filesDir, "receipt_logo.png")

    /** Saves the company logo (base64 from res.company) as a PNG file. Best-effort: a bad logo must not break the cashier. */
    private fun saveReceiptLogo(base64: String) {
        try {
            val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
            FileOutputStream(receiptLogoFile()).use { it.write(bytes) }
        } catch (_: Exception) {
            // Ignore — the Logo block is skipped when there is no logo.
        }
    }

    /**
     * Builds the ESC * bit-image bytes for the company logo (v0.7.0
     * GS v 0, v0.7.2 ESC * — see BitImage). Null when no logo file
     * exists, or the logo cannot be decoded. The logo is scaled to
     * 45% of the paper width in dots at 203 dpi (80mm ~ 576 dots,
     * 58mm ~ 384 dots) — the width the owner's approved v0.7.2
     * receipt used.
     *
     * v0.8.1: the transparent borders are TRIMMED first
     * (BitImage.trimTransparent) — the company logo is a 1920x1600
     * PNG whose artwork occupies only a band of the canvas, and
     * scaling the whole canvas kept the transparent margins as a
     * large blank gap below the logo (photo proof, order
     * 260-1-000007). A fully transparent logo returns null, so the
     * Logo block is skipped instead of printing blank space.
     */
    private fun buildReceiptLogoRaster(): ByteArray? {
        val file = receiptLogoFile()
        if (!file.exists()) return null
        return try {
            val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val paperDots = if (prefs.paperWidth == 48) 576 else 384
            val targetWidth = (paperDots * 45 / 100).coerceAtLeast(32)
            val full = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(full, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val trimmed = BitImage.trimTransparent(full, bitmap.width, bitmap.height)
                ?: return null
            val trimmedBitmap = Bitmap.createBitmap(
                trimmed.pixels, trimmed.width, trimmed.height,
                Bitmap.Config.ARGB_8888
            )
            val scaled = if (trimmedBitmap.width != targetWidth) {
                val ratio = targetWidth.toFloat() / trimmedBitmap.width
                Bitmap.createScaledBitmap(
                    trimmedBitmap, targetWidth,
                    (trimmedBitmap.height * ratio).toInt().coerceAtLeast(1), true
                )
            } else {
                trimmedBitmap
            }
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            val raster = BitImage.encode(pixels, scaled.width, scaled.height)
            if (raster.isEmpty()) null else raster
        } catch (_: Exception) {
            null
        }
    }

    private fun showCashier() {
        titleView.text = "Kasir"
        val view = inflater.inflate(R.layout.screen_cashier, container, false)
        val sessionText = view.findViewById<TextView>(R.id.session_text)
        val offlineText = view.findViewById<TextView>(R.id.offline_text)
        val status = view.findViewById<TextView>(R.id.status_text)
        val pendingText = view.findViewById<TextView>(R.id.pending_text)
        val retryButton = view.findViewById<Button>(R.id.btn_retry)
        val customerText = view.findViewById<TextView>(R.id.customer_text)
        val searchBox = view.findViewById<EditText>(R.id.search_box)
        val categoryBar = view.findViewById<LinearLayout>(R.id.category_bar)
        val subcategoryScroll = view.findViewById<View>(R.id.subcategory_scroll)
        val subcategoryBar = view.findViewById<LinearLayout>(R.id.subcategory_bar)
        val gridView = view.findViewById<GridView>(R.id.grid_products)
        // v0.15.0: the cart lives in different places per layout,
        // but one panel reference keeps a single cashier logic for
        // all four layouts. PORTRAIT (layout/ + layout-sw600dp-port/)
        // has an in-layout bottom sheet: dialog_cart is inflated
        // into cart_sheet_container (full-bleed, bottom-anchored)
        // and expands/collapses in place — no Dialog any more.
        // LANDSCAPE (layout-land/ + layout-sw600dp-land/) has a
        // floating cart button (btn_cart_fab): dialog_cart is
        // inflated once and shown as a floating window on tap.
        val portraitSheetMode = view.findViewById<View>(R.id.cart_sheet_container) != null
        val landscapeFabMode = view.findViewById<View>(R.id.btn_cart_fab) != null
        val cartSheetView: View? = if (portraitSheetMode) {
            val sheet = inflater.inflate(R.layout.dialog_cart, null)
            view.findViewById<FrameLayout>(R.id.cart_sheet_container)?.addView(sheet)
            sheet
        } else {
            null
        }
        val cartSheetViewLand: View? = if (landscapeFabMode) {
            // Floating window (v0.15.1): cart_panel_land_bg — the
            // panel is FULL height below the fixed header, flush to
            // the right edge, so only its left corners are rounded
            // (16dp); the corners touching the header / right /
            // bottom edges are square. Unlike the portrait sheet
            // (sheet_bg: top corners only).
            inflater.inflate(R.layout.dialog_cart, null).also {
                it.setBackgroundResource(R.drawable.cart_panel_land_bg)
            }
        } else {
            null
        }
        val cartPanel: View = cartSheetView ?: cartSheetViewLand ?: view
        val cartListView = cartPanel.findViewById<ListView>(R.id.list_cart)
        val discountText = cartPanel.findViewById<TextView>(R.id.discount_text)
        val totalText = cartPanel.findViewById<TextView>(R.id.total_text)
        // v0.12.0 (revisi 4): the payment method + tendered amount
        // no longer live in the cart panel — they moved to the
        // payment modal (dialog_payment.xml, openPaymentModal).
        // v0.12.0 (revisi 5): the app logo in the header row, on
        // one line with the session text, bell and ☰ menu.
        view.findViewById<ImageView>(R.id.header_logo)?.let { setLogoImage(it) }
        // v0.12.0 (revisi 9): the search clear (×) button.
        val clearSearchButton = view.findViewById<ImageButton>(R.id.btn_clear_search)
        // v0.12.0 (revisi 3): the "show out of stock" switch.
        val outOfStockSwitch = view.findViewById<Switch>(R.id.switch_show_out_of_stock)
        // v0.15.0: the summary row (item count + total + Bayar)
        // lives at the top of the sheet in both modes; the Pay
        // button is bound below (btn_pay, in cartPanel).
        val cartBarTextView = cartPanel.findViewById<TextView>(R.id.cart_bar_text)
        // v0.15.0: landscape floating button + its count badge.
        val cartFab = view.findViewById<ImageButton>(R.id.btn_cart_fab)
        val cartFabBadge = view.findViewById<TextView>(R.id.cart_fab_badge)

        var shopProducts: List<ShopProduct> = emptyList()
        var filteredProducts: List<ShopProduct> = emptyList()
        var selectedMethod: PaymentMethod? = null

        // v0.15.0: the expandable cart — portrait sheet (in-layout)
        // and landscape floating window (Dialog). The portrait sheet
        // has two states, like the blu reference video: COLLAPSED
        // shows only the handle + summary row (item count + total +
        // Bayar); EXPANDED rises to just below the fixed header and
        // the background dims. Drag snaps to the nearest state;
        // tapping the summary row or the chevron toggles. The sheet
        // never covers the header or the whole screen.
        val density = resources.displayMetrics.density
        var sheetHeightPx = CartSheet.collapsedHeightPx(density)
        var sheetExpandedMaxPx = CartSheet.expandedMaxHeightPx(
            resources.displayMetrics.heightPixels, dp(56), density
        )
        var sheetMaxReposted = false
        val cartDim = view.findViewById<View>(R.id.cart_dim)
        val cartSheetBody = cartSheetView?.findViewById<View>(R.id.cart_sheet_body)
        val cartSheetSummary = cartSheetView?.findViewById<View>(R.id.cart_sheet_summary_row)
        val cartSheetChevron = cartSheetView?.findViewById<ImageButton>(R.id.cart_sheet_chevron)

        fun recomputeSheetMax() {
            // The header height is only known after layout; until
            // then the 56dp estimate (40dp logo + padding) stands.
            val headerPx = view.findViewById<View>(R.id.header_row)?.height
                ?.takeIf { it > 0 } ?: dp(56)
            sheetExpandedMaxPx = CartSheet.expandedMaxHeightPx(
                resources.displayMetrics.heightPixels, headerPx, density
            )
        }

        fun setSheetHeightPx(heightPx: Int) {
            val sheet = cartSheetView ?: return
            sheetHeightPx = heightPx
            sheet.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heightPx
            )
            val collapsedPx = CartSheet.collapsedHeightPx(density)
            val progress = CartSheet.dragProgress(heightPx, collapsedPx, sheetExpandedMaxPx)
            cartDim?.alpha = CartSheet.dimAlpha(progress)
            cartDim?.visibility = if (progress > 0f) View.VISIBLE else View.GONE
            // The cart lines only appear once the sheet leaves its
            // collapsed height — collapsed it is summary only.
            cartSheetBody?.visibility = if (heightPx > collapsedPx) View.VISIBLE else View.GONE
        }

        fun applySheetState() {
            if (cartSheetView == null) return
            recomputeSheetMax()
            val collapsedPx = CartSheet.collapsedHeightPx(density)
            val targetPx = if (cartSheetExpanded) sheetExpandedMaxPx else collapsedPx
            setSheetHeightPx(targetPx)
            cartSheetChevron?.setImageResource(
                if (cartSheetExpanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_up
            )
            // If the header wasn't measured yet (first layout pass),
            // re-apply once after layout so the max height is exact.
            if (!sheetMaxReposted &&
                (view.findViewById<View>(R.id.header_row)?.height ?: 0) == 0
            ) {
                sheetMaxReposted = true
                view.post { applySheetState() }
            }
        }

        // Portrait drag + tap on the summary row (the handle is
        // inside it, so dragging the handle works the same way).
        // The Pay button and chevron are children — their own taps
        // still reach them, only the bare row drags/toggles.
        if (portraitSheetMode) {
            var dragStartY = 0f
            var dragStartH = 0
            var dragging = false
            cartSheetSummary?.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dragStartY = event.rawY
                        dragStartH = sheetHeightPx
                        dragging = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = (dragStartY - event.rawY).toInt()
                        if (kotlin.math.abs(dy) > 8) dragging = true
                        if (dragging) {
                            val collapsedPx = CartSheet.collapsedHeightPx(density)
                            setSheetHeightPx(
                                (dragStartH + dy).coerceIn(collapsedPx, sheetExpandedMaxPx)
                            )
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (dragging) {
                            // Snap to the nearer state (ties expand).
                            val collapsedPx = CartSheet.collapsedHeightPx(density)
                            cartSheetExpanded = CartSheet.snapState(
                                sheetHeightPx, collapsedPx, sheetExpandedMaxPx
                            ) == CartSheet.State.EXPANDED
                        } else {
                            // Tap the summary row: toggle collapsed / expanded.
                            cartSheetExpanded = !cartSheetExpanded
                        }
                        applySheetState()
                        true
                    }
                    else -> false
                }
            }
            cartSheetChevron?.setOnClickListener {
                cartSheetExpanded = !cartSheetExpanded
                applySheetState()
            }
            // Tapping the dimmed background collapses the sheet.
            cartDim?.setOnClickListener {
                cartSheetExpanded = false
                applySheetState()
            }
            // Back first collapses the expanded sheet.
            cashierBackHandler = {
                if (cartSheetExpanded) {
                    cartSheetExpanded = false
                    applySheetState()
                    true
                } else {
                    false
                }
            }
        }

        // Landscape: the floating cart window (v0.15.1, owner
        // order): FULL height below the fixed header with NO gap —
        // TOP|END gravity + y = header height puts its top edge
        // flush directly under the header, and its height is the
        // screen height minus the header, so it extends to the
        // bottom of the screen. Width 90% capped at 480dp
        // (DialogGeometry — the same rule the payment modal uses).
        // The product grid stays visible beside/behind it. The
        // chevron is a close button here; the window closes on tap
        // outside / back too (setCancelable). The FAB toggles it
        // open/closed.
        var cartDialog: Dialog? = null
        fun openCartWindow() {
            val sheet = cartSheetViewLand ?: return
            if (cartDialog == null) {
                cartDialog = Dialog(this).apply {
                    setContentView(sheet)
                    setCancelable(true)
                    window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                    window?.setGravity(Gravity.TOP or Gravity.END)
                }
                cartSheetViewLand.findViewById<ImageButton>(R.id.cart_sheet_chevron)
                    ?.let { chevron ->
                        chevron.setImageResource(R.drawable.ic_close)
                        chevron.setOnClickListener { cartDialog?.dismiss() }
                    }
            }
            val dm = resources.displayMetrics
            val headerHeightPx = view.findViewById<View>(R.id.header_row)?.height ?: dp(40)
            val widthPx = DialogGeometry.cartPanelWidthPx(dm.widthPixels, dm.density)
            val heightPx = DialogGeometry.cartPanelHeightPx(dm.heightPixels, headerHeightPx)
            cartDialog?.window?.apply {
                setLayout(widthPx, heightPx)
                attributes = attributes.apply { y = headerHeightPx }
            }
            cartDialog?.show()
        }
        if (landscapeFabMode) {
            cartFab?.setOnClickListener {
                if (cartDialog?.isShowing == true) cartDialog?.dismiss() else openCartWindow()
            }
            cashierBackHandler = {
                if (cartDialog?.isShowing == true) {
                    cartDialog?.dismiss()
                    true
                } else {
                    false
                }
            }
        }

        // After a successful payment the cart UI closes: portrait
        // collapses the sheet, landscape dismisses the window.
        fun closeCartAfterPayment() {
            if (portraitSheetMode) {
                cartSheetExpanded = false
                applySheetState()
            } else {
                cartDialog?.dismiss()
            }
        }

        // Adapters are created after the local refresh functions below,
        // so they are declared here (lateinit) to avoid forward references.
        lateinit var gridAdapter: ProductGridAdapter
        lateinit var cartAdapter: CartAdapter

        fun refreshProductList() {
            gridAdapter.updateItems(filteredProducts)
        }

        fun refreshCartView() {
            cartAdapter.updateLines(cart.lines())
            discountText.text = if (cart.discountAmount() > 0) {
                "Diskon: -${Money.formatRupiah(cart.discountAmount())}"
            } else {
                ""
            }
            totalText.text = "Total: ${Money.formatRupiah(cart.total())}"
            // v0.15.0: the sheet's summary row mirrors count + total
            // in both modes ("Keranjang · N barang — Total RpX").
            // v0.15.1: the Pay button moved to the bottom row next
            // to the trash, so it is no longer in the summary row.
            cartBarTextView?.text = Cart.cartBarText(cart)
            // v0.15.0: landscape FAB badge — item count, hidden when
            // empty, "99+" above 99 (same rule as the bell badge).
            val fabBadge = CartSheet.badgeText(cart.itemCount().toInt())
            cartFabBadge?.text = fabBadge
            cartFabBadge?.visibility = if (fabBadge.isEmpty()) View.GONE else View.VISIBLE
            // Keep the portrait sheet's height in step with its state
            // (e.g. after a rotation restore with cartSheetExpanded).
            applySheetState()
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

        fun refreshCustomerView() {
            customerText.text = if (selectedPartnerId > 0) {
                "Pelanggan: $selectedPartnerName"
            } else {
                "Pelanggan: Umum"
            }
        }

        fun applyFilter(query: String) {
            // v0.12.0 (revisi 3): category + search + the
            // "Tampilkan barang habis" switch, as pure logic in
            // ProductFilter (see LogicTests.kt).
            filteredProducts = ProductFilter.filter(
                shopProducts, categories, selectedCategoryId,
                query, prefs.showOutOfStock
            )
            refreshProductList()
        }

        /** One filter chip (parent or sub-category row, v0.14.0
         * Figma: 15sp text, 36dp high, 12dp gap). v0.14.1: 16dp
         * horizontal padding so the text never touches the pill
         * edge, minimumWidth 0 (the Material default forced every
         * chip to at least 88dp wide). Sentence case comes from
         * the theme's PosButtonBase (no ALL CAPS).
         * v0.15.3 (one pill system, owner order): 44dp high with
         * 16dp horizontal / 8dp vertical padding — the SAME size
         * as the "Pelanggan" pill (PosPill) and the variant chips,
         * so the text sits a comfortable distance from the pill
         * border everywhere (R-03 tap target). */
        fun chipFor(name: String, selected: Boolean, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = name
                textSize = 15f
                minimumHeight = dp(44)
                minimumWidth = 0
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setTextColor(
                    if (selected) android.graphics.Color.WHITE
                    else resources.getColor(R.color.pos_chip_text, theme)
                )
                setBackgroundResource(
                    if (selected) R.drawable.chip_selected
                    else R.drawable.chip_unselected
                )
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, dp(12), 0) }
                layoutParams = params
                setOnClickListener { onClick() }
            }
        }

        /** Row 2: children of the selected root; hidden otherwise.
         * Declared before refreshCategoryBar, which calls it. */
        fun refreshSubcategoryBar() {
            subcategoryBar.removeAllViews()
            val parentId = selectedParentId
            val nodes = categories.map { CategoryNode(it.id, it.name, it.parentId) }
            val children = if (parentId == null) emptyList()
            else CategoryTree.children(nodes, parentId)
            if (children.isEmpty()) {
                subcategoryScroll.visibility = View.GONE
                return
            }
            subcategoryScroll.visibility = View.VISIBLE
            for (child in children) {
                subcategoryBar.addView(chipFor(child.name, selectedCategoryId == child.id) {
                    selectedCategoryId = child.id
                    refreshSubcategoryBar()
                    applyFilter(searchBox.text.toString())
                })
            }
        }

        /** Row 1: "Semua" + root categories. */
        fun refreshCategoryBar() {
            categoryBar.removeAllViews()
            val roots = CategoryTree.roots(
                categories.map { CategoryNode(it.id, it.name, it.parentId) }
            )
            categoryBar.addView(chipFor("Semua", selectedParentId == null) {
                selectedParentId = null
                selectedCategoryId = null
                refreshCategoryBar()
                refreshSubcategoryBar()
                applyFilter(searchBox.text.toString())
            })
            for (root in roots) {
                categoryBar.addView(chipFor(root.name, selectedParentId == root.id) {
                    selectedParentId = root.id
                    selectedCategoryId = root.id
                    refreshCategoryBar()
                    refreshSubcategoryBar()
                    applyFilter(searchBox.text.toString())
                })
            }
        }

        /** Exact barcode / internal-reference match; adds that exact variant. */
        fun tryBarcode(code: String): Boolean {
            val q = code.trim().lowercase()
            if (q.isEmpty()) return false
            for (shop in shopProducts) {
                for (variant in shop.variants) {
                    if (variant.barcode?.trim()?.lowercase() == q ||
                        variant.defaultCode?.trim()?.lowercase() == q
                    ) {
                        // v0.10.0 (revisi 4): never add a variant
                        // that is known out of stock (same rule as
                        // the picker and the grid tap).
                        if (variant.qtyAvailable != null && variant.qtyAvailable <= 0.0) {
                            val label = shop.variantLabel(variant)
                            status.text = if (label.isEmpty()) {
                                "Stok ${shop.name} habis."
                            } else {
                                "Stok ${shop.name} ($label) habis."
                            }
                            searchBox.setText("")
                            return true
                        }
                        val added = addVariantToCart(shop, variant)
                        searchBox.setText("")
                        refreshCartView()
                        status.text = "Ditambahkan: ${displayName(added)}"
                        return true
                    }
                }
            }
            return false
        }

        /**
         * Binds the cashier UI from already-loaded data — in-memory
         * (v0.12.0, revisi 1) or disk cache (v0.10.0, revisi 6).
         * [fromCache] shows the offline banner + "(dari cache)"
         * status; online data hides the banner. (Declared BEFORE
         * loadFromCacheOrError — Kotlin local funs must be declared
         * before they are called.)
         */
        fun applyShopData(data: CachedShopData, fromCache: Boolean) {
            receiptLogoRaster = buildReceiptLogoRaster()
            shopProducts = data.products
            categories = data.categories
            paymentMethods = data.methods
            openSessionId = data.sessionId
            openSessionName = data.sessionName
            cachedOrders = data.orders
            // v0.11.0: web orders from the cache — the bell works
            // offline too (badge from the last known list).
            webOrders = data.webOrders
            webOrdersError = null
            refreshBell()
            refreshCategoryBar()
            refreshSubcategoryBar()
            applyFilter(searchBox.text.toString())
            selectedMethod = data.methods.firstOrNull()
            sessionText.text = if (data.sessionId > 0) {
                "Sesi: ${data.sessionName ?: ""}"
            } else {
                "Sesi: belum ada sesi terbuka"
            }
            if (fromCache) {
                offlineText.text = DataCache.offlineBannerText(data.cachedAt)
                offlineText.visibility = View.VISIBLE
            } else {
                offlineText.visibility = View.GONE
            }
            status.text = if (data.sessionId > 0) {
                "${data.products.size} produk, ${data.methods.size} metode bayar." +
                    if (fromCache) " (dari cache)." else ""
            } else {
                if (fromCache) {
                    "Tidak ada sesi POS yang terbuka (data dari cache)."
                } else {
                    "Tidak ada sesi POS yang terbuka untuk ${prefs.posConfigName ?: "POS ini"}. " +
                        "Buka dulu sesinya di POS web Odoo, lalu ketuk Muat Ulang."
                }
            }
            refreshCartView()
            refreshPendingView()
            refreshCustomerView()
        }

        /** Fills the cashier from the disk cache + remembers it in memory. */
        fun applyCachedData(cached: CachedShopData) {
            ShopDataStore.put(shopDataKey(), cached, fromCache = true)
            applyShopData(cached, fromCache = true)
        }

        /**
         * Offline fallback (v0.10.0, revisi 6): when the server
         * cannot be reached, open the cashier from the last saved
         * data instead of an empty screen. The cashier stays fully
         * usable — sales queue offline via PendingOrders as before.
         */
        fun loadFromCacheOrError(e: Exception) {
            val cached = readCacheData()
            if (cached == null) {
                status.text = friendlyError(e)
                return
            }
            applyCachedData(cached)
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
            runBg(onError = { e -> loadFromCacheOrError(e) }) {
                val client = OdooClient(url)
                // v0.6.0: the saved POS config may have been deleted or
                // renamed in Odoo since setup. Verify it still exists
                // and read its receipt header/footer + the company
                // details for the receipt (res.company). If it is gone,
                // forget the saved company/POS and send the user back
                // to company selection instead of failing silently.
                val configCheck = client.searchRead(
                    db, uid, password, "pos.config",
                    listOf("id", "receipt_header", "receipt_footer", "company_id"),
                    odooDomain(Triple("id", "=", configId)), limit = 1
                )
                if (configCheck.length() == 0) {
                    runOnUiThread {
                        prefs.clearCompanyAndConfig()
                        status.text = "Konfigurasi POS yang tersimpan tidak ada lagi di Odoo — pilih lagi unit bisnisnya."
                        showScreen(Routes.COMPANY)
                    }
                    return@runBg
                }
                val configRow = configCheck.getJSONObject(0)
                val receiptHeader = configRow.optOdooString("receipt_header")
                val receiptFooter = configRow.optOdooString("receipt_footer")
                val companyRef = configRow.optJSONArray("company_id")
                val receiptCompanyId =
                    if (companyRef != null && companyRef.length() > 0) companyRef.getLong(0)
                    else prefs.companyId
                var companyInfo = ReceiptInfo(
                    receiptHeader = receiptHeader,
                    receiptFooter = receiptFooter,
                    cashierName = prefs.cashierName ?: ""
                )
                if (receiptCompanyId > 0) {
                    val companyRows = client.searchRead(
                        db, uid, password, "res.company",
                        listOf("street", "street2", "city", "zip", "country_id", "phone", "email", "website"),
                        odooDomain(Triple("id", "=", receiptCompanyId)), limit = 1
                    )
                    if (companyRows.length() > 0) {
                        val row = companyRows.getJSONObject(0)
                        val countryRef = row.optJSONArray("country_id")
                        companyInfo = companyInfo.copy(
                            street = row.optOdooString("street"),
                            street2 = row.optOdooString("street2"),
                            city = row.optOdooString("city"),
                            zip = row.optOdooString("zip"),
                            country = if (countryRef != null && countryRef.length() > 1) {
                                countryRef.optString(1)
                            } else {
                                ""
                            },
                            phone = row.optOdooString("phone"),
                            email = row.optOdooString("email"),
                            website = row.optOdooString("website")
                        )
                    }
                }
                // v0.8.0: the receipt design is the APP'S OWN
                // (Settings > "Desain Struk") — Odoo's
                // pos.receipt.design is no longer read. The
                // header/footer texts from pos.config are only
                // seeded ONCE into the app's design settings (see
                // Prefs.receiptDesignSeeded); after that they
                // belong to the app.
                if (!prefs.receiptDesignSeeded) {
                    prefs.receiptDesignSettings = prefs.receiptDesignSettings.copy(
                        headerText = companyInfo.receiptHeader,
                        footerText = companyInfo.receiptFooter
                    )
                    prefs.receiptDesignSeeded = true
                }
                // Company logo for the receipt Logo block — fetched
                // once; the file is reused after. Best-effort: a
                // missing logo just means no logo on the receipt.
                if (!receiptLogoFile().exists()) {
                    try {
                        val logoRows = client.searchRead(
                            db, uid, password, "res.company",
                            listOf("logo"),
                            odooDomain(Triple("id", "=", receiptCompanyId)),
                            limit = 1
                        )
                        if (logoRows.length() > 0) {
                            val b64 = logoRows.getJSONObject(0).optOdooString("logo")
                            if (b64.isNotEmpty() && b64 != "false") {
                                saveReceiptLogo(b64)
                            }
                        }
                    } catch (_: Exception) {
                        // Ignore — the Logo block is skipped when
                        // there is no logo.
                    }
                }
                val logoRaster = buildReceiptLogoRaster()
                // Non-blocking printer warning: a saved printer that is
                // no longer paired (or none saved at all) must not stop
                // the cashier — the sale still works, only the receipt
                // cannot print. The check is best-effort: without the
                // Bluetooth permission it is skipped silently.
                val savedMac = prefs.printerMac
                var printerWarning = ""
                if (savedMac.isNullOrBlank()) {
                    printerWarning = "Printer belum dipilih — struk tidak akan tercetak (atur di Settings)."
                } else if (hasBluetoothPermissions()) {
                    try {
                        val bonded = bluetoothPrinter.bondedDevices()
                        if (bonded.none { it.address == savedMac }) {
                            printerWarning = "Printer tersimpan (${prefs.printerName ?: savedMac}) tidak ter-pair lagi — struk tidak akan tercetak (atur di Settings)."
                        }
                    } catch (_: Exception) {
                        // Cannot check — do not block the cashier.
                    }
                }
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
                    openSessionName = sessions.getJSONObject(0).optOdooString("name")
                } else {
                    openSessionId = -1
                    openSessionName = null
                }
                // Saleable variant rows for this POS, with images.
                // One product.product row = one variant (e.g. NS Kempol
                // has 12 rows); they are grouped by template below.
                val productRows = client.searchRead(
                    db, uid, password, "product.product",
                    listOf(
                        "id", "name", "lst_price", "default_code", "barcode",
                        "taxes_id", "uom_id", "image_128", "product_tmpl_id",
                        "product_template_attribute_value_ids"
                    ),
                    odooDomain(
                        Triple("sale_ok", "=", true),
                        Triple("available_in_pos", "=", true)
                    ), limit = 500
                )
                // v0.10.0 (revisi 1): on-hand stock per variant
                // (product.product qty_available). A SEPARATE
                // best-effort call: if the service account cannot
                // read it, the cashier keeps working with unknown
                // stock (badges hidden) instead of failing the
                // whole product load. Verified read-only 2026-12-07:
                // the field exists (float, "Quantity On Hand") and
                // returns real values; Odoo 19 computes it with a
                // sudo'd stock.quant read, so any user who can read
                // products can read it.
                val qtyByProductId = mutableMapOf<Long, Double>()
                try {
                    val productIds = JSONArray()
                    for (i in 0 until productRows.length()) {
                        productIds.put(productRows.getJSONObject(i).getLong("id"))
                    }
                    if (productIds.length() > 0) {
                        val qtyRows = client.searchRead(
                            db, uid, password, "product.product",
                            listOf("id", "qty_available"),
                            odooDomain(Triple("id", "in", productIds)),
                            limit = 500
                        )
                        for (i in 0 until qtyRows.length()) {
                            val row = qtyRows.getJSONObject(i)
                            if (row.has("qty_available")) {
                                qtyByProductId[row.getLong("id")] =
                                    row.optDouble("qty_available", 0.0)
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Unknown stock — badges hidden, picker shows no
                    // quantities, and out-of-stock blocking is off.
                }
                // Template -> POS categories (product.template.pos_categ_ids).
                val templateIds = LinkedHashSet<Long>()
                for (i in 0 until productRows.length()) {
                    val ref = productRows.getJSONObject(i).optJSONArray("product_tmpl_id")
                    if (ref != null && ref.length() > 0) templateIds.add(ref.getLong(0))
                }
                val categoryByTemplate = mutableMapOf<Long, List<Long>>()
                if (templateIds.isNotEmpty()) {
                    val idArray = JSONArray()
                    for (id in templateIds) idArray.put(id)
                    val templateRows = client.searchRead(
                        db, uid, password, "product.template",
                        listOf("id", "pos_categ_ids"),
                        odooDomain(Triple("id", "in", idArray)), limit = 200
                    )
                    for (i in 0 until templateRows.length()) {
                        val row = templateRows.getJSONObject(i)
                        val ids = ArrayList<Long>()
                        val arr = row.optJSONArray("pos_categ_ids") ?: JSONArray()
                        for (k in 0 until arr.length()) ids.add(arr.getLong(k))
                        categoryByTemplate[row.getLong("id")] = ids
                    }
                }
                // Variant attribute values for all loaded templates, in bulk
                // (product.template.attribute.value), plus clean value names
                // (product.attribute.value — the many2one display name is
                // "Attribute: Value", so the bare name is read separately).
                val ptavsByTemplate = mutableMapOf<Long, MutableList<PtavInfo>>()
                if (templateIds.isNotEmpty()) {
                    val idArray = JSONArray()
                    for (id in templateIds) idArray.put(id)
                    val ptavRows = client.searchRead(
                        db, uid, password, "product.template.attribute.value",
                        listOf(
                            "id", "product_tmpl_id", "attribute_id",
                            "product_attribute_value_id"
                        ),
                        odooDomain(Triple("product_tmpl_id", "in", idArray)),
                        limit = 1000
                    )
                    val valueIds = LinkedHashSet<Long>()
                    for (i in 0 until ptavRows.length()) {
                        val row = ptavRows.getJSONObject(i)
                        val valueRef = row.optJSONArray("product_attribute_value_id")
                        if (valueRef != null && valueRef.length() > 0) {
                            valueIds.add(valueRef.getLong(0))
                        }
                    }
                    val valueNames = mutableMapOf<Long, String>()
                    if (valueIds.isNotEmpty()) {
                        val valueArray = JSONArray()
                        for (id in valueIds) valueArray.put(id)
                        val valueRows = client.searchRead(
                            db, uid, password, "product.attribute.value",
                            listOf("id", "name"),
                            odooDomain(Triple("id", "in", valueArray)), limit = 500
                        )
                        for (i in 0 until valueRows.length()) {
                            val row = valueRows.getJSONObject(i)
                            valueNames[row.getLong("id")] = row.optOdooString("name")
                        }
                    }
                    for (i in 0 until ptavRows.length()) {
                        val row = ptavRows.getJSONObject(i)
                        val tmplRef = row.optJSONArray("product_tmpl_id")
                        val attrRef = row.optJSONArray("attribute_id")
                        val valueRef = row.optJSONArray("product_attribute_value_id")
                        if (tmplRef == null || attrRef == null || valueRef == null) continue
                        if (tmplRef.length() == 0 || attrRef.length() == 0 ||
                            valueRef.length() == 0
                        ) continue
                        val valueId = valueRef.getLong(0)
                        val displayName = valueRef.optString(1)
                        val cleanName = valueNames[valueId]
                            ?: displayName.substringAfter(": ", displayName)
                        ptavsByTemplate.getOrPut(tmplRef.getLong(0)) { ArrayList() }.add(
                            PtavInfo(
                                ptavId = row.getLong("id"),
                                attributeId = attrRef.getLong(0),
                                attributeName = attrRef.optString(1),
                                valueId = valueId,
                                valueName = cleanName
                            )
                        )
                    }
                }
                // Group variant rows by template: one grid tile per template.
                val variantsByTemplate = LinkedHashMap<Long, MutableList<ShopVariant>>()
                val templateName = mutableMapOf<Long, String>()
                val templateImage = mutableMapOf<Long, String?>()
                for (i in 0 until productRows.length()) {
                    val row = productRows.getJSONObject(i)
                    val taxIds = ArrayList<Long>()
                    val taxArray = row.optJSONArray("taxes_id") ?: JSONArray()
                    for (k in 0 until taxArray.length()) taxIds.add(taxArray.getLong(k))
                    val uomId = row.optJSONArray("uom_id")?.optLong(0, 1L) ?: 1L
                    val code = row.optOdooString("default_code")
                    val barcode = row.optOdooString("barcode")
                    val tmplRef = row.optJSONArray("product_tmpl_id")
                    val tmplId = if (tmplRef != null && tmplRef.length() > 0) tmplRef.getLong(0) else -1L
                    val ptavSet = LinkedHashSet<Long>()
                    val ptavArray = row.optJSONArray("product_template_attribute_value_ids")
                        ?: JSONArray()
                    for (k in 0 until ptavArray.length()) ptavSet.add(ptavArray.getLong(k))
                    val image = row.optOdooString("image_128").ifEmpty { null }
                    variantsByTemplate.getOrPut(tmplId) { ArrayList() }.add(
                        ShopVariant(
                            product = CartProduct(
                                id = row.getLong("id"),
                                name = row.optOdooString("name"),
                                price = row.optDouble("lst_price"),
                                taxIds = taxIds,
                                uomId = uomId
                            ),
                            ptavIds = ptavSet,
                            barcode = barcode.ifEmpty { null },
                            defaultCode = code.ifEmpty { null },
                            qtyAvailable = qtyByProductId[row.getLong("id")]
                        )
                    )
                    templateName[tmplId] = row.optOdooString("name")
                    if (templateImage[tmplId] == null) templateImage[tmplId] = image
                }
                val loaded = ArrayList<ShopProduct>()
                for ((tmplId, variants) in variantsByTemplate) {
                    val ptavs = ptavsByTemplate[tmplId] ?: emptyList()
                    val groups = VariantSelection.attributeGroups(ptavs)
                    val labels = variants.map { v ->
                        VariantSelection.label(
                            ProductVariant(v.product.id, v.ptavIds, v.product.price),
                            ptavs, groups
                        )
                    }
                    val searchText = (
                        listOf(templateName[tmplId] ?: "") +
                            variants.map { it.barcode ?: "" } +
                            variants.map { it.defaultCode ?: "" } +
                            labels
                        ).filter { it.isNotEmpty() }.joinToString(" ")
                    loaded.add(
                        ShopProduct(
                            templateId = tmplId,
                            name = templateName[tmplId] ?: "",
                            imageBase64 = templateImage[tmplId],
                            categoryIds = categoryByTemplate[tmplId] ?: emptyList(),
                            variants = variants.sortedBy { it.product.price },
                            ptavs = ptavs,
                            searchText = searchText
                        )
                    )
                }
                loaded.sortBy { it.name.lowercase() }
                // POS categories for the filter bar, with parents (v0.4.1).
                val categoryRows = client.searchRead(
                    db, uid, password, "pos.category",
                    listOf("id", "name", "parent_id"), JSONArray(), limit = 100
                )
                val loadedCategories = ArrayList<PosCategory>()
                for (i in 0 until categoryRows.length()) {
                    val row = categoryRows.getJSONObject(i)
                    val parentRef = row.optJSONArray("parent_id")
                    val parentId = if (parentRef != null && parentRef.length() > 0) {
                        parentRef.getLong(0)
                    } else {
                        null
                    }
                    loadedCategories.add(
                        PosCategory(row.getLong("id"), row.optOdooString("name"), parentId)
                    )
                }
                loadedCategories.sortBy { it.name.lowercase() }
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
                        if (row.optOdooString("type") !in listOf("cash", "bank")) continue
                        methods.add(
                            PaymentMethod(
                                id = row.getLong("id"),
                                name = row.optOdooString("name"),
                                isCash = row.optOdooString("type") == "cash"
                            )
                        )
                    }
                }
                // v0.11.0: web orders for the bell + Pesanan Web
                // tab. Best-effort — the service account may not
                // have sale.order read access (probe 2026-12-07);
                // a failed read must NOT break the cashier load.
                // On failure the previously loaded list is kept
                // (and the cache keeps its old web orders).
                var loadedWebOrders = webOrders
                try {
                    loadedWebOrders = fetchWebOrders(client)
                    webOrdersError = null
                } catch (e: Exception) {
                    webOrdersError = friendlyError(e)
                }
                // v0.10.0 (revisi 6): save this load to the local
                // cache so the cashier still opens when the server
                // is unreachable. Images are NOT cached (the
                // decoder drops them); the receipt logo file is
                // already saved separately.
                saveCacheData(
                    CachedShopData(
                        products = loaded.map { it.copy(imageBase64 = null) },
                        categories = loadedCategories,
                        methods = methods,
                        sessionId = openSessionId,
                        sessionName = openSessionName,
                        orders = cachedOrders,
                        webOrders = loadedWebOrders,
                        cachedAt = System.currentTimeMillis()
                    )
                )
                // v0.12.0 (revisi 1): remember this load in memory
                // (WITH images — the disk cache strips them) so a
                // rotation / return reuses it with no server call.
                ShopDataStore.put(
                    shopDataKey(),
                    CachedShopData(
                        products = loaded,
                        categories = loadedCategories,
                        methods = methods,
                        sessionId = openSessionId,
                        sessionName = openSessionName,
                        orders = cachedOrders,
                        webOrders = loadedWebOrders,
                        cachedAt = System.currentTimeMillis()
                    ),
                    fromCache = false
                )
                runOnUiThread {
                    // Cache the receipt header/footer + company details
                    // so printing (and reprint) works from saved data.
                    receiptLogoRaster = logoRaster
                    prefs.companyStreet = companyInfo.street.ifEmpty { null }
                    prefs.companyStreet2 = companyInfo.street2.ifEmpty { null }
                    prefs.companyCity = companyInfo.city.ifEmpty { null }
                    prefs.companyZip = companyInfo.zip.ifEmpty { null }
                    prefs.companyCountry = companyInfo.country.ifEmpty { null }
                    prefs.companyPhone = companyInfo.phone.ifEmpty { null }
                    prefs.companyEmail = companyInfo.email.ifEmpty { null }
                    prefs.companyWebsite = companyInfo.website.ifEmpty { null }
                    prefs.receiptHeader = companyInfo.receiptHeader.ifEmpty { null }
                    prefs.receiptFooter = companyInfo.receiptFooter.ifEmpty { null }
                    shopProducts = loaded
                    categories = loadedCategories
                    paymentMethods = methods
                    // v0.11.0: web orders + bell badge.
                    webOrders = loadedWebOrders
                    refreshBell()
                    refreshCategoryBar()
                    refreshSubcategoryBar()
                    applyFilter(searchBox.text.toString())
                    // v0.12.0 (revisi 4): no method spinner anymore —
                    // the method is chosen in the payment modal.
                    selectedMethod = methods.firstOrNull()
                    sessionText.text = if (openSessionId > 0) {
                        "Sesi: ${openSessionName ?: ""}"
                    } else {
                        "Sesi: belum ada sesi terbuka"
                    }
                    // Online load succeeded: hide the offline banner.
                    offlineText.visibility = View.GONE
                    status.text = if (openSessionId > 0) {
                        "${loaded.size} produk, ${methods.size} metode bayar."
                    } else {
                        "Tidak ada sesi POS yang terbuka untuk ${prefs.posConfigName ?: "POS ini"}. " +
                            "Buka dulu sesinya di POS web Odoo, lalu ketuk Muat Ulang."
                    }
                    if (printerWarning.isNotEmpty()) {
                        status.text = "${status.text}\n$printerWarning"
                    }
                    refreshCartView()
                    refreshPendingView()
                    refreshCustomerView()
                }
            }
        }

        /**
         * The cashier's data entry point (v0.12.0, revisi 1):
         * reuse the in-memory data when this (server, database,
         * POS) was already loaded in this app session — a rotation
         * or a return from another screen then costs NO server
         * call and NO delay for the customer waiting at the till.
         * A server load happens only when there is no in-memory
         * data (first load after login, or after the POS changed);
         * loadData's own error path still falls back to the disk
         * cache as before. Declared AFTER loadData: Kotlin local
         * functions must be declared before they are called.
         */
        fun loadCashierData() {
            val stored = ShopDataStore.get(shopDataKey())
            if (stored != null) {
                applyShopData(stored.data, stored.fromCache)
                return
            }
            loadData()
        }

        gridAdapter = ProductGridAdapter(this, emptyList())
        gridView.adapter = gridAdapter
        cartAdapter = CartAdapter(
            this, emptyList(),
            onIncrement = { id ->
                cart.increment(id)
                refreshCartView()
            },
            onDecrement = { id ->
                cart.decrement(id)
                refreshCartView()
            },
            onDiscount = { line ->
                showDiscountDialog(line) { refreshCartView() }
            },
            onRemove = { id ->
                cart.remove(id)
                refreshCartView()
            }
        )
        cartListView.adapter = cartAdapter

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString() ?: ""
                // v0.12.0 (revisi 1): the query survives rotation;
                // (revisi 9): the × button shows only with text.
                currentSearchQuery = text
                clearSearchButton.visibility =
                    if (text.isEmpty()) View.GONE else View.VISIBLE
                applyFilter(text)
            }
        })

        // v0.12.0 (revisi 9): × clears the search (the watcher
        // above restores the full list) and hides itself again.
        clearSearchButton.setOnClickListener {
            searchBox.setText("")
        }

        // v0.12.0 (revisi 3): the "Tampilkan barang habis" switch
        // — state in Prefs, so it survives rotation, navigation
        // and app restarts; re-filter the grid on every change.
        outOfStockSwitch.isChecked = prefs.showOutOfStock
        outOfStockSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.showOutOfStock = isChecked
            applyFilter(searchBox.text.toString())
        }

        searchBox.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH ||
                actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            ) {
                if (tryBarcode(searchBox.text.toString())) true else false
            } else {
                false
            }
        }

        gridView.setOnItemClickListener { _, _, position, _ ->
            val shop = filteredProducts.getOrNull(position) ?: return@setOnItemClickListener
            if (shop.variants.size == 1) {
                // v0.10.0 (revisi 4): a single-variant template
                // known out of stock cannot be added (the tile
                // badge already says "Habis").
                val variant = shop.variants[0]
                if (variant.qtyAvailable != null && variant.qtyAvailable <= 0.0) {
                    status.text = "Stok ${shop.name} habis."
                    return@setOnItemClickListener
                }
                addVariantToCart(shop, variant)
                refreshCartView()
            } else {
                showVariantDialog(shop) { refreshCartView() }
            }
        }

        view.findViewById<Button>(R.id.btn_customer).setOnClickListener {
            showCustomerDialog { refreshCustomerView() }
        }

        // v0.10.0 (revisi 2 + 3): ONE hamburger menu (☰) in the
        // header holds every action that used to be a button on
        // this screen — Pesanan, Tutup Sesi, Muat Ulang (the old
        // header row) and Absensi, Pendapatan Hari Ini, Settings,
        // Ganti Kasir (the old bottom nav / cart panel). The
        // behaviours are identical; only the placement changed.
        // "Tutup Sesi" still only shows its explanatory dialog
        // (closing posts to accounting — done in Odoo web POS).
        fun openOrders() {
            if (openSessionId <= 0) {
                status.text = "Tidak ada sesi POS yang terbuka — buka dulu sesinya di POS web Odoo."
            } else {
                // v0.15.2: route through showScreen, not
                // showSessionOrders() directly — showScreen restores
                // the shared app header (it stays GONE from the
                // cashier otherwise, so Pesanan had no header at
                // all in the owner's photo). Kasir tab: flag false.
                pendingSessionOrdersWebTab = false
                showScreen(Routes.SESSION_ORDERS)
            }
        }

        fun closeSessionDialog() {
            AlertDialog.Builder(this)
                .setTitle("Tutup Sesi")
                .setMessage(
                    "Menutup sesi ${openSessionName ?: ""} akan mem-posting " +
                        "penjualan sesi ini ke akuntansi dan tidak bisa " +
                        "dibatalkan dari aplikasi.\n\nTutup sesi dari POS web " +
                        "Odoo (buka POS, lalu pilih Tutup Sesi), kemudian " +
                        "kembali ke aplikasi."
                )
                .setPositiveButton("Mengerti", null)
                .show()
        }

        // Reload products, session, company details and printer
        // warning without leaving the cashier (v0.8.0: the receipt
        // design is the app's own now, so there is no design load
        // to retry here). This is the "Muat Ulang" the no-session
        // message already mentions — and the action that refreshes
        // the local cache (v0.10.0, revisi 6).
        fun reloadData() {
            status.text = "Memuat ulang…"
            loadData()
        }

        // v0.11.0: the web-order notification bell next to the
        // hamburger menu. Tapping it opens the Pesanan page on
        // the "Pesanan Web" tab — web orders need no open POS
        // session, so the bell works even before a session is
        // opened. The badge refreshes on every cashier load.
        bellBadgeView = view.findViewById(R.id.bell_badge)
        view.findViewById<ImageButton>(R.id.btn_bell).setOnClickListener {
            // v0.15.2: route through showScreen (see openOrders) —
            // the web tab travels in pendingSessionOrdersWebTab.
            pendingSessionOrdersWebTab = true
            showScreen(Routes.SESSION_ORDERS)
        }
        refreshBell()

        view.findViewById<ImageButton>(R.id.btn_menu).setOnClickListener { anchor ->
            val popup = PopupMenu(this, anchor)
            for ((index, item) in CashierMenu.items.withIndex()) {
                popup.menu.add(0, index, 0, item.label)
            }
            popup.setOnMenuItemClickListener { menuItem ->
                when (CashierMenu.items.getOrNull(menuItem.itemId)?.id) {
                    "orders" -> openOrders()
                    "close_session" -> closeSessionDialog()
                    "reload" -> reloadData()
                    "attendance" -> showScreen(Routes.ATTENDANCE)
                    "dashboard" -> showScreen(Routes.DASHBOARD)
                    "settings" -> showScreen(Routes.SETTINGS)
                    "switch_cashier" -> {
                        // One tap to switch cashier: forget the
                        // current cashier and show the PIN login
                        // (the service credentials stay).
                        prefs.cashierName = null
                        prefs.cashierEmployeeId = -1
                        showScreen(Routes.LOGIN)
                    }
                }
                true
            }
            popup.show()
        }

        // v0.12.0 (revisi 4): the payment method + tendered amount
        // moved to the payment modal (openPaymentModal) — there is
        // no spinner/input in the cart panel anymore.
        /**
         * Sends the cart to Odoo and auto-prints the receipt in the
         * same step (v0.12.0, revisi 4: called from the payment
         * modal's "Bayar & Cetak Struk" — the tendered amount is
         * already validated there). Receipt content, the offline
         * queue and the retry behaviour are unchanged from v0.11.0.
         */
        fun submitPayment(method: PaymentMethod, tendered: Double) {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) {
                status.text = "Sesi login tidak lengkap — silakan login ulang."
                return
            }
            if (cart.isEmpty()) {
                status.text = "Keranjang masih kosong — ketuk produk untuk menambah."
                return
            }
            if (openSessionId <= 0) {
                status.text = "Tidak ada sesi POS yang terbuka — buka dulu sesinya di POS web Odoo."
                return
            }
            val total = cart.total()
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
                        name = displayName(line.product),
                        qty = line.qty,
                        price = line.product.price,
                        taxIds = line.product.taxIds,
                        uomId = line.product.uomId,
                        discount = line.discount
                    )
                },
                createdAt = System.currentTimeMillis(),
                partnerId = selectedPartnerId,
                partnerName = selectedPartnerName,
                partnerPhone = selectedPartnerPhone,
                partnerAddress = selectedPartnerAddress,
                partnerVat = selectedPartnerVat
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
                        closeCartAfterPayment()
                        cart.clear()
                        selectedPartnerId = -1
                        selectedPartnerName = ""
                        selectedPartnerPhone = ""
                        selectedPartnerAddress = ""
                        selectedPartnerVat = ""
                        refreshCartView()
                        refreshPendingView()
                        refreshCustomerView()
                        status.text = "Tidak dapat terhubung ke Odoo — pesanan " +
                            "tersimpan di perangkat (menunggu kirim: ${queued.size}). " +
                            "Ketuk “Kirim Ulang” saat internet kembali."
                    }
                    return@runBg
                }
                val (ref, ticketUrl) = readOrderRef(client, db, uid, password, pending.uuid)
                val receiptBytes = buildReceiptBytes(pending, ref ?: "?", ticketUrl)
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
                    closeCartAfterPayment()
                    cart.clear()
                    selectedPartnerId = -1
                    selectedPartnerName = ""
                    selectedPartnerPhone = ""
                    selectedPartnerAddress = ""
                    selectedPartnerVat = ""
                    refreshCartView()
                    refreshCustomerView()
                    val changeNote = if (method.isCash && change > 0) {
                        " Kembali ${Money.formatRupiah(change)}."
                    } else {
                        ""
                    }
                    status.text = "Berhasil! Order $ref — " +
                        "${Money.formatRupiah(total)} (${method.name}).$changeNote" +
                        if (printError == null) " Struk tercetak."
                        else " Struk GAGAL dicetak: $printError. Cetak ulang dari halaman Pesanan (menu ☰)."
                }
            }
        }

        /**
         * Payment modal (v0.12.0, revisi 4): total, method choice
         * (Tunai/Bank segmented buttons), amount tendered with a
         * live change preview (cash only), and "Bayar & Cetak
         * Struk" — confirming sends the order to Odoo AND prints
         * the receipt in the same step (see submitPayment).
         * Validation errors show inside the modal, which stays open.
         */
        fun openPaymentModal() {
            if (cart.isEmpty()) {
                status.text = "Keranjang masih kosong — ketuk produk untuk menambah."
                return
            }
            if (openSessionId <= 0) {
                status.text = "Tidak ada sesi POS yang terbuka — buka dulu sesinya di POS web Odoo."
                return
            }
            if (paymentMethods.isEmpty()) {
                status.text = "Tidak ada metode bayar untuk POS ini."
                return
            }
            // The POS has at most one cash + one bank method
            // (the load filters to those two types); a missing
            // type hides its button instead of crashing.
            val cashMethod = paymentMethods.firstOrNull { it.isCash }
            val bankMethod = paymentMethods.firstOrNull { !it.isCash }
            val modalView = inflater.inflate(R.layout.dialog_payment, null)
            val totalTextView = modalView.findViewById<TextView>(R.id.pay_total_text)
            val cashButton = modalView.findViewById<Button>(R.id.btn_pay_cash)
            val bankButton = modalView.findViewById<Button>(R.id.btn_pay_bank)
            val tenderedInput = modalView.findViewById<EditText>(R.id.pay_tendered_input)
            val changeText = modalView.findViewById<TextView>(R.id.pay_change_text)
            val errorText = modalView.findViewById<TextView>(R.id.pay_error_text)
            val total = cart.total()
            totalTextView.text = "Total: ${Money.formatRupiah(total)}"
            var modalMethod = selectedMethod ?: cashMethod ?: bankMethod ?: paymentMethods.first()
            if (cashMethod == null) cashButton.visibility = View.GONE
            if (bankMethod == null) bankButton.visibility = View.GONE
            // v0.14.0 (Figma segmented control): blue selected
            // segment, white unselected segment on the Grey6 track.
            fun styleMethodButton(button: Button, active: Boolean) {
                button.setBackgroundResource(
                    if (active) R.drawable.seg_selected else R.drawable.seg_unselected
                )
                button.setTextColor(
                    if (active) android.graphics.Color.WHITE
                    else resources.getColor(R.color.pos_chip_text, theme)
                )
            }
            fun updateChangePreview() {
                if (!modalMethod.isCash) {
                    changeText.text = "Kembalian: —"
                    return
                }
                val tendered = Money.parseRupiah(tenderedInput.text.toString())
                changeText.text = if (tendered == null) {
                    "Kembalian: —"
                } else {
                    "Kembalian: ${Money.formatRupiah(Money.change(tendered, total))}"
                }
            }
            fun refreshMethodButtons() {
                styleMethodButton(cashButton, modalMethod.isCash)
                styleMethodButton(bankButton, !modalMethod.isCash)
                tenderedInput.visibility =
                    if (modalMethod.isCash) View.VISIBLE else View.GONE
                updateChangePreview()
            }
            cashButton.setOnClickListener {
                val method = cashMethod ?: return@setOnClickListener
                modalMethod = method
                refreshMethodButtons()
            }
            bankButton.setOnClickListener {
                val method = bankMethod ?: return@setOnClickListener
                modalMethod = method
                refreshMethodButtons()
            }
            tenderedInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    updateChangePreview()
                }
            })
            val paymentDialog = Dialog(this)
            paymentDialog.setContentView(modalView)
            paymentDialog.setCancelable(true)
            // v0.14.1: transparent window background — the modal root
            // (card_bg) draws its own shape; the default dialog
            // background would double-round it.
            paymentDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            modalView.findViewById<Button>(R.id.btn_confirm_pay).setOnClickListener {
                val tendered = if (modalMethod.isCash) {
                    Money.parseRupiah(tenderedInput.text.toString())
                } else {
                    total
                }
                val error = PaymentValidation.validate(modalMethod.isCash, tendered, total)
                if (error != null) {
                    errorText.text = error
                    errorText.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                selectedMethod = modalMethod
                paymentDialog.dismiss()
                // Safe: validate() only returns null when a cash
                // tendered exists (or the method is bank = total).
                submitPayment(modalMethod, tendered!!)
            }
            modalView.findViewById<Button>(R.id.btn_cancel_pay).setOnClickListener {
                paymentDialog.dismiss()
            }
            refreshMethodButtons()
            paymentDialog.show()
            // v0.15.1 (owner photo): the modal wrapped to its
            // content (~290dp on a tablet) and looked different in
            // each orientation — now an explicit width, 90% of the
            // screen capped at 560dp, the SAME rule in portrait and
            // landscape (DialogGeometry). setLayout goes AFTER
            // show(), when the window exists.
            val dm = resources.displayMetrics
            paymentDialog.window?.setLayout(
                DialogGeometry.paymentWidthPx(dm.widthPixels, dm.density),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        cartPanel.findViewById<Button>(R.id.btn_pay).setOnClickListener {
            openPaymentModal()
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
                        val (ref, ticketUrl) = readOrderRef(client, db, uid, password, order.uuid)
                        if (ref != null) {
                            lastReceiptOrder = order
                            lastReceiptRef = ref
                            lastReceipt = buildReceiptBytes(order, ref, ticketUrl)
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
                            if (lastReceipt != null) " Struk bisa dicetak ulang dari halaman Pesanan." else ""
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

        // v0.10.0 (revisi 2): the "Cetak Ulang Struk Terakhir"
        // button is GONE — reprint lives on the Pesanan page, one
        // "Cetak Ulang" per order row (see reprintOrder).
        // v0.12.0 (revisi 2): BERSIHKAN KERANJANG is an icon-only
        // trash button next to BAYAR — tapping it asks for
        // confirmation before the whole cart is cleared.
        cartPanel.findViewById<ImageButton>(R.id.btn_clear).setOnClickListener {
            if (cart.isEmpty()) return@setOnClickListener
            AlertDialog.Builder(this)
                .setTitle("Hapus semua barang di keranjang?")
                .setMessage("Keranjang akan dikosongkan. Tindakan ini tidak bisa dibatalkan.")
                .setPositiveButton("Hapus") { _, _ ->
                    cart.clear()
                    refreshCartView()
                    status.text = "Keranjang dibersihkan."
                }
                .setNegativeButton("Batal", null)
                .show()
        }

        // v0.15.0: no cart bar any more — the sheet's own summary
        // row (tap/drag/chevron) and the landscape FAB open/close
        // the cart; the Pay button is bound in the sheet itself.
        refreshCartView()
        refreshPendingView()
        refreshCustomerView()
        refreshCategoryBar()
        refreshSubcategoryBar()
        // v0.12.0 (revisi 1): restore the grid filter from a
        // rotation before the data binds, so the filter applies
        // to the loaded products (the watcher re-filters).
        pendingSearchQuery?.let {
            searchBox.setText(it)
            pendingSearchQuery = null
        }
        container.addView(view)
        loadCashierData()
    }

    /** Cart line display name: "NS Kempol (Panjang, Doreng, M)". */
    private fun displayName(product: CartProduct): String =
        if (product.variantLabel.isEmpty()) product.name
        else "${product.name} (${product.variantLabel})"

    /**
     * Adds one exact variant to the cart (labelled, so the cart line,
     * the receipt and the Odoo order all show which variant it is).
     * Returns the cart product that was added.
     */
    private fun addVariantToCart(shop: ShopProduct, variant: ShopVariant): CartProduct {
        val labelled = variant.product.copy(variantLabel = shop.variantLabel(variant))
        cart.add(labelled)
        return labelled
    }

    /**
     * Variant picker (v0.4.1): one choice per multi-value attribute
     * (Lengan, Warna, Size). The info line shows how many variants
     * still match and the price; "Tambah" is enabled only when
     * exactly one variant matches. Single-variant templates never
     * reach this dialog — they are added directly.
     * v0.10.0 (revisi 4): each chip shows the remaining stock of
     * its value ("M — 3", "L — 0"); a 0-stock value is greyed out
     * and cannot be picked — standard POS behaviour. Unknown stock
     * shows no suffix and stays pickable.
     * v0.12.0 (revisi 6): the number only, no "sisa" word. */
    private fun showVariantDialog(shop: ShopProduct, onAdded: () -> Unit) {
        val groups = shop.attributeGroups
        if (groups.isEmpty()) {
            val first = shop.variants.firstOrNull() ?: return
            addVariantToCart(shop, first)
            onAdded()
            return
        }
        val selections = mutableMapOf<Long, Long>()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // v0.14.1: dp, not raw pixels — setPadding takes px,
            // so 48/16/48/8 used to render differently on every
            // screen density.
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        // v0.14.0 (Figma match card): the matched-variant line sits
        // on a white radius-16 card, 17sp semibold — e.g. "M,
        // Panjang, Doreng — Rp170.000" when one variant matches.
        val info = TextView(this).apply {
            textSize = 17f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setBackgroundResource(R.drawable.card_bg)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        layout.addView(info)
        val valueButtons = mutableMapOf<Long, Button>()
        // ptavId -> (attributeId, value), for the stock lookup in refreshPicker.
        val buttonValues = mutableMapOf<Long, Pair<Long, VariantValue>>()
        val addButton = Button(this).apply {
            text = "Tambah ke Keranjang"
            textSize = 17f
            minimumHeight = dp(56)
            setBackgroundResource(R.drawable.btn_primary)
            setTextColor(android.graphics.Color.WHITE)
            isEnabled = false
        }

        /** All variants as ProductVariants, WITH stock (v0.10.0). */
        fun allVariants(): List<ProductVariant> =
            shop.variants.map {
                ProductVariant(it.product.id, it.ptavIds, it.product.price, it.qtyAvailable)
            }

        fun variantsForSelection(): List<ProductVariant> =
            VariantSelection.matching(allVariants(), selections)

        fun refreshPicker() {
            // v0.10.0 (revisi 4) + v0.12.0 (revisi 6): each chip
            // shows the remaining stock of the variants carrying
            // that value (given the OTHER current selections):
            // "M — 3", "L — 0" (number only, no "sisa" word). A
            // value with 0 stock is greyed out and cannot be
            // picked — standard POS behaviour. Unknown stock shows
            // no suffix and stays pickable.
            for ((ptavId, button) in valueButtons) {
                val (attributeId, value) = buttonValues[ptavId] ?: continue
                val selected = selections.values.contains(ptavId)
                val qty = VariantSelection.availableQtyForValue(
                    allVariants(), selections, attributeId, ptavId
                )
                val qtySuffix = VariantSelection.qtyText(qty)
                button.text = if (qtySuffix.isEmpty()) value.name
                else "${value.name} — $qtySuffix"
                val outOfStock = qty != null && qty <= 0.0
                button.isEnabled = !outOfStock
                button.alpha = if (outOfStock) 0.5f else 1.0f
                button.setTextColor(
                    if (selected) android.graphics.Color.WHITE
                    else resources.getColor(R.color.pos_chip_text, theme)
                )
                button.setBackgroundResource(
                    if (selected) R.drawable.chip_selected
                    else R.drawable.chip_unselected
                )
            }
            val matched = variantsForSelection()
            val unpicked = groups.filter { !selections.containsKey(it.attributeId) }
            val singleOutOfStock = matched.size == 1 &&
                matched[0].qtyAvailable != null && matched[0].qtyAvailable!! <= 0.0
            // The matched variant's display label for the match
            // card ("M, Panjang, Doreng"), "" when it has none.
            val singleLabel = if (matched.size == 1) {
                val variant = shop.variants.firstOrNull {
                    it.product.id == matched[0].productId
                }
                variant?.let { shop.variantLabel(it) } ?: ""
            } else ""
            info.text = when {
                matched.isEmpty() -> "Kombinasi ini tidak tersedia."
                singleOutOfStock -> "Varian ini habis."
                matched.size == 1 && singleLabel.isNotEmpty() ->
                    "$singleLabel — ${Money.formatRupiah(matched[0].price)}"
                matched.size == 1 -> "Harga: ${Money.formatRupiah(matched[0].price)}"
                unpicked.isEmpty() -> "${matched.size} varian cocok."
                else -> "${matched.size} varian cocok — pilih ${unpicked.joinToString(", ") { it.name }}."
            }
            // "Tambah" stays enabled only when exactly one
            // AVAILABLE variant matches (existing rule + stock).
            addButton.isEnabled = matched.size == 1 && !singleOutOfStock
        }

        for (group in groups) {
            val label = TextView(this).apply {
                text = group.name
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, dp(16), 0, dp(4))
            }
            layout.addView(label)
            // v0.15.3 (owner photos): the chips WRAP onto multiple
            // rows (FlowLayout) — the old single horizontal row cut
            // chips off at the right edge in portrait (4 of 6
            // visible) and squeezed the last chip in landscape so
            // its text wrapped vertically. 12dp between chips, 8dp
            // between rows. No Flexbox library is available to the
            // manual build, so FlowLayout is a small custom
            // ViewGroup (see FlowLayout.kt / FlowRows.kt).
            val row = FlowLayout(this, dp(12), dp(8))
            for (value in group.values) {
                // v0.14.0 (Figma chips): 15sp text, 36dp high.
                // v0.14.1: 16dp horizontal padding + minimumWidth 0
                // (see chipFor — same defects: cramped text, 88dp
                // forced width, ALL CAPS from the old default).
                // v0.15.3 (one pill system): 44dp high, 16dp/8dp
                // padding — same size as the category chips and
                // the "Pelanggan" pill.
                val button = Button(this).apply {
                    text = value.name
                    textSize = 15f
                    minimumHeight = dp(44)
                    minimumWidth = 0
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                }
                button.setOnClickListener {
                    if (selections[group.attributeId] == value.ptavId) {
                        selections.remove(group.attributeId)
                    } else {
                        selections[group.attributeId] = value.ptavId
                    }
                    refreshPicker()
                }
                valueButtons[value.ptavId] = button
                buttonValues[value.ptavId] = Pair(group.attributeId, value)
                // v0.15.3: NO per-chip right margin any more — the
                // old 12dp margin belonged to the single-row layout;
                // FlowLayout's own 12dp gap is the spacing now (a
                // margin here would double it to 24dp). Default
                // WRAP_CONTENT params come from FlowLayout.
                row.addView(button)
            }
            layout.addView(row)
        }
        val addParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(24) }
        addButton.layoutParams = addParams
        layout.addView(addButton)

        lateinit var dialog: AlertDialog
        addButton.setOnClickListener {
            val matched = variantsForSelection()
            if (matched.size != 1) return@setOnClickListener
            // Double-check the stock (the button is disabled for an
            // out-of-stock single match, but never trust the UI alone).
            if (matched[0].qtyAvailable != null && matched[0].qtyAvailable!! <= 0.0) {
                return@setOnClickListener
            }
            val variant = shop.variants.firstOrNull {
                it.product.id == matched[0].productId
            } ?: return@setOnClickListener
            addVariantToCart(shop, variant)
            dialog.dismiss()
            onAdded()
        }
        dialog = AlertDialog.Builder(this)
            .setTitle(shop.name)
            .setView(layout)
            .setNegativeButton("Batal", null)
            .create()
        dialog.show()
        refreshPicker()
    }

    /** Per-line discount dialog: 0–100%, saved to the cart line. */
    private fun showDiscountDialog(line: CartLine, onSaved: () -> Unit) {
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(Receipt.formatQty(line.discount))
            selectAll()
        }
        AlertDialog.Builder(this)
            .setTitle("Diskon — ${line.product.name}")
            .setMessage("Diskon per baris (%, 0–100):")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val pct = input.text.toString().toDoubleOrNull()
                if (pct != null) {
                    cart.setDiscount(line.product.id, pct)
                    onSaved()
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    /** Customer picker: searches res.partner by name/phone (no
     * customer_rank filter — every partner here has rank 0). */
    private fun showCustomerDialog(onChosen: () -> Unit) {
        val dialogView = inflater.inflate(R.layout.dialog_customer, null)
        val searchField = dialogView.findViewById<EditText>(R.id.customer_search)
        val listView = dialogView.findViewById<ListView>(R.id.customer_list)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Pilih Pelanggan")
            .setView(dialogView)
            .setNegativeButton("Batal", null)
            .setNeutralButton("Tanpa pelanggan") { _, _ ->
                selectedPartnerId = -1
                selectedPartnerName = ""
                onChosen()
            }
            .create()
        var results: List<Pair<Long, String>> = emptyList()

        fun render() {
            listView.adapter = ArrayAdapter(
                this, android.R.layout.simple_list_item_1,
                results.map { it.second }
            )
        }

        fun search(query: String) {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) {
                return
            }
            val q = query.trim()
            runBg(onError = {}) {
                val client = OdooClient(url)
                val domain = if (q.isEmpty()) {
                    JSONArray()
                } else {
                    JSONArray().apply {
                        put("|")
                        put(JSONArray().apply {
                            put("name")
                            put("ilike")
                            put(q)
                        })
                        put(JSONArray().apply {
                            put("phone")
                            put("ilike")
                            put(q)
                        })
                    }
                }
                val rows = client.searchRead(
                    db, uid, password, "res.partner",
                    listOf("id", "name", "phone"), domain, limit = 20
                )
                val found = ArrayList<Pair<Long, String>>()
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val phone = row.optOdooString("phone")
                    val label = if (phone.isEmpty()) {
                        row.optOdooString("name")
                    } else {
                        "${row.optOdooString("name")} — $phone"
                    }
                    found.add(Pair(row.getLong("id"), label))
                }
                runOnUiThread {
                    results = found
                    render()
                }
            }
        }

        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                search(s?.toString() ?: "")
            }
        })
        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = results.getOrNull(position) ?: return@setOnItemClickListener
            selectedPartnerId = chosen.first
            selectedPartnerName = chosen.second.substringBefore(" — ")
            onChosen()
            dialog.dismiss()
            // Fetch phone/address/Tax ID for the receipt's Customer
            // block (v0.7.0). Best-effort: the sale works without it.
            fetchPartnerDetails(chosen.first)
        }
        dialog.show()
        search("")
    }

    /** Loads a partner's phone/address/Tax ID for the receipt Customer block (v0.7.0). Best-effort only. */
    private fun fetchPartnerDetails(partnerId: Long) {
        val url = prefs.serverUrl
        val db = prefs.database
        val uid = prefs.uid
        val password = sessionPassword
        if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) return
        runBg(onError = {}) {
            try {
                val client = OdooClient(url)
                val rows = client.searchRead(
                    db, uid, password, "res.partner",
                    listOf("phone", "street", "street2", "city", "zip", "vat"),
                    odooDomain(Triple("id", "=", partnerId)), limit = 1
                )
                if (rows.length() > 0) {
                    val row = rows.getJSONObject(0)
                    val address = listOf(
                        row.optOdooString("street"),
                        row.optOdooString("street2"),
                        listOf(row.optOdooString("city"), row.optOdooString("zip"))
                            .filter { it.isNotBlank() }.joinToString(" ")
                    ).filter { it.isNotBlank() }.joinToString("\n")
                    selectedPartnerPhone = row.optOdooString("phone")
                    selectedPartnerAddress = address
                    selectedPartnerVat = row.optOdooString("vat")
                }
            } catch (_: Exception) {
                // Best-effort only — the receipt prints without it.
            }
        }
    }

    /**
     * Read-only list of this session's orders (paid / draft / done).
     * v0.10.0 (revisi 2): each row has its own "Cetak Ulang" button
     * that reprints THAT order's receipt (see reprintOrder) — the
     * old "Cetak Ulang Struk Terakhir" cart button is gone.
     * v0.10.0 (revisi 6): the list is cached, so the page still
     * shows the last-known orders when offline (with the banner).
     * v0.11.0: two tabs — "Pesanan Kasir" (pos.order of the open
     * session) and "Pesanan Web" (sale.order from the website,
     * grouped: perlu diproses / menunggu pembayaran / terkirim /
     * dibatalkan; tapping a web order opens its detail with
     * customer info + packing-slip print). The bell opens this
     * page straight on the Web tab (showWebTab = true); web
     * orders need no open POS session.
     */
    private fun showSessionOrders(showWebTab: Boolean = pendingSessionOrdersWebTab) {
        // v0.15.2: consume the bell's pending web-tab flag (see the
        // field's comment) so a later visit opens on the Kasir tab.
        pendingSessionOrdersWebTab = false
        titleView.text = "Pesanan"
        val view = inflater.inflate(R.layout.screen_session_orders, container, false)
        val status = view.findViewById<TextView>(R.id.status_text)
        val offlineText = view.findViewById<TextView>(R.id.offline_text)
        val listView = view.findViewById<ListView>(R.id.list_orders)
        val webScroll = view.findViewById<View>(R.id.web_scroll)
        val webList = view.findViewById<LinearLayout>(R.id.web_list)
        val tabKasir = view.findViewById<Button>(R.id.btn_tab_kasir)
        val tabWeb = view.findViewById<Button>(R.id.btn_tab_web)
        var orders: List<SessionOrder> = emptyList()
        var webTab = showWebTab
        var kasirStatusText = "Memuat pesanan sesi…"

        fun webStatusText(): String {
            val error = webOrdersError
            if (error != null) {
                return "Pesanan web tidak bisa dimuat: $error"
            }
            if (webOrders.isEmpty()) return "Belum ada pesanan web."
            val need = WebOrders.badgeCount(webOrders)
            return "${webOrders.size} pesanan web — $need perlu diproses — ketuk untuk melihat detail pelanggan."
        }

        fun updateStatus() {
            status.text = if (webTab) webStatusText() else kasirStatusText
        }

        fun renderOrders() {
            listView.adapter = object : BaseAdapter() {
                override fun getCount(): Int = orders.size
                override fun getItem(position: Int): Any = orders[position]
                override fun getItemId(position: Int): Long = orders[position].id
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val rowView = convertView
                        ?: inflater.inflate(R.layout.item_session_order, parent, false)
                    val order = orders[position]
                    val partner = if (order.partnerName.isEmpty()) "" else " — ${order.partnerName}"
                    rowView.findViewById<TextView>(R.id.order_text).text =
                        "${order.ref} — ${Money.formatRupiah(order.total)} (${order.state})$partner"
                    // v0.15.2: the reprint control is an ImageButton
                    // (print icon) now, not a text Button.
                    rowView.findViewById<ImageButton>(R.id.btn_reprint_order).setOnClickListener {
                        reprintOrder(order, status)
                    }
                    return rowView
                }
            }
        }

        /** Rebuilds the grouped web-order list (v0.11.0). */
        fun renderWeb() {
            webList.removeAllViews()
            val sorted = WebOrders.sortForDisplay(webOrders)
            var firstGroup = true
            for (group in listOf(
                WebGroup.TO_PROCESS, WebGroup.WAITING_PAYMENT,
                WebGroup.DONE, WebGroup.CANCELLED
            )) {
                val inGroup = sorted.filter { WebOrders.group(it) == group }
                if (inGroup.isEmpty()) continue
                val header = TextView(this).apply {
                    text = "${WebOrders.groupLabel(group)} (${inGroup.size})"
                    textSize = 15f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    // v0.14.1: dp, not raw pixels.
                    setPadding(dp(4), if (firstGroup) 0 else dp(24), dp(4), dp(8))
                }
                webList.addView(header)
                firstGroup = false
                for (order in inGroup) {
                    val rowView = inflater.inflate(R.layout.item_web_order, webList, false)
                    val wibDate = Attendance.formatWibShort(order.dateOrder)
                    val dateText = if (wibDate.isNotEmpty()) wibDate else order.dateOrder
                    val customer = if (order.partnerName.isEmpty()) "" else " — ${order.partnerName}"
                    rowView.findViewById<TextView>(R.id.web_order_text).text =
                        "${order.ref} — ${Money.formatRupiah(order.total)}"
                    rowView.findViewById<TextView>(R.id.web_order_sub).text =
                        "$dateText$customer"
                    val pill = rowView.findViewById<TextView>(R.id.web_order_pill)
                    pill.text = WebOrders.statusPill(order)
                    if (group == WebGroup.TO_PROCESS) {
                        pill.setBackgroundResource(R.drawable.chip_selected)
                        pill.setTextColor(android.graphics.Color.WHITE)
                    } else {
                        pill.setBackgroundResource(R.drawable.chip_unselected)
                        pill.setTextColor(resources.getColor(R.color.pos_chip_text, theme))
                    }
                    if (group == WebGroup.CANCELLED) rowView.alpha = 0.5f
                    rowView.setOnClickListener { showWebOrderDetail(order) }
                    val params = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, 0, 0, dp(8)) }
                    webList.addView(rowView, params)
                }
            }
        }

        fun renderTabs() {
            // v0.14.0 (Figma segmented control): blue selected
            // segment, white unselected segment on the Grey6 track.
            fun styleTab(button: Button, selected: Boolean) {
                button.setBackgroundResource(
                    if (selected) R.drawable.seg_selected else R.drawable.seg_unselected
                )
                button.setTextColor(
                    if (selected) android.graphics.Color.WHITE
                    else resources.getColor(R.color.pos_chip_text, theme)
                )
            }
            styleTab(tabKasir, !webTab)
            styleTab(tabWeb, webTab)
            listView.visibility = if (webTab) View.GONE else View.VISIBLE
            webScroll.visibility = if (webTab) View.VISIBLE else View.GONE
            updateStatus()
            if (webTab) renderWeb() else renderOrders()
        }

        fun load() {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank() || openSessionId <= 0
            ) {
                kasirStatusText = "Tidak ada sesi POS yang terbuka."
                updateStatus()
                return
            }
            kasirStatusText = "Memuat pesanan sesi…"
            updateStatus()
            runBg(onError = { e ->
                // Offline fallback (v0.10.0, revisi 6): show the
                // last-known orders for this session from the cache.
                val cached = readCacheData()
                if (cached != null && cached.sessionId == openSessionId &&
                    cached.orders.isNotEmpty()
                ) {
                    orders = cached.orders
                    offlineText.text = DataCache.offlineBannerText(cached.cachedAt)
                    offlineText.visibility = View.VISIBLE
                    kasirStatusText = "${cached.orders.size} pesanan (dari cache) — ketuk untuk melihat isinya."
                    renderOrders()
                    updateStatus()
                } else {
                    kasirStatusText = friendlyError(e)
                    updateStatus()
                }
            }) {
                val client = OdooClient(url)
                val rows = client.searchRead(
                    db, uid, password, "pos.order",
                    listOf("id", "name", "pos_reference", "date_order", "amount_total", "state", "partner_id"),
                    odooDomain(Triple("session_id", "=", openSessionId)),
                    limit = 100
                )
                val loaded = ArrayList<SessionOrder>()
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val partnerRef = row.optJSONArray("partner_id")
                    loaded.add(
                        SessionOrder(
                            id = row.getLong("id"),
                            ref = row.optOdooString("pos_reference").ifEmpty { row.optOdooString("name") },
                            dateOrder = row.optOdooString("date_order"),
                            total = row.optDouble("amount_total"),
                            state = row.optOdooString("state"),
                            partnerName = if (partnerRef != null && partnerRef.length() > 1) {
                                partnerRef.optString(1)
                            } else {
                                ""
                            }
                        )
                    )
                }
                loaded.sortByDescending { it.dateOrder }
                // Refresh the cached orders so this page works
                // offline too (v0.10.0, revisi 6).
                cachedOrders = loaded
                val existing = readCacheData()
                if (existing != null) {
                    saveCacheData(existing.copy(orders = loaded))
                }
                runOnUiThread {
                    orders = loaded
                    offlineText.visibility = View.GONE
                    kasirStatusText = if (loaded.isEmpty()) {
                        "Belum ada pesanan di sesi ini."
                    } else {
                        "${loaded.size} pesanan di sesi ${openSessionName ?: ""} — ketuk untuk melihat isinya."
                    }
                    renderOrders()
                    updateStatus()
                }
            }
        }

        /**
         * Web orders for this page (v0.11.0): refreshes the bell
         * count too. Best-effort — when the service account
         * cannot read sale.order, the cached list stays and the
         * Web tab explains why (see webStatusText).
         */
        fun loadWebOrders() {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank()
            ) {
                return
            }
            runBg(onError = { e ->
                val cached = readCacheData()
                if (cached != null && cached.webOrders.isNotEmpty()) {
                    webOrders = cached.webOrders
                    webOrdersError = null
                    offlineText.text = DataCache.offlineBannerText(cached.cachedAt)
                    offlineText.visibility = View.VISIBLE
                } else {
                    webOrdersError = friendlyError(e)
                }
                refreshBell()
                renderTabs()
            }) {
                val client = OdooClient(url)
                val loaded = fetchWebOrders(client)
                webOrders = loaded
                webOrdersError = null
                val existing = readCacheData()
                if (existing != null) {
                    saveCacheData(existing.copy(webOrders = loaded))
                }
                runOnUiThread {
                    offlineText.visibility = View.GONE
                    refreshBell()
                    renderTabs()
                }
            }
        }

        tabKasir.setOnClickListener {
            webTab = false
            renderTabs()
        }
        tabWeb.setOnClickListener {
            webTab = true
            renderTabs()
        }
        listView.setOnItemClickListener { _, _, position, _ ->
            val order = orders.getOrNull(position) ?: return@setOnItemClickListener
            showOrderDetail(order)
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
        renderTabs()
        load()
        loadWebOrders()
    }

    /**
     * Reprints ONE session order's receipt (v0.10.0, revisi 2): the
     * order's lines + payments + access token are read from Odoo,
     * the receipt is rebuilt with the app's own design (the same
     * builder the sale used), and printed over Bluetooth. The QR
     * prints when the order has an access token, as before.
     */
    private fun reprintOrder(order: SessionOrder, status: TextView) {
        val url = prefs.serverUrl
        val db = prefs.database
        val uid = prefs.uid
        val password = sessionPassword
        if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) {
            status.text = "Sesi login tidak lengkap — silakan login ulang."
            return
        }
        val mac = prefs.printerMac
        if (mac.isNullOrBlank()) {
            status.text = "Printer belum dipilih — atur di Setting Printer."
            return
        }
        status.text = "Mencetak ulang struk ${order.ref}…"
        runBg(onError = { e ->
            status.text = "Cetak ulang gagal: ${friendlyError(e)}"
        }) {
            val client = OdooClient(url)
            val orderRows = client.searchRead(
                db, uid, password, "pos.order",
                listOf(
                    "id", "name", "pos_reference", "date_order",
                    "amount_total", "state", "partner_id", "access_token"
                ),
                odooDomain(Triple("id", "=", order.id)), limit = 1
            )
            if (orderRows.length() == 0) {
                runOnUiThread { status.text = "Pesanan ${order.ref} tidak ditemukan di Odoo." }
                return@runBg
            }
            val header = orderRows.getJSONObject(0)
            val token = header.optOdooString("access_token").takeIf { it.isNotEmpty() }
            val base = (prefs.serverUrl ?: "").trimEnd('/')
            val ticketUrl = if (token != null && base.isNotEmpty()) {
                "$base/pos/ticket/validate?access_token=$token"
            } else {
                null
            }
            val lineRows = client.searchRead(
                db, uid, password, "pos.order.line",
                listOf("full_product_name", "qty", "price_unit", "discount"),
                odooDomain(Triple("order_id", "=", order.id)), limit = 100
            )
            val lines = ArrayList<PendingLine>()
            for (i in 0 until lineRows.length()) {
                val row = lineRows.getJSONObject(i)
                lines.add(
                    PendingLine(
                        productId = 0L,
                        name = row.optOdooString("full_product_name"),
                        qty = row.optDouble("qty"),
                        price = row.optDouble("price_unit"),
                        taxIds = emptyList(),
                        uomId = 1L,
                        discount = row.optDouble("discount", 0.0)
                    )
                )
            }
            // Payments: method name + tendered (best-effort — the
            // receipt prints with the total as tendered when the
            // payment rows cannot be read).
            var methodName = ""
            var isCash = false
            var tendered = header.optDouble("amount_total")
            try {
                val payRows = client.searchRead(
                    db, uid, password, "pos.payment",
                    listOf("amount", "payment_method_id"),
                    odooDomain(Triple("pos_order_id", "=", order.id)), limit = 10
                )
                var paid = 0.0
                for (i in 0 until payRows.length()) {
                    val row = payRows.getJSONObject(i)
                    paid += row.optDouble("amount")
                    if (methodName.isEmpty()) {
                        val methodRef = row.optJSONArray("payment_method_id")
                        if (methodRef != null && methodRef.length() > 1) {
                            methodName = methodRef.optString(1)
                            isCash = methodName.equals("Cash", ignoreCase = true) ||
                                methodName.equals("Tunai", ignoreCase = true)
                        }
                    }
                }
                if (paid > 0) tendered = paid
            } catch (_: Exception) {
                // Best-effort only.
            }
            val total = header.optDouble("amount_total")
            val change = if (isCash) (tendered - total).coerceAtLeast(0.0) else 0.0
            val partnerRef = header.optJSONArray("partner_id")
            val partnerName = if (partnerRef != null && partnerRef.length() > 1) {
                partnerRef.optString(1)
            } else {
                order.partnerName
            }
            val pending = PendingOrder(
                uuid = "reprint-${order.id}",
                sessionId = openSessionId,
                configId = prefs.posConfigId,
                companyId = prefs.companyId,
                userId = uid,
                total = total,
                tendered = tendered,
                change = change,
                methodId = -1L,
                methodName = methodName.ifEmpty { "—" },
                isCash = isCash,
                dateOrder = header.optOdooString("date_order").ifEmpty { order.dateOrder },
                lines = lines,
                createdAt = System.currentTimeMillis(),
                partnerId = if (partnerRef != null && partnerRef.length() > 0) {
                    partnerRef.getLong(0)
                } else {
                    -1L
                },
                partnerName = partnerName
            )
            if (receiptLogoRaster == null) receiptLogoRaster = buildReceiptLogoRaster()
            val bytes = buildReceiptBytes(pending, order.ref, ticketUrl)
            lastReceipt = bytes
            lastReceiptOrder = pending
            lastReceiptRef = order.ref
            val err = tryPrint(mac, bytes)
            runOnUiThread {
                status.text = if (err == null) {
                    "Struk ${order.ref} tercetak ulang."
                } else {
                    "Cetak ulang gagal: $err"
                }
            }
        }
    }

    /** Read-only detail of one session order (lines + totals). */
    private fun showOrderDetail(order: SessionOrder) {
        titleView.text = "Detail Pesanan"
        val view = inflater.inflate(R.layout.screen_order_detail, container, false)
        val header = view.findViewById<TextView>(R.id.order_header)
        val linesView = view.findViewById<TextView>(R.id.order_lines)
        header.text = "${order.ref}\n${order.dateOrder} — ${order.state}\n" +
            "Total: ${Money.formatRupiah(order.total)}" +
            if (order.partnerName.isEmpty()) "" else "\nPelanggan: ${order.partnerName}"
        linesView.text = "Memuat isi pesanan…"

        val url = prefs.serverUrl
        val db = prefs.database
        val uid = prefs.uid
        val password = sessionPassword
        if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 || password.isNullOrBlank()) {
            linesView.text = "Sesi login tidak lengkap — silakan login ulang."
        } else {
            runBg(onError = { e -> linesView.text = friendlyError(e) }) {
                val client = OdooClient(url)
                val rows = client.searchRead(
                    db, uid, password, "pos.order.line",
                    listOf("full_product_name", "qty", "price_unit", "discount", "price_subtotal_incl"),
                    odooDomain(Triple("order_id", "=", order.id)),
                    limit = 100
                )
                val text = StringBuilder()
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val disc = row.optDouble("discount", 0.0)
                    text.append(
                        "${Receipt.formatQty(row.optDouble("qty"))} x " +
                            "${row.optOdooString("full_product_name")} — " +
                            Money.formatRupiah(row.optDouble("price_subtotal_incl"))
                    )
                    if (disc > 0) text.append(" (Diskon ${Receipt.formatQty(disc)}%)")
                    text.append("\n")
                }
                runOnUiThread {
                    linesView.text = if (text.isEmpty()) {
                        "Pesanan ini tidak punya baris."
                    } else {
                        text.toString()
                    }
                }
            }
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.SESSION_ORDERS)
        }
        container.addView(view)
    }

    /**
     * Updates the bell badge in the cashier header (v0.11.0): the
     * number of web orders that still need processing. Hidden
     * when the count is 0; "99+" above 99. No-op when the cashier
     * screen is not showing (bellBadgeView is null then).
     */
    private fun refreshBell() {
        val badge = bellBadgeView ?: return
        val count = WebOrders.badgeCount(webOrders)
        if (count > 0) {
            badge.text = if (count > 99) "99+" else count.toString()
            badge.visibility = View.VISIBLE
        } else {
            badge.visibility = View.GONE
        }
    }

    /**
     * Loads the website orders (sale.order) with customer details
     * and lines (v0.11.0). Three read-only calls: the orders, one
     * bulk res.partner read (billing + shipping partners), one
     * bulk sale.order.line read. Read-only — no state is changed.
     *
     * BEST-EFFORT (see WebOrder.kt): the cashier service account
     * may not have sale.order read access, in which case this
     * throws and the caller shows a status instead of failing
     * the cashier. Must be called from a background thread.
     */
    private fun fetchWebOrders(client: OdooClient): List<WebOrder> {
        val db = prefs.database ?: return emptyList()
        val uid = prefs.uid
        val password = sessionPassword ?: return emptyList()
        val rows = client.searchRead(
            db, uid, password, "sale.order",
            listOf(
                "id", "name", "date_order", "state", "delivery_status",
                "amount_total", "partner_id", "partner_shipping_id"
            ),
            JSONArray(), limit = 100
        )
        fun inDomain(field: String, ids: Collection<Long>): JSONArray {
            val arr = JSONArray()
            for (id in ids) arr.put(id)
            return JSONArray().apply {
                put(JSONArray().apply {
                    put(field)
                    put("in")
                    put(arr)
                })
            }
        }
        // Billing + shipping partners, in bulk.
        val partnerIds = LinkedHashSet<Long>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            row.optJSONArray("partner_id")?.let {
                if (it.length() > 0) partnerIds.add(it.getLong(0))
            }
            row.optJSONArray("partner_shipping_id")?.let {
                if (it.length() > 0) partnerIds.add(it.getLong(0))
            }
        }
        val customersById = mutableMapOf<Long, WebCustomer>()
        if (partnerIds.isNotEmpty()) {
            val pRows = client.searchRead(
                db, uid, password, "res.partner",
                listOf(
                    "id", "name", "phone", "email", "street",
                    "street2", "city", "zip", "country_id"
                ),
                inDomain("id", partnerIds), limit = 100
            )
            for (i in 0 until pRows.length()) {
                val p = pRows.getJSONObject(i)
                val countryRef = p.optJSONArray("country_id")
                customersById[p.getLong("id")] = WebCustomer(
                    name = p.optOdooString("name"),
                    phone = p.optOdooString("phone"),
                    email = p.optOdooString("email"),
                    street = p.optOdooString("street"),
                    street2 = p.optOdooString("street2"),
                    city = p.optOdooString("city"),
                    zip = p.optOdooString("zip"),
                    country = if (countryRef != null && countryRef.length() > 1) {
                        countryRef.optString(1)
                    } else {
                        ""
                    }
                )
            }
        }
        // Order lines, in bulk (one call for all orders).
        val orderIds = ArrayList<Long>()
        for (i in 0 until rows.length()) orderIds.add(rows.getJSONObject(i).getLong("id"))
        val linesByOrder = mutableMapOf<Long, MutableList<WebOrderLine>>()
        if (orderIds.isNotEmpty()) {
            val lineRows = client.searchRead(
                db, uid, password, "sale.order.line",
                listOf(
                    "order_id", "name", "product_uom_qty",
                    "price_unit", "price_subtotal"
                ),
                inDomain("order_id", orderIds), limit = 500
            )
            for (i in 0 until lineRows.length()) {
                val l = lineRows.getJSONObject(i)
                val orderRef = l.optJSONArray("order_id") ?: continue
                if (orderRef.length() == 0) continue
                linesByOrder.getOrPut(orderRef.getLong(0)) { ArrayList() }.add(
                    WebOrderLine(
                        name = l.optOdooString("name"),
                        qty = l.optDouble("product_uom_qty"),
                        price = l.optDouble("price_unit"),
                        subtotal = l.optDouble("price_subtotal")
                    )
                )
            }
        }
        val out = ArrayList<WebOrder>()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val partnerRef = row.optJSONArray("partner_id")
            val partnerId = if (partnerRef != null && partnerRef.length() > 0) {
                partnerRef.getLong(0)
            } else {
                -1L
            }
            val partnerName = if (partnerRef != null && partnerRef.length() > 1) {
                partnerRef.optString(1)
            } else {
                ""
            }
            val shipRef = row.optJSONArray("partner_shipping_id")
            val shipId = if (shipRef != null && shipRef.length() > 0) {
                shipRef.getLong(0)
            } else {
                partnerId
            }
            val billing = customersById[partnerId]
            val shipping = customersById[shipId] ?: billing
            out.add(
                WebOrder(
                    id = row.getLong("id"),
                    ref = row.optOdooString("name"),
                    dateOrder = row.optOdooString("date_order"),
                    state = row.optOdooString("state"),
                    deliveryStatus = row.optOdooString("delivery_status"),
                    total = row.optDouble("amount_total"),
                    partnerId = partnerId,
                    partnerName = partnerName,
                    customer = WebCustomer(
                        name = billing?.name ?: partnerName,
                        phone = shipping?.phone ?: "",
                        email = shipping?.email ?: "",
                        street = shipping?.street ?: "",
                        street2 = shipping?.street2 ?: "",
                        city = shipping?.city ?: "",
                        zip = shipping?.zip ?: "",
                        country = shipping?.country ?: ""
                    ),
                    lines = linesByOrder[row.getLong("id")] ?: emptyList()
                )
            )
        }
        return out
    }

    /** Detail of one web order (dialog) with customer info + a packing-slip print action (v0.11.0). */
    private fun showWebOrderDetail(order: WebOrder) {
        val dialog = Dialog(this)
        val view = inflater.inflate(R.layout.dialog_web_order, null)
        val header = view.findViewById<TextView>(R.id.web_detail_header)
        val customerView = view.findViewById<TextView>(R.id.web_detail_customer)
        val linesView = view.findViewById<TextView>(R.id.web_detail_lines)
        val totalView = view.findViewById<TextView>(R.id.web_detail_total)
        val status = view.findViewById<TextView>(R.id.web_detail_status)
        var current = order

        fun renderDetail() {
            val wibDate = Attendance.formatWib(current.dateOrder)
            header.text = "${current.ref}\n" +
                (if (wibDate.isNotEmpty()) "$wibDate — " else "") +
                WebOrders.statusPill(current)
            val customer = current.customer
            val customerText = StringBuilder()
            val customerName = customer.name.ifEmpty { current.partnerName }
            if (customerName.isNotBlank()) customerText.append("Pelanggan: $customerName\n")
            if (customer.phone.isNotBlank()) customerText.append("Telp: ${customer.phone}\n")
            if (customer.email.isNotBlank()) customerText.append("Email: ${customer.email}\n")
            for (line in customer.addressLines()) customerText.append("$line\n")
            customerView.text = if (customerText.isEmpty()) {
                "Pelanggan: — (tidak ada data pelanggan)"
            } else {
                customerText.toString().trimEnd('\n')
            }
            if (current.lines.isEmpty()) {
                linesView.text = "Isi pesanan belum termuat — hubungkan internet lalu buka lagi detail ini."
            } else {
                val text = StringBuilder()
                for (line in current.lines) {
                    text.append(
                        "${Receipt.formatQty(line.qty)} x ${line.name} — " +
                            Money.formatRupiah(line.subtotal) + "\n"
                    )
                }
                linesView.text = text.toString().trimEnd('\n')
            }
            totalView.text = "Total: ${Money.formatRupiah(current.total)}"
            status.text = ""
        }
        renderDetail()

        // Lines are normally already loaded by fetchWebOrders; this
        // is only a safety net for orders restored from an old
        // cache without lines.
        if (current.lines.isEmpty()) {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (!url.isNullOrBlank() && !db.isNullOrBlank() && uid > 0 && !password.isNullOrBlank()) {
                runBg(onError = { /* keep the "belum termuat" note */ }) {
                    val client = OdooClient(url)
                    val rows = client.searchRead(
                        db, uid, password, "sale.order.line",
                        listOf("name", "product_uom_qty", "price_unit", "price_subtotal"),
                        odooDomain(Triple("order_id", "=", current.id)),
                        limit = 100
                    )
                    val loaded = ArrayList<WebOrderLine>()
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        loaded.add(
                            WebOrderLine(
                                name = row.optOdooString("name"),
                                qty = row.optDouble("product_uom_qty"),
                                price = row.optDouble("price_unit"),
                                subtotal = row.optDouble("price_subtotal")
                            )
                        )
                    }
                    if (loaded.isNotEmpty()) {
                        current = current.copy(lines = loaded)
                        // Keep the cached copy in sync too.
                        webOrders = webOrders.map {
                            if (it.id == current.id) current else it
                        }
                        runOnUiThread { renderDetail() }
                    }
                }
            }
        }

        view.findViewById<Button>(R.id.btn_print_web_slip).setOnClickListener {
            printWebSlip(current, status)
        }
        view.findViewById<Button>(R.id.btn_close_web_detail).setOnClickListener {
            dialog.dismiss()
        }
        dialog.setContentView(view)
        dialog.setCancelable(true)
        dialog.show()
    }

    /**
     * Prints a web order's PACKING SLIP (v0.11.0) — clearly marked
     * "PESANAN WEB / bukan struk penjualan", built by
     * Receipt.buildWebSlip. Read-only: nothing in Odoo changes.
     */
    private fun printWebSlip(order: WebOrder, status: TextView) {
        val mac = prefs.printerMac
        if (mac.isNullOrBlank()) {
            status.text = "Printer belum dipilih — atur di Setting Printer."
            return
        }
        status.text = "Mencetak slip ${order.ref}…"
        runBg(onError = { e ->
            status.text = "Cetak slip gagal: ${friendlyError(e)}"
        }) {
            if (receiptLogoRaster == null) receiptLogoRaster = buildReceiptLogoRaster()
            val bytes = Receipt.buildWebSlip(
                order,
                prefs.companyName ?: "Distro SaJa",
                prefs.paperWidth,
                prefs.currentReceiptInfo(),
                design = prefs.receiptDesignSettings,
                logoRaster = receiptLogoRaster
            )
            val err = tryPrint(mac, bytes)
            runOnUiThread {
                status.text = if (err == null) {
                    "Slip ${order.ref} tercetak."
                } else {
                    "Cetak slip gagal: $err"
                }
            }
        }
    }

    /**
     * Attendance (Absensi) — real, using standard Odoo models.
     *
     * - Employees: from pos.session.load_data (v0.7.1) — a direct
     *   hr.employee read fails for the cashier service account.
     * - hr.attendance: one record per check-in; check_out empty while
     *   the employee is checked in. Datetimes are UTC in Odoo, shown
     *   in WIB here (see Attendance.kt).
     *
     * The write (create on check-in, write on check-out) happens only
     * from the owner's tap in this screen — never from development or
     * testing. Employee identification is a plain selection list;
     * the cashier logged in with a PIN (v0.7.0) is marked "— Anda"
     * in the list.
     */
    private fun showAttendance() {
        titleView.text = "Absensi — ${Attendance.todayLabelWib()}"
        val view = inflater.inflate(R.layout.screen_attendance, container, false)
        val status = view.findViewById<TextView>(R.id.status_text)
        val listView = view.findViewById<ListView>(R.id.list_employees)
        var employees: List<EmployeeAttendance> = emptyList()
        // v0.14.0: the card adapter is built inside load() (declared
        // first) but its buttons call doCheckIn/doCheckOut (declared
        // later, because THEY call load() back after recording).
        // Kotlin local funs cannot forward-reference each other, so
        // the buttons go through these refs, assigned right after
        // those funs are declared — before load() is ever invoked.
        var checkInAction: (EmployeeAttendance) -> Unit = {}
        var checkOutAction: (EmployeeAttendance) -> Unit = {}

        fun load() {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank()
            ) {
                status.text = "Sesi login tidak lengkap — silakan login ulang."
                showScreen(Routes.LOGIN)
                return
            }
            status.text = "Memuat daftar karyawan…"
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                // v0.7.1: the employee list comes from
                // pos.session.load_data, like the PIN screen — a
                // direct hr.employee read fails for the cashier
                // service account (no HR Officer group). The
                // hr.attendance reads below are allowed for it.
                val configId = prefs.posConfigId
                val loadedEmployees = if (configId > 0) {
                    loadPosEmployees(client, db, uid, password, configId)
                } else {
                    null
                }
                val empRows = loadedEmployees?.employees ?: emptyList()
                val todayStart = Attendance.todayStartUtcString()
                val loaded = ArrayList<EmployeeAttendance>()
                for (emp in empRows) {
                    val empId = emp.employeeId
                    val attRows = client.searchRead(
                        db, uid, password, "hr.attendance",
                        listOf("id", "check_in", "check_out"),
                        odooDomain(
                            Triple("employee_id", "=", empId),
                            Triple("check_in", ">=", todayStart)
                        ),
                        limit = 10
                    )
                    val triples = ArrayList<Triple<Long, String, String>>()
                    for (k in 0 until attRows.length()) {
                        val a = attRows.getJSONObject(k)
                        triples.add(
                            Triple(
                                a.getLong("id"),
                                a.optOdooString("check_in"),
                                a.optOdooString("check_out")
                            )
                        )
                    }
                    loaded.add(
                        Attendance.buildEmployee(
                            empId,
                            emp.name,
                            emp.jobTitle,
                            // load_data has no attendance_state;
                            // buildEmployee trusts the open record.
                            "",
                            triples
                        )
                    )
                }
                loaded.sortBy { it.name.lowercase() }
                runOnUiThread {
                    employees = loaded
                    status.text = if (loadedEmployees == null) {
                        "Belum ada sesi POS yang terbuka, jadi daftar karyawan " +
                            "tidak bisa dimuat. Buka dulu sesinya di POS web Odoo."
                    } else if (loaded.isEmpty()) {
                        "Tidak ada karyawan aktif di Odoo."
                    } else {
                        "Ketuk nama karyawan untuk Check In / Check Out."
                    }
                    // v0.14.0 (Figma "04 — Absensi"): card rows
                    // (item_attendance_row.xml) — avatar + name +
                    // role + status pill + inline Check In/Out
                    // button. Tapping the row still opens the
                    // detail dialog (see below); the button acts
                    // directly. The worked-time detail lives in
                    // that dialog, as before.
                    listView.adapter = object : BaseAdapter() {
                        override fun getCount(): Int = loaded.size
                        override fun getItem(position: Int): Any = loaded[position]
                        override fun getItemId(position: Int): Long = loaded[position].id
                        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                            val rowView = convertView
                                ?: inflater.inflate(R.layout.item_attendance_row, parent, false)
                            val emp = loaded[position]
                            // The cashier logged in with a PIN
                            // (v0.7.0) is marked.
                            val you = if (emp.id == prefs.cashierEmployeeId) " — Anda" else ""
                            rowView.findViewById<TextView>(R.id.att_avatar).text =
                                emp.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                            rowView.findViewById<TextView>(R.id.att_name).text = "${emp.name}$you"
                            val roleView = rowView.findViewById<TextView>(R.id.att_role)
                            if (emp.jobTitle.isEmpty()) {
                                roleView.visibility = View.GONE
                            } else {
                                roleView.visibility = View.VISIBLE
                                roleView.text = emp.jobTitle
                            }
                            val pill = rowView.findViewById<TextView>(R.id.att_status)
                            val action = rowView.findViewById<Button>(R.id.att_action)
                            when {
                                emp.isCheckedIn -> {
                                    pill.text = "Masuk ${Attendance.formatWib(emp.todayCheckIn)}"
                                    pill.setBackgroundResource(R.drawable.pill_green)
                                    pill.setTextColor(android.graphics.Color.WHITE)
                                    action.text = "Check Out"
                                    action.setBackgroundResource(R.drawable.btn_primary)
                                    action.setOnClickListener { checkOutAction(emp) }
                                }
                                emp.todayCheckOut.isNotEmpty() -> {
                                    pill.text = "Pulang ${Attendance.formatWib(emp.todayCheckOut)}"
                                    pill.setBackgroundResource(R.drawable.chip_selected)
                                    pill.setTextColor(android.graphics.Color.WHITE)
                                    action.text = "Check In"
                                    action.setBackgroundResource(R.drawable.btn_success)
                                    action.setOnClickListener { checkInAction(emp) }
                                }
                                else -> {
                                    pill.text = "Belum masuk"
                                    pill.setBackgroundResource(R.drawable.chip_unselected)
                                    pill.setTextColor(resources.getColor(R.color.pos_text_secondary, theme))
                                    action.text = "Check In"
                                    action.setBackgroundResource(R.drawable.btn_success)
                                    action.setOnClickListener { checkInAction(emp) }
                                }
                            }
                            return rowView
                        }
                    }
                }
            }
        }

        fun doCheckIn(emp: EmployeeAttendance) {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank()
            ) return
            status.text = "Mencatat Check In ${emp.name}…"
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                val values = JSONObject().apply {
                    put("employee_id", emp.id)
                    put("check_in", Attendance.nowUtcString())
                }
                client.executeKw(
                    db, uid, password, "hr.attendance", "create",
                    JSONArray().put(values)
                )
                runOnUiThread {
                    status.text = "${emp.name} Check In tercatat."
                    load()
                }
            }
        }

        fun doCheckOut(emp: EmployeeAttendance) {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank() || emp.openRecordId <= 0
            ) return
            status.text = "Mencatat Check Out ${emp.name}…"
            runBg(onError = { e -> status.text = friendlyError(e) }) {
                val client = OdooClient(url)
                val values = JSONObject().apply {
                    put("check_out", Attendance.nowUtcString())
                }
                client.executeKw(
                    db, uid, password, "hr.attendance", "write",
                    JSONArray()
                        .put(JSONArray().put(emp.openRecordId))
                        .put(values)
                )
                runOnUiThread {
                    status.text = "${emp.name} Check Out tercatat."
                    load()
                }
            }
        }

        // Wire the card buttons (see the checkInAction /
        // checkOutAction note above) — assigned here, before load()
        // is invoked at the end of showAttendance.
        checkInAction = { emp -> doCheckIn(emp) }
        checkOutAction = { emp -> doCheckOut(emp) }

        listView.setOnItemClickListener { _, _, position, _ ->
            val emp = employees.getOrNull(position) ?: return@setOnItemClickListener
            val dialog = AlertDialog.Builder(this)
                .setTitle(emp.name)
                .setMessage(
                    if (emp.isCheckedIn) {
                        "Masuk: ${Attendance.formatWib(emp.todayCheckIn)} WIB\n" +
                            "Sudah bekerja: ${Attendance.formatDuration(Attendance.workedMinutes(emp))}"
                    } else if (emp.todayCheckOut.isNotEmpty()) {
                        "Masuk: ${Attendance.formatWib(emp.todayCheckIn)} WIB\n" +
                            "Pulang: ${Attendance.formatWib(emp.todayCheckOut)} WIB\n" +
                            "Total bekerja: ${Attendance.formatDuration(Attendance.workedMinutes(emp))}"
                    } else {
                        "Belum absen hari ini."
                    }
                )
            if (emp.isCheckedIn) {
                dialog.setPositiveButton("Check Out") { _, _ -> doCheckOut(emp) }
            } else {
                dialog.setPositiveButton("Check In") { _, _ -> doCheckIn(emp) }
            }
            dialog.setNegativeButton("Batal", null)
            dialog.show()
        }
        view.findViewById<Button>(R.id.btn_refresh).setOnClickListener { load() }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
        load()
    }

    /**
     * Daily revenue dashboard (Pendapatan Hari Ini) — real, read-only.
     *
     * Reads the current open pos.session (never opens one), then
     * today's pos.order rows of that session plus their pos.payment
     * rows, and aggregates with Revenue.kt: totals per payment method
     * (Tunai / Bank / other), grand total, and order counts. Only
     * paid orders count toward revenue; drafts are shown but excluded.
     * Reuses the SessionOrder shape from the session-orders list.
     */
    private fun showDashboard() {
        titleView.text = "Pendapatan Hari Ini — ${Attendance.todayLabelWib()}"
        val view = inflater.inflate(R.layout.screen_dashboard, container, false)
        val revenueText = view.findViewById<TextView>(R.id.revenue_text)
        // v0.14.0 (Figma "05 — Pendapatan Hari Ini"): total card +
        // 3 method cards (bound below in load()).
        val totalValue = view.findViewById<TextView>(R.id.revenue_total_value)
        val totalCount = view.findViewById<TextView>(R.id.revenue_total_count)
        val cashValue = view.findViewById<TextView>(R.id.revenue_cash_value)
        val cashCountView = view.findViewById<TextView>(R.id.revenue_cash_count)
        val bankValue = view.findViewById<TextView>(R.id.revenue_bank_value)
        val bankCountView = view.findViewById<TextView>(R.id.revenue_bank_count)
        val otherValue = view.findViewById<TextView>(R.id.revenue_other_value)
        val otherCountView = view.findViewById<TextView>(R.id.revenue_other_count)
        val listView = view.findViewById<ListView>(R.id.list_orders)
        var orders: List<SessionOrder> = emptyList()

        fun load() {
            val url = prefs.serverUrl
            val db = prefs.database
            val uid = prefs.uid
            val password = sessionPassword
            val configId = prefs.posConfigId
            if (url.isNullOrBlank() || db.isNullOrBlank() || uid <= 0 ||
                password.isNullOrBlank() || configId <= 0
            ) {
                revenueText.text = "Sesi login / POS belum lengkap — silakan login ulang."
                showScreen(Routes.LOGIN)
                return
            }
            revenueText.text = "Memuat pendapatan hari ini…"
            runBg(onError = { e -> revenueText.text = friendlyError(e) }) {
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
                if (sessions.length() == 0) {
                    runOnUiThread {
                        revenueText.text = "Tidak ada sesi POS yang terbuka.\n" +
                            "Buka sesi dulu di POS web Odoo, lalu muat ulang."
                        listView.adapter = null
                    }
                    return@runBg
                }
                val sessionId = sessions.getJSONObject(0).getLong("id")
                val sessionName = sessions.getJSONObject(0).optOdooString("name")
                openSessionId = sessionId
                openSessionName = sessionName
                val orderRows = client.searchRead(
                    db, uid, password, "pos.order",
                    listOf("id", "name", "pos_reference", "date_order", "amount_total", "state", "partner_id"),
                    odooDomain(
                        Triple("session_id", "=", sessionId),
                        // Only today's orders (date_order is UTC in Odoo).
                        Triple("date_order", ">=", Attendance.todayStartUtcString())
                    ),
                    limit = 200
                )
                val orderTriples = ArrayList<Triple<Long, Double, String>>()
                val loadedOrders = ArrayList<SessionOrder>()
                val orderIds = JSONArray()
                for (i in 0 until orderRows.length()) {
                    val row = orderRows.getJSONObject(i)
                    val id = row.getLong("id")
                    orderIds.put(id)
                    orderTriples.add(
                        Triple(id, row.optDouble("amount_total"), row.optOdooString("state"))
                    )
                    val partnerRef = row.optJSONArray("partner_id")
                    loadedOrders.add(
                        SessionOrder(
                            id = id,
                            ref = row.optOdooString("pos_reference").ifEmpty { row.optOdooString("name") },
                            dateOrder = row.optOdooString("date_order"),
                            total = row.optDouble("amount_total"),
                            state = row.optOdooString("state"),
                            partnerName = if (partnerRef != null && partnerRef.length() > 1) {
                                partnerRef.optString(1)
                            } else {
                                ""
                            }
                        )
                    )
                }
                val paymentTriples = ArrayList<Triple<Long, String, Double>>()
                if (orderIds.length() > 0) {
                    val payRows = client.searchRead(
                        db, uid, password, "pos.payment",
                        listOf("pos_order_id", "payment_method_id", "amount"),
                        odooDomain(Triple("pos_order_id", "in", orderIds)),
                        limit = 500
                    )
                    for (i in 0 until payRows.length()) {
                        val row = payRows.getJSONObject(i)
                        val orderRef = row.optJSONArray("pos_order_id")
                        val methodRef = row.optJSONArray("payment_method_id")
                        if (orderRef == null || orderRef.length() == 0) continue
                        paymentTriples.add(
                            Triple(
                                orderRef.getLong(0),
                                if (methodRef != null && methodRef.length() > 1) {
                                    methodRef.optString(1)
                                } else {
                                    ""
                                },
                                row.optDouble("amount")
                            )
                        )
                    }
                }
                val summary = Revenue.aggregate(orderTriples, paymentTriples)
                loadedOrders.sortByDescending { it.dateOrder }
                runOnUiThread {
                    orders = loadedOrders
                    // v0.14.0 (Figma): the numbers live in the total
                    // + method cards; revenueText is only the
                    // session/status line. Counts come from the
                    // already aggregated method totals.
                    val cashCount = summary.methodTotals
                        .filter { Revenue.isCashMethod(it.methodName) }.sumOf { it.count }
                    val bankCount = summary.methodTotals
                        .filter { Revenue.isBankMethod(it.methodName) }.sumOf { it.count }
                    val otherCount = summary.methodTotals
                        .filter { !Revenue.isCashMethod(it.methodName) && !Revenue.isBankMethod(it.methodName) }
                        .sumOf { it.count }
                    revenueText.text = "Sesi: $sessionName"
                    totalValue.text = Money.formatRupiah(summary.grandTotal)
                    totalCount.text = "${summary.paidOrderCount} pesanan dibayar" +
                        if (summary.orderCount != summary.paidOrderCount) {
                            " (${summary.orderCount - summary.paidOrderCount} belum dibayar)"
                        } else {
                            ""
                        }
                    cashValue.text = Money.formatRupiah(summary.cashTotal)
                    cashCountView.text = "$cashCount pesanan"
                    bankValue.text = Money.formatRupiah(summary.bankTotal)
                    bankCountView.text = "$bankCount pesanan"
                    otherValue.text = Money.formatRupiah(summary.otherTotal)
                    otherCountView.text = "$otherCount pesanan"
                    // Payment method per order, for the row pills
                    // (first payment of each order; drafts have
                    // none and show "Belum dibayar").
                    val methodByOrder = HashMap<Long, String>()
                    for ((orderId, methodName, _) in paymentTriples) {
                        methodByOrder.putIfAbsent(orderId, methodName)
                    }
                    listView.adapter = object : BaseAdapter() {
                        override fun getCount(): Int = loadedOrders.size
                        override fun getItem(position: Int): Any = loadedOrders[position]
                        override fun getItemId(position: Int): Long = loadedOrders[position].id
                        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                            val rowView = convertView
                                ?: inflater.inflate(R.layout.item_revenue_order, parent, false)
                            val order = loadedOrders[position]
                            rowView.findViewById<TextView>(R.id.rev_order_ref).text = order.ref
                            val partner = if (order.partnerName.isEmpty()) "" else " — ${order.partnerName}"
                            rowView.findViewById<TextView>(R.id.rev_order_sub).text =
                                "${Money.formatRupiah(order.total)} (${order.state})$partner"
                            val pill = rowView.findViewById<TextView>(R.id.rev_order_pill)
                            val method = methodByOrder[order.id] ?: ""
                            when {
                                method.isEmpty() -> {
                                    pill.text = "Belum dibayar"
                                    pill.setBackgroundResource(R.drawable.chip_unselected)
                                    pill.setTextColor(resources.getColor(R.color.pos_text_secondary, theme))
                                }
                                Revenue.isCashMethod(method) -> {
                                    pill.text = method
                                    pill.setBackgroundResource(R.drawable.pill_green)
                                    pill.setTextColor(android.graphics.Color.WHITE)
                                }
                                Revenue.isBankMethod(method) -> {
                                    pill.text = method
                                    pill.setBackgroundResource(R.drawable.chip_selected)
                                    pill.setTextColor(android.graphics.Color.WHITE)
                                }
                                else -> {
                                    pill.text = method
                                    pill.setBackgroundResource(R.drawable.chip_unselected)
                                    pill.setTextColor(resources.getColor(R.color.pos_text_secondary, theme))
                                }
                            }
                            return rowView
                        }
                    }
                }
            }
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val order = orders.getOrNull(position) ?: return@setOnItemClickListener
            showOrderDetail(order)
        }
        view.findViewById<Button>(R.id.btn_refresh).setOnClickListener { load() }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
        load()
    }

    private fun showSettings() {
        titleView.text = "Settings"
        val view = inflater.inflate(R.layout.screen_settings, container, false)
        view.findViewById<Button>(R.id.btn_change_company).setOnClickListener {
            showScreen(Routes.COMPANY)
        }
        view.findViewById<Button>(R.id.btn_change_printer).setOnClickListener {
            // Back from the printer screen returns to the Cashier.
            printerReturnTo = Routes.CASHIER
            showScreen(Routes.PRINTER)
        }
        view.findViewById<Button>(R.id.btn_change_server).setOnClickListener {
            // Saving a different URL in Onboarding clears the old
            // server's login/company/config (see showOnboarding).
            showScreen(Routes.ONBOARDING)
        }
        view.findViewById<Button>(R.id.btn_receipt_design).setOnClickListener {
            // v0.8.0: the app's own receipt design.
            showScreen(Routes.RECEIPT_DESIGN)
        }
        view.findViewById<Button>(R.id.btn_change_icon).setOnClickListener {
            showIconDialog()
        }
        view.findViewById<Button>(R.id.btn_password_login).setOnClickListener {
            // Owner fallback (v0.7.0): the password login instead of
            // the cashier PIN login.
            forcePasswordLogin = true
            showScreen(Routes.LOGIN)
        }
        view.findViewById<Button>(R.id.btn_reset_setup).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Atur Ulang Pengaturan Awal")
                .setMessage(
                    "Semua pengaturan awal akan dihapus (server, login, " +
                        "unit bisnis, POS, dan printer) dan aplikasi " +
                        "kembali ke layar pertama.\n\nPesanan offline " +
                        "yang belum terkirim dan ukuran kertas tetap " +
                        "tersimpan."
                )
                .setPositiveButton("Atur Ulang") { _, _ ->
                    prefs.clearAllSetup()
                    sessionPassword = null
                    showScreen(Routes.ONBOARDING)
                }
                .setNegativeButton("Batal", null)
                .show()
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.CASHIER)
        }
        container.addView(view)
    }

    /**
     * "Desain Struk" screen (v0.8.0): the app's OWN receipt
     * design, replacing the Odoo receipt design (pos.receipt.
     * design) the v0.7.0-v0.7.2 app rendered from. Switches save
     * immediately and refresh the live preview; the header/footer
     * texts are saved by "Simpan" (so a half-typed text is not
     * stored on every keystroke). "Kembalikan ke Bawaan" restores
     * the defaults, with the header/footer texts from Odoo's
     * pos.config (the same values the design was first seeded
     * with). The preview uses Receipt.previewText with the sample
     * order and the real store data when available.
     */
    private fun showReceiptDesign() {
        titleView.text = "Desain Struk"
        val view = inflater.inflate(R.layout.screen_receipt_design, container, false)

        var design = prefs.receiptDesignSettings
        val swLogo = view.findViewById<Switch>(R.id.sw_logo)
        val swStoreInfo = view.findViewById<Switch>(R.id.sw_store_info)
        val swAddress = view.findViewById<Switch>(R.id.sw_address)
        val swPhone = view.findViewById<Switch>(R.id.sw_phone)
        val swEmail = view.findViewById<Switch>(R.id.sw_email)
        val swWebsite = view.findViewById<Switch>(R.id.sw_website)
        val swCashier = view.findViewById<Switch>(R.id.sw_cashier)
        val swCustomer = view.findViewById<Switch>(R.id.sw_customer)
        val swQr = view.findViewById<Switch>(R.id.sw_qr)
        val swThanks = view.findViewById<Switch>(R.id.sw_thanks)
        val etHeader = view.findViewById<EditText>(R.id.et_header)
        val etFooter = view.findViewById<EditText>(R.id.et_footer)
        val tvPreview = view.findViewById<TextView>(R.id.tv_preview)

        fun refreshPreview() {
            val info = prefs.currentReceiptInfo().let { current ->
                // Preview a cashier name when none is logged in yet.
                if (current.cashierName.isBlank()) current.copy(cashierName = "Kasir") else current
            }
            val qrUrl = prefs.serverUrl?.trimEnd('/')?.let { base ->
                "$base/pos/ticket/validate?access_token=contoh"
            } ?: "https://contoh-toko.id/pos/ticket/validate?access_token=contoh"
            tvPreview.text = Receipt.previewText(
                Receipt.sampleOrder(), "2614-1-000022",
                prefs.companyName ?: "Distro SaJa", info, design,
                hasLogo = receiptLogoFile().exists(), qrUrl = qrUrl,
                width = prefs.paperWidth
            )
        }

        fun bind() {
            swLogo.isChecked = design.showLogo
            swStoreInfo.isChecked = design.showStoreInfo
            swAddress.isChecked = design.showAddress
            swPhone.isChecked = design.showPhone
            swEmail.isChecked = design.showEmail
            swWebsite.isChecked = design.showWebsite
            swCashier.isChecked = design.showCashier
            swCustomer.isChecked = design.showCustomer
            swQr.isChecked = design.showQr
            swThanks.isChecked = design.showThanks
            etHeader.setText(design.headerText)
            etFooter.setText(design.footerText)
            // The per-line toggles only matter when the store info
            // block is on.
            val infoOn = design.showStoreInfo
            swAddress.isEnabled = infoOn
            swPhone.isEnabled = infoOn
            swEmail.isEnabled = infoOn
            swWebsite.isEnabled = infoOn
            refreshPreview()
        }

        fun save(d: ReceiptDesignSettings) {
            design = d
            prefs.receiptDesignSettings = d
        }

        swLogo.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showLogo = checked)); refreshPreview()
        }
        swStoreInfo.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showStoreInfo = checked)); bind()
        }
        swAddress.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showAddress = checked)); refreshPreview()
        }
        swPhone.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showPhone = checked)); refreshPreview()
        }
        swEmail.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showEmail = checked)); refreshPreview()
        }
        swWebsite.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showWebsite = checked)); refreshPreview()
        }
        swCashier.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showCashier = checked)); refreshPreview()
        }
        swCustomer.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showCustomer = checked)); refreshPreview()
        }
        swQr.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showQr = checked)); refreshPreview()
        }
        swThanks.setOnCheckedChangeListener { _, checked ->
            save(design.copy(showThanks = checked)); refreshPreview()
        }

        view.findViewById<Button>(R.id.btn_save_design).setOnClickListener {
            save(
                design.copy(
                    headerText = etHeader.text.toString(),
                    footerText = etFooter.text.toString()
                )
            )
            refreshPreview()
            Toast.makeText(this, "Desain struk disimpan.", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<Button>(R.id.btn_reset_design).setOnClickListener {
            save(
                ReceiptDesignSettings.defaults(
                    headerText = prefs.receiptHeader ?: "",
                    footerText = prefs.receiptFooter ?: ""
                )
            )
            bind()
            Toast.makeText(this, "Desain struk dikembalikan ke bawaan.", Toast.LENGTH_SHORT).show()
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.SETTINGS)
        }

        bind()
        container.addView(view)
    }
}
