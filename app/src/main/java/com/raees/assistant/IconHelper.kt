package com.raees.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/**
 * App icons ko Jarvis style deta hai: cyan glow, rounded corners.
 * Asal icon badla nahi jata, sirf us ke gird frame banta hai.
 */
object IconHelper {
    fun processIcon(context: Context, drawable: Drawable, sizePx: Int): Drawable {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val rect = RectF(3f, 3f, sizePx - 3f, sizePx - 3f)
        paint.color = Color.parseColor("#0A1A26")
        canvas.drawRoundRect(rect, sizePx * 0.22f, sizePx * 0.22f, paint)

        paint.style = Paint.Style.STROKE
        paint.color = Color.parseColor("#00E5FF")
        paint.strokeWidth = 3f
        canvas.drawRoundRect(rect, sizePx * 0.22f, sizePx * 0.22f, paint)

        val iconSize = (sizePx * 0.7).toInt()
        val src = drawableToBitmap(drawable, iconSize)
        val left = ((sizePx - iconSize) / 2).toFloat()
        canvas.drawBitmap(src, left, left, null)
        return BitmapDrawable(context.resources, bitmap)
    }

    private fun drawableToBitmap(drawable: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }
}
