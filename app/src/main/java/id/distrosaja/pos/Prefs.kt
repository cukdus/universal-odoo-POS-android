package id.distrosaja.pos

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistent local settings (SharedPreferences "saja_pos").
 *
 * The password is NOT stored here — see SecureStore (Android Keystore
 * AES/GCM), which keeps only its encrypted form in these preferences.
 * Everything else (server URL, login, company/POS choice) is plain
 * text: none of it is secret on its own.
 */
class Prefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("saja_pos", Context.MODE_PRIVATE)

    var serverUrl: String?
        get() = prefs.getString(KEY_SERVER_URL, null)
        set(value) = prefs.edit().putString(KEY_SERVER_URL, value).apply()

    var database: String?
        get() = prefs.getString(KEY_DB, null)
        set(value) = prefs.edit().putString(KEY_DB, value).apply()

    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)
        set(value) = prefs.edit().putString(KEY_USERNAME, value).apply()

    var uid: Int
        get() = prefs.getInt(KEY_UID, -1)
        set(value) = prefs.edit().putInt(KEY_UID, value).apply()

    var companyId: Long
        get() = prefs.getLong(KEY_COMPANY_ID, -1)
        set(value) = prefs.edit().putLong(KEY_COMPANY_ID, value).apply()

    var companyName: String?
        get() = prefs.getString(KEY_COMPANY_NAME, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_NAME, value).apply()

    var posConfigId: Long
        get() = prefs.getLong(KEY_POS_CONFIG_ID, -1)
        set(value) = prefs.edit().putLong(KEY_POS_CONFIG_ID, value).apply()

    var posConfigName: String?
        get() = prefs.getString(KEY_POS_CONFIG_NAME, null)
        set(value) = prefs.edit().putString(KEY_POS_CONFIG_NAME, value).apply()

    /** Encrypted (Keystore) password, base64 — written by SecureStore. */
    var passwordEncrypted: String?
        get() = prefs.getString(KEY_PASSWORD_ENC, null)
        set(value) = prefs.edit().putString(KEY_PASSWORD_ENC, value).apply()

    /** Bluetooth thermal printer: MAC address of the chosen printer. */
    var printerMac: String?
        get() = prefs.getString(KEY_PRINTER_MAC, null)
        set(value) = prefs.edit().putString(KEY_PRINTER_MAC, value).apply()

    /** Display name of the chosen printer (for the settings screen). */
    var printerName: String?
        get() = prefs.getString(KEY_PRINTER_NAME, null)
        set(value) = prefs.edit().putString(KEY_PRINTER_NAME, value).apply()

    /** Receipt width in characters: 32 (kertas 58mm) or 48 (80mm). */
    var paperWidth: Int
        get() = prefs.getInt(KEY_PAPER_WIDTH, 32)
        set(value) = prefs.edit().putInt(KEY_PAPER_WIDTH, value).apply()

    /** Offline queue: JSON array of PendingOrder (see PendingOrders). */
    var pendingOrdersJson: String
        get() = prefs.getString(KEY_PENDING_ORDERS, "[]") ?: "[]"
        set(value) = prefs.edit().putString(KEY_PENDING_ORDERS, value).apply()

    /**
     * First setup done (v0.6.0): company, POS config and printer
     * were chosen once. False on fresh installs and on v0.5.x
     * installs that never wrote the flag — see
     * LaunchRoute.effectiveOnboardingDone for the migration rule.
     */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Display name of the logged-in user (res.users name), for the receipt ("Kasir:"). */
    var cashierName: String?
        get() = prefs.getString(KEY_CASHIER_NAME, null)
        set(value) = prefs.edit().putString(KEY_CASHIER_NAME, value).apply()

    /**
     * hr.employee id of the cashier logged in with a PIN (v0.7.0).
     * -1 when logged in with a password / no cashier chosen.
     */
    var cashierEmployeeId: Long
        get() = prefs.getLong(KEY_CASHIER_EMPLOYEE_ID, -1)
        set(value) = prefs.edit().putLong(KEY_CASHIER_EMPLOYEE_ID, value).apply()

    /**
     * Cached receipt design JSON (ReceiptDesign.toJson) for the
     * chosen POS config (v0.7.0). Used when the design cannot be
     * reloaded (offline) — the receipt then still follows the
     * design instead of falling back to the v0.6.0 layout.
     */
    var receiptDesignJson: String
        get() = prefs.getString(KEY_RECEIPT_DESIGN, "") ?: ""
        set(value) = prefs.edit().putString(KEY_RECEIPT_DESIGN, value).apply()

    /** Cached receipt design, or null when nothing is cached / corrupt. */
    fun currentReceiptDesign(): ReceiptDesign? = ReceiptDesign.fromCache(receiptDesignJson)

    /**
     * Offline PIN-login cache (v0.7.0): JSON array of PinCacheEntry
     * — employee id/name + SHA-256 hash of the PIN only. The raw
     * PIN is never stored here.
     */
    var pinCacheJson: String
        get() = prefs.getString(KEY_PIN_CACHE, "[]") ?: "[]"
        set(value) = prefs.edit().putString(KEY_PIN_CACHE, value).apply()

    /**
     * A custom logo image was picked from the gallery (v0.6.0): the
     * file lives at <filesDir>/custom_logo.png and is shown as the
     * in-app header logo. Android cannot swap the launcher icon to
     * an arbitrary bitmap at runtime, so the custom image is NOT a
     * launcher icon — see MainActivity's icon picker.
     */
    var customLogo: Boolean
        get() = prefs.getBoolean(KEY_CUSTOM_LOGO, false)
        set(value) = prefs.edit().putBoolean(KEY_CUSTOM_LOGO, value).apply()

    /** Cached res.company address/contact + pos.config receipt text (see ReceiptInfo). */
    var companyStreet: String?
        get() = prefs.getString(KEY_COMPANY_STREET, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_STREET, value).apply()

    var companyStreet2: String?
        get() = prefs.getString(KEY_COMPANY_STREET2, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_STREET2, value).apply()

    var companyCity: String?
        get() = prefs.getString(KEY_COMPANY_CITY, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_CITY, value).apply()

    var companyZip: String?
        get() = prefs.getString(KEY_COMPANY_ZIP, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_ZIP, value).apply()

    var companyCountry: String?
        get() = prefs.getString(KEY_COMPANY_COUNTRY, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_COUNTRY, value).apply()

    var companyPhone: String?
        get() = prefs.getString(KEY_COMPANY_PHONE, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_PHONE, value).apply()

    var companyEmail: String?
        get() = prefs.getString(KEY_COMPANY_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_EMAIL, value).apply()

    var companyWebsite: String?
        get() = prefs.getString(KEY_COMPANY_WEBSITE, null)
        set(value) = prefs.edit().putString(KEY_COMPANY_WEBSITE, value).apply()

    var receiptHeader: String?
        get() = prefs.getString(KEY_RECEIPT_HEADER, null)
        set(value) = prefs.edit().putString(KEY_RECEIPT_HEADER, value).apply()

    var receiptFooter: String?
        get() = prefs.getString(KEY_RECEIPT_FOOTER, null)
        set(value) = prefs.edit().putString(KEY_RECEIPT_FOOTER, value).apply()

    /** Receipt header/footer/address currently cached, for printing. */
    fun currentReceiptInfo(): ReceiptInfo = ReceiptInfo(
        street = sanitizeOdooText(companyStreet),
        street2 = sanitizeOdooText(companyStreet2),
        city = sanitizeOdooText(companyCity),
        zip = sanitizeOdooText(companyZip),
        country = sanitizeOdooText(companyCountry),
        phone = sanitizeOdooText(companyPhone),
        email = sanitizeOdooText(companyEmail),
        website = sanitizeOdooText(companyWebsite),
        receiptHeader = sanitizeOdooText(receiptHeader),
        receiptFooter = sanitizeOdooText(receiptFooter),
        cashierName = cashierName ?: ""
    )

    fun clearLogin() {
        prefs.edit()
            .remove(KEY_UID)
            .remove(KEY_PASSWORD_ENC)
            .remove(KEY_CASHIER_NAME)
            .remove(KEY_CASHIER_EMPLOYEE_ID)
            .remove(KEY_PIN_CACHE)
            .apply()
    }

    /** Forget the chosen company/POS (and their cached receipt data) — login and printer stay. */
    fun clearCompanyAndConfig() {
        prefs.edit()
            .remove(KEY_COMPANY_ID)
            .remove(KEY_COMPANY_NAME)
            .remove(KEY_POS_CONFIG_ID)
            .remove(KEY_POS_CONFIG_NAME)
            .remove(KEY_COMPANY_STREET)
            .remove(KEY_COMPANY_STREET2)
            .remove(KEY_COMPANY_CITY)
            .remove(KEY_COMPANY_ZIP)
            .remove(KEY_COMPANY_COUNTRY)
            .remove(KEY_COMPANY_PHONE)
            .remove(KEY_COMPANY_EMAIL)
            .remove(KEY_COMPANY_WEBSITE)
            .remove(KEY_RECEIPT_HEADER)
            .remove(KEY_RECEIPT_FOOTER)
            .remove(KEY_RECEIPT_DESIGN)
            .remove(KEY_ONBOARDING_DONE)
            .apply()
    }

    /**
     * Full reset to first-run state (Settings > "Atur Ulang
     * Pengaturan Awal"). Keeps the paper width and the offline
     * queue — queued unpaid orders must NOT be deleted on reset.
     */
    fun clearAllSetup() {
        prefs.edit()
            .remove(KEY_SERVER_URL)
            .remove(KEY_DB)
            .remove(KEY_USERNAME)
            .remove(KEY_UID)
            .remove(KEY_PASSWORD_ENC)
            .remove(KEY_COMPANY_ID)
            .remove(KEY_COMPANY_NAME)
            .remove(KEY_POS_CONFIG_ID)
            .remove(KEY_POS_CONFIG_NAME)
            .remove(KEY_PRINTER_MAC)
            .remove(KEY_PRINTER_NAME)
            .remove(KEY_ONBOARDING_DONE)
            .remove(KEY_CASHIER_NAME)
            .remove(KEY_CASHIER_EMPLOYEE_ID)
            .remove(KEY_RECEIPT_DESIGN)
            .remove(KEY_PIN_CACHE)
            .remove(KEY_COMPANY_STREET)
            .remove(KEY_COMPANY_STREET2)
            .remove(KEY_COMPANY_CITY)
            .remove(KEY_COMPANY_ZIP)
            .remove(KEY_COMPANY_COUNTRY)
            .remove(KEY_COMPANY_PHONE)
            .remove(KEY_COMPANY_EMAIL)
            .remove(KEY_COMPANY_WEBSITE)
            .remove(KEY_RECEIPT_HEADER)
            .remove(KEY_RECEIPT_FOOTER)
            .apply()
    }

    companion object {
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_DB = "database"
        private const val KEY_USERNAME = "username"
        private const val KEY_UID = "uid"
        private const val KEY_COMPANY_ID = "company_id"
        private const val KEY_COMPANY_NAME = "company_name"
        private const val KEY_POS_CONFIG_ID = "pos_config_id"
        private const val KEY_POS_CONFIG_NAME = "pos_config_name"
        private const val KEY_PASSWORD_ENC = "password_enc"
        private const val KEY_PRINTER_MAC = "printer_mac"
        private const val KEY_PRINTER_NAME = "printer_name"
        private const val KEY_PAPER_WIDTH = "paper_width"
        private const val KEY_PENDING_ORDERS = "pending_orders"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
        private const val KEY_CASHIER_NAME = "cashier_name"
        private const val KEY_CASHIER_EMPLOYEE_ID = "cashier_employee_id"
        private const val KEY_RECEIPT_DESIGN = "receipt_design_json"
        private const val KEY_PIN_CACHE = "pin_cache_json"
        private const val KEY_CUSTOM_LOGO = "custom_logo"
        private const val KEY_COMPANY_STREET = "company_street"
        private const val KEY_COMPANY_STREET2 = "company_street2"
        private const val KEY_COMPANY_CITY = "company_city"
        private const val KEY_COMPANY_ZIP = "company_zip"
        private const val KEY_COMPANY_COUNTRY = "company_country"
        private const val KEY_COMPANY_PHONE = "company_phone"
        private const val KEY_COMPANY_EMAIL = "company_email"
        private const val KEY_COMPANY_WEBSITE = "company_website"
        private const val KEY_RECEIPT_HEADER = "receipt_header"
        private const val KEY_RECEIPT_FOOTER = "receipt_footer"
    }
}
