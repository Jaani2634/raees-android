package com.raees.assistant

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable

/**
 * Hybrid theme (Step 2, v0.1.9): gold + cyan + red, dark premium.
 *
 * Mockups (your_files/raees-redesign-styles/09 se 12) ka palette:
 * sunehra core aur headings, cyan user aur info, laal power ring aur
 * alerts, gehra background. Saari nayi screens (NEWS hub, drawer,
 * categories, chat bubbles) yahi rang aur yahi glass panels istemal
 * karti hain, taake poora mobile aik jesa lage (Section 11.2).
 *
 * Koi naya resource nahi: drawables code se bante hain, rang yahan
 * aik jagah se aate hain. Cut-corner frame IconHelper ke frame jesa
 * hai, sirf Hybrid rangon mein.
 */
object HybridTheme {

    val GOLD: Int = Color.parseColor("#D4AF37")
    val GOLD_BRIGHT: Int = Color.parseColor("#FFD98A")
    val CYAN: Int = Color.parseColor("#00E5FF")
    val RED: Int = Color.parseColor("#FF453A")
    val AMBER: Int = Color.parseColor("#FFB300")
    val BG: Int = Color.parseColor("#02080F")
    val PANEL: Int = Color.parseColor("#0A1A26")
    val TEXT: Int = Color.parseColor("#D6F4FF")
    val TEXT_DIM: Int = Color.parseColor("#B3D2DE")

    /** dp ko pixels mein badlo. */
    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    /**
     * Aik panel banao: rang wali border, diya hua fill, gol kone.
     * glassPanel/solidPanel aur RoyalTheme dono yahi istemal karte
     * hain, taake panel ka code aik jagah rahe (duplicate nahi).
     * Fill Royal theme mein garam hota hai, warna Hybrid wala.
     */
    fun panel(context: Context, borderColor: Int, fillHex: String): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, 16f).toFloat()
            setColor(Color.parseColor(fillHex))
            setStroke(dp(context, 2f), borderColor)
        }
    }

    /**
     * Sheeshe jesa panel: halka dark fill, rang wali border, gol kone.
     * Lock mockup ke notification cards aur chat mockup ke bubbles
     * isi pattern par hain (cyan ya gold border).
     */
    fun glassPanel(context: Context, borderColor: Int): GradientDrawable =
        panel(
            context, borderColor,
            when {
                ArcTheme.isArc(context) -> "#CC160608"
                RoyalTheme.isRoyal(context) -> "#CC1A0F08"
                else -> "#CC0A1A26"
            }
        )

    /**
     * Opaque panel: glassPanel jesa, lekin poora solid fill. Overlay
     * jesi floating windows ke liye hai, jahan peeche wali screen ka
     * text jhalakna nahi chahiye (Step 3 check run #113: call overlay
     * ke peeche home strip ka TIME/DATE/WEATHER dikh raha tha).
     */
    fun solidPanel(context: Context, borderColor: Int): GradientDrawable =
        panel(
            context, borderColor,
            when {
                ArcTheme.isArc(context) -> "#FF160608"
                RoyalTheme.isRoyal(context) -> "#FF1A0F08"
                else -> "#FF0A1A26"
            }
        )

    /** User ka bubble: cyan border (chat mockup, daayein taraf). */
    fun userBubble(context: Context): GradientDrawable = glassPanel(context, CYAN)

    /** Raees ka bubble: gold border (chat mockup, baayein taraf). */
    fun raeesBubble(context: Context): GradientDrawable = glassPanel(context, GOLD)

    /** Cut-corner frame: mockup ke panels jese kate hue kone. */
    fun cutCornerFrame(context: Context, borderColor: Int): Drawable =
        CutCornerDrawable(borderColor, dp(context, 2f).toFloat(), dp(context, 14f).toFloat())

    /**
     * Kate hue konon wala frame, aik Drawable ke tor par. IconHelper
     * ka frame sirf icons ke liye tha, ye kisi bhi view par lagta hai.
     */
    class CutCornerDrawable(
        private val borderColor: Int,
        private val strokeWidth: Float,
        private val cut: Float
    ) : Drawable() {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            this.strokeWidth = strokeWidth
        }

        override fun draw(canvas: android.graphics.Canvas) {
            val b = bounds
            val left = b.left + strokeWidth / 2f
            val top = b.top + strokeWidth / 2f
            val right = b.right - strokeWidth / 2f
            val bottom = b.bottom - strokeWidth / 2f
            val path = Path().apply {
                moveTo(left + cut, top)
                lineTo(right - cut, top)
                lineTo(right, top + cut)
                lineTo(right, bottom - cut)
                lineTo(right - cut, bottom)
                lineTo(left + cut, bottom)
                lineTo(left, bottom - cut)
                lineTo(left, top + cut)
                close()
            }
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
