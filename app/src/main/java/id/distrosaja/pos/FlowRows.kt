package id.distrosaja.pos

/**
 * Pure row-breaking logic for [FlowLayout] (v0.15.3).
 *
 * The variant picker used to lay its chips in one horizontal
 * LinearLayout row: in portrait the row ran off the right edge (only
 * 4 of 6 "Athena Perfume" variants visible), in landscape the last
 * chip was squeezed so narrow its text wrapped vertically
 * ("Britne y Fanta sy —"). The fix wraps chips onto multiple rows.
 * The breaking rule itself needs no Android classes, so it lives
 * here and is covered by JVM tests (LogicTests.kt); FlowLayout only
 * measures children and applies the rows.
 *
 * @param widths measured width of each child, in order (margins
 *   already included by the caller when they matter).
 * @param maxWidth usable width of one row.
 * @param hGap gap between two chips on the same row.
 * @return row assignment as lists of child indices, in order. A
 *   child wider than [maxWidth] still gets its own whole row — it
 *   is never squeezed or split.
 */
object FlowRows {
    fun rows(widths: List<Int>, maxWidth: Int, hGap: Int): List<List<Int>> {
        if (widths.isEmpty()) return emptyList()
        val out = mutableListOf<List<Int>>()
        var row = mutableListOf<Int>()
        var rowWidth = 0
        for ((index, width) in widths.withIndex()) {
            val needed = if (row.isEmpty()) width else rowWidth + hGap + width
            if (row.isNotEmpty() && needed > maxWidth) {
                out.add(row)
                row = mutableListOf(index)
                rowWidth = width
            } else {
                row.add(index)
                rowWidth = needed
            }
        }
        if (row.isNotEmpty()) out.add(row)
        return out
    }
}
