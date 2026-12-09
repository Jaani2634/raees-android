package com.raees.assistant

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.util.AttributeSet
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View

/**
 * 3D reactor core ka view (Step 2, v0.1.9): TextureView + EGL thread.
 *
 * GLSurfaceView nahi liya, kyun ke launcher ka home ScrollView ke
 * andar hai aur GLSurfaceView ka surface scroll ke sath theek nahi
 * chalta. TextureView aam View ki tarah scroll hota hai, is liye ye
 * OrbitalRingView ke peeche lagta hai aur ring us ke upar draw hoti
 * hai (ring ka beech wala canvas core use3dCore par band hota hai).
 *
 * Battery rule (plan Section 4 jesa): render sirf tab jab view
 * dikh raha ho (isShown aur window visible) — tab 24 fps, warna
 * thread 150ms sota hai. Surface khatam ho ya view detach ho to
 * thread band aur EGL release. EGL init fail ho to onFallback chalta
 * hai aur OrbitalRingView canvas core wapas dikhata hai.
 */
class ReactorCoreView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : TextureView(context, attrs, defStyleAttr), TextureView.SurfaceTextureListener {

    /** EGL fail ho to aik dafa chalao (main thread par), canvas fallback ke liye. */
    var onFallback: (() -> Unit)? = null

    @Volatile
    private var running = false
    @Volatile
    private var surfaceReady = false
    @Volatile
    private var releaseRequested = false
    @Volatile
    private var eglReleased = true
    @Volatile
    private var fallbackReported = false
    @Volatile
    private var viewWidth = 0
    @Volatile
    private var viewHeight = 0

    private var renderThread: Thread? = null
    private val startTime = SystemClock.uptimeMillis()

    init {
        surfaceTextureListener = this
        contentDescription = "3D reactor core"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (renderThread?.isAlive != true) {
            running = true
            renderThread = Thread({ renderLoop() }, "RaeesCore3d").apply { start() }
        }
    }

    override fun onDetachedFromWindow() {
        running = false
        try {
            renderThread?.interrupt()
            renderThread?.join(500)
        } catch (e: Exception) {
        }
        renderThread = null
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
        surfaceReady = true
        releaseRequested = false
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        surfaceReady = false
        releaseRequested = true
        val deadline = SystemClock.uptimeMillis() + 300
        while (!eglReleased && SystemClock.uptimeMillis() < deadline) {
            try {
                Thread.sleep(10)
            } catch (e: Exception) {
                break
            }
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
    }

    private fun renderLoop() {
        var egl: ReactorCoreEgl? = null
        var surface: Surface? = null
        try {
            while (running) {
                if (releaseRequested) {
                    try {
                        egl?.release()
                    } catch (e: Exception) {
                    }
                    egl = null
                    try {
                        surface?.release()
                    } catch (e: Exception) {
                    }
                    surface = null
                    eglReleased = true
                    releaseRequested = false
                    try {
                        Thread.sleep(50)
                    } catch (e: Exception) {
                    }
                    continue
                }
                val visible = surfaceReady && isShown && windowVisibility == View.VISIBLE
                if (!visible) {
                    try {
                        Thread.sleep(150)
                    } catch (e: Exception) {
                        break
                    }
                    continue
                }
                if (egl == null) {
                    val tex = surfaceTexture
                    if (tex == null) {
                        try {
                            Thread.sleep(100)
                        } catch (e: Exception) {
                            break
                        }
                        continue
                    }
                    eglReleased = false
                    surface = Surface(tex)
                    val candidate = ReactorCoreEgl()
                    if (candidate.init(surface)) {
                        egl = candidate
                    } else {
                        candidate.release()
                        try {
                            surface.release()
                        } catch (e: Exception) {
                        }
                        surface = null
                        eglReleased = true
                        reportFallbackOnce()
                        try {
                            Thread.sleep(1000)
                        } catch (e: Exception) {
                            break
                        }
                        continue
                    }
                }
                val timeSec = (SystemClock.uptimeMillis() - startTime) / 1000f
                val accent = try {
                    ReactorCoreEgl.colorToRgb(ReactorSettings.accentColor(context))
                } catch (e: Exception) {
                    floatArrayOf(0.831f, 0.686f, 0.216f)
                }
                // Royal theme: gold plasma core + garam background.
                val royal = ThemeEngine.currentThemeId(context) == ThemeEngine.THEME_ROYAL
                val ok = egl?.draw(timeSec, viewWidth, viewHeight, accent, false, royal) == true
                if (!ok) {
                    try {
                        egl?.release()
                    } catch (e: Exception) {
                    }
                    egl = null
                    try {
                        surface?.release()
                    } catch (e: Exception) {
                    }
                    surface = null
                    eglReleased = true
                    reportFallbackOnce()
                }
                try {
                    Thread.sleep(42)
                } catch (e: Exception) {
                    break
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "3D render loop fail: ${e.message}")
        } finally {
            try {
                egl?.release()
            } catch (e: Exception) {
            }
            try {
                surface?.release()
            } catch (e: Exception) {
            }
            eglReleased = true
        }
    }

    private fun reportFallbackOnce() {
        if (fallbackReported) return
        fallbackReported = true
        try {
            post { onFallback?.invoke() }
        } catch (e: Exception) {
        }
    }

    companion object {
        private const val TAG = "RaeesCore3d"
    }
}
