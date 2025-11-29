package com.example.hygienic

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.NumberPicker
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class ProductsTableActivity : AppCompatActivity() {
    private lateinit var adapter: ProductAdapter
    private lateinit var allProducts: List<Product>
    private var clientProducts: List<Product> = emptyList()
    private var showingAll: Boolean = true

    // לזכור clientId מה־Intent
    private var clientId: Int? = null

    // מצב מנהל - חדש
    private var isAdminMode = false
    private var setupFavorites = false

    // מצבים לזיכרון כיוון מיון (כל עמודה) - 🔥 ברירת מחדל לסדר עולה
    private var sortByIndexAsc = true
    private var sortByNameAsc = false  // false כי נרצה שהלחיצה הראשונה תיתן סדר עולה
    private var sortByDescriptionAsc = false  // false כי נרצה שהלחיצה הראשונה תיתן סדר עולה

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_products_table)

        // קבל פרמטרים מה־Intent
        clientId = intent.getIntExtra("clientId", -1).takeIf { it != -1 }
        isAdminMode = intent.getBooleanExtra("isAdminMode", false)
        setupFavorites = intent.getBooleanExtra("setupFavorites", false)

        if (clientId == null) {
            Toast.makeText(this, "שגיאה: לא נבחר לקוח!", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val dbManager = DatabaseManager(this)

        // אם זה מצב הגדרת מועדפים - הצג הודעה
        if (isAdminMode && setupFavorites) {
            val client = dbManager.getAllClients().find { it.id == clientId }
            title = "🌟 הגדרת מועדפים - ${client?.name ?: "לקוח לא ידוע"}"
            Toast.makeText(this, "🌟 לחץ על הכוכביות להוספת/הסרת מועדפים", Toast.LENGTH_LONG).show()
        }

        allProducts = getAllProducts(dbManager)

        // מוצרים המשויכים ללקוח
        clientProducts = dbManager.getProductsForClient(clientId!!).mapNotNull { cp ->
            dbManager.getProductBySku(cp.sku)
        }

        // מועדפים (selected) והזמנות (ordered)
        val selectedSkus = dbManager.getFavoriteSkusForClient(clientId!!)
        val orderedSkus = dbManager.getOrderedSkusForClient(clientId!!)

        // מפת כמויות
        val quantityMap = dbManager.getProductsForClient(clientId!!).associate { it.sku to it.quantity }

        // 🔥 קביעת ברירת מחדל חכמה: אם יש מועדפים - הצג אותם, אחרת הצג הכל
        val totalFavorites = selectedSkus.size + orderedSkus.size
        showingAll = totalFavorites == 0 // אם אין מועדפים כלל, הצג את כל המוצרים

        adapter = ProductAdapter(if (showingAll) allProducts else clientProducts).apply {
            setSelectedSkus(selectedSkus)
            setOrderedSkus(orderedSkus)
            setQuantityMap(quantityMap)
        }

        adapter.onFavoriteToggle = { product, isNowSelected ->
            if (clientId != null) {
                if (isAdminMode && setupFavorites) {
                    // מצב מנהל - רק מועדפים עם quantity=0
                    if (isNowSelected) {
                        // הוסף כמועדף עם quantity=0
                        val db = dbManager.writableDatabase
                        val cursor = db.query(
                            DatabaseManager.TABLE_CLIENT_SELECTED_PRODUCTS,
                            null,
                            "${DatabaseManager.COLUMN_CLIENT_PRODUCT_CLIENT_ID}=? AND ${DatabaseManager.COLUMN_CLIENT_PRODUCT_SKU}=?",
                            arrayOf(clientId.toString(), product.sku),
                            null, null, null
                        )

                        if (cursor.moveToFirst()) {
                            // קיים - עדכן ל-quantity=0 ו-favorite=1
                            val id = cursor.getInt(cursor.getColumnIndexOrThrow(DatabaseManager.COLUMN_CLIENT_PRODUCT_ID))
                            val values = android.content.ContentValues().apply {
                                put(DatabaseManager.COLUMN_CLIENT_PRODUCT_QUANTITY, 0) // וודא quantity=0
                                put(DatabaseManager.COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1)
                            }
                            db.update(DatabaseManager.TABLE_CLIENT_SELECTED_PRODUCTS, values,
                                "${DatabaseManager.COLUMN_CLIENT_PRODUCT_ID}=?", arrayOf(id.toString()))
                        } else {
                            // לא קיים - הוסף חדש עם quantity=0
                            val values = android.content.ContentValues().apply {
                                put(DatabaseManager.COLUMN_CLIENT_PRODUCT_CLIENT_ID, clientId)
                                put(DatabaseManager.COLUMN_CLIENT_PRODUCT_SKU, product.sku)
                                put(DatabaseManager.COLUMN_CLIENT_PRODUCT_QUANTITY, 0) // quantity=0 בלבד
                                put(DatabaseManager.COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1)
                            }
                            db.insert(DatabaseManager.TABLE_CLIENT_SELECTED_PRODUCTS, null, values)
                        }
                        cursor.close()
                        db.close()
                    } else {
                        // הסר מועדף - מחק רק אם quantity=0
                        dbManager.removeProductFromClient(clientId!!, product.sku)
                    }
                } else {
                    // מצב רגיל - הקוד הקיים
                    val currentClientProduct = dbManager.getProductsForClient(clientId!!).find { it.sku == product.sku }
                    if (isNowSelected) {
                        if (currentClientProduct == null) {
                            dbManager.setProductFavorite(clientId!!, product.sku, true)
                        }
                    } else {
                        if (currentClientProduct != null && currentClientProduct.quantity == 0) {
                            dbManager.removeProductFromClient(clientId!!, product.sku)
                        }
                    }
                }
                refreshAdapterData(dbManager)
            }
        }

        val recyclerView = findViewById<RecyclerView>(R.id.productsRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        // --- כפתור סינון מוצרים ---
        val btnToggleProducts = findViewById<Button>(R.id.btnShowClientProducts) // משתמשים בכפתור אחד
        val btnShowOrder = findViewById<Button>(R.id.btnShowAllProducts) // הכפתור השני יהפוך ל"צפה בהזמנה"

        // שינוי הכפתור השני ל"צפה בהזמנה"
        btnShowOrder.text = "🛒 צפה בהזמנה"
        btnShowOrder.setOnClickListener {
            // עבור למסך ההזמנה
            if (clientId != null) {
                val intent = android.content.Intent(this, SelectedProductsActivity::class.java)
                intent.putExtra("clientId", clientId)
                startActivity(intent)
            }
        }

        // עדכון הכפתור המתחלף לפי המצב הנוכחי
        updateToggleButton(btnToggleProducts)

        btnToggleProducts.setOnClickListener {
            // החלף בין המצבים
            showingAll = !showingAll

            // עדכן את הרשימה
            adapter.updateList(if (showingAll) allProducts else clientProducts)

            // עדכן את מראה הכפתור
            updateToggleButton(btnToggleProducts)
        }

        // סווייפ ימינה/שמאלה: רק במצב רגיל (לא במצב הגדרת מועדפים)
        if (!isAdminMode || !setupFavorites) {
            val itemTouchHelperCallback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT or ItemTouchHelper.LEFT) {
                override fun onMove(
                    recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder,
                    target: RecyclerView.ViewHolder
                ): Boolean = false

                override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                    val position = viewHolder.adapterPosition
                    val product = adapter.currentList()[position]
                    if (clientId == null) return

                    if (direction == ItemTouchHelper.RIGHT) {
                        // פותח דיאלוג בחירת כמות
                        val dialogView = layoutInflater.inflate(R.layout.dialog_quantity_picker, null)
                        val numberPicker = dialogView.findViewById<NumberPicker>(R.id.numberPicker)
                        numberPicker.minValue = 1
                        numberPicker.maxValue = 70

                        androidx.appcompat.app.AlertDialog.Builder(this@ProductsTableActivity)
                            .setTitle("בחר כמות להזמנה")
                            .setView(dialogView)
                            .setPositiveButton("אישור") { _, _ ->
                                val qty = numberPicker.value
                                dbManager.updateProductQuantityForClient(clientId!!, product.sku, qty)
                                // רענון מלא
                                refreshAdapterData(dbManager)
                                clientProducts = dbManager.getProductsForClient(clientId!!).mapNotNull { cp ->
                                    dbManager.getProductBySku(cp.sku)
                                }
                            }
                            .setNegativeButton("ביטול") { _, _ ->
                                adapter.notifyItemChanged(position)
                            }
                            .setCancelable(false)
                            .show()
                    } else if (direction == ItemTouchHelper.LEFT) {
                        // הסרה ללקוח במסד נתונים
                        dbManager.removeProductFromClient(clientId!!, product.sku)
                        // רענון מלא
                        refreshAdapterData(dbManager)
                        clientProducts = dbManager.getProductsForClient(clientId!!).mapNotNull { cp ->
                            dbManager.getProductBySku(cp.sku)
                        }
                    }
                }
            }
            ItemTouchHelper(itemTouchHelperCallback).attachToRecyclerView(recyclerView)
        }

        // חיפוש טקסטואלי
        val etSearch = findViewById<EditText>(R.id.etSearch)
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s.toString().trim()
                val filtered = if (showingAll) {
                    allProducts.filter { product ->
                        product.sku.contains(query, true) ||
                                product.name.contains(query, true) ||
                                product.description.contains(query, true) ||
                                product.category.contains(query, true) ||
                                product.supplier.contains(query, true)
                    }
                } else {
                    clientProducts.filter { product ->
                        product.sku.contains(query, true) ||
                                product.name.contains(query, true) ||
                                product.description.contains(query, true) ||
                                product.category.contains(query, true) ||
                                product.supplier.contains(query, true)
                    }
                }
                adapter.updateList(filtered)
            }
        })

        // מיון לפי כל עמודה
        findViewById<TextView>(R.id.tvHeaderIndex)?.setOnClickListener {
            sortByIndexAsc = !sortByIndexAsc
            val sorted = if (sortByIndexAsc) {
                adapter.currentList().sortedBy { allProducts.indexOf(it) }
            } else {
                adapter.currentList().sortedByDescending { allProducts.indexOf(it) }
            }
            adapter.updateList(sorted)
        }

        findViewById<TextView>(R.id.tvHeaderName)?.setOnClickListener {
            sortByNameAsc = !sortByNameAsc
            val sorted = if (sortByNameAsc) {
                adapter.currentList().sortedBy { it.name }
            } else {
                adapter.currentList().sortedByDescending { it.name }
            }
            adapter.updateList(sorted)
        }

        findViewById<TextView>(R.id.tvHeaderDescription)?.setOnClickListener {
            sortByDescriptionAsc = !sortByDescriptionAsc
            val sorted = if (sortByDescriptionAsc) {
                adapter.currentList().sortedBy { it.description }
            } else {
                adapter.currentList().sortedByDescending { it.description }
            }
            adapter.updateList(sorted)
        }
    }

    // פונקציה לעדכון מראה הכפתור המתחלף
    private fun updateToggleButton(button: Button) {
        if (showingAll) {
            // כרגע מוצגים כל המוצרים - הכפתור יציע לעבור למועדפים
            button.text = "🌟 הצג את המועדפים שלך"
            button.setBackgroundColor(getColor(android.R.color.white))
            button.setTextColor(getColor(android.R.color.holo_blue_dark))
        } else {
            // כרגע מוצגים המועדפים - הכפתור יציע לעבור לכל המוצרים
            button.text = "🔍 הצג את כל המוצרים"
            button.setBackgroundColor(getColor(android.R.color.holo_blue_dark))
            button.setTextColor(getColor(android.R.color.white))
        }
    }

    // פונקציה לרענון נתוני האדפטר
    private fun refreshAdapterData(dbManager: DatabaseManager) {
        val selectedSkusNew = dbManager.getFavoriteSkusForClient(clientId!!)
        val orderedSkusNew = dbManager.getOrderedSkusForClient(clientId!!)
        val quantityMapNew = dbManager.getProductsForClient(clientId!!).associate { it.sku to it.quantity }

        adapter.setSelectedSkus(selectedSkusNew)
        adapter.setOrderedSkus(orderedSkusNew)
        adapter.setQuantityMap(quantityMapNew)

        // עדכון רשימת clientProducts כדי שהסינון יעבוד נכון
        clientProducts = dbManager.getProductsForClient(clientId!!).mapNotNull { cp ->
            dbManager.getProductBySku(cp.sku)
        }
    }

    // פונקציה זו **מחוץ** ל־onCreate
    private fun getAllProducts(dbManager: DatabaseManager): List<Product> {
        val db = dbManager.readableDatabase
        val cursor = db.query(
            DatabaseManager.TABLE_PRODUCTS,
            null, null, null, null, null, null
        )
        val products = mutableListOf<Product>()
        with(cursor) {
            while (moveToNext()) {
                products.add(
                    Product(
                        sku = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_SKU)),
                        supplier = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_SUPPLIER)),
                        category = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_CATEGORY)),
                        name = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_NAME)),
                        description = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_DESCRIPTION)),
                        additionalDescription = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_ADDITIONAL_DESCRIPTION)) ?: "",
                        unitType = getString(getColumnIndexOrThrow(DatabaseManager.COLUMN_UNIT_TYPE)),
                        ourPrice = getDouble(getColumnIndexOrThrow(DatabaseManager.COLUMN_OUR_PRICE)),
                        clientApprovedPrice = getDouble(getColumnIndexOrThrow(DatabaseManager.COLUMN_CLIENT_APPROVED_PRICE))
                    )
                )
            }
        }
        cursor.close()
        db.close()
        return products
    }

    override fun onBackPressed() {
        if (isAdminMode && setupFavorites) {
            // במצב הגדרת מועדפים - שאל אם לסיים
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("🌟 סיום הגדרת מועדפים")
                .setMessage("האם סיימת להגדיר מועדפים עבור הלקוח?")
                .setPositiveButton("✅ כן, סיימתי") { _, _ ->
                    // 🔥 בדוק אם יש מועדפים והצע העלאה לענן
                    checkAndOfferUploadToCloud()
                }
                .setNegativeButton("❌ המשך עריכה", null)
                .show()
        } else {
            super.onBackPressed()
        }
    }

    // 🔥 פונקציה חדשה לבדיקה והצעת העלאה לענן
    private fun checkAndOfferUploadToCloud() {
        val dbManager = DatabaseManager(this)
        val favoritesCount = dbManager.getFavoritesCountForClient(clientId!!)

        if (favoritesCount > 0) {
            // יש מועדפים - הצע העלאה לענן
            val client = dbManager.getClientById(clientId!!)
            if (client != null) {
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("📤 העלאה לענן?")
                    .setMessage("הגדרת $favoritesCount מועדפים עבור ${client.name}.\n\nהאם להעלות את המועדפים לענן כדי שהלקוח יוכל להוריד אותם?")
                    .setPositiveButton("📤 כן, העלה") { _, _ ->
                        uploadFavoritesToCloud(client)
                    }
                    .setNegativeButton("⏭️ לא, צא") { _, _ ->
                        finish()
                    }
                    .setCancelable(false)
                    .show()
            } else {
                finish()
            }
        } else {
            // אין מועדפים - פשוט צא
            Toast.makeText(this, "לא הוגדרו מועדפים", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    // 🔥 פונקציה להעלאת מועדפים לענן
    private fun uploadFavoritesToCloud(client: Client) {
        val dbManager = DatabaseManager(this)
        val savedToken = dbManager.getGitHubToken()

        if (savedToken.isNullOrEmpty()) {
            Toast.makeText(this, "שגיאה: אין גישה לענן", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val progressDialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("📤 מעלה ל-GitHub...")
            .setMessage("מכין נתונים...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        dbManager.uploadClientFavoritesToGitHub(
            clientId!!,
            savedToken,
            onProgress = { message ->
                runOnUiThread {
                    progressDialog.setMessage(message)
                }
            },
            onComplete = { success, message ->
                progressDialog.dismiss()

                if (success) {
                    showUploadSuccessAndExit(client, message)
                } else {
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("❌ שגיאה בהעלאה")
                        .setMessage("לא הצלחנו להעלות ל-GitHub:\n\n$message")
                        .setPositiveButton("🔄 נסה שוב") { _, _ ->
                            uploadFavoritesToCloud(client)
                        }
                        .setNegativeButton("❌ צא בכל זאת") { _, _ ->
                            finish()
                        }
                        .show()
                }
            }
        )
    }

    // 🔥 פונקציה להצגת הצלחה ויציאה
    private fun showUploadSuccessAndExit(client: Client, message: String) {
        val dbManager = DatabaseManager(this)
        val clientSerial = dbManager.getClientSerial(client.id)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("✅ הועלה בהצלחה!")
            .setMessage("המועדפים של ${client.name} הועלו לענן!\n\n" +
                    "📱 סיריאל הלקוח: $clientSerial\n\n" +
                    "הלקוח יכול כעת להוריד את המועדפים!")
            .setPositiveButton("📋 העתק סיריאל וצא") { _, _ ->
                val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Client Serial", clientSerial)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "✅ סיריאל הועתק ללוח", Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton("✅ סיים") { _, _ ->
                finish()
            }
            .show()
    }
}