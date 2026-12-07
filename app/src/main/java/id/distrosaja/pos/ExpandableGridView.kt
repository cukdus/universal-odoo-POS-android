package id.distrosaja.pos

import android.content.Context
import android.util.AttributeSet
import android.view.View.MeasureSpec
import android.widget.GridView

/**
 * A GridView that measures its FULL content height instead of
 * scrolling internally (v0.14.1).
 *
 * The cashier puts this inside a ScrollView so the header stays
 * fixed above it while the search box, category chips and the
 * whole product grid scroll together as one page. A plain GridView
 * inside a ScrollView would keep its fixed height and scroll its
 * own content, so the search and chips would never move — that is
 * exactly what the owner reported.
 *
 * Standard ExpandableHeightGridView pattern: measure with a huge
 * AT_MOST height spec, so GridView lays out (and measures) every
 * row itself — tile heights come from GridView's own measurement,
 * no estimation in app code. Trade-off: every row is laid out at
 * once (no view recycling for off-screen rows), which is fine for
 * a POS catalog of tens of simple tiles.
 */
class ExpandableGridView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : GridView(context, attrs, defStyleAttr) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val expandedHeightSpec = MeasureSpec.makeMeasureSpec(
            Int.MAX_VALUE shr 2, MeasureSpec.AT_MOST
        )
        super.onMeasure(widthMeasureSpec, expandedHeightSpec)
    }
}
