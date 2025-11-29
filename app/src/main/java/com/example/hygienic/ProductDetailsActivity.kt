package com.example.hygienic

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class ProductDetailsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_product_details)

        // קבל את הנתונים שהועברו
        val sku = intent.getStringExtra("sku") ?: ""
        val name = intent.getStringExtra("name") ?: ""
        val description = intent.getStringExtra("description") ?: ""

        findViewById<TextView>(R.id.tvSku).text = "מק\"ט: $sku"
        findViewById<TextView>(R.id.tvName).text = "שם מוצר: $name"
        findViewById<TextView>(R.id.tvDescription).text = "תיאור: $description"

        // הוסף כאן עוד שדות שתרצה להציג (ללא מחירים)
    }
}