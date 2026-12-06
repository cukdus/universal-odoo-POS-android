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

/** One product.product variant: its Odoo id, its attribute values, its price. */
data class ProductVariant(
    val productId: Long,
    val ptavIds: Set<Long>,
    val price: Double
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
}
