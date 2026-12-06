package com.raees.assistant

import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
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

    override fun onCreateEngine(): Engine = ReactorEngine()

    inner class ReactorEngine : Engine() {

        private var visible = false
        private var rotation = 0f
        private var pulse = 1f
        private var pulseDir = 1f
        private val handler = Handler(Looper.getMainLooper())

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
        }

        private fun drawFrame() {
            val holder = surfaceHolder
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
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (e: Exception) {
                }
            }
        }
    }
}
