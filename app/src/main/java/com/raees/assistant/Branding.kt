package com.raees.assistant

import android.animation.ValueAnimator
import android.graphics.Color
import android.view.animation.LinearInterpolator
import android.widget.TextView

/**
 * LOCKED BRANDING: "Raees by Junaid Nazeer".
 *
 * Ye text hardcode hai, kabhi change nahi hota: na settings se, na update
 * se, na server se. Launcher aur Assistant dono par hamesha dikhta hai,
 * bara, glowing, aur glow animation ke sath.
 */
object Branding {
    const val BRAND_TEXT = "Raees by Junaid Nazeer"

    private var glowAnimator: ValueAnimator? = null

    fun applyTo(textView: TextView) {
        textView.text = BRAND_TEXT
        startGlow(textView)
    }

    private fun startGlow(textView: TextView) {
        glowAnimator?.cancel()
        glowAnimator = ValueAnimator.ofFloat(8f, 26f).apply {
            duration = 1600L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val radius = it.animatedValue as Float
                textView.setShadowLayer(radius, 0f, 0f, Color.parseColor("#00E5FF"))
                textView.invalidate()
            }
            start()
        }
    }
}
