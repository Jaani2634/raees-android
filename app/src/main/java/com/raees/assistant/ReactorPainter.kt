package com.raees.assistant

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Reactor drawing, aik jagah se: ReactorView (HUD + launcher) aur
 * RaeesWallpaperService (live wallpaper) dono yahi use karte hain.
 *
 * Mockup jaisa detail: 60 tick marks, 5 concentric rings, 3 segmented
 * arcs, canvas text ("ARC REACTOR • ONLINE", "CORE OUTPUT: 98.6% • STABLE"),
 * glowing core, listening dots, thinking spinner.
 *
 * Paint objects aik dafa bante hain, onDraw me allocate nahi hota.
 */
object ReactorPainter {

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    private val thinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        pathEffect = DashPathEffect(floatArrayOf(30f, 18f), 0f)
    }
    private val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
        color = Color.parseColor("#FFB300")
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFB300")
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spinnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
    }

    /**
     * Reactor banao. base = view ke chhote side ka aadha (radius).
     * rotationDeg ghoomne wale hisse ka angle hai, pulse 1.0..1.2 core ki
     * dhadkan hai. listening/thinking state ke hisab se dots aur
     * spinner dikhte hain. pulseRings (Stage 3) core ke gird phailte
     * hue rings ki tadad hai, pulsePhase 0..1 un ki phailao ki halat hai.
     */
    fun draw(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        base: Float,
        rotationDeg: Float,
        pulse: Float,
        listening: Boolean,
        thinking: Boolean,
        accent: Int,
        amber: Int,
        pulseRings: Int = 2,
        pulsePhase: Float = 0f
    ) {
        val outer = base * 0.96f
        val tickR = base * 0.88f
        val mid = base * 0.72f
        val inner = base * 0.48f
        val coreR = inner * 0.42f * pulse

        ringPaint.color = accent
        thinPaint.color = accent
        dashedPaint.color = accent
        tickPaint.color = accent
        amberPaint.color = amber
        spinnerPaint.color = accent
        textPaint.color = accent

        // Bahari mic ring: sunte waqt chamakti hai.
        thinPaint.alpha = if (listening) 255 else 90
        thinPaint.strokeWidth = if (listening) 6f else 3f
        canvas.drawCircle(cx, cy, outer, thinPaint)

        // 60 tick marks: har 6 degree par, har 5th bara.
        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6).toDouble())
            val long = i % 5 == 0
            val r1 = tickR - if (long) 14f else 7f
            val r2 = tickR
            tickPaint.alpha = if (long) 255 else 120
            tickPaint.strokeWidth = if (long) 4f else 2f
            canvas.drawLine(
                cx + cos(angle).toFloat() * r1,
                cy + sin(angle).toFloat() * r1,
                cx + cos(angle).toFloat() * r2,
                cy + sin(angle).toFloat() * r2,
                tickPaint
            )
        }

        // 5 concentric rings.
        thinPaint.alpha = 70
        thinPaint.strokeWidth = 2f
        canvas.drawCircle(cx, cy, base * 0.80f, thinPaint)
        canvas.drawCircle(cx, cy, base * 0.60f, thinPaint)
        canvas.drawCircle(cx, cy, base * 0.38f, thinPaint)
        ringPaint.alpha = 200
        ringPaint.strokeWidth = 3f
        canvas.drawCircle(cx, cy, base * 0.52f, ringPaint)

        // Ghoomte hue dashed ring + segmented arcs.
        canvas.save()
        canvas.rotate(rotationDeg, cx, cy)
        dashedPaint.alpha = 200
        canvas.drawCircle(cx, cy, mid, dashedPaint)
        val arcRect = RectF(cx - inner, cy - inner, cx + inner, cy + inner)
        canvas.drawArc(arcRect, 0f, 220f, false, amberPaint)
        canvas.drawArc(arcRect, 180f, 90f, false, ringPaint)
        val arcRect2 = RectF(cx - inner * 0.8f, cy - inner * 0.8f, cx + inner * 0.8f, cy + inner * 0.8f)
        canvas.drawArc(arcRect2, 90f, 60f, false, amberPaint)
        canvas.restore()

        // Canvas text, arc par: mockup jaisa.
        textPaint.textSize = min(base * 0.055f, 22f)
        textPaint.alpha = 220
        val topPath = Path()
        topPath.addArc(
            RectF(cx - outer * 0.86f, cy - outer * 0.86f, cx + outer * 0.86f, cy + outer * 0.86f),
            205f, 130f
        )
        canvas.drawTextOnPath("ARC REACTOR • ONLINE", topPath, 0f, 0f, textPaint)
        val midPath = Path()
        midPath.addArc(
            RectF(cx - mid * 0.9f, cy - mid * 0.9f, cx + mid * 0.9f, cy + mid * 0.9f),
            195f, 150f
        )
        textPaint.textSize = min(base * 0.045f, 18f)
        canvas.drawTextOnPath("CORE OUTPUT: 98.6% • STABLE", midPath, 0f, 0f, textPaint)

        // Thinking spinner.
        if (thinking) {
            val spinRect = RectF(cx - inner * 0.6f, cy - inner * 0.6f, cx + inner * 0.6f, cy + inner * 0.6f)
            canvas.save()
            canvas.rotate(-rotationDeg * 2f, cx, cy)
            canvas.drawArc(spinRect, 0f, 120f, false, spinnerPaint)
            canvas.restore()
        }

        // Core: pulse ke sath glow.
        val gradient = RadialGradient(
            cx, cy, coreR,
            intArrayOf(Color.WHITE, accent, Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        corePaint.shader = gradient
        canvas.drawCircle(cx, cy, coreR, corePaint)
        corePaint.shader = null

        // Pulse rings (Stage 3): core ke gird phailte hue halke rings.
        // Har ring core se bahar ki taraf phailti hai, phase ke sath.
        val rings = pulseRings.coerceIn(0, 3)
        for (i in 0 until rings) {
            val spread = (pulsePhase + i * 0.33f) % 1f
            val ringR = coreR * (1.25f + spread * 1.1f)
            thinPaint.color = accent
            thinPaint.alpha = (150 * (1f - spread)).toInt().coerceIn(0, 255)
            thinPaint.strokeWidth = 3f
            canvas.drawCircle(cx, cy, ringR, thinPaint)
        }
        thinPaint.alpha = 255

        // Listening dots.
        if (listening) {
            for (i in 0 until 8) {
                val angle = Math.toRadians((i * 45 + rotationDeg).toDouble())
                val x = cx + cos(angle).toFloat() * outer * 0.86f
                val y = cy + sin(angle).toFloat() * outer * 0.86f
                canvas.drawCircle(x, y, 6f, dotPaint)
            }
        }
    }
}
