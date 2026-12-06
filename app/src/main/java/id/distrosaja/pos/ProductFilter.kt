package id.distrosaja.pos

/**
 * Product grid filtering (v0.12.0, revisi 3): category + search
 * text + the "Tampilkan barang habis" switch, extracted from
 * MainActivity.applyFilter so it is testable pure Kotlin.
 *
 * The switch hides products whose TOTAL stock is 0 across all
 * variants (ShopProduct.totalQty <= 0). Products with unknown
 * stock (totalQty null — the server did not return qty_available,
 * e.g. an old offline cache) are NEVER hidden: it cannot be
 * proven they are out of stock. The switch applies to the grid
 * (including its search filter); exact barcode entry
 * (tryBarcode) still works on the full list, as before.
 *
 * Covered by manual-build/tests/LogicTests.kt.
 */
object ProductFilter {

    /** True when the product is known out of stock in every variant. */
    fun isOutOfStock(shop: ShopProduct): Boolean {
        val total = shop.totalQty ?: return false
        return total <= 0.0
    }

    /**
     * The grid's products after category, search and the
     * out-of-stock switch. [selectedCategoryId] null = "Semua".
     */
    fun filter(
        products: List<ShopProduct>,
        categories: List<PosCategory>,
        selectedCategoryId: Long?,
        query: String,
        showOutOfStock: Boolean
    ): List<ShopProduct> {
        val q = query.trim().lowercase()
        val nodes = categories.map { CategoryNode(it.id, it.name, it.parentId) }
        return products.filter { shop ->
            (showOutOfStock || !isOutOfStock(shop)) &&
                CategoryTree.matches(shop.categoryIds, selectedCategoryId, nodes) &&
                (q.isEmpty() ||
                    shop.name.lowercase().contains(q) ||
                    shop.searchText.lowercase().contains(q))
        }
    }
}
