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
/** The result of [BitImage.trimTransparent]: the cropped pixel array and its size. */
data class TrimmedImage(val pixels: IntArray, val width: Int, val height: Int)

object BitImage {

    /**
     * Crops away the fully transparent borders of an ARGB image:
     * the bounding box of pixels with alpha >= 128, expanded by
     * [padding] pixels on each side (clamped to the canvas).
     * A pixel counts as artwork when its alpha is >= 128 — the
     * same threshold as [isBlack] — so an opaque WHITE pixel is
     * kept, not trimmed away as "blank".
     *
     * Returns null when there is nothing visible (fully
     * transparent image, or degenerate input): the caller then
     * skips the Logo block instead of printing blank space.
     *
     * Why (v0.8.1, photo proof): the company logo is a 1920x1600
     * PNG whose artwork occupies only a band of the canvas (~85%
     * transparent). Scaling the whole canvas to 45% of the paper
     * width kept the transparent top/bottom margins, which printed
     * as a large blank gap between the logo and the store info.
     * Trimming first makes the scaled image exactly the artwork.
     */
    fun trimTransparent(argb: IntArray, width: Int, height: Int, padding: Int = 4): TrimmedImage? {
        if (width <= 0 || height <= 0 || argb.isEmpty()) return null
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                if (index >= argb.size) break
                val alpha = (argb[index] shr 24) and 0xFF
                if (alpha >= 128) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return null // nothing visible
        val pad = padding.coerceAtLeast(0)
        val left = (minX - pad).coerceAtLeast(0)
        val top = (minY - pad).coerceAtLeast(0)
        val right = (maxX + pad).coerceAtMost(width - 1)
        val bottom = (maxY + pad).coerceAtMost(height - 1)
        val outW = right - left + 1
        val outH = bottom - top + 1
        val out = IntArray(outW * outH)
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                out[y * outW + x] = argb[(top + y) * width + (left + x)]
            }
        }
        return TrimmedImage(out, outW, outH)
    }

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
