package com.example.hygienic

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.FileOutputStream

// מודל עוטף: מוצר + כמות
data class SelectedProductWithQuantity(
    val product: Product,
    val quantity: Int
)

class SelectedProductsActivity : AppCompatActivity() {

    private lateinit var adapter: SelectedProductsAdapter
    private var selectedProducts = mutableListOf<SelectedProductWithQuantity>()
    private var clientId: Int = -1
    private var clientName: String = ""
    private lateinit var dbManager: DatabaseManager

    // 🔥 מספר הוואצאפ של היגייניק
    private val HYGIENIC_WHATSAPP_NUMBER = "972586008000" // פורמט בינלאומי ללא + או -

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_selected_products)

        clientId = intent.getIntExtra("clientId", -1)
        if (clientId == -1) {
            finish()
            return
        }

        dbManager = DatabaseManager(this)
        // שליפת שם הלקוח מה־DB
        val client = dbManager.getAllClients().firstOrNull { it.id == clientId }
        clientName = client?.name ?: "לא ידוע"

        val recyclerView = findViewById<RecyclerView>(R.id.selectedProductsRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)

        // טעינת מוצרים עם כמות
        loadSelectedProducts()
        adapter = SelectedProductsAdapter(selectedProducts)
        recyclerView.adapter = adapter

        // בדיקה אם יש מוצרים נבחרים - אם לא, הצג הודעה וסגור
        if (selectedProducts.isEmpty()) {
            Toast.makeText(this, "לא נבחרו מוצרים להזמנה", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // סוויפט שמאלה: הסרה עם אישור
        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.adapterPosition
                val selected = selectedProducts[position]

                AlertDialog.Builder(this@SelectedProductsActivity)
                    .setTitle("הסרת מוצר")
                    .setMessage("האם להסיר את \"${selected.product.name}\" מרשימת המוצרים להזמנה?")
                    .setPositiveButton("הסר") { _, _ ->
                        dbManager.removeProductFromClient(clientId, selected.product.sku)
                        selectedProducts.removeAt(position)
                        adapter.notifyDataSetChanged()

                        // אם נשארו ללא מוצרים - סגור את המסך
                        if (selectedProducts.isEmpty()) {
                            finish()
                        }
                    }
                    .setNegativeButton("בטל") { _, _ ->
                        adapter.notifyDataSetChanged()
                    }
                    .setCancelable(false)
                    .show()
            }
        })
        itemTouchHelper.attachToRecyclerView(recyclerView)

        // 🔥 כפתור שליחה עם טקסט מעודכן
        val btnExportPdf = findViewById<Button>(R.id.btnExportPdf)
        btnExportPdf.text = "📱 שלח הזמנה בוואצאפ"
        btnExportPdf.setOnClickListener {
            // הצג דיאלוג אישור לשליחת הזמנה
            AlertDialog.Builder(this)
                .setTitle("שליחת הזמנה להיגייניק")
                .setMessage("ההזמנה תישלח ישירות להיגייניק בוואצאפ.\n\nלאחר השליחה רשימת המוצרים שבחרת תתאפס.\n\nהאם להמשיך?")
                .setPositiveButton("שלח הזמנה") { _, _ ->
                    sendQuoteAndClear()
                }
                .setNegativeButton("ביטול", null)
                .show()
        }
    }

    private fun sendQuoteAndClear() {
        // יצירת הזמנה במסד הנתונים
        val quoteId = dbManager.createQuoteFromSelectedProducts(clientId)

        if (quoteId != -1L) {
            // יצירת PDF
            buildPdfTable(selectedProducts)
            val scrollView = findViewById<android.widget.ScrollView>(R.id.pdfScrollView)
            scrollView.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    scrollView.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    savePdfAndSendToWhatsApp()
                    scrollView.visibility = View.GONE

                    // איפוס המוצרים הנבחרים
                    dbManager.clearSelectedProductsForClient(clientId)

                    // הודעת הצלחה וסגירת המסך
                    Toast.makeText(this@SelectedProductsActivity, "ההזמנה נשמרה בהיסטוריה", Toast.LENGTH_LONG).show()
                    finish()
                }
            })
            scrollView.visibility = View.VISIBLE
        } else {
            Toast.makeText(this, "שגיאה ביצירת ההזמנה", Toast.LENGTH_SHORT).show()
        }
    }

    // 🔥 פונקציה מעודכנת לשמירת PDF ושליחה ישירה לוואצאפ
    private fun savePdfAndSendToWhatsApp() {
        val scrollView = findViewById<android.widget.ScrollView>(R.id.pdfScrollView)
        val childView = scrollView.getChildAt(0)

        // ודא שה־View כבר מודד, ואם לא — תבצע מדידה ו־layout
        var width = childView.width
        var height = childView.height
        if (width == 0 || height == 0) {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(scrollView.width, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            childView.measure(widthSpec, heightSpec)
            childView.layout(0, 0, childView.measuredWidth, childView.measuredHeight)
            width = childView.measuredWidth
            height = childView.measuredHeight
        }

        if (width == 0 || height == 0) {
            // להודיע על תקלה
            Toast.makeText(this, "לא הצלחנו לצלם את הטבלה. נסה שוב.", Toast.LENGTH_LONG).show()
            return
        }

        // יצירת bitmap מהטבלה כולה
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        childView.draw(canvas)

        // ייצור PDF מדויק בגודל הביטמאפ
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(width, height, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        page.canvas.drawBitmap(bitmap, 0f, 0f, null)
        pdfDocument.finishPage(page)

        // שמירת הקובץ
        val fileName = "order_${clientName}_${System.currentTimeMillis()}.pdf"
        val downloadsFolder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!downloadsFolder.exists()) downloadsFolder.mkdirs()
        val file = File(downloadsFolder, fileName)
        pdfDocument.writeTo(FileOutputStream(file))
        pdfDocument.close()

        // 🔥 שליחה ישירה לוואצאפ של היגייניק
        sendDirectlyToHygienicWhatsApp(file)
    }

    // 🔥 פונקציה חדשה לשליחה ישירה לוואצאפ של היגייניק
    private fun sendDirectlyToHygienicWhatsApp(file: File) {
        try {
            android.util.Log.d("WhatsApp", "=== התחלת תהליך שליחה לוואצאפ ===")
            android.util.Log.d("WhatsApp", "קובץ PDF: ${file.absolutePath}")
            android.util.Log.d("WhatsApp", "גודל קובץ: ${file.length()} bytes")

            val uri = FileProvider.getUriForFile(
                this,
                "${applicationContext.packageName}.provider",
                file
            )

            // 🔥 גישה חדשה: שימוש ב-Intent מיוחד של WhatsApp לשליחה ישירה
            val sendIntent = Intent("android.intent.action.SEND")
            sendIntent.type = "application/pdf"
            sendIntent.putExtra(Intent.EXTRA_STREAM, uri)
            sendIntent.putExtra("jid", "972586008000@s.whatsapp.net") // JID של היגייניק
            sendIntent.putExtra(Intent.EXTRA_TEXT, "הזמנה חדשה מ-$clientName")
            sendIntent.setPackage("com.whatsapp") // 🔥 דווקא WhatsApp רגיל, לא Business
            sendIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            sendIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            // בדיקה אם WhatsApp רגיל מותקן
            val whatsappInstalled = packageManager.getLaunchIntentForPackage("com.whatsapp") != null

            if (whatsappInstalled) {
                android.util.Log.d("WhatsApp", "WhatsApp רגיל מותקן, מנסה לשלוח...")

                try {
                    // 🔥 ניסיון 1: שליחה ישירה עם מספר
                    startActivity(sendIntent)
                    android.util.Log.d("WhatsApp", "✅ נשלח ל-WhatsApp")

                } catch (e: Exception) {
                    android.util.Log.e("WhatsApp", "לא הצליח לשלוח ישירות, מנסה דרך אחרת...")

                    // 🔥 ניסיון 2: דרך API של WhatsApp
                    val whatsappIntent = Intent(Intent.ACTION_VIEW)
                    whatsappIntent.data = Uri.parse("https://api.whatsapp.com/send?phone=972586008000")
                    whatsappIntent.setPackage("com.whatsapp")

                    startActivity(whatsappIntent)

                    // המתן קצת ואז שלח את הקובץ
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        val shareIntent = Intent(Intent.ACTION_SEND)
                        shareIntent.type = "application/pdf"
                        shareIntent.putExtra(Intent.EXTRA_STREAM, uri)
                        shareIntent.setPackage("com.whatsapp")
                        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                        try {
                            startActivity(shareIntent)
                            Toast.makeText(this, "📎 הקובץ מוכן לשליחה - לחץ על כפתור השליחה", Toast.LENGTH_LONG).show()
                        } catch (ex: Exception) {
                            android.util.Log.e("WhatsApp", "שגיאה בשליחת קובץ: ${ex.message}")
                        }
                    }, 2000)
                }

            } else {
                android.util.Log.e("WhatsApp", "WhatsApp רגיל לא מותקן")

                // נסה WhatsApp Business
                val whatsappBusinessInstalled = packageManager.getLaunchIntentForPackage("com.whatsapp.w4b") != null

                if (whatsappBusinessInstalled) {
                    android.util.Log.d("WhatsApp", "רק WhatsApp Business מותקן")

                    AlertDialog.Builder(this)
                        .setTitle("WhatsApp רגיל לא מותקן")
                        .setMessage("נמצא רק WhatsApp Business במכשיר.\n\nכדי לשלוח להיגייניק יש צורך ב-WhatsApp הרגיל.")
                        .setPositiveButton("התקן WhatsApp") { _, _ ->
                            val intent = Intent(Intent.ACTION_VIEW)
                            intent.data = Uri.parse("market://details?id=com.whatsapp")
                            startActivity(intent)
                        }
                        .setNegativeButton("המשך עם Business") { _, _ ->
                            // שלח ל-WhatsApp Business
                            sendIntent.setPackage("com.whatsapp.w4b")
                            startActivity(sendIntent)
                        }
                        .show()
                } else {
                    // אין WhatsApp בכלל
                    AlertDialog.Builder(this)
                        .setTitle("WhatsApp לא מותקן")
                        .setMessage("כדי לשלוח את ההזמנה להיגייניק, יש להתקין את WhatsApp.")
                        .setPositiveButton("התקן WhatsApp") { _, _ ->
                            val intent = Intent(Intent.ACTION_VIEW)
                            intent.data = Uri.parse("market://details?id=com.whatsapp")
                            startActivity(intent)
                        }
                        .setNegativeButton("ביטול", null)
                        .show()
                }
            }

        } catch (e: Exception) {
            android.util.Log.e("WhatsApp", "❌ שגיאה כללית: ${e.message}")
            e.printStackTrace()

            // במקרה של כשלון מוחלט
            AlertDialog.Builder(this)
                .setTitle("שגיאה בשליחה")
                .setMessage("לא הצלחנו לשלוח את ההזמנה.\n\nהקובץ נשמר בתיקיית ההורדות.")
                .setPositiveButton("אישור") { _, _ ->
                    Toast.makeText(this, "📁 הקובץ זמין בתיקיית Downloads", Toast.LENGTH_LONG).show()
                }
                .show()
        }
    }

    // טוען את כל המוצרים עם הכמות מה־DB
    private fun loadSelectedProducts() {
        val clientProducts = dbManager.getProductsForClient(clientId) // List<ClientProduct>
        selectedProducts.clear()
        selectedProducts.addAll(
            clientProducts
                .filter { it.quantity > 0 } // סינון לפי כמות
                .mapNotNull { cp ->
                    dbManager.getProductBySku(cp.sku)?.let { product ->
                        SelectedProductWithQuantity(product, cp.quantity)
                    }
                }
        )
    }

    private fun buildPdfTable(selectedProducts: List<SelectedProductWithQuantity>) {
        val pdfLinearLayout = findViewById<LinearLayout>(R.id.pdfLinearLayout)
        pdfLinearLayout.removeAllViews()

        // כותרת עם שם הלקוח ותאריך
        val titleLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(Color.parseColor("#F5F5F5"))
        }

        val titleText = TextView(this).apply {
            text = "הזמנה ללקוח: $clientName"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK)
            gravity = android.view.Gravity.CENTER
        }

        val dateText = TextView(this).apply {
            text = "תאריך: ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}"
            textSize = 14f
            setTextColor(Color.GRAY)
            gravity = android.view.Gravity.CENTER
        }

        titleLayout.addView(titleText)
        titleLayout.addView(dateText)
        pdfLinearLayout.addView(titleLayout)

        // === שורת כותרות ===
        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#E0E0E0"))
            setPadding(8, 8, 8, 8)
        }
        val headers = listOf("מס׳", "מקט", "שם מוצר", "תיאור", "כמות")
        val weights = listOf(0.8f, 1.2f, 2.5f, 2f, 1f)
        headers.forEachIndexed { i, title ->
            val tv = TextView(this).apply {
                text = title
                setTextColor(Color.BLACK)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = android.view.Gravity.CENTER
            }
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weights[i])
            tv.layoutParams = lp
            headerLayout.addView(tv)
        }
        pdfLinearLayout.addView(headerLayout)

        // === שורות מוצרים ===
        selectedProducts.forEachIndexed { idx, selected ->
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(8, 8, 8, 8)
                if (idx % 2 == 1) setBackgroundColor(Color.parseColor("#F2F4FB"))
            }
            val values = listOf(
                (idx + 1).toString(),
                selected.product.sku,
                selected.product.name,
                selected.product.description,
                selected.quantity.toString()
            )
            values.forEachIndexed { i, value ->
                val tv = TextView(this).apply {
                    text = value
                    setTextColor(Color.BLACK)
                    textSize = 14f
                    gravity = android.view.Gravity.CENTER
                    setLineSpacing(0f, 1.1f)
                    setPadding(2, 0, 2, 0)
                    if (i == 2 || i == 3) { // שם מוצר ותיאור
                        maxLines = 3
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                }
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weights[i])
                tv.layoutParams = lp
                rowLayout.addView(tv)
            }
            pdfLinearLayout.addView(rowLayout)
        }

        // שורת סיכום (ללא מחיר)
        val summaryLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#E8F5E8"))
            setPadding(8, 12, 8, 12)
        }

        val totalText = TextView(this).apply {
            text = "סה\"כ פריטים: ${selectedProducts.sumOf { it.quantity }}"
            setTextColor(Color.BLACK)
            setTypeface(typeface, Typeface.BOLD)
            textSize = 18f
            gravity = android.view.Gravity.CENTER
        }
        summaryLayout.addView(totalText)
        pdfLinearLayout.addView(summaryLayout)
    }
}