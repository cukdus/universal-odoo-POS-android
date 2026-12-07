package id.distrosaja.pos

import org.json.JSONObject

/**
 * JVM unit tests for the pure-logic files (no Android classes).
 *
 * Run:
 *   kotlinc -cp manual-build/deps/json-20240303.jar -d /tmp/pos-tests \
 *     app/src/main/java/id/distrosaja/pos/Money.kt \
 *     app/src/main/java/id/distrosaja/pos/Cart.kt \
 *     app/src/main/java/id/distrosaja/pos/EscPos.kt \
 *     app/src/main/java/id/distrosaja/pos/ProductImage.kt \
 *     app/src/main/java/id/distrosaja/pos/PendingOrders.kt \
 *     app/src/main/java/id/distrosaja/pos/PosOrderDict.kt \
 *     app/src/main/java/id/distrosaja/pos/Receipt.kt \
 *     app/src/main/java/id/distrosaja/pos/ReceiptDesignSettings.kt \
 *     app/src/main/java/id/distrosaja/pos/BitImage.kt \
 *     app/src/main/java/id/distrosaja/pos/OdooJson.kt \
 *     app/src/main/java/id/distrosaja/pos/PinLogin.kt \
 *     app/src/main/java/id/distrosaja/pos/LaunchRoute.kt \
 *     app/src/main/java/id/distrosaja/pos/Attendance.kt \
 *     app/src/main/java/id/distrosaja/pos/Revenue.kt \
 *     app/src/main/java/id/distrosaja/pos/VariantSelection.kt \
 *     app/src/main/java/id/distrosaja/pos/ShopProduct.kt \
 *     app/src/main/java/id/distrosaja/pos/PosModels.kt \
 *     app/src/main/java/id/distrosaja/pos/DataCache.kt \
 *     app/src/main/java/id/distrosaja/pos/CashierMenu.kt \
 *     app/src/main/java/id/distrosaja/pos/WebOrder.kt \
 *     app/src/main/java/id/distrosaja/pos/ShopDataStore.kt \
 *     app/src/main/java/id/distrosaja/pos/ProductFilter.kt \
 *     app/src/main/java/id/distrosaja/pos/PaymentValidation.kt \
 *     app/src/main/java/id/distrosaja/pos/CartSheet.kt \
 *     app/src/main/java/id/distrosaja/pos/DialogGeometry.kt \
 *     app/src/main/java/id/distrosaja/pos/FlowRows.kt \
 *     manual-build/tests/LogicTests.kt
 *   java -cp /tmp/pos-tests:manual-build/deps/json-20240303.jar:/home/hatch/.local/kotlinc/lib/kotlin-stdlib.jar \
 *     id.distrosaja.pos.LogicTestsKt
 *
 * Layout regression test (v0.15.1 — static XML/drawable/source
 * checks for the owner's tablet photos) lives in
 * manual-build/tests/LayoutTests.kt and has its own main; run it with:
 *   kotlinc -d /tmp/pos-layout-tests manual-build/tests/LayoutTests.kt
 *   java -cp /tmp/pos-layout-tests:/home/hatch/.local/kotlinc/lib/kotlin-stdlib.jar \
 *     id.distrosaja.pos.LayoutTestsKt
 *
 *
 * View-cast regression test (v0.14.2 cold-start crash — every
 * findViewById<T> checked against the XML tag it inflates) lives in
 * manual-build/tests/ViewCastTests.kt and has its own main; run it with:
 *   kotlinc -d /tmp/pos-cast-tests manual-build/tests/ViewCastTests.kt
 *   java -cp /tmp/pos-cast-tests:/home/hatch/.local/kotlinc/lib/kotlin-stdlib.jar \
 *     id.distrosaja.pos.ViewCastTestsKt
 * (A quick Python version of the same audit is manual-build/audit_casts.py.)
 *
 * The org.json jar is fetched with curl (test-only, gitignored) —
 * see BUILD_LOG.md v0.3.0.
 */
private var failures = 0

private fun check(name: String, condition: Boolean) {
    if (condition) {
        println("PASS: $name")
    } else {
        failures++
        println("FAIL: $name")
    }
}

private fun sampleOrder(): PendingOrder = PendingOrder(
    uuid = "test-uuid-1",
    sessionId = 12L,
    configId = 1L,
    companyId = 1L,
    userId = 7,
    total = 310000.0,
    tendered = 350000.0,
    change = 40000.0,
    methodId = 1L,
    methodName = "Cash",
    isCash = true,
    dateOrder = "2026-12-06 10:00:00",
    lines = listOf(
        PendingLine(311L, "Stamp Nosurrender (XL)", 1.0, 135000.0, listOf(9L), 1L),
        PendingLine(600L, "Ts On Tour 26 (XL)", 1.0, 175000.0, listOf(9L), 1L)
    ),
    createdAt = 1796500000000L
)

fun main() {
    // ---- Money ----
    check("format 135000", Money.formatRupiah(135000.0) == "Rp135.000")
    check("format 0", Money.formatRupiah(0.0) == "Rp0")
    check("format 1000", Money.formatRupiah(1000.0) == "Rp1.000")
    check("format 175000", Money.formatRupiah(175000.0) == "Rp175.000")
    check("format 1000000", Money.formatRupiah(1000000.0) == "Rp1.000.000")
    check("format negative", Money.formatRupiah(-5000.0) == "-Rp5.000")
    check("parse plain", Money.parseRupiah("135000") == 135000.0)
    check("parse dotted", Money.parseRupiah("135.000") == 135000.0)
    check("parse Rp prefix", Money.parseRupiah("Rp135.000") == 135000.0)
    check("parse empty -> null", Money.parseRupiah("") == null)
    check("parse junk -> null", Money.parseRupiah("abc") == null)
    check("change", Money.change(200000.0, 135000.0) == 65000.0)
    check("change negative", Money.change(100000.0, 135000.0) == -35000.0)

    // ---- Cart ----
    val productA = CartProduct(311L, "Stamp Nosurrender (XL)", 135000.0, listOf(9L), 1L)
    val productB = CartProduct(600L, "Ts On Tour 26 (XL)", 175000.0, listOf(9L), 1L)
    val cart = Cart()
    check("cart empty", cart.isEmpty())
    cart.add(productA)
    check("cart add 1", cart.total() == 135000.0 && cart.itemCount() == 1.0)
    cart.add(productA)
    check("cart add same -> qty 2", cart.lines().size == 1 && cart.lines()[0].qty == 2.0 && cart.total() == 270000.0)
    cart.add(productB)
    check("cart add other", cart.lines().size == 2 && cart.total() == 445000.0)
    cart.increment(600L)
    check("cart increment", cart.lines().first { it.product.id == 600L }.qty == 2.0)
    cart.decrement(600L)
    check("cart decrement", cart.lines().first { it.product.id == 600L }.qty == 1.0)
    cart.decrement(311L)
    check("cart decrement to 1", cart.lines().first { it.product.id == 311L }.qty == 1.0)
    cart.decrement(311L)
    check("cart decrement removes at 0", cart.lines().none { it.product.id == 311L })
    cart.remove(600L)
    check("cart remove", cart.isEmpty())
    cart.add(productA, 3.0)
    cart.clear()
    check("cart clear", cart.isEmpty() && cart.total() == 0.0)

    // ---- Cart discount (v0.4.0) ----
    val cartD = Cart()
    cartD.add(productA, 2.0) // 2 x 135000
    check("cart no discount", cartD.total() == 270000.0 && cartD.discountAmount() == 0.0)
    cartD.setDiscount(311L, 10.0)
    check("cart 10% discount", cartD.total() == 243000.0 && cartD.subtotal() == 270000.0 && cartD.discountAmount() == 27000.0)
    check("cart line amount discounted", cartD.lines()[0].amount() == 243000.0)
    cartD.setDiscount(311L, 150.0)
    check("cart discount clamped to 100", cartD.lines()[0].discount == 100.0 && cartD.total() == 0.0)
    cartD.setDiscount(311L, -5.0)
    check("cart discount clamped to 0", cartD.lines()[0].discount == 0.0 && cartD.total() == 270000.0)
    cartD.setDiscount(999L, 50.0)
    check("cart discount missing product no-op", cartD.lines().size == 1 && cartD.total() == 270000.0)

    // ---- CategoryFilter (v0.4.0) ----
    check("category all", CategoryFilter.matches(listOf(4L, 5L), null))
    check("category hit", CategoryFilter.matches(listOf(4L, 5L), 5L))
    check("category miss", !CategoryFilter.matches(listOf(4L, 5L), 7L))
    check("category empty list", !CategoryFilter.matches(emptyList(), 4L))

    // ---- BarcodeLookup (v0.4.0) ----
    val codes = listOf(
        ProductCode("BR000001", "TS-001"),
        ProductCode(null, "HD-002"),
        ProductCode("br000003", null)
    )
    check("barcode exact", BarcodeLookup.findByCode(codes, "BR000001") == codes[0])
    check("barcode case-insensitive", BarcodeLookup.findByCode(codes, "br000003") == codes[2])
    check("barcode default_code", BarcodeLookup.findByCode(codes, "HD-002") == codes[1])
    check("barcode trimmed", BarcodeLookup.findByCode(codes, "  BR000001  ") == codes[0])
    check("barcode no match", BarcodeLookup.findByCode(codes, "BR999999") == null)
    check("barcode empty", BarcodeLookup.findByCode(codes, "   ") == null)

    // ---- ProductImage (v0.4.0) ----
    val helloBytes = ProductImage.decodeBase64("aGVsbG8=")
    check("image decode base64", helloBytes != null && String(helloBytes!!, Charsets.US_ASCII) == "hello")
    check("image decode blank", ProductImage.decodeBase64("") == null)
    check("image decode null", ProductImage.decodeBase64(null) == null)
    check("image decode invalid", ProductImage.decodeBase64("!!!not-base64!!!") == null)
    check("image initial", ProductImage.initial("Stamp Nosurrender") == "S")
    check("image initial digit", ProductImage.initial(" 123abc") == "1")
    check("image initial empty", ProductImage.initial("") == "?")

    // ---- EscPos ----
    val esc = EscPos(32)
    esc.init()
    val initBytes = esc.bytes()
    check("esc init = ESC @", initBytes.size == 2 && initBytes[0] == 0x1B.toByte() && initBytes[1] == 0x40.toByte())
    val sep = EscPos(32).separator().bytes()
    check("separator 32 dashes + LF", sep.size == 33 && sep.count { it == '-'.code.toByte() } == 32)
    val sep48 = EscPos(48).separator().bytes()
    check("separator 48 dashes", sep48.count { it == '-'.code.toByte() } == 48)
    val cut = EscPos(32).cut().bytes()
    check("cut = GS V 0", cut.size == 3 && cut[0] == 0x1D.toByte() && cut[1] == 0x56.toByte() && cut[2] == 0x00.toByte())
    val bold = EscPos(32).bold(true).textLine("X").bold(false).bytes()
    check("bold on/off sequences", bold[0] == 0x1B.toByte() && bold[1] == 0x45.toByte() && bold[2] == 0x01.toByte())
    val pair = EscPos(32).pair("TOTAL", "Rp310.000").bytes()
    val pairText = String(pair, Charsets.US_ASCII)
    check("pair fits one line", pairText.contains("TOTAL") && pairText.contains("Rp310.000") && pairText.trimEnd('\n').length == 32)
    val wrapped = EscPos(10).wrap("abcdefghij klmnop")
    check("wrap splits long text", wrapped.size == 2 && wrapped[0] == "abcdefghij" && wrapped[1] == "klmnop")
    val ascii = EscPos(32).textLine("café").bytes()
    check("non-ascii replaced", String(ascii, Charsets.US_ASCII).contains("caf?"))

    // ---- PendingOrders ----
    val order = sampleOrder()
    val encoded = PendingOrders.encode(listOf(order))
    val decoded = PendingOrders.decode(encoded)
    check("pending round-trip count", decoded.size == 1)
    check("pending round-trip uuid", decoded[0].uuid == "test-uuid-1")
    check("pending round-trip total", decoded[0].total == 310000.0)
    check("pending round-trip lines", decoded[0].lines.size == 2 && decoded[0].lines[1].productId == 600L)
    check("pending round-trip tax", decoded[0].lines[0].taxIds == listOf(9L))
    check("pending decode blank", PendingOrders.decode("").isEmpty())
    check("pending decode corrupt", PendingOrders.decode("not json{{").isEmpty())
    check("pending decode empty list", PendingOrders.decode("[]").isEmpty())

    // ---- PendingOrders v0.4.0 fields ----
    val orderDisc = sampleOrder().copy(
        lines = listOf(PendingLine(311L, "Stamp Nosurrender (XL)", 2.0, 135000.0, listOf(9L), 1L, 10.0)),
        partnerId = 17L,
        partnerName = "Rusmiasih"
    )
    val encDisc = PendingOrders.encode(listOf(orderDisc))
    val decDisc = PendingOrders.decode(encDisc)
    check("pending discount round-trip", decDisc.size == 1 && decDisc[0].lines[0].discount == 10.0)
    check("pending partner round-trip", decDisc[0].partnerId == 17L && decDisc[0].partnerName == "Rusmiasih")
    check("pending old JSON defaults", PendingOrders.decode(PendingOrders.encode(listOf(sampleOrder())))[0].partnerId == -1L)

    // ---- PosOrderDict ----
    val dict = PosOrderDict.build(order)
    check("dict uuid", dict.getString("uuid") == "test-uuid-1")
    check("dict session/config/company", dict.getLong("session_id") == 12L && dict.getLong("config_id") == 1L && dict.getLong("company_id") == 1L)
    check("dict state paid", dict.getString("state") == "paid")
    check("dict amounts", dict.getDouble("amount_total") == 310000.0 && dict.getDouble("amount_paid") == 350000.0 && dict.getDouble("amount_return") == 40000.0)
    val lines = dict.getJSONArray("lines")
    check("dict lines count", lines.length() == 2)
    val line0 = lines.getJSONArray(0).getJSONObject(2)
    check("dict line fields", line0.getLong("product_id") == 311L && line0.getDouble("qty") == 1.0 && line0.getDouble("price_unit") == 135000.0)
    check("dict line full name", line0.getString("full_product_name") == "Stamp Nosurrender (XL)")
    check("dict line tax command", line0.getJSONArray("tax_ids").toString() == "[[6,0,[9]]]")
    check("dict line subtotal", line0.getDouble("price_subtotal") == 135000.0)
    check("dict line uuid", line0.getString("uuid") == "test-uuid-1-L1")
    val payments = dict.getJSONArray("payment_ids")
    val pay0 = payments.getJSONArray(0).getJSONObject(2)
    check("dict payment", pay0.getDouble("amount") == 350000.0 && pay0.getLong("payment_method_id") == 1L && pay0.getString("payment_date") == "2026-12-06 10:00:00")
    check("nowUtc format", PosOrderDict.nowUtc().matches(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}")))
    check("newUuid unique", PosOrderDict.newUuid() != PosOrderDict.newUuid())

    // ---- PosOrderDict v0.4.0: discount + partner ----
    val dictDisc = PosOrderDict.build(orderDisc)
    check("dict partner id", dictDisc.getLong("partner_id") == 17L)
    val dLine0 = dictDisc.getJSONArray("lines").getJSONArray(0).getJSONObject(2)
    check("dict line discount", dLine0.getDouble("discount") == 10.0)
    check("dict line subtotal discounted", dLine0.getDouble("price_subtotal") == 243000.0 && dLine0.getDouble("price_subtotal_incl") == 243000.0)
    check("dict no partner -> false", dict.get("partner_id") == JSONObject.NULL || dict.optLong("partner_id", -1L) == -1L || dict.get("partner_id") == false)

    // ---- Receipt ----
    val receipt = Receipt.build(order, "2614-1-000020", "Distro SaJa", "Distro SaJa", 32)
    val receiptText = String(receipt, Charsets.US_ASCII)
    check("receipt starts ESC @", receipt[0] == 0x1B.toByte() && receipt[1] == 0x40.toByte())
    check("receipt has store + ref", receiptText.contains("Distro SaJa") && receiptText.contains("2614-1-000020"))
    check("receipt has items + total", receiptText.contains("Stamp Nosurrender") && receiptText.contains("TOTAL") && receiptText.contains("Rp310.000"))
    check("receipt has payment + change", receiptText.contains("Cash") && receiptText.contains("Rp350.000") && receiptText.contains("Rp40.000"))
    check("receipt ends with cut", receipt[receipt.size - 3] == 0x1D.toByte() && receipt[receipt.size - 2] == 0x56.toByte())
    check("receipt thank you", receiptText.contains("Terima kasih"))
    check("formatQty whole", Receipt.formatQty(2.0) == "2")
    check("formatQty fraction", Receipt.formatQty(1.5) == "1.5")

    // ---- Receipt v0.4.0: discount + customer ----
    val receiptDisc = Receipt.build(orderDisc, "2614-1-000021", "Distro SaJa", "Distro SaJa", 32)
    val receiptDiscText = String(receiptDisc, Charsets.US_ASCII)
    check("receipt shows customer", receiptDiscText.contains("Pelanggan: Rusmiasih"))
    check("receipt shows line discount", receiptDiscText.contains("Diskon 10%") && receiptDiscText.contains("-Rp27.000"))
    check("receipt shows discount total", receiptDiscText.contains("Diskon"))

    // ---- CategoryTree (v0.4.1) ----
    // Real hierarchy from this Odoo (pos.category): 4 roots + children.
    val cats = listOf(
        CategoryNode(1L, "Events", null),
        CategoryNode(2L, "Accessories", null),
        CategoryNode(10L, "Bag", 2L),
        CategoryNode(3L, "Fashion", null),
        CategoryNode(4L, "T-Shirt", 3L),
        CategoryNode(19L, "Hoodie", 3L),
        CategoryNode(14L, "Lifesyle", null),
        CategoryNode(15L, "Other", 14L)
    )
    check("tree roots", CategoryTree.roots(cats).map { it.id }.toSet() == setOf(1L, 2L, 3L, 14L))
    check("tree children fashion", CategoryTree.children(cats, 3L).map { it.id }.toSet() == setOf(4L, 19L))
    check("tree children none", CategoryTree.children(cats, 1L).isEmpty())
    check("tree descendants fashion", CategoryTree.descendantIds(cats, 3L) == setOf(3L, 4L, 19L))
    check("tree descendants leaf", CategoryTree.descendantIds(cats, 4L) == setOf(4L))
    check("tree match all", CategoryTree.matches(listOf(4L), null, cats))
    check("tree match parent hits child product", CategoryTree.matches(listOf(4L), 3L, cats))
    check("tree match child exact", CategoryTree.matches(listOf(4L), 4L, cats))
    check("tree match other child misses", !CategoryTree.matches(listOf(4L), 19L, cats))
    check("tree match other root misses", !CategoryTree.matches(listOf(10L), 3L, cats))
    check("tree match empty list", !CategoryTree.matches(emptyList(), 4L, cats))

    // ---- VariantSelection (v0.4.1) ----
    // NS Kempol (template 174): Brand 1 nilai; Size M/L/XL;
    // Lengan Panjang (+15.000) / Pendek; Color Doreng / Army Green.
    val kempolPtavs = listOf(
        PtavInfo(587L, 1L, "Brand", 11L, "No Surrender"),
        PtavInfo(588L, 2L, "Size", 19L, "M"),
        PtavInfo(589L, 2L, "Size", 20L, "L"),
        PtavInfo(590L, 2L, "Size", 21L, "XL"),
        PtavInfo(591L, 3L, "Lengan", 26L, "Panjang"),
        PtavInfo(592L, 3L, "Lengan", 27L, "Pendek"),
        PtavInfo(593L, 5L, "Color", 29L, "Doreng"),
        PtavInfo(594L, 5L, "Color", 30L, "Army Green")
    )
    val kempolVariants = ArrayList<ProductVariant>()
    var vid = 651L
    for (size in listOf(588L, 589L, 590L)) {
        for (lengan in listOf(591L, 592L)) {
            for (color in listOf(593L, 594L)) {
                val price = if (lengan == 591L) 170000.0 else 155000.0
                kempolVariants.add(
                    ProductVariant(vid++, setOf(587L, size, lengan, color), price)
                )
            }
        }
    }
    val groups = VariantSelection.attributeGroups(kempolPtavs)
    check("variant groups hide single-value Brand", groups.map { it.name } == listOf("Size", "Lengan", "Color"))
    check("variant group Size values", groups[0].values.map { it.name } == listOf("M", "L", "XL"))
    check("variant group Lengan values", groups[1].values.map { it.name } == listOf("Panjang", "Pendek"))
    check("variant group Color values", groups[2].values.map { it.name } == listOf("Doreng", "Army Green"))
    check("variant match none selected", VariantSelection.matching(kempolVariants, emptyMap()).size == 12)
    check("variant match Lengan Panjang", VariantSelection.matching(kempolVariants, mapOf(3L to 591L)).size == 6)
    check("variant match Panjang+Doreng", VariantSelection.matching(kempolVariants, mapOf(3L to 591L, 5L to 593L)).size == 3)
    val fullPick = mapOf(2L to 588L, 3L to 591L, 5L to 593L)
    val matched = VariantSelection.matching(kempolVariants, fullPick)
    check("variant match full pick is one", matched.size == 1 && matched[0].productId == 651L && matched[0].price == 170000.0)
    check(
        "variant label",
        VariantSelection.label(matched[0], kempolPtavs, groups) == "M, Panjang, Doreng"
    )
    check("variant price single", VariantSelection.priceText(listOf(kempolVariants[0])) == "Rp170.000")
    check("variant price range", VariantSelection.priceText(kempolVariants) == "Rp155.000 – Rp170.000")
    val singleVariant = listOf(ProductVariant(900L, setOf(587L), 135000.0))
    check("variant single groups empty", VariantSelection.attributeGroups(listOf(kempolPtavs[0])).isEmpty())
    check("variant single price text", VariantSelection.priceText(singleVariant) == "Rp135.000")

    // ---- Attendance ----
    // Odoo stores UTC; 2026-12-06 10:00 WIB = 03:00 UTC.
    check(
        "attendance format WIB",
        Attendance.formatWib("2026-12-06 03:00:00") == "2026-12-06 10:00"
    )
    check("attendance format empty", Attendance.formatWib("") == "")
    check("attendance format false", Attendance.formatWib("false") == "")
    check(
        "attendance parse UTC millis",
        Attendance.parseUtcMillis("2026-12-06 03:00:00") == 1796526000000L
    )
    check("attendance parse bad", Attendance.parseUtcMillis("bukan tanggal") == -1L)
    check(
        "attendance today start UTC",
        Attendance.todayStartUtcString(java.util.Date(1796526000000L)) == "2026-12-05 17:00:00"
    )
    val openRows = listOf(Triple(11L, "2026-12-06 02:00:00", ""))
    val empOpen = Attendance.buildEmployee(4L, "Kasir Distro", "Cashier", "checked_in", openRows)
    check("attendance open record is checked in", empOpen.isCheckedIn)
    check("attendance open record id", empOpen.openRecordId == 11L)
    check("attendance open check-in kept", empOpen.todayCheckIn == "2026-12-06 02:00:00")
    check("attendance open no check-out", empOpen.todayCheckOut == "")
    val closedRows = listOf(Triple(10L, "2026-12-06 01:00:00", "2026-12-06 09:00:00"))
    val empClosed = Attendance.buildEmployee(4L, "Kasir Distro", "Cashier", "checked_out", closedRows)
    check("attendance closed is checked out", !empClosed.isCheckedIn)
    check("attendance closed check-out kept", empClosed.todayCheckOut == "2026-12-06 09:00:00")
    check(
        "attendance worked minutes closed",
        Attendance.workedMinutes(empClosed) == 480L
    )
    check(
        "attendance worked minutes open",
        Attendance.workedMinutes(empOpen, java.util.Date(1796526000000L)) == 60L
    )
    check("attendance duration hours", Attendance.formatDuration(135) == "2j 15m")
    check("attendance duration minutes", Attendance.formatDuration(45) == "45m")
    check("attendance duration zero", Attendance.formatDuration(0) == "0m")
    // Stale stored state is corrected by the open record.
    val empStale = Attendance.buildEmployee(4L, "Kasir Distro", "Cashier", "checked_out", openRows)
    check("attendance open record wins over stale state", empStale.state == "checked_in")

    // ---- Revenue ----
    val revOrders = listOf(
        Triple(1L, 100000.0, "paid"),
        Triple(2L, 50000.0, "paid"),
        Triple(3L, 20000.0, "draft")
    )
    val revPayments = listOf(
        Triple(1L, "Cash", 100000.0),
        Triple(2L, "Bank", 50000.0),
        Triple(3L, "Cash", 20000.0)
    )
    val rev = Revenue.aggregate(revOrders, revPayments)
    check("revenue grand total", rev.grandTotal == 150000.0)
    check("revenue order count", rev.orderCount == 3)
    check("revenue paid count", rev.paidOrderCount == 2)
    check("revenue cash total", rev.cashTotal == 100000.0)
    check("revenue bank total", rev.bankTotal == 50000.0)
    check("revenue draft payment ignored", rev.otherTotal == 0.0)
    check("revenue method rows", rev.methodTotals.size == 2)
    check("revenue method sorted desc", rev.methodTotals[0].methodName == "Cash")
    check("revenue cash method name", Revenue.isCashMethod("Tunai") && Revenue.isCashMethod("Cash (Tunai)"))
    check("revenue bank method name", Revenue.isBankMethod("Bank Mandiri") && Revenue.isBankMethod("BCA"))
    check("revenue other method name", !Revenue.isCashMethod("QRIS") && !Revenue.isBankMethod("QRIS"))
    val revEmpty = Revenue.aggregate(emptyList(), emptyList())
    check("revenue empty", revEmpty.grandTotal == 0.0 && revEmpty.paidOrderCount == 0)

    // ---- LaunchRoute (v0.6.0) ----
    check("launch no url -> onboarding", LaunchRoute.resolve(null) == LaunchTarget.ONBOARDING)
    check("launch blank url -> onboarding", LaunchRoute.resolve("   ") == LaunchTarget.ONBOARDING)
    check("launch url -> login", LaunchRoute.resolve("https://distrosaja.id") == LaunchTarget.LOGIN)
    check("launch flag set -> cashier", LaunchRoute.afterLogin(true, -1L, -1L) == LaunchTarget.CASHIER)
    check("launch migration saved company+config -> cashier", LaunchRoute.afterLogin(false, 1L, 1L) == LaunchTarget.CASHIER)
    check("launch no setup -> company", LaunchRoute.afterLogin(false, -1L, -1L) == LaunchTarget.COMPANY)
    check("launch company only -> company", LaunchRoute.afterLogin(false, 1L, -1L) == LaunchTarget.COMPANY)
    check("launch config only -> company", LaunchRoute.afterLogin(false, -1L, 1L) == LaunchTarget.COMPANY)
    check("launch effective flag", LaunchRoute.effectiveOnboardingDone(true, -1L, -1L))
    check("launch effective migration", LaunchRoute.effectiveOnboardingDone(false, 1L, 1L))
    check("launch effective not done", !LaunchRoute.effectiveOnboardingDone(false, 1L, -1L))

    // ---- Receipt v0.6.0: header/footer/address/cashier/WIB ----
    // Real data from this Odoo (res.company id 1, pos.config id 1).
    val sajaInfo = ReceiptInfo(
        street = "Jl. B. S. Riyadi 76A",
        street2 = "Oro-oro Dowo",
        city = "Malang",
        zip = "65119",
        country = "Indonesia",
        phone = "+6285196167726",
        email = "distrosaja@gmail.com",
        website = "https://distrosaja.id",
        receiptHeader = "",
        receiptFooter = "Barang yang sudah dibeli tidak dapat dikembalikan.",
        cashierName = "Kasir Distro"
    )
    // v0.8.0: the company lines are rendered by Receipt.lines()
    // (designer format: "{zip} {city}", "Tel: {phone}"); the old
    // ReceiptInfo.addressLines() helper is gone. The design below
    // is the explicit v0.6.0-style one (email/website on, footer
    // from Odoo) used by the v0.6.0 assertions that follow.
    val sajaDesign = ReceiptDesignSettings.defaults(
        headerText = sajaInfo.receiptHeader,
        footerText = sajaInfo.receiptFooter
    ).copy(showEmail = true, showWebsite = true)
    val sajaLineTexts = Receipt.lines(order, "2614-1-000020", "Distro SaJa", sajaInfo, sajaDesign, hasLogo = false, qrUrl = null).mapNotNull { line ->
        when (line) {
            is ReceiptLine.Center -> line.text
            is ReceiptLine.Left -> line.text
            is ReceiptLine.Pair -> line.left + " " + line.right
            else -> null
        }
    }
    check(
        "receipt company lines",
        sajaLineTexts.contains("Jl. B. S. Riyadi 76A") &&
            sajaLineTexts.contains("Oro-oro Dowo") &&
            sajaLineTexts.contains("65119 Malang") &&
            sajaLineTexts.contains("Tel: +6285196167726") &&
            sajaLineTexts.contains("distrosaja@gmail.com") &&
            sajaLineTexts.contains("https://distrosaja.id")
    )
    check("receipt company lines no country", !sajaLineTexts.contains("Indonesia"))
    check("receipt company lines no old city-zip order", !sajaLineTexts.contains("Malang 65119"))
    val receipt60 = Receipt.build(order, "2614-1-000020", "Distro SaJa", "Distro SaJa", 32, sajaInfo, design = sajaDesign)
    val receipt60Text = String(receipt60, Charsets.US_ASCII)
    check("receipt 32 has address", receipt60Text.contains("Jl. B. S. Riyadi 76A") && receipt60Text.contains("65119 Malang"))
    check("receipt 32 has contact", receipt60Text.contains("+6285196167726") && receipt60Text.contains("distrosaja@gmail.com") && receipt60Text.contains("https://distrosaja.id"))
    check("receipt 32 has cashier", receipt60Text.contains("Kasir: Kasir Distro"))
    check("receipt 32 has No. Struk + WIB date", receipt60Text.contains("No. Struk: 2614-1-000020") && receipt60Text.contains("2026-12-06 17:00"))
    check("receipt 32 old No label gone", !receipt60Text.contains("No: 2614-1-000020"))
    // Footer is 50 chars: at width 32 it wraps onto two lines.
    check("receipt 32 has footer", receipt60Text.contains("Barang yang sudah dibeli") && receipt60Text.contains("dapat dikembalikan."))
    check("receipt 32 no Pajak when tax 0", !receipt60Text.contains("Pajak"))
    check("receipt 32 no Subtotal without discount", !receipt60Text.contains("Subtotal"))
    val receipt60w48 = Receipt.build(order, "2614-1-000020", "Distro SaJa", "Distro SaJa", 48, sajaInfo, design = sajaDesign)
    val receipt60w48Text = String(receipt60w48, Charsets.US_ASCII)
    check("receipt 48 has address + cashier + footer", receipt60w48Text.contains("Jl. B. S. Riyadi 76A") && receipt60w48Text.contains("Kasir: Kasir Distro") && receipt60w48Text.contains("Barang yang sudah dibeli"))
    check("receipt 48 separator is 48", receipt60w48Text.lines().any { it == "-".repeat(48) })
    val receipt60Disc = Receipt.build(orderDisc, "2614-1-000021", "Distro SaJa", "Distro SaJa", 32, sajaInfo, design = sajaDesign)
    val receipt60DiscText = String(receipt60Disc, Charsets.US_ASCII)
    check("receipt shows Subtotal with discount", receipt60DiscText.contains("Subtotal") && receipt60DiscText.contains("Rp270.000"))
    check("receipt shows discount total with Subtotal", receipt60DiscText.contains("Diskon") && receipt60DiscText.contains("-Rp27.000"))
    val receipt60Tax = Receipt.build(order, "2614-1-000022", "Distro SaJa", "Distro SaJa", 32, sajaInfo, 5000.0, design = sajaDesign)
    val receipt60TaxText = String(receipt60Tax, Charsets.US_ASCII)
    check("receipt shows Pajak when tax > 0", receipt60TaxText.contains("Pajak") && receipt60TaxText.contains("Rp5.000"))
    val receipt60Bare = Receipt.build(order, "2614-1-000023", "Distro SaJa", "Distro SaJa", 32)
    val receipt60BareText = String(receipt60Bare, Charsets.US_ASCII)
    check("receipt default info has no Kasir line", !receipt60BareText.contains("Kasir:"))
    check("receipt default info has No. Struk", receipt60BareText.contains("No. Struk: 2614-1-000023"))

    // ---- Receipt v0.8.0: app-owned design (ReceiptDesignSettings) ----
    // Defaults match the v0.7.2 output for Distro SaJa: logo on,
    // store info on, address + phone on, email/website off (the
    // Odoo designer never printed them), cashier/customer/QR/
    // "Terima kasih" on, header/footer empty until seeded from Odoo.
    val defDesign = ReceiptDesignSettings.defaults()
    check(
        "design defaults toggles",
        defDesign.showLogo && defDesign.showStoreInfo && defDesign.showAddress &&
            defDesign.showPhone && !defDesign.showEmail && !defDesign.showWebsite &&
            defDesign.showCashier && defDesign.showCustomer && defDesign.showQr &&
            defDesign.showThanks
    )
    check("design defaults texts empty", defDesign.headerText.isEmpty() && defDesign.footerText.isEmpty())
    val seededDesign = ReceiptDesignSettings.defaults(
        headerText = "",
        footerText = "Barang yang sudah dibeli tidak dapat dikembalikan."
    )
    check(
        "design defaults seeded footer",
        seededDesign.footerText == "Barang yang sudah dibeli tidak dapat dikembalikan." && seededDesign.showLogo
    )
    // JSON round-trip preserves every field.
    val fullDesign = ReceiptDesignSettings(
        showLogo = false, showStoreInfo = false, showAddress = false,
        showPhone = false, showEmail = true, showWebsite = true,
        headerText = "Promo!", footerText = "Kembali lagi!",
        showCashier = false, showCustomer = false, showQr = false,
        showThanks = false
    )
    val designBack = ReceiptDesignSettings.fromJson(ReceiptDesignSettings.toJson(fullDesign).toString())
    check("design json round-trip", designBack == fullDesign)
    check("design json blank -> defaults", ReceiptDesignSettings.fromJson("") == ReceiptDesignSettings.defaults())
    check("design json corrupt -> defaults", ReceiptDesignSettings.fromJson("bukan json{{") == ReceiptDesignSettings.defaults())
    check(
        "design json partial keeps defaults",
        ReceiptDesignSettings.fromJson("{\"showLogo\": false}") == ReceiptDesignSettings.defaults().copy(showLogo = false)
    )
    check(
        "design json partial texts",
        ReceiptDesignSettings.fromJson("{\"headerText\": \"Halo\"}").headerText == "Halo" &&
            ReceiptDesignSettings.fromJson("{\"headerText\": \"Halo\"}").footerText.isEmpty()
    )

    // The ticket URL used by the QR block and the preview.
    val qrUrl = "https://distrosaja.id/pos/ticket/validate?access_token=00000000-0000-0000-0000-000000000000"
    // Sample order for the design preview (totals are consistent:
    // 150000 + 2 x 18000 x 0.9 = 182400; tendered 200000, change 17600).
    val sample = Receipt.sampleOrder()
    check("sample order totals", sample.total == 182400.0 && sample.tendered == 200000.0 && sample.change == 17600.0)
    check("sample order has customer", sample.partnerName.isNotEmpty())

    fun lineTexts(lines: List<ReceiptLine>): List<String> = lines.mapNotNull { line ->
        when (line) {
            is ReceiptLine.Center -> line.text
            is ReceiptLine.Left -> line.text
            is ReceiptLine.Pair -> line.left + " " + line.right
            is ReceiptLine.Separator -> if (line.style == "solid") "=".repeat(32) else "-".repeat(32)
            is ReceiptLine.Logo -> "[Logo]"
            is ReceiptLine.Qr -> "[Kode QR]"
        }
    }

    fun textsFor(
        design: ReceiptDesignSettings,
        hasLogo: Boolean = true,
        url: String? = qrUrl
    ): List<String> = lineTexts(
        Receipt.lines(sample, "2614-1-000025", "Distro SaJa", sajaInfo, design, hasLogo, url)
    )

    val fullLines = Receipt.lines(sample, "2614-1-000025", "Distro SaJa", sajaInfo, seededDesign, hasLogo = true, qrUrl = qrUrl)
    val fullTexts = lineTexts(fullLines)
    check("lines logo first", fullLines.first() is ReceiptLine.Logo)
    check(
        "lines has store + address + tel",
        fullTexts.contains("Distro SaJa") && fullTexts.contains("Jl. B. S. Riyadi 76A") &&
            fullTexts.contains("65119 Malang") && fullTexts.contains("Tel: +6285196167726")
    )
    check("lines default no email/website", !fullTexts.contains("distrosaja@gmail.com") && !fullTexts.contains("https://distrosaja.id"))
    check(
        "lines has ref + cashier + customer",
        fullTexts.any { it.contains("No. Struk: 2614-1-000025") } &&
            fullTexts.contains("Kasir: Kasir Distro") &&
            fullTexts.any { it.contains("Pelanggan:") }
    )
    check(
        "lines has items + subtotal + total",
        fullTexts.any { it.contains("Kopi Gula Aren") } &&
            fullTexts.any { it.contains("Subtotal") } &&
            fullTexts.any { it.contains("TOTAL") }
    )
    check(
        "lines has footer + thanks + qr",
        fullTexts.contains("Barang yang sudah dibeli tidak dapat dikembalikan.") &&
            fullTexts.contains("Terima kasih") &&
            fullLines.any { it is ReceiptLine.Qr }
    )
    check("lines qr last", fullLines.last() is ReceiptLine.Qr)
    // Every toggle hides exactly its own block.
    check("lines logo off", textsFor(seededDesign.copy(showLogo = false)).none { it == "[Logo]" })
    check("lines no logo file", textsFor(seededDesign, hasLogo = false).none { it == "[Logo]" })
    check(
        "lines store info off",
        textsFor(seededDesign.copy(showStoreInfo = false)).none {
            it.contains("Jl. B. S. Riyadi") || it.contains("Tel:")
        }
    )
    check(
        "lines address off keeps tel",
        textsFor(seededDesign.copy(showAddress = false)).let {
            it.none { t -> t.contains("Jl. B. S. Riyadi") || t.contains("65119 Malang") } &&
                it.contains("Tel: +6285196167726")
        }
    )
    check(
        "lines phone off keeps address",
        textsFor(seededDesign.copy(showPhone = false)).let {
            it.contains("65119 Malang") && it.none { t -> t.contains("Tel:") }
        }
    )
    check("lines email on", textsFor(seededDesign.copy(showEmail = true)).contains("distrosaja@gmail.com"))
    check("lines website on", textsFor(seededDesign.copy(showWebsite = true)).contains("https://distrosaja.id"))
    check("lines cashier off", textsFor(seededDesign.copy(showCashier = false)).none { it.contains("Kasir:") })
    check("lines customer off", textsFor(seededDesign.copy(showCustomer = false)).none { it.contains("Pelanggan:") })
    check("lines qr off", textsFor(seededDesign.copy(showQr = false)).none { it == "[Kode QR]" })
    check("lines no qr url", textsFor(seededDesign, url = null).none { it == "[Kode QR]" })
    check("lines thanks off", textsFor(seededDesign.copy(showThanks = false)).none { it == "Terima kasih" })
    check("lines header text", textsFor(seededDesign.copy(headerText = "Promo Akhir Tahun")).contains("Promo Akhir Tahun"))
    check("lines footer off when empty", textsFor(seededDesign.copy(footerText = "")).none { it.contains("tidak dapat dikembalikan") })

    // Live preview: same lines as the print, as plain text.
    val preview = Receipt.previewText(sample, "2614-1-000025", "Distro SaJa", sajaInfo, seededDesign, 32, hasLogo = true, qrUrl = qrUrl)
    check(
        "preview has store + total + markers",
        preview.contains("Distro SaJa") && preview.contains("TOTAL") &&
            preview.contains("[Kode QR]") && preview.contains("[Logo]")
    )
    check("preview has no ESC bytes", !preview.contains("\u001B"))
    check(
        "preview logo off hides marker",
        !Receipt.previewText(sample, "2614-1-000025", "Distro SaJa", sajaInfo, seededDesign.copy(showLogo = false), 32, hasLogo = true, qrUrl = qrUrl).contains("[Logo]")
    )
    check(
        "preview width 48 separator",
        Receipt.previewText(sample, "2614-1-000025", "Distro SaJa", sajaInfo, seededDesign, 48, hasLogo = false, qrUrl = null).contains("-".repeat(48))
    )

    // build() with the app-owned design: logo bytes, QR, footer.
    val fakeLogo = BitImage.encode(intArrayOf(0xFF000000.toInt()), 1, 1)
    val built = Receipt.build(sample, "2614-1-000025", "Distro SaJa", "Distro SaJa", 32, sajaInfo, design = seededDesign, logoRaster = fakeLogo, qrUrl = qrUrl)
    val builtText = String(built, Charsets.US_ASCII)
    check(
        "build has logo bytes + qr url + thanks",
        builtText.contains("\u001B*") && builtText.contains("ticket/validate") && builtText.contains("Terima kasih")
    )
    check("build has footer + cashier", builtText.contains("Barang yang sudah dibeli") && builtText.contains("Kasir: Kasir Distro"))
    val minimalDesign = ReceiptDesignSettings(
        showLogo = false, showStoreInfo = false, showCashier = false,
        showCustomer = false, showQr = false, showThanks = false, footerText = ""
    )
    val builtMinimal = Receipt.build(sample, "2614-1-000025", "Distro SaJa", "Distro SaJa", 32, sajaInfo, design = minimalDesign, logoRaster = fakeLogo, qrUrl = qrUrl)
    val builtMinimalText = String(builtMinimal, Charsets.US_ASCII)
    check(
        "build minimal hides blocks",
        !builtMinimalText.contains("\u001B*") && !builtMinimalText.contains("Kasir:") &&
            !builtMinimalText.contains("Pelanggan:") && !builtMinimalText.contains("Terima kasih") &&
            !builtMinimalText.contains("ticket/validate") && !builtMinimalText.contains("Jl. B. S. Riyadi")
    )
    check(
        "build minimal keeps sale",
        builtMinimalText.contains("TOTAL") && builtMinimalText.contains("Rp182.400") &&
            builtMinimalText.contains("No. Struk: 2614-1-000025")
    )
    // The receipt is a pure function of order + info + design: no
    // Odoo design is read anywhere in the render path, so the same
    // inputs always produce the same bytes.
    check(
        "build deterministic",
        Receipt.build(sample, "2614-1-000025", "Distro SaJa", "Distro SaJa", 32, sajaInfo, design = seededDesign, logoRaster = fakeLogo, qrUrl = qrUrl).contentEquals(built)
    )

    // Full render helper data kept for the PendingOrders tests below.
    val orderDesign = orderDisc.copy(
        partnerPhone = "+6281234567890",
        partnerAddress = "Jl. Merdeka 1\nMalang",
        partnerVat = ""
    )

    // ---- EscPos separator styles (v0.7.0) ----
    val sepSolid = EscPos(32).apply { separator("solid") }.bytes()
    check("escpos solid separator", String(sepSolid, Charsets.US_ASCII).trim() == "=".repeat(32))
    val sepDashed = EscPos(32).apply { separator("dashed") }.bytes()
    check("escpos dashed separator", String(sepDashed, Charsets.US_ASCII).trim() == "-".repeat(32))
    val sepUnknown = EscPos(32).apply { separator("bogus") }.bytes()
    check("escpos unknown separator falls back to dashed", String(sepUnknown, Charsets.US_ASCII).trim() == "-".repeat(32))

    // ---- Attendance short WIB date (v0.7.0) ----
    check("attendance format WIB short", Attendance.formatWibShort("2026-12-06 03:00:00") == "06/12/2026 10:00")
    check("attendance format WIB short empty", Attendance.formatWibShort("") == "")
    check("attendance format WIB short bad", Attendance.formatWibShort("bukan tanggal") == "")

    // ---- PendingOrders partner details (v0.7.0) ----
    val encPartner = PendingOrders.encode(listOf(orderDesign))
    val decPartner = PendingOrders.decode(encPartner)
    check("pending partner details round-trip", decPartner.size == 1 && decPartner[0].partnerPhone == "+6281234567890" && decPartner[0].partnerAddress == "Jl. Merdeka 1\nMalang")
    check("pending old JSON partner details default", PendingOrders.decode(PendingOrders.encode(listOf(sampleOrder())))[0].partnerPhone == "")

    // ---- PinLogin (v0.7.0) ----
    // SHA-256 test vector (no real PINs in tests — "test" is a fake value).
    check("pin sha256 vector", PinLogin.sha256Hex("test") == "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
    check("pin hash differs per employee", PinLogin.pinHash(4L, "1234") != PinLogin.pinHash(1L, "1234"))
    check("pin verify correct", PinLogin.verify("1234", 4L, PinLogin.pinHash(4L, "1234")))
    check("pin verify wrong", !PinLogin.verify("4321", 4L, PinLogin.pinHash(4L, "1234")))
    check("pin verify empty entered", !PinLogin.verify("", 4L, PinLogin.pinHash(4L, "1234")))
    check("pin verify empty hash", !PinLogin.verify("1234", 4L, ""))
    check("pin mode with saved creds + setup", PinLogin.resolveLoginMode(true, true) == LoginMode.PIN)
    check("pin mode without saved creds", PinLogin.resolveLoginMode(false, true) == LoginMode.PASSWORD)
    check("pin mode without setup", PinLogin.resolveLoginMode(true, false) == LoginMode.PASSWORD)
    val pinCache = listOf(
        PinCacheEntry(4L, "Kasir Distro", "Cashier", true, PinLogin.pinHash(4L, "1234")),
        PinCacheEntry(1L, "cukdus", "", false, "")
    )
    val pinCacheJson = PinLogin.encodeCache(pinCache)
    val pinCacheBack = PinLogin.decodeCache(pinCacheJson)
    check("pin cache round-trip", pinCacheBack.size == 2 && pinCacheBack[0].employeeId == 4L && pinCacheBack[0].pinHash == PinLogin.pinHash(4L, "1234") && !pinCacheBack[1].hasPin)
    check("pin cache offline verify", PinLogin.verify("1234", pinCacheBack[0].employeeId, pinCacheBack[0].pinHash))
    check("pin cache bad json -> empty", PinLogin.decodeCache("bukan json").isEmpty())
    check("pin cache blank -> empty", PinLogin.decodeCache("").isEmpty())

    // ---- PinLogin via load_data (v0.7.1) ----
    // SHA-1 test vectors (no real PINs — "abc" is a fake value).
    check("pin sha1 vector abc", PinLogin.sha1Hex("abc") == "a9993e364706816aba3e25717850c26c9cd0d89d")
    check("pin sha1 vector empty", PinLogin.sha1Hex("") == "da39a3ee5e6b4b0d3255bfef95601890afd80709")
    val sha1Hash = PinLogin.sha1Hex("1234")
    check("pin verifySha1 correct", PinLogin.verifySha1("1234", sha1Hash))
    check("pin verifySha1 wrong", !PinLogin.verifySha1("4321", sha1Hash))
    check("pin verifySha1 empty", !PinLogin.verifySha1("", sha1Hash))
    // load_data rows: id may come back as a STRING, _pin is a SHA-1
    // hex string or false when the employee has no PIN.
    val loadDataRows = org.json.JSONArray(
        "[" +
            "{\"id\": \"4\", \"name\": \"Kasir Distro\", \"user_id\": [7, \"Kasir Distro\"], " +
            "\"work_contact_id\": 10, \"_role\": \"cashier\", " +
            "\"_barcode\": \"ca70afe820bf48f7335609deebdd176755a38ec3\", " +
            "\"_pin\": \"" + sha1Hash + "\"}," +
            "{\"id\": 1, \"name\": \"cukdus\", \"user_id\": [2, \"cukdus\"], " +
            "\"work_contact_id\": 3, \"_role\": \"manager\", " +
            "\"_barcode\": false, \"_pin\": false}" +
            "]"
    )
    val parsed = PinLogin.parseLoadDataEmployees(loadDataRows)
    check("load_data parse size", parsed.employees.size == 2)
    // parse sorts by name: "cukdus" (id 1) before "Kasir Distro" (id 4).
    val kasir = parsed.employees.first { it.employeeId == 4L }
    val owner = parsed.employees.first { it.employeeId == 1L }
    check("load_data string id", kasir.employeeId == 4L)
    check("load_data int id", owner.employeeId == 1L)
    check("load_data hasPin true", kasir.hasPin)
    check("load_data hasPin false", !owner.hasPin)
    check("load_data role", kasir.role == "cashier" && owner.role == "manager")
    check("load_data pin hash", parsed.pinHashes[4L] == sha1Hash)
    check("load_data no hash without pin", !parsed.pinHashes.containsKey(1L))
    check("load_data empty -> empty", PinLogin.parseLoadDataEmployees(org.json.JSONArray()).employees.isEmpty())
    // Cache keeps the hash algorithm: load_data hashes are SHA-1,
    // legacy v0.7.0 caches are SHA-256 ("id:pin").
    val sha1Cache = PinLogin.encodeCache(
        listOf(PinCacheEntry(4L, "Kasir Distro", "Cashier", true, sha1Hash, "sha1"))
    )
    val sha1Back = PinLogin.decodeCache(sha1Cache)
    check("pin cache sha1 round-trip", sha1Back.size == 1 && sha1Back[0].hashAlgo == "sha1" && sha1Back[0].pinHash == sha1Hash)
    check("pin cache legacy defaults to sha256", PinLogin.decodeCache("[{\"employee_id\": 4, \"name\": \"X\", \"job_title\": \"\", \"has_pin\": true, \"pin_hash\": \"abc\"}]")[0].hashAlgo == "sha256")
    check("pin verify dispatch sha1", PinLogin.verifyPin("1234", 4L, sha1Hash, "sha1"))
    check("pin verify dispatch sha256", PinLogin.verifyPin("1234", 4L, PinLogin.pinHash(4L, "1234"), "sha256"))
    check("pin verify dispatch wrong algo", !PinLogin.verifyPin("1234", 4L, sha1Hash, "sha256"))
    check("pin verify dispatch unknown algo", !PinLogin.verifyPin("1234", 4L, sha1Hash, "md5"))

    // ---- Cashier dropdown (v0.9.0) ----
    // The PIN screen shows cashiers in a dropdown (Spinner) instead
    // of a list, so it scales to many cashiers per day. Position 0
    // is the "— Pilih kasir —" placeholder, not a cashier.
    val dropdownCashiers = listOf(
        PinCashier(4L, "Kasir Distro", "Cashier", true, "cashier"),
        PinCashier(1L, "cukdus", "", true, "manager"),
        PinCashier(9L, "Rusmiasih", "", false, "cashier")
    )
    check(
        "dropdown label plain",
        PinLogin.cashierLabel(dropdownCashiers[0], -1L) == "Kasir Distro (Cashier)"
    )
    check(
        "dropdown label manager + you",
        PinLogin.cashierLabel(dropdownCashiers[1], 1L) == "cukdus (Manager) — Anda"
    )
    check(
        "dropdown label no pin",
        PinLogin.cashierLabel(dropdownCashiers[2], -1L) == "Rusmiasih — Belum ada PIN"
    )
    check(
        "dropdown labels list",
        PinLogin.cashierLabels(dropdownCashiers, 1L) ==
            listOf("Kasir Distro (Cashier)", "cukdus (Manager) — Anda", "Rusmiasih — Belum ada PIN")
    )
    val choicePlaceholder = PinLogin.chooseCashier(dropdownCashiers, 0, null, -1L)
    check("dropdown placeholder keeps no selection", choicePlaceholder.selected == null)
    val choiceOk = PinLogin.chooseCashier(dropdownCashiers, 1, null, -1L)
    check("dropdown choose first cashier", choiceOk.selected == dropdownCashiers[0])
    check("dropdown choose prompts for pin", choiceOk.status.contains("Kasir Distro"))
    val choiceNoPin = PinLogin.chooseCashier(dropdownCashiers, 3, dropdownCashiers[0], -1L)
    check("dropdown no-pin keeps previous", choiceNoPin.selected == dropdownCashiers[0])
    check("dropdown no-pin explains", choiceNoPin.status.contains("belum punya PIN"))
    val choiceBadIndex = PinLogin.chooseCashier(dropdownCashiers, 99, dropdownCashiers[1], -1L)
    check("dropdown bad index keeps previous", choiceBadIndex.selected == dropdownCashiers[1])
    val choiceNegative = PinLogin.chooseCashier(dropdownCashiers, -1, null, -1L)
    check("dropdown negative index keeps no selection", choiceNegative.selected == null)

    // ---- Cart bar (v0.9.0) ----
    // Phone portrait shows the cart as a bottom bar: item count and
    // total, with a Pay button. Pure text, no Android classes.
    val barCart = Cart()
    check("cart bar empty", Cart.cartBarText(barCart) == "Keranjang · 0 barang — Total Rp0")
    barCart.add(CartProduct(1L, "NS Kempol", 170000.0, emptyList(), 1L), 2.0)
    barCart.add(CartProduct(2L, "NS Cinos", 135000.0, emptyList(), 1L), 1.0)
    check(
        "cart bar with items",
        Cart.cartBarText(barCart) == "Keranjang · 3 barang — Total Rp475.000"
    )
    check("cart bar pay label", Cart.cartBarPayLabel(barCart) == "Bayar · Rp475.000")
    check("cart bar pay label empty", Cart.cartBarPayLabel(Cart()) == "Bayar")

    // ---- ESC/POS QR (v0.7.1) ----
    check("qr module size 96 -> 2", EscPos.qrModuleSize(96) == 2)
    check("qr module size 200 -> 4", EscPos.qrModuleSize(200) == 4)
    check("qr module size 0 -> 2", EscPos.qrModuleSize(0) == 2)
    val qrBytes = EscPos(48).qrCode(qrUrl, 2).bytes()
    fun containsBytes(hay: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty()) return true
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return true
        }
        return false
    }
    // GS ( k model 2: 1D 28 6B 04 00 31 41 32 00
    check("qr framing model 2", containsBytes(qrBytes, byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00)))
    // GS ( k size 2: 1D 28 6B 03 00 31 43 02
    check("qr framing size", containsBytes(qrBytes, byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, 0x02)))
    // GS ( k EC level M ('1'): 1D 28 6B 03 00 31 45 31
    check("qr framing ec level M", containsBytes(qrBytes, byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x31)))
    // GS ( k print: 1D 28 6B 03 00 31 51 30
    check("qr framing print", containsBytes(qrBytes, byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30)))
    check("qr framing data", containsBytes(qrBytes, qrUrl.toByteArray(Charsets.US_ASCII)))

    // --- Print pacing (v0.7.1, from the owner's 'a' page photo) ---
    check("pacing chunks empty", PrintPacing.chunkCount(0) == 0)
    check("pacing chunks exact", PrintPacing.chunkCount(1024) == 1)
    check("pacing chunks spill", PrintPacing.chunkCount(1025) == 2)
    check("pacing chunks 8K", PrintPacing.chunkCount(8192) == 8)
    check("pacing drain small", PrintPacing.drainWaitMs(0) == 500L)
    check("pacing drain 1K", PrintPacing.drainWaitMs(1024) == 628L)
    check("pacing drain 8K", PrintPacing.drainWaitMs(8000) == 1500L)
    check("pacing drain capped", PrintPacing.drainWaitMs(100000) == 3000L)

    // --- Legacy PIN cache decodes as sha256 (v0.7.1 migration) ---
    val legacy = PinLogin.decodeCache(
        "[{\"employee_id\": 4, \"name\": \"Kasir Distro\", \"job_title\": \"\", \"has_pin\": true, \"pin_hash\": \"abc\"}]"
    )
    check("legacy cache algo", legacy.size == 1 && legacy[0].hashAlgo == "sha256")
    check("legacy cache verify dispatch", !PinLogin.verifyPin("1234", 4L, "abc", legacy[0].hashAlgo))

    // ---- v0.7.2: BitImage ESC * (logo), optOdooString, text() LF ----
    // BitImage: 1x1 black pixel -> ESC 3 24, one slice ESC * 33 (nL=1,
    // nH=0), 3 data bytes (top dot set), LF, ESC 2. Total 14 bytes.
    val bit1x1 = BitImage.encode(intArrayOf(0xFF000000.toInt()), 1, 1)
    check(
        "bitimage 1x1 black framing",
        bit1x1.size == 14 &&
            bit1x1[0] == 0x1B.toByte() && bit1x1[1] == 0x33.toByte() && bit1x1[2] == 24.toByte() &&
            bit1x1[3] == 0x1B.toByte() && bit1x1[4] == 0x2A.toByte() && bit1x1[5] == 33.toByte() &&
            bit1x1[6] == 0x01.toByte() && bit1x1[7] == 0x00.toByte() &&
            bit1x1[8] == 0x80.toByte() && bit1x1[9] == 0x00.toByte() && bit1x1[10] == 0x00.toByte() &&
            bit1x1[11] == 0x0A.toByte() &&
            bit1x1[12] == 0x1B.toByte() && bit1x1[13] == 0x32.toByte()
    )
    // 8x1 all black: 8 columns x 3 bytes = 24 data bytes; every
    // column's first byte is 0x80 (top dot of the slice).
    val bit8x1 = BitImage.encode(IntArray(8) { 0xFF000000.toInt() }, 8, 1)
    check(
        "bitimage 8x1 all black",
        bit8x1.size == 3 + 5 + 24 + 1 + 2 &&
            bit8x1[6] == 0x08.toByte() && bit8x1[7] == 0x00.toByte() &&
            bit8x1[8] == 0x80.toByte() && bit8x1[29] == 0x80.toByte() &&
            bit8x1[9] == 0x00.toByte() && bit8x1[31] == 0x00.toByte()
    )
    // Bit order inside one column: y=0 -> 0x80, y=7 -> 0x01 (first
    // byte); y=8 -> 0x80 in the SECOND byte; y=23 -> 0x01 in third.
    val bitOrder = BitImage.encode(
        intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt()),
        1, 8
    )
    check("bitimage bit order y0+y7", bitOrder[8] == 0x81.toByte() && bitOrder[9] == 0x00.toByte())
    val bitY8 = BitImage.encode(IntArray(9) { if (it == 8) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, 1, 9)
    check("bitimage bit order y8", bitY8[9] == 0x80.toByte() && bitY8[8] == 0x00.toByte())
    val bitY23 = BitImage.encode(IntArray(24) { if (it == 23) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, 1, 24)
    check("bitimage bit order y23", bitY23[10] == 0x01.toByte() && bitY23[8] == 0x00.toByte())
    // Height 25 -> 2 slices (24 + 1 row); second slice's only black
    // dot is the top dot of that slice.
    val bit25 = BitImage.encode(IntArray(25) { if (it == 24) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }, 1, 25)
    check(
        "bitimage height 25 is 2 slices",
        bit25.size == 3 + 2 * (5 + 3 + 1) + 2 &&
            bit25[8] == 0x00.toByte() && bit25[17] == 0x80.toByte()
    )
    // 9 columns wide: nL=9, 27 data bytes per slice.
    val bit9 = BitImage.encode(IntArray(9) { 0xFF000000.toInt() }, 9, 1)
    check("bitimage 9 wide nL", bit9.size == 3 + 5 + 27 + 1 + 2 && bit9[6] == 0x09.toByte() && bit9[7] == 0x00.toByte())
    // Real logo size (259 x 215 at 45% of 80mm): 9 slices, exact total.
    val bitLogo = BitImage.encode(IntArray(259 * 215) { 0xFFFFFFFF.toInt() }, 259, 215)
    check("bitimage 259x215 size", bitLogo.size == 3 + 9 * (5 + 259 * 3 + 1) + 2)
    // Alpha: transparent black -> white; semi-transparent dark
    // (alpha 200) -> black; grey 128 luminance -> white.
    val bitAlpha = BitImage.encode(intArrayOf(0x00000000, 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0x64000000), 4, 1)
    check("bitimage transparent -> white", bitAlpha[8] == 0x00.toByte() && bitAlpha[11] == 0x80.toByte() && bitAlpha[14] == 0x00.toByte() && bitAlpha[17] == 0x00.toByte())
    val bitSemi = BitImage.encode(intArrayOf(0xC8000000.toInt()), 1, 1)
    check("bitimage alpha 200 dark -> black", bitSemi[8] == 0x80.toByte())
    val bitGrey = BitImage.encode(intArrayOf(0xFF808080.toInt()), 1, 1)
    check("bitimage grey 128 -> white", bitGrey[8] == 0x00.toByte())
    check("bitimage empty input", BitImage.encode(intArrayOf(), 0, 0).isEmpty())
    check("bitimage zero width", BitImage.encode(intArrayOf(0xFF000000.toInt()), 0, 1).isEmpty())

    // ---- v0.7.2: optOdooString — Odoo JSON false/null must never
    // print as the literal "false" (photo proof: receipt_header).
    val odooRow = JSONObject("{\"a\": false, \"b\": null, \"c\": \"hello\", \"d\": \"false\", \"e\": \"\"}")
    check("odoo string false -> empty", odooRow.optOdooString("a") == "")
    check("odoo string null -> empty", odooRow.optOdooString("b") == "")
    check("odoo string missing -> empty", odooRow.optOdooString("zz") == "")
    check("odoo string normal kept", odooRow.optOdooString("c") == "hello")
    check("odoo string literal false -> empty", odooRow.optOdooString("d") == "")
    check("odoo string empty kept empty", odooRow.optOdooString("e") == "")
    check("odoo string default on false", odooRow.optOdooString("a", "x") == "x")
    check("odoo string default kept on value", odooRow.optOdooString("c", "x") == "hello")

    // ---- v0.7.2: text() must put a line feed BETWEEN wrapped
    // lines (photo proof: footer printed "tidak dapatdikembalikan"
    // because the two wrapped lines were concatenated with no LF).
    val footer = "Barang yang sudah dibeli tidak dapat dikembalikan."
    val footer48 = String(EscPos(48).apply { text(footer) }.bytes(), Charsets.US_ASCII)
    check("text LF between wrapped lines 48", footer48 == "Barang yang sudah dibeli tidak dapat\ndikembalikan.")
    val footer32 = String(EscPos(32).apply { text(footer) }.bytes(), Charsets.US_ASCII)
    check("text LF between wrapped lines 32", footer32 == "Barang yang sudah dibeli tidak\ndapat dikembalikan.")
    val shortText = String(EscPos(48).apply { text("Hi") }.bytes(), Charsets.US_ASCII)
    check("text short has no LF", shortText == "Hi")
    val footerLine = String(EscPos(48).apply { textLine(footer) }.bytes(), Charsets.US_ASCII)
    check("textLine ends with single LF", footerLine == "Barang yang sudah dibeli tidak dapat\ndikembalikan.\n")
    // Receipt level: the footer must never join words across the wrap.
    val receipt72 = Receipt.build(order, "2614-1-000024", "Distro SaJa", "Distro SaJa", 48, sajaInfo, design = sajaDesign)
    val receipt72Text = String(receipt72, Charsets.US_ASCII)
    check("receipt footer words not joined", receipt72Text.contains("tidak dapat\ndikembalikan.") && !receipt72Text.contains("dapatdikembalikan"))

    // ---- v0.8.1: logo trim + centering (photo proof: logo printed
    // top-LEFT, and a large blank gap to the store info below it) ----
    // trimTransparent: 20x10 canvas, opaque 5x4 rect at x=5..9,
    // y=2..5, padding 2 -> cropped to x=3..11 (9 wide), y=0..7
    // (8 tall); the opaque corner lands at trimmed (2, 2).
    val trimCanvas = IntArray(20 * 10) { 0x00000000 }
    for (y in 2..5) for (x in 5..9) trimCanvas[y * 20 + x] = 0xFF000000.toInt()
    val trimmed = BitImage.trimTransparent(trimCanvas, 20, 10, padding = 2)
    check(
        "trim removes transparent borders",
        trimmed != null && trimmed.width == 9 && trimmed.height == 8 &&
            trimmed.pixels[2 * 9 + 2] == 0xFF000000.toInt() &&
            trimmed.pixels[0] == 0x00000000
    )
    // Fully transparent -> null (the Logo block is skipped, not
    // printed as blank space).
    check("trim fully transparent -> null", BitImage.trimTransparent(IntArray(100) { 0x00000000 }, 10, 10) == null)
    check("trim empty input -> null", BitImage.trimTransparent(intArrayOf(), 0, 0) == null)
    check("trim zero width -> null", BitImage.trimTransparent(intArrayOf(0xFF000000.toInt()), 0, 1) == null)
    // Alpha threshold (same 128 as isBlack): alpha 100 is invisible,
    // alpha 128 counts as artwork.
    check(
        "trim alpha below 128 invisible",
        BitImage.trimTransparent(intArrayOf(0x64000000), 1, 1) == null
    )
    val trimAlpha128 = BitImage.trimTransparent(intArrayOf(0x80000000.toInt()), 1, 1, padding = 0)
    check(
        "trim alpha 128 counts",
        trimAlpha128 != null && trimAlpha128.width == 1 && trimAlpha128.height == 1
    )
    // Padding is clamped to the canvas: opaque pixel at (0,0) of a
    // 10x10 canvas with padding 4 -> 5x5 starting at (0,0).
    val trimCorner = IntArray(10 * 10) { 0x00000000 }
    trimCorner[0] = 0xFF000000.toInt()
    val trimmedCorner = BitImage.trimTransparent(trimCorner, 10, 10, padding = 4)
    check(
        "trim padding clamped to canvas",
        trimmedCorner != null && trimmedCorner.width == 5 && trimmedCorner.height == 5 &&
            trimmedCorner.pixels[0] == 0xFF000000.toInt()
    )
    // An opaque WHITE pixel is artwork too (alpha 255): it must be
    // kept, not trimmed away as "blank".
    val trimWhite = IntArray(10 * 10) { 0x00000000 }
    trimWhite[5 * 10 + 5] = 0xFFFFFFFF.toInt()
    val trimmedWhite = BitImage.trimTransparent(trimWhite, 10, 10, padding = 0)
    check(
        "trim keeps opaque white pixel",
        trimmedWhite != null && trimmedWhite.width == 1 && trimmedWhite.height == 1 &&
            trimmedWhite.pixels[0] == 0xFFFFFFFF.toInt()
    )
    // Centering: the Logo block must emit ESC a 1 (center) BEFORE the
    // ESC * image bytes and ESC a 0 (left) AFTER them, before the
    // store name — at both paper widths. (v0.8.0 emitted the image
    // with no alignment command, so it printed left-aligned.)
    fun byteIndexOf(haystack: ByteArray, needle: ByteArray, from: Int = 0): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in from..haystack.size - needle.size) {
            for (j in needle.indices) if (haystack[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }
    val centerSeq = byteArrayOf(0x1B, 0x61, 0x01)
    val leftSeq = byteArrayOf(0x1B, 0x61, 0x00)
    val starSeq = byteArrayOf(0x1B, 0x2A)
    for (w in listOf(32, 48)) {
        val builtCentered = Receipt.build(sample, "2614-1-000025", "Distro SaJa", "Distro SaJa", w, sajaInfo, design = seededDesign, logoRaster = fakeLogo, qrUrl = qrUrl)
        val iCenter = byteIndexOf(builtCentered, centerSeq)
        val iStar = byteIndexOf(builtCentered, starSeq)
        val iLeft = byteIndexOf(builtCentered, leftSeq, iStar)
        val iStore = byteIndexOf(builtCentered, "Distro SaJa".toByteArray(Charsets.US_ASCII))
        check(
            "logo centered before image width $w",
            iCenter >= 0 && iStar > iCenter && iLeft > iStar && iStore > iLeft
        )
        // Exactly one line feed between the end of the image bytes
        // (ESC 2) and the store name: ESC 2, LF, ESC a 0, ESC a 1.
        val oneFeed = byteArrayOf(0x1B, 0x32, 0x0A, 0x1B, 0x61, 0x00, 0x1B, 0x61, 0x01)
        check("logo exactly one feed after width $w", byteIndexOf(builtCentered, oneFeed) >= 0)
    }

    // ---- v0.10.0: inventory qty (revisi 1 + 4) ----
    // qty_available per varian (Double? — null = tidak diketahui,
    // mis. server tidak mengembalikannya). Aturan: total template =
    // jumlah qty varian; varian 0 = "Habis" dan tidak bisa dipilih.
    val qtyVariants = listOf(
        ProductVariant(1L, setOf(588L, 591L, 593L), 170000.0, 3.0),
        ProductVariant(2L, setOf(588L, 591L, 594L), 170000.0, 0.0),
        ProductVariant(3L, setOf(588L, 592L, 593L), 155000.0, 5.0),
        ProductVariant(4L, setOf(589L, 591L, 593L), 170000.0, null)
    )
    check("qty total known", VariantSelection.totalQty(qtyVariants.take(3)) == 8.0)
    check("qty total null when any unknown", VariantSelection.totalQty(qtyVariants) == null)
    check("qty total empty is 0", VariantSelection.totalQty(emptyList()) == 0.0)
    check(
        "qty value Size M all",
        VariantSelection.availableQtyForValue(qtyVariants.take(3), emptyMap(), 2L, 588L) == 8.0
    )
    check(
        "qty value Size M when Panjang picked",
        VariantSelection.availableQtyForValue(qtyVariants.take(3), mapOf(3L to 591L), 2L, 588L) == 3.0
    )
    check(
        "qty value Doreng when Panjang picked",
        VariantSelection.availableQtyForValue(qtyVariants.take(3), mapOf(3L to 591L), 5L, 593L) == 3.0
    )
    check(
        "qty value null when any unknown",
        VariantSelection.availableQtyForValue(qtyVariants, emptyMap(), 3L, 591L) == null
    )
    check("qty text number only", VariantSelection.qtyText(3.0) == "3")
    check("qty text zero is 0", VariantSelection.qtyText(0.0) == "0")
    check("qty text unknown empty", VariantSelection.qtyText(null) == "")
    check("qty text fractional", VariantSelection.qtyText(2.5) == "2.5")
    check("qty badge stok", VariantSelection.stockBadgeText(8.0) == "Stok 8")
    check("qty badge habis", VariantSelection.stockBadgeText(0.0) == "Habis")
    check("qty badge unknown null", VariantSelection.stockBadgeText(null) == null)
    val badgeShop = ShopProduct(
        174L, "NS Kempol", null, listOf(3L),
        listOf(
            ShopVariant(CartProduct(1L, "NS Kempol", 170000.0, emptyList(), 1L), setOf(588L, 591L, 593L), null, null, 3.0),
            ShopVariant(CartProduct(2L, "NS Kempol", 170000.0, emptyList(), 1L), setOf(588L, 591L, 594L), null, null, 0.0)
        ),
        emptyList(), "NS Kempol"
    )
    check("shop total qty", badgeShop.totalQty == 3.0)
    check("shop badge text", badgeShop.stockBadgeText == "Stok 3")
    val emptyShop = badgeShop.copy(
        variants = listOf(
            ShopVariant(CartProduct(1L, "NS Kempol", 170000.0, emptyList(), 1L), setOf(588L, 591L, 593L), null, null, 0.0)
        )
    )
    check("shop badge habis", emptyShop.stockBadgeText == "Habis")
    val unknownShop = badgeShop.copy(
        variants = listOf(
            ShopVariant(CartProduct(1L, "NS Kempol", 170000.0, emptyList(), 1L), setOf(588L, 591L, 593L), null, null, null)
        )
    )
    check("shop badge unknown null", unknownShop.stockBadgeText == null)

    // ---- v0.10.0: hamburger menu (revisi 2 + 3) ----
    // Satu menu ☰ berisi 7 aksi, urutan tetap: Pesanan, Tutup Sesi,
    // Muat Ulang, Absensi, Pendapatan Hari Ini, Settings, Ganti Kasir.
    check(
        "menu items order",
        CashierMenu.items.map { it.label } == listOf(
            "Pesanan", "Tutup Sesi", "Muat Ulang", "Absensi",
            "Pendapatan Hari Ini", "Settings", "Ganti Kasir"
        )
    )
    check("menu ids unique", CashierMenu.items.map { it.id }.toSet().size == 7)
    check("menu has reprint nowhere", CashierMenu.items.none { it.label.contains("Cetak") })

    // ---- v0.10.0: cart encode/decode (rotasi, revisi 5) ----
    // Keranjang harus selamat dari recreate activity saat rotasi:
    // diserialisasi ke Bundle sebagai JSON, lalu dipulihkan.
    val rotCart = Cart()
    rotCart.add(CartProduct(651L, "NS Kempol", 170000.0, listOf(9L), 1L, "M, Panjang, Doreng"), 2.0)
    rotCart.add(CartProduct(619L, "NS Cinos", 135000.0, emptyList(), 1L), 1.0)
    rotCart.setDiscount(651L, 10.0)
    val rotJson = rotCart.encode()
    val rotLines = Cart.decode(rotJson)
    check("cart round-trip count", rotLines.size == 2)
    check("cart round-trip first", rotLines[0].product.id == 651L && rotLines[0].qty == 2.0 && rotLines[0].discount == 10.0)
    check("cart round-trip label", rotLines[0].product.variantLabel == "M, Panjang, Doreng")
    check("cart round-trip tax", rotLines[0].product.taxIds == listOf(9L))
    check("cart round-trip total", rotLines.sumOf { it.amount() } == rotCart.total())
    check("cart decode corrupt empty", Cart.decode("bukan json") == emptyList<CartLine>())
    check("cart decode blank empty", Cart.decode("") == emptyList<CartLine>())
    val restoredCart = Cart()
    restoredCart.restore(rotLines)
    check("cart restore total", restoredCart.total() == rotCart.total())

    // ---- v0.10.0: local data cache (revisi 6) ----
    // Produk (TANPA gambar), kategori, metode bayar, sesi, pesanan
    // sesi + stempel waktu — disimpan lokal, dipakai saat offline.
    val cacheProducts = listOf(
        ShopProduct(
            174L, "NS Kempol", null, listOf(3L),
            listOf(
                ShopVariant(CartProduct(651L, "NS Kempol", 170000.0, listOf(9L), 1L), setOf(587L, 588L, 591L, 593L), "NS-K-001", "NSK-M-P-D", 3.0),
                ShopVariant(CartProduct(652L, "NS Kempol", 155000.0, listOf(9L), 1L), setOf(587L, 588L, 592L, 593L), null, null, 0.0)
            ),
            kempolPtavs, "NS Kempol NS-K-001"
        )
    )
    val cacheData = CachedShopData(
        products = cacheProducts,
        categories = listOf(PosCategory(3L, "Fashion", null), PosCategory(4L, "T-Shirt", 3L)),
        methods = listOf(PaymentMethod(1L, "Cash", true), PaymentMethod(2L, "Bank", false)),
        sessionId = 7L,
        sessionName = "Distro SaJa/00007",
        orders = listOf(SessionOrder(10L, "260-1-000007", "2026-12-06 13:31:00", 170000.0, "paid", "")),
        cachedAt = 1796500000000L
    )
    val cacheJson = DataCache.encode(cacheData)
    val cacheBack = DataCache.decode(cacheJson)
    check("cache round-trip not null", cacheBack != null)
    check("cache round-trip product", cacheBack?.products?.get(0)?.name == "NS Kempol")
    check("cache round-trip no image", cacheBack?.products?.get(0)?.imageBase64 == null)
    check("cache round-trip qty", cacheBack?.products?.get(0)?.variants?.get(0)?.qtyAvailable == 3.0)
    check("cache round-trip qty zero", cacheBack?.products?.get(0)?.variants?.get(1)?.qtyAvailable == 0.0)
    check("cache round-trip barcode", cacheBack?.products?.get(0)?.variants?.get(0)?.barcode == "NS-K-001")
    check("cache round-trip ptav", cacheBack?.products?.get(0)?.ptavs?.size == kempolPtavs.size)
    check("cache round-trip category", cacheBack?.categories?.map { it.id } == listOf(3L, 4L))
    check("cache round-trip method", cacheBack?.methods?.map { it.name } == listOf("Cash", "Bank"))
    check("cache round-trip session", cacheBack?.sessionId == 7L && cacheBack?.sessionName == "Distro SaJa/00007")
    check("cache round-trip order", cacheBack?.orders?.get(0)?.ref == "260-1-000007")
    check("cache round-trip time", cacheBack?.cachedAt == 1796500000000L)
    check("cache decode corrupt null", DataCache.decode("bukan json") == null)
    check("cache decode blank null", DataCache.decode("") == null)
    check("cache decode empty obj not null", DataCache.decode("{}") != null)
    // 1796500000000 ms = 2026-12-06 02:46 WIB.
    check(
        "cache offline banner text",
        DataCache.offlineBannerText(1796500000000L) == "Offline — data terakhir 6 Des 2026, 02:46"
    )

    // ---- v0.13.0: PIN field tunggal (Figma, single-box PIN) ----
    // PIN ditampilkan sebagai SATU field (bukan kotak per digit):
    // digit tampil sebagai "•" (masking numberPassword), panjang
    // PIN pekerja tidak diketahui sehingga kotak per digit tidak
    // cocok. Pad tetap membatasi 12 digit; verifikasi SHA-1 tidak
    // berubah. Field hanya tampilan — pad numerik satu-satunya input.
    check("pin max length 12", PinLogin.MAX_PIN_LENGTH == 12)
    check("pin masked empty", PinLogin.maskedPin("") == "")
    check("pin masked 1 digit", PinLogin.maskedPin("7") == "•")
    check("pin masked 4 digits", PinLogin.maskedPin("1234") == "••••")
    check("pin masked full 12", PinLogin.maskedPin("123456789012") == "•".repeat(12))
    check("pin masked over max capped", PinLogin.maskedPin("1234567890123") == "•".repeat(12))
    check("pin append digit", PinLogin.appendPinDigit("123", '4') == "1234")
    check("pin append at max ignored", PinLogin.appendPinDigit("123456789012", '3') == "123456789012")
    check("pin append non-digit ignored", PinLogin.appendPinDigit("12", 'x') == "12")
    check("pin append empty start", PinLogin.appendPinDigit("", '5') == "5")
    check("pin backspace", PinLogin.backspacePin("1234") == "123")
    check("pin backspace to empty", PinLogin.backspacePin("1") == "")
    check("pin backspace empty stays", PinLogin.backspacePin("") == "")
    check("pin submit empty no cashier", !PinLogin.canSubmitPin("", false))
    check("pin submit typed no cashier", !PinLogin.canSubmitPin("1234", false))
    check("pin submit empty with cashier", !PinLogin.canSubmitPin("", true))
    check("pin submit typed with cashier", PinLogin.canSubmitPin("1234", true))
    check("pin submit 1 digit with cashier", PinLogin.canSubmitPin("7", true))

    // ---- v0.11.0: web orders (pesanan web) ----
    // Data nyata dari probe 7 Des 2026: S00007 sale/full Rp525.000
    // (Rusmiasih), S00009/S00010 cancel (delivery_status JSON false
    // -> ""). Badge = pesanan sale/reserve yang belum terkirim
    // penuh; draft/sent tidak dihitung (tindak lanjut pembayaran
    // adalah tugas tim WhatsApp, bukan kasir).
    val webCustomer = WebCustomer(
        name = "Rusmiasih", phone = "+62 823-3364-7329",
        email = "bferdianty@gmail.com",
        street = "lingk. genengsari gg1B, RT/RW 003/010, Pecalukan, Prigen, Pasuruan",
        street2 = "", city = "kabupaten pasuruan", zip = "67157",
        country = "Indonesia"
    )
    val webLines = listOf(
        WebOrderLine("Ts On Tour 26 (XL)", 1.0, 175000.0, 175000.0),
        WebOrderLine("Hd On Tour 26 (L)", 1.0, 350000.0, 350000.0),
        WebOrderLine("Pengiriman standar", 1.0, 0.0, 0.0)
    )
    fun webOrder(
        id: Long, ref: String, state: String, delivery: String,
        date: String = "2026-12-03 03:22:53", total: Double = 525000.0
    ) = WebOrder(
        id = id, ref = ref, dateOrder = date, state = state,
        deliveryStatus = delivery, total = total, partnerId = 17L,
        partnerName = "Rusmiasih", customer = webCustomer, lines = webLines
    )
    val webSalePending = webOrder(7L, "S00007", "sale", "pending")
    val webSalePartial = webOrder(8L, "S00008", "sale", "partial", "2026-12-04 09:00:00")
    val webSaleFull = webOrder(9L, "S00009", "sale", "full", "2026-12-04 10:00:00")
    val webSaleNoDelivery = webOrder(11L, "S00011", "sale", "", "2026-12-05 08:00:00")
    val webDraft = webOrder(12L, "S00012", "draft", "", "2026-12-05 09:00:00", 100000.0)
    val webSent = webOrder(13L, "S00013", "sent", "", "2026-12-05 10:00:00", 200000.0)
    val webCancel = webOrder(10L, "S00010", "cancel", "", "2026-12-04 12:18:16", 175000.0)
    val webReserve = webOrder(14L, "S00014", "reserve", "started", "2026-12-05 11:00:00", 150000.0)
    val webList = listOf(
        webSaleFull, webCancel, webDraft, webSalePending,
        webSalePartial, webSent, webSaleNoDelivery, webReserve
    )
    check("web badge counts sale pending+partial+empty+reserve", WebOrders.badgeCount(webList) == 4)
    check("web badge empty list", WebOrders.badgeCount(emptyList()) == 0)
    check("web needs processing sale pending", WebOrders.needsProcessing(webSalePending))
    check("web not processing sale full", !WebOrders.needsProcessing(webSaleFull))
    check("web not processing draft", !WebOrders.needsProcessing(webDraft))
    check("web not processing cancel", !WebOrders.needsProcessing(webCancel))
    check("web group to process", WebOrders.group(webSalePending) == WebGroup.TO_PROCESS)
    check("web group waiting payment draft", WebOrders.group(webDraft) == WebGroup.WAITING_PAYMENT)
    check("web group waiting payment sent", WebOrders.group(webSent) == WebGroup.WAITING_PAYMENT)
    check("web group done full", WebOrders.group(webSaleFull) == WebGroup.DONE)
    check("web group cancelled", WebOrders.group(webCancel) == WebGroup.CANCELLED)
    check("web group reserve to process", WebOrders.group(webReserve) == WebGroup.TO_PROCESS)
    check("web pill to process", WebOrders.statusPill(webSalePending) == "Perlu diproses")
    check("web pill waiting", WebOrders.statusPill(webDraft) == "Menunggu pembayaran")
    check("web pill done", WebOrders.statusPill(webSaleFull) == "Terkirim")
    check("web pill cancelled", WebOrders.statusPill(webCancel) == "Dibatalkan")
    val webSorted = WebOrders.sortForDisplay(webList)
    check(
        "web sort groups order",
        webSorted.map { it.ref } == listOf(
            "S00014", "S00011", "S00008", "S00007", // TO_PROCESS, newest first
            "S00013", "S00012", // WAITING_PAYMENT, newest first
            "S00009", // DONE
            "S00010" // CANCELLED last
        )
    )
    check(
        "web address lines skip empty",
        webCustomer.addressLines() == listOf(
            "lingk. genengsari gg1B, RT/RW 003/010, Pecalukan, Prigen, Pasuruan",
            "67157 kabupaten pasuruan",
            "Indonesia"
        )
    )
    check(
        "web address lines empty customer",
        WebCustomer(name = "Umum").addressLines().isEmpty()
    )
    // Cache round-trip dengan pesanan web (detail pelanggan +
    // baris ikut tersimpan agar detail bisa dibuka offline).
    val cacheWithWeb = cacheData.copy(webOrders = listOf(webSalePending, webCancel))
    val cacheWebJson = DataCache.encode(cacheWithWeb)
    val cacheWebBack = DataCache.decode(cacheWebJson)
    check("cache web round-trip count", cacheWebBack?.webOrders?.size == 2)
    check("cache web round-trip ref", cacheWebBack?.webOrders?.get(0)?.ref == "S00007")
    check("cache web round-trip delivery", cacheWebBack?.webOrders?.get(0)?.deliveryStatus == "pending")
    check("cache web round-trip phone", cacheWebBack?.webOrders?.get(0)?.customer?.phone == "+62 823-3364-7329")
    check("cache web round-trip line", cacheWebBack?.webOrders?.get(0)?.lines?.get(1)?.name == "Hd On Tour 26 (L)")
    check("cache web round-trip cancel", cacheWebBack?.webOrders?.get(1)?.state == "cancel")
    // Cache lama (tanpa "web_orders") tetap bisa di-decode.
    check("cache old json web orders empty", DataCache.decode(cacheJson)?.webOrders == emptyList<WebOrder>())
    // Slip pengepakan pesanan web: jelas PESANAN WEB, ada nama
    // pelanggan + baris + TOTAL — dan BUKAN struk POS (tanpa
    // "No. Struk", tanpa blok Bayar, tanpa QR, tanpa footer).
    val slipLines = Receipt.webSlipLines(
        webSalePending, "Distro SaJa", ReceiptInfo(phone = "+6285196167726"),
        ReceiptDesignSettings.defaults(), hasLogo = false
    )
    fun slipTexts(lines: List<ReceiptLine>): List<String> = lines.mapNotNull { line ->
        when (line) {
            is ReceiptLine.Center -> line.text
            is ReceiptLine.Left -> line.text
            is ReceiptLine.Pair -> "${line.left} ${line.right}"
            else -> null
        }
    }
    val slipText = slipTexts(slipLines)
    check("web slip says PESANAN WEB", slipText.any { it.contains("PESANAN WEB") })
    check("web slip has ref", slipText.any { it.contains("S00007") })
    check("web slip has customer", slipText.any { it.contains("Rusmiasih") })
    check("web slip has phone", slipText.any { it.contains("+62 823-3364-7329") })
    check("web slip has lines", slipText.any { it.contains("Ts On Tour 26 (XL)") })
    check("web slip has total", slipText.any { it.contains("TOTAL") && it.contains("Rp525.000") })
    check("web slip not a POS receipt", slipText.none { it.contains("No. Struk") })
    check("web slip no payment block", slipText.none { it.contains("Bayar (") })
    check("web slip marks not a sales receipt", slipText.any { it.contains("bukan struk penjualan") })
    check("web slip no QR", slipLines.none { it is ReceiptLine.Qr })

    // ---- v0.12.0: in-memory shop data store (revisi 1) ----
    // Rotasi / pindah halaman TIDAK boleh memuat ulang dari server:
    // data terakhir disimpan di memori per (server, database, POS)
    // dan dipakai lagi tanpa network sampai Muat Ulang / ganti POS.
    ShopDataStore.clear()
    check("store empty before put", ShopDataStore.get("k1") == null)
    ShopDataStore.put("k1", cacheData, fromCache = false)
    val stored1 = ShopDataStore.get("k1")
    check("store get returns data", stored1?.data == cacheData)
    check("store fromCache false", stored1?.fromCache == false)
    check("store key mismatch null", ShopDataStore.get("k2") == null)
    ShopDataStore.put("k1", cacheData, fromCache = true)
    check("store fromCache true after re-put", ShopDataStore.get("k1")?.fromCache == true)
    ShopDataStore.clear()
    check("store empty after clear", ShopDataStore.get("k1") == null)

    // ---- v0.12.0: product filter + switch barang habis (revisi 3) ----
    // Switch ON (bawaan): barang habis tetap tampil; OFF: produk yang
    // total stoknya 0 di semua varian disembunyikan dari grid. Stok
    // yang tidak diketahui (null) selalu tampil — tidak bisa dipastikan
    // habis. Filter kategori + pencarian tetap jalan seperti biasa.
    val filterCats = listOf(PosCategory(3L, "Fashion", null), PosCategory(4L, "T-Shirt", 3L))
    fun filterShop(name: String, qty: Double?, cat: Long) = ShopProduct(
        100L + name.length, name, null, listOf(cat),
        listOf(ShopVariant(CartProduct(900L, name, 100000.0, emptyList(), 1L), emptySet(), null, null, qty)),
        emptyList(), name
    )
    val filterProducts = listOf(
        filterShop("NS Kempol", 3.0, 4L),
        filterShop("NS Cinos", 0.0, 4L),
        filterShop("Tas Bally", null, 3L)
    )
    check(
        "filter switch on shows all",
        ProductFilter.filter(filterProducts, filterCats, null, "", true).size == 3
    )
    check(
        "filter switch off hides out of stock",
        ProductFilter.filter(filterProducts, filterCats, null, "", false).map { it.name } ==
            listOf("NS Kempol", "Tas Bally")
    )
    check(
        "filter switch off hides by search too",
        ProductFilter.filter(filterProducts, filterCats, null, "cinos", false).isEmpty()
    )
    check(
        "filter switch on finds by search",
        ProductFilter.filter(filterProducts, filterCats, null, "cinos", true).map { it.name } ==
            listOf("NS Cinos")
    )
    check(
        "filter category parent matches child",
        ProductFilter.filter(filterProducts, filterCats, 3L, "", false).map { it.name } ==
            listOf("NS Kempol", "Tas Bally")
    )
    check("filter out of stock true", ProductFilter.isOutOfStock(filterProducts[1]))
    check("filter out of stock false", !ProductFilter.isOutOfStock(filterProducts[0]))
    check("filter unknown not out of stock", !ProductFilter.isOutOfStock(filterProducts[2]))

    // ---- v0.12.0: payment modal validation (revisi 4) ----
    // Tunai butuh uang diterima >= total; Bank tidak butuh input.
    check("pay bank ok no tendered", PaymentValidation.validate(false, null, 135000.0) == null)
    check("pay cash ok exact", PaymentValidation.validate(true, 135000.0, 135000.0) == null)
    check("pay cash ok over", PaymentValidation.validate(true, 200000.0, 135000.0) == null)
    check("pay cash missing tendered", PaymentValidation.validate(true, null, 135000.0) != null)
    check("pay cash under total", PaymentValidation.validate(true, 100000.0, 135000.0) != null)
    check("pay cash change math", Money.change(200000.0, 135000.0) == 65000.0)

    // ---- v0.15.0: expandable cart sheet (CartSheet) ----
    // Badge jumlah barang (landscape FAB) — sama seperti badge
    // lonceng: tersembunyi bila 0, "99+" di atas 99.
    check("cart badge empty", CartSheet.badgeText(0) == "")
    check("cart badge one", CartSheet.badgeText(1) == "1")
    check("cart badge 99", CartSheet.badgeText(99) == "99")
    check("cart badge 100 is 99+", CartSheet.badgeText(100) == "99+")
    check("cart badge 250 is 99+", CartSheet.badgeText(250) == "99+")
    check("cart badge negative", CartSheet.badgeText(-1) == "")
    // Snap saat lepas drag: ke keadaan terdekat, seri -> EXPANDED.
    check(
        "sheet snap collapsed at bottom",
        CartSheet.snapState(104, 104, 700) == CartSheet.State.COLLAPSED
    )
    check(
        "sheet snap collapsed below midpoint",
        CartSheet.snapState(399, 104, 700) == CartSheet.State.COLLAPSED
    )
    check(
        "sheet snap expanded at midpoint",
        CartSheet.snapState(402, 104, 700) == CartSheet.State.EXPANDED
    )
    check(
        "sheet snap expanded at top",
        CartSheet.snapState(700, 104, 700) == CartSheet.State.EXPANDED
    )
    check(
        "sheet snap expanded above max",
        CartSheet.snapState(900, 104, 700) == CartSheet.State.EXPANDED
    )
    check(
        "sheet snap collapsed below min",
        CartSheet.snapState(50, 104, 700) == CartSheet.State.COLLAPSED
    )
    // Tinggi sheet: collapsed tetap (handle + baris ringkasan),
    // expanded = tinggi jendela - header - celah, jadi header
    // tetap kelihatan di atas sheet.
    // v0.15.1: the collapsed sheet is 84dp (was 104dp) — the Bayar
    // button moved OUT of the summary row into the bottom row, so
    // the row is only the 36dp chevron/text: 16 + 5 + 8 + 36 + 16.
    check("sheet collapsed height @1x", CartSheet.collapsedHeightPx(1.0f) == 84)
    check("sheet collapsed height @2x", CartSheet.collapsedHeightPx(2.0f) == 168)
    check("sheet collapsed height @3x", CartSheet.collapsedHeightPx(3.0f) == 252)
    check(
        "sheet expanded max leaves header visible",
        CartSheet.expandedMaxHeightPx(1600, 80, 2.0f) == 1488
    )
    check(
        "sheet expanded max @1x",
        CartSheet.expandedMaxHeightPx(1000, 40, 1.0f) == 944
    )
    check(
        "sheet expanded max never below collapsed",
        CartSheet.expandedMaxHeightPx(300, 200, 1.0f) == CartSheet.collapsedHeightPx(1.0f)
    )
    // Progres drag 0 (collapsed) .. 1 (expanded) + alpha dim.
    check("sheet drag progress collapsed", CartSheet.dragProgress(104, 104, 700) == 0.0f)
    check("sheet drag progress midpoint", CartSheet.dragProgress(402, 104, 700) == 0.5f)
    check("sheet drag progress expanded", CartSheet.dragProgress(700, 104, 700) == 1.0f)
    check("sheet drag progress clamped high", CartSheet.dragProgress(900, 104, 700) == 1.0f)
    check("sheet drag progress clamped low", CartSheet.dragProgress(50, 104, 700) == 0.0f)
    check("sheet dim alpha collapsed", CartSheet.dimAlpha(0.0f) == 0.0f)
    check("sheet dim alpha midpoint", CartSheet.dimAlpha(0.5f) == 0.2f)
    check("sheet dim alpha expanded", CartSheet.dimAlpha(1.0f) == 0.4f)
    check("sheet dim alpha clamped", CartSheet.dimAlpha(2.0f) == 0.4f)
    // Kolom grid: portrait tetap (2 HP, 3 tablet — yang bertambah
    // adalah BARIS, karena sheet menutup grid); landscape auto_fit
    // 140dp — makin lebar makin banyak kolom.
    check("grid portrait phone 2 cols", GridColumns.columns(false, false, 390) == 2)
    check("grid portrait tablet 3 cols", GridColumns.columns(false, true, 800) == 3)
    check("grid landscape phone full width 5 cols", GridColumns.columns(true, false, 844) == 5)
    check("grid landscape tablet full width 8 cols", GridColumns.columns(true, true, 1280) == 8)
    check("grid landscape old panel width 3 cols", GridColumns.columns(true, false, 520) == 3)
    check("grid landscape minimum 2 cols", GridColumns.columns(true, false, 200) == 2)

    // ---- v0.15.1: dialog geometry (DialogGeometry) ----
    // Payment modal: 90% of the screen, capped at 560dp — the SAME
    // rule in portrait and landscape (one consistent design).
    check("payment width phone portrait", DialogGeometry.paymentWidthPx(1080, 2.75f) == 972)
    check("payment width tablet landscape capped", DialogGeometry.paymentWidthPx(2560, 2.0f) == 1120)
    check("payment width small screen", DialogGeometry.paymentWidthPx(720, 2.0f) == 648)
    // Landscape cart panel: 90% capped at 480dp wide, FULL height
    // below the header — no gap with the header.
    check("cart panel width tablet landscape capped", DialogGeometry.cartPanelWidthPx(2560, 2.0f) == 960)
    check("cart panel width phone landscape", DialogGeometry.cartPanelWidthPx(1800, 2.5f) == 1200)
    check("cart panel height below header", DialogGeometry.cartPanelHeightPx(1600, 112) == 1488)
    check("cart panel height header taller than screen", DialogGeometry.cartPanelHeightPx(300, 400) == 0)
    check("cart panel height no header", DialogGeometry.cartPanelHeightPx(1600, 0) == 1600)

    // ---- v0.15.3: FlowRows — the wrapping math behind FlowLayout ----
    // The variant picker (item 2) must wrap chips onto multiple rows
    // instead of squeezing them into one cut-off row (owner photos:
    // "Britney Fantasy" crushed vertical in landscape, only 4 of 6
    // chips visible in portrait). The row-breaking itself is pure
    // logic, so it is tested here on the JVM; FlowLayout (Android
    // ViewGroup) just applies it.
    check("flowrows empty", FlowRows.rows(emptyList(), 400, 12) == emptyList<List<Int>>())
    check("flowrows single", FlowRows.rows(listOf(100), 400, 12) == listOf(listOf(0)))
    check(
        "flowrows all fit one row",
        FlowRows.rows(listOf(100, 100, 100), 400, 12) == listOf(listOf(0, 1, 2))
    )
    check(
        "flowrows wraps at width",
        FlowRows.rows(listOf(100, 100, 100), 220, 12) == listOf(listOf(0, 1), listOf(2))
    )
    check(
        "flowrows exact fit stays one row",
        FlowRows.rows(listOf(100, 100), 212, 12) == listOf(listOf(0, 1))
    )
    check(
        "flowrows one over wraps",
        FlowRows.rows(listOf(100, 100), 211, 12) == listOf(listOf(0), listOf(1))
    )
    check(
        "flowrows too-wide chip keeps its own row, never split",
        FlowRows.rows(listOf(500, 100, 100), 220, 12) == listOf(listOf(0), listOf(1, 2))
    )
    check(
        "flowrows zero gap",
        FlowRows.rows(listOf(100, 100, 100), 200, 0) == listOf(listOf(0, 1), listOf(2))
    )
    check(
        "flowrows Athena six chips wrap to three readable rows",
        FlowRows.rows(listOf(150, 130, 110, 160, 140, 180), 400, 12) ==
            listOf(listOf(0, 1), listOf(2, 3), listOf(4, 5))
    )

    println()
    if (failures == 0) {
        println("ALL TESTS PASSED")
    } else {
        println("$failures TEST(S) FAILED")
        kotlin.system.exitProcess(1)
    }
}
