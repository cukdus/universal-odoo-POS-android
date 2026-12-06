package id.distrosaja.pos

/**
 * A product as shown in the cashier grid, with everything the UI
 * needs: searchable codes, the base64 image_128, and the POS
 * categories of its template (product.template.pos_categ_ids).
 */
data class ShopProduct(
    val product: CartProduct,
    val searchText: String,
    val imageBase64: String?,
    val categoryIds: List<Long>,
    val barcode: String?,
    val defaultCode: String?
)
