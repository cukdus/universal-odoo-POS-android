package id.distrosaja.pos

/**
 * Daily revenue aggregation. Pure Kotlin — no Android dependencies,
 * covered by manual-build/tests/LogicTests.kt.
 *
 * Inputs are the raw rows the dashboard reads from Odoo for the
 * current open session:
 * - pos.order rows: (id, amount_total, state)
 * - pos.payment rows: (pos_order_id, payment_method name, amount)
 *
 * Only paid orders count toward revenue (state "paid" or "done");
 * draft/invoiced orders are listed separately and excluded.
 * Payment methods are grouped by name; Tunai/Bank are recognised by
 * name (Cash/Tunai, Bank) and anything else falls under its own name.
 */

/** One payment-method row of the dashboard. */
data class MethodTotal(val methodName: String, val total: Double, val count: Int)

/** Aggregated dashboard result for one session + one day. */
data class RevenueSummary(
    val grandTotal: Double,
    val orderCount: Int,
    val paidOrderCount: Int,
    val methodTotals: List<MethodTotal>,
    /** Sum of methods recognised as cash (Tunai/Cash). */
    val cashTotal: Double,
    /** Sum of methods recognised as bank transfer/card. */
    val bankTotal: Double,
    /** Sum of methods that are neither cash nor bank. */
    val otherTotal: Double
)

object Revenue {

    /** "Cash", "Tunai", "Cash (Tunai)" ... -> cash. Case-insensitive. */
    fun isCashMethod(methodName: String): Boolean {
        val lower = methodName.lowercase()
        return lower.contains("cash") || lower.contains("tunai")
    }

    /** "Bank", "Bank Mandiri", "BCA" ... -> bank. Case-insensitive. */
    fun isBankMethod(methodName: String): Boolean {
        val lower = methodName.lowercase()
        return lower.contains("bank") || lower.contains("bca") ||
            lower.contains("mandiri") || lower.contains("bri") ||
            lower.contains("bni")
    }

    /**
     * Aggregates revenue.
     *
     * [orders] is a list of (order id, amount_total, state).
     * [payments] is a list of (order id, payment method name, amount).
     * Payments belonging to non-paid orders are ignored, so a draft
     * order never inflates the totals.
     */
    fun aggregate(
        orders: List<Triple<Long, Double, String>>,
        payments: List<Triple<Long, String, Double>>
    ): RevenueSummary {
        val paidIds = HashSet<Long>()
        var paidCount = 0
        for ((id, _, state) in orders) {
            if (state == "paid" || state == "done") {
                paidIds.add(id)
                paidCount++
            }
        }
        val byMethod = LinkedHashMap<String, Double>()
        val countByMethod = LinkedHashMap<String, Int>()
        for ((orderId, methodName, amount) in payments) {
            if (!paidIds.contains(orderId)) continue
            val name = methodName.ifBlank { "Lainnya" }
            byMethod[name] = (byMethod[name] ?: 0.0) + amount
            countByMethod[name] = (countByMethod[name] ?: 0) + 1
        }
        var cash = 0.0
        var bank = 0.0
        var other = 0.0
        for ((name, total) in byMethod) {
            when {
                isCashMethod(name) -> cash += total
                isBankMethod(name) -> bank += total
                else -> other += total
            }
        }
        val grand = cash + bank + other
        return RevenueSummary(
            grandTotal = grand,
            orderCount = orders.size,
            paidOrderCount = paidCount,
            methodTotals = byMethod.entries.map { (name, total) ->
                MethodTotal(name, total, countByMethod[name] ?: 0)
            }.sortedByDescending { it.total },
            cashTotal = cash,
            bankTotal = bank,
            otherTotal = other
        )
    }
}
