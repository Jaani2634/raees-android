package com.raees.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/**
 * App icons ko Jarvis style deta hai: v0.1.7 se angular sci-fi frame
 * (mockup jaisa, cut corners), accent rang se. Asal icon badla nahi
 * jata, sirf us ke gird frame banta hai.
 */
object IconHelper {
    fun processIcon(context: Context, drawable: Drawable, sizePx: Int): Drawable {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Angular frame: cut corners wala panel + accent border.
        val cut = sizePx * 0.14f
        val frame = Path().apply {
            moveTo(cut, 3f)
            lineTo(sizePx - cut, 3f)
            lineTo(sizePx - 3f, cut)
            lineTo(sizePx - 3f, sizePx - cut)
            lineTo(sizePx - cut, sizePx - 3f)
            lineTo(cut, sizePx - 3f)
            lineTo(3f, sizePx - cut)
            lineTo(3f, cut)
            close()
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.parseColor("#0A1A26")
        canvas.drawPath(frame, paint)

        paint.style = Paint.Style.STROKE
        paint.color = LauncherPrefs.accentColor(context)
        paint.strokeWidth = 3f
        canvas.drawPath(frame, paint)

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
