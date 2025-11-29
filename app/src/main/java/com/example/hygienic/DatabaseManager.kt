package com.example.hygienic

import com.opencsv.CSVReader
import java.io.FileReader
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import android.widget.Toast
import com.opencsv.CSVParserBuilder
import com.opencsv.CSVReaderBuilder
import kotlinx.coroutines.*
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import org.apache.poi.ss.usermodel.WorkbookFactory
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.json.JSONObject
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import kotlin.random.Random
import java.io.BufferedReader
import java.io.InputStreamReader

class DatabaseManager(private val context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_PRODUCTS (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_SKU TEXT,
                $COLUMN_SUPPLIER TEXT,
                $COLUMN_CATEGORY TEXT,
                $COLUMN_NAME TEXT,
                $COLUMN_DESCRIPTION TEXT,
                $COLUMN_ADDITIONAL_DESCRIPTION TEXT,
                $COLUMN_UNIT_TYPE TEXT,
                $COLUMN_OUR_PRICE REAL,
                $COLUMN_CLIENT_APPROVED_PRICE REAL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_CLIENTS (
                $COLUMN_CLIENT_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_CLIENT_NAME TEXT NOT NULL,
                $COLUMN_CLIENT_PHONE TEXT,
                $COLUMN_CLIENT_EMAIL TEXT,
                $COLUMN_CLIENT_SERIAL TEXT UNIQUE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
    CREATE TABLE $TABLE_CLIENT_SELECTED_PRODUCTS (
        $COLUMN_CLIENT_PRODUCT_ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $COLUMN_CLIENT_PRODUCT_CLIENT_ID INTEGER NOT NULL,
        $COLUMN_CLIENT_PRODUCT_SKU TEXT NOT NULL,
        $COLUMN_CLIENT_PRODUCT_QUANTITY INTEGER DEFAULT 1,
        $COLUMN_CLIENT_PRODUCT_IS_FAVORITE INTEGER DEFAULT 0,
        FOREIGN KEY($COLUMN_CLIENT_PRODUCT_CLIENT_ID) REFERENCES $TABLE_CLIENTS($COLUMN_CLIENT_ID)
    )
    """.trimIndent()
        )

        // טבלת הצעות מחיר
        db.execSQL(
            """
            CREATE TABLE $TABLE_QUOTES (
                $COLUMN_QUOTE_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_QUOTE_CLIENT_ID INTEGER NOT NULL,
                $COLUMN_QUOTE_CREATION_DATE TEXT NOT NULL,
                $COLUMN_QUOTE_SENT_DATE TEXT,
                $COLUMN_QUOTE_TOTAL_AMOUNT REAL DEFAULT 0,
                $COLUMN_QUOTE_STATUS TEXT DEFAULT 'draft',
                FOREIGN KEY($COLUMN_QUOTE_CLIENT_ID) REFERENCES $TABLE_CLIENTS($COLUMN_CLIENT_ID)
            )
            """.trimIndent()
        )

        // טבלת פריטי הצעת מחיר
        db.execSQL(
            """
            CREATE TABLE $TABLE_QUOTE_ITEMS (
                $COLUMN_QUOTE_ITEM_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_QUOTE_ITEM_QUOTE_ID INTEGER NOT NULL,
                $COLUMN_QUOTE_ITEM_SKU TEXT NOT NULL,
                $COLUMN_QUOTE_ITEM_QUANTITY INTEGER NOT NULL,
                $COLUMN_QUOTE_ITEM_UNIT_PRICE REAL NOT NULL,
                FOREIGN KEY($COLUMN_QUOTE_ITEM_QUOTE_ID) REFERENCES $TABLE_QUOTES($COLUMN_QUOTE_ID)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 3) {
            // הוספת עמודת תיאור נוסף לטבלה קיימת
            db.execSQL("ALTER TABLE $TABLE_PRODUCTS ADD COLUMN $COLUMN_ADDITIONAL_DESCRIPTION TEXT DEFAULT ''")
        }
        if (oldVersion < 4) {
            // הוספת עמודת סיריאל ללקוחות
            db.execSQL("ALTER TABLE $TABLE_CLIENTS ADD COLUMN $COLUMN_CLIENT_SERIAL TEXT")
        }
        if (oldVersion < 5) {
            // ניקוי עדכונים ישנים - גרסה 5 מביאה ניקוי מלא
            logToFile("Upgrade", "מעדכן למסד נתונים גרסה 5 - ניקוי הגדרות ישנות")

            // נקה SharedPreferences ישנות
            val sharedPref = context.getSharedPreferences("hygienic_prefs", Context.MODE_PRIVATE)
            sharedPref.edit().clear().apply()
        }
    }

    // === פונקציות לקוחות עם סיריאל ===

    fun insertClient(name: String, phone: String?, email: String?): Long {
        val db = this.writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_CLIENT_NAME, name)
            put(COLUMN_CLIENT_PHONE, phone)
            put(COLUMN_CLIENT_EMAIL, email)
        }
        val id = db.insert(TABLE_CLIENTS, null, values)
        db.close()
        return id
    }

    fun generateClientSerial(clientId: Int, clientName: String): String {
        val timestamp = System.currentTimeMillis()
        val random = Random.nextInt(1000, 9999)
        val base = "$clientId$clientName$timestamp$random"

        // יצירת hash קצר
        val digest = MessageDigest.getInstance("MD5")
        val hash = digest.digest(base.toByteArray())
        val hexString = hash.joinToString("") { "%02x".format(it) }

        // החזר 8 תווים ראשונים באותיות גדולות
        return "HG${hexString.take(6).uppercase()}"
    }

    fun updateClientSerial(clientId: Int, serialNumber: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_CLIENT_SERIAL, serialNumber)
        }
        db.update(TABLE_CLIENTS, values, "$COLUMN_CLIENT_ID = ?", arrayOf(clientId.toString()))
        db.close()
    }

    fun getClientBySerial(serialNumber: String): Client? {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_CLIENTS, null,
            "$COLUMN_CLIENT_SERIAL = ?", arrayOf(serialNumber),
            null, null, null
        )
        val client = if (cursor.moveToFirst()) {
            Client(
                id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_ID)),
                name = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_NAME)),
                phone = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_PHONE)),
                email = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_EMAIL))
            )
        } else null
        cursor.close()
        db.close()
        return client
    }

    fun getClientById(clientId: Int): Client? {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_CLIENTS, null,
            "$COLUMN_CLIENT_ID = ?", arrayOf(clientId.toString()),
            null, null, null
        )
        val client = if (cursor.moveToFirst()) {
            Client(
                id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_ID)),
                name = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_NAME)),
                phone = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_PHONE)),
                email = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_EMAIL))
            )
        } else null
        cursor.close()
        db.close()
        return client
    }

    fun getAllClients(): List<Client> {
        val db = this.readableDatabase
        val cursor = db.query(TABLE_CLIENTS, null, null, null, null, null, null)
        val clients = mutableListOf<Client>()
        with(cursor) {
            while (moveToNext()) {
                clients.add(
                    Client(
                        id = getInt(getColumnIndexOrThrow(COLUMN_CLIENT_ID)),
                        name = getString(getColumnIndexOrThrow(COLUMN_CLIENT_NAME)),
                        phone = getString(getColumnIndexOrThrow(COLUMN_CLIENT_PHONE)),
                        email = getString(getColumnIndexOrThrow(COLUMN_CLIENT_EMAIL))
                    )
                )
            }
        }
        cursor.close()
        db.close()
        return clients
    }

    fun getClientSerial(clientId: Int): String? {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_CLIENTS, arrayOf(COLUMN_CLIENT_SERIAL),
            "$COLUMN_CLIENT_ID = ?", arrayOf(clientId.toString()),
            null, null, null
        )
        val serial = if (cursor.moveToFirst()) {
            cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_SERIAL))
        } else null
        cursor.close()
        db.close()
        return serial
    }

    // === פונקציות מוצרים ===

    fun getAllProducts(): List<Product> {
        val db = readableDatabase
        val cursor = db.query(TABLE_PRODUCTS, null, null, null, null, null, COLUMN_NAME)
        val products = mutableListOf<Product>()

        with(cursor) {
            while (moveToNext()) {
                products.add(
                    Product(
                        sku = getString(getColumnIndexOrThrow(COLUMN_SKU)),
                        supplier = getString(getColumnIndexOrThrow(COLUMN_SUPPLIER)),
                        category = getString(getColumnIndexOrThrow(COLUMN_CATEGORY)),
                        name = getString(getColumnIndexOrThrow(COLUMN_NAME)),
                        description = getString(getColumnIndexOrThrow(COLUMN_DESCRIPTION)),
                        additionalDescription = getString(getColumnIndexOrThrow(COLUMN_ADDITIONAL_DESCRIPTION)) ?: "",
                        unitType = getString(getColumnIndexOrThrow(COLUMN_UNIT_TYPE)),
                        ourPrice = getDouble(getColumnIndexOrThrow(COLUMN_OUR_PRICE)),
                        clientApprovedPrice = getDouble(getColumnIndexOrThrow(COLUMN_CLIENT_APPROVED_PRICE))
                    )
                )
            }
        }
        cursor.close()
        db.close()
        return products
    }

    fun getProductsCount(): Int {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT COUNT(*) FROM $TABLE_PRODUCTS", null)
        val count = if (cursor.moveToFirst()) {
            cursor.getInt(0)
        } else {
            0
        }
        cursor.close()
        db.close()
        return count
    }

    // 2. סל מוצרים נבחרים ללקוח
    fun addProductToClient(clientId: Int, sku: String, quantity: Int = 1) {
        val db = this.writableDatabase
        // בדוק אם כבר קיים
        val cursor = db.query(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            null,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_SKU=?",
            arrayOf(clientId.toString(), sku),
            null, null, null
        )
        if (cursor.moveToFirst()) {
            // כבר קיים, עדכן כמות וסמן כמועדף
            val id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_ID))
            val newQuantity = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_QUANTITY)) + quantity
            val values = ContentValues().apply {
                put(COLUMN_CLIENT_PRODUCT_QUANTITY, newQuantity)
                put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1) // תמיד להפוך למועדף בהזמנה
            }
            db.update(TABLE_CLIENT_SELECTED_PRODUCTS, values, "$COLUMN_CLIENT_PRODUCT_ID=?", arrayOf(id.toString()))
        } else {
            // לא קיים, הוסף חדש – תמיד עם מועדף
            val values = ContentValues().apply {
                put(COLUMN_CLIENT_PRODUCT_CLIENT_ID, clientId)
                put(COLUMN_CLIENT_PRODUCT_SKU, sku)
                put(COLUMN_CLIENT_PRODUCT_QUANTITY, quantity)
                put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1)
            }
            db.insert(TABLE_CLIENT_SELECTED_PRODUCTS, null, values)
        }
        cursor.close()
        db.close()
    }

    fun updateProductQuantityForClient(clientId: Int, sku: String, quantity: Int) {
        val db = this.writableDatabase
        // בדוק אם כבר קיים
        val cursor = db.query(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            null,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_SKU=?",
            arrayOf(clientId.toString(), sku),
            null, null, null
        )
        if (cursor.moveToFirst()) {
            // כבר קיים, עדכן כמות לערך החדש (לא הוספה!)
            val id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_ID))
            val values = ContentValues().apply {
                put(COLUMN_CLIENT_PRODUCT_QUANTITY, quantity) // ערך חדש, לא הוספה
                put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1)
            }
            db.update(TABLE_CLIENT_SELECTED_PRODUCTS, values, "$COLUMN_CLIENT_PRODUCT_ID=?", arrayOf(id.toString()))
        } else {
            // לא קיים, הוסף חדש
            val values = ContentValues().apply {
                put(COLUMN_CLIENT_PRODUCT_CLIENT_ID, clientId)
                put(COLUMN_CLIENT_PRODUCT_SKU, sku)
                put(COLUMN_CLIENT_PRODUCT_QUANTITY, quantity)
                put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1)
            }
            db.insert(TABLE_CLIENT_SELECTED_PRODUCTS, null, values)
        }
        cursor.close()
        db.close()
    }

    fun removeProductFromClient(clientId: Int, sku: String) {
        val db = this.writableDatabase
        db.delete(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_SKU=?",
            arrayOf(clientId.toString(), sku)
        )
        db.close()
    }

    fun getProductsForClient(clientId: Int): List<ClientProduct> {
        val db = this.readableDatabase
        val cursor = db.query(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            null,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=?",
            arrayOf(clientId.toString()),
            null, null, null
        )
        val list = mutableListOf<ClientProduct>()
        with(cursor) {
            while (moveToNext()) {
                list.add(
                    ClientProduct(
                        id = getInt(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_ID)),
                        clientId = getInt(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_CLIENT_ID)),
                        sku = getString(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_SKU)),
                        quantity = getInt(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_QUANTITY)),
                        isFavorite = getInt(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_IS_FAVORITE)) == 1
                    )
                )
            }
        }
        cursor.close()
        db.close()
        return list
    }

    // Product CRUD עם תיאור נוסף
    fun insertProduct(
        sku: String,
        supplier: String,
        category: String,
        name: String,
        description: String,
        additionalDescription: String,
        unitType: String,
        ourPrice: Double,
        clientApprovedPrice: Double
    ): Long {
        val db = this.writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_SKU, sku)
            put(COLUMN_SUPPLIER, supplier)
            put(COLUMN_CATEGORY, category)
            put(COLUMN_NAME, name)
            put(COLUMN_DESCRIPTION, description)
            put(COLUMN_ADDITIONAL_DESCRIPTION, additionalDescription)
            put(COLUMN_UNIT_TYPE, unitType)
            put(COLUMN_OUR_PRICE, ourPrice)
            put(COLUMN_CLIENT_APPROVED_PRICE, clientApprovedPrice)
        }
        val newRowId = db.insert(TABLE_PRODUCTS, null, values)
        db.close()
        return newRowId
    }

    fun clearAllProducts() {
        writableDatabase.execSQL("DELETE FROM $TABLE_PRODUCTS")
    }

    fun getProductBySku(sku: String): Product? {
        val db = readableDatabase
        val cursor = db.query(
            TABLE_PRODUCTS, null,
            "$COLUMN_SKU = ?", arrayOf(sku),
            null, null, null
        )
        val product = if (cursor.moveToFirst()) {
            Product(
                sku = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SKU)),
                supplier = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_SUPPLIER)),
                category = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_CATEGORY)),
                name = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_NAME)),
                description = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_DESCRIPTION)),
                additionalDescription = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_ADDITIONAL_DESCRIPTION)) ?: "",
                unitType = cursor.getString(cursor.getColumnIndexOrThrow(COLUMN_UNIT_TYPE)),
                ourPrice = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_OUR_PRICE)),
                clientApprovedPrice = cursor.getDouble(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_APPROVED_PRICE))
            )
        } else null
        cursor.close()
        db.close()
        return product
    }

    // החזר את כל המק"טים של מועדפים (quantity == 0)
    fun getFavoriteSkusForClient(clientId: Int): Set<String> {
        val db = this.readableDatabase
        val cursor = db.query(
            TABLE_CLIENT_SELECTED_PRODUCTS, null,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_QUANTITY=0",
            arrayOf(clientId.toString()), null, null, null
        )
        val skus = mutableSetOf<String>()
        with(cursor) {
            while (moveToNext()) {
                skus.add(getString(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_SKU)))
            }
        }
        cursor.close()
        db.close()
        return skus
    }

    // החזר את כל המק"טים של מוצרים מוזמנים (quantity > 0)
    fun getOrderedSkusForClient(clientId: Int): Set<String> {
        val db = this.readableDatabase
        val cursor = db.query(
            TABLE_CLIENT_SELECTED_PRODUCTS, null,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_QUANTITY>0",
            arrayOf(clientId.toString()), null, null, null
        )
        val skus = mutableSetOf<String>()
        with(cursor) {
            while (moveToNext()) {
                skus.add(getString(getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_SKU)))
            }
        }
        cursor.close()
        db.close()
        return skus
    }

    fun setProductFavorite(clientId: Int, sku: String, isFavorite: Boolean) {
        val db = this.writableDatabase

        // בדוק אם קיים מוצר כזה כבר ללקוח
        val cursor = db.query(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            null,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_SKU=?",
            arrayOf(clientId.toString(), sku),
            null, null, null
        )

        if (cursor.moveToFirst()) {
            // עדכן את עמודת המועדף
            val id = cursor.getInt(cursor.getColumnIndexOrThrow(COLUMN_CLIENT_PRODUCT_ID))
            val values = ContentValues().apply {
                put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, if (isFavorite) 1 else 0)
            }
            db.update(TABLE_CLIENT_SELECTED_PRODUCTS, values, "$COLUMN_CLIENT_PRODUCT_ID=?", arrayOf(id.toString()))
        } else if (isFavorite) {
            // אם לא קיים ורוצים לסמן כמועדף - הוסף (עם כמות 0)
            val values = ContentValues().apply {
                put(COLUMN_CLIENT_PRODUCT_CLIENT_ID, clientId)
                put(COLUMN_CLIENT_PRODUCT_SKU, sku)
                put(COLUMN_CLIENT_PRODUCT_QUANTITY, 0)
                put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1)
            }
            db.insert(TABLE_CLIENT_SELECTED_PRODUCTS, null, values)
        }
        cursor.close()
        db.close()
    }

    // === פונקציות ענן GitHub - העלאה והורדה של מועדפים ===

    /**
     * ייצוא מועדפים ללקוח ספציפי לפורמט JSON להעלאה לענן
     */
    fun exportClientFavoritesToJson(clientId: Int): String {
        try {
            val client = getAllClients().find { it.id == clientId } ?: return ""
            val clientSerial = getClientSerial(clientId) ?: return ""

            val jsonObject = JSONObject()
            jsonObject.put("clientSerial", clientSerial)
            jsonObject.put("clientName", client.name)
            jsonObject.put("exportDate", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))

            // קבל את כל המועדפים
            val favoriteSkus = getFavoriteSkusForClient(clientId)
            val orderedSkus = getOrderedSkusForClient(clientId)
            val allFavoriteSkus = favoriteSkus + orderedSkus

            val skusArray = org.json.JSONArray()
            allFavoriteSkus.forEach { sku ->
                skusArray.put(sku)
            }

            jsonObject.put("favoriteSkus", skusArray)
            jsonObject.put("totalFavorites", allFavoriteSkus.size)

            return jsonObject.toString(2) // פורמט יפה

        } catch (e: Exception) {
            e.printStackTrace()
            return ""
        }
    }

    /**
     * העלאה אוטומטית ל-GitHub דרך API - עם רענון אוטומטי
     */
    fun uploadClientFavoritesToGitHub(
        clientId: Int,
        githubToken: String,
        onProgress: (String) -> Unit = {},
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = getAllClients().find { it.id == clientId }
                val clientSerial = getClientSerial(clientId)

                if (client == null || clientSerial == null) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "לקוח או סיריאל לא נמצאו")
                    }
                    return@launch
                }

                onProgress("מכין נתונים...")
                val jsonData = exportClientFavoritesToJson(clientId)

                if (jsonData.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "אין מועדפים לייצוא")
                    }
                    return@launch
                }

                onProgress("מעלה ל-GitHub...")
                logToFile("GitHub", "Starting upload for client: $clientSerial")

                val fileName = "client_${clientSerial}_favorites.json"
                val success = uploadToGitHub(
                    fileName = fileName,
                    content = jsonData,
                    githubToken = githubToken
                )

                if (success) {
                    // 🔥 חדש: רענון אוטומטי אחרי העלאה מוצלחת
                    onProgress("מרענן מועדפים...")
                    delay(2000) // המתן 2 שניות לוודא שהקובץ הועלה לגמרי

                    try {
                        val refreshSuccess = refreshClientFavoritesAfterUpload(clientSerial)
                        withContext(Dispatchers.Main) {
                            val message = if (refreshSuccess) {
                                "הועלה בהצלחה ל-GitHub!\nהמועדפים רוענו אוטומטית\nהלקוח יכול להשתמש בסיריאל: $clientSerial"
                            } else {
                                "הועלה בהצלחה ל-GitHub!\nהלקוח יכול להשתמש בסיריאל: $clientSerial"
                            }
                            onComplete(true, message)
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            onComplete(true, "הועלה בהצלחה ל-GitHub!\nהלקוח יכול להשתמש בסיריאל: $clientSerial")
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "שגיאה בהעלאה ל-GitHub")
                    }
                }

            } catch (e: Exception) {
                logToFile("GitHub", "Upload error: ${e.message}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה: ${e.message}")
                }
            }
        }
    }

    /**
     * רענון אוטומטי אחרי העלאה - פונקציה פרטית
     */
    private suspend fun refreshClientFavoritesAfterUpload(clientSerial: String): Boolean {
        return try {
            val githubUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${clientSerial}_favorites.json"
            val jsonData = downloadJsonFromUrl(githubUrl)

            val client = getClientBySerial(clientSerial)
            if (client != null) {
                importClientFavoritesFromJson(client.id, jsonData)
            } else {
                false
            }
        } catch (e: Exception) {
            logToFile("AutoRefresh", "Auto refresh failed: ${e.message}")
            false
        }
    }

    /**
     * רענון אוטומטי של מועדפים ללקוח הנוכחי - ללא צורך ביציאה/כניסה
     */
    fun autoRefreshCurrentClientFavorites(
        currentClientId: Int,
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val clientSerial = getClientSerial(currentClientId)
                if (clientSerial == null) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "לא נמצא סיריאל ללקוח")
                    }
                    return@launch
                }

                // נסה להוריד מועדפים מהענן ללא הודעות למשתמש
                val githubUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${clientSerial}_favorites.json"

                try {
                    val jsonData = downloadJsonFromUrl(githubUrl)
                    val success = importClientFavoritesFromJson(currentClientId, jsonData)

                    withContext(Dispatchers.Main) {
                        if (success) {
                            onComplete(true, "מועדפים עודכנו מהענן")
                        } else {
                            onComplete(false, "שגיאה בעדכון מועדפים")
                        }
                    }
                } catch (e: Exception) {
                    // אין מועדפים בענן - זה בסדר
                    withContext(Dispatchers.Main) {
                        onComplete(true, "אין מועדפים חדשים בענן")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה: ${e.message}")
                }
            }
        }
    }

    /**
     * פונקציה להעלאה ל-GitHub דרך API
     */
    private suspend fun uploadToGitHub(
        fileName: String,
        content: String,
        githubToken: String
    ): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                logToFile("GitHub", "Uploading file: $fileName")
                val url = URL("https://api.github.com/repos/hygienic707/hygienic-client-favorites/contents/clients/$fileName")
                val connection = url.openConnection() as HttpURLConnection

                connection.requestMethod = "PUT"
                connection.setRequestProperty("Authorization", "Bearer $githubToken")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/vnd.github.v3+json")
                connection.setRequestProperty("User-Agent", "HygienicApp/1.0")
                connection.doOutput = true
                connection.connectTimeout = 30000 // 30 שניות
                connection.readTimeout = 30000

                logToFile("GitHub", "Checking if file exists...")
                // בדוק אם הקובץ כבר קיים (לעדכון)
                val sha = getExistingFileSha(fileName, githubToken)
                logToFile("GitHub", "Existing SHA: ${sha ?: "null"}")

                val requestBody = JSONObject().apply {
                    put("message", "Update favorites for client $fileName")
                    put("content", android.util.Base64.encodeToString(content.toByteArray(), android.util.Base64.NO_WRAP))
                    if (sha != null) {
                        put("sha", sha) // נדרש לעדכון קובץ קיים
                    }
                }

                logToFile("GitHub", "Sending request...")
                connection.outputStream.use { os ->
                    os.write(requestBody.toString().toByteArray())
                }

                val responseCode = connection.responseCode
                val responseMessage = connection.responseMessage

                logToFile("GitHub", "Response: $responseCode - $responseMessage")

                // קרא את התגובה
                val response = if (responseCode in 200..299) {
                    connection.inputStream?.bufferedReader()?.use { it.readText() } ?: ""
                } else {
                    connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "No error details"
                }

                logToFile("GitHub", "Response body: $response")

                if (responseCode !in 200..299) {
                    logToFile("GitHub", "Upload failed with code: $responseCode")
                    logToFile("GitHub", "Error response: $response")
                }

                responseCode in 200..299

            } catch (e: Exception) {
                logToFile("GitHub", "Upload exception: ${e.message}")
                e.printStackTrace()
                false
            }
        }
    }
    /**
     * קבלת SHA של קובץ קיים (נדרש לעדכון)
     */
    private suspend fun getExistingFileSha(fileName: String, githubToken: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                val url = URL("https://api.github.com/repos/hygienic707/hygienic-client-favorites/contents/clients/$fileName")
                val connection = url.openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.setRequestProperty("Authorization", "Bearer $githubToken")
                connection.setRequestProperty("Accept", "application/vnd.github.v3+json")
                connection.setRequestProperty("User-Agent", "HygienicApp/1.0")
                connection.connectTimeout = 15000
                connection.readTimeout = 15000

                if (connection.responseCode == 200) {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    val jsonResponse = JSONObject(response)
                    val sha = jsonResponse.getString("sha")
                    logToFile("GitHub", "Found existing file SHA: $sha")
                    sha
                } else {
                    logToFile("GitHub", "File doesn't exist yet: ${connection.responseCode}")
                    null // קובץ לא קיים
                }
            } catch (e: Exception) {
                logToFile("GitHub", "Error getting file SHA: ${e.message}")
                null
            }
        }
    }

    /**
     * הורדה מ-GitHub - עדכון לנתיב הנכון
     */
    fun downloadClientFavoritesFromCloud(
        serialNumber: String,
        onProgress: (String) -> Unit = {},
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                onProgress("מחפש לקוח...")

                val client = getClientBySerial(serialNumber)
                if (client == null) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "סיריאל לא נמצא במערכת")
                    }
                    return@launch
                }

                onProgress("מוריד מ-GitHub...")

                // נתיב מתוקן - ודא שהוא תואם להעלאה
                val githubUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${serialNumber}_favorites.json"

                println("Trying to download from: $githubUrl")  // לדיבוג

                try {
                    val jsonData = downloadJsonFromUrl(githubUrl)

                    onProgress("טוען מועדפים...")

                    val success = importClientFavoritesFromJson(client.id, jsonData)

                    withContext(Dispatchers.Main) {
                        if (success) {
                            onComplete(true, "מועדפים נטענו בהצלחה!")
                        } else {
                            onComplete(false, "שגיאה בטעינת המועדפים")
                        }
                    }

                } catch (e: Exception) {
                    println("Download error: ${e.message}")
                    withContext(Dispatchers.Main) {
                        onComplete(false, "קובץ מועדפים לא נמצא ב-GitHub\n\nודא שהמנהל העלה את המועדפים שלך\n\nטעות: ${e.message}")
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה: ${e.message}")
                }
            }
        }
    }

    /**
     * הורדת JSON מ-URL
     */
    private suspend fun downloadJsonFromUrl(urlString: String): String {
        return withContext(Dispatchers.IO) {
            val url = URL(urlString)
            val connection = url.openConnection() as java.net.HttpURLConnection

            connection.setRequestProperty("User-Agent", "HygienicApp/1.0")
            connection.connect()

            if (connection.responseCode != 200) {
                throw Exception("HTTP ${connection.responseCode}: ${connection.responseMessage}")
            }

            connection.getInputStream().bufferedReader().use { it.readText() }
        }
    }

    /**
     * ייבוא מועדפים מ-JSON ללקוח ספציפי
     */
    private fun importClientFavoritesFromJson(clientId: Int, jsonData: String): Boolean {
        try {
            val jsonObject = JSONObject(jsonData)
            val skusArray = jsonObject.getJSONArray("favoriteSkus")

            // נקה מועדפים קיימים
            clearFavoritesForClient(clientId)

            // הוסף מועדפים חדשים
            for (i in 0 until skusArray.length()) {
                val sku = skusArray.getString(i)
                setProductFavorite(clientId, sku, true)
            }

            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    // פונקציות הצעות מחיר חדשות

    // יצירת הצעת מחיר חדשה ושמירת כל הפריטים שלה
    fun createQuoteFromSelectedProducts(clientId: Int): Long {
        // קבל את המוצרים הנבחרים עם כמות > 0 לפני פתיחת ה-DB
        val selectedProducts = getProductsForClient(clientId).filter { it.quantity > 0 }
        if (selectedProducts.isEmpty()) return -1

        // יצור מפה של כל המוצרים שאנחנו צריכים
        val productMap = mutableMapOf<String, Product>()
        selectedProducts.forEach { clientProduct ->
            val product = getProductBySku(clientProduct.sku)
            if (product != null) {
                productMap[clientProduct.sku] = product
            }
        }

        val db = this.writableDatabase

        // חשב סכום כולל
        var totalAmount = 0.0
        selectedProducts.forEach { clientProduct ->
            val product = productMap[clientProduct.sku]
            if (product != null) {
                totalAmount += product.clientApprovedPrice * clientProduct.quantity
            }
        }

        // יצור הצעת מחיר חדשה
        val currentDate = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val quoteValues = ContentValues().apply {
            put(COLUMN_QUOTE_CLIENT_ID, clientId)
            put(COLUMN_QUOTE_CREATION_DATE, currentDate)
            put(COLUMN_QUOTE_SENT_DATE, currentDate) // תאריך שליחה הוא כעת
            put(COLUMN_QUOTE_TOTAL_AMOUNT, totalAmount)
            put(COLUMN_QUOTE_STATUS, "sent")
        }
        val quoteId = db.insert(TABLE_QUOTES, null, quoteValues)

        // הוסף את כל הפריטים להצעת המחיר
        selectedProducts.forEach { clientProduct ->
            val product = productMap[clientProduct.sku]
            if (product != null) {
                val itemValues = ContentValues().apply {
                    put(COLUMN_QUOTE_ITEM_QUOTE_ID, quoteId)
                    put(COLUMN_QUOTE_ITEM_SKU, clientProduct.sku)
                    put(COLUMN_QUOTE_ITEM_QUANTITY, clientProduct.quantity)
                    put(COLUMN_QUOTE_ITEM_UNIT_PRICE, product.clientApprovedPrice)
                }
                db.insert(TABLE_QUOTE_ITEMS, null, itemValues)
            }
        }

        db.close()
        return quoteId
    }

    // מחיקת כל המוצרים הנבחרים ללקוח (איפוס לאחר שליחת הצעה)
    // מחיקת רק המוצרים המוזמנים (quantity > 0), שמירה על המועדפים
    fun clearSelectedProductsForClient(clientId: Int) {
        val db = this.writableDatabase

        // במקום למחוק הכל, נעדכן רק את המוצרים עם quantity > 0
        // נשנה את הכמות שלהם ל-0 ונשאיר אותם כמועדפים
        val values = ContentValues().apply {
            put(COLUMN_CLIENT_PRODUCT_QUANTITY, 0)
            put(COLUMN_CLIENT_PRODUCT_IS_FAVORITE, 1) // שמור כמועדף
        }

        db.update(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            values,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_QUANTITY>0",
            arrayOf(clientId.toString())
        )

        db.close()
    }

    fun updateClient(clientId: Int, name: String, phone: String?, email: String?) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COLUMN_CLIENT_NAME, name)
            put(COLUMN_CLIENT_PHONE, phone)
            put(COLUMN_CLIENT_EMAIL, email)
        }
        db.update(TABLE_CLIENTS, values, "$COLUMN_CLIENT_ID = ?", arrayOf(clientId.toString()))
        db.close()
    }

    fun deleteClient(clientId: Int) {
        val db = writableDatabase

        // מחק גם את כל המוצרים הנבחרים של הלקוח
        db.delete(TABLE_CLIENT_SELECTED_PRODUCTS, "$COLUMN_CLIENT_PRODUCT_CLIENT_ID = ?", arrayOf(clientId.toString()))

        // מחק גם את כל הצעות המחיר של הלקוח
        val cursor = db.query(TABLE_QUOTES, arrayOf(COLUMN_QUOTE_ID),
            "$COLUMN_QUOTE_CLIENT_ID = ?", arrayOf(clientId.toString()), null, null, null)

        while (cursor.moveToNext()) {
            val quoteId = cursor.getInt(0)
            db.delete(TABLE_QUOTE_ITEMS, "$COLUMN_QUOTE_ITEM_QUOTE_ID = ?", arrayOf(quoteId.toString()))
        }
        cursor.close()

        db.delete(TABLE_QUOTES, "$COLUMN_QUOTE_CLIENT_ID = ?", arrayOf(clientId.toString()))

        // מחק את הלקוח עצמו
        db.delete(TABLE_CLIENTS, "$COLUMN_CLIENT_ID = ?", arrayOf(clientId.toString()))
        db.close()
    }

    // קבלת היסטוריית הצעות מחיר ללקוח
    fun getQuotesForClient(clientId: Int): List<Quote> {
        val db = this.readableDatabase
        val cursor = db.query(
            TABLE_QUOTES,
            null,
            "$COLUMN_QUOTE_CLIENT_ID=?",
            arrayOf(clientId.toString()),
            null, null,
            "$COLUMN_QUOTE_CREATION_DATE DESC"
        )
        val quotes = mutableListOf<Quote>()
        with(cursor) {
            while (moveToNext()) {
                quotes.add(
                    Quote(
                        id = getInt(getColumnIndexOrThrow(COLUMN_QUOTE_ID)),
                        clientId = getInt(getColumnIndexOrThrow(COLUMN_QUOTE_CLIENT_ID)),
                        creationDate = getString(getColumnIndexOrThrow(COLUMN_QUOTE_CREATION_DATE)),
                        sentDate = getString(getColumnIndexOrThrow(COLUMN_QUOTE_SENT_DATE)),
                        status = getString(getColumnIndexOrThrow(COLUMN_QUOTE_STATUS))
                    )
                )
            }
        }
        cursor.close()
        db.close()
        return quotes
    }

    // קבלת פריטי הצעת מחיר ספציפית
    fun getQuoteItems(quoteId: Int): List<QuoteItem> {
        val db = this.readableDatabase
        val cursor = db.query(
            TABLE_QUOTE_ITEMS,
            null,
            "$COLUMN_QUOTE_ITEM_QUOTE_ID=?",
            arrayOf(quoteId.toString()),
            null, null, null
        )
        val items = mutableListOf<QuoteItem>()
        with(cursor) {
            while (moveToNext()) {
                items.add(
                    QuoteItem(
                        id = getInt(getColumnIndexOrThrow(COLUMN_QUOTE_ITEM_ID)),
                        quoteId = getInt(getColumnIndexOrThrow(COLUMN_QUOTE_ITEM_QUOTE_ID)),
                        sku = getString(getColumnIndexOrThrow(COLUMN_QUOTE_ITEM_SKU)),
                        quantity = getInt(getColumnIndexOrThrow(COLUMN_QUOTE_ITEM_QUANTITY))
                    )
                )
            }
        }
        cursor.close()
        db.close()
        return items
    }

    // ==== פונקציות חדשות להורדה מ-GitHub ====

    /**
     * בדיקה האם טבלת המוצרים ריקה
     */
    fun isProductsTableEmpty(): Boolean {
        val db = this.readableDatabase
        val cursor = db.rawQuery("SELECT COUNT(*) FROM $TABLE_PRODUCTS", null)
        val isEmpty = if (cursor.moveToFirst()) {
            cursor.getInt(0) == 0
        } else {
            true
        }
        cursor.close()
        db.close()
        return isEmpty
    }

    fun logToFile(tag: String, message: String) {
        try {
            val timestamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date())
            val logFile = File(context.filesDir, "hygienic_debug.log")
            logFile.appendText("[$timestamp][$tag] $message\n")

            // הדפס גם ל-Logcat
            Log.d("Hygienic_$tag", message)

            // שמור רק 1000 שורות אחרונות
            if (logFile.length() > 100000) { // אם הקובץ גדול מ-100KB
                val lines = logFile.readLines()
                if (lines.size > 1000) {
                    logFile.writeText(lines.takeLast(500).joinToString("\n") + "\n")
                }
            }

        } catch (e: Exception) {
            Log.e("LogError", "שגיאה בכתיבת לוג: ${e.message}")
        }
    }

    /**
     * הורדת קובץ CSV מ-GitHub וטעינה למסד הנתונים
     */
    fun downloadAndLoadProducts(
        // כתובת מתוקנת לקובץ Raw
        githubUrl: String = "https://raw.githubusercontent.com/hygienic707/hygienic-products/main/products.csv",
        onProgress: (String) -> Unit = {},
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                logToFile("Download", "🔥 התחלת ההורדה מ: $githubUrl")
                onProgress("מתחיל הורדה...")

                val tempFile = downloadFileFromUrlWithDebug(githubUrl)
                logToFile("Download", "גודל קובץ: ${tempFile.length()} בייט")

                if (tempFile.length() < 100) {
                    logToFile("Download", "קובץ קטן מדי - הורדה נכשלה")
                    withContext(Dispatchers.Main) {
                        onComplete(false, "הקובץ מהענן קטן מדי או ריק. ייתכן שההורדה נכשלה.")
                    }
                    return@launch
                }

                onProgress("טוען מוצרים מ-CSV...")
                logToFile("Download", "התחלת טעינה מקובץ CSV")

                val success = loadProductsFromCsvFile(tempFile)  // שיטה מתוקנת ל-CSV
                tempFile.delete()

                withContext(Dispatchers.Main) {
                    if (success) {
                        logToFile("Download", "הטען הצליח")
                        onComplete(true, "הקטלוג נטען בהצלחה מהענן! (CSV)")
                    } else {
                        logToFile("Download", "טעינה נכשלה")
                        onComplete(false, "שגיאה בטעינת הקטלוג (CSV)")
                    }
                }

            } catch (e: Exception) {
                logToFile("Error", "שגיאה: ${e.message}")
                logToFile("Error", "Stack trace: ${e.stackTrace.joinToString("\n")}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה בהורדה: ${e.message}")
                }
            }
        }
    }

    private suspend fun downloadFileFromUrlWithDebug(urlString: String): File {
        return withContext(Dispatchers.IO) {
            try {
                logToFile("Download", "מתחיל הורדה מ: $urlString")

                val url = URL(urlString)
                val connection = url.openConnection() as HttpURLConnection

                // הגדרות חשובות ל-Release
                connection.connectTimeout = 15000  // 15 שניות
                connection.readTimeout = 30000     // 30 שניות
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "HygienicApp/1.0 (Android)")
                connection.setRequestProperty("Accept", "text/csv,text/plain,*/*")
                connection.setRequestProperty("Cache-Control", "no-cache")

                logToFile("Download", "מתחבר לשרת...")
                connection.connect()

                val responseCode = connection.responseCode
                val responseMsg = connection.responseMessage
                val contentLength = connection.contentLength
                val contentType = connection.contentType

                logToFile("Download", "HTTP Response: $responseCode $responseMsg")
                logToFile("Download", "Content-Type: $contentType")
                logToFile("Download", "Content-Length: $contentLength")

                if (responseCode != 200) {
                    val errorStream = connection.errorStream
                    val errorMsg = if (errorStream != null) {
                        try {
                            errorStream.bufferedReader().use { it.readText() }
                        } catch (e: Exception) {
                            "לא ניתן לקרוא שגיאה"
                        }
                    } else {
                        "אין פרטי שגיאה"
                    }

                    logToFile("Error", "שגיאת HTTP: $responseCode - $errorMsg")
                    throw Exception("הורדה נכשלה: HTTP $responseCode - $responseMsg\nפרטים: $errorMsg")
                }

                val tempFile = File(context.filesDir, "products_download_${System.currentTimeMillis()}.csv")
                logToFile("Download", "שומר בקובץ: ${tempFile.absolutePath}")

                val outputStream = FileOutputStream(tempFile)
                var bytesDownloaded = 0L

                connection.inputStream.use { input ->
                    outputStream.use { output ->
                        val buffer = ByteArray(8192)
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            bytesDownloaded += bytesRead

                            if (bytesDownloaded % 10240 == 0L) { // כל 10KB
                                logToFile("Download", "הורדנו: $bytesDownloaded בייט")
                            }
                        }
                    }
                }

                logToFile("Download", "הורדה הושלמה: ${tempFile.length()} בייט")

                // בדיקה שהקובץ אכן הורד
                if (tempFile.length() == 0L) {
                    throw Exception("הקובץ שהורד ריק")
                }

                // בדיקה שהתוכן נראה כמו CSV
                val firstLine = tempFile.bufferedReader().use {
                    it.readLine() ?: ""
                }
                logToFile("Download", "שורה ראשונה: $firstLine")

                if (!firstLine.contains(",") && !firstLine.contains("קוד פריט")) {
                    logToFile("Error", "הקובץ לא נראה כמו CSV תקין")
                    throw Exception("הקובץ שהורד אינו CSV תקין")
                }

                tempFile

            } catch (e: Exception) {
                logToFile("Error", "שגיאה בהורדה: ${e.message}")
                throw e
            }
        }
    }

    /**
     * 🔥 הפונקציה המשופרת לטעינת CSV עם opencsv
     * מטפלת בתווים מיוחדים, פסיקים בתוך השדות, מרכאות וכו'
     */
    private fun loadProductsFromCsvFile(file: File): Boolean {
        return try {
            logToFile("CSV", "מתחיל טעינת CSV עם OpenCSV")

            // נקה מוצרים קיימים
            clearAllProducts()
            logToFile("CSV", "ניקה מוצרים קיימים")

            // הגדרת parser מותאם אישית
            val parser = CSVParserBuilder()
                .withSeparator(',')  // מפריד פסיק
                .withQuoteChar('"')  // תו מרכאות
                .withEscapeChar('\\') // תו escape
                .withIgnoreLeadingWhiteSpace(true)  // התעלם מרווחים מובילים
                .build()

            // יצירת CSV Reader עם הparser המותאם
            val reader = CSVReaderBuilder(FileReader(file))
                .withCSVParser(parser)
                .withSkipLines(0) // לא לדלג על שורות
                .build()

            var productsAdded = 0
            var rowNumber = 0

            // קרא את כל השורות
            var row: Array<String>?
            while (reader.readNext().also { row = it } != null) {
                rowNumber++

                // דלג על כותרת
                if (rowNumber == 1) {
                    logToFile("CSV", "כותרת: ${row?.joinToString(" | ")}")
                    continue
                }

                try {
                    // ודא שיש מספיק עמודות
                    if (row == null || row!!.size < 9) {
                        logToFile("CSV", "שורה $rowNumber: לא מספיק עמודות (${row?.size})")
                        continue
                    }

                    // חלץ נתונים עם ניקוי
                    val sku = cleanCsvField(row!![1])              // קוד פריט
                    val supplier = cleanCsvField(row!![2])         // ספק
                    val category = cleanCsvField(row!![3])         // קטגוריה
                    val name = cleanCsvField(row!![4])             // שם מוצר
                    val description = cleanCsvField(row!![5])      // תיאור
                    val unitType = cleanCsvField(row!![6])         // יחידה
                    val ourPriceStr = cleanCsvField(row!![7])      // מחיר אר-אל
                    val clientPriceStr = cleanCsvField(row!![8])   // מחיר לאחר הנחה
                    val additionalDesc = if (row!!.size > 9) cleanCsvField(row!![9]) else ""

                    // בדיקה שהשדות החשובים לא ריקים
                    if (sku.isEmpty() || name.isEmpty()) {
                        logToFile("CSV", "שורה $rowNumber: SKU או שם ריקים - מדלג")
                        continue
                    }

                    // המר מחירים עם ניקוי משופר
                    val ourPrice = parsePrice(ourPriceStr)
                    val clientPrice = parsePrice(clientPriceStr)

                    // הוסף למסד נתונים
                    insertProduct(
                        sku = sku,
                        supplier = supplier,
                        category = category,
                        name = name,
                        description = description,
                        additionalDescription = additionalDesc,
                        unitType = unitType,
                        ourPrice = ourPrice,
                        clientApprovedPrice = clientPrice
                    )

                    productsAdded++

                    if (productsAdded % 10 == 0) {
                        logToFile("CSV", "נוספו $productsAdded מוצרים")
                    }

                } catch (e: Exception) {
                    logToFile("Error", "שגיאה בשורה $rowNumber: ${e.message}")
                    // המשך לשורה הבאה
                }
            }

            reader.close()
            logToFile("CSV", "סיום טעינה: $productsAdded מוצרים נוספו מתוך ${rowNumber-1} שורות")

            productsAdded > 0

        } catch (e: Exception) {
            logToFile("Error", "שגיאה כללית בטעינת CSV: ${e.message}")
            Log.e("CSV", "שגיאה בטעינת CSV", e)
            false
        }
    }

    /**
     * פונקציה לניקוי שדה CSV מתווים בעייתיים
     */
    private fun cleanCsvField(field: String): String {
        return field
            .trim()                          // הסר רווחים מיותרים
            .replace("\"", "")               // הסר מרכאות כפולות
            .replace("'", "")                // הסר גרש בודד
            .replace("\n", " ")              // החלף שורות חדשות ברווח
            .replace("\r", " ")              // החלף carriage return ברווח
            .replace("\t", " ")              // החלף טאבים ברווח
            .replace("  ", " ")              // החלף רווחים כפולים ברווח בודד
            .trim()                          // ניקוי סופי
    }

    /**
     * פונקציה לפרסור מחיר עם ניקוי משופר
     */
    private fun parsePrice(priceStr: String): Double {
        return try {
            priceStr
                .replace("₪", "")            // הסר סימן שקל
                .replace("$", "")            // הסר סימן דולר
                .replace(",", "")            // הסר פסיקים
                .replace(" ", "")            // הסר רווחים
                .trim()
                .toDoubleOrNull() ?: 0.0
        } catch (e: Exception) {
            logToFile("Price", "לא הצליח לפרסר מחיר: $priceStr")
            0.0
        }
    }

    // ==== פונקציות מנהל - ייצוא הגדרות לקוחות ====

    /**
     * ייצוא הגדרות מועדפים של כל הלקוחות לפורמט JSON
     */
    fun exportClientDefaults(): String {
        try {
            val jsonObject = JSONObject()
            val clientsArray = org.json.JSONArray()

            val clients = getAllClients()

            clients.forEach { client ->
                val clientObject = JSONObject()
                clientObject.put("clientId", client.id)
                clientObject.put("clientName", client.name)
                clientObject.put("clientSerial", getClientSerial(client.id))

                // קבל את המועדפים (quantity = 0, is_favorite = 1)
                val favoriteSkus = getFavoriteSkusForClient(client.id)

                // הוסף גם מוצרים עם כמות (quantity > 0) כמועדפים פוטנציאליים
                val orderedSkus = getOrderedSkusForClient(client.id)

                // איחוד של שני הסטים
                val allFavoriteSkus = favoriteSkus + orderedSkus

                val skusArray = org.json.JSONArray()
                allFavoriteSkus.forEach { sku ->
                    skusArray.put(sku)
                }

                clientObject.put("favoriteSkus", skusArray)
                clientsArray.put(clientObject)
            }

            jsonObject.put("clientDefaults", clientsArray)
            jsonObject.put("exportDate", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
            jsonObject.put("totalClients", clients.size)

            return jsonObject.toString(2) // פורמט יפה עם הזחות

        } catch (e: Exception) {
            e.printStackTrace()
            return ""
        }
    }

    /**
     * ייבוא הגדרות מועדפים מ-JSON וטעינה למסד הנתונים
     */
    fun importClientDefaults(jsonData: String): Boolean {
        try {
            val jsonObject = JSONObject(jsonData)
            val clientsArray = jsonObject.getJSONArray("clientDefaults")

            for (i in 0 until clientsArray.length()) {
                val clientObject = clientsArray.getJSONObject(i)
                val clientId = clientObject.getInt("clientId")
                val skusArray = clientObject.getJSONArray("favoriteSkus")

                // בדוק אם הלקוח קיים
                val client = getAllClients().find { it.id == clientId }
                if (client != null) {
                    // נקה מועדפים קיימים (quantity = 0)
                    clearFavoritesForClient(clientId)

                    // הוסף מועדפים חדשים
                    for (j in 0 until skusArray.length()) {
                        val sku = skusArray.getString(j)
                        setProductFavorite(clientId, sku, true)
                    }
                }
            }

            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    /**
     * ניקוי מועדפים ללקוח ספציפי (רק quantity = 0)
     */
    private fun clearFavoritesForClient(clientId: Int) {
        val db = this.writableDatabase
        db.delete(
            TABLE_CLIENT_SELECTED_PRODUCTS,
            "$COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_QUANTITY=0",
            arrayOf(clientId.toString())
        )
        db.close()
    }

    fun testGitHubConnection(
        githubToken: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                logToFile("GitHub", "Testing connection...")
                val url = URL("https://api.github.com/repos/hygienic707/hygienic-client-favorites")
                val connection = url.openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.setRequestProperty("Authorization", "Bearer $githubToken")
                connection.setRequestProperty("Accept", "application/vnd.github.v3+json")
                connection.setRequestProperty("User-Agent", "HygienicApp/1.0")
                connection.connectTimeout = 10000
                connection.readTimeout = 10000

                val responseCode = connection.responseCode
                val responseMessage = connection.responseMessage

                logToFile("GitHub", "Test response: $responseCode - $responseMessage")

                withContext(Dispatchers.Main) {
                    when (responseCode) {
                        200 -> onComplete(true, "✅ חיבור תקין ל-GitHub")
                        401 -> onComplete(false, "❌ Token לא תקין או פג תוקף")
                        403 -> onComplete(false, "❌ אין הרשאות גישה לרפוזיטורי")
                        404 -> onComplete(false, "❌ הרפוזיטורי לא נמצא")
                        else -> onComplete(false, "❌ שגיאה: HTTP $responseCode")
                    }
                }

            } catch (e: Exception) {
                logToFile("GitHub", "Test error: ${e.message}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "❌ שגיאת רשת: ${e.message}")
                }
            }
        }
    }

    /**
     * העלאת פרטי לקוח חדש לענן (כולל סיריאל)
     */
    fun uploadClientInfoToCloud(
        clientId: Int,
        onProgress: (String) -> Unit = {},
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = getClientById(clientId)
                val clientSerial = getClientSerial(clientId)

                if (client == null || clientSerial == null) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "לקוח או סיריאל לא נמצאו")
                    }
                    return@launch
                }

                onProgress("מכין פרטי לקוח...")
                logToFile("CloudUpload", "Uploading client info for: ${client.name}")

                // יצירת JSON עם פרטי הלקוח
                val jsonObject = JSONObject()
                jsonObject.put("clientSerial", clientSerial)
                jsonObject.put("clientName", client.name)
                jsonObject.put("clientPhone", client.phone ?: "")
                jsonObject.put("clientEmail", client.email ?: "")
                jsonObject.put("registrationDate", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                jsonObject.put("lastUpdate", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                jsonObject.put("deviceId", android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.ANDROID_ID))

                val jsonData = jsonObject.toString(2)

                onProgress("מעלה לענן...")

                // קבל Token - עם תמיכה בטוקן קבוע
                val githubToken = getGitHubToken()

                if (githubToken.isNullOrEmpty()) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "לא נמצא GitHub Token. אנא הגדר Token בהגדרות.")
                    }
                    return@launch
                }

                val fileName = "client_${clientSerial}_info.json"
                val success = uploadToGitHub(fileName, jsonData, githubToken)

                withContext(Dispatchers.Main) {
                    if (success) {
                        onComplete(true, "פרטי הלקוח הועלו לענן בהצלחה!")
                    } else {
                        onComplete(false, "שגיאה בהעלאה לענן. בדוק את ה-Token והחיבור.")
                    }
                }

            } catch (e: Exception) {
                logToFile("CloudUpload", "Error: ${e.message}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה: ${e.message}")
                }
            }
        }
    }

    /**
     * הורדת רשימת כל הלקוחות מהענן (למנהל)
     */
    fun downloadAllClientsFromCloud(onProgress: (String) -> Unit = {},
                                    onComplete: (Boolean, String, List<CloudClient>) -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                onProgress("מוריד רשימת לקוחות מהענן...")

                // קבל רשימת קבצים מ-GitHub API
                val clientsList = mutableListOf<CloudClient>()

                // נוסיף קריאה ל-GitHub API לקבלת רשימת קבצים
                val apiUrl = "https://api.github.com/repos/hygienic707/hygienic-client-favorites/contents/clients"

                try {
                    val response = downloadJsonFromUrl(apiUrl)
                    val filesArray = org.json.JSONArray(response)

                    onProgress("מעבד ${filesArray.length()} קבצים...")

                    for (i in 0 until filesArray.length()) {
                        val fileObj = filesArray.getJSONObject(i)
                        val fileName = fileObj.getString("name")

                        // בדוק אם זה קובץ פרטי לקוח (לא מועדפים)
                        if (fileName.endsWith("_info.json")) {
                            val downloadUrl = fileObj.getString("download_url")

                            try {
                                val clientData = downloadJsonFromUrl(downloadUrl)
                                val clientJson = org.json.JSONObject(clientData)

                                val cloudClient = CloudClient(
                                    serial = clientJson.getString("clientSerial"),
                                    name = clientJson.getString("clientName"),
                                    phone = clientJson.optString("clientPhone", ""),
                                    email = clientJson.optString("clientEmail", ""),
                                    registrationDate = clientJson.optString("registrationDate", ""),
                                    lastUpdate = clientJson.optString("lastUpdate", ""),
                                    hasFavorites = checkIfClientHasFavorites(clientJson.getString("clientSerial"))
                                )

                                clientsList.add(cloudClient)

                            } catch (e: Exception) {
                                logToFile("CloudSync", "שגיאה בקריאת קובץ $fileName: ${e.message}")
                            }
                        }
                    }

                    withContext(Dispatchers.Main) {
                        onComplete(true, "נמצאו ${clientsList.size} לקוחות", clientsList)
                    }

                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "שגיאה בגישה ל-GitHub API: ${e.message}", emptyList())
                    }
                }

            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה כללית: ${e.message}", emptyList())
                }
            }
        }
    }

    /**
     * בדיקה האם ללקוח יש מועדפים בענן
     */
    private suspend fun checkIfClientHasFavorites(serial: String): Boolean {
        return try {
            val favoritesUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${serial}_favorites.json"
            downloadJsonFromUrl(favoritesUrl)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun refreshClientFavoritesFromCloudImproved(
        currentClientId: Int,
        onProgress: (String) -> Unit = {},
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                onProgress("מאמת זהות לקוח...")

                // קבל את הסיריאל של הלקוח הנוכחי
                val clientSerial = getClientSerial(currentClientId)
                if (clientSerial == null) {
                    withContext(Dispatchers.Main) {
                        onComplete(false, "לא נמצא סיריאל ללקוח")
                    }
                    return@launch
                }

                logToFile("FavoritesRefresh", "מרענן מועדפים ללקוח $currentClientId עם סיריאל $clientSerial")

                onProgress("מוריד מועדפים מהענן...")

                // הורד מועדפים מהענן
                val githubUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${clientSerial}_favorites.json"

                try {
                    val jsonData = downloadJsonFromUrl(githubUrl)
                    logToFile("FavoritesRefresh", "הורדה הצליחה, מטען מועדפים...")

                    onProgress("טוען מועדפים...")

                    // 🔥 חשוב: השתמש ב-currentClientId ולא בחיפוש מחדש!
                    val success = importClientFavoritesFromJson(currentClientId, jsonData)

                    withContext(Dispatchers.Main) {
                        if (success) {
                            logToFile("FavoritesRefresh", "מועדפים נטענו בהצלחה ללקוח $currentClientId")
                            onComplete(true, "מועדפים עודכנו מהענן")
                        } else {
                            logToFile("FavoritesRefresh", "שגיאה בטעינת מועדפים")
                            onComplete(false, "שגיאה בעדכון מועדפים")
                        }
                    }
                } catch (e: Exception) {
                    logToFile("FavoritesRefresh", "לא נמצאו מועדפים בענן: ${e.message}")
                    withContext(Dispatchers.Main) {
                        onComplete(true, "אין מועדפים חדשים בענן")
                    }
                }
            } catch (e: Exception) {
                logToFile("FavoritesRefresh", "שגיאה כללית: ${e.message}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה: ${e.message}")
                }
            }
        }
    }

    fun autoRefreshCurrentClientFavoritesImproved(
        currentClientId: Int,
        onComplete: (Boolean, String) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val clientSerial = getClientSerial(currentClientId)
                if (clientSerial == null) {
                    logToFile("AutoRefresh", "לא נמצא סיריאל ללקוח $currentClientId")
                    withContext(Dispatchers.Main) {
                        onComplete(false, "לא נמצא סיריאל ללקוח")
                    }
                    return@launch
                }

                logToFile("AutoRefresh", "בודק מועדפים עבור לקוח $currentClientId (סיריאל: $clientSerial)")

                // ספור מועדפים לפני
                val favoritesBefore = getFavoritesCountForClient(currentClientId)
                logToFile("AutoRefresh", "מועדפים לפני: $favoritesBefore")

                val githubUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${clientSerial}_favorites.json"

                try {
                    val jsonData = downloadJsonFromUrl(githubUrl)
                    val success = importClientFavoritesFromJson(currentClientId, jsonData)

                    if (success) {
                        // ספור מועדפים אחרי
                        val favoritesAfter = getFavoritesCountForClient(currentClientId)
                        logToFile("AutoRefresh", "מועדפים אחרי: $favoritesAfter")

                        withContext(Dispatchers.Main) {
                            if (favoritesAfter > favoritesBefore) {
                                onComplete(true, "מועדפים עודכנו מהענן")
                            } else {
                                onComplete(true, "אין מועדפים חדשים בענן")
                            }
                        }
                    } else {
                        logToFile("AutoRefresh", "שגיאה בייבוא JSON")
                        withContext(Dispatchers.Main) {
                            onComplete(false, "שגיאה בעדכון מועדפים")
                        }
                    }
                } catch (e: Exception) {
                    logToFile("AutoRefresh", "אין מועדפים בענן: ${e.message}")
                    withContext(Dispatchers.Main) {
                        onComplete(true, "אין מועדפים חדשים בענן")
                    }
                }
            } catch (e: Exception) {
                logToFile("AutoRefresh", "שגיאה כללית: ${e.message}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה: ${e.message}")
                }
            }
        }
    }



    /**
     * סנכרון לקוח מהענן למסד הנתונים המקומי
     */
    fun syncClientFromCloud(cloudClient: CloudClient): Int {
        // תחילה, בדוק אם הלקוח כבר קיים לפי הסיריאל
        val existingClient = getClientBySerial(cloudClient.serial)

        return if (existingClient != null) {
            // עדכן לקוח קיים - שמור על ה-ID המקורי!
            updateClient(existingClient.id, cloudClient.name,
                if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
                if (cloudClient.email.isEmpty()) null else cloudClient.email)

            logToFile("ClientSync", "עדכון לקוח קיים: ${existingClient.id} - ${cloudClient.name}")
            existingClient.id // 🔥 החזר את ה-ID המקורי!

        } else {
            // צור לקוח חדש רק אם הוא באמת לא קיים
            val clientId = insertClient(cloudClient.name,
                if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
                if (cloudClient.email.isEmpty()) null else cloudClient.email)
            updateClientSerial(clientId.toInt(), cloudClient.serial)

            logToFile("ClientSync", "יצירת לקוח חדש: ${clientId.toInt()} - ${cloudClient.name}")
            clientId.toInt()
        }
    }

    // Data class עבור לקוח מהענן
    data class CloudClient(
        val serial: String,
        val name: String,
        val phone: String,
        val email: String,
        val registrationDate: String,
        val lastUpdate: String,
        val hasFavorites: Boolean
    )

    /**
     * פונקציה לשמירת GitHub Token ב-SharedPreferences - עם תמיכה בטוקן קבוע
     */
    fun saveGitHubToken(token: String) {
        val sharedPref = context.getSharedPreferences("hygienic_prefs", Context.MODE_PRIVATE)
        sharedPref.edit().putString("github_token", token).apply()
    }

    /**
     * פונקציה לקבלת GitHub Token - תמיד משתמשת בטוקן קבוע
     */
    fun getGitHubToken(): String? {
        // תמיד החזר את הטוקן הקבוע - בלי להתעסק עם הגדרות משתמש
        return EMBEDDED_GITHUB_TOKEN.takeIf { it.isNotEmpty() }
    }

    /**
     * בדיקה אם יש טוקן זמין (למנהל)
     */
    fun hasValidToken(): Boolean {
        return EMBEDDED_GITHUB_TOKEN.isNotEmpty()
    }

    /**
     * ניקוי מלא של האפליקציה - לשימוש במחיקה והתקנה מחדש
     */
    fun clearAllDataForFreshInstall() {
        try {
            val db = writableDatabase

            // מחק את כל הטבלאות
            db.execSQL("DROP TABLE IF EXISTS $TABLE_PRODUCTS")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_CLIENTS")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_CLIENT_SELECTED_PRODUCTS")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_QUOTES")
            db.execSQL("DROP TABLE IF EXISTS $TABLE_QUOTE_ITEMS")

            // יצור מחדש
            onCreate(db)

            // נקה גם SharedPreferences
            val sharedPref = context.getSharedPreferences("hygienic_prefs", Context.MODE_PRIVATE)
            sharedPref.edit().clear().apply()

            // נקה גם מטמון זמני אם קיים
            val tempPref = context.getSharedPreferences("temp_client", Context.MODE_PRIVATE)
            tempPref.edit().clear().apply()

            db.close()

            logToFile("Reset", "מסד נתונים נוקה לחלוטין")

        } catch (e: Exception) {
            logToFile("Reset", "שגיאה בניקוי: ${e.message}")
        }
    }

    /**
     * 🔥 אימות קוד התקנה וקבלת פרטי לקוח מהענן
     */
    fun verifySetupCodeFromCloud(
        setupCode: String,
        onComplete: (Boolean, String, CloudClient?) -> Unit
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                logToFile("SetupCode", "Verifying setup code: $setupCode")

                // חפש קובץ לפי קוד ההתקנה
                val githubUrl = "https://raw.githubusercontent.com/hygienic707/hygienic-client-favorites/main/clients/client_${setupCode}_info.json"

                try {
                    val jsonData = downloadJsonFromUrl(githubUrl)
                    val jsonObject = JSONObject(jsonData)

                    // בדוק שהקוד תואם
                    val clientSerial = jsonObject.getString("clientSerial")
                    if (clientSerial != setupCode) {
                        withContext(Dispatchers.Main) {
                            onComplete(false, "קוד התקנה לא תקין", null)
                        }
                        return@launch
                    }

                    // צור אובייקט CloudClient
                    val cloudClient = CloudClient(
                        serial = clientSerial,
                        name = jsonObject.getString("clientName"),
                        phone = jsonObject.optString("clientPhone", ""),
                        email = jsonObject.optString("clientEmail", ""),
                        registrationDate = jsonObject.optString("registrationDate", ""),
                        lastUpdate = jsonObject.optString("lastUpdate", ""),
                        hasFavorites = checkIfClientHasFavorites(clientSerial)
                    )

                    logToFile("SetupCode", "Found client: ${cloudClient.name}")

                    withContext(Dispatchers.Main) {
                        onComplete(true, "לקוח נמצא", cloudClient)
                    }

                } catch (e: Exception) {
                    logToFile("SetupCode", "Client not found: ${e.message}")
                    withContext(Dispatchers.Main) {
                        onComplete(false, "קוד התקנה לא נמצא במערכת", null)
                    }
                }

            } catch (e: Exception) {
                logToFile("SetupCode", "Error: ${e.message}")
                withContext(Dispatchers.Main) {
                    onComplete(false, "שגיאה בחיבור לשרת", null)
                }
            }
        }
    }

    /**
     * ספירת מועדפים ללקוח
     */
    fun getFavoritesCountForClient(clientId: Int): Int {
        val db = this.readableDatabase
        val cursor = db.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_CLIENT_SELECTED_PRODUCTS WHERE $COLUMN_CLIENT_PRODUCT_CLIENT_ID=? AND $COLUMN_CLIENT_PRODUCT_IS_FAVORITE=1",
            arrayOf(clientId.toString())
        )
        val count = if (cursor.moveToFirst()) {
            cursor.getInt(0)
        } else {
            0
        }
        cursor.close()
        db.close()
        return count
    }

    companion object {
        private const val DATABASE_NAME = "products.db"
        private const val DATABASE_VERSION = 5  // 🔥 הגדל את הגרסה כדי לאלץ עדכון

        // 🔥 טוקן קבוע - החלף בטוקן האמיתי שלך
        private const val EMBEDDED_GITHUB_TOKEN = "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"

        // Products Table
        const val TABLE_PRODUCTS = "products"
        const val COLUMN_ID = "id"
        const val COLUMN_SKU = "sku"
        const val COLUMN_SUPPLIER = "supplier"
        const val COLUMN_CATEGORY = "category"
        const val COLUMN_NAME = "name"
        const val COLUMN_DESCRIPTION = "description"
        const val COLUMN_ADDITIONAL_DESCRIPTION = "additional_description"
        const val COLUMN_UNIT_TYPE = "unitType"
        const val COLUMN_OUR_PRICE = "ourPrice"
        const val COLUMN_CLIENT_APPROVED_PRICE = "clientApprovedPrice"

        // Clients Table
        const val TABLE_CLIENTS = "clients"
        const val COLUMN_CLIENT_ID = "id"
        const val COLUMN_CLIENT_NAME = "name"
        const val COLUMN_CLIENT_PHONE = "phone"
        const val COLUMN_CLIENT_EMAIL = "email"
        const val COLUMN_CLIENT_SERIAL = "serial_number"

        // Client Selected Products Table
        const val TABLE_CLIENT_SELECTED_PRODUCTS = "client_selected_products"
        const val COLUMN_CLIENT_PRODUCT_ID = "id"
        const val COLUMN_CLIENT_PRODUCT_CLIENT_ID = "client_id"
        const val COLUMN_CLIENT_PRODUCT_SKU = "sku"
        const val COLUMN_CLIENT_PRODUCT_QUANTITY = "quantity"
        const val COLUMN_CLIENT_PRODUCT_IS_FAVORITE = "is_favorite"

        // Quotes Table
        const val TABLE_QUOTES = "quotes"
        const val COLUMN_QUOTE_ID = "id"
        const val COLUMN_QUOTE_CLIENT_ID = "client_id"
        const val COLUMN_QUOTE_CREATION_DATE = "creation_date"
        const val COLUMN_QUOTE_SENT_DATE = "sent_date"
        const val COLUMN_QUOTE_TOTAL_AMOUNT = "total_amount"
        const val COLUMN_QUOTE_STATUS = "status"

        // Quote Items Table
        const val TABLE_QUOTE_ITEMS = "quote_items"
        const val COLUMN_QUOTE_ITEM_ID = "id"
        const val COLUMN_QUOTE_ITEM_QUOTE_ID = "quote_id"
        const val COLUMN_QUOTE_ITEM_SKU = "sku"
        const val COLUMN_QUOTE_ITEM_QUANTITY = "quantity"
        const val COLUMN_QUOTE_ITEM_UNIT_PRICE = "unit_price"
    }
}