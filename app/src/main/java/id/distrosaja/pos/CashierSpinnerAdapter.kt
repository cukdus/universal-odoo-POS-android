package id.distrosaja.pos

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView

/**
 * Cashier dropdown adapter (v0.14.0, Figma "Dropdown — pilih
 * kasir" + "01 — PIN Login (Dropdown Terbuka)"): the closed view
 * shows avatar + name + role; each open row shows the same plus
 * a blue check on the selected row. Rows for cashiers without a
 * PIN are dimmed and say so (they still cannot be chosen — the
 * listener in showPinLogin reverts the selection, unchanged).
 *
 * Position 0 is the "— Pilih kasir —" placeholder; real cashiers
 * start at 1 — the same indexing showPinLogin's listener already
 * uses (cashiers.getOrNull(position - 1)). Pure view code, no
 * logic: selection state lives in showPinLogin.
 */
class CashierSpinnerAdapter(
    context: Context,
    private val cashiers: List<PinCashier>,
    private val currentEmployeeId: Long
) : BaseAdapter() {

    /** Spinner position of the selected cashier (0 = placeholder). */
    var selectedPosition: Int = 0

    private val inflater = LayoutInflater.from(context)

    override fun getCount(): Int = cashiers.size + 1

    override fun getItem(position: Int): Any? =
        if (position == 0) null else cashiers[position - 1]

    override fun getItemId(position: Int): Long =
        if (position == 0) -1L else cashiers[position - 1].employeeId

    /** Role line: job title (or Manager), plus "Belum ada PIN" /
     * "Anda" markers — the same text PinLogin.cashierLabel builds
     * for the old plain-text dropdown. */
    private fun roleText(cashier: PinCashier): String {
        val base = when {
            cashier.role == "manager" -> "Manager"
            cashier.jobTitle.isNotEmpty() -> cashier.jobTitle
            else -> "Kasir"
        }
        val noPin = if (!cashier.hasPin) " — Belum ada PIN" else ""
        val you = if (cashier.employeeId == currentEmployeeId) " — Anda" else ""
        return "$base$noPin$you"
    }

    private fun initialOf(name: String): String =
        name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = inflater.inflate(R.layout.item_cashier_dropdown, parent, false)
        val avatar = view.findViewById<TextView>(R.id.cashier_avatar)
        val name = view.findViewById<TextView>(R.id.cashier_name)
        val role = view.findViewById<TextView>(R.id.cashier_role)
        if (position == 0) {
            avatar.visibility = View.GONE
            name.text = "— Pilih kasir —"
            name.setTextColor(view.context.getColor(R.color.pos_text_secondary))
            role.visibility = View.GONE
            return view
        }
        val cashier = cashiers[position - 1]
        avatar.visibility = View.VISIBLE
        avatar.text = initialOf(cashier.name)
        name.text = cashier.name
        name.setTextColor(view.context.getColor(R.color.pos_text_primary))
        role.visibility = View.VISIBLE
        role.text = roleText(cashier)
        return view
    }

    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = inflater.inflate(R.layout.item_cashier_dropdown_row, parent, false)
        val avatar = view.findViewById<TextView>(R.id.cashier_avatar)
        val name = view.findViewById<TextView>(R.id.cashier_name)
        val role = view.findViewById<TextView>(R.id.cashier_role)
        // v0.14.1: vector check icon (ic_check), not the "✓" text glyph.
        val check = view.findViewById<ImageView>(R.id.cashier_check)
        if (position == 0) {
            avatar.visibility = View.GONE
            name.text = "— Pilih kasir —"
            name.setTextColor(view.context.getColor(R.color.pos_text_secondary))
            role.visibility = View.GONE
            check.visibility = View.GONE
            return view
        }
        val cashier = cashiers[position - 1]
        avatar.visibility = View.VISIBLE
        avatar.text = initialOf(cashier.name)
        name.text = cashier.name
        name.setTextColor(view.context.getColor(R.color.pos_text_primary))
        role.visibility = View.VISIBLE
        role.text = roleText(cashier)
        check.visibility = if (position == selectedPosition) View.VISIBLE else View.GONE
        view.alpha = if (!cashier.hasPin) 0.5f else 1.0f
        return view
    }
}
