package id.distrosaja.pos

import org.json.JSONObject

/**
 * The app's OWN receipt design (v0.8.0) — what the printed
 * receipt looks like, as configured in Settings > "Desain Struk".
 *
 * Rationale (owner decision, 6 Dec 2026): v0.7.0-v0.7.2 rendered
 * the receipt from Odoo's pos.receipt.design ("Standard 80 mm"),
 * which comes from the third-party Receipt Designer module. An
 * Odoo owner WITHOUT that module would get a broken receipt
 * (design never loads). The app now owns its design, so it works
 * with plain Odoo POS; the data (store name, address, contact)
 * still comes from Odoo (res.company), and the header/footer
 * texts are seeded once from pos.config receipt_header /
 * receipt_footer — after that they belong to the app.
 *
 * Defaults match the v0.7.2 output for Distro SaJa: logo on,
 * store info on, address + phone on, email/website OFF (the Odoo
 * designer never printed them), cashier/customer/QR/"Terima
 * kasih" on, header/footer empty until seeded.
 *
 * Pure Kotlin + org.json — no Android dependencies, covered by
 * manual-build/tests/LogicTests.kt. Stored as one JSON string
 * in Prefs (see receiptDesignSettings).
 */
data class ReceiptDesignSettings(
    val showLogo: Boolean = true,
    val showStoreInfo: Boolean = true,
    val showAddress: Boolean = true,
    val showPhone: Boolean = true,
    val showEmail: Boolean = false,
    val showWebsite: Boolean = false,
    /** App-owned header text (seeded once from pos.config receipt_header). */
    val headerText: String = "",
    /** App-owned footer text (seeded once from pos.config receipt_footer). */
    val footerText: String = "",
    val showCashier: Boolean = true,
    val showCustomer: Boolean = true,
    val showQr: Boolean = true,
    val showThanks: Boolean = true
) {
    companion object {
        /** Defaults, optionally seeded with the Odoo header/footer texts. */
        fun defaults(headerText: String = "", footerText: String = ""): ReceiptDesignSettings =
            ReceiptDesignSettings(headerText = headerText, footerText = footerText)

        /** Serialises the settings to JSON for Prefs. */
        fun toJson(settings: ReceiptDesignSettings): JSONObject =
            JSONObject().apply {
                put("showLogo", settings.showLogo)
                put("showStoreInfo", settings.showStoreInfo)
                put("showAddress", settings.showAddress)
                put("showPhone", settings.showPhone)
                put("showEmail", settings.showEmail)
                put("showWebsite", settings.showWebsite)
                put("headerText", settings.headerText)
                put("footerText", settings.footerText)
                put("showCashier", settings.showCashier)
                put("showCustomer", settings.showCustomer)
                put("showQr", settings.showQr)
                put("showThanks", settings.showThanks)
            }

        /**
         * Parses settings JSON. Blank or corrupt JSON returns the
         * defaults; a partial JSON keeps the defaults for the keys
         * it does not mention (so an old or hand-edited JSON never
         * breaks the receipt).
         */
        fun fromJson(json: String): ReceiptDesignSettings {
            if (json.isBlank()) return defaults()
            return try {
                val obj = JSONObject(json)
                val base = defaults()
                ReceiptDesignSettings(
                    showLogo = obj.optBoolean("showLogo", base.showLogo),
                    showStoreInfo = obj.optBoolean("showStoreInfo", base.showStoreInfo),
                    showAddress = obj.optBoolean("showAddress", base.showAddress),
                    showPhone = obj.optBoolean("showPhone", base.showPhone),
                    showEmail = obj.optBoolean("showEmail", base.showEmail),
                    showWebsite = obj.optBoolean("showWebsite", base.showWebsite),
                    headerText = obj.optOdooString("headerText", base.headerText),
                    footerText = obj.optOdooString("footerText", base.footerText),
                    showCashier = obj.optBoolean("showCashier", base.showCashier),
                    showCustomer = obj.optBoolean("showCustomer", base.showCustomer),
                    showQr = obj.optBoolean("showQr", base.showQr),
                    showThanks = obj.optBoolean("showThanks", base.showThanks)
                )
            } catch (_: Exception) {
                defaults()
            }
        }
    }
}
