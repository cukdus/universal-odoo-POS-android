package id.distrosaja.pos

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import org.json.JSONArray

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
 * Odoo calls in this slice are read-only (connection test, login,
 * search_read for res.company / pos.config). Nothing is created or
 * modified in Odoo.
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

class MainActivity : Activity() {

    private lateinit var container: FrameLayout
    private lateinit var titleView: TextView
    private val inflater: LayoutInflater get() = LayoutInflater.from(this)

    private lateinit var prefs: Prefs
    private lateinit var secureStore: SecureStore

    /** Password for the current session (in memory only). */
    private var sessionPassword: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        container = findViewById(R.id.container)
        titleView = findViewById(R.id.title)
        prefs = Prefs(this)
        secureStore = SecureStore(this)
        sessionPassword = secureStore.loadPassword()

        when {
            prefs.serverUrl.isNullOrBlank() -> showScreen(Routes.ONBOARDING)
            prefs.uid <= 0 || sessionPassword.isNullOrBlank() -> showScreen(Routes.LOGIN)
            else -> showScreen(Routes.COMPANY)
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

    private fun showScreen(route: String) {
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
        view.findViewById<Button>(R.id.btn_done).setOnClickListener {
            // TODO: save selected Bluetooth printer + paper size (58/80mm).
            showScreen(Routes.CASHIER)
        }
        view.findViewById<Button>(R.id.btn_back).setOnClickListener {
            showScreen(Routes.COMPANY)
        }
        container.addView(view)
    }

    private fun showCashier() {
        titleView.text = "Kasir"
        val view = inflater.inflate(R.layout.screen_cashier, container, false)
        view.findViewById<Button>(R.id.btn_attendance).setOnClickListener {
            showScreen(Routes.ATTENDANCE)
        }
        view.findViewById<Button>(R.id.btn_dashboard).setOnClickListener {
            showScreen(Routes.DASHBOARD)
        }
        view.findViewById<Button>(R.id.btn_settings).setOnClickListener {
            showScreen(Routes.SETTINGS)
        }
        container.addView(view)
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
