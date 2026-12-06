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

    /** Decoded product images, keyed by product id. */
    private val imageCache = object : LruCache<Long, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Long, bitmap: Bitmap): Int = bitmap.byteCount / 1024
    }

    fun updateItems(newItems: List<ShopProduct>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun getCount(): Int = items.size

    override fun getItem(position: Int): Any = items[position]

    override fun getItemId(position: Int): Long = items[position].product.id

    private class Holder(val image: ImageView, val initial: TextView, val name: TextView, val price: TextView)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: inflater.inflate(R.layout.item_product_tile, parent, false)
        val holder = (view.tag as? Holder) ?: Holder(
            view.findViewById(R.id.tile_image),
            view.findViewById(R.id.tile_initial),
            view.findViewById(R.id.tile_name),
            view.findViewById(R.id.tile_price)
        ).also { view.tag = it }

        val shop = items[position]
        holder.name.text = shop.product.name
        holder.price.text = Money.formatRupiah(shop.product.price)

        var bitmap = imageCache.get(shop.product.id)
        if (bitmap == null && !shop.imageBase64.isNullOrBlank()) {
            val bytes = ProductImage.decodeBase64(shop.imageBase64)
            if (bytes != null) {
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bitmap != null) imageCache.put(shop.product.id, bitmap)
            }
        }
        if (bitmap != null) {
            holder.image.setImageBitmap(bitmap)
            holder.initial.visibility = View.GONE
        } else {
            holder.image.setImageDrawable(null)
            holder.initial.text = ProductImage.initial(shop.product.name)
            holder.initial.visibility = View.VISIBLE
        }
        return view
    }
}
