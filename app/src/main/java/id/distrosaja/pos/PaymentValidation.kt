package id.distrosaja.pos

/**
 * Payment modal validation (v0.12.0, revisi 4): the checks the
 * "Bayar & Cetak Struk" confirm button runs before the order is
 * sent to Odoo. Pure Kotlin — covered by
 * manual-build/tests/LogicTests.kt.
 *
 * Cash needs an amount tendered that covers the total; a bank
 * payment never needs an amount (tendered = total). Returns null
 * when the payment can proceed, otherwise the Indonesian error
 * message shown inside the modal.
 */
object PaymentValidation {

    fun validate(isCash: Boolean, tendered: Double?, total: Double): String? {
        if (!isCash) return null
        if (tendered == null) return "Isi dulu uang yang diterima pembeli."
        if (tendered < total) {
            return "Uang diterima (${Money.formatRupiah(tendered)}) " +
                "kurang dari total (${Money.formatRupiah(total)})."
        }
        return null
    }
}
