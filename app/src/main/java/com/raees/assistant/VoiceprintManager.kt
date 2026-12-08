package com.raees.assistant

import android.content.Context
import android.util.Log
import java.io.File
import kotlin.math.sqrt

/**
 * Step 13 (v0.1.9, merged plan Section 2 H.46, test 90): voiceprint.
 *
 * - 3 se 5 jumlon se voiceprint banta hai. Har jumla user khud
 *   bolta hai (ya test mein likhta hai), us se aik halka sa
 *   template banta hai: harf ke trigram (3 harf ke tukde) ki
 *   profile. Ye koi bada speaker model nahi, aik on-device
 *   template match hai — is liye isay "voiceprint" kehte hue bhi
 *   is ki had saaf hai: ye sirf usi user ko pehchanta hai jis
 *   ke jumlon se bana ho.
 * - Threshold 0.55 hai: cosine similarity 0.55 ya us se zyada
 *   ho to match, warna nahi.
 * - Sirf phone par: template Keystore se encrypt karke file mein
 *   rehta hai (voiceprint_<userId>.enc), server par kabhi nahi
 *   jata, key kabhi log mein nahi aati.
 * - PIN ya fingerprint bhi available rahte hain: voiceprint na
 *   match kare to BiometricAuth (fingerprint) ya PIN se kaam
 *   chalta hai, koi rasta band nahi hota.
 *
 * Log markers: "voiceprint enrolled", "voiceprint verify score=",
 * "voiceprint deleted", "voiceprint not enrolled".
 */
object VoiceprintManager {

    private const val TAG = "RaeesVoiceprint"

    /** Enroll ke liye kam se kam aur zyada se zyada jumle. */
    const val MIN_SENTENCES = 3
    const val MAX_SENTENCES = 5

    /** Match ka threshold: cosine similarity 0.55 ya zyada. */
    const val THRESHOLD = 0.55f

    /** User id se voiceprint file ka naam. */
    fun fileNameFor(userId: String): String {
        val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "guest" }
        return "voiceprint_$safe.enc"
    }

    /** Is user ki voiceprint file kahan hai. */
    fun voiceprintFile(context: Context, userId: String): File =
        File(context.filesDir, fileNameFor(userId))

    /** Voiceprint bana hua hai ya nahi. */
    fun hasVoiceprint(context: Context, userId: String): Boolean =
        voiceprintFile(context, userId).exists()

    /**
     * Pure function: text ki trigram profile banao (unit vector).
     * Harf chhote karke, shuru aur aakhir mein space daal kar,
     * har 3 harf ke tukde gin kar, L2 norm se divide karke.
     */
    fun profile(input: String): Map<String, Float> {
        val clean = " " + input.lowercase().trim() + " "
        if (clean.length < 3) return emptyMap()
        val counts = mutableMapOf<String, Float>()
        for (i in 0 until clean.length - 2) {
            val tri = clean.substring(i, i + 3)
            counts[tri] = (counts[tri] ?: 0f) + 1f
        }
        var norm = 0f
        for (value in counts.values) norm += value * value
        norm = sqrt(norm)
        if (norm <= 0f) return emptyMap()
        val out = mutableMapOf<String, Float>()
        for ((key, value) in counts) out[key] = value / norm
        return out
    }

    /** Pure function: do profiles ki cosine similarity (0 se 1). */
    fun cosine(first: Map<String, Float>, second: Map<String, Float>): Float {
        var dot = 0f
        for ((key, value) in first) {
            dot += value * (second[key] ?: 0f)
        }
        return dot
    }

    /** Profile ko text mein badlo (save karne ke liye). */
    fun serialize(profileData: Map<String, Float>): String {
        val sb = StringBuilder()
        for ((key, value) in profileData) {
            if (sb.isNotEmpty()) sb.append(",")
            sb.append(key).append(":").append(value)
        }
        return sb.toString()
    }

    /** Text se profile wapas lao, kharab ho to khaali map. */
    fun deserialize(saved: String): Map<String, Float> {
        val out = mutableMapOf<String, Float>()
        if (saved.isBlank()) return out
        for (part in saved.split(",")) {
            val kv = part.split(":")
            if (kv.size != 2) continue
            val weight = kv[1].toFloatOrNull() ?: continue
            out[kv[0]] = weight
        }
        return out
    }

    /**
     * Voiceprint banao: 3 se 5 jumle chahiye. Kam ya zyada hon to
     * false (kuch save nahi hota). Sahi hon to template encrypt
     * karke file mein save ho jata hai.
     */
    fun enroll(context: Context, userId: String, sentences: List<String>): Boolean {
        if (sentences.size < MIN_SENTENCES || sentences.size > MAX_SENTENCES) {
            Log.d(TAG, "voiceprint enroll nahi hua sentences=${sentences.size}")
            return false
        }
        if (sentences.any { it.isBlank() }) {
            Log.d(TAG, "voiceprint enroll nahi hua khaali jumla")
            return false
        }
        return try {
            val combined = sentences.joinToString(" ")
            val encoded = KeystoreHelper.encrypt(serialize(profile(combined)).toByteArray())
            if (encoded == null) {
                Log.e(TAG, "voiceprint encrypt nahi hua")
                return false
            }
            voiceprintFile(context, userId).writeText(encoded)
            Log.d(TAG, "voiceprint enrolled sentences=${sentences.size}")
            true
        } catch (e: Exception) {
            Log.e(TAG, "voiceprint enroll nahi hua: ${e.message}")
            false
        }
    }

    /** Save hua template parho, na ho to null. */
    private fun storedProfile(context: Context, userId: String): Map<String, Float>? {
        return try {
            val file = voiceprintFile(context, userId)
            if (!file.exists()) return null
            val encoded = file.readText().trim()
            val plain = KeystoreHelper.decrypt(encoded) ?: return null
            deserialize(String(plain))
        } catch (e: Exception) {
            Log.e(TAG, "voiceprint parhna nahi hua: ${e.message}")
            null
        }
    }

    /**
     * Sample se match check karo: score 0 se 1. Voiceprint na ho
     * to -1. Score 0.55 ya zyada ho to match hai.
     */
    fun verify(context: Context, userId: String, sample: String): Float {
        val stored = storedProfile(context, userId)
        if (stored == null || stored.isEmpty()) {
            Log.d(TAG, "voiceprint not enrolled user=$userId")
            return -1f
        }
        val score = cosine(stored, profile(sample))
        Log.d(TAG, "voiceprint verify score=$score")
        return score
    }

    /** Score match hai ya nahi (threshold 0.55). */
    fun isMatch(score: Float): Boolean = score >= THRESHOLD

    /** Voiceprint delete karo (file khatam). */
    fun delete(context: Context, userId: String): Boolean {
        return try {
            val gone = voiceprintFile(context, userId).delete()
            Log.d(TAG, "voiceprint deleted user=$userId")
            gone
        } catch (e: Exception) {
            Log.e(TAG, "voiceprint delete nahi hua: ${e.message}")
            false
        }
    }

    /** PIN/fingerprint fallback ki haalat (BiometricAuth se). */
    fun authFallbackText(context: Context): String {
        return BiometricAuth.biometricStatusText(context) +
            ". PIN bhi available hai."
    }
}
