package id.distrosaja.pos

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Static layout regression tests for v0.15.1 (7 Dec 2026): the owner
 * tested v0.15.0 on her tablet and found 9 UI defects (photos) plus
 * one new landscape-cart instruction. These tests pin the fixes down
 * by reading the XML layouts / drawables / Kotlin sources directly —
 * no Android runtime, no emulator.
 *
 * v0.15.2 (7 Dec 2026): the owner tested v0.15.1 and found 6 more UI
 * defects (photos) — cart-line grouping, landscape tile parity,
 * reprint icon, unified margins/header, login without header bar,
 * one-row bottom buttons. The new checks live in the v0.15.2 section
 * at the end (101 checks total).
 *
 * Run (from the project root):
 *   kotlinc -d /tmp/pos-layout-tests manual-build/tests/LayoutTests.kt
 *   java -cp /tmp/pos-layout-tests:/home/hatch/.local/kotlinc/lib/kotlin-stdlib.jar \
 *     id.distrosaja.pos.LayoutTestsKt
 *
 * Pure JVM: only java.io + javax.xml (JDK). No Android classes.
 */
private var failures = 0
private var checks = 0

private fun check(name: String, condition: Boolean) {
    checks++
    if (condition) {
        println("PASS: $name")
    } else {
        failures++
        println("FAIL: $name")
    }
}

private fun findProjectRoot(): File {
    val override = System.getProperty("pos.project.root")
    if (override != null) return File(override)
    var dir: File? = File(System.getProperty("user.dir")).absoluteFile
    repeat(6) {
        val candidate = File(dir, "app/src/main/res")
        if (candidate.isDirectory) return dir!!
        dir = dir?.parentFile
    }
    throw IllegalStateException("project root not found (no app/src/main/res)")
}

private fun parseXml(file: File): Element {
    val factory = DocumentBuilderFactory.newInstance()
    return factory.newDocumentBuilder().parse(file).documentElement
}

/** All elements in [file] with android:id == [id] (any variant dir). */
private fun elementsWithId(file: File, id: String): List<Element> {
    val out = mutableListOf<Element>()
    val nodes = parseXml(file).getElementsByTagName("*")
    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? Element ?: continue
        if (el.getAttribute("android:id") == "@+id/$id") out.add(el)
    }
    return out
}

private fun attr(el: Element, name: String): String = el.getAttribute("android:$name")

private fun layoutFile(root: File, dir: String, name: String): File =
    File(root, "app/src/main/res/$dir/$name.xml")

private fun readText(file: File): String = file.readText()

fun main() {
    val root = findProjectRoot()
    val res = File(root, "app/src/main/res")

    // ---- Item 2+8: uniform product tiles (fixed heights, no overlap) ----
    // Portrait tile: name/price exactly 2 lines of fixed height,
    // variants exactly 1 line of fixed height — every tile measures
    // the same, so no GridView row can overlap the next (R-03).
    val tilePortrait = layoutFile(root, "layout", "item_product_tile")
    val nameP = elementsWithId(tilePortrait, "tile_name").single()
    val priceP = elementsWithId(tilePortrait, "tile_price").single()
    val variantsP = elementsWithId(tilePortrait, "tile_variants").single()
    check("tile portrait name fixed 40dp", attr(nameP, "layout_height") == "40dp")
    check("tile portrait name max 2 lines", attr(nameP, "maxLines") == "2")
    check("tile portrait price fixed 40dp", attr(priceP, "layout_height") == "40dp")
    check("tile portrait price max 2 lines", attr(priceP, "maxLines") == "2")
    check("tile portrait price ellipsized", attr(priceP, "ellipsize") == "end")
    check("tile portrait variants fixed 18dp", attr(variantsP, "layout_height") == "18dp")
    check("tile portrait variants max 1 line", attr(variantsP, "maxLines") == "1")

    // Landscape tile (v0.15.2, owner photo 2): NO LONGER horizontal —
    // it uses the SAME vertical card as portrait (image on top,
    // name/price/variants/stock below), same structure, same spacing,
    // same typography. Only the column count differs (the grid), never
    // the tile's internal design. Fixed registers stay (R-03).
    val tileLand = layoutFile(root, "layout-land", "item_product_tile")
    val nameL = elementsWithId(tileLand, "tile_name").single()
    val priceL = elementsWithId(tileLand, "tile_price").single()
    val variantsL = elementsWithId(tileLand, "tile_variants").single()
    val stockL = elementsWithId(tileLand, "tile_stock").single()
    val rootL = parseXml(tileLand)
    val imageFrameL0 = elementsWithId(tileLand, "tile_image").single().parentNode as Element
    check("tile land root is vertical", attr(rootL, "orientation") == "vertical")
    check("tile land uses portrait card bg", rootL.getAttribute("android:background") == "@drawable/tile_bg")
    check("tile land image area 100dp", attr(imageFrameL0, "layout_height") == "100dp")
    check("tile land image bg is portrait one", imageFrameL0.getAttribute("android:background") == "@drawable/tile_image_bg")
    check("tile land name fixed 40dp like portrait", attr(nameL, "layout_height") == "40dp")
    check("tile land name max 2 lines", attr(nameL, "maxLines") == "2")
    check("tile land name 15sp like portrait", attr(nameL, "textSize") == "15sp")
    check("tile land price fixed 40dp like portrait", attr(priceL, "layout_height") == "40dp")
    check("tile land price max 2 lines", attr(priceL, "maxLines") == "2")
    check("tile land price 15sp like portrait", attr(priceL, "textSize") == "15sp")
    check("tile land price ellipsized", attr(priceL, "ellipsize") == "end")
    check("tile land variants fixed 18dp", attr(variantsL, "layout_height") == "18dp")
    check("tile land variants max 1 line", attr(variantsL, "maxLines") == "1")
    check("tile land badge fixed 20dp", attr(stockL, "layout_height") == "20dp")
    // Parity, register by register: portrait and landscape tiles must
    // agree on every fixed height + text size (one tile design, two
    // orientations — not two designs).
    fun tileRegister(file: File, id: String): Pair<String, String> {
        val el = elementsWithId(file, id).single()
        return attr(el, "layout_height") to attr(el, "textSize")
    }
    for (id in listOf("tile_name", "tile_price", "tile_variants", "tile_stock")) {
        check(
            "tile $id identical portrait/landscape",
            tileRegister(tilePortrait, id) == tileRegister(tileLand, id)
        )
    }

    // ---- Item 7: photo top corners curve like the card ----
    // The image FrameLayout must clip its content to its outline,
    // and its background must carry the card's curve on top.
    val imageFrameP = elementsWithId(tilePortrait, "tile_image").single().parentNode as Element
    val imageFrameL = elementsWithId(tileLand, "tile_image").single().parentNode as Element
    check("tile portrait image clipped to outline", imageFrameP.getAttribute("android:clipToOutline") == "true")
    check("tile land image clipped to outline", imageFrameL.getAttribute("android:clipToOutline") == "true")
    val tileImageBg = parseXml(File(res, "drawable/tile_image_bg.xml"))
    val corners = tileImageBg.getElementsByTagName("corners").item(0) as Element
    check(
        "tile image top corners 10dp (concentric with card 16dp - 6dp padding)",
        corners.getAttribute("android:topLeftRadius") == "10dp" &&
            corners.getAttribute("android:topRightRadius") == "10dp"
    )
    check(
        "tile image bottom corners 8dp",
        corners.getAttribute("android:bottomLeftRadius") == "8dp" &&
            corners.getAttribute("android:bottomRightRadius") == "8dp"
    )

    // ---- Item 3a: search field visible (white + Grey4 stroke) ----
    val searchBg = parseXml(File(res, "drawable/search_bg.xml"))
    val searchSolid = searchBg.getElementsByTagName("solid").item(0) as? Element
    val searchStroke = searchBg.getElementsByTagName("stroke").item(0) as? Element
    check(
        "search bg is white",
        searchSolid?.getAttribute("android:color") in setOf("@color/pos_surface", "#FFFFFF", "@android:color/white")
    )
    check(
        "search bg has Grey4 stroke",
        searchStroke?.getAttribute("android:color") == "@color/ios_grey4"
    )

    // ---- Item 3b: cart Bayar sits in the SAME row as the trash ----
    // NOTE: both buttons are looked up in ONE parsed document, so
    // the parent comparison is a real identity check.
    val cart = layoutFile(root, "layout", "dialog_cart")
    val cartDoc = parseXml(cart)
    fun elementById(doc: Element, id: String): Element {
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.getAttribute("android:id") == "@+id/$id") return el
        }
        throw IllegalStateException("id $id not found")
    }
    val payBtn = elementById(cartDoc, "btn_pay")
    val clearBtn = elementById(cartDoc, "btn_clear")
    val payParent = payBtn.parentNode
    val clearParent = clearBtn.parentNode
    check("cart Bayar and trash share one bottom row", payParent != null && payParent === clearParent)
    val summaryRow = elementById(cartDoc, "cart_sheet_summary_row")
    val summaryIds = mutableSetOf<String>()
    val summaryNodes = summaryRow.getElementsByTagName("*")
    for (i in 0 until summaryNodes.length) {
        val el = summaryNodes.item(i) as? Element ?: continue
        val id = el.getAttribute("android:id")
        if (id.startsWith("@+id/")) summaryIds.add(id.removePrefix("@+id/"))
    }
    check("cart summary row has no Bayar button", "btn_pay" !in summaryIds)

    // ---- Item 4: customer button reads only "Pelanggan" ----
    val cashierDirs = listOf("layout", "layout-land", "layout-sw600dp-port", "layout-sw600dp-land")
    for (dir in cashierDirs) {
        val f = layoutFile(root, dir, "screen_cashier")
        val btn = elementsWithId(f, "btn_customer").single()
        check("customer button says Pelanggan ($dir)", btn.getAttribute("android:text") == "Pelanggan")
    }
    var pilihFound = false
    res.walkTopDown().filter { it.name.endsWith(".xml") }.forEach { f ->
        if (readText(f).contains("Pilih Pelanggan")) pilihFound = true
    }
    check("no Pilih Pelanggan text left anywhere", !pilihFound)

    // ---- Item 9: consistent 16dp page margins (supersedes v0.14.1 0dp) ----
    for (dir in cashierDirs) {
        val f = layoutFile(root, dir, "screen_cashier")
        val header = elementsWithId(f, "header_row").single()
        check(
            "cashier header 16dp side margins ($dir)",
            attr(header, "paddingStart") == "16dp" && attr(header, "paddingEnd") == "16dp"
        )
    }
    val pinDirs = listOf("layout", "layout-land", "layout-sw600dp-port", "layout-sw600dp-land")
    for (dir in pinDirs) {
        val f = layoutFile(root, dir, "screen_pin_login")
        val doc = parseXml(f)
        // The content column is either the root LinearLayout itself
        // (landscape) or the first LinearLayout under the root
        // ScrollView (portrait).
        val rootEl = doc
        val column = if (rootEl.tagName == "LinearLayout") {
            rootEl
        } else {
            (0 until rootEl.childNodes.length)
                .map { rootEl.childNodes.item(it) }
                .filterIsInstance<Element>()
                .firstOrNull { it.tagName == "LinearLayout" }
        }
        val pad = column?.getAttribute("android:padding") ?: ""
        check("pin login 16dp page padding ($dir)", pad == "16dp")
    }
    // v0.15.2 (item 4): EVERY non-cashier screen has the same 16dp
    // page margin — not just session orders + printer. The padded
    // column is the root LinearLayout itself, or its first
    // LinearLayout child (ScrollView roots: printer, receipt_design).
    for (name in listOf(
        "screen_session_orders", "screen_printer", "screen_attendance",
        "screen_dashboard", "screen_company", "screen_settings",
        "screen_order_detail", "screen_login", "screen_onboarding",
        "screen_receipt_design"
    )) {
        val f = layoutFile(root, "layout", name)
        val doc = parseXml(f)
        // The padded column is the root LinearLayout itself
        // (session_orders) or its first LinearLayout child
        // (printer/receipt_design: root is a ScrollView).
        val column = if (doc.tagName == "LinearLayout") {
            doc
        } else {
            (0 until doc.childNodes.length)
                .map { doc.childNodes.item(it) }
                .filterIsInstance<Element>()
                .firstOrNull { it.tagName == "LinearLayout" }
        }
        val pad = column?.getAttribute("android:padding") ?: ""
        check("$name 16dp page padding", pad == "16dp")
    }

    // ---- Item 6a: disabled primary button is a light blue tint,
    // not the grey slab (#C7C7CC) the owner circled ----
    val btnPrimary = parseXml(File(res, "drawable/btn_primary.xml"))
    val primaryItems = btnPrimary.getElementsByTagName("item")
    var disabledColor = ""
    for (i in 0 until primaryItems.length) {
        val item = primaryItems.item(i) as Element
        if (item.getAttribute("android:state_enabled") == "false") {
            val shape = item.getElementsByTagName("solid").item(0) as Element
            disabledColor = shape.getAttribute("android:color")
        }
    }
    check(
        "primary disabled is light blue, not grey",
        disabledColor == "@color/ios_blue_disabled"
    )
    val btnSuccess = parseXml(File(res, "drawable/btn_success.xml"))
    val successItems = btnSuccess.getElementsByTagName("item")
    var successDisabled = ""
    for (i in 0 until successItems.length) {
        val item = successItems.item(i) as Element
        if (item.getAttribute("android:state_enabled") == "false") {
            val shape = item.getElementsByTagName("solid").item(0) as Element
            successDisabled = shape.getAttribute("android:color")
        }
    }
    check(
        "success disabled is light green, not grey",
        successDisabled == "@color/ios_green_disabled"
    )

    // ---- Item 6b: PIN hint is NOT letter-spaced (only the dots are) ----
    val mainActivity = readText(File(root, "app/src/main/java/id/distrosaja/pos/MainActivity.kt"))
    check(
        "PIN hint uses ZeroLetterSpacingSpan",
        mainActivity.contains("ZeroLetterSpacingSpan()")
    )
    val zeroSpan = readText(File(root, "app/src/main/java/id/distrosaja/pos/ZeroLetterSpacingSpan.kt"))
    check(
        "ZeroLetterSpacingSpan resets letterSpacing to 0f",
        zeroSpan.contains("textPaint.letterSpacing = 0f")
    )

    // ---- Item 10: landscape cart panel flush under the header ----
    val landPanelBg = File(res, "drawable/cart_panel_land_bg.xml")
    check("landscape cart panel bg exists", landPanelBg.exists())
    if (landPanelBg.exists()) {
        val panelCorners = parseXml(landPanelBg).getElementsByTagName("corners").item(0) as Element
        check(
            "landscape cart panel rounded only on grid side",
            panelCorners.getAttribute("android:topLeftRadius") == "16dp" &&
                panelCorners.getAttribute("android:bottomLeftRadius") == "16dp" &&
                panelCorners.getAttribute("android:topRightRadius") == "0dp" &&
                panelCorners.getAttribute("android:bottomRightRadius") == "0dp"
        )
    }
    check(
        "cart window opens TOP|END under the header",
        mainActivity.contains("Gravity.TOP or Gravity.END")
    )
    check(
        "cart window height uses DialogGeometry",
        mainActivity.contains("DialogGeometry.cartPanelHeightPx")
    )
    check(
        "payment dialog width uses DialogGeometry",
        mainActivity.contains("DialogGeometry.paymentWidthPx")
    )

    // ---- Adapter keeps tile slots reserved (INVISIBLE, never GONE) ----
    val adapter = readText(File(root, "app/src/main/java/id/distrosaja/pos/ProductGridAdapter.kt"))
    check(
        "single-variant tile keeps its variants slot (INVISIBLE)",
        adapter.contains("holder.variants.visibility = View.INVISIBLE")
    )
    check(
        "unknown-stock tile keeps its badge slot (INVISIBLE)",
        adapter.contains("holder.stock.visibility = View.INVISIBLE")
    )

    // ================= v0.15.2 (owner photos, 7 Dec 2026 ~20:13 WIB) ====
    val mainActivity2 = readText(File(root, "app/src/main/java/id/distrosaja/pos/MainActivity.kt"))

    // ---- Item 1: cart line — qty on the LEFT, Disc + trash on the RIGHT ----
    // One cart-line layout serves both the portrait sheet and the
    // landscape window (dialog_cart + CartAdapter), so one fix covers
    // both. The row is a single horizontal LinearLayout with a
    // weight-1 spacer between the qty group and the Disc/trash group.
    val cartLine = layoutFile(root, "layout", "item_cart_line")
    val cartLineDoc = parseXml(cartLine)
    fun elementByIdIn(doc: Element, id: String): Element {
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.getAttribute("android:id") == "@+id/$id") return el
        }
        throw IllegalStateException("id $id not found")
    }
    fun docOrder(doc: Element): List<Element> {
        val nodes = doc.getElementsByTagName("*")
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }
    val discBtn = elementByIdIn(cartLineDoc, "btn_discount")
    val removeBtn = elementByIdIn(cartLineDoc, "btn_remove")
    val minusBtn = elementByIdIn(cartLineDoc, "btn_minus")
    check(
        "cart Disc and trash share one right-side group",
        discBtn.parentNode === removeBtn.parentNode
    )
    check(
        "cart qty controls are NOT in the Disc group",
        minusBtn.parentNode !== discBtn.parentNode
    )
    check(
        "cart Disc pill has 16dp horizontal padding",
        attr(discBtn, "paddingStart") == "16dp" && attr(discBtn, "paddingEnd") == "16dp"
    )
    val cartLineOrder = docOrder(cartLineDoc)
    val plusIdx = cartLineOrder.indexOf(elementByIdIn(cartLineDoc, "btn_plus"))
    val discIdx = cartLineOrder.indexOf(discBtn)
    val spacer = cartLineOrder.subList(plusIdx + 1, discIdx).firstOrNull {
        it.tagName == "View" && attr(it, "layout_weight") == "1"
    }
    check("cart spacer pushes Disc/trash to the right", spacer != null)

    // ---- Item 3: "Cetak Ulang" text pill -> print ICON button ----
    // The icon button is a fixed 48dp square (tap target >= 44px,
    // R-03), so a row can never measure wider than its siblings the
    // way the wrap_content text pill did in the owner's photo.
    val sessionRow = layoutFile(root, "layout", "item_session_order")
    val reprintBtn = elementsWithId(sessionRow, "btn_reprint_order").single()
    check("reprint is an ImageButton, not a text Button", reprintBtn.tagName == "ImageButton")
    check("reprint icon button is 48dp square", attr(reprintBtn, "layout_width") == "48dp" && attr(reprintBtn, "layout_height") == "48dp")
    check("reprint uses the print icon", reprintBtn.getAttribute("android:src") == "@drawable/ic_print")
    check("reprint icon is blue", reprintBtn.getAttribute("android:tint") == "@color/ios_blue")
    check("reprint keeps its content description", reprintBtn.getAttribute("android:contentDescription").isNotEmpty())
    val printIcon = File(res, "drawable/ic_print.xml")
    check("ic_print vector drawable exists", printIcon.exists())
    if (printIcon.exists()) {
        val iconDoc = parseXml(printIcon)
        check(
            "ic_print is a 24dp vector",
            iconDoc.tagName == "vector" && iconDoc.getAttribute("android:viewportWidth") == "24"
        )
    }
    // The label survives only as the icon button's contentDescription
    // (accessibility) — no Button may carry it as visible text.
    var cetakUlangFound = false
    res.walkTopDown().filter { it.name.endsWith(".xml") }.forEach { f ->
        if (readText(f).contains("android:text=\"Cetak Ulang\"")) cetakUlangFound = true
    }
    check("no Cetak Ulang text pill left anywhere", !cetakUlangFound)

    // ---- Item 3b: order rows on BOTH pages share one right margin ----
    // Every order row (session, web, revenue) carries 16dp of its own
    // end padding inside the same 16dp page margin, so no pill or
    // icon can ever be clipped at the screen's right edge.
    for ((file, label) in listOf(
        "item_session_order" to "session order row",
        "item_web_order" to "web order row",
        "item_revenue_order" to "revenue order row"
    )) {
        val rowDoc = parseXml(layoutFile(root, "layout", file))
        check(
            "$label has 16dp end padding",
            rowDoc.getAttribute("android:paddingEnd") == "16dp" ||
                rowDoc.getAttribute("android:padding") == "16dp"
        )
        check(
            "$label has 16dp start padding",
            rowDoc.getAttribute("android:paddingStart") == "16dp" ||
                rowDoc.getAttribute("android:padding") == "16dp"
        )
    }

    // ---- Item 4: one header on every inner page (incl. Pesanan) ----
    // The header is the shared activity_main app_header. It was
    // missing on Pesanan (owner photo 3) because the bell + the
    // hamburger "Pesanan" item called showSessionOrders() directly,
    // bypassing showScreen — the header stayed GONE from the cashier.
    // Both entries must route through showScreen; the bell's web tab
    // travels in a pending flag that showSessionOrders consumes.
    check(
        "Pesanan opens through showScreen (header state restored)",
        mainActivity2.contains("showScreen(Routes.SESSION_ORDERS)")
    )
    check(
        "bell web tab travels via pending flag",
        mainActivity2.contains("pendingSessionOrdersWebTab = true") &&
            mainActivity2.contains("showWebTab: Boolean = pendingSessionOrdersWebTab")
    )
    check(
        "bell no longer calls showSessionOrders() directly",
        !mainActivity2.contains("showSessionOrders(showWebTab = true)")
    )

    // ---- Item 5: login screens have NO header bar; logo centered ----
    check(
        "header hidden on the LOGIN route, not just cashier",
        mainActivity2.contains("route == Routes.CASHIER || route == Routes.LOGIN")
    )
    for (dir in pinDirs) {
        val f = layoutFile(root, dir, "screen_pin_login")
        val doc = parseXml(f)
        val nodes = doc.getElementsByTagName("*")
        var logoCentered = false
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.getAttribute("android:text") == "SAJA") {
                logoCentered = el.getAttribute("android:layout_gravity") == "center_horizontal"
            }
        }
        check("login SAJA logo centered ($dir)", logoCentered)
    }

    // ---- Item 6: Muat Ulang + Kembali in ONE row (Absensi, Pendapatan) ----
    // Both screens have a single layout for portrait + landscape, so
    // one horizontal row fixes both orientations at once.
    for (name in listOf("screen_attendance", "screen_dashboard")) {
        val f = layoutFile(root, "layout", name)
        val doc = parseXml(f)
        val refreshBtn = elementByIdIn(doc, "btn_refresh")
        val backBtn = elementByIdIn(doc, "btn_back")
        val rowParent = refreshBtn.parentNode as? Element
        check(
            "$name refresh and back share one row",
            rowParent != null && rowParent === backBtn.parentNode
        )
        check(
            "$name button row is horizontal",
            rowParent?.getAttribute("android:orientation") == "horizontal"
        )
        check(
            "$name refresh takes half the row",
            attr(refreshBtn, "layout_weight") == "1"
        )
        check(
            "$name back takes half the row",
            attr(backBtn, "layout_weight") == "1"
        )
    }

    // ---- v0.15.3: one pill system (Pelanggan + category chips) ----
    // Owner (7 Dec 2026 ~20:39 WIB): the "Pelanggan" button is a
    // low-contrast grey pill that blends into the Grey6 page
    // background (v0.15.2 CHANGELOG already flagged it), its text
    // sits too close to the pill border, and the category chips
    // ("Semua", "Accessories", ...) must be the SAME size as the
    // Pelanggan pill. One pill system: 44dp min height (R-03 tap
    // target), 15sp text, 16dp horizontal / 8dp vertical padding,
    // 18dp radius — used by the Pelanggan button, the category
    // chips, and the variant chips alike.
    val themesDoc = parseXml(File(res, "values/themes.xml"))
    var posPill: Element? = null
    run {
        val nodes = themesDoc.getElementsByTagName("style")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            if (el.getAttribute("name") == "PosPill") posPill = el
        }
    }
    fun pillItem(el: Element?, name: String): String {
        if (el == null) return ""
        val nodes = el.getElementsByTagName("item")
        for (i in 0 until nodes.length) {
            val item = nodes.item(i) as Element
            if (item.getAttribute("name") == name) return item.textContent.trim()
        }
        return ""
    }
    check("PosPill style exists", posPill != null)
    check("PosPill height 44dp", pillItem(posPill, "android:minHeight") == "44dp")
    check("PosPill text 15sp", pillItem(posPill, "android:textSize") == "15sp")
    check(
        "PosPill uses white-grey pill background",
        pillItem(posPill, "android:background") == "@drawable/pill_secondary"
    )
    check("PosPill padding start 16dp", pillItem(posPill, "android:paddingStart") == "16dp")
    check("PosPill padding end 16dp", pillItem(posPill, "android:paddingEnd") == "16dp")
    val pillSecondary = File(res, "drawable/pill_secondary.xml")
    check("pill_secondary drawable exists", pillSecondary.exists())
    if (pillSecondary.exists()) {
        val pillText = readText(pillSecondary)
        check("pill_secondary white fill", pillText.contains("@color/pos_surface"))
        check("pill_secondary visible Grey4 stroke", pillText.contains("@color/ios_grey4"))
        check("pill_secondary 18dp radius", pillText.contains("18dp"))
        check("pill_secondary pressed state kept", pillText.contains("state_pressed"))
    }
    // The Pelanggan button uses PosPill in ALL FOUR cashier layouts.
    for (dir in listOf("layout", "layout-land", "layout-sw600dp-port", "layout-sw600dp-land")) {
        val f = layoutFile(root, dir, "screen_cashier")
        val btn = elementsWithId(f, "btn_customer").single()
        check(
            "Pelanggan button uses PosPill ($dir)",
            btn.getAttribute("style") == "@style/PosPill"
        )
    }
    // Category chips (chipFor) + variant chips share the pill spec
    // in code: 44dp min height, 16dp/8dp padding, 15sp text. Both
    // call sites must carry the new numbers (count >= 2).
    val pillHeights = mainActivity2.split("minimumHeight = dp(44)").size - 1
    check("chipFor + variant chips 44dp high (2 call sites)", pillHeights >= 2)
    val pillPaddings = mainActivity2.split("setPadding(dp(16), dp(8), dp(16), dp(8))").size - 1
    check("chipFor + variant chips 16dp/8dp padding (2 call sites)", pillPaddings >= 2)
    // Guardrail: PosButtonSmall (13sp/36dp) is NOT changed — the
    // cart-line − / + / Disc buttons keep using it (item_cart_line).
    val discBtn2 = elementsWithId(layoutFile(root, "layout", "item_cart_line"), "btn_discount").single()
    check(
        "cart-line Disc still uses PosButtonSmall, not PosPill",
        discBtn2.getAttribute("style") == "@style/PosButtonSmall"
    )

    // ---- v0.15.3 item 2: variant chips WRAP (FlowLayout) ----
    // Root cause of the owner photos: each attribute group's chips
    // sat in a single horizontal LinearLayout row — portrait cut
    // the row off at the right edge (4 of 6 visible), landscape
    // squeezed the last chip so narrow its text wrapped vertically
    // ("Britne y Fanta sy —"). No Flexbox library is available to
    // the manual build (deps are only OkHttp/okio/JSON), so the
    // wrapping container is a small custom ViewGroup (FlowLayout)
    // driven by the pure FlowRows logic (tested in LogicTests).
    val flowLayoutFile = File(root, "app/src/main/java/id/distrosaja/pos/FlowLayout.kt")
    check("FlowLayout.kt exists", flowLayoutFile.exists())
    if (flowLayoutFile.exists()) {
        val flowText = readText(flowLayoutFile)
        check("FlowLayout is a ViewGroup", flowText.contains("ViewGroup"))
        check("FlowLayout wraps via FlowRows", flowText.contains("FlowRows.rows"))
        check("FlowLayout honours child margins", flowText.contains("MarginLayoutParams"))
        check("FlowLayout measures children AT_MOST", flowText.contains("AT_MOST"))
    }
    check(
        "FlowRows.kt pure logic exists",
        File(root, "app/src/main/java/id/distrosaja/pos/FlowRows.kt").exists()
    )
    check(
        "variant dialog builds its chip row with FlowLayout",
        mainActivity2.contains("FlowLayout(this, dp(12), dp(8))")
    )
    check(
        "variant dialog no longer uses a single horizontal row",
        !mainActivity2.contains("val row = LinearLayout(this)")
    )
    check(
        "zero-stock variants stay greyed + unselectable",
        mainActivity2.contains("button.isEnabled = !outOfStock")
    )

    // ---- v0.15.3 item 3: cart total row on a darker band ----
    // "Total: RpX" must stand out from the white cart surface in
    // BOTH cart surfaces. dialog_cart.xml is the single layout
    // inflated for the portrait sheet AND the landscape window, so
    // one band fixes both. Grey5 #E5E5EA: one step darker than the
    // white surface, per the owner's brief.
    val totalBand = File(res, "drawable/total_band_bg.xml")
    check("total_band_bg drawable exists", totalBand.exists())
    if (totalBand.exists()) {
        val bandText = readText(totalBand)
        check("total band is Grey5", bandText.contains("@color/ios_grey5"))
        check("total band radius 8dp", bandText.contains("8dp"))
    }
    val cartDoc3 = parseXml(layoutFile(root, "layout", "dialog_cart"))
    val totalEl = elementByIdIn(cartDoc3, "total_text")
    val totalParent = totalEl.parentNode as? Element
    check(
        "total row sits on the darker band",
        totalParent?.getAttribute("android:background") == "@drawable/total_band_bg"
    )
    check(
        "total band has 12dp horizontal padding",
        totalParent?.getAttribute("android:paddingStart") == "12dp" &&
            totalParent?.getAttribute("android:paddingEnd") == "12dp"
    )
    check(
        "total band has 8dp vertical padding",
        totalParent?.getAttribute("android:paddingTop") == "8dp" &&
            totalParent?.getAttribute("android:paddingBottom") == "8dp"
    )
    // Guardrail: the bottom row (trash left + Bayar right, v0.15.1)
    // is untouched — same parent, same order, same labels.
    val payBtn3 = elementByIdIn(cartDoc3, "btn_pay")
    val clearBtn3 = elementByIdIn(cartDoc3, "btn_clear")
    check(
        "cart bottom row trash + Bayar share one parent",
        payBtn3.parentNode != null && payBtn3.parentNode === clearBtn3.parentNode
    )
    check("cart Bayar label unchanged", payBtn3.getAttribute("android:text") == "Bayar")

    println()
    if (failures == 0) {
        println("LAYOUT TESTS PASSED ($checks checks)")
    } else {
        println("$failures LAYOUT TEST(S) FAILED ($checks checks)")
    }
    if (failures > 0) kotlin.system.exitProcess(1)
}
