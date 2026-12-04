package com.raees.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.min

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
    private var emotionColor: Int? = null

    /** Emotion ke hisab se reactor ka color badalta hai. */
    fun setEmotion(emotion: EmotionEngine.Emotion) {
        emotionColor = emotion.color
        invalidate()
    }

    init {
        applyStateAnimation()
    }

    fun setState(newState: ReactorState) {
        if (state == newState) return
        state = newState
        applyStateAnimation()
        invalidate()
    }

    /** Stage 2 HudState se state badlo (STANDBY = IDLE). */
    fun setHudState(hudState: HudState) {
        setState(hudState.toReactorState())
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
        // Emotion ka rang ho to wo, warna chuna hua accent (cyan default).
        val accent = emotionColor ?: LauncherPrefs.accentColor(context)
        ReactorPainter.draw(
            canvas, cx, cy, base,
            rotationDeg, pulse,
            listening = state == ReactorState.LISTENING,
            thinking = state == ReactorState.THINKING,
            accent = accent,
            amber = android.graphics.Color.parseColor("#FFB300")
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rotationAnimator?.cancel()
        pulseAnimator?.cancel()
    }
}
