package id.distrosaja.pos

import org.json.JSONArray
import org.json.JSONObject

/**
 * In-memory shopping cart. Pure Kotlin — no Android dependencies,
 * covered by manual-build/tests/LogicTests.kt.
 *
 * Prices come from the product's lst_price (the real variant sale
 * price in Odoo, which already includes attribute price_extra).
 */
data class CartProduct(
    val id: Long,
    val name: String,
    val price: Double,
    val taxIds: List<Long>,
    val uomId: Long,
    /** Variant description, e.g. "Panjang, Doreng, M" ("" = no variant choice). */
    val variantLabel: String = ""
)

data class CartLine(val product: CartProduct, val qty: Double, val discount: Double = 0.0) {
    /** Line amount after the per-line discount (percent, 0..100). */
    fun amount(): Double = product.price * qty * (1.0 - discount / 100.0)

    /** Line amount before any discount. */
    fun undiscountedAmount(): Double = product.price * qty

    /** Rupiah taken off this line by the discount. */
    fun discountAmount(): Double = undiscountedAmount() - amount()
}

class Cart {
    private val lines = mutableListOf<CartLine>()

    fun lines(): List<CartLine> = lines.toList()

    fun isEmpty(): Boolean = lines.isEmpty()

    /** Total quantity of items (sum of line quantities). */
    fun itemCount(): Double = lines.sumOf { it.qty }

    fun total(): Double = lines.sumOf { it.amount() }

    /** Total before any per-line discount. */
    fun subtotal(): Double = lines.sumOf { it.undiscountedAmount() }

    /** Total Rupiah taken off by per-line discounts. */
    fun discountAmount(): Double = subtotal() - total()

    /** Sets the per-line discount (percent), clamped to 0..100. No-op when absent. */
    fun setDiscount(productId: Long, pct: Double) {
        val clamped = pct.coerceIn(0.0, 100.0)
        val index = lines.indexOfFirst { it.product.id == productId }
        if (index >= 0) {
            val line = lines[index]
            lines[index] = line.copy(discount = clamped)
        }
    }

    fun add(product: CartProduct, qty: Double = 1.0) {
        require(qty > 0) { "qty must be positive" }
        val index = lines.indexOfFirst { it.product.id == product.id }
        if (index >= 0) {
            val line = lines[index]
            lines[index] = line.copy(qty = line.qty + qty)
        } else {
            lines.add(CartLine(product, qty))
        }
    }

    /** +1 of the product; no-op when the product is not in the cart. */
    fun increment(productId: Long) {
        val index = lines.indexOfFirst { it.product.id == productId }
        if (index >= 0) {
            val line = lines[index]
            lines[index] = line.copy(qty = line.qty + 1.0)
        }
    }

    /** -1 of the product; removes the line when quantity reaches 0. */
    fun decrement(productId: Long) {
        val index = lines.indexOfFirst { it.product.id == productId }
        if (index >= 0) {
            val line = lines[index]
            if (line.qty <= 1.0) lines.removeAt(index)
            else lines[index] = line.copy(qty = line.qty - 1.0)
        }
    }

    fun remove(productId: Long) {
        lines.removeAll { it.product.id == productId }
    }

    fun clear() {
        lines.clear()
    }

    /**
     * Replaces the cart contents (v0.10.0, revisi 5): used to
     * restore the cart after the activity is recreated on rotation.
     */
    fun restore(newLines: List<CartLine>) {
        lines.clear()
        lines.addAll(newLines)
    }

    /**
     * The cart as JSON (v0.10.0, revisi 5): saved to the instance
     * state Bundle in onSaveInstanceState so a rotation does not
     * empty a half-filled cart. Pure Kotlin + org.json.
     */
    fun encode(): String {
        val array = JSONArray()
        for (line in lines) {
            array.put(JSONObject().apply {
                put("product_id", line.product.id)
                put("name", line.product.name)
                put("price", line.product.price)
                put("tax_ids", JSONArray(line.product.taxIds))
                put("uom_id", line.product.uomId)
                put("variant_label", line.product.variantLabel)
                put("qty", line.qty)
                put("discount", line.discount)
            })
        }
        return array.toString()
    }

    companion object {
        /** Returns an empty list for blank or corrupt stored JSON. */
        fun decode(json: String): List<CartLine> {
            if (json.isBlank()) return emptyList()
            return try {
                val array = JSONArray(json)
                val result = ArrayList<CartLine>()
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val taxIds = ArrayList<Long>()
                    val taxArray = obj.optJSONArray("tax_ids") ?: JSONArray()
                    for (k in 0 until taxArray.length()) taxIds.add(taxArray.getLong(k))
                    result.add(
                        CartLine(
                            product = CartProduct(
                                id = obj.getLong("product_id"),
                                name = obj.optOdooString("name"),
                                price = obj.optDouble("price", 0.0),
                                taxIds = taxIds,
                                uomId = obj.optLong("uom_id", 1L),
                                variantLabel = obj.optOdooString("variant_label")
                            ),
                            qty = obj.optDouble("qty", 0.0),
                            discount = obj.optDouble("discount", 0.0)
                        )
                    )
                }
                result
            } catch (_: Exception) {
                emptyList()
            }
        }

        /**
         * Phone-portrait cart bar text (v0.9.0): item count + total,
         * e.g. "Keranjang · 3 barang — Total Rp475.000".
         */
        fun cartBarText(cart: Cart): String {
            val count = Receipt.formatQty(cart.itemCount())
            return "Keranjang · $count barang — Total ${Money.formatRupiah(cart.total())}"
        }

        /** Label for the cart bar's Pay button; plain "Bayar" when empty. */
        fun cartBarPayLabel(cart: Cart): String =
            if (cart.isEmpty()) "Bayar"
            else "Bayar · ${Money.formatRupiah(cart.total())}"
    }
}
