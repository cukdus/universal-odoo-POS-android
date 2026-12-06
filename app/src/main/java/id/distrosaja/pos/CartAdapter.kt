package id.distrosaja.pos

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView

/**
 * Cart lines with explicit controls: - / qty / + buttons, a per-line
 * discount button ("Disc 0%") and a remove button. All actions go
 * through callbacks so the activity owns the cart state.
 */
class CartAdapter(
    context: Context,
    private var lines: List<CartLine>,
    private val onIncrement: (Long) -> Unit,
    private val onDecrement: (Long) -> Unit,
    private val onDiscount: (CartLine) -> Unit,
    private val onRemove: (Long) -> Unit
) : BaseAdapter() {

    private val inflater = LayoutInflater.from(context)

    fun updateLines(newLines: List<CartLine>) {
        lines = newLines
        notifyDataSetChanged()
    }

    override fun getCount(): Int = lines.size

    override fun getItem(position: Int): Any = lines[position]

    override fun getItemId(position: Int): Long = lines[position].product.id

    private class Holder(
        val name: TextView,
        val variant: TextView,
        val amount: TextView,
        val qty: TextView,
        val minus: Button,
        val plus: Button,
        val discount: Button,
        /** v0.12.0 (revisi 7): trash icon only, no text. */
        val remove: ImageButton
    )

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: inflater.inflate(R.layout.item_cart_line, parent, false)
        val holder = (view.tag as? Holder) ?: Holder(
            view.findViewById(R.id.line_name),
            view.findViewById(R.id.line_variant),
            view.findViewById(R.id.line_amount),
            view.findViewById(R.id.line_qty),
            view.findViewById(R.id.btn_minus),
            view.findViewById(R.id.btn_plus),
            view.findViewById(R.id.btn_discount),
            view.findViewById(R.id.btn_remove)
        ).also { view.tag = it }

        val line = lines[position]
        holder.name.text = line.product.name
        if (line.product.variantLabel.isNotEmpty()) {
            holder.variant.text = line.product.variantLabel
            holder.variant.visibility = View.VISIBLE
        } else {
            holder.variant.visibility = View.GONE
        }
        holder.amount.text = Money.formatRupiah(line.amount())
        holder.qty.text = Receipt.formatQty(line.qty)
        holder.discount.text = "Disc ${Receipt.formatQty(line.discount)}%"
        holder.minus.setOnClickListener { onDecrement(line.product.id) }
        holder.plus.setOnClickListener { onIncrement(line.product.id) }
        holder.discount.setOnClickListener { onDiscount(line) }
        holder.remove.setOnClickListener { onRemove(line.product.id) }
        return view
    }
}
