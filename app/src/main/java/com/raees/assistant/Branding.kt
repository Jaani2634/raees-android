package com.raees.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.animation.LinearInterpolator
import android.animation.ValueAnimator
import android.widget.TextView

/**
 * Raees v7 branding: CONFIG, hardcode NA karo.
 *
 * Brand text do hisson se banta hai:
 * - Assistant ka naam (default "Raees", user Settings se badal sakta hai)
 * - Byline (default "By Junaid Nazeer", CONFIG hai)
 *
 * Byline user is waqt change nahi kar sakta. Wo sirf future update se
 * change hogi: server ki /api/branding se naya byline aayega to app use
 * save kar lega (SettingsStore.setBrandingByline), ya naye APK me naya
 * default hoga. Is liye display text hamesha SettingsStore se banta hai,
 * code me koi hardcode brand string nahi hai.
 *
 * DEFAULT_NAME aur DEFAULT_BYLINE sirf config defaults hain, display
 * string nahi. Koi bhi screen in ko seedha text me nahi lagati.
 */
object Branding {
    const val DEFAULT_NAME = "Raees"
    const val DEFAULT_BYLINE = "By Junaid Nazeer"

    /** Poora brand text, settings se bana hua. */
    fun brandText(context: Context): String {
        return SettingsStore.getAssistantName(context) +
            " " + SettingsStore.getBrandingByline(context)
    }

    /** Server se aaya byline save karo (future update ka rasta). */
    fun syncFromServer(context: Context, byline: String?) {
        if (!byline.isNullOrBlank()) {
            SettingsStore.setBrandingByline(context, byline)
        }
    }

    fun applyTo(textView: TextView) {
        textView.text = brandText(textView.context)
        // Royal theme: gold serif title (professional look), gold glow.
        if (RoyalTheme.isRoyal(textView.context)) {
            textView.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textView.setTextColor(RoyalTheme.GOLD)
            startGlow(textView, RoyalTheme.GOLD)
            return
        }
        // Arc theme: Orbitron brand, red glow (Video 4 look).
        if (ArcTheme.isArc(textView.context)) {
            FontHelper.applyBrand(textView)
            textView.setTextColor(ArcTheme.RED)
            startGlow(textView, ArcTheme.RED)
            return
        }
        // v0.1.7: brand text hamesha Orbitron (heading font).
        FontHelper.applyBrand(textView)
        startGlow(textView)
    }

    private var glowAnimator: ValueAnimator? = null

    private fun startGlow(textView: TextView, glowColor: Int = Color.parseColor("#00E5FF")) {
        glowAnimator?.cancel()
        glowAnimator = ValueAnimator.ofFloat(8f, 26f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val radius = it.animatedValue as Float
                textView.setShadowLayer(radius, 0f, 0f, glowColor)
                textView.invalidate()
            }
            start()
        }
    }
}
