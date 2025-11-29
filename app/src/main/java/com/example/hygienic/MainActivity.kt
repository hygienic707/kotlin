package com.example.hygienic

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.apache.poi.ss.usermodel.Sheet
import org.apache.poi.ss.usermodel.WorkbookFactory

class MainActivity : AppCompatActivity() {

    private lateinit var dbManager: DatabaseManager
    private var selectedClientId: Int? = null
    private lateinit var clientsList: List<Client>

    // משגר בחירת קובץ אקסל
    private val pickFileLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                importProductsFromExcel(uri, dbManager)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
//   this.deleteDatabase("products.db")
        dbManager = DatabaseManager(this)

        // בדוק אם בקשה להוריד קטלוג מפאנל מנהל
        if (intent.getBooleanExtra("downloadCatalog", false)) {
            downloadProductsFromCloudWithCallback()
            return
        }

        // בדוק אם יש לקוח רשום
        checkAndSetupClient()

        setupButtons()

// בדיקה אם אנחנו במצב אורח
        selectedClientId?.let { clientId ->
            val client = dbManager.getClientById(clientId)
            if (client?.name == "אורח") {
                // הוסף אינדיקציה שאנחנו במצב אורח
                title = "היגייניק - מצב אורח 🆓"

                // הצג הודעה קטנה
                val headerText = "פועל במצב אורח - ללא מועדפים אישיים"
                Toast.makeText(this, headerText, Toast.LENGTH_SHORT).show()
            }
        }


        // אתחול נתונים רק אם יש לקוח
        if (selectedClientId != null) {
            initializeAppData()
        }
    }

    /**
     * בדיקה האם יש לקוח רשום או צריך להציג דיאלוג קוד התקנה
     */
    private fun checkAndSetupClient() {
        clientsList = dbManager.getAllClients()
        if (clientsList.isEmpty()) {
            showSetupCodeDialog()
        } else {
            selectedClientId = clientsList[0].id
        }
    }

    /**
     * דיאלוג הזנת קוד התקנה למשתמש חדש
     */
    private fun showSetupCodeDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_first_time_setup, null)
        val etSetupCode = dialogView.findViewById<EditText>(R.id.etSetupCode)
        val tvErrorMessage = dialogView.findViewById<TextView>(R.id.tvErrorMessage)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.progressBar)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(false)
            .setPositiveButton("✅ המשך") { _, _ -> }
            .setNegativeButton("❌ ביטול") { _, _ ->
                finish()
            }
            .setNeutralButton("🆓 כניסת אורח") { _, _ ->
                // יטופל אחרי ה-show
            }
            .create()

        dialog.show()

        // טיפול בכפתור כניסת אורח
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            dialog.dismiss()
            setupGuestMode()
        }

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val setupCode = etSetupCode.text.toString().trim().uppercase()

            if (setupCode.length != 8) {
                tvErrorMessage.text = "קוד התקנה חייב להיות באורך 8 תווים"
                tvErrorMessage.visibility = android.view.View.VISIBLE
                return@setOnClickListener
            }

            tvErrorMessage.visibility = android.view.View.GONE
            progressBar.visibility = android.view.View.VISIBLE
            etSetupCode.isEnabled = false
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = false

            verifySetupCode(setupCode) { success, message, clientData ->
                if (success && clientData != null) {
                    setupClientFromCloud(clientData, dialog)
                } else {
                    progressBar.visibility = android.view.View.GONE
                    tvErrorMessage.text = message
                    tvErrorMessage.visibility = android.view.View.VISIBLE
                    etSetupCode.isEnabled = true
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled = true
                }
            }
        }
    }

    /**
     * אימות קוד התקנה מול הענן
     */
    private fun verifySetupCode(
        setupCode: String,
        onComplete: (Boolean, String, DatabaseManager.CloudClient?) -> Unit
    ) {
        dbManager.verifySetupCodeFromCloud(setupCode) { success, message, clientData ->
            runOnUiThread {
                onComplete(success, message, clientData)
            }
        }
    }

    /**
     * התקנת לקוח מנתוני הענן
     */
    private fun setupClientFromCloud(
        cloudClient: DatabaseManager.CloudClient,
        setupDialog: AlertDialog
    ) {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("⏳ מתקין...")
            .setMessage("מוריד נתונים מהענן...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        // שלב 1: צור לקוח
        val clientId = dbManager.insertClient(
            cloudClient.name,
            if (cloudClient.phone.isEmpty()) null else cloudClient.phone,
            if (cloudClient.email.isEmpty()) null else cloudClient.email
        )
        dbManager.updateClientSerial(clientId.toInt(), cloudClient.serial)
        selectedClientId = clientId.toInt()

        // שלב 2: הורד קטלוג אם צריך
        if (dbManager.isProductsTableEmpty()) {
            progressDialog.setMessage("מוריד קטלוג מוצרים...")
            dbManager.downloadAndLoadProducts(
                onProgress = { message ->
                    runOnUiThread {
                        progressDialog.setMessage(message)
                    }
                },
                onComplete = { catalogSuccess, _ ->
                    if (catalogSuccess) {
                        downloadFavoritesForNewClient(cloudClient, progressDialog, setupDialog)
                    } else {
                        progressDialog.dismiss()
                        setupDialog.dismiss()
                        showSetupCompleteDialog(cloudClient, false)
                    }
                }
            )
        } else {
            downloadFavoritesForNewClient(cloudClient, progressDialog, setupDialog)
        }
    }

    /**
     * הורדת מועדפים ללקוח חדש
     */
    private fun downloadFavoritesForNewClient(
        cloudClient: DatabaseManager.CloudClient,
        progressDialog: AlertDialog,
        setupDialog: AlertDialog
    ) {
        progressDialog.setMessage("מוריד מועדפים...")

        if (cloudClient.hasFavorites) {
            dbManager.downloadClientFavoritesFromCloud(
                cloudClient.serial,
                onProgress = { message ->
                    runOnUiThread {
                        progressDialog.setMessage(message)
                    }
                },
                onComplete = { success, _ ->
                    progressDialog.dismiss()
                    setupDialog.dismiss()
                    showSetupCompleteDialog(cloudClient, success)
                }
            )
        } else {
            progressDialog.dismiss()
            setupDialog.dismiss()
            showSetupCompleteDialog(cloudClient, true)
        }
    }

    /**
     * הודעת סיום התקנה
     */
    private fun showSetupCompleteDialog(cloudClient: DatabaseManager.CloudClient, favoritesLoaded: Boolean) {
        val message = buildString {
            append("✅ ההתקנה הושלמה בהצלחה!\n\n")
            append("👤 שם: ${cloudClient.name}\n")
            if (cloudClient.phone.isNotEmpty()) {
                append("📞 טלפון: ${cloudClient.phone}\n")
            }
            if (cloudClient.email.isNotEmpty()) {
                append("📧 אימייל: ${cloudClient.email}\n")
            }
            append("\n")
            append("📦 קטלוג מוצרים: ✅ הורד\n")
            append("🌟 מועדפים: ${if (favoritesLoaded && cloudClient.hasFavorites) "✅ הורדו" else "➖ אין"}\n")
        }

        AlertDialog.Builder(this)
            .setTitle("🎉 ברוך הבא ${cloudClient.name}!")
            .setMessage(message)
            .setPositiveButton("🚀 התחל לעבוד") { _, _ ->
                recreate()
            }
            .setCancelable(false)
            .show()
    }

    /**
     * אתחול נתוני האפליקציה
     */
    private fun initializeAppData() {
        if (dbManager.isProductsTableEmpty()) {
            showFirstTimeDataLoadDialog()
        } else {
            checkFavoritesAfterCatalogReady()
        }
    }

    /**
     * התקנת מצב אורח - ללא קוד התקנה
     */
    private fun setupGuestMode() {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("⏳ מכין מצב אורח...")
            .setMessage("יוצר פרופיל זמני...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        // יצירת לקוח אורח
        val guestId = dbManager.insertClient(
            "אורח",
            null,
            null
        )
        selectedClientId = guestId.toInt()

        // בדיקה אם צריך להוריד קטלוג
        if (dbManager.isProductsTableEmpty()) {
            progressDialog.setMessage("מוריד קטלוג מוצרים...")
            dbManager.downloadAndLoadProducts(
                onProgress = { message ->
                    runOnUiThread {
                        progressDialog.setMessage(message)
                    }
                },
                onComplete = { success, _ ->
                    progressDialog.dismiss()
                    if (success) {
                        showGuestWelcomeDialog()
                    } else {
                        showGuestModeError()
                    }
                }
            )
        } else {
            progressDialog.dismiss()
            showGuestWelcomeDialog()
        }
    }

    /**
     * הודעת ברוכים הבאים למצב אורח
     */
    private fun showGuestWelcomeDialog() {
        AlertDialog.Builder(this)
            .setTitle("👋 ברוך הבא למצב אורח!")
            .setMessage("""
            במצב אורח תוכל:
            ✅ לצפות בכל הקטלוג
            ✅ לחפש מוצרים
            ✅ ליצור הזמנות
            
            מה שלא יהיה לך:
            ❌ מועדפים מותאמים אישית
            ❌ שמירת היסטוריית הזמנות
            
            💡 טיפ: בקש מהיגייניק קוד כניסה אישי לחוויה מלאה!
        """.trimIndent())
            .setPositiveButton("👍 הבנתי, בוא נתחיל!") { _, _ ->
                recreate() // רענון המסך הראשי
            }
            .setCancelable(false)
            .show()
    }

    /**
     * הודעת שגיאה במצב אורח
     */
    private fun showGuestModeError() {
        AlertDialog.Builder(this)
            .setTitle("❌ שגיאה")
            .setMessage("לא הצלחנו להכין את מצב האורח.\n\nוודא שיש לך חיבור לאינטרנט ונסה שוב.")
            .setPositiveButton("🔄 נסה שוב") { _, _ ->
                setupGuestMode()
            }
            .setNegativeButton("❌ יציאה") { _, _ ->
                finish()
            }
            .show()
    }


    /**
     * בדיקת מועדפים אחרי שהקטלוג מוכן
     */
    private fun checkFavoritesAfterCatalogReady() {
        selectedClientId?.let { clientId ->
            dbManager.autoRefreshCurrentClientFavoritesImproved(clientId) { success, message ->
                if (success && message.contains("עודכנו")) {
                    runOnUiThread {
                        Toast.makeText(this, "🌟 המועדפים שלך עודכנו!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun setupButtons() {
        val btnSettings = findViewById<Button>(R.id.btnSettings)
        btnSettings.setOnClickListener {
            showSettingsMenu()
        }

        val btnShowProducts = findViewById<Button>(R.id.btnShowProducts)
        btnShowProducts.setOnClickListener {
            if (selectedClientId == null) {
                Toast.makeText(this, "שגיאה: לא נמצא לקוח רשום", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, ProductsTableActivity::class.java)
            intent.putExtra("clientId", selectedClientId)
            startActivity(intent)
        }

        val btnShowSelectedProducts = findViewById<Button>(R.id.btnShowSelectedProducts)
        btnShowSelectedProducts.setOnClickListener {
            if (selectedClientId == null) {
                Toast.makeText(this, "שגיאה: לא נמצא לקוח רשום", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, SelectedProductsActivity::class.java)
            intent.putExtra("clientId", selectedClientId)
            startActivity(intent)
        }

        val btnQuoteHistory = findViewById<Button>(R.id.btnQuoteHistory)
        btnQuoteHistory.setOnClickListener {
            if (selectedClientId == null) {
                Toast.makeText(this, "שגיאה: לא נמצא לקוח רשום", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(this, QuoteHistoryActivity::class.java)
            intent.putExtra("clientId", selectedClientId)
            startActivity(intent)
        }
    }

    private fun showFirstTimeDataLoadDialog() {
        AlertDialog.Builder(this)
            .setTitle("🌐 ברוכים הבאים!")
            .setMessage("זו ההפעלה הראשונה שלך.\n\nהאפליקציה תוריד את קטלוג המוצרים העדכני מהענן.\n\nזה ייקח רק כמה שניות...")
            .setPositiveButton("📥 הורד קטלוג") { _, _ ->
                downloadProductsFromCloudWithCallback()
            }
            .setNegativeButton("⏭️ דלג") { _, _ ->
                Toast.makeText(this, "תוכל להוריד את הקטלוג מאוחר יותר מההגדרות", Toast.LENGTH_LONG).show()
            }
            .setCancelable(false)
            .setIcon(android.R.drawable.ic_dialog_info)
            .show()
    }

    private fun downloadProductsFromCloudWithCallback() {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("📥 מוריד קטלוג...")
            .setMessage("מתחבר לענן...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        dbManager.downloadAndLoadProducts(
            onProgress = { message ->
                runOnUiThread {
                    progressDialog.setMessage(message)
                }
            },
            onComplete = { success, message ->
                progressDialog.dismiss()

                if (success) {
                    AlertDialog.Builder(this)
                        .setTitle("✅ הצלחה!")
                        .setMessage("הקטלוג הועלה בהצלחה!\n\n📦 ${message}")
                        .setPositiveButton("👍 מעולה") { _, _ ->
                            checkFavoritesAfterCatalogDownload()
                        }
                        .setIcon(android.R.drawable.ic_dialog_info)
                        .show()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("❌ שגיאה")
                        .setMessage("לא הצלחנו להוריד את הקטלוג:\n\n${message}\n\nתוכל לנסות שוב מההגדרות.")
                        .setPositiveButton("🔧 הגדרות") { _, _ ->
                            showSettingsMenu()
                        }
                        .setNegativeButton("🔄 נסה שוב") { _, _ ->
                            downloadProductsFromCloudWithCallback()
                        }
                        .setNeutralButton("❌ סגור", null)
                        .setIcon(android.R.drawable.ic_dialog_alert)
                        .show()
                }
            }
        )
    }

    private fun checkFavoritesAfterCatalogDownload() {
        selectedClientId?.let { clientId ->
            dbManager.autoRefreshCurrentClientFavoritesImproved(clientId) { success, message ->
                if (success && message.contains("עודכנו")) {
                    runOnUiThread {
                        AlertDialog.Builder(this)
                            .setTitle("🎉 בונוס!")
                            .setMessage("לא רק שהקטלוג הוכן, אלא שגם נמצאו מועדפים שהמנהל הכין עבורך!\n\nהכל מוכן לעבודה!")
                            .setPositiveButton("🛒 צפה במועדפים") { _, _ ->
                                val intent = Intent(this, SelectedProductsActivity::class.java)
                                intent.putExtra("clientId", selectedClientId)
                                startActivity(intent)
                            }
                            .setNegativeButton("👍 מעולה", null)
                            .setIcon(android.R.drawable.ic_dialog_info)
                            .show()
                    }
                }
            }
        }
    }

    private fun downloadProductsFromCloud() {
        val progressDialog = AlertDialog.Builder(this)
            .setTitle("📥 מוריד קטלוג...")
            .setMessage("מתחבר לענן...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        dbManager.downloadAndLoadProducts(
            onProgress = { message ->
                runOnUiThread {
                    progressDialog.setMessage(message)
                }
            },
            onComplete = { success, message ->
                progressDialog.dismiss()

                if (success) {
                    AlertDialog.Builder(this)
                        .setTitle("✅ הצלחה!")
                        .setMessage("הקטלוג הועלה בהצלחה!\n\n📦 ${message}")
                        .setPositiveButton("👍 מעולה", null)
                        .setIcon(android.R.drawable.ic_dialog_info)
                        .show()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("❌ שגיאה")
                        .setMessage("לא הצלחנו להוריד את הקטלוג:\n\n${message}")
                        .setPositiveButton("🔧 הגדרות") { _, _ ->
                            showSettingsMenu()
                        }
                        .setNegativeButton("🔄 נסה שוב") { _, _ ->
                            downloadProductsFromCloud()
                        }
                        .setNeutralButton("❌ סגור", null)
                        .setIcon(android.R.drawable.ic_dialog_alert)
                        .show()
                }
            }
        )
    }

    private fun showSettingsMenu() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_settings_menu, null)

        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        dialogView.findViewById<LinearLayout>(R.id.menuDownloadFromCloud).setOnClickListener {
            dialog.dismiss()
            showCloudDownloadConfirmationDialog()
        }

        dialogView.findViewById<LinearLayout>(R.id.menuEditClient).setOnClickListener {
            dialog.dismiss()
            showEditClientDialog()
        }

        dialogView.findViewById<LinearLayout>(R.id.menuAdminPanel)?.setOnClickListener {
            dialog.dismiss()
            showAdminLoginDialog()
        }

        dialogView.findViewById<LinearLayout>(R.id.menuRefreshMyFavorites)?.setOnClickListener {
            dialog.dismiss()
            refreshMyFavorites()
        }

        dialogView.findViewById<LinearLayout>(R.id.menuAbout).setOnClickListener {
            dialog.dismiss()
            showAboutDialog()
        }

        dialogView.findViewById<LinearLayout>(R.id.menuCancel).setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showEditClientDialog() {
        if (selectedClientId == null) {
            Toast.makeText(this, "שגיאה: לא נמצא לקוח רשום", Toast.LENGTH_SHORT).show()
            return
        }

        val client = clientsList.find { it.id == selectedClientId }
        if (client == null) {
            Toast.makeText(this, "שגיאה: לא נמצאו פרטי לקוח", Toast.LENGTH_SHORT).show()
            return
        }

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_add_client, null)
        val etName = dialogView.findViewById<EditText>(R.id.etClientName)
        val etPhone = dialogView.findViewById<EditText>(R.id.etClientPhone)
        val etEmail = dialogView.findViewById<EditText>(R.id.etClientEmail)

        etName.setText(client.name)
        etPhone.setText(client.phone ?: "")
        etEmail.setText(client.email ?: "")

        AlertDialog.Builder(this)
            .setTitle("✏️ עריכת פרטי לקוח")
            .setView(dialogView)
            .setPositiveButton("💾 שמור שינויים") { _, _ ->
                val name = etName.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                val email = etEmail.text.toString().trim()
                if (name.isNotEmpty()) {
                    dbManager.updateClient(
                        selectedClientId!!,
                        name,
                        if (phone.isEmpty()) null else phone,
                        if (email.isEmpty()) null else email
                    )
                    Toast.makeText(this, "✅ הפרטים עודכנו בהצלחה", Toast.LENGTH_SHORT).show()
                    clientsList = dbManager.getAllClients()
                } else {
                    Toast.makeText(this, "יש להזין שם", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun refreshMyFavorites() {
        if (selectedClientId == null) {
            Toast.makeText(this, "שגיאה: לא נמצא לקוח רשום", Toast.LENGTH_SHORT).show()
            return
        }

        forceFullDataRefresh()
    }

    private fun forceFullDataRefresh() {
        if (selectedClientId == null) {
            Toast.makeText(this, "שגיאה: לא נמצא לקוח רשום", Toast.LENGTH_SHORT).show()
            return
        }

        if (dbManager.isProductsTableEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("📦 קטלוג ריק")
                .setMessage("כדי לבדוק מועדפים, צריך קודם להוריד את קטלוג המוצרים מהענן.\n\nהאם להוריד עכשיו?")
                .setPositiveButton("📥 הורד קטלוג") { _, _ ->
                    downloadProductsFromCloudWithCallback()
                }
                .setNegativeButton("❌ ביטול", null)
                .setIcon(android.R.drawable.ic_dialog_info)
                .show()
            return
        }

        val progressDialog = AlertDialog.Builder(this)
            .setTitle("⏳ ממתין לסנכרון הענן...")
            .setMessage("נותרו 10 שניות...")
            .setCancelable(false)
            .create()
        progressDialog.show()

        var remainingSeconds = 10
        val countdownHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val countdownRunnable = object : Runnable {
            override fun run() {
                remainingSeconds--
                if (remainingSeconds > 0) {
                    progressDialog.setMessage("נותרו $remainingSeconds שניות...")
                    countdownHandler.postDelayed(this, 1000)
                } else {
                    progressDialog.setTitle("🔄 מרענן מועדפים...")
                    progressDialog.setMessage("בודק אם יש מועדפים חדשים...")

                    clearLocalFavoritesCache()

                    dbManager.refreshClientFavoritesFromCloudImproved(
                        selectedClientId!!,
                        onProgress = { message ->
                            runOnUiThread {
                                progressDialog.setMessage(message)
                            }
                        }
                    ) { success, message ->
                        progressDialog.dismiss()

                        if (success && message.contains("עודכנו")) {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("✅ מועדפים עודכנו!")
                                .setMessage("המנהל הכין עבורך מועדפים חדשים!\n\nתוכל עכשיו לראות אותם ולהזמין מהם.")
                                .setPositiveButton("🛒 צפה במועדפים") { _, _ ->
                                    val intent = Intent(this@MainActivity, SelectedProductsActivity::class.java)
                                    intent.putExtra("clientId", selectedClientId)
                                    startActivity(intent)
                                }
                                .setNegativeButton("👍 מעולה", null)
                                .setIcon(android.R.drawable.ic_dialog_info)
                                .show()
                        } else if (success) {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("📭 אין עדכונים")
                                .setMessage("המועדפים שלך כבר מעודכנים או שהמנהל עדיין לא הכין עבורך מועדפים.")
                                .setPositiveButton("👍 הבנתי", null)
                                .setIcon(android.R.drawable.ic_dialog_info)
                                .show()
                        } else {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("❌ שגיאה")
                                .setMessage("לא הצלחנו לבדוק מועדפים:\n\n$message")
                                .setPositiveButton("🔄 נסה שוב") { _, _ ->
                                    forceFullDataRefresh()
                                }
                                .setNegativeButton("❌ סגור", null)
                                .setIcon(android.R.drawable.ic_dialog_alert)
                                .show()
                        }
                    }
                }
            }
        }

        countdownHandler.postDelayed(countdownRunnable, 1000)
    }

    private fun clearLocalFavoritesCache() {
        val prefs = getSharedPreferences("favorites_timestamps", MODE_PRIVATE)
        prefs.edit().clear().apply()

        getSharedPreferences("hygienic_prefs", MODE_PRIVATE)
            .edit()
            .remove("last_favorites_refresh")
            .apply()
    }

    private fun showAdminLoginDialog() {
        val editText = EditText(this).apply {
            hint = "הזן קוד מנהל"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        AlertDialog.Builder(this)
            .setTitle("🔐 כניסה לפאנל מנהל")
            .setMessage("הזן את קוד המנהל:")
            .setView(editText)
            .setPositiveButton("🔓 כניסה") { _, _ ->
                val code = editText.text.toString().trim()
                if (code == "1234") {
                    enterAdminMode()
                } else {
                    Toast.makeText(this, "❌ קוד שגוי", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("❌ ביטול", null)
            .show()
    }

    private fun enterAdminMode() {
        val intent = Intent(this, AdminActivity::class.java)
        startActivity(intent)
        Toast.makeText(this, "🔧 נכנסת לפאנל מנהל", Toast.LENGTH_SHORT).show()
    }

    private fun showCloudDownloadConfirmationDialog() {
        AlertDialog.Builder(this)
            .setTitle("🌐 הורדה מהענן")
            .setMessage("האם אתה בטוח שברצונך להוריד את הקטלוג העדכני מהענן?\n\nפעולה זו תמחק את כל המוצרים הקיימים ותחליף אותם בקטלוג העדכני.")
            .setPositiveButton("📥 כן, הורד") { _, _ ->
                downloadProductsFromCloud()
            }
            .setNegativeButton("❌ ביטול", null)
            .setIcon(android.R.drawable.ic_dialog_info)
            .show()
    }

    private fun showAboutDialog() {
        AlertDialog.Builder(this)
            .setTitle("📱 אודות האפליקציה")
            .setMessage("🏢 מערכת ניהול הזמנות\n" +
                    "🧼 היגייניק מוצרי איכות\n\n" +
                    "📋 תכונות עיקריות:\n" +
                    "• הורדת קטלוג מהענן\n" +
                    "• ניהול לקוחות\n" +
                    "• יצירת הזמנות\n" +
                    "• ייבוא קטלוג מאקסל\n" +
                    "• היסטוריית הזמנות\n" +
                    "• פאנל מנהל\n" +
                    "• מערכת קודי התקנה\n\n" +
                    "🔧 גרסה 2.0.0")
            .setPositiveButton("✅ סגור", null)
            .setIcon(android.R.drawable.ic_dialog_info)
            .show()
    }

    private fun importProductsFromExcel(uri: Uri, dbManager: DatabaseManager) {
        try {
            val progressDialog = AlertDialog.Builder(this)
                .setTitle("⏳ טוען קטלוג...")
                .setMessage("אנא המתן, הקטלוג נטען...")
                .setCancelable(false)
                .create()
            progressDialog.show()

            dbManager.clearAllProducts()
            contentResolver.openInputStream(uri)?.use { inputStream ->
                val workbook = WorkbookFactory.create(inputStream)
                val sheet = workbook.getSheetAt(0)
                if (sheet != null) {
                    readProductsSheet(sheet, dbManager)
                } else {
                    progressDialog.dismiss()
                    Toast.makeText(this, "❌ לא נמצא גיליון תקין", Toast.LENGTH_LONG).show()
                    return
                }
                workbook.close()
                progressDialog.dismiss()

                AlertDialog.Builder(this)
                    .setTitle("✅ ייבוא הושלם!")
                    .setMessage("הקטלוג נטען בהצלחה!\n\n📦 המוצרים נטענו למערכת.")
                    .setPositiveButton("👍 מעולה") { _, _ ->
                        checkFavoritesAfterCatalogDownload()
                    }
                    .setIcon(android.R.drawable.ic_dialog_info)
                    .show()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "❌ שגיאה בייבוא: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun readProductsSheet(sheet: Sheet, dbManager: DatabaseManager) {
        for (row in sheet) {
            if (row.rowNum == 0) continue

            val skuCell = row.getCell(1)
            val sku: String = when (skuCell?.cellType) {
                org.apache.poi.ss.usermodel.CellType.STRING -> skuCell.stringCellValue.trim()
                org.apache.poi.ss.usermodel.CellType.NUMERIC -> {
                    val d = skuCell.numericCellValue
                    if (d == Math.floor(d)) d.toLong().toString() else d.toString()
                }
                else -> skuCell?.toString() ?: ""
            }

            val supplier = row.getCell(2)?.toString() ?: ""
            val category = row.getCell(3)?.toString() ?: ""
            val name = row.getCell(4)?.toString() ?: ""
            val description = row.getCell(5)?.toString() ?: ""
            val unitType = row.getCell(6)?.toString() ?: ""

            val ourPriceStr = row.getCell(7)?.toString()?.replace("₪", "")?.replace(" ", "") ?: "0"
            val ourPrice = ourPriceStr.toDoubleOrNull() ?: 0.0

            val clientApprovedPriceStr = row.getCell(8)?.toString()?.replace("₪", "")?.replace(" ", "") ?: "0"
            val clientApprovedPrice = clientApprovedPriceStr.toDoubleOrNull() ?: 0.0

            val additionalDescription = row.getCell(9)?.toString() ?: ""

            dbManager.insertProduct(
                sku = sku,
                supplier = supplier,
                category = category,
                name = name,
                description = description,
                additionalDescription = additionalDescription,
                unitType = unitType,
                ourPrice = ourPrice,
                clientApprovedPrice = clientApprovedPrice
            )
        }
    }
}