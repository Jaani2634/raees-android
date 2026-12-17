package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.util.Log
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File

/**
 * Step 6 (v0.1.9): HUD modules layout (Full Plan feature 46,
 * test item 49, GUI rule test 123).
 *
 * HUD par 6 chhote cards: Voice (aakhri command), Memory (aaj kya
 * yaad rakha), Web (taaza khabar), Images (aakhri image), Email
 * (nayi mail), Phone (aakhri call). Har card tap karne par us ka
 * screen khul jaye.
 *
 * Values offline sources se aati hain (DB, files, cache). Web ki
 * khabar async aati hai, card pehle "la raha hun" dikhata hai.
 * Email tab "connect karo" dikhata hai jab tak user ne mail connect
 * na ki ho (plan mein yehi likha hai). Images tab "koi image nahi"
 * dikhata hai jab tak app ki images folder mein koi image na ho.
 *
 * GUI rule (Section 12): cards saaf aur aik jese hon, bara text,
 * 2 tap mein kaam, koi gehra menu nahi.
 */
object HudModules {

    private const val TAG = "RaeesHudModules"
    private const val PREFS = "raees_hud"
    private const val KEY_LAST_COMMAND = "last_command"

    const val KIND_VOICE = "voice"
    const val KIND_MEMORY = "memory"
    const val KIND_WEB = "web"
    const val KIND_IMAGES = "images"
    const val KIND_EMAIL = "email"
    const val KIND_PHONE = "phone"

    data class Card(val kind: String, val titleRes: Int, val value: String)

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    /** Aakhri voice command save karo (Voice card ke liye). */
    fun saveLastCommand(context: Context, text: String) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_LAST_COMMAND, text).apply()
        } catch (e: Exception) {
            Log.e(TAG, "save last command failed: ${e.message}")
        }
    }

    fun lastCommand(context: Context): String {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LAST_COMMAND, null)
                ?: context.getString(R.string.hud_no_command)
        } catch (e: Exception) {
            context.getString(R.string.hud_no_command)
        }
    }

    /**
     * Cards banao aur container mein lagao. DB/file kaam background
     * thread par, UI container.post par. Web ki khabar async aati
     * hai aur us ka card baad mein update hota hai.
     */
    fun refresh(context: Context, container: GridLayout) {
        Thread {
            val cards = buildCards(context)
            container.post {
                bind(container, context, cards)
                fetchWebHeadline(context, container)
            }
        }.start()
    }

    private fun buildCards(context: Context): List<Card> {
        val voice = lastCommand(context)
        val memory = try {
            val recent = RaeesDatabase.get(context).entityDao().recent(1)
            val first = recent.firstOrNull()
            if (first == null) {
                context.getString(R.string.hud_no_memory)
            } else {
                val note = first.notes.trim()
                if (note.isEmpty()) first.name else "${first.name}: ${note.take(40)}"
            }
        } catch (e: Exception) {
            context.getString(R.string.hud_no_memory)
        }
        val images = try {
            val dir = File(context.getExternalFilesDir(null), "images")
            val files = dir.listFiles()?.filter { it.isFile } ?: emptyList()
            if (files.isEmpty()) context.getString(R.string.hud_no_image)
            else context.getString(R.string.hud_images_count, files.size)
        } catch (e: Exception) {
            context.getString(R.string.hud_no_image)
        }
        val phone = try {
            val recent = CallDetector.get(context).recent(1)
            val first = recent.firstOrNull()
            if (first == null) {
                context.getString(R.string.hud_no_call)
            } else {
                val who = if (first.name.isNotBlank()) first.name
                else CallDetector.maskNumber(first.number)
                val whenText = android.text.format.DateFormat.format(
                    "dd MMM, hh:mm a", first.time
                ).toString()
                "$who, $whenText"
            }
        } catch (e: Exception) {
            context.getString(R.string.hud_no_call)
        }
        return listOf(
            Card(KIND_VOICE, R.string.hud_voice, voice),
            Card(KIND_MEMORY, R.string.hud_memory, memory),
            Card(KIND_WEB, R.string.hud_web, context.getString(R.string.hud_web_loading)),
            Card(KIND_IMAGES, R.string.hud_images, images),
            Card(KIND_EMAIL, R.string.hud_email, context.getString(R.string.hud_mail_connect)),
            Card(KIND_PHONE, R.string.hud_phone, phone)
        )
    }

    private fun fetchWebHeadline(context: Context, container: GridLayout) {
        try {
            val online = NetworkMonitor.isWifiConnected(context)
            NewsEngine.getTabHeadlines(context, NewsEngine.TAB_TOP, NewsEngine.REGION_PAKISTAN, online) { headlines, _, _ ->
                val first = headlines.firstOrNull() ?: return@getTabHeadlines
                container.post {
                    val valueView = container.findViewWithTag<TextView>("hud_value_$KIND_WEB")
                    valueView?.text = first.title.take(60)
                    Log.d(TAG, "web headline updated")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "web headline failed: ${e.message}")
        }
    }

    /** Cards ko container mein lagao, har card tap par us ka screen. */
    fun bind(container: GridLayout, context: Context, cards: List<Card>) {
        container.removeAllViews()
        cards.forEachIndexed { index, card ->
            val row = index / 3
            val col = index % 3
            val cardView = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = HybridTheme.glassPanel(
                    context,
                    if (RoyalTheme.isStyled(context)) {
                        RoyalTheme.palette(context).accent
                    } else {
                        HybridTheme.CYAN
                    }
                )
                setPadding(dp(context, 10), dp(context, 10), dp(context, 10), dp(context, 10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    HapticHelper.confirm(this)
                    onCardTap(context, card.kind)
                }
            }
            val title = TextView(context).apply {
                text = context.getString(card.titleRes)
                setTextColor(HybridTheme.GOLD)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
            }
            FontHelper.applyTo(title)
            cardView.addView(title)
            val value = TextView(context).apply {
                tag = "hud_value_${card.kind}"
                text = card.value
                setTextColor(HybridTheme.TEXT)
                textSize = 12f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            FontHelper.applyTo(value)
            cardView.addView(value)
            val params = GridLayout.LayoutParams(
                GridLayout.spec(row, 1f),
                GridLayout.spec(col, 1f)
            ).apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                setMargins(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
            }
            container.addView(cardView, params)
        }
        Log.d(TAG, "cards=6")
    }

    /** Har card tap par us ka screen khul jaye. */
    fun onCardTap(context: Context, kind: String) {
        try {
            when (kind) {
                KIND_VOICE -> {
                    context.startActivity(Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra("auto_listen", true)
                    })
                }
                KIND_MEMORY -> {
                    context.startActivity(Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra("raees_voice_text", "aaj kya yaad rakha")
                    })
                }
                KIND_WEB -> {
                    context.startActivity(Intent(context, NewsHub::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
                KIND_IMAGES -> {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            type = "image/*"
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(context, context.getString(R.string.hud_no_image), Toast.LENGTH_SHORT).show()
                    }
                }
                KIND_EMAIL -> {
                    Toast.makeText(context, context.getString(R.string.hud_mail_connect), Toast.LENGTH_SHORT).show()
                    Log.d(TAG, "email not connected")
                }
                KIND_PHONE -> {
                    context.startActivity(Intent(context, DialerActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
                else -> Log.d(TAG, "unknown card kind=$kind")
            }
            Log.d(TAG, "card tapped kind=$kind")
        } catch (e: Exception) {
            Log.e(TAG, "card tap failed kind=$kind: ${e.message}")
        }
    }
}
