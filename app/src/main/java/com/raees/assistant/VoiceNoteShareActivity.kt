package com.raees.assistant

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Step 9 (v0.1.9, Full Plan Section 2 G.33, test 70): voice note
 * share screen.
 *
 * Do raste se khulti hai:
 * - Share: kisi app se voice note share karo (ACTION_SEND, audio/*)
 *   to ye activity khulti hai, audio transcribe hoti hai, draft
 *   banta hai, audio delete ho jati hai, aur screen par sirf text
 *   summary + draft dikhta hai.
 * - Test hook: draft_id extra se khulti hai (draft pehle se bana
 *   hota hai), sirf summary dikhati hai.
 *
 * Screen par audio nahi rehti, sirf text: transcript summary aur
 * draft jawab. Draft sirf tayyar hota hai — send sirf user ke
 * Approve ke baad (DraftStore wala rasta), khud kuch nahi jata.
 *
 * GUI rule Section 12: aik screen, aik kaam (voice note ki summary),
 * bara text, aik bara button, koi deep menu nahi.
 */
class VoiceNoteShareActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "RaeesVoiceNote"
    }

    private lateinit var summaryText: TextView
    private lateinit var draftText: TextView
    private lateinit var messageText: TextView

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "opened")
        val root = ScrollView(this).apply {
            setBackgroundColor(HybridTheme.BG)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column)
        setContentView(root)

        val title = TextView(this).apply {
            text = getString(R.string.voicenote_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        val summaryLabel = TextView(this).apply {
            text = getString(R.string.voicenote_summary_label)
            setTextColor(HybridTheme.CYAN)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        }
        FontHelper.applyTo(summaryLabel)
        column.addView(summaryLabel)

        summaryText = TextView(this).apply {
            text = getString(R.string.voicenote_waiting)
            setTextColor(HybridTheme.TEXT)
            textSize = 18f
            setPadding(0, 0, 0, dp(12))
        }
        FontHelper.applyTo(summaryText)
        column.addView(summaryText)

        val draftLabel = TextView(this).apply {
            text = getString(R.string.voicenote_draft_label)
            setTextColor(HybridTheme.CYAN)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        }
        FontHelper.applyTo(draftLabel)
        column.addView(draftLabel)

        draftText = TextView(this).apply {
            text = ""
            setTextColor(HybridTheme.TEXT)
            textSize = 18f
            setPadding(0, 0, 0, dp(12))
        }
        FontHelper.applyTo(draftText)
        column.addView(draftText)

        messageText = TextView(this).apply {
            text = ""
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 14f
        }
        FontHelper.applyTo(messageText)
        column.addView(messageText)

        val closeBtn = Button(this).apply {
            text = getString(R.string.voicenote_close)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@VoiceNoteShareActivity, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            setOnClickListener {
                HapticHelper.confirm(this)
                finish()
            }
        }
        FontHelper.applyTo(closeBtn)
        column.addView(closeBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        val draftId = intent?.getLongExtra("draft_id", -1L) ?: -1L
        if (draftId > 0) {
            loadDraft(draftId)
            return
        }
        val uri: Uri? = if (Intent.ACTION_SEND == intent?.action) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } else {
            null
        }
        if (uri == null) {
            summaryText.text = getString(R.string.voicenote_no_audio)
            return
        }
        val testTranscript = intent?.getStringExtra("test_transcript")
        VoiceNoteShareHandler.handleSharedAudio(this, uri, testTranscript) { result ->
            runOnUiThread {
                if (result.error != null) {
                    summaryText.text = result.error
                    Log.d(TAG, "voicenote screen error: ${result.error}")
                } else {
                    summaryText.text = result.transcript
                    draftText.text = result.draft
                    Log.d(TAG, "voicenote screen draft id=${result.draftId}")
                }
            }
        }
    }

    /** Draft DB se parh kar dikhao (transcript summary + draft). */
    private fun loadDraft(draftId: Long) {
        Thread {
            val draft = try {
                RaeesDatabase.get(this).draftDao().byId(draftId)
            } catch (e: Exception) {
                Log.d(TAG, "load draft failed: ${e.message}")
                null
            }
            runOnUiThread {
                if (draft == null) {
                    summaryText.text = getString(R.string.voicenote_no_audio)
                } else {
                    summaryText.text = draft.incomingText
                    draftText.text = draft.text
                    Log.d(TAG, "voicenote screen draft id=$draftId")
                }
            }
        }.start()
    }
}
