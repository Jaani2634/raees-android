package com.raees.assistant

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Step 7 (v0.1.9, Section 11.4 aur 11.8): KeyStatus screen.
 *
 * Server dashboard Key Manager ki status app mein dikhati hai:
 * har key green ya red, masked value (pehle 4 + aakhri 2), test
 * ka aakhri natija, aur har configured key ke sath Test aur Reset
 * button. Key ki poori value kahin nahi dikhti, kabhi log mein
 * nahi likhi jati.
 *
 * Reset dabao to pehle Urdu confirm aaye ("Kya waqai ye key delete
 * karni hai? Purani key wapas nahi aayegi."), phir server par
 * delete ho. Delete ke baad status red aur app offline mode mein.
 * Key missing ho to Urdu mein saaf bataye ke kaun si key chahiye.
 * Server se rabta na ho to saaf message, crash nahi, error loop nahi.
 *
 * Test mode (sirf TestHookReceiver, debug build): server se rabta
 * nahi, demo rows dikhti hain. Is mein Delete row ko fori hata deta
 * hai aur Test hamesha fail batata hai, taake emulator mein delete
 * aur test-fail ka flow test ho sake. Screen par saaf likha hota
 * hai ke ye test mode hai.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. DB/network background thread par,
 * UI runOnUiThread par.
 */
class KeyStatusActivity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var rowsContainer: LinearLayout
    private lateinit var messageText: TextView
    private var testMode: Boolean = false
    private var rows: List<KeyStatus.KeyRow> = emptyList()
    private var autoDeleteKind: String = ""

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        testMode = intent?.getBooleanExtra("test_mode", false) ?: false
        autoDeleteKind = intent?.getStringExtra("auto_delete_kind").orEmpty()
        Log.d("RaeesKeyStatus", "opened test_mode=$testMode")
        val root = ScrollView(this).apply {
            setBackgroundColor(HybridTheme.BG)
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column)
        setContentView(root)

        val title = TextView(this).apply {
            text = getString(R.string.keystatus_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        messageText = bodyText("")
        column.addView(messageText)

        rowsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(rowsContainer)

        // Nayi key sirf dashboard se paste hoti hai (app mein key
        // paste karne ki jagah nahi). Button dashboard kholta hai.
        val dashBtn = Button(this).apply {
            text = getString(R.string.keystatus_dashboard)
            // Step 7 fix round 1 (cosmetic, run #138): 16sp par all-caps
            // text pill se bahar nikal raha tha. 14sp + poori chaudi
            // button par text andar rehta hai.
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@KeyStatusActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(TokenStore.DEFAULT_SERVER))
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    startActivity(i)
                } catch (e: Exception) {
                    Log.d("RaeesKeyStatus", "dashboard open failed: ${e.message}")
                }
            }
        }
        FontHelper.applyTo(dashBtn)
        // Step 7 fix round 1 (cosmetic): WRAP_CONTENT par lamba all-caps
        // text pill se bahar nikal raha tha, is liye ye button poori
        // chaudi hai (TEST/RESET wale chhote buttons wese hi hain).
        column.addView(dashBtn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        loadRows()
    }

    private fun loadRows() {
        if (testMode) {
            rows = KeyStatus.testModeRows()
            renderRows()
            maybeAutoDelete()
            return
        }
        messageText.text = "Status parh raha hun"
        KeyStatus.fetch(this) { fetched ->
            runOnUiThread {
                if (fetched == null) {
                    messageText.text = "Server se rabta nahi hua, offline mode mein chal raha hun"
                    rows = emptyList()
                    renderRows()
                    return@runOnUiThread
                }
                rows = fetched
                renderRows()
                maybeAutoDelete()
            }
        }
    }

    private fun maybeAutoDelete() {
        if (autoDeleteKind.isBlank()) return
        val row = rows.firstOrNull { it.kind == autoDeleteKind } ?: return
        autoDeleteKind = ""
        showDeleteConfirm(row)
    }

    private fun renderRows() {
        rowsContainer.removeAllViews()
        if (testMode) {
            val banner = bodyText(getString(R.string.keystatus_testmode))
            rowsContainer.addView(banner)
        }
        if (rows.isEmpty()) {
            rowsContainer.addView(bodyText("Koi key nahi mili"))
        }
        for (row in rows) {
            rowsContainer.addView(rowView(row))
        }
        val missing = KeyStatus.missingMessage(rows)
        messageText.text = if (missing.isNotBlank()) {
            missing
        } else if (rows.isNotEmpty()) {
            "Sab keys theek hain"
        } else {
            messageText.text.toString()
        }
    }

    private fun rowView(row: KeyStatus.KeyRow): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val label = TextView(this).apply {
            text = row.label
            setTextColor(HybridTheme.GOLD)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(label)
        box.addView(label)

        val status = TextView(this).apply {
            text = if (row.configured) getString(R.string.keystatus_ok) else getString(R.string.keystatus_missing)
            setTextColor(if (row.configured) android.graphics.Color.parseColor("#22E584") else android.graphics.Color.parseColor("#FF6B6B"))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(status)
        box.addView(status)

        if (row.configured && row.masked.isNotBlank()) {
            box.addView(bodyText(row.masked))
        }
        if (row.testMessage.isNotBlank()) {
            val testLine = if (row.testOk == true) "Test pass: ${row.testMessage}" else "Test fail: ${row.testMessage}"
            box.addView(bodyText(testLine))
        }
        if (row.testTime.isNotBlank()) {
            box.addView(bodyText("Aakhri test: ${row.testTime}"))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val testBtn = Button(this).apply {
            text = getString(R.string.keystatus_test)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@KeyStatusActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                onTestTapped(row)
            }
        }
        FontHelper.applyTo(testBtn)
        btnRow.addView(testBtn, buttonParams())

        if (row.configured) {
            val resetBtn = Button(this).apply {
                text = getString(R.string.keystatus_reset)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@KeyStatusActivity, HybridTheme.GOLD)
                setTextColor(HybridTheme.GOLD)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    showDeleteConfirm(row)
                }
            }
            FontHelper.applyTo(resetBtn)
            btnRow.addView(resetBtn, buttonParams())
        }
        box.addView(btnRow)
        return box
    }

    /**
     * Test button: app ke paas key ki value nahi hoti, is liye
     * provider ko dobara test nahi kar sakta. Live mode mein
     * server se status dobara parh kar aakhri test dikhata hai.
     * Test mode mein (server nahi) saaf fail batata hai aur kuch
     * save nahi karta, purani row wesi hi rehti hai (item 120).
     */
    private fun onTestTapped(row: KeyStatus.KeyRow) {
        if (testMode) {
            Log.d("RaeesKeyStatus", "test test-mode fail kind=${row.kind}")
            messageText.text = "Test fail: server se rabta nahi hua, key save nahi hui"
            return
        }
        messageText.text = "Status dobara parh raha hun"
        KeyStatus.fetch(this) { fetched ->
            runOnUiThread {
                if (fetched == null) {
                    messageText.text = "Server se rabta nahi hua, offline mode mein chal raha hun"
                    return@runOnUiThread
                }
                rows = fetched
                renderRows()
                val found = fetched.firstOrNull { it.kind == row.kind }
                messageText.text = if (found != null && found.testMessage.isNotBlank()) {
                    "Aakhri test: ${found.testMessage}"
                } else {
                    "Status dobara parh li"
                }
            }
        }
    }

    /** Reset: pehle Urdu confirm, phir hi delete. */
    private fun showDeleteConfirm(row: KeyStatus.KeyRow) {
        DialogHelper.builder(this)
            .setTitle("Key delete karein?")
            .setMessage("Kya waqai ye key delete karni hai? Purani key wapas nahi aayegi.")
            .setPositiveButton("Delete karein") { _, _ ->
                deleteRow(row)
            }
            .setNegativeButton("Radd karein", null)
            .show()
    }

    private fun deleteRow(row: KeyStatus.KeyRow) {
        if (testMode) {
            Log.d("RaeesKeyStatus", "delete test-mode kind=${row.kind}")
            rows = rows.map {
                if (it.kind == row.kind) {
                    it.copy(configured = false, masked = "", testOk = false, testMessage = "Key delete kar di gayi hai.")
                } else {
                    it
                }
            }
            renderRows()
            messageText.text = "Key delete ho gayi, offline mode mein chal raha hun"
            return
        }
        messageText.text = "Key delete ho rahi hai"
        KeyStatus.deleteKey(this, row.kind) { ok, msg ->
            runOnUiThread {
                if (ok) {
                    Log.d("RaeesKeyStatus", "delete ok kind=${row.kind}")
                    messageText.text = "$msg Offline mode mein chal raha hun"
                    loadRows()
                } else {
                    Log.d("RaeesKeyStatus", "delete failed kind=${row.kind}")
                    messageText.text = msg
                }
            }
        }
    }

    private fun bodyText(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(android.graphics.Color.parseColor("#E8F4F8"))
            textSize = 16f
        }.also { FontHelper.applyTo(it) }
    }

    private fun buttonParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(8)
            marginEnd = dp(8)
        }
    }
}
