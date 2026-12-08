package com.raees.assistant

import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Step 14 (v0.1.9, test 39-90 + 106-127 final polish): final
 * polish ki aik screen — har feature ka voice check,
 * performance aur battery check, stability check, backup
 * verify (Stage 4 + Stage 5 ki nayi tables) aur release prep.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. Paanch hisse hain, sab aik hi
 * scroll mein. File, DB aur Keystore ka kaam background thread
 * par, UI runOnUiThread par (Step13Activity wala pattern).
 *
 * R.string.step14_* strings wiring mein strings.xml mein
 * judenge (is waqt shared files ko haath nahi lagana).
 */
class Step14Activity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var voiceResultView: TextView
    private lateinit var perfResultView: TextView
    private lateinit var stabilityResultView: TextView
    private lateinit var backupResultView: TextView
    private lateinit var releaseResultView: TextView

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun sectionTitle(label: String): TextView {
        val view = TextView(this).apply {
            text = label
            setTextColor(HybridTheme.CYAN)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        }
        FontHelper.applyTo(view)
        return view
    }

    private fun bigButton(label: String, color: Int, onTap: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@Step14Activity, color)
            setTextColor(color)
            setOnClickListener {
                HapticHelper.confirm(this)
                onTap()
            }
        }
        FontHelper.applyTo(button)
        return button
    }

    private fun resultView(): TextView {
        val view = TextView(this).apply {
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
            setPadding(0, dp(4), 0, dp(8))
        }
        FontHelper.applyTo(view)
        return view
    }

    /** Background thread par kaam karo, natija UI par dikhao. */
    private fun runBg(work: () -> String, show: TextView) {
        Thread {
            val line = try {
                work()
            } catch (e: Exception) {
                "Kaam nahi hua: ${e.message}"
            }
            runOnUiThread { show.text = line }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("RaeesStep14", "step14 screen khuli")
        val root = ScrollView(this).apply {
            setBackgroundColor(HybridTheme.BG)
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column)
        setContentView(root)

        val headingView = TextView(this).apply {
            text = getString(R.string.step14_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(headingView)
        column.addView(headingView)

        // ---------- Voice check ----------
        column.addView(sectionTitle(getString(R.string.step14_voice_title)))
        voiceResultView = resultView()
        column.addView(voiceResultView)
        column.addView(bigButton(getString(R.string.step14_voice_check), HybridTheme.CYAN) {
            voiceResultView.text = getString(R.string.step14_running)
            runBg({ FinalPolish.voiceSummary(this) }, voiceResultView)
        })

        // ---------- Performance + battery ----------
        column.addView(sectionTitle(getString(R.string.step14_perf_title)))
        perfResultView = resultView()
        column.addView(perfResultView)
        column.addView(bigButton(getString(R.string.step14_perf_check), HybridTheme.CYAN) {
            perfResultView.text = getString(R.string.step14_running)
            runBg({ FinalPolish.performanceText(this) }, perfResultView)
        })

        // ---------- Stability ----------
        column.addView(sectionTitle(getString(R.string.step14_stability_title)))
        stabilityResultView = resultView()
        column.addView(stabilityResultView)
        column.addView(bigButton(getString(R.string.step14_stability_check), HybridTheme.CYAN) {
            stabilityResultView.text = getString(R.string.step14_running)
            runBg({ FinalPolish.stabilityText(this) }, stabilityResultView)
        })

        // ---------- Backup verify ----------
        column.addView(sectionTitle(getString(R.string.step14_backup_title)))
        backupResultView = resultView()
        column.addView(backupResultView)
        column.addView(bigButton(getString(R.string.step14_backup_check), HybridTheme.CYAN) {
            backupResultView.text = getString(R.string.step14_running)
            runBg({ FinalPolish.backupCheckText(this) }, backupResultView)
        })

        // ---------- Release prep ----------
        column.addView(sectionTitle(getString(R.string.step14_release_title)))
        releaseResultView = resultView()
        column.addView(releaseResultView)
        column.addView(bigButton(getString(R.string.step14_release_check), HybridTheme.GOLD) {
            releaseResultView.text = FinalPolish.releaseText()
        })

        column.addView(bigButton(getString(R.string.step14_close), HybridTheme.GOLD) {
            finish()
        })
    }
}
