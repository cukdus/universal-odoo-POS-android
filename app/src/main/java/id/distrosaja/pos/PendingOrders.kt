package id.distrosaja.pos

import org.json.JSONArray
import org.json.JSONObject

/**
 * A sale that was paid on the device but could not be sent to Odoo
 * (network down / server error). Stored as JSON in SharedPreferences
 * (see Prefs.pendingOrdersJson) until it is sent successfully.
 *
 * The order [uuid] is the idempotency key: Odoo's sync_from_ui looks
 * an order up by uuid (_get_open_order), so re-sending the same uuid
 * never creates a duplicate order — this is what makes the retry safe.
 *
 * Pure Kotlin + org.json — covered by manual-build/tests/LogicTests.kt.
 */
data class PendingLine(
    val productId: Long,
    val name: String,
    val qty: Double,
    val price: Double,
    val taxIds: List<Long>,
    val uomId: Long,
    /** Per-line discount in percent (0..100). */
    val discount: Double = 0.0
)

data class PendingOrder(
    val uuid: String,
    val sessionId: Long,
    val configId: Long,
    val companyId: Long,
    val userId: Int,
    val total: Double,
    val tendered: Double,
    val change: Double,
    val methodId: Long,
    val methodName: String,
    val isCash: Boolean,
    /** "yyyy-MM-dd HH:mm:ss" in UTC, as sent to Odoo. */
    val dateOrder: String,
    val lines: List<PendingLine>,
    /** Epoch millis when the sale was made on the device. */
    val createdAt: Long,
    /** Customer attached to the order (-1 = walk-in, no customer). */
    val partnerId: Long = -1,
    val partnerName: String = "",
    /** Customer phone / address lines / Tax ID, for the receipt's Customer block (v0.7.0). Empty when unknown. */
    val partnerPhone: String = "",
    val partnerAddress: String = "",
    val partnerVat: String = ""
)

object PendingOrders {

    fun encode(orders: List<PendingOrder>): String {
        val array = JSONArray()
        for (order in orders) {
            val lines = JSONArray()
            for (line in order.lines) {
                lines.put(JSONObject().apply {
                    put("product_id", line.productId)
                    put("name", line.name)
                    put("qty", line.qty)
                    put("price", line.price)
                    put("tax_ids", JSONArray(line.taxIds))
                    put("uom_id", line.uomId)
                    put("discount", line.discount)
                })
            }
            array.put(JSONObject().apply {
                put("uuid", order.uuid)
                put("session_id", order.sessionId)
                put("config_id", order.configId)
                put("company_id", order.companyId)
                put("user_id", order.userId)
                put("total", order.total)
                put("tendered", order.tendered)
                put("change", order.change)
                put("method_id", order.methodId)
                put("method_name", order.methodName)
                put("is_cash", order.isCash)
                put("date_order", order.dateOrder)
                put("lines", lines)
                put("created_at", order.createdAt)
                put("partner_id", order.partnerId)
                put("partner_name", order.partnerName)
                put("partner_phone", order.partnerPhone)
                put("partner_address", order.partnerAddress)
                put("partner_vat", order.partnerVat)
            })
        }
        return array.toString()
    }

    /** Returns an empty list for blank or corrupt stored JSON. */
    fun decode(json: String): List<PendingOrder> {
        if (json.isBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            val result = ArrayList<PendingOrder>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val lines = ArrayList<PendingLine>()
                val linesArray = obj.optJSONArray("lines") ?: JSONArray()
                for (j in 0 until linesArray.length()) {
                    val line = linesArray.getJSONObject(j)
                    val taxIds = ArrayList<Long>()
                    val taxArray = line.optJSONArray("tax_ids") ?: JSONArray()
                    for (k in 0 until taxArray.length()) taxIds.add(taxArray.getLong(k))
                    lines.add(
                        PendingLine(
                            productId = line.getLong("product_id"),
                            name = line.optOdooString("name"),
                            qty = line.getDouble("qty"),
                            price = line.getDouble("price"),
                            taxIds = taxIds,
                            uomId = line.optLong("uom_id", 1L),
                            discount = line.optDouble("discount", 0.0)
                        )
                    )
                }
                result.add(
                    PendingOrder(
                        uuid = obj.getString("uuid"),
                        sessionId = obj.getLong("session_id"),
                        configId = obj.getLong("config_id"),
                        companyId = obj.getLong("company_id"),
                        userId = obj.getInt("user_id"),
                        total = obj.getDouble("total"),
                        tendered = obj.getDouble("tendered"),
                        change = obj.getDouble("change"),
                        methodId = obj.getLong("method_id"),
                        methodName = obj.optOdooString("method_name"),
                        isCash = obj.optBoolean("is_cash"),
                        dateOrder = obj.optOdooString("date_order"),
                        lines = lines,
                        createdAt = obj.optLong("created_at", 0L),
                        partnerId = obj.optLong("partner_id", -1L),
                        partnerName = obj.optOdooString("partner_name", ""),
                        partnerPhone = obj.optOdooString("partner_phone", ""),
                        partnerAddress = obj.optOdooString("partner_address", ""),
                        partnerVat = obj.optOdooString("partner_vat", "")
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}
