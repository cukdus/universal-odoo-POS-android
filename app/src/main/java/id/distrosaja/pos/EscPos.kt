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

    /** Appends text, word-wrapped to [width]. No trailing newline. */
    fun text(value: String): EscPos {
        for (line in wrap(value)) rawBytes(line.toAsciiBytes())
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

    /** Appends pre-built raster-image bytes (GS v 0, see RasterImage). */
    fun rasterImage(bytes: ByteArray): EscPos = rawBytes(bytes)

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
