package com.raees.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Vision v0.2.0 Step 1: Vision Eye reactor (plan Section 4).
 *
 * Cyan rang ki aankh: bahar ring, andar chamakta core. Jab Raees
 * dekh raha ho (scanning on) to pulse karta hai (halki saans
 * jaisi animation); band ho to static rehta hai. Gold eye nahi,
 * cyan eye hai (plan: cyan Vision Eye, gold sirf accent).
 *
 * Locked GUI rule: aik chhota saaf view, koi clutter nahi.
 * ValueAnimator hai, is liye onDetachedFromWindow mein band
 * karna lazmi hai (leak nahi).
 */
class VisionEyeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
        alpha = 40
    }

    private var pulse = 0f
    private var animator: ValueAnimator? = null

    /** Pulse chalao (dekh raha hai) ya band karo (static). */
    fun setScanning(scanning: Boolean) {
        if (scanning) {
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1600L
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    interpolator = LinearInterpolator()
                    addUpdateListener { animation ->
                        pulse = animation.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            animator?.cancel()
            animator = null
            pulse = 0f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val base = minOf(width, height) / 2f
        val ringRadius = base * 0.86f
        val glowRadius = base * (0.62f + 0.12f * pulse)
        val coreRadius = base * (0.34f + 0.08f * pulse)
        glowPaint.alpha = (30 + (50 * pulse)).toInt()
        canvas.drawCircle(centerX, centerY, glowRadius, glowPaint)
        canvas.drawCircle(centerX, centerY, ringRadius, ringPaint)
        canvas.drawCircle(centerX, centerY, coreRadius, corePaint)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
