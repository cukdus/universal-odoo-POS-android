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
 *     app/src/main/java/id/distrosaja/pos/ReceiptDesign.kt \
 *     app/src/main/java/id/distrosaja/pos/BitImage.kt \
 *     app/src/main/java/id/distrosaja/pos/OdooJson.kt \
 *     app/src/main/java/id/distrosaja/pos/PinLogin.kt \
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

    // ---- Receipt v0.7.0: design-driven rendering ----
    // The real "Standard 80 mm" design (pos.receipt.design id 1):
    // 18 blocks, verified read-only 6 Des 2026.
    val designJson = JSONObject().apply {
        put("id", 1)
        put("name", "Standard 80 mm")
        put("width_mm", 72)
        put("logo_width_pct", 45)
    }
    fun blockJson(id: Long, seq: Int, type: String, name: String) = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("sequence", seq)
        put("block_type", type)
        put("align", if (type in listOf("logo", "company_info", "config_header", "config_footer", "text", "qrcode")) "center" else "left")
        put("bold", type == "total")
        put("separator_style", if (type == "separator" && seq == 100) "solid" else "dashed")
        put("content", if (type == "text") "Thank you for your purchase!\nOpen Every Day\n09.00 - 21.00" else "")
        put("show_discount", true)
        put("show_unit_price", true)
        put("show_product_code", false)
        put(
            "condition", when (type) {
                "customer" -> "has_customer"
                "tax_summary" -> "has_taxes"
                "change" -> "has_change"
                else -> "always"
            }
        )
    }
    val blockTypes = listOf(
        "logo" to 10, "company_info" to 20, "config_header" to 30, "separator" to 40,
        "order_info" to 50, "cashier" to 60, "customer" to 70, "separator" to 80,
        "lines" to 90, "separator" to 100, "tax_summary" to 110, "total" to 120,
        "payments" to 130, "change" to 140, "separator" to 150, "config_footer" to 160,
        "text" to 170, "qrcode" to 180
    )
    val blockRows = org.json.JSONArray()
    for ((index, pair) in blockTypes.withIndex()) {
        blockRows.put(blockJson((index + 1).toLong(), pair.second, pair.first, pair.first))
    }
    val design = ReceiptDesign.fromJson(designJson, blockRows)
    check("design parse id+name", design.id == 1L && design.name == "Standard 80 mm")
    check("design parse block count", design.blocks.size == 18)
    check("design blocks sorted by sequence", design.blocks.map { it.sequence } == design.blocks.map { it.sequence }.sorted())
    check("design solid separator at 100", design.blocks.first { it.sequence == 100 }.separatorStyle == "solid")
    check("design custom text content", design.blocks.first { it.blockType == "text" }.content.contains("Open Every Day"))
    check("design condition customer", !design.blocks.first { it.blockType == "customer" }.isVisible(false, false, false))
    check("design condition customer visible", design.blocks.first { it.blockType == "customer" }.isVisible(true, false, false))
    check("design condition tax hidden", !design.blocks.first { it.blockType == "tax_summary" }.isVisible(false, false, false))
    check("design condition change hidden", !design.blocks.first { it.blockType == "change" }.isVisible(false, false, false))
    check("design condition always visible", design.blocks.first { it.blockType == "total" }.isVisible(false, false, false))
    check("design condition unknown visible", ReceiptBlock(99L, "x", 1, "text", "left", false, "dashed", "", true, true, false, "bogus").isVisible(false, false, false))
    val designRoundTrip = ReceiptDesign.fromCache(ReceiptDesign.toJson(design).toString())
    check("design json round-trip", designRoundTrip != null && designRoundTrip.blocks.size == 18 && designRoundTrip.logoWidthPct == 45)
    check("design cache bad json -> null", ReceiptDesign.fromCache("bukan json") == null)
    check("design cache blank -> null", ReceiptDesign.fromCache("") == null)

    // Full render: order with customer + discount + change, no tax.
    val orderDesign = orderDisc.copy(
        partnerPhone = "+6281234567890",
        partnerAddress = "Jl. Merdeka 1\nMalang",
        partnerVat = ""
    )
    val fakeLogo = BitImage.encode(intArrayOf(0xFF000000.toInt()), 1, 1)
    val receipt70 = Receipt.buildWithDesign(orderDesign, "2614-1-000021", "Distro SaJa", 32, sajaInfo, design, fakeLogo, 0.0)
    val receipt70Text = String(receipt70, Charsets.US_ASCII)
    check("design receipt has Order ref + short WIB date", receipt70Text.contains("Order 2614-1-000021") && receipt70Text.contains("06/12/2026 17:00"))
    check("design receipt has Served by", receipt70Text.contains("Served by") && receipt70Text.contains("Kasir Distro"))
    check("design receipt has customer + phone", receipt70Text.contains("Rusmiasih") && receipt70Text.contains("Tel: +6281234567890"))
    check("design receipt has customer address", receipt70Text.contains("Jl. Merdeka 1"))
    check("design receipt line discount inline", receipt70Text.contains("(-10%)") && receipt70Text.contains("Rp243.000"))
    check("design receipt has solid separator", receipt70Text.contains("=".repeat(32)))
    check("design receipt has dashed separator", receipt70Text.contains("-".repeat(32)))
    check("design receipt has TOTAL + method + change", receipt70Text.contains("TOTAL") && receipt70Text.contains("Cash") && receipt70Text.contains("Rp350.000") && receipt70Text.contains("Change") && receipt70Text.contains("Rp40.000"))
    check("design receipt has footer + custom text", receipt70Text.contains("Barang yang sudah dibeli") && receipt70Text.contains("Thank you for your purchase!") && receipt70Text.contains("Open Every Day") && receipt70Text.contains("09.00 - 21.00"))
    check("design receipt has no v0.6.0 labels", !receipt70Text.contains("No. Struk:") && !receipt70Text.contains("Kasir:") && !receipt70Text.contains("Terima kasih"))
    check("design receipt no Pajak when tax 0", !receipt70Text.contains("Pajak"))
    check("design receipt logo bit-image present", receipt70Text.contains("\u001B*"))
    check("design receipt ends with cut", receipt70[receipt70.size - 3] == 0x1D.toByte() && receipt70[receipt70.size - 2] == 0x56.toByte())
    // No customer / no change / no logo: conditional blocks skipped.
    // (sampleOrder has change Rp40.000, so the no-change case needs a copy with change 0.)
    val orderNoChange = order.copy(change = 0.0, tendered = 310000.0)
    val receipt70Plain = Receipt.buildWithDesign(orderNoChange, "2614-1-000020", "Distro SaJa", 32, sajaInfo, design, null, 0.0)
    val receipt70PlainText = String(receipt70Plain, Charsets.US_ASCII)
    check("design receipt skips customer block", !receipt70PlainText.contains("Rusmiasih"))
    // "Tel:" now comes from the Company Info block (designer format),
    // not the customer block — it must be present even without a customer.
    check("design receipt company info has Tel:", receipt70PlainText.contains("Tel:"))
    check("design receipt skips change block", !receipt70PlainText.contains("Change"))
    check("design receipt skips logo block", !receipt70PlainText.contains("\u001B*"))
    check("design receipt still has order + total", receipt70PlainText.contains("Order 2614-1-000020") && receipt70PlainText.contains("TOTAL"))
    // Tax > 0: single Pajak line (per-rate breakdown unavailable at print time).
    val receipt70Tax = Receipt.buildWithDesign(order, "2614-1-000022", "Distro SaJa", 32, sajaInfo, design, null, 5000.0)
    check("design receipt shows Pajak when tax > 0", String(receipt70Tax, Charsets.US_ASCII).contains("Pajak") && String(receipt70Tax, Charsets.US_ASCII).contains("Rp5.000"))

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

    // ---- Receipt design company lines (v0.7.1) ----
    val info = ReceiptInfo(
        street = "Jl. B. S. Riyadi 76A", city = "Malang", zip = "65119",
        country = "Indonesia", phone = "+6285196167726",
        email = "distrosaja@gmail.com", website = "https://distrosaja.id"
    )
    val designLines = info.designCompanyLines()
    check("design company lines zip before city", designLines.contains("65119 Malang"))
    check("design company lines no city-zip order", !designLines.contains("Malang 65119"))
    check("design company lines Tel prefix", designLines.contains("Tel: +6285196167726"))
    check("design company lines no email/website/country", !designLines.contains("distrosaja@gmail.com") && !designLines.contains("https://distrosaja.id") && !designLines.contains("Indonesia"))

    // ---- ESC/POS QR (v0.7.1) ----
    check("qr module size 96 -> 2", EscPos.qrModuleSize(96) == 2)
    check("qr module size 200 -> 4", EscPos.qrModuleSize(200) == 4)
    check("qr module size 0 -> 2", EscPos.qrModuleSize(0) == 2)
    val qrUrl = "https://distrosaja.id/pos/ticket/validate?access_token=00000000-0000-0000-0000-000000000000"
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
    // ReceiptDesign parses qr_size; missing -> 96.
    val qrBlockRow = org.json.JSONObject("{\"id\": 18, \"name\": \"QR Code\", \"sequence\": 180, \"block_type\": \"qrcode\", \"qr_size\": 96}")
    val qrDesign = ReceiptDesign.fromJson(org.json.JSONObject("{\"id\": 1, \"name\": \"Standard 80 mm\"}"), org.json.JSONArray().put(qrBlockRow))
    check("receipt design qr_size parsed", qrDesign.blocks.size == 1 && qrDesign.blocks[0].qrSize == 96)
    val qrDesign2 = ReceiptDesign.fromJson(org.json.JSONObject("{\"id\": 1}"), org.json.JSONArray().put(org.json.JSONObject("{\"id\": 19, \"block_type\": \"qrcode\"}")))
    check("receipt design qr_size default", qrDesign2.blocks[0].qrSize == 96)
    // buildWithDesign renders the QR only when a URL is given.
    val designWithQr = ReceiptDesign(1L, "Standard 80 mm", 72, 45, listOf(qrDesign.blocks[0]))
    val withQr = Receipt.buildWithDesign(sampleOrder(), "00042-001-0001", "Distro SaJa", 48, ReceiptInfo(), designWithQr, null, 0.0, qrUrl)
    check("receipt renders QR when url given", containsBytes(withQr, qrUrl.toByteArray(Charsets.US_ASCII)))
    val withoutQr = Receipt.buildWithDesign(sampleOrder(), "00042-001-0001", "Distro SaJa", 48, ReceiptInfo(), designWithQr, null, 0.0, null)
    check("receipt skips QR when no url", !containsBytes(withoutQr, "ticket/validate".toByteArray(Charsets.US_ASCII)))

    // --- Print pacing (v0.7.1, from the owner's 'a' page photo) ---
    check("pacing chunks empty", PrintPacing.chunkCount(0) == 0)
    check("pacing chunks exact", PrintPacing.chunkCount(1024) == 1)
    check("pacing chunks spill", PrintPacing.chunkCount(1025) == 2)
    check("pacing chunks 8K", PrintPacing.chunkCount(8192) == 8)
    check("pacing drain small", PrintPacing.drainWaitMs(0) == 500L)
    check("pacing drain 1K", PrintPacing.drainWaitMs(1024) == 628L)
    check("pacing drain 8K", PrintPacing.drainWaitMs(8000) == 1500L)
    check("pacing drain capped", PrintPacing.drainWaitMs(100000) == 3000L)

    // --- Receipt layout note (v0.7.1) ---
    val noteDesign = ReceiptDesign(1L, "Standard 80 mm", 72, 45, emptyList())
    check("layout note design", Receipt.layoutNote(noteDesign) == "Struk: desain 'Standard 80 mm'.")
    check("layout note fallback", Receipt.layoutNote(null) == "Struk: layout standar (desain tidak termuat).")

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
    val receipt72 = Receipt.build(order, "2614-1-000024", "Distro SaJa", "Distro SaJa", 48, sajaInfo)
    val receipt72Text = String(receipt72, Charsets.US_ASCII)
    check("receipt footer words not joined", receipt72Text.contains("tidak dapat\ndikembalikan.") && !receipt72Text.contains("dapatdikembalikan"))

    println()
    if (failures == 0) {
        println("ALL TESTS PASSED")
    } else {
        println("$failures TEST(S) FAILED")
        kotlin.system.exitProcess(1)
    }
}
