package id.distrosaja.pos

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * Builds the order dictionary sent to Odoo's `pos.order.sync_from_ui`
 * — the same entry point the Odoo 19 POS web frontend uses.
 *
 * Why this call and not a plain create: sync_from_ui runs
 * `_process_order` -> `_process_saved_order`, which calls
 * `action_pos_order_paid()` and `_create_order_picking()`, so stock
 * moves and accounting are created exactly like a sale made in the
 * web POS. A plain `pos.order.create` would skip those steps.
 *
 * Idempotency: Odoo looks an order up by `uuid` (_get_open_order),
 * so sending the same uuid twice never creates a duplicate order.
 * That is what makes the offline retry safe.
 *
 * Pure Kotlin + org.json — covered by manual-build/tests/LogicTests.kt.
 */
object PosOrderDict {

    /** Current time as Odoo expects it: "yyyy-MM-dd HH:mm:ss" in UTC. */
    fun nowUtc(): String {
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    fun newUuid(): String = UUID.randomUUID().toString()

    fun build(order: PendingOrder): JSONObject {
        val lines = JSONArray()
        for ((index, line) in order.lines.withIndex()) {
            val taxIds = JSONArray()
            taxIds.put(JSONArray().apply {
                put(6)
                put(0)
                put(JSONArray(line.taxIds))
            })
            val lineObj = JSONObject().apply {
                put("uuid", "${order.uuid}-L${index + 1}")
                put("product_id", line.productId)
                put("qty", line.qty)
                put("price_unit", line.price)
                put("full_product_name", line.name)
                put("tax_ids", taxIds)
                put("discount", line.discount)
                put("product_uom_id", line.uomId)
                put("price_subtotal", line.qty * line.price * (1.0 - line.discount / 100.0))
                put("price_subtotal_incl", line.qty * line.price * (1.0 - line.discount / 100.0))
            }
            lines.put(JSONArray().apply {
                put(0)
                put(0)
                put(lineObj)
            })
        }

        val payments = JSONArray().apply {
            put(JSONArray().apply {
                put(0)
                put(0)
                put(JSONObject().apply {
                    put("uuid", "${order.uuid}-P1")
                    put("amount", order.tendered)
                    put("payment_method_id", order.methodId)
                    put("payment_date", order.dateOrder)
                })
            })
        }

        return JSONObject().apply {
            put("uuid", order.uuid)
            put("session_id", order.sessionId)
            put("config_id", order.configId)
            put("company_id", order.companyId)
            put("user_id", order.userId)
            put("partner_id", if (order.partnerId > 0) order.partnerId else false)
            put("to_invoice", false)
            put("date_order", order.dateOrder)
            put("amount_total", order.total)
            put("amount_tax", 0.0)
            put("amount_paid", order.tendered)
            put("amount_return", order.change)
            put("state", "paid")
            put("lines", lines)
            put("payment_ids", payments)
        }
    }
}
