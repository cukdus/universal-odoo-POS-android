package id.distrosaja.pos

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
    val uomId: Long
)

data class CartLine(val product: CartProduct, val qty: Double) {
    fun amount(): Double = product.price * qty
}

class Cart {
    private val lines = mutableListOf<CartLine>()

    fun lines(): List<CartLine> = lines.toList()

    fun isEmpty(): Boolean = lines.isEmpty()

    /** Total quantity of items (sum of line quantities). */
    fun itemCount(): Double = lines.sumOf { it.qty }

    fun total(): Double = lines.sumOf { it.amount() }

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
}
