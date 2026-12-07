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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Step 5 (v0.1.9): video copilot, shop copilot aur din shuru/khatam
 * ki aik screen (approved suggestions 2, 4, 6, test 55-57).
 *
 * GUI rule (Section 12): aik screen aik kaam, bara text, 2 tap mein
 * kaam, koi gehra menu nahi. Teen hisse hain, sab aik hi scroll mein:
 * - Video copilot: ideas, har idea par "Draft banao", agle upload
 *   slot ki yaad dehani.
 * - Shop copilot: summary (endpoint na ho to saaf likha ho ke data
 *   connect nahi hai, koi number invent nahi), customer drafts.
 * - Din shuru/khatam: do bare button, neeche natija dikhe.
 *
 * DB calls background thread par, UI runOnUiThread par.
 */
class CopilotActivity : AppCompatActivity() {

    private lateinit var column: LinearLayout
    private lateinit var ideaContainer: LinearLayout
    private lateinit var draftText: TextView
    private lateinit var slotText: TextView
    private lateinit var shopSummaryText: TextView
    private lateinit var shopDraftContainer: LinearLayout
    private lateinit var dayResultText: TextView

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
            text = getString(R.string.copilot_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        // ---------- Video copilot ----------
        column.addView(sectionTitle(getString(R.string.copilot_video_title)))
        ideaContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(ideaContainer)
        val newIdeasBtn = Button(this).apply {
            text = getString(R.string.copilot_new_ideas)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                VideoCopilot.fetchIdeas(this@CopilotActivity) {
                    runOnUiThread { refresh() }
                }
            }
        }
        FontHelper.applyTo(newIdeasBtn)
        column.addView(newIdeasBtn, buttonParams())
        draftText = bodyText("")
        draftText.visibility = android.view.View.GONE
        column.addView(draftText)
        slotText = bodyText("")
        column.addView(slotText)
        val slotBtn = Button(this).apply {
            text = getString(R.string.copilot_slot_remind)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                Thread {
                    val slot = VideoCopilot.scheduleSlotReminder(this@CopilotActivity)
                    runOnUiThread {
                        slotText.text = getString(
                            R.string.copilot_slot,
                            SimpleDateFormat("dd MMM, hh:mm a", Locale("en", "PK"))
                                .format(Date(slot))
                        )
                    }
                }.start()
            }
        }
        FontHelper.applyTo(slotBtn)
        column.addView(slotBtn, buttonParams())

        // ---------- Shop copilot ----------
        column.addView(sectionTitle(getString(R.string.copilot_shop_title)))
        shopSummaryText = bodyText(getString(R.string.copilot_shop_not_connected))
        column.addView(shopSummaryText)
        val shopRefreshBtn = Button(this).apply {
            text = getString(R.string.copilot_shop_refresh)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                ShopCopilot.summary(this@CopilotActivity) { text ->
                    runOnUiThread {
                        shopSummaryText.text = text
                        refresh()
                    }
                }
            }
        }
        FontHelper.applyTo(shopRefreshBtn)
        column.addView(shopRefreshBtn, buttonParams())
        shopDraftContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(shopDraftContainer)

        // ---------- Din shuru/khatam ----------
        column.addView(sectionTitle(getString(R.string.copilot_day_title)))
        val dayStartBtn = Button(this).apply {
            text = getString(R.string.copilot_day_start)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                DayRoutines.startDay(this@CopilotActivity, true) { text ->
                    runOnUiThread { dayResultText.text = text }
                }
            }
        }
        FontHelper.applyTo(dayStartBtn)
        column.addView(dayStartBtn, buttonParams())
        val dayEndBtn = Button(this).apply {
            text = getString(R.string.copilot_day_end)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                DayRoutines.endDay(this@CopilotActivity) { text ->
                    runOnUiThread { dayResultText.text = text }
                }
            }
        }
        FontHelper.applyTo(dayEndBtn)
        column.addView(dayEndBtn, buttonParams())
        dayResultText = bodyText(getString(R.string.copilot_day_result_hint))
        column.addView(dayResultText)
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

    private fun buttonParams(): LinearLayout.LayoutParams {
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(52)
        )
        params.setMargins(0, dp(8), 0, 0)
        return params
    }

    private fun refresh() {
        Thread {
            try {
                val ideas = VideoCopilot.latestIdeas(this)
                val draft = VideoCopilot.latestDraft(this)
                val summary = ShopCopilot.latestSummary(this)
                val shopDrafts = ShopCopilot.latestDrafts(this)
                val slot = VideoCopilot.nextUploadSlotMillis()
                runOnUiThread {
                    buildIdeas(ideas)
                    if (draft != null) {
                        draftText.text = draft.text
                        draftText.visibility = android.view.View.VISIBLE
                    } else {
                        draftText.visibility = android.view.View.GONE
                    }
                    slotText.text = getString(
                        R.string.copilot_slot,
                        SimpleDateFormat("dd MMM, hh:mm a", Locale("en", "PK"))
                            .format(Date(slot))
                    )
                    if (summary != null) {
                        shopSummaryText.text = summary.text
                    }
                    buildShopDrafts(shopDrafts)
                }
            } catch (e: Exception) {
                Log.e("RaeesCopilot", "refresh failed: ${e.message}")
            }
        }.start()
    }

    private fun buildIdeas(ideas: List<CopilotDraftEntity>) {
        ideaContainer.removeAllViews()
        if (ideas.isEmpty()) {
            ideaContainer.addView(bodyText(getString(R.string.copilot_no_ideas)))
            return
        }
        for (idea in ideas) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.GOLD)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                val cardParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                cardParams.setMargins(0, 0, 0, dp(8))
                layoutParams = cardParams
            }
            card.addView(bodyText(idea.text))
            val draftBtn = Button(this).apply {
                text = getString(R.string.copilot_make_draft)
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                background = HybridTheme.glassPanel(this@CopilotActivity, HybridTheme.CYAN)
                setTextColor(HybridTheme.CYAN)
                minWidth = 0
                setOnClickListener {
                    HapticHelper.confirm(this)
                    VideoCopilot.makeDraft(this@CopilotActivity, idea.text) {
                        runOnUiThread { refresh() }
                    }
                }
            }
            FontHelper.applyTo(draftBtn)
            card.addView(draftBtn, buttonParams())
            ideaContainer.addView(card)
        }
    }

    private fun buildShopDrafts(drafts: List<CopilotDraftEntity>) {
        shopDraftContainer.removeAllViews()
        if (drafts.isEmpty()) {
            shopDraftContainer.addView(bodyText(getString(R.string.copilot_no_drafts)))
            return
        }
        for (d in drafts) {
            shopDraftContainer.addView(bodyText(d.text))
        }
    }
}
