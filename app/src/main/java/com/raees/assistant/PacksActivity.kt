package com.raees.assistant

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Raees v7.1 "Additional Functions Download" screen (Android).
 *
 * Do hisse hain:
 * 1. Bundled packs: knowledge packs (Pakistan GK, Islamic, health, tech)
 *    install ke sath assets me hain, download nahi chahiye.
 * 2. Download packs: bade models (Whisper, Qwen, Gemma, Phi-3, Kokoro,
 *    Piper, Vosk). Sirf Wi-Fi par download, pause/resume, RAM check.
 * Download online hota hai, run offline hota hai.
 */
class PacksActivity : AppCompatActivity() {

    private lateinit var container: LinearLayout
    private lateinit var storageText: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var polling = false
    private val poller = object : Runnable {
        override fun run() {
            refreshList()
            if (polling) handler.postDelayed(this, 2000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(container)
        setContentView(scroll)
        refreshList()
    }

    private fun addText(text: String, size: Float = 16f, topPad: Int = 12) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = size
            setPadding(0, topPad, 0, 4)
        }
        container.addView(tv)
    }

    private fun refreshList() {
        container.removeAllViews()
        polling = false
        addText(getString(R.string.packs_title), 22f, 0)
        val free = PacksManager.freeMb(this)
        storageText = TextView(this).apply {
            text = if (free < 0) {
                getString(R.string.packs_storage_unknown)
            } else {
                getString(R.string.packs_storage_free, free) +
                    if (PacksManager.storageWarning(this@PacksActivity)) " - " + getString(R.string.packs_storage_low) else ""
            }
            textSize = 15f
            setPadding(0, 0, 0, 16)
        }
        container.addView(storageText)
        val ram = PacksManager.totalRamMb(this)
        addText(
            if (ram > 0) "Total RAM: $ram MB. Bade LLM packs (Qwen 3B, Gemma, Phi-3) ko 4 GB RAM chahiye."
            else "RAM maloom nahi ho saki, download se pehle RAM check nahi ho sakega.",
            14f, 0
        )
        // ---- Bundled packs (install ke sath, download nahi) ----
        addText("Bundled - install ke sath hain, download nahi chahiye", 18f, 16)
        for (pack in PacksManager.BUNDLED_PACKS) {
            val count = PacksManager.bundledEntryCount(this, pack)
            addText("${pack.name}\n${pack.feature}\nInstalled - $count entries, offline kaam karta hai")
        }
        // ---- Download packs ----
        addText("Download wale - Wi-Fi par seedha, mobile data par pooch kar, pause/resume hota hai", 18f, 16)
        for (pack in PacksManager.PACKS) {
            val installed = PacksManager.isInstalled(this, pack)
            val state = PacksManager.downloadState(pack.id)
            if (state.status == PacksManager.DlStatus.DOWNLOADING ||
                state.status == PacksManager.DlStatus.PAUSED
            ) polling = true
            val status = when {
                installed -> getString(R.string.packs_installed)
                state.status == PacksManager.DlStatus.DOWNLOADING ->
                    "Downloading ${state.percent}% (${state.downloadedMb} / ${state.totalMb} MB)"
                state.status == PacksManager.DlStatus.PAUSED ->
                    "Paused (${state.downloadedMb} MB ho gaya, resume par wahin se)"
                state.status == PacksManager.DlStatus.FAILED ->
                    "Download fail: ${state.error ?: ""}"
                else -> getString(R.string.packs_not_installed)
            }
            val ramNote = if (!PacksManager.ramOkForPack(this, pack)) {
                "\nRAM kam hai: is pack ko ${pack.minRamMb} MB RAM chahiye, phone me $ram MB hai."
            } else ""
            addText("${pack.name} (${pack.sizeMb} MB)\n${pack.feature}\n$status$ramNote")
            val buttons = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START
            }
            when {
                // Bundled pack ki asset delete nahi hoti, is liye Delete
                // button bhi nahi dikhana (v0.1.7).
                installed && pack.bundled -> {
                    addText(getString(R.string.bundled_ready), 14f, 0)
                }
                installed -> {
                    val del = Button(this).apply {
                        text = getString(R.string.packs_delete)
                        setOnClickListener {
                            if (PacksManager.delete(this@PacksActivity, pack)) {
                                Toast.makeText(this@PacksActivity, R.string.packs_deleted, Toast.LENGTH_SHORT).show()
                            }
                            refreshList()
                        }
                    }
                    buttons.addView(del)
                }
                state.status == PacksManager.DlStatus.DOWNLOADING -> {
                    val pau = Button(this).apply {
                        text = getString(R.string.packs_pause)
                        setOnClickListener {
                            PacksManager.pauseDownload(pack.id)
                            refreshList()
                        }
                    }
                    buttons.addView(pau)
                }
                state.status == PacksManager.DlStatus.PAUSED ||
                    state.status == PacksManager.DlStatus.FAILED -> {
                    val res = Button(this).apply {
                        text = getString(R.string.packs_resume)
                        setOnClickListener {
                            PacksManager.resumeDownload(this@PacksActivity, pack)
                            polling = true
                            handler.post(poller)
                            refreshList()
                        }
                    }
                    buttons.addView(res)
                }
                else -> {
                    val dl = Button(this).apply {
                        text = getString(R.string.packs_download)
                        setOnClickListener {
                            // Download shuru karo. Wi-Fi na ho to pehle mobile
                            // data par confirm karo, seedha mana nahi karna.
                            val startDownload: (Boolean) -> Unit = { allowMobile ->
                                if (!PacksManager.ramOkForPack(this@PacksActivity, pack)) {
                                    Toast.makeText(this@PacksActivity, R.string.packs_ram_low, Toast.LENGTH_LONG).show()
                                } else {
                                    val ok = PacksManager.download(
                                        this@PacksActivity, pack,
                                        wifiOnly = !allowMobile
                                    )
                                    if (!ok) {
                                        Toast.makeText(this@PacksActivity, R.string.packs_no_space, Toast.LENGTH_LONG).show()
                                    } else {
                                        polling = true
                                        handler.post(poller)
                                        Toast.makeText(this@PacksActivity, R.string.packs_download_started, Toast.LENGTH_SHORT).show()
                                    }
                                    refreshList()
                                }
                            }
                            if (NetworkMonitor.isWifiConnected(this@PacksActivity)) {
                                startDownload(false)
                            } else {
                                DialogHelper.builder(this@PacksActivity)
                                    .setTitle("Mobile data par download karein?")
                                    .setMessage("${pack.name} - Size ~${pack.sizeMb} MB. Mobile data par download hoga.")
                                    .setPositiveButton("Download karein") { _, _ -> startDownload(true) }
                                    .setNegativeButton("Radd karein", null)
                                    .show()
                            }
                        }
                    }
                    buttons.addView(dl)
                }
            }
            container.addView(buttons)
        }
        if (polling) handler.postDelayed(poller, 2000)
    }

    override fun onDestroy() {
        polling = false
        handler.removeCallbacks(poller)
        super.onDestroy()
    }
}
