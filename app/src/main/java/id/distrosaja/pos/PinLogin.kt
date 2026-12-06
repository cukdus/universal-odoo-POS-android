package id.distrosaja.pos

import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cashier PIN login, like the Odoo web POS login page
 * (/pos/ui/<config>/login): pick an employee, type the PIN on a
 * numeric pad. Pure Kotlin — no Android dependencies, covered by
 * manual-build/tests/LogicTests.kt.
 *
 * How it works (v0.7.1):
 * - The Odoo API calls still use the saved service account (the
 *   Kasir Distro user) behind the scenes; the PIN only identifies
 *   WHO is operating the till, exactly like the web POS.
 * - v0.7.0 read hr.employee directly — that CANNOT work: the
 *   service account has no HR Officer group, and even a read
 *   without the `pin` field fails (AccessError, "not available
 *   for employee public profiles"). The cashier list came back
 *   empty, so the owner only ever saw the PIN pad. v0.7.1 loads
 *   cashiers the way the web POS does: `pos.session.load_data(
 *   ['hr.employee'])` (pos_hr addon) — verified in odoo shell as
 *   user 7, it returns the employees with `_pin` as a SHA-1 hex
 *   hash and `_role` (cashier/manager). The app verifies the
 *   entered PIN with SHA-1 against that hash.
 * - The raw PIN is never logged, never stored, and never written
 *   to a file. Online, the SHA-1 hash comes from load_data; for
 *   offline use only the hash is cached (Prefs).
 * - Wrong PIN: clear message, PIN field cleared, retry allowed —
 *   no lockout, matching the web POS behaviour.
 * - Employees without a PIN are shown greyed out ("Belum ada PIN")
 *   and cannot log in with a PIN; the owner can still use
 *   "Login dengan password" as a fallback.
 */
data class PinCashier(
    val employeeId: Long,
    val name: String,
    val jobTitle: String,
    val hasPin: Boolean,
    /** Role from load_data ("cashier" / "manager"), "" when unknown. */
    val role: String = ""
)

/** One cached cashier for offline PIN login: hash only, never the PIN. */
data class PinCacheEntry(
    val employeeId: Long,
    val name: String,
    val jobTitle: String,
    val hasPin: Boolean,
    val pinHash: String,
    /** "sha1" for load_data hashes (v0.7.1), "sha256" for legacy v0.7.0 caches. */
    val hashAlgo: String = "sha256"
)

/** Result of parsing a `pos.session.load_data` response. */
data class LoadDataCashiers(
    val employees: List<PinCashier>,
    /** employeeId -> PIN hash (SHA-1 hex, as returned by load_data). */
    val pinHashes: Map<Long, String>
)

enum class LoginMode { PIN, PASSWORD }

object PinLogin {

    /**
     * Maximum PIN digits the pad accepts (v0.7.0: the pad capped
     * entry at 12). v0.10.0 rendered one box per digit; v0.13.0
     * shows ONE field (Figma, single-box PIN — worker PIN lengths
     * are unknown, so per-digit boxes do not fit). The cap and the
     * verification logic (SHA-1 via load_data) are untouched.
     */
    const val MAX_PIN_LENGTH = 12

    /**
     * What the single PIN field (v0.13.0) shows for [entered]
     * typed digits: one "•" per digit, clamped to
     * [MAX_PIN_LENGTH]. The field is display-only — the numeric
     * pad is the only input — and Android's numberPassword
     * transformation masks the same way; this pure form is what
     * the tests pin down.
     */
    fun maskedPin(entered: String): String =
        "•".repeat(entered.length.coerceIn(0, MAX_PIN_LENGTH))

    /**
     * Appends one pad digit to the entered PIN. Non-digits and
     * digits past [MAX_PIN_LENGTH] are ignored (the pad never
     * grows the PIN past the cap).
     */
    fun appendPinDigit(entered: String, digit: Char): String =
        if (digit in '0'..'9' && entered.length < MAX_PIN_LENGTH) entered + digit else entered

    /** Removes the last typed digit; "" stays "". */
    fun backspacePin(entered: String): String =
        if (entered.isEmpty()) "" else entered.dropLast(1)

    /** "Masuk" is enabled only with a PIN typed AND a cashier chosen. */
    fun canSubmitPin(entered: String, hasSelectedCashier: Boolean): Boolean =
        entered.isNotEmpty() && hasSelectedCashier

    /** Lowercase hex SHA-256 of [input] (UTF-8). */
    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b.toInt() and 0xFF))
        return sb.toString()
    }

    /** Hash of one employee's PIN. The employee id is mixed in so two employees with the same PIN do not share a hash. */
    fun pinHash(employeeId: Long, pin: String): String = sha256Hex("$employeeId:$pin")

    /** Lowercase hex SHA-1 of [input] (UTF-8). This is the hash Odoo's
     *  pos_hr returns for PINs (`hashlib.sha1(pin)` in
     *  get_barcodes_and_pin_hashed), so v0.7.1 verifies against it. */
    fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b.toInt() and 0xFF))
        return sb.toString()
    }

    /** True when the entered PIN matches the SHA-1 hash from load_data. */
    fun verifySha1(entered: String, expectedHash: String): Boolean {
        if (entered.isEmpty() || expectedHash.isEmpty()) return false
        val enteredHash = sha1Hex(entered).toByteArray(Charsets.US_ASCII)
        val expected = expectedHash.lowercase().toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(enteredHash, expected)
    }

    /**
     * Verifies an entered PIN against a cached hash, dispatching on
     * the hash algorithm the cache entry was stored with ("sha1" for
     * load_data hashes, "sha256" for legacy v0.7.0 caches).
     */
    fun verifyPin(entered: String, employeeId: Long, hash: String, algo: String): Boolean =
        when (algo.lowercase()) {
            "sha1" -> verifySha1(entered, hash)
            "sha256" -> verify(entered, employeeId, hash)
            else -> false
        }

    /**
     * Parses the `hr.employee` rows of a `pos.session.load_data`
     * response. load_data returns ids as strings or numbers, and
     * `_pin` is a SHA-1 hex string or false when the employee has
     * no PIN; `_role` is "cashier" / "manager". No `job_title` is
     * returned by load_data, so it stays empty.
     */
    fun parseLoadDataEmployees(rows: JSONArray): LoadDataCashiers {
        val employees = ArrayList<PinCashier>()
        val hashes = HashMap<Long, String>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val id = when (val raw = row.opt("id")) {
                is Number -> raw.toLong()
                is String -> raw.toLongOrNull() ?: continue
                else -> continue
            }
            val pinRaw = row.opt("_pin")
            val pinHash = if (pinRaw is String && pinRaw.isNotEmpty() && pinRaw != "false") pinRaw else ""
            val hasPin = pinHash.isNotEmpty()
            if (hasPin) hashes[id] = pinHash
            employees.add(
                PinCashier(
                    id,
                    row.optOdooString("name"),
                    "",
                    hasPin,
                    row.optOdooString("_role")
                )
            )
        }
        employees.sortBy { it.name.lowercase() }
        return LoadDataCashiers(employees, hashes)
    }

    /** Extracts the `hr.employee` rows from a full load_data response object. */
    fun parseLoadDataResponse(response: JSONObject): LoadDataCashiers =
        parseLoadDataEmployees(response.optJSONArray("hr.employee") ?: JSONArray())

    /** True when the entered PIN matches the stored hash. */
    fun verify(entered: String, employeeId: Long, expectedHash: String): Boolean {
        if (entered.isEmpty() || expectedHash.isEmpty()) return false
        val enteredHash = pinHash(employeeId, entered).toByteArray(Charsets.US_ASCII)
        val expected = expectedHash.toByteArray(Charsets.US_ASCII)
        return MessageDigest.isEqual(enteredHash, expected)
    }

    /**
     * Which login screen a returning open shows. PIN login only when
     * the service credentials are already saved AND first setup is
     * done; otherwise the password login (first run / reset).
     */
    fun resolveLoginMode(hasSavedCredentials: Boolean, onboardingDone: Boolean): LoginMode =
        if (hasSavedCredentials && onboardingDone) LoginMode.PIN else LoginMode.PASSWORD

    /**
     * Cashier dropdown (v0.9.0): the PIN screen shows cashiers in a
     * Spinner instead of a ListView, so it scales to many cashiers
     * per day. Spinner position 0 is the "— Pilih kasir —"
     * placeholder, not a cashier; real cashiers start at 1.
     */

    /** One row label for the dropdown, as the old list showed it. */
    fun cashierLabel(cashier: PinCashier, currentEmployeeId: Long): String {
        val job = if (cashier.jobTitle.isEmpty()) "" else " (${cashier.jobTitle})"
        val role = if (cashier.role == "manager") " (Manager)" else ""
        val noPin = if (!cashier.hasPin) " — Belum ada PIN" else ""
        val you = if (cashier.employeeId == currentEmployeeId) " — Anda" else ""
        return "${cashier.name}$job$role$noPin$you"
    }

    /** Dropdown labels for all cashiers, in spinner order. */
    fun cashierLabels(cashiers: List<PinCashier>, currentEmployeeId: Long): List<String> =
        cashiers.map { cashierLabel(it, currentEmployeeId) }

    /** Result of choosing a row in the cashier dropdown. */
    data class CashierChoice(val selected: PinCashier?, val status: String)

    /**
     * Pure dropdown state machine: [spinnerPosition] 0 is the
     * placeholder (keeps the previous selection, or none). Choosing
     * a cashier without a PIN keeps the previous selection and
     * explains why; choosing one with a PIN selects them. An
     * out-of-range position keeps the previous selection.
     */
    fun chooseCashier(
        cashiers: List<PinCashier>,
        spinnerPosition: Int,
        previous: PinCashier?,
        currentEmployeeId: Long
    ): CashierChoice {
        if (spinnerPosition <= 0 || spinnerPosition > cashiers.size) {
            return CashierChoice(previous, "")
        }
        val cashier = cashiers[spinnerPosition - 1]
        if (!cashier.hasPin) {
            return CashierChoice(
                previous,
                "${cashier.name} belum punya PIN — atur PIN-nya di Odoo " +
                    "(Employees), atau login dengan password."
            )
        }
        return CashierChoice(cashier, "Masukkan PIN untuk ${cashier.name}.")
    }

    /** Serialises offline PIN-login cache entries to JSON. */
    fun encodeCache(entries: List<PinCacheEntry>): String {
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject().apply {
                    put("employee_id", entry.employeeId)
                    put("name", entry.name)
                    put("job_title", entry.jobTitle)
                    put("has_pin", entry.hasPin)
                    put("pin_hash", entry.pinHash)
                    put("hash_algo", entry.hashAlgo)
                }
            )
        }
        return array.toString()
    }

    /** Parses the offline cache; empty list for blank or corrupt JSON. */
    fun decodeCache(json: String): List<PinCacheEntry> {
        if (json.isBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            val result = ArrayList<PinCacheEntry>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                result.add(
                    PinCacheEntry(
                        employeeId = obj.optLong("employee_id", -1L),
                        name = obj.optOdooString("name"),
                        jobTitle = obj.optOdooString("job_title"),
                        hasPin = obj.optBoolean("has_pin", false),
                        pinHash = obj.optOdooString("pin_hash"),
                        // Legacy v0.7.0 caches have no hash_algo: they
                        // are SHA-256 ("<employeeId>:<pin>").
                        hashAlgo = obj.optOdooString("hash_algo").ifEmpty { "sha256" }
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
