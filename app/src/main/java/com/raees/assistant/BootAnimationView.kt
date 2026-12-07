package com.raees.assistant

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.Log
import android.view.View

/**
 * Step 6 (v0.1.9): boot intro animation (Full Plan feature 45,
 * test item 48).
 *
 * App khulte waqt reactor intro: teen phailte hue rings, ghoomta
 * hua arc, beech mein "RAEES" ubhar kar aata hai. Animation 1.8
 * second ki hai, phir halke se fade ho kar khatam ho jati hai.
 * play() dobara bhi chalaya ja sakta hai (test hook se).
 *
 * ReactorPainter ka look wesa hi hai (cyan rings, gold arc), sirf
 * ye intro animation hai, reactor ka drawing code nahi badla.
 */
class BootAnimationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val TAG = "RaeesBoot"
        const val DURATION_MS = 1800L
    }

    private var progress = 0f
    private var animator: ValueAnimator? = null

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = HybridTheme.CYAN
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        color = HybridTheme.GOLD
        strokeCap = Paint.Cap.ROUND
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = HybridTheme.TEXT
        textSize = 64f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    /** Animation chalao, khatam ho to onDone bulao. */
    fun play(onDone: () -> Unit) {
        animator?.cancel()
        progress = 0f
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DURATION_MS
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onDone()
                }
            })
        }
        animator = anim
        anim.start()
        Log.d(TAG, "animation shown")
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = kotlin.math.min(width, height) * 0.42f
        // Teen phailte hue rings: har ring aik cycle mein bahar
        // jati hai aur halki hoti jati hai.
        for (i in 0 until 3) {
            val frac = (progress + i / 3f) % 1f
            val radius = maxR * frac
            ringPaint.alpha = ((1f - frac) * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, radius, ringPaint)
        }
        // Ghoomta hua gold arc.
        val arcRect = RectF(cx - maxR * 0.55f, cy - maxR * 0.55f, cx + maxR * 0.55f, cy + maxR * 0.55f)
        canvas.save()
        canvas.rotate(progress * 360f, cx, cy)
        canvas.drawArc(arcRect, 0f, 240f, false, arcPaint)
        canvas.restore()
        // Beech mein "RAEES" ubhar kar aata hai.
        textPaint.alpha = (progress * 255f).toInt().coerceIn(0, 255)
        canvas.drawText("RAEES", cx, cy + textPaint.textSize / 3f, textPaint)
    }
}
