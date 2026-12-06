package id.distrosaja.pos

/**
 * Converts an ARGB pixel array into ESC/POS bit-image bytes (ESC *)
 * for the receipt Logo block. Pure Kotlin — no Android dependencies,
 * covered by manual-build/tests/LogicTests.kt.
 *
 * Why ESC * and not GS v 0 (v0.7.2): the GS v 0 raster encoder
 * (RasterImage, v0.7.0) is byte-correct per spec, yet the owner's
 * printer prints the logo area as garbage characters instead of an
 * image (photo proof, v0.7.1) while QR (GS ( k) and text print fine
 * — this printer does not handle GS v 0. ESC * is the oldest bit
 * image command and is supported by virtually every ESC/POS thermal
 * printer.
 *
 * Format: ESC 3 24 (line spacing 24 dots) once at the start, then
 * one slice per 24 rows of the image: ESC * 33 nL nH + 3 bytes per
 * column (rows 0-7 in byte 0, 8-15 in byte 1, 16-23 in byte 2;
 * most-significant bit = top dot), then a line feed; finally ESC 2
 * restores the default line spacing. nL + nH * 256 is the column
 * count (== width). A black dot is a 1 bit. Luminance threshold is
 * 128; pixels with alpha < 128 are PAPER (white) — the company
 * logo is a PNG that is ~85% transparent.
 *
 * Degenerate input (empty array, width/height <= 0) returns an
 * empty array — the caller then skips the Logo block silently
 * rather than printing garbage.
 */
object BitImage {

    fun encode(argb: IntArray, width: Int, height: Int): ByteArray {
        if (width <= 0 || height <= 0 || argb.isEmpty()) return ByteArray(0)
        val slices = (height + 23) / 24
        val out = ArrayList<Byte>(3 + slices * (5 + width * 3 + 1) + 2)
        // ESC 3 24 — line spacing 24 dots, so slices stack seamlessly.
        out.add(0x1B)
        out.add(0x33)
        out.add(24)
        for (slice in 0 until slices) {
            // ESC * 33 nL nH — 24-dot double-density, n = columns.
            out.add(0x1B)
            out.add(0x2A)
            out.add(33)
            out.add((width and 0xFF).toByte())
            out.add(((width shr 8) and 0xFF).toByte())
            for (x in 0 until width) {
                var b0 = 0
                var b1 = 0
                var b2 = 0
                for (row in 0 until 24) {
                    val y = slice * 24 + row
                    if (y >= height) break
                    val index = y * width + x
                    if (index >= argb.size) break
                    if (isBlack(argb[index])) {
                        val bit = 0x80 shr (row % 8)
                        when (row / 8) {
                            0 -> b0 = b0 or bit
                            1 -> b1 = b1 or bit
                            else -> b2 = b2 or bit
                        }
                    }
                }
                out.add(b0.toByte())
                out.add(b1.toByte())
                out.add(b2.toByte())
            }
            out.add(0x0A) // LF — advance one slice height.
        }
        // ESC 2 — restore default line spacing.
        out.add(0x1B)
        out.add(0x32)
        return out.toByteArray()
    }

    private fun isBlack(pixel: Int): Boolean {
        val alpha = (pixel shr 24) and 0xFF
        if (alpha < 128) return false // transparent -> paper, never black
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000 < 128
    }
}
