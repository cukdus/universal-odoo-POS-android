package id.distrosaja.pos

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * A small wrapping row container (v0.15.3).
 *
 * Why not Google's Flexbox library: the manual build
 * (manual-build/build.sh) has no dependency resolution and its
 * classpath is only OkHttp/okio/JSON — Flexbox is not available
 * there, and adding a library is not worth breaking the build for.
 * This ViewGroup does the one thing the variant picker needs: lay
 * children left-to-right and wrap them onto a new row when the next
 * child no longer fits, so no chip is ever cut off or squeezed
 * (owner photos, "Athena Perfume": 6 variants, portrait showed 4,
 * landscape crushed the last chip vertical).
 *
 * The row-breaking itself is pure logic in [FlowRows] (JVM-tested).
 * Children are measured with AT_MOST the full row width, so a very
 * long chip keeps its own row and wraps its text instead of
 * overflowing. Child margins are honoured. GONE children take no
 * space. Behaviour otherwise matches a plain ViewGroup: no
 * scrolling, no selection, no state.
 *
 * @param hGapPx gap between two children on the same row.
 * @param vGapPx gap between two rows.
 */
class FlowLayout @JvmOverloads constructor(
    context: Context,
    private val hGapPx: Int = 0,
    private val vGapPx: Int = 0,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    override fun generateLayoutParams(attrs: AttributeSet): LayoutParams =
        MarginLayoutParams(context, attrs)

    override fun generateDefaultLayoutParams(): LayoutParams =
        MarginLayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)

    override fun generateLayoutParams(p: LayoutParams): LayoutParams =
        MarginLayoutParams(p)

    override fun checkLayoutParams(p: LayoutParams): Boolean =
        p is MarginLayoutParams

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val maxWidth = if (widthMode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE
        else (widthSize - paddingLeft - paddingRight).coerceAtLeast(0)
        // AT_MOST: a child may take the whole row, never more — a
        // long label wraps its text instead of overflowing the row.
        val childWidthSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST)
        val childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        val widths = ArrayList<Int>(childCount)
        val heights = ArrayList<Int>(childCount)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) {
                widths.add(0)
                heights.add(0)
                continue
            }
            child.measure(childWidthSpec, childHeightSpec)
            val lp = child.layoutParams as MarginLayoutParams
            widths.add(child.measuredWidth + lp.leftMargin + lp.rightMargin)
            heights.add(child.measuredHeight + lp.topMargin + lp.bottomMargin)
        }
        val rowGroups = FlowRows.rows(widths, maxWidth, hGapPx)
        var totalHeight = paddingTop + paddingBottom
        var maxRowWidth = 0
        for ((rowIndex, row) in rowGroups.withIndex()) {
            var rowWidth = 0
            var rowHeight = 0
            for ((childIndex, childPos) in row.withIndex()) {
                if (childIndex > 0) rowWidth += hGapPx
                rowWidth += widths[childPos]
                rowHeight = maxOf(rowHeight, heights[childPos])
            }
            maxRowWidth = maxOf(maxRowWidth, rowWidth)
            totalHeight += rowHeight
            if (rowIndex > 0) totalHeight += vGapPx
        }
        val measuredWidth = when (widthMode) {
            MeasureSpec.EXACTLY -> widthSize
            MeasureSpec.AT_MOST -> (maxRowWidth + paddingLeft + paddingRight)
                .coerceAtMost(widthSize)
            else -> maxRowWidth + paddingLeft + paddingRight
        }
        val measuredHeight = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
            MeasureSpec.AT_MOST -> totalHeight.coerceAtMost(MeasureSpec.getSize(heightMeasureSpec))
            else -> totalHeight
        }
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val maxWidth = (right - left - paddingLeft - paddingRight).coerceAtLeast(0)
        val widths = ArrayList<Int>(childCount)
        val heights = ArrayList<Int>(childCount)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) {
                widths.add(0)
                heights.add(0)
                continue
            }
            val lp = child.layoutParams as MarginLayoutParams
            widths.add(child.measuredWidth + lp.leftMargin + lp.rightMargin)
            heights.add(child.measuredHeight + lp.topMargin + lp.bottomMargin)
        }
        var y = paddingTop
        val rowGroups = FlowRows.rows(widths, maxWidth, hGapPx)
        for ((rowIndex, row) in rowGroups.withIndex()) {
            var x = paddingLeft
            var rowHeight = 0
            for ((childIndex, childPos) in row.withIndex()) {
                val child = getChildAt(childPos)
                if (child.visibility != View.GONE) {
                    val lp = child.layoutParams as MarginLayoutParams
                    if (childIndex > 0) x += hGapPx
                    val childLeft = x + lp.leftMargin
                    val childTop = y + lp.topMargin
                    child.layout(
                        childLeft, childTop,
                        childLeft + child.measuredWidth,
                        childTop + child.measuredHeight
                    )
                    x += lp.leftMargin + child.measuredWidth + lp.rightMargin
                }
                rowHeight = maxOf(rowHeight, heights[childPos])
            }
            y += rowHeight
            if (rowIndex < rowGroups.size - 1) y += vGapPx
        }
    }
}
