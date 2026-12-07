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
 * Step 10 (v0.1.9, test 71-75): Routine Level 3, macro recorder,
 * smart home aur briefing polish ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. Chaar hisse hain, sab aik hi
 * scroll mein:
 * - Routine Level 3: pending approvals (Approve/Reject), aaj ki
 *   routines, haftay ki summary.
 * - Macro: record karo, steps joro, aik command par chalao.
 * - Smart Home: server na ho to saaf likha ho, devices on/off.
 * - Briefing: subah aur shaam, sources aur cache label ke saath.
 *
 * DB calls background thread par, UI runOnUiThread par.
 */
class Step10Activity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var pendingContainer: LinearLayout
    private lateinit var routineResultText: TextView
    private lateinit var macroContainer: LinearLayout
    private lateinit var macroResultText: TextView
    private lateinit var smartHomeStatusText: TextView
    private lateinit var deviceContainer: LinearLayout
    private lateinit var briefingText: TextView

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("RaeesStep10", "step10 screen khuli")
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
            text = getString(R.string.step10_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        // ---------- Routine Level 3 ----------
        column.addView(sectionTitle(getString(R.string.step10_routine_title)))
        pendingContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(pendingContainer)
        routineResultText = TextView(this).apply {
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
        }
        FontHelper.applyTo(routineResultText)
        column.addView(routineResultText)
        val runDueBtn = bigButton(getString(R.string.step10_routine_run), HybridTheme.CYAN) {
            Thread {
                val results = RoutineLevel3.runDueRoutines(this@Step10Activity)
                val text = if (results.isEmpty()) "Aaj is waqt koi routine nahi hai"
                else results.joinToString("\n")
                runOnUiThread {
                    routineResultText.text = text
                    refreshPending()
                }
            }.start()
        }
        column.addView(runDueBtn)
        val weeklyBtn = bigButton(getString(R.string.step10_weekly), HybridTheme.GOLD) {
            Thread {
                val text = RoutineLevel3.weeklySummary(this@Step10Activity)
                runOnUiThread { routineResultText.text = text }
            }.start()
        }
        column.addView(weeklyBtn)

        // ---------- Macro ----------
        column.addView(sectionTitle(getString(R.string.step10_macro_title)))
        macroContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(macroContainer)
        macroResultText = TextView(this).apply {
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
        }
        FontHelper.applyTo(macroResultText)
        column.addView(macroResultText)
        val recordBtn = bigButton(getString(R.string.step10_macro_record), HybridTheme.CYAN) {
            Thread {
                val id = MacroRecorder.startRecording(
                    this@Step10Activity, "Macro " + System.currentTimeMillis()
                )
                runOnUiThread {
                    macroResultText.text = if (id > 0) "Record ho raha hai" else "Record shuru nahi hua"
                    refreshMacros()
                }
            }.start()
        }
        column.addView(recordBtn)
        val stopBtn = bigButton(getString(R.string.step10_macro_stop), HybridTheme.GOLD) {
            Thread {
                val id = MacroRecorder.stopRecording(this@Step10Activity)
                runOnUiThread {
                    macroResultText.text = if (id > 0) "Macro save ho gayi" else "Koi record nahi ho rahi thi"
                    refreshMacros()
                }
            }.start()
        }
        column.addView(stopBtn)

        // ---------- Smart Home ----------
        column.addView(sectionTitle(getString(R.string.step10_smarthome_title)))
        smartHomeStatusText = TextView(this).apply {
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
        }
        FontHelper.applyTo(smartHomeStatusText)
        column.addView(smartHomeStatusText)
        deviceContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(deviceContainer)
        val refreshDevicesBtn = bigButton(getString(R.string.step10_smarthome_refresh), HybridTheme.CYAN) {
            refreshDevices()
        }
        column.addView(refreshDevicesBtn)

        // ---------- Briefing ----------
        column.addView(sectionTitle(getString(R.string.step10_briefing_title)))
        briefingText = TextView(this).apply {
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
        }
        FontHelper.applyTo(briefingText)
        column.addView(briefingText)
        val morningBtn = bigButton(getString(R.string.step10_briefing_morning), HybridTheme.CYAN) {
            briefingText.text = "Briefing ban rahi hai"
            BriefingPolish.build(this@Step10Activity, true, false) { text ->
                runOnUiThread { briefingText.text = text }
            }
        }
        column.addView(morningBtn)
        val eveningBtn = bigButton(getString(R.string.step10_briefing_evening), HybridTheme.GOLD) {
            briefingText.text = "Briefing ban rahi hai"
            BriefingPolish.build(this@Step10Activity, true, true) { text ->
                runOnUiThread { briefingText.text = text }
            }
        }
        column.addView(eveningBtn)

        val closeBtn = bigButton(getString(R.string.step10_close), HybridTheme.GOLD) {
            finish()
        }
        column.addView(closeBtn)

        refreshPending()
        refreshMacros()
        refreshDevices()
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.CYAN)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(8))
        }.also { FontHelper.applyTo(it) }
    }

    private fun bigButton(text: String, color: Int, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@Step10Activity, color)
            setTextColor(color)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                onClick()
            }
        }.also { FontHelper.applyTo(it) }
    }

    private fun refreshPending() {
        Thread {
            val list = RoutineLevel3.pending(this@Step10Activity)
            runOnUiThread {
                pendingContainer.removeAllViews()
                if (list.isEmpty()) {
                    pendingContainer.addView(
                        TextView(this@Step10Activity).apply {
                            text = getString(R.string.step10_routine_empty)
                            setTextColor(HybridTheme.TEXT_DIM)
                            textSize = 16f
                        }.also { FontHelper.applyTo(it) }
                    )
                    return@runOnUiThread
                }
                for (p in list) {
                    val row = LinearLayout(this@Step10Activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(4), 0, dp(4))
                    }
                    row.addView(
                        TextView(this@Step10Activity).apply {
                            text = p.action
                            setTextColor(HybridTheme.TEXT)
                            textSize = 16f
                        }.also { FontHelper.applyTo(it) }
                    )
                    val approveBtn = bigButton("Approve", HybridTheme.CYAN) {
                        Thread {
                            RoutineLevel3.approve(this@Step10Activity, p.id)
                            runOnUiThread { refreshPending() }
                        }.start()
                    }
                    row.addView(approveBtn)
                    val rejectBtn = bigButton("Reject", HybridTheme.GOLD) {
                        Thread {
                            RoutineLevel3.reject(this@Step10Activity, p.id)
                            runOnUiThread { refreshPending() }
                        }.start()
                    }
                    row.addView(rejectBtn)
                    pendingContainer.addView(row)
                }
            }
        }.start()
    }

    private fun refreshMacros() {
        Thread {
            val list = MacroRecorder.list(this@Step10Activity)
            val recording = MacroRecorder.recordingId(this@Step10Activity)
            runOnUiThread {
                macroContainer.removeAllViews()
                if (list.isEmpty()) {
                    macroContainer.addView(
                        TextView(this@Step10Activity).apply {
                            text = getString(R.string.step10_macro_empty)
                            setTextColor(HybridTheme.TEXT_DIM)
                            textSize = 16f
                        }.also { FontHelper.applyTo(it) }
                    )
                    return@runOnUiThread
                }
                for (m in list) {
                    val steps = MacroRecorder.parseSteps(m.stepsJson)
                    val row = LinearLayout(this@Step10Activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(4), 0, dp(4))
                    }
                    row.addView(
                        TextView(this@Step10Activity).apply {
                            text = m.name + " (" + steps.size + " steps)"
                            setTextColor(HybridTheme.TEXT)
                            textSize = 16f
                        }.also { FontHelper.applyTo(it) }
                    )
                    if (recording == m.id) {
                        row.addView(
                            bigButton("Alarm 7:30 joro", HybridTheme.CYAN) {
                                Thread {
                                    MacroRecorder.addStep(
                                        this@Step10Activity, "alarm", "07:30"
                                    )
                                    runOnUiThread { refreshMacros() }
                                }.start()
                            }
                        )
                        row.addView(
                            bigButton("WhatsApp kholo joro", HybridTheme.CYAN) {
                                Thread {
                                    MacroRecorder.addStep(
                                        this@Step10Activity, "open", "com.whatsapp"
                                    )
                                    runOnUiThread { refreshMacros() }
                                }.start()
                            }
                        )
                    } else {
                        row.addView(
                            bigButton(getString(R.string.step10_macro_run), HybridTheme.CYAN) {
                                Thread {
                                    val result = MacroRecorder.run(this@Step10Activity, m.id)
                                    runOnUiThread { macroResultText.text = result }
                                }.start()
                            }
                        )
                    }
                    macroContainer.addView(row)
                }
            }
        }.start()
    }

    private fun refreshDevices() {
        smartHomeStatusText.text = SmartHomeClient.statusText(this@Step10Activity)
        deviceContainer.removeAllViews()
        SmartHomeClient.listDevices(this@Step10Activity) { result ->
            runOnUiThread {
                val devices = result.getOrNull().orEmpty()
                if (devices.isEmpty()) {
                    deviceContainer.addView(
                        TextView(this@Step10Activity).apply {
                            text = getString(R.string.step10_smarthome_none)
                            setTextColor(HybridTheme.TEXT_DIM)
                            textSize = 16f
                        }.also { FontHelper.applyTo(it) }
                    )
                    return@runOnUiThread
                }
                for (d in devices) {
                    val row = LinearLayout(this@Step10Activity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, dp(4), 0, dp(4))
                    }
                    row.addView(
                        TextView(this@Step10Activity).apply {
                            text = d.name + " (" + d.state + ")"
                            setTextColor(HybridTheme.TEXT)
                            textSize = 16f
                        }.also { FontHelper.applyTo(it) }
                    )
                    row.addView(
                        bigButton(if (d.state == "on") "Off karo" else "On karo", HybridTheme.CYAN) {
                            val cb: (Result<Boolean>) -> Unit = {
                                refreshDevices()
                            }
                            if (d.state == "on") {
                                SmartHomeClient.turnOff(this@Step10Activity, d.entityId, cb)
                            } else {
                                SmartHomeClient.turnOn(this@Step10Activity, d.entityId, cb)
                            }
                        }
                    )
                    deviceContainer.addView(row)
                }
            }
        }
    }
}
