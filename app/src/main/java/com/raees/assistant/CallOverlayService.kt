package com.raees.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Call overlay (Step 3, v0.1.9, Full Plan feature 39, calls research
 * section 8).
 *
 * Call screen ke upar Raees UI: kis ki call hai, live transcript,
 * Approve ya End call ke button, aur "Main bolta hun" takeover
 * button. Prototype hai, live feature nahi: sirf test mode mein
 * chalega, user khud on kare.
 *
 * Overlay permission (SYSTEM_ALERT_WINDOW) user Settings se dega;
 * permission na ho to service shuru hi nahi hoti, crash nahi.
 * Takeover par Raees fori khamosh ho jata hai: mic band, TTS band,
 * sunna band, call poori tarah user ki ho jati hai (CallAgent).
 */
class CallOverlayService : Service() {

    companion object {
        private const val TAG = "RaeesCallOverlay"
        private const val CHANNEL_ID = "raees_call"
        private const val NOTIFICATION_ID = 41

        @Volatile
        private var instance: CallOverlayService? = null

        /**
         * Overlay dikhao. Overlay permission na ho to false, crash nahi.
         * Service foreground mein chalti hai (mic ke liye).
         */
        fun start(context: Context, callerName: String, callerNumber: String): Boolean {
            return start(context, callerName, callerNumber, false)
        }

        /**
         * Step 9 live: liveAuto=true ho to overlay khulne ke 5 second
         * baad agent khud shuru ho jata hai (Approve dabane ki zaroorat
         * nahi). User is doran End ya takeover daba sakta hai, to
         * auto-start cancel ho jata hai.
         */
        fun start(
            context: Context,
            callerName: String,
            callerNumber: String,
            liveAuto: Boolean
        ): Boolean {
            if (!Settings.canDrawOverlays(context)) {
                Log.d(TAG, "overlay permission nahi hai, pehle Settings se dein")
                return false
            }
            val intent = Intent(context, CallOverlayService::class.java).apply {
                putExtra("name", callerName)
                putExtra("number", callerNumber)
                putExtra("live_auto", liveAuto)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "overlay start failed: ${e.message}")
                return false
            }
            return true
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, CallOverlayService::class.java))
            } catch (e: Exception) {
                Log.e(TAG, "overlay stop failed: ${e.message}")
            }
        }

        /** Live transcript mein aik line jodo (kisi bhi thread se). */
        fun addTranscript(line: String) {
            instance?.appendTranscript(line)
        }

        /** Status line badlo (kisi bhi thread se). */
        fun setStatus(text: String) {
            instance?.updateStatus(text)
        }

        /** Takeover dikhao: user bol raha hai, Raees khamosh hai. */
        fun showTakeover() {
            instance?.applyTakeover()
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var transcriptTv: TextView? = null
    private var transcriptScroll: ScrollView? = null
    private var statusTv: TextView? = null
    private var approveBtn: Button? = null
    private var takeoverBtn: Button? = null
    private var callerName: String = ""
    private var callerNumber: String = ""
    private var liveAuto: Boolean = false
    private var autoStartRunnable: Runnable? = null

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        callerName = intent?.getStringExtra("name").orEmpty()
        callerNumber = intent?.getStringExtra("number").orEmpty()
        if (callerName.isBlank()) callerName = getString(R.string.call_unknown)
        if (overlayView == null) {
            showOverlay()
        }
        liveAuto = intent?.getBooleanExtra("live_auto", false) ?: false
        if (liveAuto) {
            scheduleAutoStart()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        cancelAutoStart()
        try {
            overlayView?.let { windowManager?.removeView(it) }
        } catch (e: Exception) {
            Log.e(TAG, "remove overlay failed: ${e.message}")
        }
        overlayView = null
        instance = null
        super.onDestroy()
    }

    /**
     * Step 9 live auto-start: overlay khulne ke 5 second baad agent
     * khud shuru ho (Approve ka rasta hi chalta hai, taake greeting
     * aur speakerphone wahi hon). Pehle se active ho ya user ne
     * Approve daba diya ho to dobara start nahi hota.
     */
    private fun scheduleAutoStart() {
        if (autoStartRunnable != null) return
        Log.d(TAG, "live auto-start in 5s")
        val runnable = Runnable {
            autoStartRunnable = null
            if (!CallAgent.isActive) {
                Log.d(TAG, "live auto-start: CallAgent start")
                approveCall()
            }
        }
        autoStartRunnable = runnable
        mainHandler.postDelayed(runnable, 5000L)
    }

    private fun cancelAutoStart() {
        autoStartRunnable?.let { mainHandler.removeCallbacks(it) }
        autoStartRunnable = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Raees Call",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_raees)
            .setContentTitle(getString(R.string.call_overlay_title))
            .setContentText(callerName)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun showOverlay() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = HybridTheme.solidPanel(this@CallOverlayService, HybridTheme.GOLD)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val title = TextView(this).apply {
            text = getString(R.string.call_overlay_title)
            setTextColor(HybridTheme.GOLD)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
        }
        FontHelper.applyTo(title)
        column.addView(title)

        val nameTv = TextView(this).apply {
            text = callerName
            setTextColor(HybridTheme.TEXT)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }
        FontHelper.applyTo(nameTv)
        column.addView(nameTv)

        val numberTv = TextView(this).apply {
            text = callerNumber
            setTextColor(HybridTheme.TEXT_DIM)
            textSize = 14f
            setPadding(0, dp(2), 0, dp(8))
        }
        FontHelper.applyTo(numberTv)
        column.addView(numberTv)

        statusTv = TextView(this).apply {
            text = getString(R.string.call_overlay_listening)
            setTextColor(HybridTheme.CYAN)
            textSize = 14f
            setPadding(0, 0, 0, dp(8))
        }
        statusTv?.let { FontHelper.applyTo(it) }
        column.addView(statusTv)

        transcriptTv = TextView(this).apply {
            text = ""
            setTextColor(HybridTheme.TEXT)
            textSize = 14f
        }
        transcriptTv?.let { FontHelper.applyTo(it) }
        transcriptScroll = ScrollView(this).apply {
            addView(transcriptTv)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(160)
            )
            layoutParams = params
        }
        column.addView(transcriptScroll)

        // Row ki width MATCH_PARENT lazmi hai: WRAP_CONTENT par
        // weight wale button apni asal text width lete hain aur row
        // screen se chaudi ho jati hai (run #113: "Main bolta hun"
        // right edge par kata hua tha). MATCH_PARENT par teeno button
        // barabar width lete hain.
        val buttonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }

        approveBtn = Button(this).apply {
            text = getString(R.string.call_overlay_approve)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.solidPanel(this@CallOverlayService, HybridTheme.CYAN)
            setTextColor(HybridTheme.CYAN)
            minWidth = 0
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener {
                HapticHelper.confirm(this)
                approveCall()
            }
        }
        approveBtn?.let { FontHelper.applyTo(it) }
        val approveParams = LinearLayout.LayoutParams(0, dp(52), 1f)
        approveParams.setMargins(0, 0, dp(8), 0)
        buttonsRow.addView(approveBtn, approveParams)

        val endBtn = Button(this).apply {
            text = getString(R.string.call_overlay_end)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.solidPanel(this@CallOverlayService, HybridTheme.RED)
            setTextColor(HybridTheme.RED)
            minWidth = 0
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener {
                HapticHelper.confirm(this)
                endCall()
            }
        }
        FontHelper.applyTo(endBtn)
        val endParams = LinearLayout.LayoutParams(0, dp(52), 1f)
        endParams.setMargins(0, 0, dp(8), 0)
        buttonsRow.addView(endBtn, endParams)

        takeoverBtn = Button(this).apply {
            text = getString(R.string.call_overlay_takeover_button)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            background = HybridTheme.solidPanel(this@CallOverlayService, HybridTheme.GOLD)
            setTextColor(HybridTheme.GOLD)
            minWidth = 0
            setPadding(dp(4), 0, dp(4), 0)
            setOnClickListener {
                HapticHelper.confirm(this)
                cancelAutoStart()
                CallAgent.takeover()
                applyTakeover()
            }
        }
        takeoverBtn?.let { FontHelper.applyTo(it) }
        val takeoverParams = LinearLayout.LayoutParams(0, dp(52), 1f)
        buttonsRow.addView(takeoverBtn, takeoverParams)
        column.addView(
            buttonsRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        params.y = dp(100)
        try {
            windowManager?.addView(column, params)
            overlayView = column
            instance = this
            Log.d(TAG, "overlay shown for $callerName")
        } catch (e: Exception) {
            Log.e(TAG, "add overlay failed: ${e.message}")
        }
    }

    private fun approveCall() {
        cancelAutoStart()
        Log.d(TAG, "Approve: CallAgent start")
        CallAgent.start(applicationContext, callerName, callerNumber)
        updateStatus(getString(R.string.call_overlay_speaking))
        approveBtn?.visibility = View.GONE
    }

    private fun endCall() {
        cancelAutoStart()
        var ended = false
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ANSWER_PHONE_CALLS
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            try {
                val telecom = getSystemService(Context.TELECOM_SERVICE) as TelecomManager
                ended = telecom.endCall()
            } catch (e: Exception) {
                Log.e(TAG, "endCall failed: ${e.message}")
            }
        } else {
            Log.d(TAG, "endCall: ANSWER_PHONE_CALLS nahi hai, sirf overlay band ho raha hai")
        }
        Log.d(TAG, "endCall result=$ended")
        CallAgent.stop()
        stopSelf()
    }

    private fun appendTranscript(line: String) {
        mainHandler.post {
            val tv = transcriptTv ?: return@post
            tv.append(line + "\n")
            transcriptScroll?.post {
                transcriptScroll?.fullScroll(View.FOCUS_DOWN)
            }
        }
    }

    private fun updateStatus(text: String) {
        mainHandler.post {
            statusTv?.text = text
        }
    }

    private fun applyTakeover() {
        mainHandler.post {
            statusTv?.text = getString(R.string.call_overlay_takeover)
            approveBtn?.visibility = View.GONE
            takeoverBtn?.visibility = View.GONE
        }
    }
}
