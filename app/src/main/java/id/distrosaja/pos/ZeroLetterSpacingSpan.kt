package id.distrosaja.pos

import android.text.TextPaint
import android.text.style.MetricAffectingSpan

/**
 * Cancels letter spacing for the spanned range (v0.15.1).
 *
 * The PIN field uses letterSpacing 0.35 so the masked dots render
 * like Figma's "• • • •" — but the hint ("Masukkan PIN") inherits
 * that spacing and renders as "M a s u k k a n P I N". Applying
 * this span to the hint text resets the spacing to 0 for the hint
 * only; the dots keep their spacing.
 *
 * There is no framework LetterSpacingSpan — TextPaint.letterSpacing
 * (API 21+, minSdk here is 26) is the supported path.
 */
class ZeroLetterSpacingSpan : MetricAffectingSpan() {
    override fun updateDrawState(textPaint: TextPaint) {
        textPaint.letterSpacing = 0f
    }

    override fun updateMeasureState(textPaint: TextPaint) {
        textPaint.letterSpacing = 0f
    }
}
