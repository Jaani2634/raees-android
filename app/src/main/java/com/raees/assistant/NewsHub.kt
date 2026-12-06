package com.raees.assistant

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * NEWS hub (Step 2, v0.1.9, Full Plan feature 41).
 *
 * Mockup 11 (apps screen) ki "NEWS" tile se khulta hai. Teen tabs
 * (TOP / TECHNOLOGY / BUSINESS), do regions (Pakistan / World),
 * har khabar par tap se browser mein khulti hai. Offline ho to
 * cache se dikhata hai aur upar likhta hai ke ye purana cache hai
 * (item 41 ka cache notice). Koi nayi dependency nahi: list aik
 * ScrollView mein rows hain, NewsEngine ka feed istemal hota hai.
 *
 * GUI rule Section 12: aik screen aik task (sirf khabrein), bara
 * text, chips aik tap mein badalte hain, koi deep menu nahi.
 */
class NewsHub : AppCompatActivity() {

    private var currentTab = NewsEngine.TAB_TOP
    private var currentRegion = NewsEngine.REGION_PAKISTAN

    private lateinit var listContainer: LinearLayout
    private lateinit var noticeTv: TextView
    private lateinit var emptyTv: TextView
    private lateinit var loadingTv: TextView

    private val regionButtons = HashMap<String, Button>()
    private val tabButtons = HashMap<String, Button>()

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = ScrollView(this).apply {
            setBackgroundColor(HybridTheme.BG)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column)
        setContentView(root)

        val title = TextView(this).apply {
            text = getString(R.string.tile_news)
            setTextColor(HybridTheme.GOLD)
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        val regionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(4))
        }
        for ((region, labelRes) in listOf(
            NewsEngine.REGION_PAKISTAN to R.string.news_region_pakistan,
            NewsEngine.REGION_WORLD to R.string.news_region_world
        )) {
            val btn = chipButton(getString(labelRes), region == currentRegion)
            btn.setOnClickListener {
                if (currentRegion != region) {
                    currentRegion = region
                    refreshChips()
                    load()
                }
            }
            regionButtons[region] = btn
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(0, 0, dp(8), 0)
            regionRow.addView(btn, params)
        }
        column.addView(regionRow)

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(12))
        }
        for ((tab, labelRes) in listOf(
            NewsEngine.TAB_TOP to R.string.news_tab_top,
            NewsEngine.TAB_TECH to R.string.news_tab_tech,
            NewsEngine.TAB_BUSINESS to R.string.news_tab_business
        )) {
            val btn = chipButton(getString(labelRes), tab == currentTab)
            btn.setOnClickListener {
                if (currentTab != tab) {
                    currentTab = tab
                    refreshChips()
                    load()
                }
            }
            tabButtons[tab] = btn
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.setMargins(0, 0, dp(8), 0)
            tabRow.addView(btn, params)
        }
        column.addView(tabRow)

        noticeTv = TextView(this).apply {
            setTextColor(HybridTheme.AMBER)
            textSize = 13f
            visibility = View.GONE
            setPadding(0, 0, 0, dp(8))
        }
        FontHelper.applyTo(noticeTv)
        column.addView(noticeTv)

        loadingTv = TextView(this).apply {
            text = getString(R.string.news_fetching)
            setTextColor(HybridTheme.CYAN)
            textSize = 15f
        }
        FontHelper.applyTo(loadingTv)
        column.addView(loadingTv)

        emptyTv = TextView(this).apply {
            text = getString(R.string.news_empty)
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 15f
            visibility = View.GONE
        }
        FontHelper.applyTo(emptyTv)
        column.addView(emptyTv)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        column.addView(listContainer)

        load()
    }

    private fun chipButton(text: String, selected: Boolean): Button {
        return Button(this).apply {
            this.text = text
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            FontHelper.applyTo(this)
            styleChip(this, selected)
        }
    }

    private fun styleChip(btn: Button, selected: Boolean) {
        if (selected) {
            btn.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(HybridTheme.GOLD)
            }
            btn.setTextColor(HybridTheme.BG)
        } else {
            btn.background = HybridTheme.glassPanel(this, HybridTheme.CYAN)
            btn.setTextColor(HybridTheme.CYAN)
        }
    }

    private fun refreshChips() {
        for ((region, btn) in regionButtons) styleChip(btn, region == currentRegion)
        for ((tab, btn) in tabButtons) styleChip(btn, tab == currentTab)
    }

    private fun load() {
        loadingTv.visibility = View.VISIBLE
        emptyTv.visibility = View.GONE
        noticeTv.visibility = View.GONE
        listContainer.removeAllViews()
        NewsEngine.getTabHeadlines(this, currentTab, currentRegion, true) { headlines, usedCache, staleAt ->
            runOnUiThread {
                loadingTv.visibility = View.GONE
                if (usedCache && staleAt != null) {
                    noticeTv.text = getString(R.string.news_cache_notice, staleAt)
                    noticeTv.visibility = View.VISIBLE
                }
                if (headlines.isEmpty()) {
                    emptyTv.visibility = View.VISIBLE
                    return@runOnUiThread
                }
                for (headline in headlines) {
                    listContainer.addView(headlineRow(headline))
                }
            }
        }
    }

    private fun headlineRow(headline: NewsEngine.NewsHeadline): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = HybridTheme.glassPanel(this@NewsHub, HybridTheme.CYAN)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, 0, dp(8))
            layoutParams = params
            val titleTv = TextView(this@NewsHub).apply {
                text = headline.title
                setTextColor(HybridTheme.TEXT)
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            FontHelper.applyTo(titleTv)
            addView(titleTv)
            val metaTv = TextView(this@NewsHub).apply {
                text = "${headline.source}  •  ${headline.time}"
                setTextColor(HybridTheme.TEXT_DIM)
                textSize = 12f
                setPadding(0, dp(4), 0, 0)
            }
            FontHelper.applyTo(metaTv)
            addView(metaTv)
            setOnClickListener {
                HapticHelper.tap(this)
                openHeadline(headline)
            }
        }
    }

    private fun openHeadline(headline: NewsEngine.NewsHeadline) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(headline.url))
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.news_open_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
