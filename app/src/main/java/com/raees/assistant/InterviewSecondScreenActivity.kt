package com.raees.assistant

import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Step 9 (v0.1.9, Full Plan Section 2 G.32, test 69): interview
 * second screen.
 *
 * Interview mein Raees doosri screen hota hai: sawal sunta hai
 * (mic se, ya likha hua), draft jawab screen par dikhata hai, aur
 * khud kabhi nahi bolta — jawab user khud parh kar bolta hai.
 *
 * Is screen par TTS kabhi nahi chalta (TTS engine ka speak yahan
 * kahin nahi hai). Yehi test 69 ki shart hai: draft dikhe, Raees
 * khud na bole.
 *
 * Sawal teen raste se aata hai:
 * - Test hook (TestHookReceiver cmd=interview action=ask, sirf debug
 *   build): sawal intent extra mein aata hai, draft fori banta hai.
 * - Mic: "Suno" dabao, Vosk sunta hai (x86 emulator par Vosk nahi
 *   chalta, wahan saaf likha aata hai ke mic nahi chal raha).
 * - Type: sawal likh kar "Draft banao" dabao.
 *
 * Draft LiteBrain se banta hai (offline brain, phone par hi).
 * GUI rule Section 12: aik screen, aik kaam (sawal + draft), bara
 * text, aik bara button, koi deep menu nahi.
 */
class InterviewSecondScreenActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "RaeesInterview"
    }

    private lateinit var questionText: TextView
    private lateinit var draftText: TextView
    private lateinit var messageText: TextView
    private lateinit var questionInput: EditText
    private var voskHelper: VoskHelper? = null
    private var listening: Boolean = false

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
            text = getString(R.string.interview_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        val hintText = TextView(this).apply {
            text = getString(R.string.interview_hint)
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 16f
            setPadding(0, dp(8), 0, dp(8))
        }
        FontHelper.applyTo(hintText)
        column.addView(hintText)

        val questionLabel = TextView(this).apply {
            text = getString(R.string.interview_question_label)
            setTextColor(HybridTheme.CYAN)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(questionLabel)
        column.addView(questionLabel)

        questionText = TextView(this).apply {
            text = getString(R.string.interview_no_question)
            setTextColor(HybridTheme.TEXT)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(12))
        }
        FontHelper.applyTo(questionText)
        column.addView(questionText)

        questionInput = EditText(this).apply {
            hint = getString(R.string.interview_type_hint)
            setTextColor(HybridTheme.TEXT)
            setHintTextColor(HybridTheme.TEXT_DIM)
            textSize = 18f
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = HybridTheme.glassPanel(this@InterviewSecondScreenActivity, HybridTheme.CYAN)
        }
        FontHelper.applyTo(questionInput)
        column.addView(questionInput)

        val listenBtn = Button(this).apply {
            text = getString(R.string.interview_listen)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@InterviewSecondScreenActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            setOnClickListener {
                HapticHelper.confirm(this)
                startListening()
            }
        }
        FontHelper.applyTo(listenBtn)
        column.addView(listenBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        val draftBtn = Button(this).apply {
            text = getString(R.string.interview_make_draft)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@InterviewSecondScreenActivity, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            setOnClickListener {
                HapticHelper.confirm(this)
                val typed = questionInput.text.toString().trim()
                if (typed.isNotBlank()) {
                    askQuestion(typed)
                } else {
                    messageText.text = getString(R.string.interview_type_first)
                }
            }
        }
        FontHelper.applyTo(draftBtn)
        column.addView(draftBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        val draftLabel = TextView(this).apply {
            text = getString(R.string.interview_draft_label)
            setTextColor(HybridTheme.CYAN)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        }
        FontHelper.applyTo(draftLabel)
        column.addView(draftLabel)

        draftText = TextView(this).apply {
            text = getString(R.string.interview_no_draft)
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
            text = getString(R.string.interview_close)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@InterviewSecondScreenActivity, HybridTheme.RED)
            setTextColor(HybridTheme.RED)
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

        val asked = intent?.getStringExtra("question").orEmpty()
        if (asked.isNotBlank()) {
            askQuestion(asked)
        }
    }

    override fun onDestroy() {
        try {
            voskHelper?.stopListening()
        } catch (e: Exception) {
        }
        listening = false
        super.onDestroy()
    }

    /** Mic se sawal suno. Vosk na chale to saaf batao, crash nahi. */
    private fun startListening() {
        if (listening) return
        val helper = VoskHelper(this)
        voskHelper = helper
        if (!helper.isVoskUsable()) {
            messageText.text = getString(R.string.interview_mic_off)
            Log.d(TAG, "Vosk usable nahi, sawal likh kar bhejein")
            return
        }
        listening = true
        messageText.text = getString(R.string.interview_listening)
        try {
            helper.startListening(false, object : VoskHelper.Listener {
                override fun onPartial(text: String, level: Float) {
                }

                override fun onFinal(text: String) {
                    listening = false
                    if (text.isNotBlank()) {
                        runOnUiThread { askQuestion(text) }
                    } else {
                        runOnUiThread {
                            messageText.text = getString(R.string.interview_not_heard)
                        }
                    }
                }

                override fun onError(message: String) {
                    listening = false
                    Log.d(TAG, "Vosk error: $message")
                    runOnUiThread {
                        messageText.text = getString(R.string.interview_mic_error)
                    }
                }
            })
        } catch (e: Exception) {
            listening = false
            Log.d(TAG, "startListening failed: ${e.message}")
            messageText.text = getString(R.string.interview_mic_error)
        }
    }

    /**
     * Sawal ka draft banao aur screen par dikhao. Raees khud nahi
     * bolta: yahan TTS kahin nahi chalta, sirf draft dikhta hai.
     */
    private fun askQuestion(question: String) {
        questionText.text = question
        draftText.text = getString(R.string.interview_drafting)
        messageText.text = ""
        Thread {
            val draft = try {
                LiteBrain.reply(this, question, emptyList())
            } catch (e: Exception) {
                Log.d(TAG, "draft failed: ${e.message}")
                ""
            }
            runOnUiThread {
                draftText.text = draft.ifBlank {
                    getString(R.string.interview_draft_failed)
                }
                Log.d(TAG, "interview draft shown len=${draftText.text.length}")
                Log.d(TAG, "interview: TTS nahi, sirf draft")
            }
        }.start()
    }
}
