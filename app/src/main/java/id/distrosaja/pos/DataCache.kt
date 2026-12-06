package id.distrosaja.pos

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Local data cache (v0.10.0, revisi 6): the last successfully loaded
 * cashier data, kept on the device like Odoo's own POS keeps its
 * data locally. When the server cannot be reached, the cashier
 * opens from this cache instead of showing an empty screen — with
 * an offline banner showing how old the data is ("Offline — data
 * terakhir 7 Des 2026, 01:05"). "Muat Ulang" (hamburger menu)
 * reloads from the server and refreshes the cache.
 *
 * What is cached: products (WITHOUT images — they load when online
 * and fall back to the placeholder tile when offline), POS
 * categories, payment methods, the open session, and the session
 * orders list. What is NEVER cached here: credentials, PINs, or
 * PIN hashes (the offline PIN cache from v0.7.1 stays in Prefs,
 * untouched).
 *
 * Pure Kotlin + org.json — covered by
 * manual-build/tests/LogicTests.kt. File I/O lives in MainActivity
 * (filesDir/pos_cache.json); this object only encodes/decodes.
 */
data class CachedShopData(
    val products: List<ShopProduct>,
    val categories: List<PosCategory>,
    val methods: List<PaymentMethod>,
    val sessionId: Long,
    val sessionName: String?,
    val orders: List<SessionOrder>,
    /** Web orders (sale.order) with customer + lines (v0.11.0) — the bell + Pesanan Web tab offline. */
    val webOrders: List<WebOrder> = emptyList(),
    /** Epoch millis when the data was loaded from the server. */
    val cachedAt: Long
)

object DataCache {

    fun encode(data: CachedShopData): String {
        val productsArray = JSONArray()
        for (shop in data.products) {
            val variantsArray = JSONArray()
            for (variant in shop.variants) {
                variantsArray.put(JSONObject().apply {
                    put("id", variant.product.id)
                    put("name", variant.product.name)
                    put("price", variant.product.price)
                    put("tax_ids", JSONArray(variant.product.taxIds))
                    put("uom_id", variant.product.uomId)
                    put("variant_label", variant.product.variantLabel)
                    put("ptav_ids", JSONArray(variant.ptavIds))
                    if (variant.barcode != null) put("barcode", variant.barcode)
                    if (variant.defaultCode != null) put("default_code", variant.defaultCode)
                    // null qty = unknown: JSONObject.put(key, null)
                    // would store JSONObject.NULL, so only write it
                    // when known; the decoder treats a missing key
                    // as unknown.
                    if (variant.qtyAvailable != null) put("qty_available", variant.qtyAvailable)
                })
            }
            val ptavsArray = JSONArray()
            for (ptav in shop.ptavs) {
                ptavsArray.put(JSONObject().apply {
                    put("ptav_id", ptav.ptavId)
                    put("attribute_id", ptav.attributeId)
                    put("attribute_name", ptav.attributeName)
                    put("value_id", ptav.valueId)
                    put("value_name", ptav.valueName)
                })
            }
            productsArray.put(JSONObject().apply {
                put("template_id", shop.templateId)
                put("name", shop.name)
                put("category_ids", JSONArray(shop.categoryIds))
                put("variants", variantsArray)
                put("ptavs", ptavsArray)
                put("search_text", shop.searchText)
            })
        }
        val categoriesArray = JSONArray()
        for (category in data.categories) {
            categoriesArray.put(JSONObject().apply {
                put("id", category.id)
                put("name", category.name)
                if (category.parentId != null) put("parent_id", category.parentId)
            })
        }
        val methodsArray = JSONArray()
        for (method in data.methods) {
            methodsArray.put(JSONObject().apply {
                put("id", method.id)
                put("name", method.name)
                put("is_cash", method.isCash)
            })
        }
        val ordersArray = JSONArray()
        for (order in data.orders) {
            ordersArray.put(JSONObject().apply {
                put("id", order.id)
                put("ref", order.ref)
                put("date_order", order.dateOrder)
                put("total", order.total)
                put("state", order.state)
                put("partner_name", order.partnerName)
            })
        }
        // v0.11.0: web orders with customer + lines, so the bell
        // and the Pesanan Web detail work offline too.
        val webOrdersArray = JSONArray()
        for (order in data.webOrders) {
            val linesArray = JSONArray()
            for (line in order.lines) {
                linesArray.put(JSONObject().apply {
                    put("name", line.name)
                    put("qty", line.qty)
                    put("price", line.price)
                    put("subtotal", line.subtotal)
                })
            }
            webOrdersArray.put(JSONObject().apply {
                put("id", order.id)
                put("ref", order.ref)
                put("date_order", order.dateOrder)
                put("state", order.state)
                put("delivery_status", order.deliveryStatus)
                put("total", order.total)
                put("partner_id", order.partnerId)
                put("partner_name", order.partnerName)
                put("customer", JSONObject().apply {
                    put("name", order.customer.name)
                    put("phone", order.customer.phone)
                    put("email", order.customer.email)
                    put("street", order.customer.street)
                    put("street2", order.customer.street2)
                    put("city", order.customer.city)
                    put("zip", order.customer.zip)
                    put("country", order.customer.country)
                })
                put("lines", linesArray)
            })
        }
        return JSONObject().apply {
            put("products", productsArray)
            put("categories", categoriesArray)
            put("methods", methodsArray)
            put("session_id", data.sessionId)
            if (data.sessionName != null) put("session_name", data.sessionName)
            put("orders", ordersArray)
            put("web_orders", webOrdersArray)
            put("cached_at", data.cachedAt)
        }.toString()
    }

    /** Returns null for blank or corrupt stored JSON. */
    fun decode(json: String): CachedShopData? {
        if (json.isBlank()) return null
        return try {
            val obj = JSONObject(json)
            val products = ArrayList<ShopProduct>()
            val productsArray = obj.optJSONArray("products") ?: JSONArray()
            for (i in 0 until productsArray.length()) {
                val p = productsArray.getJSONObject(i)
                val categoryIds = ArrayList<Long>()
                val catArray = p.optJSONArray("category_ids") ?: JSONArray()
                for (k in 0 until catArray.length()) categoryIds.add(catArray.getLong(k))
                val variants = ArrayList<ShopVariant>()
                val variantsArray = p.optJSONArray("variants") ?: JSONArray()
                for (j in 0 until variantsArray.length()) {
                    val v = variantsArray.getJSONObject(j)
                    val taxIds = ArrayList<Long>()
                    val taxArray = v.optJSONArray("tax_ids") ?: JSONArray()
                    for (k in 0 until taxArray.length()) taxIds.add(taxArray.getLong(k))
                    val ptavIds = LinkedHashSet<Long>()
                    val ptavArray = v.optJSONArray("ptav_ids") ?: JSONArray()
                    for (k in 0 until ptavArray.length()) ptavIds.add(ptavArray.getLong(k))
                    variants.add(
                        ShopVariant(
                            product = CartProduct(
                                id = v.getLong("id"),
                                name = v.optOdooString("name"),
                                price = v.optDouble("price", 0.0),
                                taxIds = taxIds,
                                uomId = v.optLong("uom_id", 1L),
                                variantLabel = v.optOdooString("variant_label")
                            ),
                            ptavIds = ptavIds,
                            barcode = if (v.has("barcode")) v.optOdooString("barcode").ifEmpty { null } else null,
                            defaultCode = if (v.has("default_code")) v.optOdooString("default_code").ifEmpty { null } else null,
                            qtyAvailable = if (v.has("qty_available") && !v.isNull("qty_available")) {
                                v.optDouble("qty_available")
                            } else {
                                null
                            }
                        )
                    )
                }
                val ptavs = ArrayList<PtavInfo>()
                val ptavsArray = p.optJSONArray("ptavs") ?: JSONArray()
                for (j in 0 until ptavsArray.length()) {
                    val t = ptavsArray.getJSONObject(j)
                    ptavs.add(
                        PtavInfo(
                            ptavId = t.getLong("ptav_id"),
                            attributeId = t.getLong("attribute_id"),
                            attributeName = t.optOdooString("attribute_name"),
                            valueId = t.getLong("value_id"),
                            valueName = t.optOdooString("value_name")
                        )
                    )
                }
                products.add(
                    ShopProduct(
                        templateId = p.getLong("template_id"),
                        name = p.optOdooString("name"),
                        // Images are never cached (v0.10.0): they
                        // load when online; offline tiles show the
                        // initial letter instead.
                        imageBase64 = null,
                        categoryIds = categoryIds,
                        variants = variants,
                        ptavs = ptavs,
                        searchText = p.optOdooString("search_text")
                    )
                )
            }
            val categories = ArrayList<PosCategory>()
            val categoriesArray = obj.optJSONArray("categories") ?: JSONArray()
            for (i in 0 until categoriesArray.length()) {
                val c = categoriesArray.getJSONObject(i)
                categories.add(
                    PosCategory(
                        id = c.getLong("id"),
                        name = c.optOdooString("name"),
                        parentId = if (c.has("parent_id") && !c.isNull("parent_id")) {
                            c.optLong("parent_id")
                        } else {
                            null
                        }
                    )
                )
            }
            val methods = ArrayList<PaymentMethod>()
            val methodsArray = obj.optJSONArray("methods") ?: JSONArray()
            for (i in 0 until methodsArray.length()) {
                val m = methodsArray.getJSONObject(i)
                methods.add(
                    PaymentMethod(
                        id = m.getLong("id"),
                        name = m.optOdooString("name"),
                        isCash = m.optBoolean("is_cash")
                    )
                )
            }
            val orders = ArrayList<SessionOrder>()
            val ordersArray = obj.optJSONArray("orders") ?: JSONArray()
            for (i in 0 until ordersArray.length()) {
                val o = ordersArray.getJSONObject(i)
                orders.add(
                    SessionOrder(
                        id = o.getLong("id"),
                        ref = o.optOdooString("ref"),
                        dateOrder = o.optOdooString("date_order"),
                        total = o.optDouble("total", 0.0),
                        state = o.optOdooString("state"),
                        partnerName = o.optOdooString("partner_name")
                    )
                )
            }
            // v0.11.0: "web_orders" is missing in v0.10.0 caches —
            // a missing array decodes to an empty list, so old
            // caches still load.
            val webOrders = ArrayList<WebOrder>()
            val webOrdersArray = obj.optJSONArray("web_orders") ?: JSONArray()
            for (i in 0 until webOrdersArray.length()) {
                val o = webOrdersArray.getJSONObject(i)
                val customerObj = o.optJSONObject("customer")
                val lines = ArrayList<WebOrderLine>()
                val linesArray = o.optJSONArray("lines") ?: JSONArray()
                for (j in 0 until linesArray.length()) {
                    val l = linesArray.getJSONObject(j)
                    lines.add(
                        WebOrderLine(
                            name = l.optOdooString("name"),
                            qty = l.optDouble("qty", 0.0),
                            price = l.optDouble("price", 0.0),
                            subtotal = l.optDouble("subtotal", 0.0)
                        )
                    )
                }
                webOrders.add(
                    WebOrder(
                        id = o.getLong("id"),
                        ref = o.optOdooString("ref"),
                        dateOrder = o.optOdooString("date_order"),
                        state = o.optOdooString("state"),
                        deliveryStatus = o.optOdooString("delivery_status"),
                        total = o.optDouble("total", 0.0),
                        partnerId = o.optLong("partner_id", -1L),
                        partnerName = o.optOdooString("partner_name"),
                        customer = if (customerObj != null) {
                            WebCustomer(
                                name = customerObj.optOdooString("name"),
                                phone = customerObj.optOdooString("phone"),
                                email = customerObj.optOdooString("email"),
                                street = customerObj.optOdooString("street"),
                                street2 = customerObj.optOdooString("street2"),
                                city = customerObj.optOdooString("city"),
                                zip = customerObj.optOdooString("zip"),
                                country = customerObj.optOdooString("country")
                            )
                        } else {
                            WebCustomer(name = o.optOdooString("partner_name"))
                        },
                        lines = lines
                    )
                )
            }
            CachedShopData(
                products = products,
                categories = categories,
                methods = methods,
                sessionId = obj.optLong("session_id", -1L),
                sessionName = if (obj.has("session_name")) {
                    obj.optOdooString("session_name").ifEmpty { null }
                } else {
                    null
                },
                orders = orders,
                webOrders = webOrders,
                cachedAt = obj.optLong("cached_at", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    /**
     * The offline banner text (v0.10.0): "Offline — data terakhir
     * 7 Des 2026, 01:05" (WIB, Indonesian month abbreviation).
     */
    fun offlineBannerText(cachedAtMillis: Long): String {
        val format = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("in", "ID"))
        format.timeZone = TimeZone.getTimeZone("Asia/Jakarta")
        return "Offline — data terakhir ${format.format(Date(cachedAtMillis))}"
    }
}
