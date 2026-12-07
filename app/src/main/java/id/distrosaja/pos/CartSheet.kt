package id.distrosaja.pos

/**
 * Expandable cart window (v0.15.0) — pure Kotlin, no Android classes.
 *
 * Two different presentations of the same cart, both expandable but
 * never covering the whole screen (owner order 7 Dec 2026, reference
 * video: the blu app bottom sheet — a draggable sheet with a handle,
 * two snap states, rounded top corners, full-bleed left-right, and a
 * dimmed background behind it when expanded):
 *
 * - PORTRAIT: an in-layout bottom sheet. COLLAPSED shows only the
 *   handle + one summary row (item count + total); the product
 *   grid above stays fully visible and gains MORE ROWS, because only
 *   the thin summary bar remains at the bottom. The Pay button lives
 *   in the expanded sheet's bottom row, next to the clear-trash
 *   button (v0.15.1, owner order). EXPANDED rises to
 *   just below the fixed header (logo + session + bell + menu), which
 *   stays visible above it; the background behind the sheet dims.
 *   Dragging the handle snaps to the nearer state on release.
 * - LANDSCAPE: a floating cart icon (FAB) with a count badge; the
 *   product grid takes the FULL width, so it gains MORE COLUMNS.
 *   Tapping the icon opens the same cart panel as a floating window
 *   (not full-screen — the grid stays visible beside/behind it).
 *
 * Covered by manual-build/tests/LogicTests.kt.
 */
object CartSheet {

    /** The two snap states of the portrait sheet. */
    enum class State { COLLAPSED, EXPANDED }

    /**
     * Collapsed sheet height (dp): the handle (5dp) + the summary row
     * (36dp chevron/text — v0.15.1 moved the Pay button OUT of the
     * summary row into the bottom row with the trash, so the row is
     * no longer 48dp tall) + the sheet's 16dp top/bottom padding +
     * 8dp gap: 16 + 5 + 8 + 36 + 16 = 81, rounded up to 84dp.
     * The summary row is the only thing visible in this state.
     */
    const val COLLAPSED_HEIGHT_DP = 84

    /**
     * Gap (dp) left between the top of the screen and the top of the
     * expanded sheet — the fixed header lives in that gap, so the
     * sheet can rise "close to the top" without ever covering it.
     */
    const val EXPANDED_TOP_GAP_DP = 72

    /** Dim behind the sheet when fully expanded (0 = transparent). */
    const val DIM_ALPHA = 0.4f

    /**
     * Badge text for an item count — the same rule as the web-order
     * bell badge (v0.11.0): "" when empty (badge hidden), "99+"
     * above 99.
     */
    fun badgeText(count: Int): String = when {
        count <= 0 -> ""
        count > 99 -> "99+"
        else -> count.toString()
    }

    /**
     * Snap on drag release: the nearer of the two states. A tie goes
     * to EXPANDED (a deliberate drag upward should not fall back).
     */
    fun snapState(heightPx: Int, collapsedPx: Int, expandedPx: Int): State =
        if (heightPx * 2 >= collapsedPx + expandedPx) State.EXPANDED
        else State.COLLAPSED

    /** Collapsed sheet height in pixels. */
    fun collapsedHeightPx(density: Float): Int =
        (COLLAPSED_HEIGHT_DP * density).toInt()

    /**
     * Expanded sheet max height in pixels: the window height minus
     * the header height minus a 16dp breathing gap, so the fixed
     * header stays visible above the sheet. Never smaller than the
     * collapsed height (tiny windows still show the summary row).
     */
    fun expandedMaxHeightPx(
        windowHeightPx: Int,
        headerHeightPx: Int,
        density: Float
    ): Int = (windowHeightPx - headerHeightPx - (16 * density).toInt())
        .coerceAtLeast(collapsedHeightPx(density))

    /** Drag progress: 0.0 (collapsed) .. 1.0 (expanded), clamped. */
    fun dragProgress(heightPx: Int, collapsedPx: Int, expandedPx: Int): Float =
        if (expandedPx <= collapsedPx) 0.0f
        else ((heightPx - collapsedPx).toFloat() / (expandedPx - collapsedPx))
            .coerceIn(0.0f, 1.0f)

    /** Background dim alpha (0..DIM_ALPHA) for a drag progress. */
    fun dimAlpha(progress: Float): Float =
        progress.coerceIn(0.0f, 1.0f) * DIM_ALPHA
}

/**
 * Product grid column count for the cashier (v0.15.0).
 *
 * Portrait: fixed by form factor (2 phone, 3 tablet) — the sheet
 * overlays the grid, so collapsing the cart shows more ROWS, not
 * more columns.
 *
 * Landscape: the grid uses auto_fit with a 140dp column width (see
 * the landscape cashier layouts), so the count follows the available
 * width — computed here the same way GridView does, so the tests and
 * the report can state the exact counts: with the cart as a floating
 * icon the grid takes the full width (phone ~844dp -> 5 columns,
 * tablet ~1280dp -> 8), versus the old fixed side panel (phone
 * ~520dp -> 3, tablet ~790dp -> 5).
 */
object GridColumns {

    /** Column width (dp) of the landscape grid tiles. */
    const val LANDSCAPE_COLUMN_WIDTH_DP = 140

    /** Horizontal gap (dp) between grid tiles. */
    const val GRID_SPACING_DP = 8

    fun columns(
        isLandscape: Boolean,
        isTablet: Boolean,
        availableWidthDp: Int
    ): Int {
        if (!isLandscape) return if (isTablet) 3 else 2
        val col = LANDSCAPE_COLUMN_WIDTH_DP
        val gap = GRID_SPACING_DP
        return ((availableWidthDp + gap) / (col + gap)).coerceAtLeast(2)
    }
}
