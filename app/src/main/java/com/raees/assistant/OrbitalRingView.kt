package com.raees.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Orbital app ring (Stage 3 Step 1, Full Plan feature 36).
 *
 * Home screen ke beech mein gol reactor core, us ke gird apps ka ring
 * jo dheere ghoomta hai aur ungli se bhi ghoomta hai. Core tap par
 * assistant khulta hai, ring par app tap par app khulti hai. Ring mein
 * zyada se zyada 12 apps hote hain, baqi apps neeche paged grid mein
 * hote hain (LauncherActivity, "Apps" pages wese hi rahte hain).
 *
 * Reactor ka look Stage 1 wala hi hai: ReactorPainter use hota hai,
 * rang/size/pulse rings ReactorSettings se aate hain.
 */
class OrbitalRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** Core tap par assistant khule, app tap par app khule. */
    var onCoreTap: (() -> Unit)? = null
    var onAppTap: ((LauncherActivity.AppInfo) -> Unit)? = null

    /**
     * Royal feature ring (v0.2.0): ring par apps ki jagah 8 feature
     * buttons (Chat, Tools, Vision, Media, Code, Memory, Search,
     * Tasks) — Royal mockup jesa. Sirf Royal theme mein chalta hai;
     * baaki themes mein pehle jesa app ring rehta hai. Feature ka
     * kaam LauncherActivity mein hota hai (onFeatureTap), yahan sirf
     * draw + hit test hai — koi logic change nahi.
     */
    data class FeatureItem(val id: String, val label: String, val iconRes: Int)

    var onFeatureTap: ((FeatureItem) -> Unit)? = null

    private var features: List<FeatureItem> = emptyList()
    private var featureDrawables: Map<String, Drawable> = emptyMap()

    /** Ring par features dikhao (Royal). Apps wese hi set rehte hain. */
    var useFeatures: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    fun setFeatures(items: List<FeatureItem>) {
        features = items
        featureDrawables = items.mapNotNull { item ->
            val d = androidx.core.content.ContextCompat.getDrawable(context, item.iconRes)
            if (d != null) item.id to d else null
        }.toMap()
        invalidate()
    }

    /**
     * Step 2 (v0.1.9): true ho to beech wala canvas core NAHI banta,
     * us ki jagah peeche ReactorCoreView (3D shader) dikhta hai.
     * Ring, drag, core tap aur app tap wese hi rehte hain.
     */
    var use3dCore: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private var apps: List<LauncherActivity.AppInfo> = emptyList()
    private var iconBitmaps: Map<String, Bitmap> = emptyMap()

    /** Drag se jama hua angle, spin animator is ke upar ghoomta hai. */
    private var baseAngle = -90f
    private var spinAngle = 0f
    private var pulse = 1f
    private var spinAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null

    /** Hit test ke liye icon ki jagah (x, y, app). */
    private var iconSpots: List<Triple<Float, Float, LauncherActivity.AppInfo>> = emptyList()

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var lastTouchAngle = 0f
    private var dragged = false

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D6F4FF")
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.density
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    init {
        contentDescription = "Reactor home, apps ka ring"
        startSpin()
        startPulse()
    }

    /** Ring ki apps: zyada se zyada 12, icon bitmap pehle se banao. */
    fun setApps(newApps: List<LauncherActivity.AppInfo>) {
        apps = newApps.take(12)
        val sizePx = (56 * resources.displayMetrics.density).toInt()
        iconBitmaps = apps.associate { it.packageName to drawableToBitmap(it.icon, sizePx) }
        invalidate()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null &&
            drawable.bitmap.width == sizePx && drawable.bitmap.height == sizePx
        ) {
            return drawable.bitmap
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun startSpin() {
        spinAnimator?.cancel()
        val speed = ReactorSettings.speedFactor(context)
        spinAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = (30000L * speed).toLong()
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { spinAngle = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun startPulse() {
        pulseAnimator?.cancel()
        val speed = ReactorSettings.speedFactor(context)
        pulseAnimator = ValueAnimator.ofFloat(1f, 1.06f).apply {
            duration = (2600L * speed).toLong()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** Settings badalne par animation dobara lagao (recreate ke baad bhi). */
    fun refreshSettings() {
        startSpin()
        startPulse()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val half = min(width, height) / 2f
        val accent = ReactorSettings.accentColor(context)
        val amber = Color.parseColor("#FFB300")

        // Beech mein gol reactor core (ReactorPainter, Stage 1 wala look).
        // Step 2: use3dCore ho to canvas core band, 3D shader peeche dikhta hai.
        if (!use3dCore) {
            val coreBase = half * 0.42f * ReactorSettings.sizeScale(context)
            val phase = ((pulse - 1f) / 0.06f).coerceIn(0f, 1f)
            ReactorPainter.draw(
                canvas, cx, cy, coreBase,
                spinAngle, pulse,
                listening = false,
                thinking = false,
                accent = accent,
                amber = amber,
                pulseRings = ReactorSettings.getPulseRings(context),
                pulsePhase = phase
            )
        }

        if (apps.isEmpty() && !useFeatures) return

        // Ring ka halka rasta dikhao.
        val ringR = half * 0.86f
        ringPaint.color = accent
        ringPaint.alpha = 50
        canvas.drawCircle(cx, cy, ringR, ringPaint)

        // Arc reactor tick ring (Video 4 look): bahar chhoti lakeerein,
        // ring ke ulta ghoomti hain. Sirf aik extra draw pass hai,
        // koi naya animator nahi — frame budget wesa hi rehta hai.
        if (ArcTheme.isArc(context)) {
            val tickR = half * 0.97f
            tickPaint.color = accent
            tickPaint.alpha = 140
            tickPaint.strokeWidth = 2f * resources.displayMetrics.density
            val ticks = 60
            for (i in 0 until ticks) {
                val long = i % 5 == 0
                val inner = tickR - (if (long) 10f else 5f) * resources.displayMetrics.density
                val a = Math.toRadians((-spinAngle * 0.5f + i * (360f / ticks)).toDouble())
                canvas.drawLine(
                    cx + cos(a).toFloat() * inner, cy + sin(a).toFloat() * inner,
                    cx + cos(a).toFloat() * tickR, cy + sin(a).toFloat() * tickR,
                    tickPaint
                )
            }
        }

        // Royal feature ring: gold circle + gold icon + gold label.
        // Ring dheere ghoomta hai (spinAngle, pehle jesa) — halki slow
        // rotation, Royal animation ka hissa.
        if (useFeatures && features.isNotEmpty()) {
            drawFeatures(canvas, cx, cy, ringR)
            return
        }

        // Apps ring par: har app ka icon aur naam.
        val iconPx = (56 * resources.displayMetrics.density).toInt()
        val halfIcon = iconPx / 2f
        val spots = mutableListOf<Triple<Float, Float, LauncherActivity.AppInfo>>()
        val step = 360f / apps.size
        for (i in apps.indices) {
            val angle = Math.toRadians((baseAngle + spinAngle + i * step).toDouble())
            val x = cx + cos(angle).toFloat() * ringR
            val y = cy + sin(angle).toFloat() * ringR
            val bitmap = iconBitmaps[apps[i].packageName] ?: continue
            canvas.drawBitmap(bitmap, x - halfIcon, y - halfIcon, null)
            val label = apps[i].label.let { if (it.length > 10) it.take(10) + "…" else it }
            canvas.drawText(label, x, y + halfIcon + labelPaint.textSize + 4f, labelPaint)
            spots.add(Triple(x, y, apps[i]))
        }
        iconSpots = spots
    }

    /** Hit test ke liye feature button ki jagah (x, y, feature). */
    private var featureSpots: List<Triple<Float, Float, FeatureItem>> = emptyList()

    private val featureLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11f * resources.displayMetrics.density
    }
    private val featureFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val featureRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * resources.displayMetrics.density
    }
    /** Arc look: bahar wala tick ring, ulta ghoomta hai. */
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    /** Feature buttons draw karo: palette ring, icon, label
     *  (Royal gold / Arc red — rang draw waqt palette se). */
    private fun drawFeatures(canvas: Canvas, cx: Float, cy: Float, ringR: Float) {
        val palette = RoyalTheme.palette(context)
        featureLabelPaint.color = palette.text
        featureFillPaint.color =
            if (ArcTheme.isArc(context)) ArcTheme.PANEL_GLASS else RoyalTheme.PANEL_GLASS
        featureRingPaint.color = palette.accent
        val iconPx = (56 * resources.displayMetrics.density).toInt()
        val halfIcon = iconPx / 2f
        val innerPx = (28 * resources.displayMetrics.density).toInt()
        val halfInner = innerPx / 2f
        val spots = mutableListOf<Triple<Float, Float, FeatureItem>>()
        val step = 360f / features.size
        for (i in features.indices) {
            val angle = Math.toRadians((baseAngle + spinAngle + i * step).toDouble())
            val x = cx + cos(angle).toFloat() * ringR
            val y = cy + sin(angle).toFloat() * ringR
            canvas.drawCircle(x, y, halfIcon, featureFillPaint)
            canvas.drawCircle(x, y, halfIcon, featureRingPaint)
            val drawable = featureDrawables[features[i].id]
            drawable?.let {
                it.setBounds(
                    (x - halfInner).toInt(), (y - halfInner).toInt(),
                    (x + halfInner).toInt(), (y + halfInner).toInt()
                )
                it.draw(canvas)
            }
            canvas.drawText(features[i].label, x, y + halfIcon + featureLabelPaint.textSize + 4f, featureLabelPaint)
            spots.add(Triple(x, y, features[i]))
        }
        featureSpots = spots
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val cx = width / 2f
        val cy = height / 2f
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downTime = System.currentTimeMillis()
                lastTouchAngle = touchAngle(event.x, event.y, cx, cy)
                dragged = false
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = kotlin.math.hypot(event.x - downX, event.y - downY)
                if (moved > 12f) dragged = true
                if (dragged) {
                    val angle = touchAngle(event.x, event.y, cx, cy)
                    var delta = angle - lastTouchAngle
                    if (delta > 180f) delta -= 360f
                    if (delta < -180f) delta += 360f
                    baseAngle += delta
                    lastTouchAngle = angle
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (event.action == MotionEvent.ACTION_UP && !dragged &&
                    System.currentTimeMillis() - downTime < 400L
                ) {
                    handleTap(event.x, event.y, cx, cy)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun touchAngle(x: Float, y: Float, cx: Float, cy: Float): Float {
        return Math.toDegrees(atan2((y - cy).toDouble(), (x - cx).toDouble())).toFloat()
    }

    private fun handleTap(x: Float, y: Float, cx: Float, cy: Float) {
        val half = min(width, height) / 2f
        val coreBase = half * 0.42f * ReactorSettings.sizeScale(context)
        val distCenter = kotlin.math.hypot(x - cx, y - cy)
        if (distCenter <= coreBase * 1.1f) {
            onCoreTap?.invoke()
            return
        }
        val iconPx = (56 * resources.displayMetrics.density).toInt()
        var best: LauncherActivity.AppInfo? = null
        var bestDist = Float.MAX_VALUE
        for ((ix, iy, app) in iconSpots) {
            val d = kotlin.math.hypot(x - ix, y - iy)
            if (d < bestDist) {
                bestDist = d
                best = app
            }
        }
        // Royal feature ring: feature button tap par us ka kaam.
        if (useFeatures) {
            var bestFeature: FeatureItem? = null
            var bestFeatureDist = Float.MAX_VALUE
            for ((fx, fy, feature) in featureSpots) {
                val d = kotlin.math.hypot(x - fx, y - fy)
                if (d < bestFeatureDist) {
                    bestFeatureDist = d
                    bestFeature = feature
                }
            }
            if (bestFeature != null && bestFeatureDist <= iconPx * 0.9f) {
                onFeatureTap?.invoke(bestFeature)
            }
            return
        }
        if (best != null && bestDist <= iconPx * 0.9f) {
            onAppTap?.invoke(best)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        spinAnimator?.cancel()
        pulseAnimator?.cancel()
    }

    /** Battery rule: screen par nazar na aaye to animation band,
     *  wapas aaye to dobara shuru. Frame sirf visible par banta hai. */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) {
            if (spinAnimator?.isRunning != true) startSpin()
            if (pulseAnimator?.isRunning != true) startPulse()
        } else {
            spinAnimator?.cancel()
            pulseAnimator?.cancel()
        }
    }
}
