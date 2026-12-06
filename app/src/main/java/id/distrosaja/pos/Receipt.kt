package id.distrosaja.pos

/**
 * Builds the ESC/POS receipt bytes for a sale. Pure Kotlin — covered
 * by manual-build/tests/LogicTests.kt. The bytes are sent to the
 * printer by BluetoothPrinter.kt.
 *
 * The receipt is the APP'S OWN design (v0.8.0), configured in
 * Settings > "Desain Struk" (see [ReceiptDesignSettings]). It no
 * longer depends on Odoo's pos.receipt.design: v0.7.0-v0.7.2
 * rendered the receipt from that design, which comes from the
 * third-party Receipt Designer module — an Odoo owner without
 * that module got a broken receipt. The layout below is the
 * original app receipt (v0.3.0-v0.6.0), with the v0.7.1-v0.7.2
 * printing fixes kept (BitImage ESC * logo, optOdooString,
 * wrap with LF, QR from access_token).
 *
 * Block order (width = 32 chars for 58mm, 48 for 80mm):
 *   logo (ESC * bit-image, only when enabled and a logo exists)
 *   company name (bold, centered)
 *   address / "Tel: {phone}" / email / website (centered,
 *     only the enabled lines; format "{zip} {city}" — the format
 *     the owner approved in v0.7.2; country is NOT printed)
 *   header text (centered, app-owned; seeded once from
 *     pos.config receipt_header)
 *   --------------------------------
 *   No. Struk: <ref>            <date in WIB>
 *   Kasir: <cashier name>       (only when enabled)
 *   Pelanggan: <name>           (only when enabled and set)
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
 *   footer text (centered, app-owned; seeded once from
 *     pos.config receipt_footer)
 *   Terima kasih (centered, only when enabled)
 *   QR code (only when enabled and the order has a ticket URL)
 *
 * The content is built once as [ReceiptLine]s by [lines]; [build]
 * renders them to ESC/POS bytes and [previewText] renders the
 * SAME lines to plain text, so the Settings preview is exactly
 * what will print (logo and QR show as [Logo] / [Kode QR]).
 *
 * Nothing is hardcoded to one shop: store name, address and
 * contact come from [ReceiptInfo] (filled from res.company when
 * the cashier loads); the header/footer texts come from the
 * app's design settings.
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
    /** pos.config receipt_header (cached Odoo value; used only to seed the app's design). */
    val receiptHeader: String = "",
    /** pos.config receipt_footer (cached Odoo value; used only to seed the app's design). */
    val receiptFooter: String = "",
    /** Display name of the logged-in user (res.users name). */
    val cashierName: String = ""
)

/** One line of the receipt, in print order. Rendered by [Receipt.build] and [Receipt.previewText]. */
sealed class ReceiptLine {
    data class Center(val text: String, val bold: Boolean = false) : ReceiptLine()
    data class Left(val text: String) : ReceiptLine()
    data class Pair(val left: String, val right: String, val bold: Boolean = false) : ReceiptLine()
    data class Separator(val style: String = "dashed") : ReceiptLine()
    object Logo : ReceiptLine()
    data class Qr(val url: String) : ReceiptLine()
}

object Receipt {

    /**
     * The receipt content as lines, in print order. Pure function
     * of (order, ref, store, info, design, hasLogo, qrUrl) — the
     * renderer never reads anything from Odoo, so the same inputs
     * always produce the same receipt.
     *
     * [hasLogo] is whether a company logo file exists (the caller
     * checks receiptLogoFile); [qrUrl] is the ticket-validation
     * URL, or null when the order has no access token.
     */
    fun lines(
        order: PendingOrder,
        orderRef: String,
        storeName: String,
        info: ReceiptInfo,
        design: ReceiptDesignSettings,
        hasLogo: Boolean,
        qrUrl: String?,
        taxAmount: Double = 0.0
    ): List<ReceiptLine> {
        val out = ArrayList<ReceiptLine>()
        if (design.showLogo && hasLogo) out.add(ReceiptLine.Logo)
        out.add(ReceiptLine.Center(storeName, bold = true))
        if (design.showStoreInfo) {
            if (design.showAddress) {
                if (info.street.isNotBlank()) out.add(ReceiptLine.Center(info.street))
                if (info.street2.isNotBlank()) out.add(ReceiptLine.Center(info.street2))
                val zipCity = listOf(info.zip, info.city)
                    .filter { it.isNotBlank() }.joinToString(" ")
                if (zipCity.isNotBlank()) out.add(ReceiptLine.Center(zipCity))
            }
            if (design.showPhone && info.phone.isNotBlank()) {
                out.add(ReceiptLine.Center("Tel: ${info.phone}"))
            }
            if (design.showEmail && info.email.isNotBlank()) {
                out.add(ReceiptLine.Center(info.email))
            }
            if (design.showWebsite && info.website.isNotBlank()) {
                out.add(ReceiptLine.Center(info.website))
            }
        }
        if (design.headerText.isNotBlank()) {
            out.add(ReceiptLine.Center(design.headerText))
        }
        out.add(ReceiptLine.Separator("dashed"))
        val wibDate = Attendance.formatWib(order.dateOrder)
        if (wibDate.isNotEmpty()) {
            out.add(ReceiptLine.Pair("No. Struk: $orderRef", wibDate))
        } else {
            out.add(ReceiptLine.Left("No. Struk: $orderRef"))
        }
        if (design.showCashier && info.cashierName.isNotBlank()) {
            out.add(ReceiptLine.Left("Kasir: ${info.cashierName}"))
        }
        if (design.showCustomer && order.partnerName.isNotEmpty()) {
            out.add(ReceiptLine.Left("Pelanggan: ${order.partnerName}"))
        }
        out.add(ReceiptLine.Separator("dashed"))
        for (line in order.lines) {
            out.add(ReceiptLine.Left(line.name))
            val lineTotal = line.qty * line.price * (1.0 - line.discount / 100.0)
            out.add(
                ReceiptLine.Pair(
                    "  ${formatQty(line.qty)} x ${Money.formatRupiah(line.price)}",
                    Money.formatRupiah(lineTotal)
                )
            )
            if (line.discount > 0) {
                val saved = line.qty * line.price * line.discount / 100.0
                out.add(
                    ReceiptLine.Pair(
                        "  Diskon ${formatQty(line.discount)}%",
                        "-${Money.formatRupiah(saved)}"
                    )
                )
            }
        }
        out.add(ReceiptLine.Separator("dashed"))
        val subtotal = order.lines.sumOf { it.qty * it.price }
        val discountTotal = order.lines.sumOf {
            it.qty * it.price * it.discount / 100.0
        }
        if (discountTotal > 0) {
            out.add(ReceiptLine.Pair("Subtotal", Money.formatRupiah(subtotal)))
            out.add(ReceiptLine.Pair("Diskon", "-${Money.formatRupiah(discountTotal)}"))
        }
        if (taxAmount > 0) {
            out.add(ReceiptLine.Pair("Pajak", Money.formatRupiah(taxAmount)))
        }
        out.add(ReceiptLine.Pair("TOTAL", Money.formatRupiah(order.total), bold = true))
        out.add(ReceiptLine.Pair("Bayar (${order.methodName})", Money.formatRupiah(order.tendered)))
        if (order.isCash && order.change > 0) {
            out.add(ReceiptLine.Pair("Kembali", Money.formatRupiah(order.change)))
        }
        out.add(ReceiptLine.Separator("dashed"))
        if (design.footerText.isNotBlank()) {
            out.add(ReceiptLine.Center(design.footerText))
        }
        if (design.showThanks) out.add(ReceiptLine.Center("Terima kasih"))
        if (design.showQr && !qrUrl.isNullOrBlank()) {
            out.add(ReceiptLine.Qr(qrUrl))
        }
        return out
    }

    fun build(
        order: PendingOrder,
        orderRef: String,
        storeName: String,
        configName: String,
        width: Int,
        info: ReceiptInfo = ReceiptInfo(),
        taxAmount: Double = 0.0,
        design: ReceiptDesignSettings = ReceiptDesignSettings.defaults(),
        logoRaster: ByteArray? = null,
        qrUrl: String? = null
    ): ByteArray {
        // configName is kept in the signature for compatibility with
        // older call sites but is not printed: the receipt has no
        // POS-config line.
        val hasLogo = logoRaster != null && logoRaster.isNotEmpty()
        val content = lines(order, orderRef, storeName, info, design, hasLogo, qrUrl, taxAmount)
        val esc = EscPos(width)
        esc.init()
        for (line in content) {
            when (line) {
                is ReceiptLine.Logo -> {
                    // hasLogo guarantees logoRaster is non-null here.
                    // v0.8.1: center the image (ESC * prints at the
                    // current alignment, which is left after init —
                    // the v0.8.0 logo printed top-LEFT, photo proof).
                    // The QR block uses the same pattern and prints
                    // centered on this printer. Restore left alignment
                    // afterwards so the following blocks are unaffected.
                    esc.alignCenter()
                    esc.rasterImage(logoRaster!!)
                    esc.feed(1)
                    esc.alignLeft()
                }
                is ReceiptLine.Center -> {
                    esc.alignCenter()
                    if (line.bold) esc.bold(true)
                    esc.textLine(line.text)
                    if (line.bold) esc.bold(false)
                    esc.alignLeft()
                }
                is ReceiptLine.Left -> esc.textLine(line.text)
                is ReceiptLine.Pair -> {
                    if (line.bold) esc.bold(true)
                    esc.pair(line.left, line.right)
                    if (line.bold) esc.bold(false)
                }
                is ReceiptLine.Separator -> esc.separator(line.style)
                is ReceiptLine.Qr -> {
                    esc.alignCenter()
                    esc.qrCode(line.url, 2)
                    esc.feed(1)
                    esc.alignLeft()
                }
            }
        }
        esc.feed(2)
        esc.cut()
        return esc.bytes()
    }

    /**
     * Packing slip for a WEB order (v0.11.0) — NOT a POS receipt.
     * The cashier prints it to pick and pack the order. It is
     * clearly marked as a web order ("PESANAN WEB" + "Slip
     * pengepakan — bukan struk penjualan") and has NO payment
     * block, NO QR code, NO footer text and NO "Terima kasih":
     * nothing about it may be mistaken for a sales receipt.
     * Pure function of (order, storeName, info, design, hasLogo).
     */
    fun webSlipLines(
        order: WebOrder,
        storeName: String,
        info: ReceiptInfo,
        design: ReceiptDesignSettings,
        hasLogo: Boolean
    ): List<ReceiptLine> {
        val out = ArrayList<ReceiptLine>()
        if (design.showLogo && hasLogo) out.add(ReceiptLine.Logo)
        out.add(ReceiptLine.Center(storeName, bold = true))
        out.add(ReceiptLine.Center("PESANAN WEB", bold = true))
        out.add(ReceiptLine.Separator("dashed"))
        val wibDate = Attendance.formatWib(order.dateOrder)
        if (wibDate.isNotEmpty()) {
            out.add(ReceiptLine.Pair("No. Pesanan: ${order.ref}", wibDate))
        } else {
            out.add(ReceiptLine.Left("No. Pesanan: ${order.ref}"))
        }
        out.add(ReceiptLine.Left("Status: ${WebOrders.statusPill(order)}"))
        val customerName = order.customer.name.ifEmpty { order.partnerName }
        if (customerName.isNotBlank()) {
            out.add(ReceiptLine.Left("Pelanggan: $customerName"))
        }
        if (order.customer.phone.isNotBlank()) {
            out.add(ReceiptLine.Left("Telp: ${order.customer.phone}"))
        }
        if (order.customer.email.isNotBlank()) {
            out.add(ReceiptLine.Left(order.customer.email))
        }
        for (line in order.customer.addressLines()) {
            out.add(ReceiptLine.Left(line))
        }
        out.add(ReceiptLine.Separator("dashed"))
        for (line in order.lines) {
            out.add(ReceiptLine.Left(line.name))
            out.add(
                ReceiptLine.Pair(
                    "  ${formatQty(line.qty)} x ${Money.formatRupiah(line.price)}",
                    Money.formatRupiah(line.subtotal)
                )
            )
        }
        out.add(ReceiptLine.Separator("dashed"))
        out.add(ReceiptLine.Pair("TOTAL", Money.formatRupiah(order.total), bold = true))
        out.add(ReceiptLine.Separator("dashed"))
        out.add(ReceiptLine.Center("Slip pengepakan — bukan struk penjualan"))
        return out
    }

    /** Renders [webSlipLines] to ESC/POS bytes (same renderer as the receipt). */
    fun buildWebSlip(
        order: WebOrder,
        storeName: String,
        width: Int,
        info: ReceiptInfo = ReceiptInfo(),
        design: ReceiptDesignSettings = ReceiptDesignSettings.defaults(),
        logoRaster: ByteArray? = null
    ): ByteArray {
        val hasLogo = logoRaster != null && logoRaster.isNotEmpty()
        val content = webSlipLines(order, storeName, info, design, hasLogo)
        val esc = EscPos(width)
        esc.init()
        for (line in content) {
            when (line) {
                is ReceiptLine.Logo -> {
                    esc.alignCenter()
                    esc.rasterImage(logoRaster!!)
                    esc.feed(1)
                    esc.alignLeft()
                }
                is ReceiptLine.Center -> {
                    esc.alignCenter()
                    if (line.bold) esc.bold(true)
                    esc.textLine(line.text)
                    if (line.bold) esc.bold(false)
                    esc.alignLeft()
                }
                is ReceiptLine.Left -> esc.textLine(line.text)
                is ReceiptLine.Pair -> {
                    if (line.bold) esc.bold(true)
                    esc.pair(line.left, line.right)
                    if (line.bold) esc.bold(false)
                }
                is ReceiptLine.Separator -> esc.separator(line.style)
                is ReceiptLine.Qr -> {
                    // Never emitted by the packing slip.
                }
            }
        }
        esc.feed(2)
        esc.cut()
        return esc.bytes()
    }

    /**
     * The receipt as plain text, for the Settings preview. Renders
     * the SAME [lines] as [build] (logo as "[Logo]", QR as
     * "[Kode QR]"), so the preview is exactly what will print.
     * Contains no ESC bytes.
     */
    fun previewText(
        order: PendingOrder,
        orderRef: String,
        storeName: String,
        info: ReceiptInfo,
        design: ReceiptDesignSettings,
        width: Int,
        hasLogo: Boolean,
        qrUrl: String?
    ): String {
        val esc = EscPos(width)
        val sb = StringBuilder()
        fun center(text: String): String {
            val wrapped = esc.wrap(text)
            return wrapped.joinToString("\n") { line ->
                val pad = ((width - line.length).coerceAtLeast(0)) / 2
                " ".repeat(pad) + line
            }
        }
        fun pair(left: String, right: String): String {
            return if (left.length + right.length + 1 <= width) {
                left + " ".repeat(width - left.length - right.length) + right
            } else {
                "$left\n${" ".repeat((width - right.length).coerceAtLeast(0))}$right"
            }
        }
        for (line in lines(order, orderRef, storeName, info, design, hasLogo, qrUrl)) {
            when (line) {
                is ReceiptLine.Logo -> sb.append(center("[Logo]")).append("\n")
                is ReceiptLine.Center -> sb.append(center(line.text)).append("\n")
                is ReceiptLine.Left -> {
                    for (part in esc.wrap(line.text)) sb.append(part).append("\n")
                }
                is ReceiptLine.Pair -> sb.append(pair(line.left, line.right)).append("\n")
                is ReceiptLine.Separator -> {
                    val ch = if (line.style == "solid") "=" else "-"
                    sb.append(ch.repeat(width)).append("\n")
                }
                is ReceiptLine.Qr -> sb.append(center("[Kode QR]")).append("\n")
            }
        }
        return sb.toString().trimEnd('\n')
    }

    /**
     * A consistent sample order for the Settings preview (and the
     * tests): 1 x Kaos Distro (L) Rp150.000 + 2 x Kopi Gula Aren
     * Rp18.000 (-10%) = Rp182.400; tendered Rp200.000 cash,
     * change Rp17.600; customer "Pelanggan Contoh".
     */
    fun sampleOrder(): PendingOrder = PendingOrder(
        uuid = "contoh",
        sessionId = 1L,
        configId = 1L,
        companyId = 1L,
        userId = 1,
        total = 182400.0,
        tendered = 200000.0,
        change = 17600.0,
        methodId = 1L,
        methodName = "Cash",
        isCash = true,
        dateOrder = "2026-12-06 10:00:00",
        lines = listOf(
            PendingLine(1L, "Kaos Distro (L)", 1.0, 150000.0, emptyList(), 1L),
            PendingLine(2L, "Kopi Gula Aren", 2.0, 18000.0, emptyList(), 1L, 10.0)
        ),
        createdAt = 0L,
        partnerId = 1L,
        partnerName = "Pelanggan Contoh"
    )

    /** 2.0 -> "2"; 1.5 -> "1.5". */
    fun formatQty(qty: Double): String {
        return if (qty == kotlin.math.floor(qty)) {
            qty.toLong().toString()
        } else {
            qty.toString().trimEnd('0').trimEnd('.')
        }
    }
}
