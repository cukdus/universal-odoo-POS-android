package id.distrosaja.pos

import org.json.JSONObject

/**
 * Reads a string field from an Odoo JSON row (v0.7.2). Pure Kotlin —
 * covered by manual-build/tests/LogicTests.kt.
 *
 * Odoo sends JSON `false` (not null!) for empty Char/Text fields —
 * and `JSONObject.optString()` turns a boolean false into the
 * literal string "false" (photo proof: the receipt printed a bare
 * "false" line under Tel because pos.config receipt_header is
 * false). This helper maps false / null / missing / the literal
 * strings "false", "null", "None" to "" (or [default]), so a False
 * Odoo value never reaches the receipt or the screen. A real string
 * value is returned untouched.
 */
fun JSONObject.optOdooString(key: String): String = optOdooString(key, "")

fun JSONObject.optOdooString(key: String, default: String): String {
    if (isNull(key)) return default
    val value = opt(key) ?: return default
    if (value is Boolean) return default
    val text = value.toString()
    if (text == "false" || text == "null" || text == "None") return default
    return text
}

/**
 * Maps a cached or loaded Odoo text value to "" when it is blank or
 * the literal "false" — for values already cached in Prefs by an
 * older version that used plain optString (see
 * Prefs.currentReceiptInfo). A real string is returned untouched.
 */
fun sanitizeOdooText(value: String?): String =
    if (value.isNullOrBlank() || value == "false" || value == "null" || value == "None") "" else value
