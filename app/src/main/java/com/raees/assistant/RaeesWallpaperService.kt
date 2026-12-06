package com.raees.assistant

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.min

/**
 * Raees live wallpaper (v0.1.7): ghoomta reactor, home + lock screen par.
 *
 * Battery rules (plan Section 4):
 * - Sirf tab draw kare jab wallpaper dikh raha ho (onVisibilityChanged).
 * - Max 30 fps (33ms delay), frame halka hai (aik canvas draw).
 * - Surface khatam ho to handler band, koi background kaam nahi.
 *
 * Live wallpaper sirf system picker se lagta hai, user confirm kare
 * to hi lagta hai. App khud se wallpaper set nahi kar sakti.
 */
class RaeesWallpaperService : WallpaperService() {

    override fun onCreateEngine(): WallpaperService.Engine = ReactorEngine()

    inner class ReactorEngine : WallpaperService.Engine() {

        private var visible = false
        private var rotation = 0f
        private var pulse = 1f
        private var pulseDir = 1f
        private val handler = Handler(Looper.getMainLooper())

        // Step 2 (v0.1.9): 3D core renderer. Init fail ho to canvas
        // fallback (eglFailed), draw 3 dafa fail ho to bhi canvas.
        private var egl: ReactorCoreEgl? = null
        private var eglFailed = false
        private var eglDrawFails = 0
        private val startTime = SystemClock.uptimeMillis()

        private val drawRunnable = object : Runnable {
            override fun run() {
                if (!visible) return
                drawFrame()
                handler.postDelayed(this, 33L)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible) {
                handler.removeCallbacks(drawRunnable)
                handler.post(drawRunnable)
            } else {
                handler.removeCallbacks(drawRunnable)
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            visible = false
            handler.removeCallbacks(drawRunnable)
            try {
                egl?.release()
            } catch (e: Exception) {
            }
            egl = null
            eglFailed = false
            eglDrawFails = 0
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            if (tryDraw3d(holder)) return
            drawCanvasFrame(holder)
        }

        /**
         * 3D core aik frame: EGL init/draw. true matlab frame ban gaya.
         * lockCanvas aur EGL aik surface par kabhi mix nahi hote, is
         * liye 3D fail ho to ye false deta hai aur caller canvas par
         * jata hai. Init fail ho to dobara koshish nahi (eglFailed).
         */
        private fun tryDraw3d(holder: SurfaceHolder): Boolean {
            if (eglFailed) return false
            try {
                var renderer = egl
                if (renderer == null) {
                    val candidate = ReactorCoreEgl()
                    if (!candidate.init(holder.surface)) {
                        candidate.release()
                        eglFailed = true
                        return false
                    }
                    egl = candidate
                    renderer = candidate
                }
                val frame = holder.surfaceFrame
                val width = frame.width()
                val height = frame.height()
                if (width <= 0 || height <= 0) return false
                val timeSec = (SystemClock.uptimeMillis() - startTime) / 1000f
                val accent = ReactorCoreEgl.colorToRgb(
                    ReactorSettings.accentColor(this@RaeesWallpaperService)
                )
                val ok = renderer.draw(timeSec, width, height, accent, false)
                if (!ok) {
                    eglDrawFails++
                    if (eglDrawFails >= 3) {
                        try {
                            renderer.release()
                        } catch (e: Exception) {
                        }
                        egl = null
                        eglFailed = true
                    }
                    return false
                }
                eglDrawFails = 0
                return true
            } catch (e: Exception) {
                try {
                    egl?.release()
                } catch (ignored: Exception) {
                }
                egl = null
                eglFailed = true
                return false
            }
        }

        private fun drawCanvasFrame(holder: SurfaceHolder) {
            val canvas: Canvas = try {
                holder.lockCanvas()
            } catch (e: Exception) {
                return
            } ?: return
            try {
                canvas.drawColor(Color.parseColor("#02080F"))
                val w = canvas.width.toFloat()
                val h = canvas.height.toFloat()
                // Stage 3: raftaar setting se ghoomne ki speed badle.
                val speed = ReactorSettings.speedFactor(this@RaeesWallpaperService)
                rotation = (rotation + 1.5f / speed) % 360f
                pulse += 0.01f * pulseDir
                if (pulse > 1.12f || pulse < 1f) pulseDir = -pulseDir
                // Stage 3: rang, size aur pulse rings setting se aayein.
                val phase = ((pulse - 1f) / 0.12f).coerceIn(0f, 1f)
                ReactorPainter.draw(
                    canvas,
                    w / 2f, h / 2f,
                    min(w, h) / 2f * ReactorSettings.sizeScale(this@RaeesWallpaperService),
                    rotation, pulse,
                    listening = false,
                    thinking = false,
                    accent = ReactorSettings.accentColor(this@RaeesWallpaperService),
                    amber = Color.parseColor("#FFB300"),
                    pulseRings = ReactorSettings.getPulseRings(this@RaeesWallpaperService),
                    pulsePhase = phase
                )
                // Step 2: Hybrid theme ho to lock look: upar bari sunehri
                // ghari aur tareekh (mockup 09 jesi). System lock screen
                // launcher nahi badal sakta, ye look wallpaper se aata hai.
                if (ReactorSettings.getAccent(this@RaeesWallpaperService) ==
                    ReactorSettings.ACCENT_GOLD
                ) {
                    val now = java.util.Date()
                    val timeText = SimpleDateFormat("hh:mm", Locale("en", "PK")).format(now)
                    val dateText = SimpleDateFormat("EEE, dd MMM yyyy", Locale("en", "PK")).format(now)
                    val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#D4AF37")
                        textSize = 110f
                        typeface = android.graphics.Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.CENTER
                        setShadowLayer(8f, 0f, 4f, Color.BLACK)
                    }
                    val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#D6F4FF")
                        textSize = 34f
                        textAlign = Paint.Align.CENTER
                        setShadowLayer(6f, 0f, 3f, Color.BLACK)
                    }
                    canvas.drawText(timeText, w / 2f, h * 0.18f, timePaint)
                    canvas.drawText(dateText, w / 2f, h * 0.18f + 60f, datePaint)
                }
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (e: Exception) {
                }
            }
        }
    }
}
