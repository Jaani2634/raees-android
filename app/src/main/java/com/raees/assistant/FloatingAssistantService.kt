package com.raees.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

/**
 * Step 6 (v0.1.9): floating overlay assistant (Full Plan feature 44,
 * test item 47).
 *
 * Kisi bhi app ke upar chhota reactor button dikhe, tap karo to
 * Raees ka chhota assistant khul jaye (bolo, band karo). Button ko
 * ungli se kahin bhi khisakaya ja sakta hai. Overlay band karne par
 * button rehta hai, service band karne par sab band ho jata hai.
 *
 * Overlay permission (SYSTEM_ALERT_WINDOW) user Settings se dega;
 * permission na ho to service shuru hi nahi hoti, crash nahi.
 * TYPE_APPLICATION_OVERLAY window uiautomator dump mein nahi aati,
 * is liye test script taps coordinates se karta hai aur verdicts
 * log markers par hote hain (Step 3 wala pattern).
 */
class FloatingAssistantService : Service() {

    companion object {
        private const val TAG = "RaeesFloating"
        private const val CHANNEL_ID = "raees_floating"
        private const val NOTIFICATION_ID = 42

        /** Floating button ki shuruati jagah (px, 1080x2400 emulator). */
        const val BUTTON_X = 800
        const val BUTTON_Y = 400

        /**
         * Vision eye button ki jagah (Step 5, Vision v0.2.0).
         * R button ke neeche, takrao nahi: R button params.y=400
         * par hai, eye y=700 par (beech mein ~48px khaali).
         */
        const val EYE_X = 800
        const val EYE_Y = 700

        /** Chhote assistant panel ki jagah (px, screen ke upar se). */
        const val PANEL_Y = 700

        /** Eye button ka aakhri markaz (test script tap ke liye). */
        @Volatile var eyeCenterX = 0
        @Volatile var eyeCenterY = 0

        @Volatile
        private var instance: FloatingAssistantService? = null

        fun isRunning(): Boolean = instance != null

        /** Eye button dikh raha hai ya nahi (test hook ke liye). */
        fun isEyeShowing(): Boolean = instance?.eyeView != null

        /**
         * Floating button dikhao. Overlay permission na ho to false,
         * crash nahi. Service foreground mein chalti hai.
         */
        fun start(context: Context): Boolean {
            if (!Settings.canDrawOverlays(context)) {
                Log.d(TAG, "overlay permission nahi hai, pehle Settings se dein")
                return false
            }
            if (isRunning()) {
                Log.d(TAG, "pehle se chal rahi hai")
                return true
            }
            val intent = Intent(context, FloatingAssistantService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "floating start failed: ${e.message}")
                return false
            }
            return true
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, FloatingAssistantService::class.java))
            } catch (e: Exception) {
                Log.e(TAG, "floating stop failed: ${e.message}")
            }
        }
    }

    private var windowManager: WindowManager? = null
    private var floatButton: Button? = null
    private var eyeView: View? = null
    private var panelView: View? = null
    private var panelOpen = false

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (floatButton == null) {
            showButton()
        }
        // Step 5 (Vision v0.2.0): floating eye button bhi dikhao
        // (kisi bhi app ke upar, tap par chhota Vision khule).
        if (eyeView == null) {
            showEyeButton()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            panelView?.let { windowManager?.removeView(it) }
            floatButton?.let { windowManager?.removeView(it) }
            eyeView?.let { windowManager?.removeView(it) }
        } catch (e: Exception) {
            Log.e(TAG, "remove floating failed: ${e.message}")
        }
        panelView = null
        floatButton = null
        eyeView = null
        panelOpen = false
        instance = null
        // Step 6 fix round 1: service band ho to "closed" log karo, taake
        // test script ko pata chale. stop() sirf stopService karta hai,
        // closePanel tabhi chalta hai jab panel khula ho, is liye stop
        // broadcast ke baad "closed" marker kabhi nahi aata tha.
        Log.d(TAG, "closed")
        Log.d(TAG, "vision eye closed")
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Raees Floating",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_raees)
            .setContentTitle(getString(R.string.floating_title))
            .setContentText(getString(R.string.floating_status))
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun showButton() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val button = Button(this).apply {
            text = "R"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
            setTextColor(HybridTheme.GOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(HybridTheme.PANEL)
                setStroke(dp(3), HybridTheme.GOLD)
            }
            minWidth = 0
            minHeight = 0
        }
        FontHelper.applyTo(button)
        val params = WindowManager.LayoutParams(
            dp(96),
            dp(96),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = BUTTON_X
        params.y = BUTTON_Y
        // Drag: ungli se khisakao; halki harkat par tap mano.
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12) {
                        moved = true
                    }
                    if (moved) {
                        params.x = startX + dx
                        params.y = startY + dy
                        try {
                            windowManager?.updateViewLayout(button, params)
                        } catch (e: Exception) {
                            Log.e(TAG, "move failed: ${e.message}")
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }
        try {
            windowManager?.addView(button, params)
            floatButton = button
            instance = this
            Log.d(TAG, "shown")
        } catch (e: Exception) {
            Log.e(TAG, "add floating failed: ${e.message}")
        }
    }

    /**
     * Step 5 (Vision v0.2.0): floating eye button (plan Section 4).
     *
     * Kisi bhi app ke upar chhoti cyan aankh dikhe, tap karo to
     * VisionActivity khul jaye (chhota Vision). Button ko ungli
     * se kahin bhi khisakaya ja sakta hai (R button wala pattern).
     * Eye VisionEyeView hai (pulsing cyan eye), 96dp gol frame
     * mein. Tap par "vision eye tapped" + "vision eye opened"
     * log hote hain; markaz "vision eye center x=.. y=.." log
     * hota hai, taake test script sahi jagah tap kar sake
     * (Bolo button wala pattern, Step 6 fix round 1).
     */
    private fun showEyeButton() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(HybridTheme.PANEL)
                setStroke(dp(3), HybridTheme.CYAN)
            }
        }
        val eye = VisionEyeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        frame.addView(eye)
        val params = WindowManager.LayoutParams(
            dp(96),
            dp(96),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = EYE_X
        params.y = EYE_Y
        // Drag: ungli se khisakao; halki harkat par tap mano.
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        frame.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12) {
                        moved = true
                    }
                    if (moved) {
                        params.x = startX + dx
                        params.y = startY + dy
                        try {
                            windowManager?.updateViewLayout(frame, params)
                        } catch (e: Exception) {
                            Log.e(TAG, "move eye failed: ${e.message}")
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        HapticHelper.confirm(frame)
                        Log.d(TAG, "vision eye tapped")
                        val intent = Intent(
                            this@FloatingAssistantService,
                            VisionActivity::class.java
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        try {
                            startActivity(intent)
                            Log.d(TAG, "vision eye opened")
                        } catch (e: Exception) {
                            Log.e(TAG, "vision eye open failed: ${e.message}")
                        }
                    }
                    true
                }
                else -> false
            }
        }
        try {
            wm.addView(frame, params)
            eyeView = frame
            eye.setScanning(true)
            Log.d(TAG, "vision eye shown")
            frame.post {
                val loc = IntArray(2)
                frame.getLocationOnScreen(loc)
                eyeCenterX = loc[0] + frame.width / 2
                eyeCenterY = loc[1] + frame.height / 2
                Log.d(TAG, "vision eye center x=$eyeCenterX y=$eyeCenterY")
            }
        } catch (e: Exception) {
            Log.e(TAG, "add eye failed: ${e.message}")
        }
    }

    private fun togglePanel() {
        if (panelOpen) closePanel() else openPanel()
    }

    private fun openPanel() {
        val wm = windowManager ?: return
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = HybridTheme.solidPanel(this@FloatingAssistantService, HybridTheme.GOLD)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val title = TextView(this).apply {
            text = getString(R.string.floating_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)
        val status = TextView(this).apply {
            text = getString(R.string.floating_status)
            setTextColor(HybridTheme.TEXT)
            textSize = 15f
            setPadding(0, dp(8), 0, dp(12))
        }
        FontHelper.applyTo(status)
        column.addView(status)
        val speakBtn = Button(this).apply {
            text = getString(R.string.floating_speak)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@FloatingAssistantService, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                Log.d(TAG, "bolo tapped")
                val intent = Intent(this@FloatingAssistantService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("auto_listen", true)
                }
                startActivity(intent)
            }
        }
        FontHelper.applyTo(speakBtn)
        column.addView(
            speakBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            )
        )
        // Step 6 fix round 1: Bolo button ka asal markaz log karo, taake
        // test script overlay par sahi jagah tap kar sake. Panel
        // TYPE_APPLICATION_OVERLAY hai, is liye is ki position dump se
        // nahi milti; button ka markaz run #129 mein (926, 655) napa gaya
        // tha, jabke layout ke hisaab se (926, 526) banta tha — status
        // bar offset ki wajah se ~129px neeche hai. Script ye log parh
        // kar sahi coordinates par tap karega.
        speakBtn.post {
            val loc = IntArray(2)
            speakBtn.getLocationOnScreen(loc)
            Log.d(TAG, "bolo center x=${loc[0] + speakBtn.width / 2} y=${loc[1] + speakBtn.height / 2}")
        }
        val closeBtn = Button(this).apply {
            text = getString(R.string.floating_close)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.glassPanel(this@FloatingAssistantService, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            minWidth = 0
            setOnClickListener {
                HapticHelper.confirm(this)
                closePanel()
            }
        }
        FontHelper.applyTo(closeBtn)
        val closeParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(56)
        )
        closeParams.topMargin = dp(8)
        column.addView(closeBtn, closeParams)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = PANEL_Y
        try {
            wm.addView(column, params)
            panelView = column
            panelOpen = true
            Log.d(TAG, "opened")
        } catch (e: Exception) {
            Log.e(TAG, "open panel failed: ${e.message}")
        }
    }

    private fun closePanel() {
        try {
            panelView?.let { windowManager?.removeView(it) }
        } catch (e: Exception) {
            Log.e(TAG, "close panel failed: ${e.message}")
        }
        panelView = null
        panelOpen = false
        Log.d(TAG, "closed")
    }
}
