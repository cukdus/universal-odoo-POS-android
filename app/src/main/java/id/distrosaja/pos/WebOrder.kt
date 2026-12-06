package id.distrosaja.pos

/**
 * Web orders (sale.order from the website) — v0.11.0.
 *
 * The owner asked for a bell icon with a badge for web purchases,
 * web orders inside the Pesanan page so the cashier can process
 * them immediately, and order detail that includes the customer.
 * Everything here is read-only: the app never changes a web
 * order's state and never validates a delivery.
 *
 * Odoo facts (verified read-only 2026-12-07 via Odoo Direct):
 * - sale.order has delivery_status (pending/started/partial/
 *   full; JSON `false` for cancelled/draft orders) and state
 *   (draft/sent/sale/cancel/reserve).
 * - sale.order.line: product_id, product_uom_qty, price_unit,
 *   price_subtotal, name. res.partner: name, phone, email,
 *   street, street2, city, zip, country_id.
 * - Whether the cashier service account can READ sale.order
 *   could NOT be verified from outside (JSON-2 500s on any
 *   groups_id query; MCP fails for res.users). ir.model.access
 *   grants sale.order read to Sales / Accounting / Inventory /
 *   Portal groups — NOT to "Point of Sale / User". So the
 *   web-order load in MainActivity is best-effort (try/catch):
 *   a failed read shows a status message instead of breaking
 *   the cashier. If the bell never fills, the owner grants
 *   "Inventory / User" (or "Sales / User") to Kasir Distro in
 *   Odoo web — that grant is NOT done from this app.
 *
 * Pure Kotlin — covered by manual-build/tests/LogicTests.kt.
 */

/** One line of a web order (sale.order.line). */
data class WebOrderLine(
    val name: String,
    val qty: Double,
    val price: Double,
    val subtotal: Double
)

/** Customer of a web order (res.partner / partner_shipping_id). */
data class WebCustomer(
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val street: String = "",
    val street2: String = "",
    val city: String = "",
    val zip: String = "",
    val country: String = ""
) {
    /** Address lines for the detail view and the packing slip. */
    fun addressLines(): List<String> {
        val lines = ArrayList<String>()
        if (street.isNotBlank()) lines.add(street)
        if (street2.isNotBlank()) lines.add(street2)
        val zipCity = listOf(zip, city)
            .filter { it.isNotBlank() }.joinToString(" ")
        if (zipCity.isNotBlank()) lines.add(zipCity)
        if (country.isNotBlank()) lines.add(country)
        return lines
    }
}

/** One website order (sale.order), with customer + lines. */
data class WebOrder(
    val id: Long,
    val ref: String,
    val dateOrder: String,
    val state: String,
    /** "" when Odoo sent JSON false (cancelled / draft orders). */
    val deliveryStatus: String,
    val total: Double,
    val partnerId: Long,
    val partnerName: String,
    val customer: WebCustomer = WebCustomer(name = partnerName),
    val lines: List<WebOrderLine> = emptyList()
)

/** Display group of a web order on the Pesanan Web tab. */
enum class WebGroup { TO_PROCESS, WAITING_PAYMENT, DONE, CANCELLED }

object WebOrders {

    /**
     * An order the cashier still has to process: confirmed
     * (sale/reserve) and not fully delivered. A cancelled or
     * fully-delivered order never counts; neither does a draft
     * quotation — payment follow-up is the WhatsApp team's job
     * (owner's standing rule), not the cashier's.
     */
    fun needsProcessing(order: WebOrder): Boolean =
        (order.state == "sale" || order.state == "reserve") &&
            order.deliveryStatus != "full"

    /** The bell badge count. */
    fun badgeCount(orders: List<WebOrder>): Int =
        orders.count { needsProcessing(it) }

    fun group(order: WebOrder): WebGroup = when {
        order.state == "cancel" -> WebGroup.CANCELLED
        order.state == "draft" || order.state == "sent" ->
            WebGroup.WAITING_PAYMENT
        needsProcessing(order) -> WebGroup.TO_PROCESS
        else -> WebGroup.DONE
    }

    fun statusPill(order: WebOrder): String = when (group(order)) {
        WebGroup.TO_PROCESS -> "Perlu diproses"
        WebGroup.WAITING_PAYMENT -> "Menunggu pembayaran"
        WebGroup.DONE -> if (order.state == "done") "Selesai" else "Terkirim"
        WebGroup.CANCELLED -> "Dibatalkan"
    }

    fun groupLabel(group: WebGroup): String = when (group) {
        WebGroup.TO_PROCESS -> "Perlu diproses"
        WebGroup.WAITING_PAYMENT -> "Menunggu pembayaran"
        WebGroup.DONE -> "Sudah terkirim / selesai"
        WebGroup.CANCELLED -> "Dibatalkan"
    }

    /**
     * Display order: to-process first, then waiting payment,
     * then done, cancelled last; newest first inside a group.
     */
    fun sortForDisplay(orders: List<WebOrder>): List<WebOrder> {
        val rank = mapOf(
            WebGroup.TO_PROCESS to 0,
            WebGroup.WAITING_PAYMENT to 1,
            WebGroup.DONE to 2,
            WebGroup.CANCELLED to 3
        )
        return orders.sortedWith(
            compareBy<WebOrder> { rank[group(it)] ?: 9 }
                .thenByDescending { it.dateOrder }
        )
    }
}
