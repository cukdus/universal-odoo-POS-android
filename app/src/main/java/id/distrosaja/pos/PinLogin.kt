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
 * How it works:
 * - The Odoo API calls still use the saved service account (the
 *   Kasir Distro user) behind the scenes; the PIN only identifies
 *   WHO is operating the till, exactly like the web POS.
 * - Online, the app reads each active employee's `pin` from
 *   hr.employee into memory, hashes it, and verifies the entered
 *   PIN against the hash. The raw PIN is never logged, never stored,
 *   and never written to a file.
 * - For offline use, only the hash is cached (Prefs): sha256 of
 *   "<employeeId>:<pin>". A 4–6 digit PIN has little entropy, so the
 *   employee id is mixed in as a domain separator — the hash is
 *   still only a cache for a previously-seen cashier, and a cashier
 *   with no cached hash needs a connection to log in.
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
    val hasPin: Boolean
)

/** One cached cashier for offline PIN login: hash only, never the PIN. */
data class PinCacheEntry(
    val employeeId: Long,
    val name: String,
    val jobTitle: String,
    val hasPin: Boolean,
    val pinHash: String
)

enum class LoginMode { PIN, PASSWORD }

object PinLogin {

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
                        name = obj.optString("name"),
                        jobTitle = obj.optString("job_title"),
                        hasPin = obj.optBoolean("has_pin", false),
                        pinHash = obj.optString("pin_hash")
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
