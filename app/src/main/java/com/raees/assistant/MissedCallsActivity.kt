package com.raees.assistant

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Step 8 (v0.1.9, test 64-66): missed calls ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap mein
 * kaam, koi gehra menu nahi. Har missed call aik card hai: kis ne
 * call ki, kab, kitni der, summary text (auto text gaya ya draft
 * bana), aur aik bara "Call back" button (tap par dialer khulta hai).
 *
 * DB calls background thread par, UI runOnUiThread par.
 */
class MissedCallsActivity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var callsContainer: LinearLayout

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
            text = getString(R.string.missed_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        callsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(callsContainer)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        MissedCallHandler.recentMissed(this) { calls ->
            runOnUiThread { showCalls(calls) }
        }
    }

    private fun showCalls(calls: List<CallRecordEntity>) {
        callsContainer.removeAllViews()
        if (calls.isEmpty()) {
            callsContainer.addView(TextView(this).apply {
                text = getString(R.string.missed_no_calls)
                setTextColor(HybridTheme.TEXT_DIM)
                textSize = 15f
                setPadding(0, dp(8), 0, dp(4))
            }.also { FontHelper.applyTo(it) })
            return
        }
        val timeFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.US)
        for (call in calls) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = HybridTheme.glassPanel(this@MissedCallsActivity, HybridTheme.CYAN)
            }
            val who = TextView(this).apply {
                text = if (call.name.isNotBlank()) call.name else CallDetector.maskNumber(call.number)
                setTextColor(HybridTheme.TEXT)
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
            }
            FontHelper.applyTo(who)
            card.addView(who)
            val whenText = TextView(this).apply {
                text = timeFormat.format(Date(call.time))
                setTextColor(HybridTheme.TEXT_DIM)
                textSize = 14f
            }
            FontHelper.applyTo(whenText)
            card.addView(whenText)
            val durationText = TextView(this).apply {
                text = "Duration: ${call.durationSec}s"
                setTextColor(HybridTheme.TEXT_DIM)
                textSize = 14f
            }
            FontHelper.applyTo(durationText)
            card.addView(durationText)
            if (call.summary.isNotBlank()) {
                val summary = TextView(this).apply {
                    text = call.summary
                    setTextColor(HybridTheme.TEXT)
                    textSize = 15f
                    setPadding(0, dp(6), 0, dp(4))
                }
                FontHelper.applyTo(summary)
                card.addView(summary)
            }
            val callbackBtn = Button(this).apply {
                text = getString(R.string.missed_callback)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@MissedCallsActivity, Color.parseColor("#22E584"))
                setTextColor(Color.parseColor("#22E584"))
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${call.number}"))
                    val ok = IntentHelper.safeStart(this@MissedCallsActivity, intent)
                    Log.d("RaeesMissedCall", "MISSED-CALLBACK-OK number=${CallDetector.maskNumber(call.number)} opened=$ok")
                    if (!ok) {
                        Log.d("RaeesMissedCall", "MISSED-CALLBACK-FAIL: dialer nahi khula")
                    }
                }
            }
            card.addView(callbackBtn)
            callsContainer.addView(card)
            // Cards ke beech thori jagah.
            callsContainer.addView(TextView(this).apply {
                text = ""
                textSize = 6f
            })
        }
    }
}
