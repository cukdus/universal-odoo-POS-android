package id.distrosaja.pos

/**
 * The cashier hamburger menu (v0.10.0, revisi 2 + 3): one ☰ menu in
 * the cashier header holding every action that used to be a button
 * on the screen — Pesanan, Tutup Sesi and Muat Ulang (the old header
 * row), plus Absensi, Pendapatan Hari Ini, Settings and Ganti Kasir
 * (the old bottom nav / cart panel buttons). The cart panel keeps
 * only Bayar and Bersihkan Keranjang; reprint moved to the Pesanan
 * page (one "Cetak Ulang" per order row).
 *
 * Pure Kotlin — covered by manual-build/tests/LogicTests.kt. The
 * [id] is stable for the PopupMenu click handler in MainActivity.
 */
data class CashierMenuItem(val id: String, val label: String)

object CashierMenu {
    val items: List<CashierMenuItem> = listOf(
        CashierMenuItem("orders", "Pesanan"),
        CashierMenuItem("close_session", "Tutup Sesi"),
        CashierMenuItem("reload", "Muat Ulang"),
        CashierMenuItem("attendance", "Absensi"),
        CashierMenuItem("dashboard", "Pendapatan Hari Ini"),
        CashierMenuItem("settings", "Settings"),
        CashierMenuItem("switch_cashier", "Ganti Kasir")
    )
}
