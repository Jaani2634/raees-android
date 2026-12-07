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
 * Step 12 (v0.1.9, test 82-87): ADK workflows, Pals personas,
 * research agent full aur server sync ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. Chaar hisse hain, sab aik hi
 * scroll mein:
 * - Workflow: Sequential, Parallel, Loop (max 3 try).
 * - Personas: Dostana, Rasmi, Mukhtasar — lehja badle, brain
 *   aur rules wahi rahen.
 * - Research: har jawab ke saath citations.
 * - Sync: sirf ijazat se, row isolation, per-user key.
 *
 * R.string.step12_* strings wiring mein strings.xml mein
 * judenge (is waqt shared files ko haath nahi lagana). DB aur
 * network kaam background thread par, UI runOnUiThread par.
 */
class Step12Activity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var workflowResultView: TextView
    private lateinit var personaResultView: TextView
    private lateinit var researchResultView: TextView
    private lateinit var syncResultView: TextView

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
            background = HybridTheme.glassPanel(this@Step12Activity, color)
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
        Log.d("RaeesStep12", "step12 screen khuli")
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
            text = getString(R.string.step12_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(titleView)
        column.addView(titleView)

        // ---------- Workflow ----------
        column.addView(sectionTitle(getString(R.string.step12_workflow_title)))
        workflowResultView = resultView()
        column.addView(workflowResultView)
        column.addView(bigButton(getString(R.string.step12_seq_run), HybridTheme.CYAN) {
            workflowResultView.text = getString(R.string.step12_running)
            WorkflowEngine.runSequential(
                WorkflowEngine.builtinSequentialBriefing(this@Step12Activity, true)
            ) { result ->
                runOnUiThread {
                    workflowResultView.text = result.text +
                        "\n\n(${result.okCount}/${result.total} steps)"
                }
            }
        })
        column.addView(bigButton(getString(R.string.step12_par_run), HybridTheme.CYAN) {
            workflowResultView.text = getString(R.string.step12_running)
            WorkflowEngine.runParallel(
                WorkflowEngine.builtinParallelBriefing(this@Step12Activity, true)
            ) { result ->
                runOnUiThread {
                    workflowResultView.text = result.text +
                        "\n\n(${result.okCount}/${result.total} steps)"
                }
            }
        })
        column.addView(bigButton(getString(R.string.step12_loop_run), HybridTheme.CYAN) {
            workflowResultView.text = getString(R.string.step12_running)
            runLoopDemo()
        })

        // ---------- Personas ----------
        column.addView(sectionTitle(getString(R.string.step12_persona_title)))
        personaResultView = resultView()
        column.addView(personaResultView)
        showCurrentPersona()
        val personaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        personaRow.addView(bigButton(getString(R.string.step12_persona_dostana), HybridTheme.GOLD) {
            pickPersona(PersonaManager.Persona.DOSTANA)
        })
        personaRow.addView(bigButton(getString(R.string.step12_persona_rasmi), HybridTheme.GOLD) {
            pickPersona(PersonaManager.Persona.RASMI)
        })
        column.addView(personaRow)
        column.addView(bigButton(getString(R.string.step12_persona_mukhtasar), HybridTheme.GOLD) {
            pickPersona(PersonaManager.Persona.MUKHTASAR)
        })

        // ---------- Research ----------
        column.addView(sectionTitle(getString(R.string.step12_research_title)))
        researchResultView = resultView()
        column.addView(researchResultView)
        column.addView(bigButton(getString(R.string.step12_research_run), HybridTheme.CYAN) {
            researchResultView.text = getString(R.string.step12_running)
            ResearchAgentFull.research(
                this@Step12Activity, "Lahore ke baare mein batao", true
            ) { answer ->
                runOnUiThread {
                    researchResultView.text = ResearchAgentFull.format(answer)
                }
            }
        })

        // ---------- Sync ----------
        column.addView(sectionTitle(getString(R.string.step12_sync_title)))
        syncResultView = resultView()
        column.addView(syncResultView)
        column.addView(bigButton(getString(R.string.step12_sync_toggle), HybridTheme.GOLD) {
            val nowAllowed = !ServerSync.isAllowed(this@Step12Activity)
            ServerSync.setAllowed(this@Step12Activity, nowAllowed)
            syncResultView.text = if (nowAllowed) {
                "Sync ki ijazat mil gayi hai."
            } else {
                "Sync band kar diya hai."
            }
        })
        column.addView(bigButton(getString(R.string.step12_sync_run), HybridTheme.CYAN) {
            syncResultView.text = getString(R.string.step12_running)
            val demoRow = ServerSync.SyncRow(
                ServerSync.currentUserId(this@Step12Activity),
                "setting", "demo", "test"
            )
            ServerSync.sync(this@Step12Activity, listOf(demoRow), true) { result ->
                runOnUiThread {
                    syncResultView.text = result.message
                }
            }
        })

        column.addView(bigButton(getString(R.string.step12_close), HybridTheme.GOLD) {
            finish()
        })
    }

    /** Loop demo: pehli 2 try jan kar ghalat, teesri sahi. */
    private fun runLoopDemo() {
        WorkflowEngine.runLoop(
            task = { attempt, done ->
                if (attempt < 3) {
                    done(true, "pata nahi")
                } else {
                    done(true, "Lahore Pakistan ka aik shehar hai.")
                }
            },
            validate = { reply -> reply.contains("Lahore") }
        ) { result ->
            runOnUiThread {
                workflowResultView.text = if (result.needsUser) {
                    "3 try ke baad bhi sahi jawab nahi mila, aap batayein."
                } else {
                    "Loop ${result.tries} try mein khatam: ${result.text}"
                }
            }
        }
    }

    private fun pickPersona(persona: PersonaManager.Persona) {
        PersonaManager.setPersona(this@Step12Activity, persona)
        personaResultView.text = PersonaManager.demoText(persona)
        showCurrentPersona()
    }

    private fun showCurrentPersona() {
        val currentPersona = PersonaManager.current(this@Step12Activity)
        val currentLine = getString(R.string.step12_persona_current) +
            " " + currentPersona.label + ": " + currentPersona.describe
        val existing = personaResultView.text.toString()
        personaResultView.text = if (existing.isBlank()) {
            currentLine
        } else {
            existing
        }
    }
}
