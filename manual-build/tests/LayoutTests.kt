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

    // Landscape (horizontal) tile: same rule, smaller register.
    val tileLand = layoutFile(root, "layout-land", "item_product_tile")
    val nameL = elementsWithId(tileLand, "tile_name").single()
    val priceL = elementsWithId(tileLand, "tile_price").single()
    val variantsL = elementsWithId(tileLand, "tile_variants").single()
    val stockL = elementsWithId(tileLand, "tile_stock").single()
    check("tile land name fixed 36dp", attr(nameL, "layout_height") == "36dp")
    check("tile land name max 2 lines", attr(nameL, "maxLines") == "2")
    check("tile land price fixed 36dp", attr(priceL, "layout_height") == "36dp")
    check("tile land price max 2 lines", attr(priceL, "maxLines") == "2")
    check("tile land price ellipsized", attr(priceL, "ellipsize") == "end")
    check("tile land variants fixed 18dp", attr(variantsL, "layout_height") == "18dp")
    check("tile land variants max 1 line", attr(variantsL, "maxLines") == "1")
    check("tile land badge fixed 20dp", attr(stockL, "layout_height") == "20dp")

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
    for (name in listOf("screen_session_orders", "screen_printer")) {
        val f = layoutFile(root, "layout", name)
        val doc = parseXml(f)
        // The padded column is the root LinearLayout itself
        // (session_orders) or its first LinearLayout child
        // (printer: root is a ScrollView).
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

    println()
    if (failures == 0) {
        println("LAYOUT TESTS PASSED ($checks checks)")
    } else {
        println("$failures LAYOUT TEST(S) FAILED ($checks checks)")
    }
    if (failures > 0) kotlin.system.exitProcess(1)
}
