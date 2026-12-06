package id.distrosaja.pos

/**
 * Shared POS data models (v0.10.0): moved out of MainActivity.kt so
 * the pure-logic files (DataCache, LogicTests) can use them without
 * pulling in the Activity. Pure Kotlin — no Android dependencies.
 */

/** A POS payment method that can be used from the app (cash / bank). */
data class PaymentMethod(val id: Long, val name: String, val isCash: Boolean)

/** A POS category (pos.category) for the filter bar. [parentId] null = root category. */
data class PosCategory(val id: Long, val name: String, val parentId: Long? = null)

/** One order of the current session, for the read-only orders list. */
data class SessionOrder(
    val id: Long,
    val ref: String,
    val dateOrder: String,
    val total: Double,
    val state: String,
    val partnerName: String
)
