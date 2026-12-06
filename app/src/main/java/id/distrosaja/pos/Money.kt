package id.distrosaja.pos

/**
 * Rupiah formatting and money math. Pure Kotlin — no Android
 * dependencies, covered by manual-build/tests/LogicTests.kt.
 *
 * Amounts are whole Rupiah (Odoo stores them as float, but SaJa
 * prices have no cents). Formatting groups thousands with "." and
 * prefixes "Rp" — e.g. 135000 -> "Rp135.000".
 */
object Money {

    fun formatRupiah(amount: Double): String {
        val rounded = kotlin.math.round(amount).toLong()
        val negative = rounded < 0
        val digits = kotlin.math.abs(rounded).toString()
        val grouped = StringBuilder()
        for ((index, ch) in digits.withIndex()) {
            if (index > 0 && (digits.length - index) % 3 == 0) grouped.append('.')
            grouped.append(ch)
        }
        return (if (negative) "-Rp" else "Rp") + grouped.toString()
    }

    /**
     * Parses what a cashier types: "135000", "135.000" or "Rp135.000".
     * Returns null for empty / non-numeric input.
     */
    fun parseRupiah(text: String): Double? {
        val cleaned = text.trim()
            .removePrefix("Rp").removePrefix("rp")
            .replace(".", "").replace(",", ".")
            .trim()
        if (cleaned.isEmpty()) return null
        return cleaned.toDoubleOrNull()
    }

    /** Cash change: negative means the tendered amount is not enough. */
    fun change(tendered: Double, total: Double): Double = tendered - total
}
