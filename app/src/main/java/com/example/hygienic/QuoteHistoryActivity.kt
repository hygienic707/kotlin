package com.example.hygienic

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class QuoteHistoryActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: QuoteHistoryAdapter
    private lateinit var dbManager: DatabaseManager
    private var clientId: Int = -1
    private var clientName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quote_history)

        clientId = intent.getIntExtra("clientId", -1)
        if (clientId == -1) {
            Toast.makeText(this, "שגיאה: לא נבחר לקוח!", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        dbManager = DatabaseManager(this)

        // שליפת שם הלקוח
        val client = dbManager.getAllClients().firstOrNull { it.id == clientId }
        clientName = client?.name ?: "לא ידוע"

        // עדכון כותרת
        title = "היסטוריית הזמנות - $clientName"

        recyclerView = findViewById(R.id.quoteHistoryRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        loadQuoteHistory()
    }

    private fun loadQuoteHistory() {
        val quotes = dbManager.getQuotesForClient(clientId)

        if (quotes.isEmpty()) {
            Toast.makeText(this, "אין היסטוריית הזמנות ללקוח זה", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        adapter = QuoteHistoryAdapter(quotes) { quote ->
            showQuoteDetails(quote)
        }
        recyclerView.adapter = adapter
    }

    private fun showQuoteDetails(quote: Quote) {
        val quoteItems = dbManager.getQuoteItems(quote.id)

        if (quoteItems.isEmpty()) {
            Toast.makeText(this, "לא נמצאו פריטים בהזמנה זו", Toast.LENGTH_SHORT).show()
            return
        }

        // בניית טקסט עם פרטי ההצעה - ללא מחירים
        val detailsText = StringBuilder()
        detailsText.append("הזמנה #${quote.id}\n")
        detailsText.append("תאריך יצירה: ${quote.creationDate}\n")
        if (quote.sentDate != null) {
            detailsText.append("תאריך שליחה: ${quote.sentDate}\n")
        }
        detailsText.append("סטטוס: ${getStatusInHebrew(quote.status)}\n\n")
        detailsText.append("מוצרים בהזמנה:\n\n")

        var itemNumber = 1
        for (item in quoteItems) {
            val product = dbManager.getProductBySku(item.sku)
            val productName = product?.name ?: "מוצר לא זמין"
            val productDescription = product?.description ?: ""

            detailsText.append("${itemNumber}. $productName\n")
            detailsText.append("   מק\"ט: ${item.sku}\n")
            if (productDescription.isNotEmpty()) {
                detailsText.append("   תיאור: $productDescription\n")
            }
            detailsText.append("   כמות: ${item.quantity}\n\n")
            itemNumber++
        }

        AlertDialog.Builder(this)
            .setTitle("📋 פרטי הזמנה")
            .setMessage(detailsText.toString())
            .setPositiveButton("✅ סגור", null)
            .setNeutralButton("🔄 רענן רשימה") { _, _ ->
                loadQuoteHistory()
            }
            .show()
    }

    private fun getStatusInHebrew(status: String): String {
        return when (status) {
            "sent" -> "נשלח"
            "draft" -> "טיוטה"
            "accepted" -> "אושר"
            "rejected" -> "נדחה"
            else -> status
        }
    }
}