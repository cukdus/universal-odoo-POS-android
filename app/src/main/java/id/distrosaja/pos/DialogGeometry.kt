package id.distrosaja.pos

/**
 * Dialog window geometry (v0.15.1) — pure Kotlin, no Android classes.
 *
 * The owner tested v0.15.0 on her tablet and found the "Pembayaran"
 * modal too narrow in BOTH orientations (it wrapped to its content,
 * ~290dp on a 1280px tablet) and the landscape cart window floating
 * with a gap under the header. Both dialogs now get explicit sizes:
 *
 * - Payment modal: 90% of the screen width, capped at 560dp, the
 *   same rule in portrait and landscape — one consistent design.
 * - Landscape cart panel: 90% capped at 480dp wide, and FULL height
 *   below the fixed header (no gap with the header, extends to the
 *   bottom of the screen).
 *
 * Covered by manual-build/tests/LogicTests.kt.
 */
object DialogGeometry {

    /** Payment modal max width (dp). */
    const val PAYMENT_MAX_WIDTH_DP = 560

    /** Landscape cart panel max width (dp). */
    const val CART_PANEL_MAX_WIDTH_DP = 480

    /** Payment modal width in pixels: 90% of the screen, capped. */
    fun paymentWidthPx(screenWidthPx: Int, density: Float): Int =
        (screenWidthPx * 0.9f).toInt()
            .coerceAtMost((PAYMENT_MAX_WIDTH_DP * density).toInt())

    /** Landscape cart panel width in pixels: 90% of the screen, capped. */
    fun cartPanelWidthPx(screenWidthPx: Int, density: Float): Int =
        (screenWidthPx * 0.9f).toInt()
            .coerceAtMost((CART_PANEL_MAX_WIDTH_DP * density).toInt())

    /**
     * Landscape cart panel height in pixels: the full screen height
     * below the fixed header, so its top edge sits flush directly
     * under the header with no gap. Never negative.
     */
    fun cartPanelHeightPx(screenHeightPx: Int, headerHeightPx: Int): Int =
        (screenHeightPx - headerHeightPx).coerceAtLeast(0)
}
