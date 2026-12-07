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
 * Step 6 (v0.1.9): model lab screen (Full Plan feature 47,
 * test item 50, GUI rule test 126).
 *
 * Teen hisse, sab aik hi scroll mein:
 * - Installed: kaun se models phone par hain (Qwen, Vosk, Piper,
 *   MiniLM), size ke sath.
 * - Available: baqi models, Download / Ruko / Dobara chalao button,
 *   progress aur status ke sath. Download resumable hai.
 * - Benchmark: "Benchmark chalao" dabao, tok/s dikhe (LiteBrain
 *   par maapa gaya, andazan).
 * - WiFi-only: sirf WiFi par download ka switch (button se on/off).
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. DB calls background thread par,
 * UI runOnUiThread par.
 */
class ModelLabActivity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var installedContainer: LinearLayout
    private lateinit var availableContainer: LinearLayout
    private lateinit var benchmarkText: TextView
    private lateinit var wifiText: TextView

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("RaeesModelLab", "opened")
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
            text = getString(R.string.modellab_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        // ---------- Installed ----------
        column.addView(sectionTitle(getString(R.string.modellab_installed)))
        installedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(installedContainer)

        // ---------- Available ----------
        column.addView(sectionTitle(getString(R.string.modellab_available)))
        availableContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(availableContainer)

        // ---------- Benchmark ----------
        column.addView(sectionTitle(getString(R.string.modellab_benchmark)))
        benchmarkText = bodyText(ModelLab.lastBenchmark(this) ?: "")
        column.addView(benchmarkText)
        val benchBtn = Button(this).apply {
            text = getString(R.string.modellab_benchmark)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@ModelLabActivity, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                benchmarkText.text = getString(R.string.modellab_benchmark_running)
                ModelLab.benchmark(this@ModelLabActivity) { result ->
                    runOnUiThread {
                        benchmarkText.text = getString(R.string.modellab_benchmark_result, result)
                    }
                }
            }
        }
        FontHelper.applyTo(benchBtn)
        column.addView(benchBtn, buttonParams())

        // ---------- WiFi-only ----------
        wifiText = bodyText("")
        column.addView(wifiText)
        val wifiBtn = Button(this).apply {
            text = getString(R.string.modellab_wifi_only)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@ModelLabActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                val next = !ModelLab.isWifiOnly(this@ModelLabActivity)
                ModelLab.setWifiOnly(this@ModelLabActivity, next)
                refreshWifiText()
            }
        }
        FontHelper.applyTo(wifiBtn)
        column.addView(wifiBtn, buttonParams())
        refreshWifiText()
        refresh()
    }

    private fun refreshWifiText() {
        val on = ModelLab.isWifiOnly(this)
        wifiText.text = if (on) getString(R.string.modellab_wifi_on)
        else getString(R.string.modellab_wifi_off)
    }

    private fun refresh() {
        Thread {
            val rows = ModelLab.rows(this@ModelLabActivity)
            runOnUiThread {
                installedContainer.removeAllViews()
                availableContainer.removeAllViews()
                val installed = rows.filter { it.installed }
                val available = rows.filter { !it.installed }
                if (installed.isEmpty()) {
                    installedContainer.addView(bodyText(getString(R.string.modellab_no_installed)))
                }
                installed.forEach { row ->
                    installedContainer.addView(modelRow(row, installed = true))
                }
                if (available.isEmpty()) {
                    availableContainer.addView(bodyText(getString(R.string.modellab_no_available)))
                }
                available.forEach { row ->
                    availableContainer.addView(modelRow(row, installed = false))
                }
            }
        }.start()
    }

    private fun modelRow(row: ModelLab.ModelRow, installed: Boolean): LinearLayout {
        val pack = row.pack
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = HybridTheme.glassPanel(this@ModelLabActivity, HybridTheme.CYAN)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val name = TextView(this).apply {
            text = pack.name
            setTextColor(HybridTheme.TEXT)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(name)
        box.addView(name)
        val detail = TextView(this).apply {
            text = "${pack.feature} (${pack.sizeMb} MB)"
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 13f
            maxLines = 2
        }
        FontHelper.applyTo(detail)
        box.addView(detail)
        val status = TextView(this).apply {
            text = if (installed) {
                getString(R.string.modellab_status_installed)
            } else if (row.status == "downloading") {
                getString(R.string.modellab_status_downloading, row.percent)
            } else if (row.status == "paused") {
                getString(R.string.modellab_status_paused, row.percent)
            } else {
                getString(R.string.modellab_status_available)
            }
            setTextColor(HybridTheme.AMBER)
            textSize = 14f
        }
        FontHelper.applyTo(status)
        box.addView(status)
        if (!installed) {
            val downloadBtn = Button(this).apply {
                text = getString(R.string.modellab_download)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@ModelLabActivity, HybridTheme.GOLD)
                setTextColor(HybridTheme.GOLD)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    Thread {
                        ModelLab.download(this@ModelLabActivity, pack.id)
                        runOnUiThread { refresh() }
                    }.start()
                }
            }
            FontHelper.applyTo(downloadBtn)
            box.addView(downloadBtn, buttonParams())
            val pauseBtn = Button(this).apply {
                text = getString(R.string.modellab_pause)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@ModelLabActivity, HybridTheme.CYAN)
                setTextColor(HybridTheme.CYAN)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    ModelLab.pause(pack.id)
                    refresh()
                }
            }
            FontHelper.applyTo(pauseBtn)
            box.addView(pauseBtn, buttonParams())
            val resumeBtn = Button(this).apply {
                text = getString(R.string.modellab_resume)
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@ModelLabActivity, HybridTheme.CYAN)
                setTextColor(HybridTheme.CYAN)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    Thread {
                        ModelLab.resume(this@ModelLabActivity, pack.id)
                        runOnUiThread { refresh() }
                    }.start()
                }
            }
            FontHelper.applyTo(resumeBtn)
            box.addView(resumeBtn, buttonParams())
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.topMargin = dp(8)
        box.layoutParams = params
        return box
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.CYAN)
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(6))
        }.also { FontHelper.applyTo(it) }
    }

    private fun bodyText(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            setTextColor(HybridTheme.TEXT)
            textSize = 15f
        }.also { FontHelper.applyTo(it) }
    }

    private fun buttonParams(): LinearLayout.LayoutParams {
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(52)
        )
        params.topMargin = dp(8)
        return params
    }
}
