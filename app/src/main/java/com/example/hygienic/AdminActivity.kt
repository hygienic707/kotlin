package com.example.hygienic

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class AdminActivity : AppCompatActivity() {

    private lateinit var dbManager: DatabaseManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin)

        dbManager = DatabaseManager(this)

        // הגדרת כותרת
        title = "🔧 פאנל מנהל - היגייניק"

        setupButtons()
        showWelcomeMessage()
    }

    private fun setupButtons() {
        // כפתור ניהול לקוחות
        findViewById<Button>(R.id.btnManageClients).setOnClickListener {
            showClientManagementDialog()
        }

        // כפתור קודי התקנה - חדש!
        findViewById<Button>(R.id.btnShowSetupCodes).setOnClickListener {
            showAllSetupCodes()
        }

        // כפתור ייצוא הגדרות
        findViewById<Button>(R.id.btnExportSettings).setOnClickListener {
            exportClientDefaults()
        }

        // כפתור ייבוא הגדרות
        findViewById<Button>(R.id.btnImportSettings).setOnClickListener {
            showImportSettingsDialog()
        }

        // כפתור ניהול קטלוג
        findViewById<Button>(R.id.btnManageCatalog).setOnClickListener {
            showCatalogManagementDialog()
        }

        // כפתור סטטיסטיקות
        findViewById<Button>(R.id.btnStatistics).setOnClickListener {
            showStatistics()
        }

        // כפתור יציאה
        findViewById<Button>(R.id.btnExitAdmin).setOnClickListener {
            exitAdminMode()
        }
    }

    private fun showWelcomeMessage() {
        val clientsCount = dbManager.getAllClients().size
        val productsCount = if (dbManager.isProductsTableEmpty()) 0 else dbManager.getProductsCount()
        val hasToken = dbManager.hasValidToken()

        val tokenStatus = if (hasToken) "✅ מערכת מוכנה" else "❌ אין גישה לענן"

        Toast.makeText(this,
            "🔧 ברוך הבא לפאנל מנהל!\n👥 $clientsCount לקוחות | 📦 $productsCount מוצרים\n🔑 $tokenStatus",
            Toast.LENGTH_LONG).show()
    }

    // === הצגת כל קודי ההתקנה ===
    private fun showAllSetupCodes() {
        val clients = dbManager.getAllClients()

        if (clients.isEmpty()) {
            Toast.makeText(this, "אין לקוחות במערכת", Toast.LENGTH_SHORT).show()
            return
        }

        val codesBuilder = StringBuilder()
        codesBuilder.append("🔑 קודי התקנה ללקוחות\n")
        codesBuilder.append("━━━━━━━━━━━━━━━━━━━━\n\n")

        val codesForSharing = mutableListOf<Pair<String, String>>() // שם וקוד

        clients.forEach { client ->
            val serial = dbManager.getClientSerial(client.id) ?: "לא הוגדר"
            codesBuilder.append("👤 ${client.name}\n")
            codesBuilder.append("📱 קוד: $serial\n")
            codesBuilder.append("─────────────────\n")

            if (serial != "לא הוגדר") {
                codesForSharing.add(Pair(client.name, serial))
            }
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_setup_codes_list, null)
        val tvCodes = dialogView.findViewById<TextView>(R.id.tvCodesList)
        tvCodes.text = codesBuilder.toString()

        AlertDialog.Builder(this)
            .setTitle("🔑 קודי התקנה")
            .setView(dialogView)
            .setPositiveButton("📋 העתק הכל") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Setup Codes", codesBuilder.toString())
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "✅ קודי ההתקנה הועתקו ללוח", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("💬 שלח קוד") { _, _ ->
                if (codesForSharing.isEmpty()) {
                    Toast.makeText(this, "אין לקוחות עם קודי התקנה", Toast.LENGTH_SHORT).show()
                } else if (codesForSharing.size == 1) {
                    // אם יש רק לקוח אחד, שלח ישירות
                    val (name, code) = codesForSharing[0]
                    val client = clients.find { it.name == name }
                    sendSetupCodeViaWhatsApp(name, code, client?.phone)
                } else {
                    // אם יש כמה לקוחות, תן לבחור
                    showSelectClientForWhatsApp(clients)
                }
            }
            .setNegativeButton("❌ סגור", null)
            .show()
    }

    private fun showSelectClientForWhatsApp(clients: List<Client>) {
        val clientsWithCodes = clients.filter {
            dbManager.getClientSerial(it.id) != null
        }

        if (clientsWithCodes.isEmpty()) {
            Toast.makeText(this, "אין לקוחות עם קודי התקנה", Toast.LENGTH_SHORT).show()
            return
        }

        val clientNames = clientsWithCodes.map { it.name }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("💬 בחר לקוח לשליחה")
            .setItems(clientNames) { _, which ->
                val client = clientsWithCodes[which]
                val code = dbManager.getClientSerial(client.id)
                if (code != null) {
                    sendSetupCodeViaWhatsApp(client.name, code, client.phone)
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    // === פונקציות שליחה ב-WhatsApp ===
    private fun sendSetupCodeViaWhatsApp(clientName: String, setupCode: String, clientPhone: String?) {
        val message = buildString {
            append("שלום $clientName! 👋\n\n")
            append("קוד ההתקנה שלך לאפליקציית היגייניק:\n\n")
            append("🔑 *$setupCode*\n\n")
            append("📱 *הוראות התקנה:*\n")
            append("1️⃣ הורד את האפליקציה\n")
            append("2️⃣ בפעם הראשונה תתבקש להזין קוד\n")
            append("3️⃣ הזן את הקוד הזה: $setupCode\n")
            append("4️⃣ האפליקציה תוריד את המועדפים שלך\n\n")
            append("✅ מוכן! תוכל להתחיל להזמין\n\n")
            append("_שמור הודעה זו לעתיד_")
        }

        try {
            val intent = Intent(Intent.ACTION_VIEW)

            // אם יש מספר טלפון, שלח ישירות אליו
            if (!clientPhone.isNullOrEmpty()) {
                val phoneNumber = clientPhone.replace("-", "").replace(" ", "")
                val whatsappUrl = "https://wa.me/$phoneNumber?text=${Uri.encode(message)}"
                intent.data = Uri.parse(whatsappUrl)
            } else {
                // אחרת, פתח את WhatsApp עם ההודעה מוכנה
                val whatsappUrl = "https://wa.me/?text=${Uri.encode(message)}"
                intent.data = Uri.parse(whatsappUrl)
            }

            intent.setPackage("com.whatsapp")

            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
            } else {
                // אם אין WhatsApp, נסה WhatsApp Business
                intent.setPackage("com.whatsapp.w4b")
                if (intent.resolveActivity(packageManager) != null) {
                    startActivity(intent)
                } else {
                    // אם אין אף אחד, העתק להעתקה
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("Setup Code Message", message)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(this, "❌ WhatsApp לא מותקן\n✅ ההודעה הועתקה ללוח", Toast.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {
            Toast.makeText(this, "שגיאה בפתיחת WhatsApp: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // === ניהול לקוחות ===
    private fun showClientManagementDialog() {
        val clients = dbManager.getAllClients()

        if (clients.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("👥 ניהול לקוחות")
                .setMessage("אין לקוחות במערכת כרגע.")
                .setPositiveButton("➕ הוסף לקוח ראשון") { _, _ ->
                    showAddClientDialog()
                }
                .setNeutralButton("🔄 סנכרן מהענן") { _, _ ->
                    syncClientsFromCloud()
                }
                .setNegativeButton("❌ סגור", null)
                .show()
            return
        }

        val clientNames = clients.map { client ->
            val favoritesCount = dbManager.getFavoritesCountForClient(client.id)
            val serialDisplay = dbManager.getClientSerial(client.id) ?: "ללא קוד"
            "${client.name} ($serialDisplay | $favoritesCount מועדפים)"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("👥 בחר לקוח לניהול (${clients.size} לקוחות)")
            .setItems(clientNames) { _, which ->
                val selectedClient = clients[which]
                showClientOptionsDialog(selectedClient)
            }
            .setPositiveButton("➕ הוסף לקוח") { _, _ ->
                showAddClientDialog()
            }
            .setNeutralButton("🔄 סנכרן מהענן") { _, _ ->
                syncClientsFromCloud()
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun showClientOptionsDialog(client: Client) {
        val favoritesCount = dbManager.getFavoritesCountForClient(client.id)
        val serialDisplay = dbManager.getClientSerial(client.id) ?: "ללא קוד"

        val options = arrayOf(
            "🌟 הגדר מועדפים ($favoritesCount כרגע)",
            "👁️ צפה במועדפים",
            "📤 העלה מועדפים ל-GitHub",
            "🔄 רענן מועדפים מהענן",
            "🎫 קוד התקנה: $serialDisplay",
            "✏️ ערוך פרטי לקוח",
            "🗑️ מחק לקוח"
        )

        AlertDialog.Builder(this)
            .setTitle("👤 ${client.name}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> setupClientFavorites(client)
                    1 -> showClientFavorites(client)
                    2 -> showGitHubTokenDialog(client)
                    3 -> refreshClientFavoritesFromCloud(client)
                    4 -> showClientSerial(client)
                    5 -> showEditClientDialog(client)
                    6 -> confirmDeleteClient(client)
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun setupClientFavorites(client: Client) {
        if (dbManager.isProductsTableEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("⚠️ קטלוג ריק")
                .setMessage("לא ניתן להגדיר מועדפים כי הקטלוג ריק.\n\nהורד קטלוג מהענן או טען מקובץ Excel תחילה.")
                .setPositiveButton("📥 הורד מהענן") { _, _ ->
                    downloadCatalogFromCloud()
                }
                .setNegativeButton("❌ סגור", null)
                .show()
            return
        }

        val intent = Intent(this, ProductsTableActivity::class.java)
        intent.putExtra("clientId", client.id)
        intent.putExtra("isAdminMode", true)
        intent.putExtra("setupFavorites", true)
        startActivity(intent)
        Toast.makeText(this, "🌟 הגדר מועדפים עבור ${client.name}", Toast.LENGTH_LONG).show()
    }

    private fun showClientFavorites(client: Client) {
        val favoriteSkus = dbManager.getFavoriteSkusForClient(client.id)
        val orderedSkus = dbManager.getOrderedSkusForClient(client.id)

        if (favoriteSkus.isEmpty() && orderedSkus.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("🌟 מועדפים - ${client.name}")
                .setMessage("אין מועדפים מוגדרים ללקוח זה.")
                .setPositiveButton("➕ הגדר מועדפים") { _, _ ->
                    setupClientFavorites(client)
                }
                .setNegativeButton("❌ סגור", null)
                .show()
            return
        }

        val favoritesList = StringBuilder()
        favoritesList.append("🌟 מועדפים בלבד:\n")
        favoriteSkus.forEach { sku ->
            val product = dbManager.getProductBySku(sku)
            favoritesList.append("• $sku - ${product?.name ?: "לא נמצא"}\n")
        }

        if (orderedSkus.isNotEmpty()) {
            favoritesList.append("\n🛒 מועדפים עם הזמנות:\n")
            orderedSkus.forEach { sku ->
                val product = dbManager.getProductBySku(sku)
                favoritesList.append("• $sku - ${product?.name ?: "לא נמצא"}\n")
            }
        }

        AlertDialog.Builder(this)
            .setTitle("🌟 מועדפים - ${client.name}")
            .setMessage(favoritesList.toString())
            .setPositiveButton("✏️ ערוך") { _, _ ->
                setupClientFavorites(client)
            }
            .setNegativeButton("❌ סגור", null)
            .show()
    }

    private fun showGitHubTokenDialog(client: Client) {
        if (!dbManager.hasValidToken()) {
            AlertDialog.Builder(this)
                .setTitle("🔑 אין גישה לענן")
                .setMessage("המערכת לא מוגדרת עם טוקן GitHub.\n\nפנה למפתח המערכת להגדרת הטוקן.")
                .setPositiveButton("❌ סגור", null)
                .show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("📤 העלאה ל-GitHub")
            .setMessage("האם להעלות את המועדפים של ${client.name} לענן?\n\nהמערכת מוכנה להעלאה.")
            .setPositiveButton("📤 העלה") { _, _ ->
                uploadWithSavedToken(client)
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun uploadWithSavedToken(client: Client) {
        val savedToken = dbManager.getGitHubToken()

        if (savedToken.isNullOrEmpty()) {
            Toast.makeText(this, "שגיאה: אין גישה לענן", Toast.LENGTH_SHORT).show()
            return
        }

        val progressDialog = AlertDialog.Builder(this)
            .setTitle("📤 מעלה ל-GitHub...")
            .setMessage("מכין נתונים...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        dbManager.uploadClientFavoritesToGitHub(
            client.id,
            savedToken,
            onProgress = { message ->
                runOnUiThread {
                    progressDialog.setMessage(message)
                }
            },
            onComplete = { success, message ->
                progressDialog.dismiss()

                if (success) {
                    showUploadSuccessDialog(client, message)
                } else {
                    showUploadErrorDialog(message)
                }
            }
        )
    }

    private fun showUploadSuccessDialog(client: Client, message: String) {
        val clientSerial = dbManager.getClientSerial(client.id)

        AlertDialog.Builder(this)
            .setTitle("✅ הועלה בהצלחה!")
            .setMessage("המועדפים של ${client.name} הועלו ל-GitHub!\n\n" +
                    "📱 קוד התקנה: $clientSerial\n\n" +
                    "🔗 נתיב ב-GitHub:\n" +
                    "hygienic707/hygienic-client-favorites/\n" +
                    "clients/client_${clientSerial}_favorites.json\n\n" +
                    "הלקוח יכול להשתמש בקוד זה להתקנת האפליקציה!")
            .setPositiveButton("📋 העתק קוד") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Setup Code", clientSerial)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "✅ קוד התקנה הועתק ללוח", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("💬 WhatsApp") { _, _ ->
                sendSetupCodeViaWhatsApp(client.name, clientSerial!!, client.phone)
            }
            .setNegativeButton("❌ סגור", null)
            .show()
    }

    private fun showUploadErrorDialog(errorMessage: String) {
        AlertDialog.Builder(this)
            .setTitle("❌ שגיאה בהעלאה")
            .setMessage("לא הצלחנו להעלות ל-GitHub:\n\n$errorMessage\n\n" +
                    "סיבות אפשריות:\n" +
                    "• Token לא תקין\n" +
                    "• אין הרשאות לrepository\n" +
                    "• Repository לא קיים\n" +
                    "• בעיית רשת")
            .setPositiveButton("🔄 נסה שוב") { _, _ ->
                // המשתמש יכול לנסות שוב
            }
            .setNegativeButton("❌ סגור", null)
            .show()
    }

    private fun showClientSerial(client: Client) {
        val currentSerial = dbManager.getClientSerial(client.id)

        if (currentSerial != null) {
            AlertDialog.Builder(this)
                .setTitle("🎫 קוד התקנה ללקוח")
                .setMessage(buildString {
                    append("👤 ${client.name}\n\n")
                    append("🔑 קוד התקנה:\n\n")
                    append("╔════════════════╗\n")
                    append("║  $currentSerial  ║\n")
                    append("╚════════════════╝\n\n")
                    append("📋 הלקוח יזין קוד זה בהתקנה הראשונה של האפליקציה")
                })
                .setPositiveButton("📋 העתק") { _, _ ->
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("Setup Code", currentSerial)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(this, "✅ קוד התקנה הועתק ללוח", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("💬 WhatsApp") { _, _ ->
                    sendSetupCodeViaWhatsApp(client.name, currentSerial, client.phone)
                }
                .setNegativeButton("🔄 קוד חדש") { _, _ ->
                    createSerialForClient(client)
                }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle("🎫 אין קוד התקנה")
                .setMessage("${client.name} עדיין אין לו קוד התקנה.\n\nהאם ליצור קוד חדש?")
                .setPositiveButton("🎫 צור קוד") { _, _ ->
                    createSerialForClient(client)
                }
                .setNegativeButton("❌ ביטול", null)
                .show()
        }
    }

    private fun createSerialForClient(client: Client) {
        val newSerial = dbManager.generateClientSerial(client.id, client.name)
        dbManager.updateClientSerial(client.id, newSerial)

        AlertDialog.Builder(this)
            .setTitle("✅ קוד התקנה נוצר!")
            .setMessage(buildString {
                append("נוצר קוד התקנה חדש עבור ${client.name}:\n\n")
                append("╔════════════════╗\n")
                append("║  $newSerial  ║\n")
                append("╚════════════════╝\n\n")
                append("📋 הקוד הועתק ללוח\n")
                append("שלח את הקוד ללקוח להתקנת האפליקציה")
            })
            .setPositiveButton("👍 מעולה", null)
            .show()

        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = android.content.ClipData.newPlainText("Setup Code", newSerial)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(this, "📋 קוד התקנה הועתק ללוח", Toast.LENGTH_SHORT).show()
    }

    private fun showAddClientDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_client, null)
        val etName = dialogView.findViewById<EditText>(R.id.etClientName)
        val etPhone = dialogView.findViewById<EditText>(R.id.etClientPhone)
        val etEmail = dialogView.findViewById<EditText>(R.id.etClientEmail)

        AlertDialog.Builder(this)
            .setTitle("➕ הוסף לקוח חדש")
            .setView(dialogView)
            .setPositiveButton("💾 שמור והמשך") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                val email = etEmail.text.toString().trim()

                if (name.isNotEmpty()) {
                    val clientId = dbManager.insertClient(
                        name,
                        if (phone.isEmpty()) null else phone,
                        if (email.isEmpty()) null else email
                    )

                    val serialNumber = dbManager.generateClientSerial(clientId.toInt(), name)
                    dbManager.updateClientSerial(clientId.toInt(), serialNumber)

                    // העלה פרטי לקוח לענן
                    dbManager.uploadClientInfoToCloud(
                        clientId.toInt(),
                        onProgress = { },
                        onComplete = { _, _ -> }
                    )

                    // הצג דיאלוג עם קוד ההתקנה בצורה בולטת
                    AlertDialog.Builder(this)
                        .setTitle("✅ לקוח נוסף בהצלחה!")
                        .setMessage(buildString {
                            append("👤 לקוח: $name\n\n")
                            append("🔑 קוד התקנה ללקוח:\n\n")
                            append("╔════════════════╗\n")
                            append("║  $serialNumber  ║\n")
                            append("╚════════════════╝\n\n")
                            append("📋 הקוד הועתק אוטומטית ללוח")
                        })
                        .setPositiveButton("🌟 הגדר מועדפים") { _, _ ->
                            val newClient = Client(clientId.toInt(), name,
                                if (phone.isEmpty()) null else phone,
                                if (email.isEmpty()) null else email)
                            setupClientFavorites(newClient)
                        }
                        .setNeutralButton("💬 שלח בוואצאפ") { _, _ ->
                            sendSetupCodeViaWhatsApp(name, serialNumber, phone)
                            // אחרי השליחה, שאל שוב אם להגדיר מועדפים
                            AlertDialog.Builder(this)
                                .setTitle("🌟 הגדרת מועדפים")
                                .setMessage("האם להגדיר מועדפים עבור $name?")
                                .setPositiveButton("🌟 כן") { _, _ ->
                                    val newClient = Client(clientId.toInt(), name,
                                        if (phone.isEmpty()) null else phone,
                                        if (email.isEmpty()) null else email)
                                    setupClientFavorites(newClient)
                                }
                                .setNegativeButton("⏭️ לא עכשיו", null)
                                .show()
                        }
                        .setNegativeButton("✅ סיים", null)
                        .show()

                    // העתק את הקוד אוטומטית ללוח
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("Setup Code", serialNumber)
                    clipboard.setPrimaryClip(clip)
                } else {
                    Toast.makeText(this, "יש להזין שם לקוח", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun showEditClientDialog(client: Client) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_client, null)
        val etName = dialogView.findViewById<EditText>(R.id.etClientName)
        val etPhone = dialogView.findViewById<EditText>(R.id.etClientPhone)
        val etEmail = dialogView.findViewById<EditText>(R.id.etClientEmail)

        etName.setText(client.name)
        etPhone.setText(client.phone ?: "")
        etEmail.setText(client.email ?: "")

        AlertDialog.Builder(this)
            .setTitle("✏️ ערוך לקוח - ${client.name}")
            .setView(dialogView)
            .setPositiveButton("💾 שמור שינויים") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                val email = etEmail.text.toString().trim()

                if (name.isNotEmpty()) {
                    dbManager.updateClient(
                        client.id,
                        name,
                        if (phone.isEmpty()) null else phone,
                        if (email.isEmpty()) null else email
                    )
                    Toast.makeText(this, "✅ הפרטים עודכנו בהצלחה", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "יש להזין שם", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun confirmDeleteClient(client: Client) {
        val favoritesCount = dbManager.getFavoritesCountForClient(client.id)
        val quotesCount = dbManager.getQuotesForClient(client.id).size
        val clientSerial = dbManager.getClientSerial(client.id) ?: "ללא קוד"

        AlertDialog.Builder(this)
            .setTitle("⚠️ מחיקת לקוח")
            .setMessage("האם אתה בטוח שברצונך למחוק את:\n\n" +
                    "👤 ${client.name}\n" +
                    "📱 קוד התקנה: $clientSerial\n" +
                    "🌟 $favoritesCount מועדפים\n" +
                    "📋 $quotesCount הזמנות\n\n" +
                    "פעולה זו בלתי הפיכה!")
            .setPositiveButton("🗑️ כן, מחק") { _, _ ->
                dbManager.deleteClient(client.id)
                Toast.makeText(this, "✅ הלקוח ${client.name} נמחק בהצלחה", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("❌ ביטול", null)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .show()
    }

    // === סנכרון לקוחות מהענן ===
    private fun syncClientsFromCloud() {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("🔄 מסנכרן לקוחות...")
            .setMessage("מוריד רשימת לקוחות מהענן...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        dbManager.downloadAllClientsFromCloud(
            onProgress = { message ->
                runOnUiThread {
                    progressDialog.setMessage(message)
                }
            },
            onComplete = { success, message, cloudClients ->
                if (success && cloudClients.isNotEmpty()) {
                    // סנכרון אוטומטי חכם - רק לקוחות חדשים
                    syncNewClientsAutomatically(cloudClients, progressDialog)
                } else if (success && cloudClients.isEmpty()) {
                    progressDialog.dismiss()
                    // אם אין לקוחות בענן, הצע למחוק את כל הלקוחות המקומיים
                    val localClients = dbManager.getAllClients()
                    if (localClients.isNotEmpty()) {
                        AlertDialog.Builder(this)
                            .setTitle("⚠️ הענן ריק")
                            .setMessage("לא נמצאו לקוחות בענן.\n\nיש ${localClients.size} לקוחות מקומיים.\n\nהאם למחוק את כל הלקוחות המקומיים?")
                            .setPositiveButton("🗑️ מחק הכל") { _, _ ->
                                deleteAllLocalClients()
                            }
                            .setNegativeButton("🔙 השאר", null)
                            .setNeutralButton("❌ סגור", null)
                            .show()
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle("ℹ️ אין לקוחות")
                            .setMessage("אין לקוחות בענן ואין לקוחות מקומיים.")
                            .setPositiveButton("👍 הבנתי", null)
                            .show()
                    }
                } else {
                    progressDialog.dismiss()
                    AlertDialog.Builder(this)
                        .setTitle("❌ שגיאה בסנכרון")
                        .setMessage("לא הצלחנו לסנכרן לקוחות מהענן:\n\n$message")
                        .setPositiveButton("🔄 נסה שוב") { _, _ ->
                            syncClientsFromCloud()
                        }
                        .setNegativeButton("❌ סגור", null)
                        .show()
                }
            }
        )
    }

    private fun syncNewClientsAutomatically(
        cloudClients: List<DatabaseManager.CloudClient>,
        progressDialog: AlertDialog
    ) {
        Thread {
            var newClientsCount = 0
            var updatedClientsCount = 0
            val totalClients = cloudClients.size

            runOnUiThread {
                progressDialog.setTitle("🔄 מסנכרן $totalClients לקוחות...")
                progressDialog.setMessage("מתחיל סנכרון חכם...")
            }

            // קבל רשימת סיריאלים קיימים
            val existingSerials = dbManager.getAllClients().mapNotNull {
                dbManager.getClientSerial(it.id)
            }.toSet()

            cloudClients.forEachIndexed { index, cloudClient ->
                runOnUiThread {
                    progressDialog.setMessage("מסנכרן לקוח ${index + 1} מתוך $totalClients:\n${cloudClient.name}")
                }

                try {
                    // בדוק אם הלקוח כבר קיים
                    if (existingSerials.contains(cloudClient.serial)) {
                        // לקוח קיים - רק עדכן פרטים אם צריך
                        val existingClient = dbManager.getClientBySerial(cloudClient.serial)
                        if (existingClient != null) {
                            // בדוק אם יש שינויים בפרטים
                            if (existingClient.name != cloudClient.name ||
                                existingClient.phone != cloudClient.phone ||
                                existingClient.email != cloudClient.email) {

                                dbManager.updateClient(
                                    existingClient.id,
                                    cloudClient.name,
                                    if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
                                    if (cloudClient.email.isEmpty()) null else cloudClient.email
                                )
                                updatedClientsCount++
                            }
                        }
                    } else {
                        // לקוח חדש - סנכרן אותו
                        dbManager.syncClientFromCloud(cloudClient)
                        newClientsCount++
                    }
                } catch (e: Exception) {
                    // רשום שגיאה אבל המשך
                    dbManager.logToFile("SyncError", "Failed to sync ${cloudClient.name}: ${e.message}")
                }

                // המתנה קצרה כדי לא להעמיס על המערכת
                Thread.sleep(100)
            }

            runOnUiThread {
                progressDialog.dismiss()

                // הצג סיכום מפורט
                val summaryMessage = buildString {
                    append("📊 סיכום סנכרון:\n\n")
                    append("✅ סה״כ לקוחות בענן: $totalClients\n")
                    if (newClientsCount > 0) {
                        append("🆕 לקוחות חדשים שנוספו: $newClientsCount\n")
                    }
                    if (updatedClientsCount > 0) {
                        append("🔄 לקוחות שעודכנו: $updatedClientsCount\n")
                    }
                    if (newClientsCount == 0 && updatedClientsCount == 0) {
                        append("ℹ️ כל הלקוחות כבר מסונכרנים ומעודכנים")
                    }
                }

                AlertDialog.Builder(this)
                    .setTitle("✅ סנכרון הושלם!")
                    .setMessage(summaryMessage)
                    .setPositiveButton("👍 מעולה", null)
                    .show()
            }
        }.start()
    }

    private fun showCloudClientsList(cloudClients: List<DatabaseManager.CloudClient>) {
        val clientNames = cloudClients.map { client ->
            val favoritesStatus = if (client.hasFavorites) "✅" else "❌"
            "${client.name} (${client.serial}) $favoritesStatus מועדפים"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("☁️ לקוחות מהענן (${cloudClients.size})")
            .setMessage("בחר לקוח לסנכרון:\n\n✅ = יש מועדפים | ❌ = אין מועדפים")
            .setItems(clientNames) { _, which ->
                val selectedClient = cloudClients[which]
                showCloudClientOptions(selectedClient)
            }
            .setPositiveButton("🔄 סנכרן הכל") { _, _ ->
                syncAllClients(cloudClients)
            }
            .setNeutralButton("🧹 סנכרון מלא") { _, _ ->
                performFullSync(cloudClients)
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun showCloudClientOptions(cloudClient: DatabaseManager.CloudClient) {
        val localClient = dbManager.getClientBySerial(cloudClient.serial)
        val isLocal = localClient != null

        val options = if (isLocal) {
            arrayOf(
                "🌟 הגדר מועדפים",
                "👁️ צפה במועדפים",
                "📤 העלה מועדפים לענן",
                "🔄 רענן מועדפים מהענן",
                "ℹ️ פרטי לקוח",
                "🗑️ מחק לקוח"
            )
        } else {
            arrayOf(
                "⬇️ סנכרן לקוח למכשיר זה",
                "🔄 רענן מועדפים (סנכרן + העבר)",
                "ℹ️ פרטי לקוח"
            )
        }

        AlertDialog.Builder(this)
            .setTitle("☁️ ${cloudClient.name}")
            .setMessage("קוד התקנה: ${cloudClient.serial}\n" +
                    "סטטוס מקומי: ${if (isLocal) "✅ קיים במכשיר" else "❌ לא קיים במכשיר"}\n" +
                    "מועדפים בענן: ${if (cloudClient.hasFavorites) "✅ יש" else "❌ אין"}")
            .setItems(options) { _, which ->
                if (isLocal) {
                    handleLocalClientOption(localClient!!, which, cloudClient)
                } else {
                    handleCloudClientOption(cloudClient, which)
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun handleLocalClientOption(localClient: Client, optionIndex: Int, cloudClient: DatabaseManager.CloudClient) {
        when (optionIndex) {
            0 -> setupClientFavorites(localClient)
            1 -> showClientFavorites(localClient)
            2 -> showGitHubTokenDialog(localClient)
            3 -> refreshClientFavoritesFromCloud(localClient)
            4 -> showCloudClientInfo(cloudClient)
            5 -> confirmDeleteClient(localClient)
        }
    }

    private fun handleCloudClientOption(cloudClient: DatabaseManager.CloudClient, optionIndex: Int) {
        when (optionIndex) {
            0 -> syncSingleClient(cloudClient)
            1 -> syncAndManageClient(cloudClient)
            2 -> showCloudClientInfo(cloudClient)
        }
    }

    private fun syncSingleClient(cloudClient: DatabaseManager.CloudClient) {
        val clientId = dbManager.syncClientFromCloud(cloudClient)

        AlertDialog.Builder(this)
            .setTitle("✅ לקוח סונכרן!")
            .setMessage("${cloudClient.name} סונכרן בהצלחה למכשיר זה.")
            .setPositiveButton("🌟 הגדר מועדפים") { _, _ ->
                val client = Client(clientId, cloudClient.name,
                    if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
                    if (cloudClient.email.isEmpty()) null else cloudClient.email)
                setupClientFavorites(client)
            }
            .setNegativeButton("✅ סיים", null)
            .show()
    }

    private fun syncAndManageClient(cloudClient: DatabaseManager.CloudClient) {
        val clientId = dbManager.syncClientFromCloud(cloudClient)
        val client = Client(clientId, cloudClient.name,
            if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
            if (cloudClient.email.isEmpty()) null else cloudClient.email)

        if (cloudClient.hasFavorites) {
            refreshClientFavoritesFromCloud(client)
        } else {
            setupClientFavorites(client)
        }
    }

    private fun refreshClientFavoritesFromCloud(client: Client) {
        val clientSerial = dbManager.getClientSerial(client.id) ?: return

        val progressDialog = AlertDialog.Builder(this)
            .setTitle("🔄 מרענן מועדפים...")
            .setMessage("מוריד מועדפים מהענן...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        // שימוש בפונקציה המשופרת
        dbManager.refreshClientFavoritesFromCloudImproved(
            client.id,
            onProgress = { message ->
                runOnUiThread {
                    progressDialog.setMessage(message)
                }
            },
            onComplete = { success, message ->
                progressDialog.dismiss()

                if (success) {
                    AlertDialog.Builder(this)
                        .setTitle("✅ מועדפים עודכנו!")
                        .setMessage("המועדפים של ${client.name} עודכנו מהענן!")
                        .setPositiveButton("👍 מעולה", null)
                        .show()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("❌ שגיאה")
                        .setMessage("לא הצלחנו להוריד מועדפים:\n\n$message")
                        .setPositiveButton("❌ סגור", null)
                        .show()
                }
            }
        )
    }

    // === סנכרון מלא - כולל מחיקת לקוחות שאינם בענן ===
    private fun performFullSync(cloudClients: List<DatabaseManager.CloudClient>) {
        AlertDialog.Builder(this)
            .setTitle("⚠️ סנכרון מלא")
            .setMessage("סנכרון מלא ימחק לקוחות שאינם קיימים בענן!\n\nהאם אתה בטוח?")
            .setPositiveButton("🧹 כן, בצע סנכרון מלא") { _, _ ->
                executeFullSync(cloudClients)
            }
            .setNegativeButton("❌ ביטול", null)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .show()
    }

    private fun executeFullSync(cloudClients: List<DatabaseManager.CloudClient>) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("🔄 מבצע סנכרון מלא...")
            .setMessage("מתחיל סנכרון...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        Thread {
            var addedCount = 0
            var updatedCount = 0
            var deletedCount = 0

            runOnUiThread {
                progressDialog.setMessage("מנתח נתונים...")
            }

            // קבל רשימת כל הלקוחות המקומיים
            val localClients = dbManager.getAllClients()
            val cloudSerials = cloudClients.map { it.serial }.toSet()
            val localSerials = localClients.mapNotNull { dbManager.getClientSerial(it.id) }.toSet()

            // מצא לקוחות למחיקה (קיימים מקומית אבל לא בענן)
            val clientsToDelete = localClients.filter { client ->
                val serial = dbManager.getClientSerial(client.id)
                serial != null && !cloudSerials.contains(serial)
            }

            // מחק לקוחות שאינם בענן
            clientsToDelete.forEach { client ->
                runOnUiThread {
                    progressDialog.setMessage("מוחק ${client.name}...")
                }
                dbManager.deleteClient(client.id)
                deletedCount++
                Thread.sleep(100)
            }

            // סנכרן/עדכן לקוחות מהענן
            cloudClients.forEachIndexed { index, cloudClient ->
                runOnUiThread {
                    progressDialog.setMessage("מסנכרן ${cloudClient.name} (${index + 1}/${cloudClients.size})...")
                }

                if (localSerials.contains(cloudClient.serial)) {
                    // לקוח קיים - בדוק אם צריך עדכון
                    val existingClient = dbManager.getClientBySerial(cloudClient.serial)
                    if (existingClient != null) {
                        if (existingClient.name != cloudClient.name ||
                            existingClient.phone != cloudClient.phone ||
                            existingClient.email != cloudClient.email) {
                            dbManager.updateClient(
                                existingClient.id,
                                cloudClient.name,
                                if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
                                if (cloudClient.email.isEmpty()) null else cloudClient.email
                            )
                            updatedCount++
                        }
                    }
                } else {
                    // לקוח חדש
                    dbManager.syncClientFromCloud(cloudClient)
                    addedCount++
                }
                Thread.sleep(100)
            }

            runOnUiThread {
                progressDialog.dismiss()

                val summaryMessage = buildString {
                    append("📊 סיכום סנכרון מלא:\n\n")
                    if (addedCount > 0) {
                        append("➕ לקוחות שנוספו: $addedCount\n")
                    }
                    if (updatedCount > 0) {
                        append("🔄 לקוחות שעודכנו: $updatedCount\n")
                    }
                    if (deletedCount > 0) {
                        append("🗑️ לקוחות שנמחקו: $deletedCount\n")
                    }
                    if (addedCount == 0 && updatedCount == 0 && deletedCount == 0) {
                        append("✅ הכל מסונכרן - אין שינויים")
                    }
                }

                AlertDialog.Builder(this)
                    .setTitle("✅ סנכרון מלא הושלם!")
                    .setMessage(summaryMessage)
                    .setPositiveButton("👍 מעולה", null)
                    .show()
            }
        }.start()
    }

    private fun syncAllClients(cloudClients: List<DatabaseManager.CloudClient>) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("🔄 מסנכרן ${cloudClients.size} לקוחות...")
            .setMessage("מתחיל סנכרון...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        Thread {
            var syncedCount = 0

            cloudClients.forEach { cloudClient ->
                runOnUiThread {
                    progressDialog.setMessage("מסנכרן ${cloudClient.name}...")
                }

                try {
                    dbManager.syncClientFromCloud(cloudClient)
                    syncedCount++
                } catch (e: Exception) {
                    // log error but continue
                }

                Thread.sleep(500)
            }

            runOnUiThread {
                progressDialog.dismiss()

                AlertDialog.Builder(this)
                    .setTitle("✅ סנכרון הושלם!")
                    .setMessage("סונכרנו $syncedCount מתוך ${cloudClients.size} לקוחות בהצלחה.")
                    .setPositiveButton("👍 מעולה", null)
                    .show()
            }
        }.start()
    }

    private fun showCloudClientInfo(cloudClient: DatabaseManager.CloudClient) {
        AlertDialog.Builder(this)
            .setTitle("ℹ️ ${cloudClient.name}")
            .setMessage("""
            📱 קוד התקנה: ${cloudClient.serial}
            📞 טלפון: ${cloudClient.phone.ifEmpty { "לא צוין" }}
            📧 אימייל: ${cloudClient.email.ifEmpty { "לא צוין" }}
            📅 תאריך רישום: ${cloudClient.registrationDate}
            🔄 עדכון אחרון: ${cloudClient.lastUpdate}
            🌟 מועדפים בענן: ${if (cloudClient.hasFavorites) "✅ יש" else "❌ אין"}
        """.trimIndent())
            .setPositiveButton("❌ סגור", null)
            .show()
    }

    // === ייצוא וייבוא הגדרות ===
    private fun exportClientDefaults() {
        try {
            val jsonData = dbManager.exportClientDefaults()

            if (jsonData.isEmpty()) {
                Toast.makeText(this, "❌ אין נתונים לייצוא", Toast.LENGTH_SHORT).show()
                return
            }

            AlertDialog.Builder(this)
                .setTitle("📤 ייצוא הגדרות לקוחות")
                .setMessage("הנתונים מוכנים לייצוא!\n\nהעתק את הטקסט למטה ושמור אותו כקובץ JSON:")
                .setPositiveButton("📋 העתק") { _, _ ->
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val clip = android.content.ClipData.newPlainText("Client Defaults", jsonData)
                    clipboard.setPrimaryClip(clip)
                    Toast.makeText(this, "✅ הנתונים הועתקו ללוח", Toast.LENGTH_SHORT).show()

                    showExportedData(jsonData)
                }
                .setNegativeButton("👁️ צפה") { _, _ ->
                    showExportedData(jsonData)
                }
                .setNeutralButton("❌ סגור", null)
                .show()

        } catch (e: Exception) {
            Toast.makeText(this, "❌ שגיאה בייצוא: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showExportedData(jsonData: String) {
        AlertDialog.Builder(this)
            .setTitle("📄 נתוני הייצוא")
            .setMessage(jsonData)
            .setPositiveButton("📋 העתק שוב") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                val clip = android.content.ClipData.newPlainText("Client Defaults", jsonData)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "✅ הועתק ללוח", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("❌ סגור", null)
            .show()
    }

    private fun showImportSettingsDialog() {
        val editText = EditText(this).apply {
            hint = "הדבק כאן JSON עם הגדרות לקוחות"
            maxLines = 10
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }

        AlertDialog.Builder(this)
            .setTitle("📥 ייבוא הגדרות לקוחות")
            .setMessage("הדבק את נתוני ה-JSON שיוצאו קודם:")
            .setView(editText)
            .setPositiveButton("📥 ייבא") { _, _ ->
                val jsonData = editText.text.toString().trim()
                if (jsonData.isNotEmpty()) {
                    importClientDefaults(jsonData)
                } else {
                    Toast.makeText(this, "יש להזין נתוני JSON", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun importClientDefaults(jsonData: String) {
        try {
            val success = dbManager.importClientDefaults(jsonData)

            if (success) {
                AlertDialog.Builder(this)
                    .setTitle("✅ ייבוא הושלם!")
                    .setMessage("הגדרות הלקוחות יובאו בהצלחה למערכת.")
                    .setPositiveButton("👍 מעולה", null)
                    .show()
            } else {
                Toast.makeText(this, "❌ שגיאה בייבוא הנתונים", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "❌ שגיאה בפרסור JSON: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // === ניהול קטלוג ===
    private fun showCatalogManagementDialog() {
        val options = arrayOf(
            "📥 הורד קטלוג מהענן",
            "📁 טען קטלוג מקובץ Excel",
            "🗑️ מחק את כל המוצרים",
            "📊 סטטיסטיקות מוצרים"
        )

        AlertDialog.Builder(this)
            .setTitle("📦 ניהול קטלוג מוצרים")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> downloadCatalogFromCloud()
                    1 -> Toast.makeText(this, "חזור למסך הראשי לטעינת קובץ", Toast.LENGTH_SHORT).show()
                    2 -> confirmClearProducts()
                    3 -> showProductStatistics()
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun downloadCatalogFromCloud() {
        AlertDialog.Builder(this)
            .setTitle("📥 הורדה מהענן")
            .setMessage("האם להוריד את הקטלוג העדכני מהענן?\n\nזה ימחק את הקטלוג הנוכחי.")
            .setPositiveButton("📥 כן, הורד") { _, _ ->
                val intent = Intent(this, MainActivity::class.java)
                intent.putExtra("downloadCatalog", true)
                startActivity(intent)
                finish()
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun confirmClearProducts() {
        AlertDialog.Builder(this)
            .setTitle("⚠️ מחיקת כל המוצרים")
            .setMessage("האם אתה בטוח שברצונך למחוק את כל המוצרים?\n\nפעולה זו בלתי הפיכה!")
            .setPositiveButton("🗑️ כן, מחק הכל") { _, _ ->
                dbManager.clearAllProducts()
                Toast.makeText(this, "✅ כל המוצרים נמחקו", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("❌ ביטול", null)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .show()
    }

    private fun showProductStatistics() {
        val isEmpty = dbManager.isProductsTableEmpty()
        val message = if (isEmpty) {
            "📦 הקטלוג ריק\n\nהורד קטלוג מהענן או טען מקובץ Excel"
        } else {
            val productCount = dbManager.getProductsCount()
            "📦 $productCount מוצרים בקטלוג\n\n✅ הקטלוג מוכן לשימוש"
        }

        AlertDialog.Builder(this)
            .setTitle("📊 סטטיסטיקות מוצרים")
            .setMessage(message)
            .setPositiveButton("❌ סגור", null)
            .show()
    }

    // === סטטיסטיקות ===
    private fun showStatistics() {
        val clients = dbManager.getAllClients()
        val totalClients = clients.size
        val totalFavorites = clients.sumOf { dbManager.getFavoritesCountForClient(it.id) }
        val totalQuotes = clients.sumOf { dbManager.getQuotesForClient(it.id).size }
        val hasProducts = !dbManager.isProductsTableEmpty()
        val productCount = if (hasProducts) dbManager.getProductsCount() else 0
        val clientsWithSerial = clients.count { dbManager.getClientSerial(it.id) != null }

        val stats = StringBuilder()
        stats.append("👥 סך הכל לקוחות: $totalClients\n")
        stats.append("🎫 לקוחות עם קוד התקנה: $clientsWithSerial\n")
        stats.append("🌟 סך הכל מועדפים: $totalFavorites\n")
        stats.append("📋 סך הכל הזמנות: $totalQuotes\n")
        stats.append("📦 מוצרים בקטלוג: $productCount\n\n")

        if (totalClients > 0) {
            stats.append("📈 ממוצעים:\n")
            stats.append("• ${String.format("%.1f", totalFavorites.toDouble() / totalClients)} מועדפים ללקוח\n")
            stats.append("• ${String.format("%.1f", totalQuotes.toDouble() / totalClients)} הזמנות ללקוח\n")
        }

        if (productCount > 0 && totalFavorites > 0) {
            val favoritePercentage = (totalFavorites.toDouble() / (productCount * totalClients)) * 100
            stats.append("• ${String.format("%.1f", favoritePercentage)}% מהמוצרים מסומנים כמועדפים\n")
        }

        AlertDialog.Builder(this)
            .setTitle("📊 סטטיסטיקות כלליות")
            .setMessage(stats.toString())
            .setPositiveButton("❌ סגור", null)
            .show()
    }

    private fun deleteAllLocalClients() {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("🗑️ מוחק לקוחות...")
            .setMessage("מוחק את כל הלקוחות המקומיים...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        Thread {
            val clients = dbManager.getAllClients()
            clients.forEach { client ->
                dbManager.deleteClient(client.id)
            }

            runOnUiThread {
                progressDialog.dismiss()
                Toast.makeText(this, "✅ כל הלקוחות נמחקו", Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    // === יציאה ===
    private fun exitAdminMode() {
        AlertDialog.Builder(this)
            .setTitle("🚪 יציאה מפאנל מנהל")
            .setMessage("האם לחזור למסך הראשי?")
            .setPositiveButton("✅ כן") { _, _ ->
                finish()
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    override fun onBackPressed() {
        super.onBackPressed()
        exitAdminMode()
    }
}