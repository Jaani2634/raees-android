package com.raees.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin
import kotlin.random.Random

/**
 * Bolte aur sunte waqt waveform bars. Amplitude 0..1 hoti hai,
 * online mic se onRmsChanged se aati hai, offline Vosk se audio level se.
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barCount = 24
    private val bars = FloatArray(barCount) { 0.15f }
    private var amplitude = 0f
    private var active = false
    private var phase = 0f

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Styled theme: palette bars (Royal gold / Arc red);
        // warna pehle jesi cyan bars.
        color = if (RoyalTheme.isStyled(context)) RoyalTheme.palette(context).accent
            else Color.parseColor("#00E5FF")
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (active) {
                phase += 0.35f
                for (i in bars.indices) {
                    val wave = (sin(phase + i * 0.7f) * 0.5f + 0.5f)
                    val noise = Random.nextFloat() * 0.25f
                    bars[i] = 0.12f + amplitude.coerceIn(0f, 1f) * (0.25f + wave * 0.6f + noise)
                }
                invalidate()
                handler.postDelayed(this, 70L)
            }
        }
    }

    /** Mic ya TTS se aane wali awaz ki taqat, 0 se 1 tak. */
    fun setAmplitude(level: Float) {
        amplitude = level.coerceIn(0f, 1f)
    }

    /** Bolna ya sunna shuru ho to true, warna false. */
    fun setActive(isActive: Boolean) {
        if (active == isActive) return
        active = isActive
        if (active) {
            handler.post(tick)
        } else {
            handler.removeCallbacks(tick)
            for (i in bars.indices) bars[i] = 0.12f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val gap = width.toFloat() / barCount
        val midY = height / 2f
        for (i in bars.indices) {
            val h = bars[i] * height * 0.9f
            val x = gap * i + gap / 2f
            canvas.drawLine(x, midY - h / 2f, x, midY + h / 2f, barPaint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(tick)
    }
}
