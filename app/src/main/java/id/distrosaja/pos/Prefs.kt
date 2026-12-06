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

    fun clearLogin() {
        prefs.edit()
            .remove(KEY_UID)
            .remove(KEY_PASSWORD_ENC)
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
    }
}
