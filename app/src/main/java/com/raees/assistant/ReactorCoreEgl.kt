package com.raees.assistant

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * 3D reactor core ka shared EGL renderer (Step 2, v0.1.9).
 *
 * Aik hi renderer do jagah chalta hai: home par ReactorCoreView
 * (TextureView ka SurfaceTexture) aur live wallpaper par
 * RaeesWallpaperService (wallpaper Surface). Dono mein wahi shader,
 * wahi rang, wahi battery rule: surface na ho ya screen na dikhe to
 * render band.
 *
 * Koi bhi EGL/GLES ghalti ho to init/draw false deta hai, caller
 * canvas ReactorPainter par wapas chala jata hai (koi crash nahi,
 * koi khaali screen nahi). Is liye har call try/catch mein hai.
 *
 * EGL calls hamesha aik hi thread par honi chahiye: ReactorCoreView
 * ka render thread ya wallpaper ka handler thread. Is class mein
 * koi thread nahi banta, caller thread ka zimma hai.
 */
class ReactorCoreEgl {

    private var display: EGLDisplay? = null
    private var context: EGLContext? = null
    private var eglSurface: EGLSurface? = null
    private var program = 0
    private val uniformLoc = HashMap<String, Int>()

    var isReady: Boolean = false
        private set

    private val quad: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 2 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }

    /** Surface par EGL context banao aur shader compile karo. */
    fun init(surface: Surface): Boolean {
        release()
        try {
            val disp = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (disp == null || disp === EGL14.EGL_NO_DISPLAY) {
                Log.w(TAG, "EGL display nahi mila")
                return false
            }
            val version = IntArray(2)
            if (!EGL14.eglInitialize(disp, version, 0, version, 1)) {
                Log.w(TAG, "EGL initialize nahi hua")
                return false
            }
            val configAttribs = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 0,
                EGL14.EGL_STENCIL_SIZE, 0,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(disp, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                || numConfigs[0] <= 0 || configs[0] == null
            ) {
                Log.w(TAG, "EGL config nahi mila")
                EGL14.eglTerminate(disp)
                return false
            }
            val config = configs[0]!!
            val ctxAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            val ctx = EGL14.eglCreateContext(disp, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (ctx == null || ctx === EGL14.EGL_NO_CONTEXT) {
                Log.w(TAG, "EGL context nahi bana")
                EGL14.eglTerminate(disp)
                return false
            }
            val surf = EGL14.eglCreateWindowSurface(disp, config, surface, null, 0)
            if (surf == null || surf === EGL14.EGL_NO_SURFACE) {
                Log.w(TAG, "EGL window surface nahi bani")
                EGL14.eglDestroyContext(disp, ctx)
                EGL14.eglTerminate(disp)
                return false
            }
            if (!EGL14.eglMakeCurrent(disp, surf, surf, ctx)) {
                Log.w(TAG, "EGL make current nahi hua")
                EGL14.eglDestroySurface(disp, surf)
                EGL14.eglDestroyContext(disp, ctx)
                EGL14.eglTerminate(disp)
                return false
            }
            val prog = buildProgram()
            if (prog == 0) {
                EGL14.eglMakeCurrent(disp, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(disp, surf)
                EGL14.eglDestroyContext(disp, ctx)
                EGL14.eglTerminate(disp)
                return false
            }
            display = disp
            context = ctx
            eglSurface = surf
            program = prog
            isReady = true
            return true
        } catch (e: Exception) {
            Log.w(TAG, "EGL init fail: ${e.message}")
            release()
            return false
        }
    }

    /** Aik frame draw karo. timeSec seconds mein, accentRgb 0..1 float array.
     *  Royal ho to plasma core bhi gold hota hai (u_cyan = accent) aur
     *  background garam kaala hota hai; warna pehle jesa cyan core. */
    fun draw(
        timeSec: Float, width: Int, height: Int, accentRgb: FloatArray,
        listening: Boolean, royal: Boolean = false
    ): Boolean {
        val disp = display
        val surf = eglSurface
        if (!isReady || disp == null || surf == null || program == 0) return false
        if (width <= 0 || height <= 0) return false
        try {
            GLES20.glViewport(0, 0, width, height)
            if (royal) {
                GLES20.glClearColor(0.043f, 0.020f, 0.020f, 1.0f)
            } else {
                GLES20.glClearColor(0.008f, 0.031f, 0.059f, 1.0f)
            }
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glUseProgram(program)
            val pulse = 0.5f + 0.5f * kotlin.math.sin(timeSec * 1.2f)
            setFloat2("u_res", width.toFloat(), height.toFloat())
            setFloat1("u_time", timeSec)
            setFloat3("u_gold", accentRgb.getOrElse(0) { 0.831f }, accentRgb.getOrElse(1) { 0.686f }, accentRgb.getOrElse(2) { 0.216f })
            if (royal) {
                setFloat3("u_cyan", accentRgb.getOrElse(0) { 0.831f }, accentRgb.getOrElse(1) { 0.686f }, accentRgb.getOrElse(2) { 0.216f })
                setFloat3("u_bg", 0.043f, 0.020f, 0.020f)
            } else {
                setFloat3("u_cyan", 0.0f, 0.898f, 1.0f)
                setFloat3("u_bg", 0.008f, 0.031f, 0.059f)
            }
            setFloat3("u_red", 1.0f, 0.271f, 0.227f)
            setFloat1("u_pulse", pulse)
            setFloat1("u_listen", if (listening) 1.0f else 0.0f)
            val posLoc = GLES20.glGetAttribLocation(program, "aPos")
            if (posLoc >= 0) {
                GLES20.glEnableVertexAttribArray(posLoc)
                GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, quad)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GLES20.glDisableVertexAttribArray(posLoc)
            }
            return EGL14.eglSwapBuffers(disp, surf)
        } catch (e: Exception) {
            Log.w(TAG, "EGL draw fail: ${e.message}")
            return false
        }
    }

    private fun setFloat1(name: String, value: Float) {
        val loc = uniformLoc[name] ?: return
        GLES20.glUniform1f(loc, value)
    }

    private fun setFloat2(name: String, x: Float, y: Float) {
        val loc = uniformLoc[name] ?: return
        GLES20.glUniform2f(loc, x, y)
    }

    private fun setFloat3(name: String, x: Float, y: Float, z: Float) {
        val loc = uniformLoc[name] ?: return
        GLES20.glUniform3f(loc, x, y, z)
    }

    private fun buildProgram(): Int {
        val vert = compileShader(GLES20.GL_VERTEX_SHADER, ReactorCoreShader.VERTEX)
        if (vert == 0) return 0
        val frag = compileShader(GLES20.GL_FRAGMENT_SHADER, ReactorCoreShader.FRAGMENT)
        if (frag == 0) {
            GLES20.glDeleteShader(vert)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vert)
        GLES20.glAttachShader(prog, frag)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vert)
        GLES20.glDeleteShader(frag)
        if (status[0] == 0) {
            Log.w(TAG, "shader link fail: ${GLES20.glGetProgramInfoLog(prog)}")
            GLES20.glDeleteProgram(prog)
            return 0
        }
        GLES20.glUseProgram(prog)
        uniformLoc.clear()
        for (name in ReactorCoreShader.UNIFORMS) {
            uniformLoc[name] = GLES20.glGetUniformLocation(prog, name)
        }
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.w(TAG, "shader compile fail: ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    /** Context aur surface chhoro. Koi exception bahar nahi jati. */
    fun release() {
        isReady = false
        uniformLoc.clear()
        try {
            val disp = display
            if (disp != null && disp !== EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(disp, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                val surf = eglSurface
                if (surf != null && surf !== EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(disp, surf)
                }
                val ctx = context
                if (ctx != null && ctx !== EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(disp, ctx)
                }
                if (program != 0) {
                    GLES20.glDeleteProgram(program)
                }
                EGL14.eglTerminate(disp)
            }
        } catch (e: Exception) {
        }
        display = null
        context = null
        eglSurface = null
        program = 0
    }

    companion object {
        private const val TAG = "RaeesCore3d"

        /** Color int ko 0..1 RGB float array mein badlo (shader uniform). */
        fun colorToRgb(color: Int): FloatArray {
            return floatArrayOf(
                android.graphics.Color.red(color) / 255f,
                android.graphics.Color.green(color) / 255f,
                android.graphics.Color.blue(color) / 255f
            )
        }
    }
}
