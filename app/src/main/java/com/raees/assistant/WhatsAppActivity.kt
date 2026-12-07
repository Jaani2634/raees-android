package com.raees.assistant

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Step 8 (v0.1.9, test 60-63): WhatsApp auto-reply ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap mein
 * kaam, koi gehra menu nahi. Char hisse hain, sab aik hi scroll mein:
 * - Bara on/off switch (default OFF, allowlist par hi auto send).
 * - Trusted circle: contacts, level, jodein/hataein.
 * - Reply log: har faisla (auto send, draft, switch off, sensitive).
 * - Pending drafts: Approve/Reject (Approve se pehle kuch nahi jata).
 *
 * DB calls background thread par, UI runOnUiThread par.
 */
class WhatsAppActivity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var autoSwitch: Switch
    private lateinit var circleContainer: LinearLayout
    private lateinit var logContainer: LinearLayout
    private lateinit var draftContainer: LinearLayout

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            text = getString(R.string.whatsapp_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        // ---------- Bara on/off switch ----------
        val switchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val switchLabel = TextView(this).apply {
            text = getString(R.string.whatsapp_auto_reply)
            setTextColor(HybridTheme.TEXT)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        FontHelper.applyTo(switchLabel)
        switchRow.addView(switchLabel)
        autoSwitch = Switch(this).apply {
            isChecked = WhatsAppReplyService.isEnabled(this@WhatsAppActivity)
            minWidth = 0
            setOnCheckedChangeListener { _, checked ->
                HapticHelper.confirm(this)
                WhatsAppReplyService.setEnabled(this@WhatsAppActivity, checked)
                refresh()
            }
        }
        switchRow.addView(autoSwitch)
        column.addView(switchRow)
        val hint = TextView(this).apply {
            text = getString(R.string.whatsapp_auto_reply_hint)
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 14f
        }
        FontHelper.applyTo(hint)
        column.addView(hint)

        // ---------- Trusted circle ----------
        column.addView(sectionTitle(getString(R.string.whatsapp_trusted_title)))
        circleContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(circleContainer)
        val addBtn = Button(this).apply {
            text = getString(R.string.whatsapp_add_contact)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@WhatsAppActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                showAddContactDialog()
            }
        }
        column.addView(addBtn)

        // ---------- Reply log ----------
        column.addView(sectionTitle(getString(R.string.whatsapp_log_title)))
        logContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(logContainer)

        // ---------- Pending drafts ----------
        column.addView(sectionTitle(getString(R.string.whatsapp_drafts_title)))
        draftContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(draftContainer)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.GOLD)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(6))
        }.also { FontHelper.applyTo(it) }
    }

    private fun refresh() {
        autoSwitch.isChecked = WhatsAppReplyService.isEnabled(this)
        TrustedCircle.allContacts(this) { contacts ->
            runOnUiThread { showContacts(contacts) }
        }
        WhatsAppReplyService.recentLogs(this) { logs ->
            runOnUiThread { showLogs(logs) }
        }
        DraftStore.pending(this) { drafts ->
            val waDrafts = drafts.filter {
                it.appPackage == "com.whatsapp" || it.appPackage == "com.whatsapp.w4b"
            }
            runOnUiThread { showDrafts(waDrafts) }
        }
    }

    private fun showContacts(contacts: List<TrustedContactEntity>) {
        circleContainer.removeAllViews()
        if (contacts.isEmpty()) {
            circleContainer.addView(emptyText(getString(R.string.whatsapp_no_contacts)))
            return
        }
        for (contact in contacts) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(4), 0, dp(4))
            }
            val label = TextView(this).apply {
                text = "${contact.name} (${levelLabel(contact.level)})"
                setTextColor(HybridTheme.TEXT)
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            FontHelper.applyTo(label)
            row.addView(label)
            val levelBtn = Button(this).apply {
                text = levelLabel(if (contact.level == 1) 2 else 1)
                textSize = 14f
                background = HybridTheme.glassPanel(this@WhatsAppActivity, HybridTheme.GOLD)
                setTextColor(HybridTheme.GOLD)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    TrustedCircle.setLevel(this@WhatsAppActivity, contact.id, if (contact.level == 1) 2 else 1) {
                        runOnUiThread { refresh() }
                    }
                }
            }
            row.addView(levelBtn)
            val removeBtn = Button(this).apply {
                text = "X"
                textSize = 14f
                background = HybridTheme.glassPanel(this@WhatsAppActivity, HybridTheme.RED)
                setTextColor(HybridTheme.RED)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    TrustedCircle.removeContact(this@WhatsAppActivity, contact.id) {
                        runOnUiThread { refresh() }
                    }
                }
            }
            row.addView(removeBtn)
            circleContainer.addView(row)
        }
    }

    private fun showLogs(logs: List<WhatsAppReplyLogEntity>) {
        logContainer.removeAllViews()
        if (logs.isEmpty()) {
            logContainer.addView(emptyText(getString(R.string.whatsapp_no_logs)))
            return
        }
        val timeFormat = SimpleDateFormat("hh:mm a", Locale.US)
        for (log in logs) {
            val row = TextView(this).apply {
                text = "${log.senderName} - ${decisionLabel(log.decision)} - " +
                    timeFormat.format(Date(log.time))
                setTextColor(HybridTheme.TEXT)
                textSize = 15f
                setPadding(0, dp(3), 0, dp(3))
            }
            FontHelper.applyTo(row)
            logContainer.addView(row)
        }
    }

    private fun showDrafts(drafts: List<DraftEntity>) {
        draftContainer.removeAllViews()
        if (drafts.isEmpty()) {
            draftContainer.addView(emptyText(getString(R.string.whatsapp_no_drafts)))
            return
        }
        for (draft in drafts) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(4), 0, dp(8))
            }
            val sender = TextView(this).apply {
                text = "${draft.sender}: ${draft.incomingText}"
                setTextColor(HybridTheme.TEXT)
                textSize = 15f
            }
            FontHelper.applyTo(sender)
            row.addView(sender)
            val reply = TextView(this).apply {
                text = draft.text.ifBlank { "..." }
                setTextColor(HybridTheme.TEXT_DIM)
                textSize = 14f
            }
            FontHelper.applyTo(reply)
            row.addView(reply)
            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val approveBtn = Button(this).apply {
                text = getString(R.string.whatsapp_approve)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@WhatsAppActivity, Color.parseColor("#22E584"))
                setTextColor(Color.parseColor("#22E584"))
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    DraftStore.approveAndSend(this@WhatsAppActivity, draft.id) { _, _ ->
                        runOnUiThread { refresh() }
                    }
                }
            }
            btnRow.addView(approveBtn)
            val rejectBtn = Button(this).apply {
                text = getString(R.string.whatsapp_reject)
                textSize = 15f
                background = HybridTheme.glassPanel(this@WhatsAppActivity, HybridTheme.RED)
                setTextColor(HybridTheme.RED)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    DraftStore.reject(this@WhatsAppActivity, draft.id) {
                        runOnUiThread { refresh() }
                    }
                }
            }
            btnRow.addView(rejectBtn)
            row.addView(btnRow)
            draftContainer.addView(row)
        }
    }

    private fun emptyText(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 15f
            setPadding(0, dp(4), 0, dp(4))
        }.also { FontHelper.applyTo(it) }
    }

    private fun levelLabel(level: Int): String {
        return if (level == TrustedCircle.LEVEL_FAMILY) {
            getString(R.string.whatsapp_level1)
        } else {
            getString(R.string.whatsapp_level2)
        }
    }

    private fun decisionLabel(decision: String): String {
        return when (decision) {
            "auto_send" -> getString(R.string.whatsapp_sent)
            "switch_off" -> getString(R.string.whatsapp_switch_off)
            "blocked_sensitive" -> getString(R.string.whatsapp_sensitive)
            else -> getString(R.string.whatsapp_draft_only)
        }
    }

    private fun showAddContactDialog() {
        val nameInput = EditText(this).apply {
            hint = getString(R.string.whatsapp_name_hint)
            textSize = 16f
        }
        val numberInput = EditText(this).apply {
            hint = getString(R.string.whatsapp_number_hint)
            textSize = 16f
            inputType = android.text.InputType.TYPE_CLASS_PHONE
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(nameInput)
            addView(numberInput)
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.whatsapp_add_contact))
            .setView(form)
            .setPositiveButton(getString(R.string.whatsapp_level1)) { _, _ ->
                addContactFromForm(nameInput.text.toString(), numberInput.text.toString(), 1)
            }
            .setNeutralButton(getString(R.string.whatsapp_level2)) { _, _ ->
                addContactFromForm(nameInput.text.toString(), numberInput.text.toString(), 2)
            }
            .setNegativeButton(getString(R.string.whatsapp_cancel), null)
            .show()
    }

    private fun addContactFromForm(name: String, number: String, level: Int) {
        if (name.isBlank() || number.isBlank()) {
            Log.d("RaeesWhatsApp", "WA-ADD-FAILED: naam ya number khaali hai")
            return
        }
        TrustedCircle.addContact(this, name, number, level) { id ->
            Log.d("RaeesWhatsApp", "WA-ADD-OK id=$id name=$name level=$level")
            runOnUiThread { refresh() }
        }
    }
}
