package id.distrosaja.pos

/**
 * Product variant picking (v0.4.1). Pure Kotlin — covered by
 * manual-build/tests/LogicTests.kt.
 *
 * In Odoo, a product template (product.template) can have several
 * variants (product.product), one per combination of attribute
 * values. Example — NS Kempol (template 174): attributes Brand
 * (1 value: No Surrender), Size (M/L/XL), Lengan (Panjang/Pendek),
 * Color (Doreng/Army Green) = 12 variants. Each variant has its own
 * lst_price (Panjang Rp170.000, Pendek Rp155.000 — the Lengan
 * Panjang value carries price_extra +15.000) and its own barcode.
 *
 * The app groups variants by template (one grid tile per template)
 * and lets the cashier pick the variant: one choice per attribute
 * that has more than one value. Attributes with a single value
 * (e.g. Brand) are never shown — they are the same for every
 * variant of that template.
 */

/** One product.template.attribute.value row, with resolved names. */
data class PtavInfo(
    val ptavId: Long,
    val attributeId: Long,
    val attributeName: String,
    val valueId: Long,
    val valueName: String
)

data class VariantValue(val ptavId: Long, val valueId: Long, val name: String)

data class VariantAttribute(
    val attributeId: Long,
    val name: String,
    val values: List<VariantValue>
)

/** One product.product variant: its Odoo id, its attribute values, its price.
 * [qtyAvailable] is the variant's on-hand stock (product.product
 * qty_available, v0.10.0) — null when unknown (e.g. the server did
 * not return it); 0.0 means out of stock. */
data class ProductVariant(
    val productId: Long,
    val ptavIds: Set<Long>,
    val price: Double,
    val qtyAvailable: Double? = null
)

object VariantSelection {

    /**
     * Groups ptavs into attributes, ordered by attribute id.
     * Attributes with a single distinct value are dropped — there is
     * nothing to choose there.
     */
    fun attributeGroups(ptavs: List<PtavInfo>): List<VariantAttribute> {
        return ptavs.groupBy { it.attributeId }
            .entries.sortedBy { it.key }
            .mapNotNull { (attributeId, rows) ->
                val distinct = rows.distinctBy { it.valueId }.sortedBy { it.ptavId }
                if (distinct.size <= 1) null
                else VariantAttribute(
                    attributeId,
                    rows.first().attributeName,
                    distinct.map { VariantValue(it.ptavId, it.valueId, it.valueName) }
                )
            }
    }

    /**
     * Variants matching every selection (attributeId -> ptavId).
     * Empty selections match everything.
     */
    fun matching(
        variants: List<ProductVariant>,
        selections: Map<Long, Long>
    ): List<ProductVariant> {
        if (selections.isEmpty()) return variants
        val wanted = selections.values.toSet()
        return variants.filter { it.ptavIds.containsAll(wanted) }
    }

    /**
     * Human label for a variant, e.g. "M, Panjang, Doreng" — only the
     * shown (multi-value) attributes, in attribute-id order.
     */
    fun label(
        variant: ProductVariant,
        ptavs: List<PtavInfo>,
        shownAttributes: List<VariantAttribute>
    ): String {
        val byPtav = ptavs.associateBy { it.ptavId }
        return shownAttributes.mapNotNull { attr ->
            val ptavId = variant.ptavIds.firstOrNull {
                byPtav[it]?.attributeId == attr.attributeId
            } ?: return@mapNotNull null
            byPtav[ptavId]?.valueName
        }.joinToString(", ")
    }

    /**
     * Price text for a grid tile: one price when all variants cost
     * the same, otherwise a range "Rp155.000 – Rp170.000".
     */
    fun priceText(variants: List<ProductVariant>): String {
        if (variants.isEmpty()) return Money.formatRupiah(0.0)
        val min = variants.minOf { it.price }
        val max = variants.maxOf { it.price }
        return if (min == max) Money.formatRupiah(min)
        else "${Money.formatRupiah(min)} – ${Money.formatRupiah(max)}"
    }

    /**
     * Total on-hand stock of a set of variants (v0.10.0, revisi 1):
     * the product tile badge sums its variants. Null when ANY
     * variant's stock is unknown — the badge is then hidden instead
     * of showing a wrong number.
     */
    fun totalQty(variants: List<ProductVariant>): Double? {
        var total = 0.0
        for (variant in variants) {
            val qty = variant.qtyAvailable ?: return null
            total += qty
        }
        return total
    }

    /**
     * On-hand stock of the variants that carry one attribute value
     * (v0.10.0, revisi 4): the variant picker shows each chip's
     * remaining stock, e.g. Size M = sum of all M variants that
     * match the OTHER current selections. Null when any matching
     * variant's stock is unknown.
     */
    fun availableQtyForValue(
        variants: List<ProductVariant>,
        selections: Map<Long, Long>,
        attributeId: Long,
        ptavId: Long
    ): Double? {
        val withValue = selections + (attributeId to ptavId)
        return totalQty(matching(variants, withValue))
    }

    /** "sisa 3" / "Habis" / "" (unknown) — text after a picker chip (v0.10.0). */
    fun qtyText(qty: Double?): String = when {
        qty == null -> ""
        qty <= 0.0 -> "Habis"
        else -> "sisa ${Receipt.formatQty(qty)}"
    }

    /** Tile badge text (v0.10.0): "Stok 12", "Habis", or null (unknown — hidden). */
    fun stockBadgeText(totalQty: Double?): String? = when {
        totalQty == null -> null
        totalQty <= 0.0 -> "Habis"
        else -> "Stok ${Receipt.formatQty(totalQty)}"
    }
}
