package com.raees.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Intruder detection: ghalat PIN, fingerprint ya awaz se koi mobile ka
 * access lene ki try kare to front camera se photo, screen ka screenshot,
 * dono phone me save hote hain, aur user ko WhatsApp par bheje ja sakte
 * hain. Dobara wahi banda try kare to warning screen dikhti hai.
 *
 * HONEST NOTES, zaroor parhein:
 * - Photo sirf tab banti hai jab camera permission mili ho aur system
 *   camera kholne de. Background se (device lock PIN fail) camera kabhi
 *   kabhi system block kar deta hai, tab sirf record aur notification
 *   banta hai, photo nahi. App ke andar fail (PIN/biometric/voice) par
 *   photo hamesha try hoti hai, kyunke app foreground me hoti hai.
 * - Screenshot ke liye ek dafa MediaProjection permission chahiye, user
 *   khud settings se deta hai. Permission na ho to screenshot nahi banta.
 * - "Wahi banda lagta hai" ek best-effort guess hai: photo ka chhota
 *   average hash compare hota hai, ye face recognition nahi hai aur
 *   100% yaqeen nahi deta. Roshni aur angle badle to match nahi hoga.
 * - WhatsApp par bhejna intent se hota hai: photo attach ke sath
 *   WhatsApp khulta hai aur user khud Send dabata hai. Direct API send
 *   mumkin nahi hai, is ke liye WhatsApp Business API chahiye hoti hai.
 *   WhatsApp install na ho to photo gallery me save rehti hai aur
 *   notification aati hai.
 * - Photos sirf is phone par save hoti hain, kabhi cloud par upload
 *   nahi hoti, sirf user ke apne WhatsApp number par jati hain jab wo
 *   khud bhejne ko kahe.
 */
object IntruderEngine {

    private const val PREFS = "raees_intruder"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_WHATSAPP = "whatsapp_number"
    const val REMINDER_DELAY_HOURS = 2L
    const val REPEAT_HASH_DISTANCE = 12
    const val WHATSAPP_PACKAGE = "com.whatsapp"

    private fun prefs(context: Context) =
        EncryptedSharedPreferences.create(
            context, PREFS,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    /** Apna WhatsApp number save karein: country code ke sath digits, jaise 923001234567. */
    fun saveWhatsAppNumber(context: Context, number: String): Boolean {
        val clean = number.trim().replace("+", "").replace(" ", "").replace("-", "")
        if (clean.length !in 10..15 || !clean.all { it.isDigit() }) return false
        prefs(context).edit().putString(KEY_WHATSAPP, clean).apply()
        return true
    }

    fun getWhatsAppNumber(context: Context): String =
        prefs(context).getString(KEY_WHATSAPP, "") ?: ""

    fun intruderDir(context: Context): File =
        File(context.filesDir, "intruders").apply { if (!exists()) mkdirs() }

    /**
     * Ghalat koshish hui: capture service shuru karein, jo photo aur
     * screenshot lekar record save karega. Background se start na ho
     * sake to sirf audit log me likha jata hai.
     */
    fun onFailedAttempt(context: Context, trigger: String) {
        if (!isEnabled(context)) return
        try {
            val intent = Intent(context, IntruderCaptureService::class.java)
                .putExtra("trigger", trigger)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            SecurityManager.log(context, "stranger", "intruder_capture_blocked", trigger, false)
        }
    }

    /** Capture ke baad record save karein, repeat check ke sath. */
    fun saveRecord(
        context: Context,
        trigger: String,
        photo: File?,
        screenshot: File?
    ): IntruderEntity {
        val hash = photo?.let { faceHash(it) }
        val db = RaeesDatabase.get(context)
        val previous = db.intruderDao().withPhotoHash()
        val repeat = hash != null && previous.any { old ->
            old.photoHash != null && hammingDistance(hash, old.photoHash) <= REPEAT_HASH_DISTANCE
        }
        val id = db.intruderDao().insert(
            IntruderEntity(
                trigger = trigger,
                timestamp = System.currentTimeMillis(),
                photoPath = photo?.absolutePath,
                screenshotPath = screenshot?.absolutePath,
                photoHash = hash,
                isRepeat = repeat
            )
        )
        return db.intruderDao().byId(id)
            ?: IntruderEntity(id = id, trigger = trigger, timestamp = System.currentTimeMillis(), photoPath = photo?.absolutePath, screenshotPath = screenshot?.absolutePath, photoHash = hash, isRepeat = repeat)
    }

    /**
     * Photo ka chhota average hash: 8x8 grayscale, average se upar wale
     * pixel 1, neeche wale 0. Do photo ka hash jitna kareeb, utni zyada
     * milti julti lagti hain. Ye face recognition nahi hai, sirf aik
     * best-effort guess hai.
     */
    fun faceHash(photoFile: File): Long? {
        return try {
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bitmap = BitmapFactory.decodeFile(photoFile.absolutePath, options) ?: return null
            val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 8, 8, true)
            val pixels = IntArray(64)
            small.getPixels(pixels, 0, 8, 0, 0, 8, 8)
            var sum = 0L
            val gray = IntArray(64)
            for (i in pixels.indices) {
                val p = pixels[i]
                val g = ((p shr 16) and 0xFF) * 3 + ((p shr 8) and 0xFF) * 6 + (p and 0xFF)
                gray[i] = g / 10
                sum += gray[i]
            }
            val avg = sum / 64
            var hash = 0L
            for (i in gray.indices) {
                if (gray[i] >= avg) hash = hash or (1L shl (63 - i))
            }
            small.recycle()
            bitmap.recycle()
            hash
        } catch (e: Exception) {
            null
        }
    }

    fun hammingDistance(a: Long, b: Long): Int {
        var x = a xor b
        var count = 0
        while (x != 0L) {
            count += (x and 1L).toInt()
            x = x ushr 1
        }
        return count
    }

    fun recentRecords(context: Context, limit: Int = 10): List<IntruderEntity> {
        return try {
            RaeesDatabase.get(context).intruderDao().recent(limit)
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun unacknowledgedCount(context: Context): Int {
        return try {
            RaeesDatabase.get(context).intruderDao().unacknowledgedCount()
        } catch (e: Exception) {
            0
        }
    }

    fun acknowledgeAll(context: Context) {
        try {
            RaeesDatabase.get(context).intruderDao().acknowledgeAll()
        } catch (e: Exception) {
        }
    }

    /** 2 ghante baad yaad dilane wala worker schedule karein. */
    fun scheduleReminder(context: Context) {
        try {
            val request = OneTimeWorkRequestBuilder<IntruderReminderWorker>()
                .setInitialDelay(REMINDER_DELAY_HOURS, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "raees_intruder_reminder",
                androidx.work.ExistingWorkPolicy.REPLACE,
                request
            )
        } catch (e: Exception) {
        }
    }

    /**
     * Intruder photo WhatsApp par bhejein: intent se WhatsApp khulta hai,
     * photo attach hoti hai, user khud Send dabata hai. WhatsApp na ho
     * ya number save na ho to false milta hai.
     */
    fun sendToWhatsApp(context: Context, record: IntruderEntity): Boolean {
        val number = getWhatsAppNumber(context)
        if (number.isBlank()) return false
        val photoFile = record.photoPath?.let { File(it) }?.takeIf { it.exists() } ?: return false
        return try {
            val uri: Uri = FileProvider.getUriForFile(
                context, context.packageName + ".fileprovider", photoFile
            )
            val date = SimpleDateFormat("dd MMM yyyy hh:mm a", Locale("en", "PK"))
                .format(Date(record.timestamp))
            val repeat = if (record.isRepeat) " Dobara try hui, wahi banda lagta hai." else ""
            val text = "Raees intruder alert: $date ko kisi ne aapke mobile ka access lene ki koshish ki thi (${record.trigger}).$repeat"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                setPackage(WHATSAPP_PACKAGE)
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra("jid", "$number@s.whatsapp.net")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(context.packageManager) == null) return false
            context.startActivity(intent)
            try {
                RaeesDatabase.get(context).intruderDao().markSent(record.id)
            } catch (e: Exception) {
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
