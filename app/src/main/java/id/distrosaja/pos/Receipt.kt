package id.distrosaja.pos

/**
 * Builds the ESC/POS receipt bytes for a sale. Pure Kotlin — covered
 * by manual-build/tests/LogicTests.kt. The bytes are sent to the
 * printer by BluetoothPrinter.kt.
 *
 * Layout (v0.6.0, matching the Odoo 19 web POS receipt; width = 32
 * chars for 58mm, 48 for 80mm):
 *   company name (bold, centered)
 *   address / phone / email / website (centered, from res.company)
 *   receipt header (centered, from pos.config — empty for SaJa)
 *   --------------------------------
 *   No. Struk: <ref>            <date in WIB>
 *   Kasir: <cashier name>
 *   Pelanggan: <name>           (only when a customer is set)
 *   --------------------------------
 *   item name
 *     qty x price            amount
 *       Diskon x%            -saved   (per-line discount)
 *   --------------------------------
 *   Subtotal                 amount   (only when a discount exists)
 *   Diskon                   -amount  (only when a discount exists)
 *   Pajak                    amount   (only when tax > 0)
 *   TOTAL                    amount   (bold)
 *   Bayar (Method)           tendered
 *   Kembali                  change   (cash only)
 *   --------------------------------
 *   receipt footer (centered, from pos.config)
 *   Terima kasih (centered)
 *
 * Nothing is hardcoded to one shop: every header/footer/address
 * field comes from [ReceiptInfo], which the app fills from
 * res.company + pos.config when the cashier loads. The web POS
 * receipt has no QR/barcode, and this minimal EscPos builder has
 * no tested barcode support, so none is printed here either.
 */
data class ReceiptInfo(
    val street: String = "",
    val street2: String = "",
    val city: String = "",
    val zip: String = "",
    val country: String = "",
    val phone: String = "",
    val email: String = "",
    val website: String = "",
    /** pos.config receipt_header (may be empty). */
    val receiptHeader: String = "",
    /** pos.config receipt_footer (may be empty). */
    val receiptFooter: String = "",
    /** Display name of the logged-in user (res.users name). */
    val cashierName: String = ""
) {
    /** Address + contact lines, in print order, skipping blanks. */
    fun addressLines(): List<String> {
        val lines = ArrayList<String>()
        if (street.isNotBlank()) lines.add(street)
        if (street2.isNotBlank()) lines.add(street2)
        val cityZip = listOf(city, zip)
            .filter { it.isNotBlank() }.joinToString(" ")
        if (cityZip.isNotBlank()) lines.add(cityZip)
        if (country.isNotBlank()) lines.add(country)
        if (phone.isNotBlank()) lines.add(phone)
        if (email.isNotBlank()) lines.add(email)
        if (website.isNotBlank()) lines.add(website)
        return lines
    }
}

object Receipt {

    fun build(
        order: PendingOrder,
        orderRef: String,
        storeName: String,
        configName: String,
        width: Int,
        info: ReceiptInfo = ReceiptInfo(),
        taxAmount: Double = 0.0
    ): ByteArray {
        // configName is kept in the signature for compatibility with
        // older call sites but is no longer printed: the Odoo web POS
        // receipt has no POS-config line.
        val esc = EscPos(width)
        esc.init()
        esc.alignCenter()
        esc.bold(true)
        esc.textLine(storeName)
        esc.bold(false)
        for (line in info.addressLines()) esc.textLine(line)
        if (info.receiptHeader.isNotBlank()) esc.textLine(info.receiptHeader)
        esc.alignLeft()
        esc.separator()
        val wibDate = Attendance.formatWib(order.dateOrder)
        if (wibDate.isNotEmpty()) {
            esc.pair("No. Struk: $orderRef", wibDate)
        } else {
            esc.textLine("No. Struk: $orderRef")
        }
        if (info.cashierName.isNotBlank()) {
            esc.textLine("Kasir: ${info.cashierName}")
        }
        if (order.partnerName.isNotEmpty()) {
            esc.textLine("Pelanggan: ${order.partnerName}")
        }
        esc.separator()
        for (line in order.lines) {
            esc.textLine(line.name)
            val lineTotal = line.qty * line.price * (1.0 - line.discount / 100.0)
            esc.pair(
                "  ${formatQty(line.qty)} x ${Money.formatRupiah(line.price)}",
                Money.formatRupiah(lineTotal)
            )
            if (line.discount > 0) {
                val saved = line.qty * line.price * line.discount / 100.0
                esc.pair(
                    "  Diskon ${formatQty(line.discount)}%",
                    "-${Money.formatRupiah(saved)}"
                )
            }
        }
        esc.separator()
        val subtotal = order.lines.sumOf { it.qty * it.price }
        val discountTotal = order.lines.sumOf {
            it.qty * it.price * it.discount / 100.0
        }
        if (discountTotal > 0) {
            esc.pair("Subtotal", Money.formatRupiah(subtotal))
            esc.pair("Diskon", "-${Money.formatRupiah(discountTotal)}")
        }
        if (taxAmount > 0) {
            esc.pair("Pajak", Money.formatRupiah(taxAmount))
        }
        esc.bold(true)
        esc.pair("TOTAL", Money.formatRupiah(order.total))
        esc.bold(false)
        esc.pair("Bayar (${order.methodName})", Money.formatRupiah(order.tendered))
        if (order.isCash && order.change > 0) {
            esc.pair("Kembali", Money.formatRupiah(order.change))
        }
        esc.separator()
        if (info.receiptFooter.isNotBlank()) {
            esc.alignCenter()
            esc.textLine(info.receiptFooter)
        }
        esc.alignCenter()
        esc.textLine("Terima kasih")
        esc.feed(2)
        esc.cut()
        return esc.bytes()
    }

    /** 2.0 -> "2"; 1.5 -> "1.5". */
    fun formatQty(qty: Double): String {
        return if (qty == kotlin.math.floor(qty)) {
            qty.toLong().toString()
        } else {
            qty.toString().trimEnd('0').trimEnd('.')
        }
    }
}
