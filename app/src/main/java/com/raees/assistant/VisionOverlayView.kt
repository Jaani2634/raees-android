package com.raees.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Vision v0.2.0 Step 5: camera preview ke upar AR overlay
 * (plan Section 4 — object par box, Urdu label, confidence).
 *
 * Step 1 ke KDoc mein likha tha: overlay boxes Step 5 mein
 * aayenge; Step 1 mein result sirf text mein tha. Ye view
 * transparent hai, preview ke upar rehta hai, khud kuch
 * detect nahi karta — VisionActivity har frame ke baad
 * setResult chalata hai.
 *
 * Box scaling VisionPolish.scaleBox se hoti hai (uniform
 * scale, markaz mein). Bitmap ka size na ho to kuch nahi
 * banta, crash nahi. contentDescription "vision overlay"
 * hai, taake test script dump se is ki maujoodgi check kar
 * sake (custom View ka koi text nahi hota).
 */
class VisionOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC000000")
        style = Paint.Style.FILL
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD700")
        textSize = 16f * resources.displayMetrics.scaledDensity
    }

    private val facesPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD700")
        textSize = 18f * resources.displayMetrics.scaledDensity
    }

    private var boxes: List<VisionDetector.VisionObject> = emptyList()
    private var faces: Int = 0
    private var bitmapW: Int = 0
    private var bitmapH: Int = 0

    init {
        contentDescription = "vision overlay"
        setBackgroundColor(Color.TRANSPARENT)
    }

    /** Naya frame result dikhao (UI thread se chalao). */
    fun setResult(
        objects: List<VisionDetector.VisionObject>,
        faceCount: Int,
        analysedW: Int,
        analysedH: Int
    ) {
        boxes = objects
        faces = faceCount
        bitmapW = analysedW
        bitmapH = analysedH
        invalidate()
    }

    /** Overlay saaf karo (camera band ho to). */
    fun clear() {
        boxes = emptyList()
        faces = 0
        bitmapW = 0
        bitmapH = 0
        invalidate()
    }

    /** Abhi dikhaye hue boxes ki tadad (test hook ke liye). */
    fun boxCount(): Int = boxes.size

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bitmapW <= 0 || bitmapH <= 0) return
        for (obj in boxes) {
            val rect: RectF = VisionPolish.scaleBox(
                obj.left, obj.top, obj.right, obj.bottom,
                bitmapW, bitmapH, width, height
            )
            if (rect.isEmpty) continue
            canvas.drawRect(rect, boxPaint)
            val label = VisionPolish.overlayLabel(obj.labelUrdu, obj.confidence)
            val labelWidth = labelPaint.measureText(label)
            val labelTop = (rect.top - 34f).coerceAtLeast(0f)
            canvas.drawRect(
                rect.left, labelTop,
                (rect.left + labelWidth + 16f).coerceAtMost(width.toFloat()),
                labelTop + 30f,
                labelBgPaint
            )
            canvas.drawText(label, rect.left + 8f, labelTop + 22f, labelPaint)
        }
        if (faces > 0) {
            canvas.drawText(
                "Chehre: $faces",
                16f, 40f, facesPaint
            )
        }
    }
}
