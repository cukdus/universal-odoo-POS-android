package id.distrosaja.pos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView

/**
 * Product grid for the cashier (Odoo web POS style): image on top,
 * name + price below.
 *
 * v0.4.1: one tile per product.template (not per variant). The price
 * is the single variant price, or a range when variants differ
 * ("Rp155.000 – Rp170.000"); a multi-variant template shows its
 * variant count ("12 varian") under the price.
 *
 * Images are Odoo image_128 (base64, at most 128 px). They are
 * decoded lazily when a tile is first shown and kept in a small
 * LruCache (8 MB — a 128 px image is ~65 KB at most), so scrolling
 * stays smooth. A product without an image shows its initial letter
 * on a grey tile instead of crashing or showing a broken image.
 */
class ProductGridAdapter(
    context: Context,
    private var items: List<ShopProduct>
) : BaseAdapter() {

    private val inflater = LayoutInflater.from(context)

    /** Decoded product images, keyed by template id. */
    private val imageCache = object : LruCache<Long, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Long, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    fun updateItems(newItems: List<ShopProduct>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun getCount(): Int = items.size

    override fun getItem(position: Int): Any = items[position]

    override fun getItemId(position: Int): Long = items[position].templateId

    private class Holder(
        val image: ImageView,
        val initial: TextView,
        val name: TextView,
        val price: TextView,
        val variants: TextView,
        val stock: TextView
    )

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: inflater.inflate(R.layout.item_product_tile, parent, false)
        val holder = (view.tag as? Holder) ?: Holder(
            view.findViewById(R.id.tile_image),
            view.findViewById(R.id.tile_initial),
            view.findViewById(R.id.tile_name),
            view.findViewById(R.id.tile_price),
            view.findViewById(R.id.tile_variants),
            view.findViewById(R.id.tile_stock)
        ).also { view.tag = it }

        val shop = items[position]
        holder.name.text = shop.name
        holder.price.text = shop.priceText
        if (shop.variants.size > 1) {
            holder.variants.text = "${shop.variants.size} varian"
            holder.variants.visibility = View.VISIBLE
        // v0.15.1: the variants register keeps its slot even when a
        // product has a single variant — INVISIBLE (never GONE),
        // so every tile measures the same height and no GridView
        // row can overlap the next.
        } else {
            holder.variants.text = ""
            holder.variants.visibility = View.INVISIBLE
        }
        // v0.10.0 (revisi 1): inventory badge — total stock of the
        // template. "Habis" (red) at 0, "Stok N" (green) above;
        // hidden when the stock is unknown (server did not return
        // qty_available, e.g. offline cache from an old load).
        // v0.15.1: INVISIBLE (never GONE), so the tile height never
        // changes and the badge is never cut off at the tile's
        // bottom edge.
        val badge = shop.stockBadgeText
        if (badge == null) {
            holder.stock.text = ""
            holder.stock.visibility = View.INVISIBLE
        } else {
            holder.stock.text = badge
            holder.stock.setBackgroundResource(
                if (shop.totalQty != null && shop.totalQty!! <= 0.0) {
                    R.drawable.stock_badge_out
                } else {
                    R.drawable.stock_badge
                }
            )
            holder.stock.visibility = View.VISIBLE
        }

        var bitmap = imageCache.get(shop.templateId)
        if (bitmap == null && !shop.imageBase64.isNullOrBlank()) {
            val bytes = ProductImage.decodeBase64(shop.imageBase64)
            if (bytes != null) {
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) imageCache.put(shop.templateId, bitmap)
            }
        }
        if (bitmap != null) {
            holder.image.setImageBitmap(bitmap)
            holder.initial.visibility = View.GONE
        } else {
            holder.image.setImageDrawable(null)
            holder.initial.text = ProductImage.initial(shop.name)
            holder.initial.visibility = View.VISIBLE
        }
        return view
    }
}
