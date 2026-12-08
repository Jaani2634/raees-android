package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 13 (v0.1.9, merged plan Section 2 H.47, test 90): language
 * packs aur chhota base app ka rasta.
 *
 * - Language pack aik zaban ka set hai: STT model + TTS voice
 *   (+ zaroorat ho to embedding). Har pack ki list aur size
 *   dikhti hai (PacksManager se asal size, invent nahi).
 * - Urdu: Vosk Farsi (Urdu/Saraiki fallback) + Piper Fasih male
 *   + Piper Aegis female. English: Vosk English + Piper English.
 *   Saraiki/Punjabi: Whisper base (multilingual) + Vosk Farsi.
 *   Spanish: Piper Spanish (Oracion Diaria wali awaz).
 * - Chhota base app ka rasta: base app mein sirf Vosk English
 *   small aur Piper Fasih bundled hain (sab se halke, kaam ke
 *   liye kaafi). Baaki packs ModelLab se on-demand download hote
 *   hain, wifi-only default hai, sha256 verify ke saath.
 *   Is se base APK chhota rehta hai aur user sirf apni zaban
 *   ka pack download karta hai.
 * - Koi naya download code nahi: ModelLab.download hi use hota
 *   hai (resumable, PacksManager se).
 *
 * Log markers: "language packs listed count=",
 * "language pack download id=".
 */
object LanguagePacks {

    private const val TAG = "RaeesLangPacks"

    /** Aik zaban ka pack: naam, PacksManager wale pack ids, note. */
    data class LanguagePack(
        val id: String,
        val language: String,
        val packIds: List<String>,
        val note: String
    )

    /** Chaar zaban ke packs (plan: Urdu, English, Saraiki/Punjabi, Spanish). */
    fun packs(): List<LanguagePack> = listOf(
        LanguagePack(
            id = "ur",
            language = "Urdu",
            packIds = listOf("vosk-fa", "piper-fasih", "piper-aegis"),
            note = "Urdu sunna aur bolna (Fasih male, Aegis female)"
        ),
        LanguagePack(
            id = "en",
            language = "English",
            packIds = listOf("vosk-en", "piper-en"),
            note = "English sunna aur bolna (halka, base app mein bundled)"
        ),
        LanguagePack(
            id = "skr-pun",
            language = "Saraiki / Punjabi",
            packIds = listOf("whisper-base", "vosk-fa"),
            note = "Saraiki aur Punjabi sunna (Whisper multilingual)"
        ),
        LanguagePack(
            id = "es",
            language = "Spanish",
            packIds = listOf("piper-es"),
            note = "Spanish bolna (Oracion Diaria wali awaz)"
        )
    )

    /** Pack ka kul size (MB mein, PacksManager se asal size). */
    fun sizeMb(pack: LanguagePack): Long {
        var total = 0L
        val all = PacksManager.PACKS + PacksManager.BUNDLED_PACKS
        for (packId in pack.packIds) {
            total += all.firstOrNull { it.id == packId }?.sizeMb ?: 0L
        }
        return total
    }

    /** Saare language packs ka kul size (MB mein). */
    fun totalSizeMb(): Long {
        var total = 0L
        for (pack in packs()) total += sizeMb(pack)
        return total
    }

    /** Pack installed hai ya nahi (us ke saare hisse installed hon). */
    fun isInstalled(context: Context, pack: LanguagePack): Boolean {
        val all = PacksManager.PACKS + PacksManager.BUNDLED_PACKS
        for (packId in pack.packIds) {
            val found = all.firstOrNull { it.id == packId } ?: return false
            if (!PacksManager.isInstalled(context, found)) return false
        }
        return true
    }

    /** List dikhane wali line: naam, size, installed ya available. */
    fun listText(context: Context): String {
        val sb = StringBuilder()
        val all = packs()
        for (pack in all) {
            val state = if (isInstalled(context, pack)) "installed hai" else "available hai"
            sb.append(pack.language).append(" - ")
                .append(sizeMb(pack)).append(" MB - ")
                .append(state).append("\n")
        }
        Log.d(TAG, "language packs listed count=${all.size}")
        return sb.toString().trim()
    }

    /** Chhota base app ka rasta (saaf likha, koi waada nahi). */
    fun smallBaseInfo(): String {
        return "Base app mein sirf Vosk English small aur Piper Fasih " +
            "bundled hain. Baaki zaban ke packs ModelLab se download " +
            "hote hain (wifi-only, sha256 verify). Kul packs: " +
            totalSizeMb() + " MB."
    }

    /** Pack download karo (ModelLab se, resumable). */
    fun download(context: Context, packId: String): Boolean {
        val pack = packs().firstOrNull { it.id == packId } ?: return false
        var ok = true
        for (singleId in pack.packIds) {
            val one = ModelLab.download(context, singleId)
            if (!one) ok = false
        }
        Log.d(TAG, "language pack download id=$packId ok=$ok")
        return ok
    }
}
