package id.distrosaja.pos

import org.json.JSONArray
import org.json.JSONObject

/**
 * An Odoo POS receipt design (pos.receipt.design) and its blocks
 * (pos.receipt.design.block). Pure Kotlin — no Android dependencies,
 * covered by manual-build/tests/LogicTests.kt.
 *
 * The design the owner uses is "Standard 80 mm" (id 1, default for
 * pos.config 1) — 18 blocks, see BUILD_LOG.md v0.7.0. The app loads
 * the design linked to the chosen POS config (pos.config
 * receipt_design_id) and renders the receipt block by block, in
 * sequence order, instead of hardcoding one layout. When no design
 * can be loaded (offline / no design linked), Receipt.build (the
 * v0.6.0 layout) is used as a fallback.
 *
 * Block types (Odoo): logo, company_info, config_header, separator,
 * order_info, cashier, customer, lines, tax_summary, total,
 * payments, change, text, qrcode. The QR block is parsed but never
 * rendered: pos.order has no portal URL (access_url is "#"), so
 * there is nothing to encode — see BUILD_LOG.md v0.7.0.
 */
data class ReceiptBlock(
    val id: Long,
    val name: String,
    val sequence: Int,
    val blockType: String,
    val align: String,
    val bold: Boolean,
    val separatorStyle: String,
    val content: String,
    val showDiscount: Boolean,
    val showUnitPrice: Boolean,
    val showProductCode: Boolean,
    val condition: String,
    /** QR block size in px (design default 96); 96 when absent. */
    val qrSize: Int = 96
) {
    /**
     * Whether this block renders for the given sale. Odoo
     * conditions: "always", "has_customer", "has_taxes",
     * "has_change". Unknown conditions render (like Odoo's
     * default) rather than silently dropping a block.
     */
    fun isVisible(hasCustomer: Boolean, hasTax: Boolean, hasChange: Boolean): Boolean =
        when (condition) {
            "has_customer" -> hasCustomer
            "has_taxes" -> hasTax
            "has_change" -> hasChange
            else -> true
        }
}

data class ReceiptDesign(
    val id: Long,
    val name: String,
    val widthMm: Int,
    val logoWidthPct: Int,
    val blocks: List<ReceiptBlock>
) {
    companion object {
        /** Parses one pos.receipt.design row + its block rows. Blocks are sorted by sequence. */
        fun fromJson(designRow: JSONObject, blockRows: JSONArray): ReceiptDesign {
            val blocks = ArrayList<ReceiptBlock>()
            for (i in 0 until blockRows.length()) {
                val row = blockRows.getJSONObject(i)
                blocks.add(
                    ReceiptBlock(
                        id = row.optLong("id", -1L),
                        name = row.optOdooString("name"),
                        sequence = row.optInt("sequence", 0),
                        blockType = row.optOdooString("block_type"),
                        align = row.optOdooString("align", "left").ifEmpty { "left" },
                        bold = row.optBoolean("bold", false),
                        separatorStyle = row.optOdooString("separator_style", "dashed").ifEmpty { "dashed" },
                        content = row.optOdooString("content"),
                        showDiscount = row.optBoolean("show_discount", true),
                        showUnitPrice = row.optBoolean("show_unit_price", true),
                        showProductCode = row.optBoolean("show_product_code", false),
                        condition = row.optOdooString("condition", "always").ifEmpty { "always" },
                        qrSize = row.optInt("qr_size", 96).takeIf { it > 0 } ?: 96
                    )
                )
            }
            blocks.sortBy { it.sequence }
            return ReceiptDesign(
                id = designRow.optLong("id", -1L),
                name = designRow.optOdooString("name"),
                widthMm = designRow.optInt("width_mm", 72),
                logoWidthPct = designRow.optInt("logo_width_pct", 45),
                blocks = blocks
            )
        }

        /** Serialises a design back to JSON for caching in Prefs. */
        fun toJson(design: ReceiptDesign): JSONObject {
            val blocks = JSONArray()
            for (block in design.blocks) {
                blocks.put(
                    JSONObject().apply {
                        put("id", block.id)
                        put("name", block.name)
                        put("sequence", block.sequence)
                        put("block_type", block.blockType)
                        put("align", block.align)
                        put("bold", block.bold)
                        put("separator_style", block.separatorStyle)
                        put("content", block.content)
                        put("show_discount", block.showDiscount)
                        put("show_unit_price", block.showUnitPrice)
                        put("show_product_code", block.showProductCode)
                        put("condition", block.condition)
                        put("qr_size", block.qrSize)
                    }
                )
            }
            return JSONObject().apply {
                put("id", design.id)
                put("name", design.name)
                put("width_mm", design.widthMm)
                put("logo_width_pct", design.logoWidthPct)
                put("blocks", blocks)
            }
        }

        /** Parses a design previously written by [toJson]; null for blank/corrupt JSON. */
        fun fromCache(json: String): ReceiptDesign? {
            if (json.isBlank()) return null
            return try {
                val obj = JSONObject(json)
                fromJson(obj, obj.optJSONArray("blocks") ?: JSONArray())
            } catch (_: Exception) {
                null
            }
        }
    }
}
