package com.raees.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Jarvis arc reactor. Har state ki alag animation hoti hai:
 * IDLE: dheere ghoomna, halki pulse.
 * LISTENING: tez ghoomna, mic ring chamakti hai.
 * SPEAKING: core pulse karta hai, ring dheere ghoomti hai.
 * THINKING: chhota spinner, tez ghoomne wala dashed arc.
 */
class ReactorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class ReactorState {
        IDLE, LISTENING, SPEAKING, THINKING
    }

    var state: ReactorState = ReactorState.IDLE
        private set

    private var rotationDeg = 0f
    private var pulse = 1f
    private var rotationAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null
    private var emotionColor: Int = Color.parseColor("#00E5FF")

    /** Emotion ke hisab se reactor ka color badalta hai. */
    fun setEmotion(emotion: EmotionEngine.Emotion) {
        emotionColor = emotion.color
        ringPaint.color = emotionColor
        invalidate()
    }

    private val cyan = Color.parseColor("#00E5FF")
    private val amber = Color.parseColor("#FFB300")
    private val dimCyan = Color.parseColor("#1A7F99")

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = cyan
    }
    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = dimCyan
        pathEffect = DashPathEffect(floatArrayOf(30f, 18f), 0f)
    }
    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = amber
    }
    private val spinnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        color = cyan
        strokeCap = Paint.Cap.ROUND
    }
    private val micRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = cyan
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        applyStateAnimation()
    }

    fun setState(newState: ReactorState) {
        if (state == newState) return
        state = newState
        applyStateAnimation()
        invalidate()
    }

    private fun applyStateAnimation() {
        rotationAnimator?.cancel()
        pulseAnimator?.cancel()
        when (state) {
            ReactorState.IDLE -> {
                startRotation(9000L)
                startPulse(1f, 1.06f, 2600L)
            }
            ReactorState.LISTENING -> {
                startRotation(1200L)
                startPulse(1f, 1.12f, 900L)
            }
            ReactorState.SPEAKING -> {
                startRotation(2200L)
                startPulse(1f, 1.18f, 450L)
            }
            ReactorState.THINKING -> {
                startRotation(600L)
                startPulse(1f, 1.04f, 1200L)
            }
        }
    }

    private fun startRotation(durationMs: Long) {
        rotationAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = durationMs
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { rotationDeg = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun startPulse(from: Float, to: Float, durationMs: Long) {
        pulseAnimator = ValueAnimator.ofFloat(from, to).apply {
            duration = durationMs
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val base = min(width, height) / 2f
        val outer = base * 0.96f
        val mid = base * 0.72f
        val inner = base * 0.48f

        // Mic ring: sunte waqt chamakti hai, baaki waqt halki.
        micRingPaint.alpha = if (state == ReactorState.LISTENING) 255 else 70
        micRingPaint.strokeWidth = if (state == ReactorState.LISTENING) 6f else 3f
        canvas.drawCircle(cx, cy, outer, micRingPaint)

        // Ghoomte hue dashed rings.
        canvas.save()
        canvas.rotate(rotationDeg, cx, cy)
        canvas.drawCircle(cx, cy, mid, dashedPaint)
        val arcRect = RectF(cx - inner, cy - inner, cx + inner, cy + inner)
        canvas.drawArc(arcRect, 0f, 220f, false, amberPaint)
        canvas.drawArc(arcRect, 180f, 90f, false, ringPaint)
        canvas.restore()

        // Thinking spinner: chhota tez arc, core ke upar.
        if (state == ReactorState.THINKING) {
            val spinRect = RectF(cx - inner * 0.6f, cy - inner * 0.6f, cx + inner * 0.6f, cy + inner * 0.6f)
            canvas.save()
            canvas.rotate(-rotationDeg * 2f, cx, cy)
            canvas.drawArc(spinRect, 0f, 120f, false, spinnerPaint)
            canvas.restore()
        }

        // Core: pulse ke sath glow.
        val coreR = inner * 0.42f * pulse
        val gradient = RadialGradient(
            cx, cy, coreR,
            intArrayOf(Color.WHITE, cyan, Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        corePaint.shader = gradient
        canvas.drawCircle(cx, cy, coreR, corePaint)
        corePaint.shader = null

        // Listening dots: reactor ke gird chhote dots.
        if (state == ReactorState.LISTENING) {
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = amber }
            for (i in 0 until 8) {
                val angle = Math.toRadians((i * 45 + rotationDeg).toDouble())
                val x = cx + cos(angle).toFloat() * outer * 0.86f
                val y = cy + sin(angle).toFloat() * outer * 0.86f
                canvas.drawCircle(x, y, 6f, dotPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rotationAnimator?.cancel()
        pulseAnimator?.cancel()
    }
}
