package com.example.hygienic

import android.app.AlertDialog
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ProductAdapter(
    private var products: List<Product>
) : RecyclerView.Adapter<ProductAdapter.ProductViewHolder>() {

    // סט של מק"טים שסומנו מועדף (כוכבית)
    private var selectedSkus: Set<String> = emptySet()
    // סט של מק"טים בהזמנה (ירוק)
    private var orderedSkus: Set<String> = emptySet()
    // מפה של מק"ט לכמות
    private var quantityMap: Map<String, Int> = emptyMap()

    var onFavoriteToggle: ((Product, Boolean) -> Unit)? = null

    class ProductViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvIndex: TextView = itemView.findViewById(R.id.tvIndex)
        val tvName: TextView = itemView.findViewById(R.id.tvName)
        val tvDescription: TextView = itemView.findViewById(R.id.tvDescription)
        val ivFavorite: ImageView = itemView.findViewById(R.id.ivFavorite)
        val tvQuantityBadge: TextView = itemView.findViewById(R.id.tvQuantityBadge)
    }

    fun updateList(newList: List<Product>) {
        products = newList
        notifyDataSetChanged()
    }

    fun currentList(): List<Product> = products

    fun setSelectedSkus(newSelected: Set<String>) {
        selectedSkus = newSelected
        notifyDataSetChanged()
    }

    fun setOrderedSkus(newOrdered: Set<String>) {
        orderedSkus = newOrdered
        notifyDataSetChanged()
    }

    fun setQuantityMap(newQuantityMap: Map<String, Int>) {
        quantityMap = newQuantityMap
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ProductViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_product_row, parent, false)
        return ProductViewHolder(view)
    }

    override fun getItemCount() = products.size

    override fun onBindViewHolder(holder: ProductViewHolder, position: Int) {
        val product = products[position]
        val isOrdered = orderedSkus.contains(product.sku)
        val quantity = quantityMap[product.sku] ?: 0
        // אם הוא מוזמן - תמיד מועדף (אסור להסיר)
        val isFavorite = isOrdered || selectedSkus.contains(product.sku)

        // צבע שורה
        if (isOrdered) {
            holder.itemView.setBackgroundColor(0xFFB2FF59.toInt()) // ירוק
        } else if (position % 2 == 0) {
            holder.itemView.setBackgroundColor(0xFFE3F2FD.toInt()) // תכלת
        } else {
            holder.itemView.setBackgroundColor(0xFFFFFFFF.toInt()) // לבן
        }

        holder.tvIndex.text = (position + 1).toString()
        holder.tvName.text = product.name
        holder.tvDescription.text = product.description

        // הכוכבית: תמיד צהובה אם מוזמן, אחרת לפי selectedSkus
        holder.ivFavorite.setImageResource(
            if (isFavorite) R.drawable.ic_star else R.drawable.ic_star_border
        )
        // אם ירוק - אסור ללחוץ (אסור להסיר)
        holder.ivFavorite.isEnabled = !isOrdered
        holder.ivFavorite.alpha = if (isOrdered) 0.5f else 1.0f

        // תצוגת כמות - רק אם יש כמות גדולה מ-0
        if (quantity > 0) {
            holder.tvQuantityBadge.text = quantity.toString()
            holder.tvQuantityBadge.visibility = View.VISIBLE
        } else {
            holder.tvQuantityBadge.visibility = View.GONE
        }

        if (!isOrdered) {
            holder.ivFavorite.setOnClickListener {
                onFavoriteToggle?.invoke(product, !selectedSkus.contains(product.sku))
            }
        } else {
            holder.ivFavorite.setOnClickListener(null)
        }

        // פונקציה לפתיחת דיאלוג פרטי מוצר
        val showProductDetailsDialog = {
            val context = holder.itemView.context
            val dialogView = LayoutInflater.from(context)
                .inflate(R.layout.dialog_product_details, null)

            dialogView.findViewById<TextView>(R.id.tvDialogName).text = product.name
            dialogView.findViewById<TextView>(R.id.tvDialogSku).text = product.sku
            dialogView.findViewById<TextView>(R.id.tvDialogDescription).text = product.description
            dialogView.findViewById<TextView>(R.id.tvDialogAdditionalDescription).text = product.additionalDescription
            dialogView.findViewById<TextView>(R.id.tvDialogSupplier).text = product.supplier
            dialogView.findViewById<TextView>(R.id.tvDialogCategory).text = product.category
            dialogView.findViewById<TextView>(R.id.tvDialogUnitType).text = product.unitType

            AlertDialog.Builder(context)
                .setView(dialogView)
                .setPositiveButton("סגור", null)
                .show()
        }

        // פופ-אפ פרטי מוצר בלחיצה על שם - ללא מחירים
        holder.tvName.setOnClickListener {
            showProductDetailsDialog()
        }

        // פופ-אפ פרטי מוצר בלחיצה על תיאור - ללא מחירים
        holder.tvDescription.setOnClickListener {
            showProductDetailsDialog()
        }
    }
}