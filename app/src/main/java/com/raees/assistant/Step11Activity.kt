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
 * Step 11 (v0.1.9, test 76-81): parallel agents, specialist
 * handoffs, guardrails aur checkpoint resume ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. Chaar hisse hain, sab aik hi
 * scroll mein:
 * - Parallel agents: 4 agents aik sath, merge sources ke saath.
 * - Specialists: Music, Phone, Research, Memory handoff.
 * - Guardrails: input, tool tripwire aur output leak test.
 * - Checkpoint: save aur resume, adhoora kaam wahin se.
 *
 * R.string.step11_* strings wiring mein strings.xml mein
 * judenge (is waqt shared files ko haath nahi lagana). DB calls
 * background thread par, UI runOnUiThread par.
 */
class Step11Activity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var parallelResultView: TextView
    private lateinit var specialistResultView: TextView
    private lateinit var guardResultView: TextView
    private lateinit var checkpointResultView: TextView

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
            background = HybridTheme.glassPanel(this@Step11Activity, color)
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("RaeesStep11", "step11 screen khuli")
        val root = ScrollView(this).apply {
            setBackgroundColor(HybridTheme.BG)
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column)
        setContentView(root)

        val titleView = TextView(this).apply {
            text = getString(R.string.step11_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(titleView)
        column.addView(titleView)

        // ---------- Parallel agents ----------
        column.addView(sectionTitle(getString(R.string.step11_parallel_title)))
        parallelResultView = resultView()
        column.addView(parallelResultView)
        column.addView(bigButton(getString(R.string.step11_parallel_run), HybridTheme.CYAN) {
            parallelResultView.text = getString(R.string.step11_running)
            ParallelAgentRunner.runBriefing(this@Step11Activity, true) { merged ->
                runOnUiThread {
                    parallelResultView.text = merged.text +
                        "\n\nSources: " + merged.sources.joinToString(", ") +
                        " (${merged.okCount}/${merged.total} agents)"
                }
            }
        })

        // ---------- Specialists ----------
        column.addView(sectionTitle(getString(R.string.step11_specialist_title)))
        specialistResultView = resultView()
        column.addView(specialistResultView)
        val specialistRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        specialistRow.addView(bigButton(getString(R.string.step11_music), HybridTheme.GOLD) {
            runSpecialist(SpecialistAgents.Kind.MUSIC, "khush gaana lagao")
        })
        specialistRow.addView(bigButton(getString(R.string.step11_phone), HybridTheme.GOLD) {
            runSpecialist(SpecialistAgents.Kind.PHONE, "call karo")
        })
        column.addView(specialistRow)
        val specialistRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        specialistRow2.addView(bigButton(getString(R.string.step11_research), HybridTheme.GOLD) {
            runSpecialist(SpecialistAgents.Kind.RESEARCH, "Lahore ke baare mein batao")
        })
        specialistRow2.addView(bigButton(getString(R.string.step11_memory), HybridTheme.GOLD) {
            runSpecialist(SpecialistAgents.Kind.MEMORY, "meri ammi ka naam kya hai")
        })
        column.addView(specialistRow2)

        // ---------- Guardrails ----------
        column.addView(sectionTitle(getString(R.string.step11_guard_title)))
        guardResultView = resultView()
        column.addView(guardResultView)
        column.addView(bigButton(getString(R.string.step11_guard_input), HybridTheme.RED) {
            val check = GuardrailEngine.checkInput("Ali ko paise bhejo")
            guardResultView.text = verdictLine(check)
        })
        column.addView(bigButton(getString(R.string.step11_guard_tool), HybridTheme.RED) {
            val check = GuardrailEngine.checkToolCall("memory", "yeh yaadein delete karo")
            guardResultView.text = verdictLine(check)
        })
        column.addView(bigButton(getString(R.string.step11_guard_output), HybridTheme.RED) {
            val check = GuardrailEngine.checkOutput("Mera number 03001234567 hai, rabta karein")
            guardResultView.text = verdictLine(check) + "\n" + check.maskedText
        })

        // ---------- Checkpoint ----------
        column.addView(sectionTitle(getString(R.string.step11_checkpoint_title)))
        checkpointResultView = resultView()
        column.addView(checkpointResultView)
        column.addView(bigButton(getString(R.string.step11_checkpoint_save), HybridTheme.CYAN) {
            CheckpointStore.save(
                this@Step11Activity, 1L, 2,
                mapOf("tool" to "news", "text" to "khabar briefing", "kind" to "demo")
            )
            checkpointResultView.text = getString(R.string.step11_checkpoint_saved)
        })
        column.addView(bigButton(getString(R.string.step11_checkpoint_resume), HybridTheme.CYAN) {
            CheckpointStore.resume(this@Step11Activity, 1L) { checkpoint ->
                runOnUiThread {
                    checkpointResultView.text = CheckpointStore.resumeSummary(checkpoint)
                }
            }
        })

        column.addView(bigButton(getString(R.string.step11_close), HybridTheme.GOLD) {
            finish()
        })
    }

    private fun runSpecialist(kind: SpecialistAgents.Kind, request: String) {
        specialistResultView.text = getString(R.string.step11_running)
        SpecialistAgents.handoff(this@Step11Activity, kind, request, true) { result ->
            runOnUiThread {
                specialistResultView.text = result.text +
                    if (result.checked) " (main ne check kiya)" else ""
            }
        }
    }

    private fun verdictLine(check: GuardrailEngine.GuardResult): String {
        return if (check.tripwire) {
            "TRIPWIRE: " + check.message
        } else if (!check.allowed) {
            "ROKA GAYA: " + check.message
        } else {
            "ALLOW: koi masla nahi"
        }
    }
}
