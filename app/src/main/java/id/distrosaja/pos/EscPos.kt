package id.distrosaja.pos

/**
 * Minimal ESC/POS byte builder for Bluetooth thermal printers.
 * Pure Kotlin — no Android dependencies, covered by
 * manual-build/tests/LogicTests.kt.
 *
 * Paper widths: 58mm = 32 characters per line, 80mm = 48.
 * Text is encoded as US-ASCII (thermal printers garble UTF-8
 * multi-byte sequences under their default code page); characters
 * outside ASCII are replaced with '?'.
 *
 * The socket handling lives in BluetoothPrinter.kt; this class only
 * builds the byte stream.
 */
class EscPos(private val width: Int) {

    private val out = ArrayList<Byte>()

    init {
        require(width > 0) { "width must be positive" }
    }

    private fun raw(vararg bytes: Int): EscPos {
        for (b in bytes) out.add(b.toByte())
        return this
    }

    private fun rawBytes(bytes: ByteArray): EscPos {
        for (b in bytes) out.add(b)
        return this
    }

    /** ESC @ — reset printer. Call first. */
    fun init(): EscPos = raw(0x1B, 0x40)

    fun alignLeft(): EscPos = raw(0x1B, 0x61, 0x00)
    fun alignCenter(): EscPos = raw(0x1B, 0x61, 0x01)
    fun alignRight(): EscPos = raw(0x1B, 0x61, 0x02)

    fun bold(on: Boolean): EscPos = raw(0x1B, 0x45, if (on) 0x01 else 0x00)

    /**
     * Appends text, word-wrapped to [width]. Lines are separated by
     * a line feed; there is no trailing newline after the last line
     * (textLine adds it). v0.7.2: the old version concatenated the
     * wrapped lines with NO line feed between them, so a footer
     * longer than the paper width printed as one line with the words
     * at the wrap point joined ("tidak dapatdikembalikan", photo
     * proof).
     */
    fun text(value: String): EscPos {
        val lines = wrap(value)
        for ((i, line) in lines.withIndex()) {
            rawBytes(line.toAsciiBytes())
            if (i < lines.size - 1) raw(0x0A)
        }
        return this
    }

    /** Appends text (wrapped) followed by a line feed. */
    fun textLine(value: String): EscPos {
        text(value)
        return raw(0x0A)
    }

    /** A line of dashes across the full width (the default separator style). */
    fun separator(): EscPos = separator("dashed")

    /**
     * Separator line in the Odoo receipt design's style: "dashed"
     * (a line of "-") or "solid" (a line of "="). Unknown styles
     * fall back to dashed.
     */
    fun separator(style: String): EscPos {
        val ch = if (style == "solid") "=" else "-"
        rawBytes(ch.repeat(width).toAsciiBytes())
        return raw(0x0A)
    }

    /** Appends pre-built bit-image bytes (ESC *, see BitImage). */
    fun rasterImage(bytes: ByteArray): EscPos = rawBytes(bytes)

    /**
     * QR code with the standard ESC/POS command GS ( k (v0.7.1).
     * The printer itself encodes the data — the app only frames it:
     * select model 2, set the module size, set error-correction
     * level M, store the data, print. [url] must be ASCII (ticket
     * URLs are). Returns this builder for chaining.
     */
    fun qrCode(url: String, moduleSize: Int): EscPos {
        val data = url.toByteArray(Charsets.US_ASCII)
        // Model 2: GS ( k 04 00 31 41 32 00
        raw(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00)
        // Module size: GS ( k 03 00 31 43 <size>
        raw(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, moduleSize.coerceIn(1, 16))
        // Error correction level M ('1'): GS ( k 03 00 31 45 31
        raw(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x31)
        // Store data: GS ( k <pL> <pH> 31 50 30 <data>
        val total = data.size + 3
        raw(0x1D, 0x28, 0x6B, total and 0xFF, (total shr 8) and 0xFF, 0x31, 0x50, 0x30)
        rawBytes(data)
        // Print: GS ( k 03 00 31 51 30
        raw(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30)
        return this
    }

    companion object {
        /**
         * Module size (dots) for a QR block of [qrSizePx] pixels.
         * A ticket URL (~96 chars) encodes as a version-6 QR at EC
         * level M: 41 modules + 8 dots of quiet zone ~= 49 dots at
         * module size 1. Clamped to 2..8 dots (2 is the smallest
         * size that still scans reliably on thermal paper).
         */
        fun qrModuleSize(qrSizePx: Int): Int = (qrSizePx / 49).coerceIn(2, 8)
    }

    /**
     * Two-column line: [left] flush left, [right] flush right, spaces
     * in between. When they do not fit on one line, [right] moves to
     * its own right-aligned line below [left].
     */
    fun pair(left: String, right: String): EscPos {
        val leftClean = left.toAscii()
        val rightClean = right.toAscii()
        if (leftClean.length + rightClean.length + 1 <= width) {
            val spaces = width - leftClean.length - rightClean.length
            rawBytes((leftClean + " ".repeat(spaces) + rightClean).toAsciiBytes())
            raw(0x0A)
        } else {
            textLine(leftClean)
            alignRight()
            textLine(rightClean)
            alignLeft()
        }
        return this
    }

    /** Blank lines. */
    fun feed(lines: Int): EscPos {
        repeat(lines.coerceAtLeast(0)) { raw(0x0A) }
        return this
    }

    /** GS V 0 — full cut. */
    fun cut(): EscPos = raw(0x1D, 0x56, 0x00)

    fun bytes(): ByteArray = out.toByteArray()

    /** Word-wraps [value] to lines of at most [width] characters. */
    fun wrap(value: String): List<String> {
        val clean = value.toAscii()
        if (clean.length <= width) return listOf(clean)
        val result = ArrayList<String>()
        var rest = clean
        while (rest.length > width) {
            var cutAt = rest.lastIndexOf(' ', width)
            if (cutAt <= 0) cutAt = width
            result.add(rest.substring(0, cutAt).trimEnd())
            rest = rest.substring(cutAt).trimStart()
        }
        if (rest.isNotEmpty()) result.add(rest)
        return result
    }

    private fun String.toAscii(): String {
        val sb = StringBuilder(length)
        for (ch in this) sb.append(if (ch.code in 32..126) ch else '?')
        return sb.toString()
    }

    private fun String.toAsciiBytes(): ByteArray = toAscii().toByteArray(Charsets.US_ASCII)
}

/**
 * Pacing for Bluetooth thermal-printer jobs (v0.7.1, pure logic).
 *
 * Root cause of the v0.7.0 "reprint prints a page of 'a's": the
 * printer job was written in one go and the socket closed 300 ms
 * later. A raster receipt is ~8 KB; cheap Bluetooth printers
 * accept data much slower than that, so the tail of the job was
 * lost mid-raster-command (GS v 0 declares 7 KB of image data) and
 * the printer then consumed the following text bytes as image
 * data — dot garbage in a diagonal shear. The fix: send the job
 * in 1 KB chunks with a small gap so the printer's buffer can
 * drain, then wait proportional to the job size before closing.
 */
object PrintPacing {
    const val CHUNK_SIZE = 1024
    const val CHUNK_GAP_MS = 100L

    /** Number of chunks needed for [byteCount] bytes (0 for empty). */
    fun chunkCount(byteCount: Int, chunkSize: Int = CHUNK_SIZE): Int =
        if (byteCount <= 0) 0 else (byteCount + chunkSize - 1) / chunkSize

    /**
     * Milliseconds to wait after the last byte before closing the
     * socket: 500 ms base + 1 ms per 8 bytes, capped at 3000 ms.
     * ~1.5 s for an 8 KB raster receipt.
     */
    fun drainWaitMs(byteCount: Int): Long =
        (500L + byteCount / 8).coerceIn(500L, 3000L)
}
