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
 *     app/src/main/java/id/distrosaja/pos/LaunchRoute.kt \
 *     app/src/main/java/id/distrosaja/pos/Attendance.kt \
 *     app/src/main/java/id/distrosaja/pos/Revenue.kt \
 *     app/src/main/java/id/distrosaja/pos/VariantSelection.kt \
 *     app/src/main/java/id/distrosaja/pos/ShopProduct.kt \
 *     manual-build/tests/LogicTests.kt
 *   java -cp /tmp/pos-tests:manual-build/deps/json-20240303.jar:/home/hatch/.local/kotlinc/lib/kotlin-stdlib.jar \
 *     id.distrosaja.pos.LogicTestsKt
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
    check(
        "receipt address lines",
        sajaInfo.addressLines() == listOf(
            "Jl. B. S. Riyadi 76A", "Oro-oro Dowo", "Malang 65119",
            "Indonesia", "+6285196167726", "distrosaja@gmail.com",
            "https://distrosaja.id"
        )
    )
    check("receipt address lines empty", ReceiptInfo().addressLines().isEmpty())
    check(
        "receipt address lines partial",
        ReceiptInfo(city = "Malang").addressLines() == listOf("Malang")
    )
    val receipt60 = Receipt.build(order, "2614-1-000020", "Distro SaJa", "Distro SaJa", 32, sajaInfo)
    val receipt60Text = String(receipt60, Charsets.US_ASCII)
    check("receipt 32 has address", receipt60Text.contains("Jl. B. S. Riyadi 76A") && receipt60Text.contains("Malang 65119"))
    check("receipt 32 has contact", receipt60Text.contains("+6285196167726") && receipt60Text.contains("distrosaja@gmail.com") && receipt60Text.contains("https://distrosaja.id"))
    check("receipt 32 has cashier", receipt60Text.contains("Kasir: Kasir Distro"))
    check("receipt 32 has No. Struk + WIB date", receipt60Text.contains("No. Struk: 2614-1-000020") && receipt60Text.contains("2026-12-06 17:00"))
    check("receipt 32 old No label gone", !receipt60Text.contains("No: 2614-1-000020"))
    // Footer is 50 chars: at width 32 it wraps onto two lines.
    check("receipt 32 has footer", receipt60Text.contains("Barang yang sudah dibeli") && receipt60Text.contains("dapat dikembalikan."))
    check("receipt 32 no Pajak when tax 0", !receipt60Text.contains("Pajak"))
    check("receipt 32 no Subtotal without discount", !receipt60Text.contains("Subtotal"))
    val receipt60w48 = Receipt.build(order, "2614-1-000020", "Distro SaJa", "Distro SaJa", 48, sajaInfo)
    val receipt60w48Text = String(receipt60w48, Charsets.US_ASCII)
    check("receipt 48 has address + cashier + footer", receipt60w48Text.contains("Jl. B. S. Riyadi 76A") && receipt60w48Text.contains("Kasir: Kasir Distro") && receipt60w48Text.contains("Barang yang sudah dibeli"))
    check("receipt 48 separator is 48", receipt60w48Text.lines().any { it == "-".repeat(48) })
    val receipt60Disc = Receipt.build(orderDisc, "2614-1-000021", "Distro SaJa", "Distro SaJa", 32, sajaInfo)
    val receipt60DiscText = String(receipt60Disc, Charsets.US_ASCII)
    check("receipt shows Subtotal with discount", receipt60DiscText.contains("Subtotal") && receipt60DiscText.contains("Rp270.000"))
    check("receipt shows discount total with Subtotal", receipt60DiscText.contains("Diskon") && receipt60DiscText.contains("-Rp27.000"))
    val receipt60Tax = Receipt.build(order, "2614-1-000022", "Distro SaJa", "Distro SaJa", 32, sajaInfo, 5000.0)
    val receipt60TaxText = String(receipt60Tax, Charsets.US_ASCII)
    check("receipt shows Pajak when tax > 0", receipt60TaxText.contains("Pajak") && receipt60TaxText.contains("Rp5.000"))
    val receipt60Bare = Receipt.build(order, "2614-1-000023", "Distro SaJa", "Distro SaJa", 32)
    val receipt60BareText = String(receipt60Bare, Charsets.US_ASCII)
    check("receipt default info has no Kasir line", !receipt60BareText.contains("Kasir:"))
    check("receipt default info has No. Struk", receipt60BareText.contains("No. Struk: 2614-1-000023"))

    println()
    if (failures == 0) {
        println("ALL TESTS PASSED")
    } else {
        println("$failures TEST(S) FAILED")
        kotlin.system.exitProcess(1)
    }
}
