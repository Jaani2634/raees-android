package com.raees.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Intruder capture service: ghalat koshish par foreground me chalta hai,
 * front camera se photo leta hai, screenshot leta hai (permission ho to),
 * record save karta hai, notification deta hai aur 2 ghante baad yaad
 * dilane ka worker lagata hai. Kaam khatam ho to khud band ho jata hai.
 *
 * Repeat intruder (wahi banda lagta hai) par warning activity kholti hai
 * aur app 15 minute ke liye lock rehta hai.
 */
class IntruderCaptureService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val trigger = intent?.getStringExtra("trigger") ?: "unknown"
        startForeground(NOTIFICATION_ID, buildNotification())
        Thread {
            val ctx = applicationContext
            try {
                val dir = IntruderEngine.intruderDir(ctx)
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale("en", "PK"))
                    .format(Date())
                var photo: File? = null
                val photoFile = File(dir, "photo_$stamp.jpg")
                val photoLatch = CountDownLatch(1)
                IntruderCamera.captureFrontPhoto(ctx, photoFile) { f ->
                    photo = f
                    photoLatch.countDown()
                }
                photoLatch.await(12, TimeUnit.SECONDS)
                var shot: File? = null
                if (ScreenshotHelper.isGranted()) {
                    val shotFile = File(dir, "screen_$stamp.jpg")
                    val shotLatch = CountDownLatch(1)
                    ScreenshotHelper.captureScreenshot(ctx, shotFile) { f ->
                        shot = f
                        shotLatch.countDown()
                    }
                    shotLatch.await(12, TimeUnit.SECONDS)
                }
                val record = IntruderEngine.saveRecord(ctx, trigger, photo, shot)
                IntruderEngine.scheduleReminder(ctx)
                SecurityManager.log(
                    ctx, "stranger", "intruder_attempt",
                    "$trigger repeat=${record.isRepeat} photo=${photo != null} screenshot=${shot != null}",
                    false
                )
                NotificationHelper.show(
                    ctx, "Raees security",
                    "Kisi ne aapke mobile ka access lene ki koshish ki thi"
                )
                if (record.isRepeat) {
                    val warn = Intent(ctx, IntruderWarningActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    try {
                        startActivity(warn)
                    } catch (e: Exception) {
                    }
                }
            } catch (e: Exception) {
                SecurityManager.log(ctx, "stranger", "intruder_capture_failed", trigger, false)
            } finally {
                stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID, "Raees status", NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setContentTitle("Raees security")
            .setContentText("Access ki koshish record ho rahi hai")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "raees_status"
        private const val NOTIFICATION_ID = 102
    }
}
