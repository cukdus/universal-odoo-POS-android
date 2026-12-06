package id.distrosaja.pos

/**
 * Builds the ESC/POS receipt bytes for a sale. Pure Kotlin — covered
 * by manual-build/tests/LogicTests.kt. The bytes are sent to the
 * printer by BluetoothPrinter.kt.
 *
 * Layout (width = 32 chars for 58mm, 48 for 80mm):
 *   store name (bold, centered)
 *   POS config name (centered)
 *   order reference + date
 *   --------------------------------
 *   item name
 *     qty x price            amount
 *   --------------------------------
 *   TOTAL                    amount   (bold)
 *   Bayar (Method)           tendered
 *   Kembali                  change   (cash only)
 *   Terima kasih (centered)
 */
object Receipt {

    fun build(
        order: PendingOrder,
        orderRef: String,
        storeName: String,
        configName: String,
        width: Int
    ): ByteArray {
        val esc = EscPos(width)
        esc.init()
        esc.alignCenter()
        esc.bold(true)
        esc.textLine(storeName)
        esc.bold(false)
        esc.textLine(configName)
        esc.alignLeft()
        esc.separator()
        if (order.partnerName.isNotEmpty()) {
            esc.textLine("Pelanggan: ${order.partnerName}")
        }
        esc.pair("No: $orderRef", order.dateOrder)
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
        val discountTotal = order.lines.sumOf {
            it.qty * it.price * it.discount / 100.0
        }
        if (discountTotal > 0) {
            esc.pair("Diskon", "-${Money.formatRupiah(discountTotal)}")
        }
        esc.bold(true)
        esc.pair("TOTAL", Money.formatRupiah(order.total))
        esc.bold(false)
        esc.pair("Bayar (${order.methodName})", Money.formatRupiah(order.tendered))
        if (order.isCash && order.change > 0) {
            esc.pair("Kembali", Money.formatRupiah(order.change))
        }
        esc.feed(1)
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
