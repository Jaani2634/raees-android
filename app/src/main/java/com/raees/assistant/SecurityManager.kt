package com.raees.assistant

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Security: app PIN lock, voice/PIN confirmation, inactivity auto-lock,
 * stranger mode, aur audit log.
 *
 * - PIN: 4-6 digit, SHA-256 hash + random salt, EncryptedSharedPreferences
 *   me. PIN kabhi plain text me save nahi hota.
 * - Sensitive kaam (call, SMS, settings, screen lock) se pehle agar
 *   voiceprint enroll hai to awaz verify hoti hai, warna PIN poochha
 *   jata hai. Dono na hon to pehli dafa kaam ho jata hai aur app PIN
 *   set karne ko kehti hai.
 * - 3 ghalat koshish (awaz ya PIN) par app 15 minute ke liye lock ho
 *   jati hai. Ajnabi awaz par stranger mode on hota hai: sirf basic
 *   jawab milte hain, call/SMS/settings band ho jate hain.
 * - 5 minute inactivity par auto-lock hota hai, PIN se khulta hai.
 * - Audit log: Room me save hota hai ke kis ne kya kaha aur kya kiya,
 *   owner ya stranger, allow hua ya refuse. Settings se dekha ja sakta hai.
 */
object SecurityManager {

    private const val PREFS = "raees_security"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_PIN_SALT = "pin_salt"
    private const val KEY_FAIL_COUNT = "fail_count"
    private const val KEY_LOCKED_UNTIL = "locked_until"
    private const val KEY_STRANGER = "stranger_mode"
    private const val KEY_LAST_VERIFIED = "last_verified"
    private const val KEY_LAST_ACTIVE = "last_active"
    private const val KEY_CONFIRM_METHOD = "confirm_method"

    /** Sensitive confirm ka tareeqa: biometric (fingerprint), pin, ya voice. */
    const val CONFIRM_BIOMETRIC = "biometric"
    const val CONFIRM_PIN = "pin"
    const val CONFIRM_VOICE = "voice"

    fun getConfirmMethod(context: Context): String =
        prefs(context).getString(KEY_CONFIRM_METHOD, CONFIRM_BIOMETRIC) ?: CONFIRM_BIOMETRIC

    fun setConfirmMethod(context: Context, method: String) {
        if (method in listOf(CONFIRM_BIOMETRIC, CONFIRM_PIN, CONFIRM_VOICE)) {
            prefs(context).edit().putString(KEY_CONFIRM_METHOD, method).apply()
        }
    }

    const val MAX_FAILS = 3
    const val LOCK_MINUTES = 15L
    const val VERIFY_VALID_MS = 5 * 60 * 1000L
    const val INACTIVITY_LOCK_MS = 5 * 60 * 1000L

    private val SENSITIVE_KEYWORDS = listOf(
        "call", "phone lagao", "sms", "message bhejo", "settings",
        "whatsapp par message", "whatsapp message", "whatsapp bhejo",
        "screen lock", "lock karo", "token", "device admin",
        "remote commands", "uninstall", "delete"
    )

    private fun prefs(context: Context) =
        EncryptedSharedPreferences.create(
            context, PREFS,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    fun isSensitive(text: String): Boolean {
        val lower = text.lowercase()
        return SENSITIVE_KEYWORDS.any { lower.contains(it) }
    }

    fun hasPin(context: Context): Boolean =
        prefs(context).getString(KEY_PIN_HASH, null) != null

    fun setPin(context: Context, pin: String): Boolean {
        if (pin.length !in 4..6 || !pin.all { it.isDigit() }) return false
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val hash = sha256(salt + pin)
        prefs(context).edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash)
            .apply()
        return true
    }

    fun checkPin(context: Context, pin: String): Boolean {
        val salt = prefs(context).getString(KEY_PIN_SALT, null) ?: return false
        val stored = prefs(context).getString(KEY_PIN_HASH, null) ?: return false
        return sha256(salt + pin) == stored
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isLocked(context: Context): Boolean =
        System.currentTimeMillis() < prefs(context).getLong(KEY_LOCKED_UNTIL, 0)

    fun lockoutRemainingMinutes(context: Context): Long {
        val until = prefs(context).getLong(KEY_LOCKED_UNTIL, 0)
        val left = until - System.currentTimeMillis()
        return if (left > 0) (left + 59999) / 60000 else 0
    }

    /** Ghalat koshish: 3 par 15 minute lock + stranger mode. */
    fun recordFail(context: Context): Boolean {
        val p = prefs(context)
        val count = p.getInt(KEY_FAIL_COUNT, 0) + 1
        val editor = p.edit().putInt(KEY_FAIL_COUNT, count)
        if (count >= MAX_FAILS) {
            editor.putLong(KEY_LOCKED_UNTIL, System.currentTimeMillis() + LOCK_MINUTES * 60 * 1000)
            editor.putBoolean(KEY_STRANGER, true)
            editor.apply()
            return true
        }
        editor.apply()
        return false
    }

    fun failCount(context: Context): Int =
        prefs(context).getInt(KEY_FAIL_COUNT, 0)

    fun resetFails(context: Context) {
        prefs(context).edit().putInt(KEY_FAIL_COUNT, 0).apply()
    }

    fun markVerified(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_VERIFIED, System.currentTimeMillis())
            .putBoolean(KEY_STRANGER, false)
            .putInt(KEY_FAIL_COUNT, 0)
            .apply()
    }

    fun recentlyVerified(context: Context): Boolean {
        val last = prefs(context).getLong(KEY_LAST_VERIFIED, 0)
        return System.currentTimeMillis() - last < VERIFY_VALID_MS
    }

    fun isStrangerMode(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STRANGER, false)

    fun setStrangerMode(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_STRANGER, on).apply()
    }

    fun markActive(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_ACTIVE, System.currentTimeMillis()).apply()
    }

    /** PIN set hai aur (lock hai ya 5 minute se koi activity nahi) to unlock chahiye. */
    fun needsPinUnlock(context: Context): Boolean {
        if (!hasPin(context)) return false
        if (isLocked(context)) return true
        val last = prefs(context).getLong(KEY_LAST_ACTIVE, 0)
        if (last == 0L) return false
        return System.currentTimeMillis() - last > INACTIVITY_LOCK_MS
    }

    /** Audit log: kis ne kya kaha aur kya kiya. */
    fun log(context: Context, who: String, action: String, detail: String, allowed: Boolean) {
        Thread {
            try {
                RaeesDatabase.get(context).auditDao().insert(
                    AuditLogEntity(
                        who = who,
                        action = action,
                        detail = detail,
                        allowed = allowed,
                        timestamp = System.currentTimeMillis()
                    )
                )
            } catch (e: Exception) {
            }
        }.start()
    }

    fun recentLogs(context: Context, limit: Int = 20): List<AuditLogEntity> {
        return try {
            RaeesDatabase.get(context).auditDao().recent(limit)
        } catch (e: Exception) {
            emptyList()
        }
    }
}
