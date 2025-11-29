package com.example.hygienic

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class QuoteHistoryAdapter(
    private val quotes: List<Quote>,
    private val onQuoteClick: (Quote) -> Unit
) : RecyclerView.Adapter<QuoteHistoryAdapter.QuoteViewHolder>() {

    class QuoteViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvQuoteNumber: TextView = view.findViewById(R.id.tvQuoteNumber)
        val tvQuoteDate: TextView = view.findViewById(R.id.tvQuoteDate)
        val tvQuoteAmount: TextView = view.findViewById(R.id.tvQuoteAmount)
        val tvQuoteStatus: TextView = view.findViewById(R.id.tvQuoteStatus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QuoteViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_quote_history, parent, false)
        return QuoteViewHolder(view)
    }

    override fun getItemCount() = quotes.size

    override fun onBindViewHolder(holder: QuoteViewHolder, position: Int) {
        val quote = quotes[position]

        holder.tvQuoteNumber.text = "הזמנה #${quote.id}"

        // עיצוב התאריך
        val sentDate = quote.sentDate ?: quote.creationDate
        val formattedDate = try {
            val inputFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
            val outputFormat = java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault())
            val date = inputFormat.parse(sentDate)
            outputFormat.format(date!!)
        } catch (e: Exception) {
            sentDate
        }
        holder.tvQuoteDate.text = formattedDate

        // הסתרת הסכום - השדה קיים ב-XML אבל מוסתר
        holder.tvQuoteAmount.visibility = View.GONE

        // עיצוב הסטטוס
        when (quote.status) {
            "sent" -> {
                holder.tvQuoteStatus.text = "נשלח"
                holder.tvQuoteStatus.setTextColor(Color.parseColor("#4CAF50"))
            }
            "draft" -> {
                holder.tvQuoteStatus.text = "טיוטה"
                holder.tvQuoteStatus.setTextColor(Color.parseColor("#FF9800"))
            }
            "accepted" -> {
                holder.tvQuoteStatus.text = "אושר"
                holder.tvQuoteStatus.setTextColor(Color.parseColor("#2196F3"))
            }
            "rejected" -> {
                holder.tvQuoteStatus.text = "נדחה"
                holder.tvQuoteStatus.setTextColor(Color.parseColor("#F44336"))
            }
            else -> {
                holder.tvQuoteStatus.text = quote.status
                holder.tvQuoteStatus.setTextColor(Color.GRAY)
            }
        }

        // רקע אלטרנטיבי
        holder.itemView.setBackgroundColor(
            if (position % 2 == 0) 0xFFE3F2FD.toInt() else Color.WHITE
        )

        // לחיצה על ההצעה
        holder.itemView.setOnClickListener {
            // אנימציה קלה
            holder.itemView.alpha = 0.7f
            holder.itemView.animate().alpha(1.0f).setDuration(150).start()
            onQuoteClick(quote)
        }
    }
}