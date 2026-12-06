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
        // Stage 3: raftaar setting se durations badlein.
        val speed = ReactorSettings.speedFactor(context)
        when (state) {
            ReactorState.IDLE -> {
                startRotation((9000L * speed).toLong())
                startPulse(1f, 1.06f, (2600L * speed).toLong())
            }
            ReactorState.LISTENING -> {
                startRotation((1200L * speed).toLong())
                startPulse(1f, 1.12f, (900L * speed).toLong())
            }
            ReactorState.SPEAKING -> {
                startRotation((2200L * speed).toLong())
                startPulse(1f, 1.18f, (450L * speed).toLong())
            }
            ReactorState.THINKING -> {
                startRotation((600L * speed).toLong())
                startPulse(1f, 1.04f, (1200L * speed).toLong())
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
        // Stage 3: size setting se base badle, rang setting se accent.
        val base = min(width, height) / 2f * ReactorSettings.sizeScale(context)
        // Emotion ka rang ho to wo, warna reactor setting ka rang.
        val accent = emotionColor ?: ReactorSettings.accentColor(context)
        val phase = ((pulse - 1f) / 0.18f).coerceIn(0f, 1f)
        ReactorPainter.draw(
            canvas, cx, cy, base,
            rotationDeg, pulse,
            listening = state == ReactorState.LISTENING,
            thinking = state == ReactorState.THINKING,
            accent = accent,
            amber = android.graphics.Color.parseColor("#FFB300"),
            pulseRings = ReactorSettings.getPulseRings(context),
            pulsePhase = phase
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rotationAnimator?.cancel()
        pulseAnimator?.cancel()
    }
}
