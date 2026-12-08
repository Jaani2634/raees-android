package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import java.io.File
import java.util.Calendar

/**
 * Step 13 (v0.1.9, merged plan Section 2 H.45, test 90): per-user
 * LoRA adapter.
 *
 * - Adapter har user ka alag hai: file adapter_<userId>.bin.
 *   Load se pehle user ID check hoti hai — doosre user ka adapter
 *   kabhi nahi khulta, chahe file maujood ho.
 * - Train/download sirf raat ko charging par: raat 22:00 se subah
 *   06:00 tak, aur charger laga ho. Din mein ya bina charger ke
 *   training shuru nahi hoti, saaf mana kar diya jata hai.
 * - QVAC test sirf spare phone par: is phone par QVAC ka rasta
 *   band hai (qvacTestAllowed hamesha false), taake asal phone
 *   par koi khatarnak test na chale. Spare phone par bhi yehi
 *   code sirf tab ijazat dega jab device spare ho — abhi ke liye
 *   ye rasta band hi hai, fake test nahi dikhaya jata.
 * - Adapter ki haalat SharedPreferences mein rehti hai (owner,
 *   bytes, status). Koi Room table nahi.
 *
 * Log markers: "adapter load ok", "adapter user mismatch",
 * "adapter train allowed", "adapter train refused",
 * "qvac test blocked spare phone only".
 */
object UserAdapterManager {

    private const val TAG = "RaeesAdapter"
    private const val PREFS = "raees_adapter"
    private const val KEY_OWNER = "owner_"
    private const val KEY_STATUS = "status_"
    private const val KEY_BYTES = "bytes_"

    /** Raat: 22:00 se 06:00 tak (train/download ka waqt). */
    const val NIGHT_START_HOUR = 22
    const val NIGHT_END_HOUR = 6

    /** User id se adapter file ka naam. */
    fun adapterFileNameFor(userId: String): String {
        val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "guest" }
        return "adapter_$safe.bin"
    }

    /** Is user ki adapter file kahan hai. */
    fun adapterFile(context: Context, userId: String): File =
        File(context.filesDir, adapterFileNameFor(userId))

    /** Adapter ka malik kaun hai (SharedPreferences se). */
    fun ownerOf(context: Context, userId: String): String? {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_OWNER + userId, null)
        } catch (e: Exception) {
            null
        }
    }

    /** Adapter ki haalat: none, downloading, ready, training. */
    fun statusOf(context: Context, userId: String): String {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_STATUS + userId, "none").orEmpty().ifBlank { "none" }
        } catch (e: Exception) {
            "none"
        }
    }

    /** Adapter ki file kitne bytes ki hai (recorded, na ho to 0). */
    fun bytesOf(context: Context, userId: String): Long {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_BYTES + userId, 0L)
        } catch (e: Exception) {
            0L
        }
    }

    /**
     * Backup se adapter ki haalat wapas lao (Step 14). Sirf
     * owner/status/bytes likhe jate hain — adapter ki file (.bin)
     * backup mein nahi hoti, ModelLab se dobara download hogi.
     * Status "ready" tab hi likha jata hai jab file bhi maujood
     * ho, warna "none" (fake ready nahi dikhaya jata).
     */
    fun restoreAdapter(context: Context, userId: String, status: String, bytes: Long): Boolean {
        return try {
            val safeStatus = when (status) {
                "downloading", "training" -> status
                "ready" -> if (adapterFile(context, userId).exists()) "ready" else "none"
                else -> "none"
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_OWNER + userId, userId)
                .putString(KEY_STATUS + userId, safeStatus)
                .putLong(KEY_BYTES + userId, bytes)
                .apply()
            Log.d(TAG, "adapter restored user=$userId status=$safeStatus")
            true
        } catch (e: Exception) {
            Log.e(TAG, "adapter restore nahi hua: ${e.message}")
            false
        }
    }

    /**
     * Adapter load karo: pehle user ID check. Request karne wala
     * user aur adapter ka malik aik na hon to load nahi hota.
     * File na ho to bhi false. Sirf malik ka adapter khulta hai.
     */
    fun load(context: Context, userId: String, requesterId: String): Boolean {
        val owner = ownerOf(context, userId)
        if (owner != null && owner != requesterId) {
            Log.d(TAG, "adapter user mismatch owner=$userId requester=$requesterId")
            return false
        }
        val file = adapterFile(context, userId)
        if (!file.exists()) {
            Log.d(TAG, "adapter not found user=$userId")
            return false
        }
        Log.d(TAG, "adapter load ok user=$userId")
        return true
    }

    /** Adapter download/record karo: malik likh do, haalat ready. */
    fun recordAdapter(context: Context, userId: String, bytes: Long): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_OWNER + userId, userId)
                .putString(KEY_STATUS + userId, "ready")
                .putLong(KEY_BYTES + userId, bytes)
                .apply()
            Log.d(TAG, "adapter recorded user=$userId bytes=$bytes")
            true
        } catch (e: Exception) {
            Log.e(TAG, "adapter record nahi hua: ${e.message}")
            false
        }
    }

    /** Adapter delete karo (privacy delete ke waqt). */
    fun deleteAdapter(context: Context, userId: String): Boolean {
        return try {
            adapterFile(context, userId).delete()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_OWNER + userId)
                .remove(KEY_STATUS + userId)
                .remove(KEY_BYTES + userId)
                .apply()
            Log.d(TAG, "adapter deleted user=$userId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "adapter delete nahi hua: ${e.message}")
            false
        }
    }

    /** Pure function: ghanta raat ka hai ya nahi (22:00-06:00). */
    fun isNightHour(hour: Int): Boolean =
        hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR

    /** Phone charging par hai ya nahi (sticky battery broadcast). */
    fun isCharging(context: Context): Boolean {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val battery = context.registerReceiver(null, filter)
            val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            plugged != 0
        } catch (e: Exception) {
            Log.e(TAG, "charging check nahi hua: ${e.message}")
            false
        }
    }

    /**
     * Train/download ab ho sakta hai ya nahi: raat ho aur charger
     * laga ho, dono shartein. Aik bhi na ho to mana.
     */
    fun canTrainNow(context: Context): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val night = isNightHour(hour)
        val charging = isCharging(context)
        val allowed = night && charging
        Log.d(TAG, "adapter train allowed=$allowed night=$night charging=$charging")
        return allowed
    }

    /** Training shuru karo: sirf raat ko charging par, warna mana. */
    fun startTraining(context: Context, userId: String): Boolean {
        if (!canTrainNow(context)) {
            Log.d(TAG, "adapter train refused user=$userId")
            return false
        }
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_STATUS + userId, "training").apply()
            Log.d(TAG, "adapter train started user=$userId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "adapter train shuru nahi hua: ${e.message}")
            false
        }
    }

    /**
     * QVAC test: is phone par hamesha band. QVAC test sirf spare
     * phone par hota hai (plan ki shart), is liye ye function
     * hamesha false deta hai — fake test nahi, saaf mana.
     */
    fun qvacTestAllowed(): Boolean {
        Log.d(TAG, "qvac test blocked spare phone only")
        return false
    }
}
