package com.example.hygienic

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView

class SelectedProductsAdapter(
    private val items: List<SelectedProductWithQuantity>
) : RecyclerView.Adapter<SelectedProductsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvRowIndex: TextView = view.findViewById(R.id.tvRowIndex)
        val tvSku: TextView = view.findViewById(R.id.tvSelectedProductSku)
        val tvName: TextView = view.findViewById(R.id.tvSelectedProductName)
        val tvDescription: TextView = view.findViewById(R.id.tvSelectedProductDescription)
        val tvQuantity: TextView = view.findViewById(R.id.tvSelectedProductQuantity)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_selected_product, parent, false)
        return ViewHolder(v)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.tvRowIndex.text = (position + 1).toString()
        holder.tvSku.text = item.product.sku
        holder.tvName.text = item.product.name
        holder.tvDescription.text = item.product.description
        holder.tvQuantity.text = item.quantity.toString()

        // רקע אלטרנטיבי
        holder.itemView.setBackgroundColor(
            if (position % 2 == 0) 0xFFE3F2FD.toInt() else Color.WHITE
        )

        // פונקציה לפתיחת דיאלוג פרטי מוצר
        val showProductDetailsDialog = {
            val context = holder.itemView.context
            val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_product_details, null)

            dialogView.findViewById<TextView>(R.id.tvDialogName).text = item.product.name
            dialogView.findViewById<TextView>(R.id.tvDialogSku).text = item.product.sku
            dialogView.findViewById<TextView>(R.id.tvDialogDescription).text = item.product.description
            dialogView.findViewById<TextView>(R.id.tvDialogAdditionalDescription).text = item.product.additionalDescription
            dialogView.findViewById<TextView>(R.id.tvDialogSupplier).text = item.product.supplier
            dialogView.findViewById<TextView>(R.id.tvDialogCategory).text = item.product.category
            dialogView.findViewById<TextView>(R.id.tvDialogUnitType).text = item.product.unitType

            AlertDialog.Builder(context)
                .setView(dialogView)
                .setPositiveButton("סגור", null)
                .show()
        }

        // --- לחיצה על שם מוצר: פותח פופ-אפ עם פרטי מוצר ---
        holder.tvName.setOnClickListener {
            showProductDetailsDialog()
        }

        // --- לחיצה על תיאור: פותח פופ-אפ עם פרטי מוצר ---
        holder.tvDescription.setOnClickListener {
            showProductDetailsDialog()
        }
    }
}