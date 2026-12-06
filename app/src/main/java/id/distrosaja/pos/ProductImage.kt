package id.distrosaja.pos

/**
 * Product image helpers. Pure Kotlin — no Android dependencies,
 * covered by manual-build/tests/LogicTests.kt.
 *
 * Odoo stores product images as base64 (image_128 = 128px, small).
 * Decoding base64 to bytes is pure; turning bytes into a Bitmap
 * happens in the grid adapter (Android-only). A product without an
 * image gets a placeholder tile with its initial letter.
 */
object ProductImage {

    /** Base64 -> raw bytes, or null for blank / invalid input. */
    fun decodeBase64(base64: String?): ByteArray? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = java.util.Base64.getDecoder().decode(base64.trim())
            if (bytes.isEmpty()) null else bytes
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** First letter/digit of the name, upper-cased; "?" when empty. */
    fun initial(name: String): String {
        val ch = name.trim().firstOrNull { it.isLetterOrDigit() }
        return ch?.uppercaseChar()?.toString() ?: "?"
    }
}

/**
 * POS category filter. Pure Kotlin — covered by LogicTests.kt.
 *
 * In this Odoo 19, the link is product.template.pos_categ_ids
 * (many2many); there is no product.pos_categ_id field. A product
 * belongs to a category when its template's id list contains it.
 * [categoryId] null means "Semua" (all products).
 */
object CategoryFilter {

    fun matches(templateCategoryIds: List<Long>, categoryId: Long?): Boolean =
        categoryId == null || templateCategoryIds.contains(categoryId)
}

/**
 * One pos.category row, with its parent (null = root category).
 * This Odoo has a real hierarchy: 4 roots (Events, Accessories,
 * Fashion, Lifesyle) and 15 sub-categories (e.g. T-Shirt, Hoodie
 * and Jacket under Fashion; Bag, Cap, Hat under Accessories).
 */
data class CategoryNode(val id: Long, val name: String, val parentId: Long?)

/**
 * Two-level category navigation (v0.4.1). Pure Kotlin — covered by
 * LogicTests.kt. The bar shows root categories; tapping a root
 * shows its children in a second row. Selecting a parent matches a
 * product whose template is in that parent OR any of its
 * descendants (like Odoo web POS); selecting a child matches only
 * that child. Null selection means "Semua".
 */
object CategoryTree {

    fun roots(cats: List<CategoryNode>): List<CategoryNode> =
        cats.filter { it.parentId == null }

    fun children(cats: List<CategoryNode>, parentId: Long): List<CategoryNode> =
        cats.filter { it.parentId == parentId }

    /** The id itself plus every descendant id, depth-first. */
    fun descendantIds(cats: List<CategoryNode>, parentId: Long): Set<Long> {
        val out = LinkedHashSet<Long>()
        fun walk(id: Long) {
            out.add(id)
            for (child in children(cats, id)) walk(child.id)
        }
        walk(parentId)
        return out
    }

    fun matches(
        templateCategoryIds: List<Long>,
        selectedId: Long?,
        cats: List<CategoryNode>
    ): Boolean {
        if (selectedId == null) return true
        val accepted = descendantIds(cats, selectedId)
        return templateCategoryIds.any { it in accepted }
    }
}

/** A product's searchable codes, for barcode / code lookup. */
data class ProductCode(val barcode: String?, val defaultCode: String?)

/**
 * Exact barcode / internal-reference lookup (manual entry or a
 * keyboard-wedge scanner that types the code + Enter). Pure Kotlin —
 * covered by LogicTests.kt. Camera scanning is NOT in scope.
 */
object BarcodeLookup {

    fun findByCode(products: List<ProductCode>, code: String): ProductCode? {
        val q = code.trim().lowercase()
        if (q.isEmpty()) return null
        return products.firstOrNull { product ->
            product.barcode?.trim()?.lowercase() == q ||
                product.defaultCode?.trim()?.lowercase() == q
        }
    }
}
