package com.raees.assistant

import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Step 4 (v0.1.9): routines aur modes ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap mein
 * kaam, koi gehra menu nahi. Teen hisse hain, sab aik hi scroll mein:
 * - Tajweez: pending suggestions, confidence ke sath, "Haan, banao"
 *   aur "Nahi" button (2 tap: kholo, dabao).
 * - Meri routines: ban hui routines ki list.
 * - Modes: Neend, Kaam, Gaadi — bara button, tap par on/off.
 *
 * DND ki ijazat na ho to Neend mode par hint dikhta hai (permission
 * Settings se milti hai, app khud nahi mangta).
 */
class RoutinesActivity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var suggestContainer: LinearLayout
    private lateinit var routineContainer: LinearLayout
    private lateinit var modeContainer: LinearLayout
    private lateinit var dndHint: TextView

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
            text = getString(R.string.routines_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        column.addView(sectionTitle(getString(R.string.routines_suggest_title)))
        suggestContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(suggestContainer)

        column.addView(sectionTitle(getString(R.string.routines_mine_title)))
        routineContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(routineContainer)

        column.addView(sectionTitle(getString(R.string.routines_modes_title)))
        modeContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(modeContainer)

        dndHint = TextView(this).apply {
            text = getString(R.string.routines_mode_dnd_hint)
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 14f
            setPadding(0, dp(8), 0, 0)
            visibility = android.view.View.GONE
        }
        FontHelper.applyTo(dndHint)
        column.addView(dndHint)

        ModesManager.applyToActivity(this)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.CYAN)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(8))
            FontHelper.applyTo(this)
        }
    }

    private fun bodyText(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
            setPadding(0, dp(4), 0, dp(4))
            FontHelper.applyTo(this)
        }
    }

    private fun refresh() {
        Thread {
            try {
                val suggestions = RoutineSuggester.pending(this)
                val routines = RaeesDatabase.get(this).routineDao().enabled()
                val modes = ModesManager.listModes(this)
                val dndOk = ModesManager.hasDndAccess(this)
                runOnUiThread {
                    buildSuggestions(suggestions)
                    buildRoutines(routines)
                    buildModes(modes)
                    dndHint.visibility =
                        if (!dndOk && ModesManager.isModeOn(this, ModesManager.MODE_NEEND)) {
                            android.view.View.VISIBLE
                        } else {
                            android.view.View.GONE
                        }
                }
            } catch (e: Exception) {
                Log.e("RaeesRoutines", "refresh failed: ${e.message}")
            }
        }.start()
    }

    private fun buildSuggestions(suggestions: List<RoutineSuggestionEntity>) {
        suggestContainer.removeAllViews()
        if (suggestions.isEmpty()) {
            suggestContainer.addView(bodyText(getString(R.string.routines_no_suggest)))
            return
        }
        for (s in suggestions) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = HybridTheme.glassPanel(this@RoutinesActivity, HybridTheme.GOLD)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                val cardParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                cardParams.setMargins(0, 0, 0, dp(8))
                layoutParams = cardParams
            }
            card.addView(bodyText(s.text))
            val confidence = TextView(this).apply {
                text = getString(R.string.routines_confidence, (s.confidence * 100).toInt())
                setTextColor(HybridTheme.CYAN)
                textSize = 14f
            }
            FontHelper.applyTo(confidence)
            card.addView(confidence)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val approveBtn = Button(this).apply {
                text = getString(R.string.routines_approve)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@RoutinesActivity, HybridTheme.CYAN)
                setTextColor(HybridTheme.CYAN)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    Thread {
                        RoutineSuggester.approve(this@RoutinesActivity, s.id)
                        runOnUiThread { refresh() }
                    }.start()
                }
            }
            FontHelper.applyTo(approveBtn)
            val approveParams = LinearLayout.LayoutParams(0, dp(52), 1f)
            approveParams.setMargins(0, 0, dp(8), 0)
            row.addView(approveBtn, approveParams)
            val rejectBtn = Button(this).apply {
                text = getString(R.string.routines_reject)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@RoutinesActivity, HybridTheme.RED)
                setTextColor(HybridTheme.RED)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    Thread {
                        RoutineSuggester.reject(this@RoutinesActivity, s.id)
                        runOnUiThread { refresh() }
                    }.start()
                }
            }
            FontHelper.applyTo(rejectBtn)
            row.addView(rejectBtn, LinearLayout.LayoutParams(0, dp(52), 1f))
            card.addView(row)
            suggestContainer.addView(card)
        }
    }

    private fun buildRoutines(routines: List<RoutineEntity>) {
        routineContainer.removeAllViews()
        if (routines.isEmpty()) {
            routineContainer.addView(bodyText(getString(R.string.routines_no_routines)))
            return
        }
        for (r in routines) {
            routineContainer.addView(
                bodyText("${r.trigger} -> ${r.action} (${(r.confidence * 100).toInt()}%)")
            )
        }
    }

    private fun buildModes(modes: List<ModeEntity>) {
        modeContainer.removeAllViews()
        val current = ModesManager.currentMode(this)
        for (mode in modes) {
            val on = mode.name == current
            val btn = Button(this).apply {
                text = mode.name
                textSize = 18f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(
                    this@RoutinesActivity,
                    if (on) HybridTheme.GOLD else HybridTheme.CYAN
                )
                setTextColor(if (on) HybridTheme.GOLD else HybridTheme.TEXT)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    Thread {
                        if (on) {
                            ModesManager.turnOff(this@RoutinesActivity)
                        } else {
                            ModesManager.applyMode(this@RoutinesActivity, mode.name)
                        }
                        runOnUiThread {
                            ModesManager.applyToActivity(this@RoutinesActivity)
                            refresh()
                        }
                    }.start()
                }
            }
            FontHelper.applyTo(btn)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            )
            params.setMargins(0, 0, 0, dp(8))
            modeContainer.addView(btn, params)
            val state = TextView(this).apply {
                text = if (on) getString(R.string.routines_mode_on) else getString(R.string.routines_mode_off)
                setTextColor(HybridTheme.TEXT_DIM)
                textSize = 14f
                setPadding(dp(4), 0, 0, dp(8))
            }
            FontHelper.applyTo(state)
            modeContainer.addView(state)
        }
    }
}
