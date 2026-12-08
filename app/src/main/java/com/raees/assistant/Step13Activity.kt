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
 * Step 13 (v0.1.9, test 88-90): earning log, privacy, voiceprint
 * aur adapter, language packs, community routines ki aik screen.
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap
 * mein kaam, koi gehra menu nahi. Paanch hisse hain, sab aik hi
 * scroll mein:
 * - Earning: roz aur hafte ka total (data na ho to saaf kaho).
 * - Privacy: kya phone par hai, kya server par jata hai; data
 *   download, delete ki darkhwast (72 ghante grace), cancel.
 * - Voiceprint/Adapter: voiceprint banao (3 jumle) aur check
 *   karo; adapter load karo; QVAC sirf spare phone par.
 * - Language packs: list aur size, chhota base app ka rasta.
 * - Community: default off, templates dikho aur lagao.
 *
 * R.string.step13_* strings wiring mein strings.xml mein
 * judenge (is waqt shared files ko haath nahi lagana). File,
 * DB aur Keystore ka kaam background thread par, UI
 * runOnUiThread par.
 */
class Step13Activity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var earningResultView: TextView
    private lateinit var privacyResultView: TextView
    private lateinit var voiceResultView: TextView
    private lateinit var packsResultView: TextView
    private lateinit var communityResultView: TextView

    private fun currentUser(): String = ServerSync.currentUserId(this)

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
            background = HybridTheme.glassPanel(this@Step13Activity, color)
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
        Log.d("RaeesStep13", "step13 screen khuli")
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
            text = getString(R.string.step13_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(headingView)
        column.addView(headingView)

        // ---------- Earning ----------
        column.addView(sectionTitle(getString(R.string.step13_earning_title)))
        earningResultView = resultView()
        column.addView(earningResultView)
        column.addView(bigButton(getString(R.string.step13_earning_add), HybridTheme.CYAN) {
            earningResultView.text = getString(R.string.step13_running)
            runBg({
                val ok = EarningLog.addEntry(this, currentUser(), 50000L, "test", "test entry")
                if (ok) EarningLog.summaryText(this, currentUser()) else "Entry nahi judi."
            }, earningResultView)
        })
        column.addView(bigButton(getString(R.string.step13_earning_show), HybridTheme.CYAN) {
            earningResultView.text = getString(R.string.step13_running)
            runBg({ EarningLog.summaryText(this, currentUser()) }, earningResultView)
        })

        // ---------- Privacy ----------
        column.addView(sectionTitle(getString(R.string.step13_privacy_title)))
        privacyResultView = resultView()
        column.addView(privacyResultView)
        column.addView(bigButton(getString(R.string.step13_privacy_show), HybridTheme.CYAN) {
            privacyResultView.text = getString(R.string.step13_running)
            runBg({
                val onDevice = PrivacyManager.onDeviceItems(this, currentUser())
                val onServer = PrivacyManager.serverItems(this)
                "Phone par:\n" + onDevice.joinToString("\n") +
                    "\n\nServer par:\n" + onServer.joinToString("\n")
            }, privacyResultView)
        })
        column.addView(bigButton(getString(R.string.step13_privacy_export), HybridTheme.CYAN) {
            privacyResultView.text = getString(R.string.step13_running)
            runBg({
                val file = PrivacyManager.downloadData(this, currentUser())
                if (file != null) "Data export ho gaya: ${file.name}" else "Export nahi hua."
            }, privacyResultView)
        })
        column.addView(bigButton(getString(R.string.step13_privacy_delete), HybridTheme.GOLD) {
            privacyResultView.text = getString(R.string.step13_running)
            runBg({
                PrivacyManager.requestDelete(this)
                "Delete ki darkhwast ho gayi. 72 ghante grace hai, " +
                    "us ke baad data delete hoga. Cancel bhi kar sakte hain."
            }, privacyResultView)
        })
        column.addView(bigButton(getString(R.string.step13_privacy_cancel), HybridTheme.GOLD) {
            privacyResultView.text = getString(R.string.step13_running)
            runBg({
                PrivacyManager.cancelDelete(this)
                "Delete ki darkhwast cancel ho gayi."
            }, privacyResultView)
        })

        // ---------- Voiceprint / Adapter ----------
        column.addView(sectionTitle(getString(R.string.step13_voice_title)))
        voiceResultView = resultView()
        column.addView(voiceResultView)
        column.addView(bigButton(getString(R.string.step13_voice_enroll), HybridTheme.CYAN) {
            voiceResultView.text = getString(R.string.step13_running)
            runBg({
                val sentences = listOf(
                    "Mera naam Junaid hai",
                    "Main Rahim Yar Khan mein rehta hun",
                    "Raees mera madadgar hai"
                )
                val ok = VoiceprintManager.enroll(this, currentUser(), sentences)
                if (ok) {
                    "Voiceprint ban gaya (3 jumle). " +
                        VoiceprintManager.authFallbackText(this)
                } else {
                    "Voiceprint nahi bana."
                }
            }, voiceResultView)
        })
        column.addView(bigButton(getString(R.string.step13_voice_check), HybridTheme.CYAN) {
            voiceResultView.text = getString(R.string.step13_running)
            runBg({
                val sample = "Mera naam Junaid hai aur main Rahim Yar Khan mein rehta hun"
                val score = VoiceprintManager.verify(this, currentUser(), sample)
                if (score < 0f) {
                    "Voiceprint bana nahi hai. Pehle enroll karo."
                } else if (VoiceprintManager.isMatch(score)) {
                    "Match hai (score $score, threshold 0.55)."
                } else {
                    "Match nahi hai (score $score, threshold 0.55)."
                }
            }, voiceResultView)
        })
        column.addView(bigButton(getString(R.string.step13_adapter_load), HybridTheme.CYAN) {
            voiceResultView.text = getString(R.string.step13_running)
            runBg({
                val userId = currentUser()
                UserAdapterManager.adapterFile(this, userId)
                    .writeText("test-adapter")
                UserAdapterManager.recordAdapter(this, userId, 1024L)
                val ok = UserAdapterManager.load(this, userId, userId)
                if (ok) "Adapter load ho gaya (test adapter)." else "Adapter load nahi hua."
            }, voiceResultView)
        })
        column.addView(bigButton(getString(R.string.step13_adapter_qvac), HybridTheme.GOLD) {
            voiceResultView.text = getString(R.string.step13_running)
            runBg({
                val allowed = UserAdapterManager.qvacTestAllowed()
                if (allowed) "QVAC test chal raha hai." else
                    "QVAC test sirf spare phone par hota hai, is phone par band hai."
            }, voiceResultView)
        })

        // ---------- Language packs ----------
        column.addView(sectionTitle(getString(R.string.step13_packs_title)))
        packsResultView = resultView()
        column.addView(packsResultView)
        column.addView(bigButton(getString(R.string.step13_packs_show), HybridTheme.CYAN) {
            packsResultView.text = getString(R.string.step13_running)
            runBg({ LanguagePacks.listText(this) }, packsResultView)
        })
        column.addView(bigButton(getString(R.string.step13_packs_small), HybridTheme.CYAN) {
            packsResultView.text = LanguagePacks.smallBaseInfo()
        })

        // ---------- Community ----------
        column.addView(sectionTitle(getString(R.string.step13_community_title)))
        communityResultView = resultView()
        column.addView(communityResultView)
        column.addView(bigButton(getString(R.string.step13_community_toggle), HybridTheme.GOLD) {
            val nowOn = !CommunityRoutines.isEnabled(this)
            CommunityRoutines.setEnabled(this, nowOn)
            communityResultView.text = if (nowOn) {
                "Community routines on ho gayi hain."
            } else {
                "Community routines band kar di hain."
            }
        })
        column.addView(bigButton(getString(R.string.step13_community_show), HybridTheme.CYAN) {
            communityResultView.text = getString(R.string.step13_running)
            runBg({ CommunityRoutines.listText(this) }, communityResultView)
        })
        column.addView(bigButton(getString(R.string.step13_community_apply), HybridTheme.CYAN) {
            communityResultView.text = getString(R.string.step13_running)
            runBg({
                val ok = CommunityRoutines.applyTemplate(this, "subah-kaam")
                if (ok) "Template lag gaya: Subah kaam mode." else
                    "Template nahi laga (pehle community on karo)."
            }, communityResultView)
        })

        column.addView(bigButton(getString(R.string.step13_close), HybridTheme.GOLD) {
            finish()
        })
    }
}
