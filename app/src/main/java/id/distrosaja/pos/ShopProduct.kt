package id.distrosaja.pos

/**
 * A product as shown in the cashier grid, grouped by template
 * (v0.4.1). One tile per product.template — e.g. a single "NS Kempol"
 * tile — even when the template has 12 variants. Tapping a template
 * with more than one variant opens the variant picker; the chosen
 * variant (a product.product row) is what goes into the cart.
 *
 * [variants] are the template's saleable product.product rows;
 * [ptavs] are its product.template.attribute.value rows, used to
 * build the picker groups and the variant labels.
 */
data class ShopVariant(
    /** The variant itself: id = product.product id, price = variant lst_price. */
    val product: CartProduct,
    val ptavIds: Set<Long>,
    val barcode: String?,
    val defaultCode: String?,
    /** On-hand stock (product.product qty_available, v0.10.0) — null when unknown. */
    val qtyAvailable: Double? = null
)

data class ShopProduct(
    val templateId: Long,
    val name: String,
    val imageBase64: String?,
    val categoryIds: List<Long>,
    val variants: List<ShopVariant>,
    val ptavs: List<PtavInfo>,
    val searchText: String
) {
    /** Attribute groups with more than one value (the picker groups). */
    val attributeGroups: List<VariantAttribute>
        get() = VariantSelection.attributeGroups(ptavs)

    /** Total on-hand stock of all variants (v0.10.0) — null when unknown. */
    val totalQty: Double?
        get() = VariantSelection.totalQty(
            variants.map { ProductVariant(it.product.id, it.ptavIds, it.product.price, it.qtyAvailable) }
        )

    /** Tile badge text (v0.10.0): "Stok 12", "Habis", or null (unknown — hidden). */
    val stockBadgeText: String?
        get() = VariantSelection.stockBadgeText(totalQty)

    /** Price text for the tile: one price, or a range. */
    val priceText: String
        get() = VariantSelection.priceText(
            variants.map { ProductVariant(it.product.id, it.ptavIds, it.product.price) }
        )

    /** "Panjang, Doreng, M" for a variant, "" when the template has one variant. */
    fun variantLabel(variant: ShopVariant): String =
        VariantSelection.label(
            ProductVariant(variant.product.id, variant.ptavIds, variant.product.price),
            ptavs, attributeGroups
        )
}
