package id.distrosaja.pos

/**
 * Converts an ARGB pixel array into ESC/POS raster-image bytes
 * (GS v 0) for the receipt Logo block. Pure Kotlin — no Android
 * dependencies, covered by manual-build/tests/LogicTests.kt.
 *
 * The caller (MainActivity) decodes the company logo and scales it
 * to the design's logo width in dots first (Bitmap.createScaledBitmap
 * + getPixels); this object only thresholds the pixels to 1-bit and
 * frames the GS v 0 command, so the byte layout is unit-testable.
 *
 * Command: GS v 0 m xL xH yL yH d1..dk, m = 0 (normal), x = bytes
 * per row = ceil(width / 8), y = height in dots. A black dot is a 1
 * bit, most-significant bit first. Luminance threshold is 128.
 *
 * Transparency (v0.7.1 fix): pixels with alpha < 128 are PAPER
 * (white), not black. The company logo is a PNG with a mostly
 * transparent background — the old code ignored alpha, so every
 * transparent pixel (RGB 0,0,0) printed BLACK and the logo came
 * out as a solid black block (photo proof, v0.7.0). Only pixels
 * with alpha >= 128 AND luminance < 128 become black dots.
 * Degenerate input (empty array, width/height <= 0) returns an empty
 * array — the caller then skips the Logo block silently.
 */
object RasterImage {

    fun encode(argb: IntArray, width: Int, height: Int): ByteArray {
        if (width <= 0 || height <= 0 || argb.isEmpty()) return ByteArray(0)
        val rowBytes = (width + 7) / 8
        val data = ByteArray(rowBytes * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                if (index >= argb.size) break
                val pixel = argb[index]
                val alpha = (pixel shr 24) and 0xFF
                if (alpha < 128) continue // transparent -> paper, never black
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luminance = (r * 299 + g * 587 + b * 114) / 1000
                if (luminance < 128) {
                    val byteIndex = y * rowBytes + x / 8
                    data[byteIndex] = (data[byteIndex].toInt() or (0x80 shr (x % 8))).toByte()
                }
            }
        }
        val out = ByteArray(8 + data.size)
        out[0] = 0x1D
        out[1] = 0x76
        out[2] = 0x30
        out[3] = 0x00
        out[4] = (rowBytes and 0xFF).toByte()
        out[5] = ((rowBytes shr 8) and 0xFF).toByte()
        out[6] = (height and 0xFF).toByte()
        out[7] = ((height shr 8) and 0xFF).toByte()
        data.copyInto(out, 8)
        return out
    }
}
